package dev.antigravity.neuroshield.core.security.internal

import kotlin.test.Test
import kotlin.test.assertNotNull

class NativeSecurityBridgeTest {

    @Test
    fun bridgeIsLoadedEvaluatesSafelyWithoutCrashing() {
        // Native .so is target-specific (Android ARM/x86); on host JVM isLoaded safely reports state
        val loaded = NativeSecurityBridge.isLoaded
        assertNotNull(loaded)
    }
}
