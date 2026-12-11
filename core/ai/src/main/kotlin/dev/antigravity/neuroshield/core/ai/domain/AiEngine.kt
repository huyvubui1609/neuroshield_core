package dev.antigravity.neuroshield.core.ai.domain

import android.content.Context
import dev.antigravity.neuroshield.core.ai.internal.AiEngineImpl
import dev.antigravity.neuroshield.core.common.buffer.DirectBufferWrapper
import dev.antigravity.neuroshield.core.common.domain.DefaultDispatcherProvider
import dev.antigravity.neuroshield.core.common.domain.DispatcherProvider
import dev.antigravity.neuroshield.core.common.domain.ShieldResult
import kotlinx.coroutines.flow.StateFlow

/**
 * Public contract for On-Device AI Engine & Zero-Copy Hardware Acceleration.
 * Adheres strictly to SDD Section 4.2.
 */
interface AiEngine {
    val activeAccelerator: StateFlow<AcceleratorType>

    suspend fun initialize(config: InferenceConfig = InferenceConfig()): ShieldResult<Unit>
    suspend fun switchAccelerator(newAccelerator: AcceleratorType): ShieldResult<Unit>

    suspend fun processLiveness(
        frameBuffer: DirectBufferWrapper,
        width: Int,
        height: Int,
        pixelFormat: Int = PIXEL_FORMAT_YUV_420_888
    ): ShieldResult<LivenessDetectionResult>

    suspend fun detectDocumentBoundary(
        frameBuffer: DirectBufferWrapper,
        width: Int,
        height: Int
    ): ShieldResult<DocumentBoundaryResult>

    suspend fun runSiliconBenchmark(
        accelerator: AcceleratorType,
        iterations: Int = 100
    ): ShieldResult<BenchmarkSuiteResult>

    fun release()

    companion object Factory {
        const val PIXEL_FORMAT_RGBA_8888: Int = 1
        const val PIXEL_FORMAT_YUV_420_888: Int = 35

        fun create(
            context: Context? = null,
            dispatcherProvider: DispatcherProvider = DefaultDispatcherProvider()
        ): AiEngine = AiEngineImpl(context, dispatcherProvider)
    }
}
