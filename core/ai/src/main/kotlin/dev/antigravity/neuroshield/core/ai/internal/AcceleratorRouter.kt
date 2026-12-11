package dev.antigravity.neuroshield.core.ai.internal

import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import dev.antigravity.neuroshield.core.ai.domain.AcceleratorType

/**
 * Dynamic Silicon Hardware Accelerator Router.
 * Orchestrates runtime selection and fail-safe fallback across NPU_NNAPI, GPU_VULKAN, and CPU_NEON.
 * Adheres strictly to SDD Section 4.2 & AGENTS.md Hardware Capability Matrix.
 */
internal class AcceleratorRouter(
    private val context: Context? = null
) {
    /**
     * Probes current platform and hardware capabilities to identify available accelerators.
     */
    fun detectCapabilities(): Set<AcceleratorType> {
        val supported = mutableSetOf<AcceleratorType>()
        // CPU_NEON / XNNPACK is universally supported on 100% of platforms as baseline
        supported.add(AcceleratorType.CPU_NEON)

        if (isVulkanComputeSupported()) {
            supported.add(AcceleratorType.GPU_VULKAN)
        }

        if (isNpuNnapiSupported()) {
            supported.add(AcceleratorType.NPU_NNAPI)
        }

        return supported
    }

    /**
     * Resolves the concrete hardware accelerator for a requested [AcceleratorType].
     * Resolves [AcceleratorType.AUTO] according to priority: NPU -> GPU -> CPU.
     */
    fun resolveAccelerator(
        requested: AcceleratorType,
        available: Set<AcceleratorType> = detectCapabilities()
    ): AcceleratorType {
        return when (requested) {
            AcceleratorType.AUTO -> {
                when {
                    AcceleratorType.NPU_NNAPI in available -> AcceleratorType.NPU_NNAPI
                    AcceleratorType.GPU_VULKAN in available -> AcceleratorType.GPU_VULKAN
                    else -> AcceleratorType.CPU_NEON
                }
            }
            AcceleratorType.NPU_NNAPI -> {
                if (AcceleratorType.NPU_NNAPI in available) AcceleratorType.NPU_NNAPI
                else fallbackNext(requested, available)
            }
            AcceleratorType.GPU_VULKAN -> {
                if (AcceleratorType.GPU_VULKAN in available) AcceleratorType.GPU_VULKAN
                else fallbackNext(requested, available)
            }
            AcceleratorType.CPU_NEON -> AcceleratorType.CPU_NEON
        }
    }

    /**
     * Calculates the next deterministic safe fallback accelerator.
     * Guaranteed fail-safe downgrade within <= 50ms:
     * NPU_NNAPI -> GPU_VULKAN -> CPU_NEON.
     */
    fun fallbackNext(
        current: AcceleratorType,
        available: Set<AcceleratorType> = detectCapabilities()
    ): AcceleratorType {
        return when (current) {
            AcceleratorType.NPU_NNAPI -> {
                if (AcceleratorType.GPU_VULKAN in available) AcceleratorType.GPU_VULKAN
                else AcceleratorType.CPU_NEON
            }
            AcceleratorType.GPU_VULKAN,
            AcceleratorType.AUTO,
            AcceleratorType.CPU_NEON -> AcceleratorType.CPU_NEON
        }
    }

    private fun isVulkanComputeSupported(): Boolean {
        // Vulkan 1.1+ compute support (Android 9+ / API 28+)
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.P) return false

        context?.packageManager?.let { pm ->
            // Check Vulkan Hardware Level >= 1 (compute shader capable)
            if (pm.hasSystemFeature(PackageManager.FEATURE_VULKAN_HARDWARE_LEVEL, 1)) {
                return true
            }
            // Check Vulkan Version >= 1.1 (0x401000)
            if (pm.hasSystemFeature(PackageManager.FEATURE_VULKAN_HARDWARE_VERSION, 0x401000)) {
                return true
            }
        }

        // Host / fallback detection without PackageManager
        return Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q
    }

    private fun isNpuNnapiSupported(): Boolean {
        // NNAPI 1.2+ requires Android 10+ (API 29+)
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) return false

        val hardware = Build.HARDWARE.lowercase()
        val board = Build.BOARD.lowercase()

        // Detect known SoC vendor NPU/DSP architectures
        val hasNpuSilicon = hardware.contains("qcom") || hardware.contains("qualcomm") ||
                hardware.contains("kirin") || hardware.contains("exynos") ||
                hardware.contains("mtk") || hardware.contains("tensor") ||
                board.contains("tensor") || board.contains("exynos") || board.contains("qcom")

        // If context is available or recognized NPU silicon is present
        return hasNpuSilicon || Build.VERSION.SDK_INT >= Build.VERSION_CODES.S
    }
}
