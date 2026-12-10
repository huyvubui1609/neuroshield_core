package dev.antigravity.neuroshield.core.common.domain

import java.nio.ByteBuffer
import java.nio.ByteOrder

/**
 * Wrapper managing off-heap [ByteBuffer] with SIMD 64-byte alignment validation
 * and explicit memory zeroization/recycle mechanics.
 */
interface DirectBufferWrapper : AutoCloseable {
    val byteBuffer: ByteBuffer
    val capacity: Int
    val nativePointerAddress: Long
    val isDirect: Boolean
    val isSimdAligned: Boolean
    val isClosed: Boolean

    fun clear()
    fun rewind()
    fun zeroize()
    fun recycle()

    companion object {
        const val SIMD_ALIGNMENT_BYTES: Int = 64

        /**
         * Allocates an off-heap direct buffer of [capacity] bytes.
         * If [ensureSimdAligned] is true, memory is padded and offset to guarantee
         * 64-byte boundary alignment for ARM NEON and AVX vector instructions.
         */
        fun allocate(capacity: Int, ensureSimdAligned: Boolean = true): DirectBufferWrapper {
            require(capacity > 0) { "Buffer capacity must be strictly positive: $capacity" }

            if (!ensureSimdAligned) {
                val direct = ByteBuffer.allocateDirect(capacity).order(ByteOrder.nativeOrder())
                val addr = BufferAddressExtractor.getDirectBufferAddress(direct)
                return DirectBufferWrapperImpl(
                    byteBuffer = direct,
                    capacity = capacity,
                    nativePointerAddress = addr
                )
            }

            // SIMD 64-byte alignment allocation strategy:
            // Allocate capacity + 64 bytes padding to ensure a 64-byte boundary exists within the chunk.
            val paddedCapacity = capacity + SIMD_ALIGNMENT_BYTES
            val rawBuffer = ByteBuffer.allocateDirect(paddedCapacity).order(ByteOrder.nativeOrder())
            val rawAddress = BufferAddressExtractor.getDirectBufferAddress(rawBuffer)

            val offset = if (rawAddress != 0L) {
                val misalignedBytes = (rawAddress % SIMD_ALIGNMENT_BYTES).toInt()
                if (misalignedBytes == 0) 0 else SIMD_ALIGNMENT_BYTES - misalignedBytes
            } else 0

            rawBuffer.position(offset)
            rawBuffer.limit(offset + capacity)
            val alignedBuffer = rawBuffer.slice().order(ByteOrder.nativeOrder())

            val actualAlignedAddress = if (rawAddress != 0L) rawAddress + offset else 0L
            val finalAddress = BufferAddressExtractor.getDirectBufferAddress(alignedBuffer).let {
                if (it != 0L) it else actualAlignedAddress
            }

            return DirectBufferWrapperImpl(
                byteBuffer = alignedBuffer,
                capacity = capacity,
                nativePointerAddress = finalAddress,
                rawBuffer = rawBuffer
            )
        }

        /**
         * Wraps an existing [ByteBuffer].
         */
        fun wrap(buffer: ByteBuffer): DirectBufferWrapper {
            val addr = BufferAddressExtractor.getDirectBufferAddress(buffer)
            return DirectBufferWrapperImpl(
                byteBuffer = buffer,
                capacity = buffer.capacity(),
                nativePointerAddress = addr
            )
        }
    }
}

internal class DirectBufferWrapperImpl(
    override val byteBuffer: ByteBuffer,
    override val capacity: Int,
    override val nativePointerAddress: Long,
    private val rawBuffer: ByteBuffer? = null
) : DirectBufferWrapper {

    companion object {
        private val ZERO_CHUNK = ByteArray(4096)
    }

    @Volatile
    private var _isClosed: Boolean = false

    override val isDirect: Boolean
        get() = byteBuffer.isDirect

    override val isSimdAligned: Boolean
        get() = nativePointerAddress != 0L && (nativePointerAddress % DirectBufferWrapper.SIMD_ALIGNMENT_BYTES == 0L)

    override val isClosed: Boolean
        get() = _isClosed

    override fun clear() {
        checkNotClosed()
        byteBuffer.clear()
    }

    override fun rewind() {
        checkNotClosed()
        byteBuffer.rewind()
    }

    override fun zeroize() {
        checkNotClosed()
        zeroizeBuffer(byteBuffer)
    }

    override fun recycle() {
        close()
    }

    override fun close() {
        if (!_isClosed) {
            try {
                zeroizeBuffer(byteBuffer)
                if (rawBuffer != null && rawBuffer !== byteBuffer) {
                    zeroizeBuffer(rawBuffer)
                }
            } catch (_: Throwable) {
                // Suppress zeroize exceptions during close
            } finally {
                _isClosed = true
            }
        }
    }

    private fun zeroizeBuffer(buf: ByteBuffer) {
        val duplicate = buf.duplicate()
        duplicate.clear()
        while (duplicate.hasRemaining()) {
            val count = minOf(duplicate.remaining(), ZERO_CHUNK.size)
            duplicate.put(ZERO_CHUNK, 0, count)
        }
    }

    private fun checkNotClosed() {
        check(!_isClosed) { "DirectBufferWrapper has already been closed/recycled." }
    }
}

// shortcut: Host JVM uses Unsafe/reflection to extract direct buffer address for unit tests, native JNI uses GetDirectBufferAddress on Android runtime
internal object BufferAddressExtractor {
    private val unsafe: Any? = runCatching {
        val field = Class.forName("sun.misc.Unsafe").getDeclaredField("theUnsafe")
        field.isAccessible = true
        field.get(null)
    }.getOrNull()

    private val addressOffset: Long = runCatching {
        if (unsafe != null) {
            val getMethod = unsafe.javaClass.getMethod("objectFieldOffset", java.lang.reflect.Field::class.java)
            val addressField = java.nio.Buffer::class.java.getDeclaredField("address")
            getMethod.invoke(unsafe, addressField) as Long
        } else -1L
    }.getOrDefault(-1L)

    private val getLongMethod = runCatching {
        if (unsafe != null && addressOffset != -1L) {
            unsafe.javaClass.getMethod("getLong", Any::class.java, Long::class.javaPrimitiveType)
        } else null
    }.getOrNull()

    fun getDirectBufferAddress(buffer: ByteBuffer): Long {
        if (!buffer.isDirect) return 0L
        if (unsafe != null && addressOffset != -1L && getLongMethod != null) {
            try {
                val addr = getLongMethod.invoke(unsafe, buffer, addressOffset) as Long
                if (addr != 0L) return addr
            } catch (_: Throwable) {
                // Fall through to reflection
            }
        }
        return try {
            val field = java.nio.Buffer::class.java.getDeclaredField("address")
            field.isAccessible = true
            field.getLong(buffer)
        } catch (_: Throwable) {
            0L
        }
    }
}
