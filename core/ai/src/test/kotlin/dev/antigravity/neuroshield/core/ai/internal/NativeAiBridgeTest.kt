package dev.antigravity.neuroshield.core.ai.internal

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull

class NativeAiBridgeTest {

    @Test
    fun bridgeIsLoadedEvaluatesSafelyWithoutCrashing() {
        // Native .so is target-specific (Android ARM/x86); on host JVM isLoaded safely reports state
        val loaded = NativeAiBridge.isLoaded
        assertNotNull(loaded)
    }

    @Test
    fun bridgeConstantsMatchNativeStatusCodes() {
        assertEquals(0, NativeAiBridge.AI_SUCCESS)
        assertEquals(-1, NativeAiBridge.AI_ERR_NULL_BUFFER)
        assertEquals(-2, NativeAiBridge.AI_ERR_INVALID_CAPACITY)
        assertEquals(-3, NativeAiBridge.AI_ERR_ACCELERATOR_INIT_FAILED)
        assertEquals(-4, NativeAiBridge.AI_ERR_EXECUTION_FAILURE)
        assertEquals(-5, NativeAiBridge.AI_ERR_MODEL_NOT_READY)
    }
}
