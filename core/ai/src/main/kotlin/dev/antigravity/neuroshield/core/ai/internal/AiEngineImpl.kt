package dev.antigravity.neuroshield.core.ai.internal

import dev.antigravity.neuroshield.core.ai.domain.AcceleratorStatus
import dev.antigravity.neuroshield.core.ai.domain.AiEngine
import dev.antigravity.neuroshield.core.ai.domain.BenchmarkIteration
import dev.antigravity.neuroshield.core.ai.domain.BenchmarkSuiteResult
import dev.antigravity.neuroshield.core.ai.domain.FaceDetectionResult
import dev.antigravity.neuroshield.core.ai.domain.Frame
import dev.antigravity.neuroshield.core.common.buffer.DirectBufferWrapper
import dev.antigravity.neuroshield.core.common.domain.Accelerator
import dev.antigravity.neuroshield.core.common.domain.DispatcherProvider
import dev.antigravity.neuroshield.core.common.domain.InferenceBackend
import dev.antigravity.neuroshield.core.common.domain.InferenceSession
import dev.antigravity.neuroshield.core.common.domain.ShieldError
import dev.antigravity.neuroshield.core.common.domain.ShieldResult
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.nio.FloatBuffer
import kotlin.math.ceil
import kotlin.math.sqrt

