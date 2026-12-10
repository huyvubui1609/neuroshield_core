package dev.antigravity.neuroshield.core.ai.internal

import kotlin.test.Test
import kotlin.test.assertNotNull

class NativeAiBridgeTest {

    @Test
    fun bridgeIsLoadedEvaluatesSafelyWithoutCrashing() {
        // Native .so is target-specific (Android ARM/x86); on host JVM isLoaded safely reports state
        val loaded = NativeAiBridge.isLoaded
        assertNotNull(loaded)
    }
}
