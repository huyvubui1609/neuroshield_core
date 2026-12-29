package dev.antigravity.neuroshield.core.ai.domain

import dev.antigravity.neuroshield.core.ai.internal.AiEngineImpl
import dev.antigravity.neuroshield.core.common.domain.Accelerator
import dev.antigravity.neuroshield.core.common.domain.DefaultDispatcherProvider
import dev.antigravity.neuroshield.core.common.domain.DispatcherProvider
import dev.antigravity.neuroshield.core.common.domain.InferenceBackend
import dev.antigravity.neuroshield.core.common.domain.ShieldResult
import kotlinx.coroutines.flow.StateFlow

/**
 * Face detection pipeline: samples a camera frame into the model input, runs the BlazeFace short-range
 * model on an [InferenceBackend], and decodes the boxes.
 *
 * This module has no model runtime of its own. The backend comes from an adapter module such as
 * `:core:ai-litert`.
 */
interface AiEngine {
    /** The accelerator the loaded model runs on, or null while no model is loaded. */
    val activeAccelerator: StateFlow<Accelerator?>

    /**
     * Loads the model on [requested], replacing a model that is already loaded. If [requested] cannot
     * run the model, the CPU takes over and the returned status says so.
     */
    suspend fun initialize(requested: Accelerator = Accelerator.CPU): ShieldResult<AcceleratorStatus>

    suspend fun detectFaces(frame: Frame): ShieldResult<FaceDetectionResult>

    /** Reloads the model on [accelerator], then times [iterations] runs after [warmUp] untimed ones. */
    suspend fun runSiliconBenchmark(
        accelerator: Accelerator,
        iterations: Int = 100,
        warmUp: Int = 10
    ): ShieldResult<BenchmarkSuiteResult>

    fun release()

    companion object Factory {
        fun create(
            backend: InferenceBackend,
            dispatcherProvider: DispatcherProvider = DefaultDispatcherProvider()
        ): AiEngine = AiEngineImpl(backend, dispatcherProvider)
    }
}
