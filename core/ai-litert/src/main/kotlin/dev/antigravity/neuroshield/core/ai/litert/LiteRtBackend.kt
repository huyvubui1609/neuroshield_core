package dev.antigravity.neuroshield.core.ai.litert

import android.content.Context
import android.content.res.AssetManager
import com.google.ai.edge.litert.CompiledModel
import com.google.ai.edge.litert.Environment
import com.google.ai.edge.litert.TensorBuffer
import dev.antigravity.neuroshield.core.common.domain.Accelerator
import dev.antigravity.neuroshield.core.common.domain.InferenceBackend
import dev.antigravity.neuroshield.core.common.domain.InferenceSession
import dev.antigravity.neuroshield.core.common.domain.ShieldError
import dev.antigravity.neuroshield.core.common.domain.ShieldResult
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.FloatBuffer
import java.util.concurrent.Callable
import java.util.concurrent.ExecutionException
import java.util.concurrent.Executors
import com.google.ai.edge.litert.Accelerator as LiteRtAccelerator

/**
 * [InferenceBackend] that runs a `.tflite` model with LiteRT's CompiledModel API: XNNPACK on the CPU,
 * the OpenCL/OpenGL accelerator on the GPU.
 */
object LiteRtBackend {
    /** MediaPipe BlazeFace short-range, bundled in this module's assets. See docs/models.md. */
    const val FACE_DETECTOR_MODEL: String = "blaze_face_short_range.tflite"

    fun create(
        context: Context,
        modelAsset: String = FACE_DETECTOR_MODEL,
        cpuThreads: Int = 2
    ): InferenceBackend = LiteRtBackendImpl(context.applicationContext.assets, modelAsset, cpuThreads)
}

// One Environment per process, so LiteRT loads the GPU accelerator library once.
private val environment: Environment by lazy { Environment.create() }

internal class LiteRtBackendImpl(
    private val assets: AssetManager,
    private val modelAsset: String,
    private val cpuThreads: Int
) : InferenceBackend {

    override fun open(accelerator: Accelerator): ShieldResult<InferenceSession> = try {
        ShieldResult.Success(LiteRtSession(assets, modelAsset, accelerator, cpuThreads))
    } catch (t: Throwable) {
        // Throwable, not Exception: a missing native library surfaces as UnsatisfiedLinkError.
        ShieldResult.Failure(ShieldError.AiError.ModelLoadFailed("$modelAsset on $accelerator", t))
    }
}

internal class LiteRtSession(
    assets: AssetManager,
    modelAsset: String,
    override val accelerator: Accelerator,
    cpuThreads: Int
) : InferenceSession {

    // LiteRT expects one thread to create, run and close a CompiledModel.
    private val thread = Executors.newSingleThreadExecutor { Thread(it, "litert-$accelerator") }

    private var model: CompiledModel? = null
    private var inputTensors: List<TensorBuffer> = emptyList()
    private var outputTensors: List<TensorBuffer> = emptyList()
    private var outputBytes: List<ByteBuffer> = emptyList()

    override var outputs: List<FloatBuffer> = emptyList()
        private set

    init {
        try {
            onThread {
                // A single accelerator: with (GPU, CPU) LiteRT would run on the CPU and still report GPU.
                val options = when (accelerator) {
                    Accelerator.CPU -> CompiledModel.Options(LiteRtAccelerator.CPU).apply {
                        cpuOptions = CompiledModel.CpuOptions(numThreads = cpuThreads)
                    }
                    Accelerator.GPU -> CompiledModel.Options(LiteRtAccelerator.GPU)
                }
                val loaded = CompiledModel.create(assets, modelAsset, options, environment)
                model = loaded
                inputTensors = loaded.createInputBuffers()
                outputTensors = loaded.createOutputBuffers()
                if (accelerator == Accelerator.GPU) {
                    check(loaded.isNonCpuFullyAccelerated()) { "part of the model would run on the CPU" }
                }
                // readFloat() allocates, so it is used once here to learn each output's size.
                outputBytes = outputTensors.map {
                    ByteBuffer.allocateDirect(it.readFloat().size * Float.SIZE_BYTES).order(ByteOrder.nativeOrder())
                }
                outputs = outputBytes.map { it.asFloatBuffer() }
            }
        } catch (t: Throwable) {
            close()
            throw t
        }
    }

    override fun run(input: ByteBuffer): Long = onThread {
        val loaded = checkNotNull(model) { "session is closed" }
        val start = System.nanoTime()
        inputTensors[0].write(input)
        loaded.run(inputTensors, outputTensors)
        for (i in outputTensors.indices) outputTensors[i].read(outputBytes[i])
        System.nanoTime() - start
    }

    @Synchronized
    override fun close() {
        if (thread.isShutdown) return
        try {
            onThread {
                (inputTensors + outputTensors).forEach { it.close() }
                model?.close()
                model = null
            }
        } finally {
            thread.shutdown()
        }
    }

    private fun <T> onThread(block: () -> T): T = try {
        thread.submit(Callable(block)).get()
    } catch (e: ExecutionException) {
        throw e.cause ?: e
    }
}
