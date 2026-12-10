package dev.antigravity.neuroshield.core.common.domain

import java.nio.ByteBuffer
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class DirectBufferWrapperTest {

    @Test
    fun allocateReturnsDirectBufferWithCorrectCapacity() {
        val size = 1024
        val wrapper = DirectBufferWrapper.allocate(size)

        try {
            assertTrue(wrapper.isDirect)
            assertEquals(size, wrapper.capacity)
            assertEquals(size, wrapper.byteBuffer.capacity())
            assertFalse(wrapper.isClosed)
        } finally {
            wrapper.close()
        }
    }

    @Test
    fun allocateWithSimdAlignmentEnforces64ByteBoundary() {
        val size = 512
        val wrapper = DirectBufferWrapper.allocate(size, ensureSimdAligned = true)

        try {
            assertTrue(wrapper.isDirect)
            assertEquals(size, wrapper.capacity)
            if (wrapper.nativePointerAddress != 0L) {
                assertEquals(
                    0L,
                    wrapper.nativePointerAddress % DirectBufferWrapper.SIMD_ALIGNMENT_BYTES,
                    "Buffer native pointer must be 64-byte SIMD aligned"
                )
                assertTrue(wrapper.isSimdAligned)
            }
        } finally {
            wrapper.close()
        }
    }

    @Test
    fun readAndWriteOperationsSucceed() {
        val wrapper = DirectBufferWrapper.allocate(16)
        try {
            for (i in 0 until 16) {
                wrapper.byteBuffer.put(i.toByte())
            }
            wrapper.byteBuffer.flip()

            for (i in 0 until 16) {
                assertEquals(i.toByte(), wrapper.byteBuffer.get())
            }
        } finally {
            wrapper.close()
        }
    }

    @Test
    fun zeroizeWipesAllBytesExplicitly() {
        val size = 256
        val wrapper = DirectBufferWrapper.allocate(size)
        try {
            // Fill with non-zero sentinel bytes
            for (i in 0 until size) {
                wrapper.byteBuffer.put(0x7F.toByte())
            }

            wrapper.zeroize()

            val readBuf = wrapper.byteBuffer.duplicate()
            readBuf.clear()
            while (readBuf.hasRemaining()) {
                assertEquals(0.toByte(), readBuf.get())
            }
        } finally {
            wrapper.close()
        }
    }

    @Test
    fun closeZeroizesMemoryAndPreventsFurtherAccess() {
        val size = 128
        val wrapper = DirectBufferWrapper.allocate(size)

        // Write sensitive payload
        for (i in 0 until size) {
            wrapper.byteBuffer.put(0xAA.toByte())
        }

        val duplicate = wrapper.byteBuffer.duplicate()
        wrapper.close()

        assertTrue(wrapper.isClosed)

        // Verify zeroization on close
        duplicate.clear()
        while (duplicate.hasRemaining()) {
            assertEquals(0.toByte(), duplicate.get())
        }

        // Verify subsequent calls fail
        assertFailsWith<IllegalStateException> {
            wrapper.clear()
        }
        assertFailsWith<IllegalStateException> {
            wrapper.rewind()
        }
        assertFailsWith<IllegalStateException> {
            wrapper.zeroize()
        }
    }

    @Test
    fun recycleDelegatesToClose() {
        val wrapper = DirectBufferWrapper.allocate(64)
        assertFalse(wrapper.isClosed)
        wrapper.recycle()
        assertTrue(wrapper.isClosed)
    }

    @Test
    fun wrapExistingBufferMaintainsState() {
        val raw = ByteBuffer.allocateDirect(128)
        val wrapper = DirectBufferWrapper.wrap(raw)

        assertTrue(wrapper.isDirect)
        assertEquals(128, wrapper.capacity)
        assertFalse(wrapper.isClosed)
        wrapper.close()
        assertTrue(wrapper.isClosed)
    }

    @Test
    fun invalidCapacityThrowsIllegalArgumentException() {
        assertFailsWith<IllegalArgumentException> {
            DirectBufferWrapper.allocate(0)
        }
        assertFailsWith<IllegalArgumentException> {
            DirectBufferWrapper.allocate(-64)
        }
    }
}