internal class AiEngineImpl(
    backend: InferenceBackend,
    private val dispatcherProvider: DispatcherProvider
) : AiEngine {

    private class Loaded(val route: Route, val regressors: FloatBuffer, val scores: FloatBuffer) {
        val session: InferenceSession get() = route.session
    }

    private val router = AcceleratorRouter(backend)
    private val mutex = Mutex() // one frame, load or benchmark at a time

    @Volatile
    private var loaded: Loaded? = null

    // The model input. 64-byte aligned, reused for every frame, zeroed after each one.
    private val tensor = DirectBufferWrapper.allocate(FramePreprocessor.TENSOR_BYTES)

    private val _activeAccelerator = MutableStateFlow<Accelerator?>(null)
    override val activeAccelerator: StateFlow<Accelerator?> = _activeAccelerator.asStateFlow()

    override suspend fun initialize(requested: Accelerator): ShieldResult<AcceleratorStatus> =
        withContext(dispatcherProvider.inference) {
            mutex.withLock {
                when (val result = load(requested)) {
                    is ShieldResult.Success -> ShieldResult.Success(result.data.route.status)
                    is ShieldResult.Failure -> result
                }
            }
        }

    override suspend fun detectFaces(frame: Frame): ShieldResult<FaceDetectionResult> =
        withContext(dispatcherProvider.inference) {
            mutex.withLock {
                val current = loaded ?: return@withLock notLoaded()
                try {
                    val start = System.nanoTime()
                    val status = FramePreprocessor.preprocess(frame, tensor.byteBuffer)
                    if (status != NativeAiBridge.AI_SUCCESS) {
                        return@withLock failure(status, "Frame preprocessing failed")
                    }
                    val preprocessNs = System.nanoTime() - start

                    val (active, inferenceNs) = when (val run = runWithFailover(current)) {
                        is ShieldResult.Success -> run.data
                        is ShieldResult.Failure -> return@withLock run
                    }
                    val faces = BlazeFaceDecoder.decode(
                        active.regressors,
                        active.scores,
                        FramePreprocessor.contentWidth(frame),
                        FramePreprocessor.contentHeight(frame)
                    )
                    ShieldResult.Success(
                        FaceDetectionResult(faces, preprocessNs / NS_PER_MS, inferenceNs / NS_PER_MS, active.session.accelerator)
                    )
                } finally {
                    tensor.zeroize() // it held a face image
                }
            }
        }

    override suspend fun runSiliconBenchmark(
        accelerator: Accelerator,
        iterations: Int,
        warmUp: Int
    ): ShieldResult<BenchmarkSuiteResult> = withContext(dispatcherProvider.inference) {
        if (iterations <= 0 || warmUp < 0) {
            return@withContext failure(-1, "Benchmark needs iterations > 0 and warmUp >= 0, got $iterations and $warmUp")
        }
        mutex.withLock {
            val current = when (val result = load(accelerator)) {
                is ShieldResult.Success -> result.data
                is ShieldResult.Failure -> return@withLock result
            }
            // A fixed, non-uniform input. Its content does not change how long the convolutions take.
            val input = tensor.byteBuffer.asFloatBuffer()
            for (i in 0 until FramePreprocessor.TENSOR_FLOATS) input.put(i, (i * 31 % 255) / 127.5f - 1f)

            val runsMs = FloatArray(warmUp + iterations)
            try {
                for (i in runsMs.indices) runsMs[i] = current.session.run(tensor.byteBuffer) / NS_PER_MS
            } catch (t: Exception) {
                return@withLock failure(-1, "Benchmark run failed on ${current.session.accelerator}: ${t.message}")
            }

            val timed = runsMs.copyOfRange(warmUp, runsMs.size)
            val sorted = timed.sortedArray()
            val mean = timed.average()
            ShieldResult.Success(
                BenchmarkSuiteResult(
                    status = current.route.status,
                    firstRunMs = runsMs[0],
                    warmUpCount = warmUp,
                    iterationsCount = iterations,
                    p50LatencyMs = percentile(sorted, 0.50),
                    p95LatencyMs = percentile(sorted, 0.95),
                    p99LatencyMs = percentile(sorted, 0.99),
                    stdDevMs = sqrt(timed.sumOf { (it - mean) * (it - mean) } / timed.size).toFloat(),
                    iterations = timed.mapIndexed { i, ms -> BenchmarkIteration(i + 1, ms) }
                )
            )
        }
    }

    // Not under the mutex, so it never blocks the caller. A frame in flight finishes first because
    // the backend serializes run() and close().
    override fun release() {
        val current = loaded
        loaded = null
        _activeAccelerator.value = null
        current?.session?.close()
    }

    private fun load(requested: Accelerator): ShieldResult<Loaded> {
        release()
        val route = when (val result = router.open(requested)) {
            is ShieldResult.Success -> result.data
            is ShieldResult.Failure -> return result
        }
        val outputs = route.session.outputs
        val regressors = outputs.firstOrNull {
            it.capacity() == BlazeFaceDecoder.ANCHOR_COUNT * BlazeFaceDecoder.VALUES_PER_ANCHOR
        }
        val scores = outputs.firstOrNull { it.capacity() == BlazeFaceDecoder.ANCHOR_COUNT }
        if (regressors == null || scores == null) {
            route.session.close()
            return ShieldResult.Failure(
                ShieldError.AiError.ModelLoadFailed("output sizes ${outputs.map { it.capacity() }} are not BlazeFace short-range")
            )
        }
        return ShieldResult.Success(Loaded(route, regressors, scores).also {
            loaded = it
            _activeAccelerator.value = route.session.accelerator
        })
    }

    /** Runs the model; if a non-CPU accelerator fails mid-stream, reloads on the CPU and retries once. */
    private fun runWithFailover(current: Loaded): ShieldResult<Pair<Loaded, Long>> {
        try {
            return ShieldResult.Success(current to current.session.run(tensor.byteBuffer))
        } catch (t: Exception) {
            if (current.session.accelerator == Accelerator.CPU) return failure(-1, "Inference failed: ${t.message}")
        }
        val cpu = when (val result = load(Accelerator.CPU)) {
            is ShieldResult.Success -> result.data
            is ShieldResult.Failure -> return result
        }
        return try {
            ShieldResult.Success(cpu to cpu.session.run(tensor.byteBuffer))
        } catch (t: Exception) {
            failure(-1, "Inference failed after CPU failover: ${t.message}")
        }
    }

    private fun notLoaded() = failure(-1, "No model is loaded; call initialize() first")

    private fun failure(code: Int, message: String) =
        ShieldResult.Failure(ShieldError.AiError.InferenceExecutionFailed(code, message))

    private companion object {
        const val NS_PER_MS = 1_000_000f
    }
}

/** Nearest-rank percentile of an ascending array: the smallest value with at least [p] of the samples at or below it. */
internal fun percentile(sorted: FloatArray, p: Double): Float =
    sorted[(ceil(p * sorted.size).toInt() - 1).coerceIn(0, sorted.size - 1)]
