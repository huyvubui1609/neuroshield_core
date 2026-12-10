package dev.antigravity.neuroshield.core.common.buffer

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class DirectBufferWrapperBufferPackageTest {

    @Test
    fun bufferPackageTypealiasProvidesFullDirectBufferFunctionality() {
        val wrapper = DirectBufferWrapper.allocate(256, ensureSimdAligned = true)
        try {
            assertTrue(wrapper.isDirect)
            assertEquals(256, wrapper.capacity)
            wrapper.clear()
            wrapper.byteBuffer.put(0x42.toByte())
            wrapper.rewind()
            assertEquals(0x42.toByte(), wrapper.byteBuffer.get())
        } finally {
            wrapper.close()
        }
    }
}
