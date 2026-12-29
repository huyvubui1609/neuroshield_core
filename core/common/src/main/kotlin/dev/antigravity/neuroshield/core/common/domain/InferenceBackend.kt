package dev.antigravity.neuroshield.core.common.domain

import java.nio.ByteBuffer
import java.nio.FloatBuffer

/** Hardware a model can run on. */
enum class Accelerator { CPU, GPU }

/**
 * A model runtime supplied by an adapter module such as `:core:ai-litert`.
 * Core modules depend on this contract only, never on the runtime behind it.
 */
interface InferenceBackend {
    /**
     * Loads the model on exactly [accelerator]. Fails when that accelerator cannot run the model and
     * never substitutes another one, so [InferenceSession.accelerator] is the hardware that runs it.
     */
    fun open(accelerator: Accelerator): ShieldResult<InferenceSession>
}

/** A loaded model. The implementation serializes calls; [close] releases the native memory. */
interface InferenceSession : AutoCloseable {
    val accelerator: Accelerator

    /** Output tensors in model order. The contents are valid until the next [run]. */
    val outputs: List<FloatBuffer>

    /**
     * Runs the model on the remaining bytes of [input], a direct buffer in native byte order that holds
     * the whole input tensor. Returns the nanoseconds spent writing the input, running the model and
     * reading [outputs] back. Throws if the runtime fails or the session is closed.
     */
    fun run(input: ByteBuffer): Long
}
