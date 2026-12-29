package dev.antigravity.neuroshield.core.ai.internal

import java.nio.FloatBuffer
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class BlazeFaceDecoderTest {

    private val tolerance = 1e-5f
    private val regressors = FloatBuffer.allocate(BlazeFaceDecoder.ANCHOR_COUNT * BlazeFaceDecoder.VALUES_PER_ANCHOR)
    private val scores = FloatBuffer.allocate(BlazeFaceDecoder.ANCHOR_COUNT).apply {
        for (i in 0 until capacity()) put(i, -10f)
    }

    /** Raw box values are offsets from the anchor centre and sizes, all in input pixels. */
    private fun anchor(index: Int, logit: Float, dx: Float = 0f, dy: Float = 0f, width: Float = 32f, height: Float = 32f) {
        scores.put(index, logit)
        val base = index * BlazeFaceDecoder.VALUES_PER_ANCHOR
        regressors.put(base, dx).put(base + 1, dy).put(base + 2, width).put(base + 3, height)
    }

    private fun decode(contentWidth: Float = 1f, contentHeight: Float = 1f) =
        BlazeFaceDecoder.decode(regressors, scores, contentWidth, contentHeight)

    @Test
    fun anchorsFollowTheMediaPipeLayout() {
        // 16x16 grid with 2 anchors per cell, then 8x8 with 6.
        assertEquals(0.5f / 16, BlazeFaceDecoder.anchorX[0], tolerance)
        assertEquals(0.5f / 16, BlazeFaceDecoder.anchorX[1], tolerance)
        assertEquals(1.5f / 16, BlazeFaceDecoder.anchorX[2], tolerance)
        assertEquals(0.5f / 16, BlazeFaceDecoder.anchorY[2], tolerance)
        assertEquals(1.5f / 16, BlazeFaceDecoder.anchorY[32], tolerance)
        assertEquals(15.5f / 16, BlazeFaceDecoder.anchorX[511], tolerance)
        assertEquals(0.5f / 8, BlazeFaceDecoder.anchorX[512], tolerance)
        assertEquals(0.5f / 8, BlazeFaceDecoder.anchorX[517], tolerance)
        assertEquals(1.5f / 8, BlazeFaceDecoder.anchorX[518], tolerance)
        assertEquals(7.5f / 8, BlazeFaceDecoder.anchorX[895], tolerance)
        assertEquals(7.5f / 8, BlazeFaceDecoder.anchorY[895], tolerance)
    }

    @Test
    fun nothingIsReturnedWhenEveryScoreIsBelowTheThreshold() {
        anchor(100, logit = -0.1f) // sigmoid = 0.475

        assertTrue(decode().isEmpty())
    }

    @Test
    fun boxIsTheAnchorCentrePlusTheOffsetWithSigmoidScore() {
        // Anchor 0 is centred at (1/32, 1/32). Offset (60, 28) px and size 64x32 px of a 128 px input.
        anchor(0, logit = 2f, dx = 60f, dy = 28f, width = 64f, height = 32f)

        val face = decode().single()

        assertEquals(0.880797f, face.score, tolerance)
        assertEquals(0.25f, face.bounds.left, tolerance)   // 1/32 + 60/128 - 0.25
        assertEquals(0.75f, face.bounds.right, tolerance)
        assertEquals(0.125f, face.bounds.top, tolerance)   // 1/32 + 28/128 - 0.125
        assertEquals(0.375f, face.bounds.bottom, tolerance)
    }

    @Test
    fun extremeLogitsAreClippedInsteadOfOverflowing() {
        anchor(0, logit = 1e9f, dx = 60f, dy = 60f)

        assertEquals(1f, decode().single().score, tolerance)
    }

    @Test
    fun overlappingBoxesCollapseToTheHighestScore() {
        // Anchors 0 and 1 share a centre; the second box is shifted by 2 px, IoU = 0.88.
        anchor(0, logit = 1f, dx = 60f, dy = 60f)
        anchor(1, logit = 3f, dx = 62f, dy = 60f)

        val face = decode().single()

        assertEquals(0.952574f, face.score, tolerance)
    }

    @Test
    fun separateFacesAreKeptInScoreOrder() {
        anchor(0, logit = 1f, dx = 20f, dy = 20f)   // centred near (0.19, 0.19)
        anchor(1, logit = 3f, dx = 90f, dy = 90f)   // centred near (0.73, 0.73)

        val faces = decode()

        assertEquals(2, faces.size)
        assertTrue(faces[0].score > faces[1].score)
        assertTrue(faces[0].bounds.left > faces[1].bounds.right)
    }

    @Test
    fun boxesAreMappedFromTheLetterboxedInputBackToTheFrame() {
        // A 2:1 frame fills the middle half of the input height. A box at input y 0.375..0.625
        // is frame y 0.25..0.75; x is unchanged.
        anchor(0, logit = 2f, dx = 60f, dy = 60f, width = 32f, height = 32f)

        val bounds = decode(contentWidth = 1f, contentHeight = 0.5f).single().bounds

        assertEquals(0.375f, bounds.left, tolerance)
        assertEquals(0.625f, bounds.right, tolerance)
        assertEquals(0.25f, bounds.top, tolerance)
        assertEquals(0.75f, bounds.bottom, tolerance)
    }

    @Test
    fun boxesAreClampedToTheFrame() {
        anchor(0, logit = 2f, dx = 0f, dy = 0f, width = 64f, height = 64f) // extends past the top-left corner

        val bounds = decode().single().bounds

        assertEquals(0f, bounds.left, tolerance)
        assertEquals(0f, bounds.top, tolerance)
    }
}
