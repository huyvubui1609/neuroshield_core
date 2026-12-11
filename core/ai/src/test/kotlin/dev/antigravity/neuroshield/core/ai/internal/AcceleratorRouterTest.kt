package dev.antigravity.neuroshield.core.ai.internal

import dev.antigravity.neuroshield.core.ai.domain.AcceleratorType
import kotlin.system.measureTimeMillis
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class AcceleratorRouterTest {

    @Test
    fun cpuNeonIsAlwaysAvailableInCapabilities() {
        val router = AcceleratorRouter(context = null)
        val available = router.detectCapabilities()
        assertTrue(available.contains(AcceleratorType.CPU_NEON))
    }

    @Test
    fun resolveAutoReturnsHighestAvailablePriority() {
        val router = AcceleratorRouter(context = null)

        // Case 1: All available -> NPU_NNAPI primary
        val allAvailable = setOf(AcceleratorType.CPU_NEON, AcceleratorType.GPU_VULKAN, AcceleratorType.NPU_NNAPI)
        assertEquals(AcceleratorType.NPU_NNAPI, router.resolveAccelerator(AcceleratorType.AUTO, allAvailable))

        // Case 2: GPU and CPU available -> GPU_VULKAN
        val gpuAndCpu = setOf(AcceleratorType.CPU_NEON, AcceleratorType.GPU_VULKAN)
        assertEquals(AcceleratorType.GPU_VULKAN, router.resolveAccelerator(AcceleratorType.AUTO, gpuAndCpu))

        // Case 3: Only CPU available -> CPU_NEON baseline
        val onlyCpu = setOf(AcceleratorType.CPU_NEON)
        assertEquals(AcceleratorType.CPU_NEON, router.resolveAccelerator(AcceleratorType.AUTO, onlyCpu))
    }

    @Test
    fun resolveExplicitAcceleratorFallsBackWhenUnsupported() {
        val router = AcceleratorRouter(context = null)
        val onlyCpu = setOf(AcceleratorType.CPU_NEON)

        // Requesting NPU when only CPU is available falls back safely
        val resolvedNpu = router.resolveAccelerator(AcceleratorType.NPU_NNAPI, onlyCpu)
        assertEquals(AcceleratorType.CPU_NEON, resolvedNpu)

        // Requesting GPU when only CPU is available falls back safely
        val resolvedGpu = router.resolveAccelerator(AcceleratorType.GPU_VULKAN, onlyCpu)
        assertEquals(AcceleratorType.CPU_NEON, resolvedGpu)
    }

    @Test
    fun fallbackSequenceDowngradesDeterministically() {
        val router = AcceleratorRouter(context = null)
        val allAvailable = setOf(AcceleratorType.CPU_NEON, AcceleratorType.GPU_VULKAN, AcceleratorType.NPU_NNAPI)

        // NPU -> GPU
        val step1 = router.fallbackNext(AcceleratorType.NPU_NNAPI, allAvailable)
        assertEquals(AcceleratorType.GPU_VULKAN, step1)

        // GPU -> CPU
        val step2 = router.fallbackNext(AcceleratorType.GPU_VULKAN, allAvailable)
        assertEquals(AcceleratorType.CPU_NEON, step2)

        // CPU -> CPU (remains deterministic baseline)
        val step3 = router.fallbackNext(AcceleratorType.CPU_NEON, allAvailable)
        assertEquals(AcceleratorType.CPU_NEON, step3)
    }

    @Test
    fun fallbackExecutionBudgetIsWellUnder50Milliseconds() {
        val router = AcceleratorRouter(context = null)
        val allAvailable = setOf(AcceleratorType.CPU_NEON, AcceleratorType.GPU_VULKAN, AcceleratorType.NPU_NNAPI)

        val elapsed = measureTimeMillis {
            repeat(1000) {
                router.fallbackNext(AcceleratorType.NPU_NNAPI, allAvailable)
            }
        }
        // 1000 iterations must easily execute within 50ms
        assertTrue(elapsed < 50, "1000 fallback evaluations took $elapsed ms, exceeding budget")
    }
}
