package dev.antigravity.neuroshield.core.ai.litert

import java.io.File
import java.security.MessageDigest
import kotlin.test.Test
import kotlin.test.assertEquals

class ModelAssetTest {

    /** The bundled model is the file documented in docs/models.md, byte for byte. */
    @Test
    fun bundledFaceDetectorMatchesTheDocumentedChecksum() {
        val model = File("src/main/assets/${LiteRtBackend.FACE_DETECTOR_MODEL}")
        val sha256 = MessageDigest.getInstance("SHA-256").digest(model.readBytes())
            .joinToString("") { "%02x".format(it) }

        assertEquals(229_746L, model.length())
        assertEquals("b4578f35940bf5a1a655214a1cce5cab13eba73c1297cd78e1a04c2380b0152f", sha256)
    }
}
