package dev.antigravity.neuroshield.core.ai.internal

import dev.antigravity.neuroshield.core.ai.domain.AcceleratorStatus
import dev.antigravity.neuroshield.core.common.domain.Accelerator
import dev.antigravity.neuroshield.core.common.domain.InferenceBackend
import dev.antigravity.neuroshield.core.common.domain.InferenceSession
import dev.antigravity.neuroshield.core.common.domain.ShieldResult

internal class Route(val session: InferenceSession, val status: AcceleratorStatus)

/**
 * Loads the model on the requested accelerator and falls back to the CPU when that fails. The status
 * reports the accelerator the session says it runs on, and the measured cost of the failover.
 */
internal class AcceleratorRouter(
    private val backend: InferenceBackend,
    private val nanoTime: () -> Long = System::nanoTime
) {
    fun open(requested: Accelerator): ShieldResult<Route> {
        val start = nanoTime()
        when (val first = backend.open(requested)) {
            is ShieldResult.Success -> {
                val status = AcceleratorStatus(requested, first.data.accelerator, millis(start, nanoTime()), null)
                return ShieldResult.Success(Route(first.data, status))
            }
            is ShieldResult.Failure -> if (requested == Accelerator.CPU) return first
        }

        val cpuStart = nanoTime()
        return when (val cpu = backend.open(Accelerator.CPU)) {
            is ShieldResult.Success -> {
                val ready = nanoTime()
                val status = AcceleratorStatus(
                    requested = requested,
                    active = cpu.data.accelerator,
                    initMs = millis(cpuStart, ready),
                    failoverMs = millis(start, ready)
                )
                ShieldResult.Success(Route(cpu.data, status))
            }
            is ShieldResult.Failure -> cpu
        }
    }

    private fun millis(fromNs: Long, toNs: Long): Float = (toNs - fromNs) / 1_000_000f
}
