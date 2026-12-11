package dev.antigravity.neuroshield.core.ai.domain

import dev.antigravity.neuroshield.core.common.buffer.DirectBufferWrapper
import dev.antigravity.neuroshield.core.common.domain.DefaultDispatcherProvider
import dev.antigravity.neuroshield.core.common.domain.ShieldError
import dev.antigravity.neuroshield.core.common.domain.ShieldResult
import kotlinx.coroutines.test.runTest
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

class AiEngineTest {

    private lateinit var aiEngine: AiEngine

    @BeforeTest
    fun setUp() {
        aiEngine = AiEngine.create(
            context = null,
            dispatcherProvider = DefaultDispatcherProvider()
        )
    }

    @AfterTest
    fun tearDown() {
        aiEngine.release()
    }

    @Test
    fun engineInitializesSuccessfullyWithDefaultConfig() = runTest {
        val result = aiEngine.initialize(InferenceConfig(warmUpIterations = 0))
        assertTrue(result.isSuccess())
        assertNotNull(aiEngine.activeAccelerator.value)
    }

    @Test
    fun engineSwitchesAcceleratorDynamically() = runTest {
        aiEngine.initialize(InferenceConfig(accelerator = AcceleratorType.CPU_NEON, warmUpIterations = 0))
        assertEquals(AcceleratorType.CPU_NEON, aiEngine.activeAccelerator.value)

        val switchResult = aiEngine.switchAccelerator(AcceleratorType.CPU_NEON)
        assertTrue(switchResult.isSuccess())
        assertEquals(AcceleratorType.CPU_NEON, aiEngine.activeAccelerator.value)
    }

    @Test
    fun processLivenessSucceedsWithValidYuvBuffer() = runTest {
        aiEngine.initialize(InferenceConfig(warmUpIterations = 0))
        val width = 256
        val height = 256
        val buffer = DirectBufferWrapper.allocate(width * height, ensureSimdAligned = true)

        try {
            val result = aiEngine.processLiveness(
                frameBuffer = buffer,
                width = width,
                height = height,
                pixelFormat = AiEngine.PIXEL_FORMAT_YUV_420_888
            )

            assertTrue(result.isSuccess())
            val liveness = (result as ShieldResult.Success).data
            assertTrue(liveness.livenessScore in 0.0f..1.0f)
            assertNotNull(liveness.faceBounds)
            assertTrue(liveness.inferenceLatencyMs >= 0.0f)
        } finally {
            buffer.close()
        }
    }

    @Test
    fun processLivenessSucceedsWithValidRgbaBuffer() = runTest {
        aiEngine.initialize(InferenceConfig(warmUpIterations = 0))
        val width = 128
        val height = 128
        val buffer = DirectBufferWrapper.allocate(width * height * 4, ensureSimdAligned = true)

        try {
            val result = aiEngine.processLiveness(
                frameBuffer = buffer,
                width = width,
                height = height,
                pixelFormat = AiEngine.PIXEL_FORMAT_RGBA_8888
            )

            assertTrue(result.isSuccess())
            val liveness = (result as ShieldResult.Success).data
            assertTrue(liveness.livenessScore in 0.0f..1.0f)
            assertNotNull(liveness.faceBounds)
        } finally {
            buffer.close()
        }
    }

    @Test
    fun processLivenessFailsWithUndersizedBuffer() = runTest {
        aiEngine.initialize(InferenceConfig(warmUpIterations = 0))
        val width = 256
        val height = 256
        // Allocate only 100 bytes when 256 * 256 is required
        val smallBuffer = DirectBufferWrapper.allocate(100, ensureSimdAligned = true)

        try {
            val result = aiEngine.processLiveness(
                frameBuffer = smallBuffer,
                width = width,
                height = height,
                pixelFormat = AiEngine.PIXEL_FORMAT_YUV_420_888
            )

            assertTrue(result.isFailure())
            val error = (result as ShieldResult.Failure).error
            assertTrue(error is ShieldError.AiError.InvalidBufferFormat)
            assertEquals(width * height, error.expectedSize)
            assertEquals(100, error.actualSize)
        } finally {
            smallBuffer.close()
        }
    }

    @Test
    fun processLivenessFailsWhenBufferIsClosed() = runTest {
        aiEngine.initialize(InferenceConfig(warmUpIterations = 0))
        val buffer = DirectBufferWrapper.allocate(256 * 256, ensureSimdAligned = true)
        buffer.close()

        val result = aiEngine.processLiveness(
            frameBuffer = buffer,
            width = 256,
            height = 256,
            pixelFormat = AiEngine.PIXEL_FORMAT_YUV_420_888
        )

        assertTrue(result.isFailure())
    }

    @Test
    fun detectDocumentBoundarySucceedsWithValidBuffer() = runTest {
        aiEngine.initialize(InferenceConfig(warmUpIterations = 0))
        val width = 256
        val height = 256
        val buffer = DirectBufferWrapper.allocate(width * height, ensureSimdAligned = true)

        try {
            val result = aiEngine.detectDocumentBoundary(
                frameBuffer = buffer,
                width = width,
                height = height
            )

            assertTrue(result.isSuccess())
            val doc = (result as ShieldResult.Success).data
            assertEquals(4, doc.corners.size)
            assertTrue(doc.confidence in 0.0f..1.0f)
            assertTrue(doc.inferenceLatencyMs >= 0.0f)
        } finally {
            buffer.close()
        }
    }

    @Test
    fun detectDocumentBoundaryFailsWithUndersizedBuffer() = runTest {
        aiEngine.initialize(InferenceConfig(warmUpIterations = 0))
        val width = 256
        val height = 256
        val smallBuffer = DirectBufferWrapper.allocate(64, ensureSimdAligned = true)

        try {
            val result = aiEngine.detectDocumentBoundary(
                frameBuffer = smallBuffer,
                width = width,
                height = height
            )

            assertTrue(result.isFailure())
            val error = (result as ShieldResult.Failure).error
            assertTrue(error is ShieldError.AiError.InvalidBufferFormat)
        } finally {
            smallBuffer.close()
        }
    }
}
