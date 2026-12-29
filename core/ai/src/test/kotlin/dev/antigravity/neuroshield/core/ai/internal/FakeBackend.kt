package dev.antigravity.neuroshield.core.ai.internal

import dev.antigravity.neuroshield.core.common.domain.Accelerator
import dev.antigravity.neuroshield.core.common.domain.InferenceBackend
import dev.antigravity.neuroshield.core.common.domain.InferenceSession
import dev.antigravity.neuroshield.core.common.domain.ShieldError
import dev.antigravity.neuroshield.core.common.domain.ShieldResult
import java.nio.ByteBuffer
import java.nio.FloatBuffer

/** A backend whose sessions report one face at the centre of the input. */
internal class FakeBackend(
    private val unavailable: Set<Accelerator> = emptySet(),
    private val failingRuns: Set<Accelerator> = emptySet(),
    private val outputSizes: List<Int> = listOf(
        BlazeFaceDecoder.ANCHOR_COUNT * BlazeFaceDecoder.VALUES_PER_ANCHOR,
        BlazeFaceDecoder.ANCHOR_COUNT
    ),
    private val runNs: Long = 2_000_000,
    private val onOpen: () -> Unit = {}
) : InferenceBackend {

    val opened = ArrayList<Accelerator>()
    val sessions = ArrayList<FakeSession>()

    override fun open(accelerator: Accelerator): ShieldResult<InferenceSession> {
        opened += accelerator
        onOpen()
        if (accelerator in unavailable) {
            return ShieldResult.Failure(ShieldError.AiError.ModelLoadFailed("model on $accelerator"))
        }
        return ShieldResult.Success(FakeSession(accelerator).also { sessions += it })
    }

    inner class FakeSession(override val accelerator: Accelerator) : InferenceSession {
        var closed = false
        var runs = 0
        override val outputs: List<FloatBuffer> = outputSizes.map { FloatBuffer.allocate(it) }

        override fun run(input: ByteBuffer): Long {
            check(!closed) { "session is closed" }
            if (accelerator in failingRuns) throw IllegalStateException("$accelerator context lost")
            runs++
            if (outputs.size == 2) {
                // Anchor 0, centred at (1/32, 1/32): a 64 px box centred on the 128 px input.
                outputs[0].put(0, 60f).put(1, 60f).put(2, 64f).put(3, 64f)
                for (i in 0 until outputs[1].capacity()) outputs[1].put(i, -10f)
                outputs[1].put(0, 3f)
            }
            return runNs * runs // each run takes longer than the one before, so percentiles are known
        }

        override fun close() {
            closed = true
        }
    }
}
