package dev.antigravity.neuroshield.core.ai.internal

import dev.antigravity.neuroshield.core.ai.domain.BoundingBox
import dev.antigravity.neuroshield.core.ai.domain.DetectedFace
import java.nio.FloatBuffer
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.min

/**
 * Turns the raw outputs of BlazeFace short-range into face boxes. The constants are the ones in
 * MediaPipe's face_detection.pbtxt and face_detection_short_range.pbtxt.
 */
internal object BlazeFaceDecoder {
    const val ANCHOR_COUNT: Int = 896
    const val VALUES_PER_ANCHOR: Int = 16 // box (4) + 6 keypoints (12); only the box is decoded

    private const val INPUT_SIZE = 128f
    private const val MIN_SCORE = 0.5f
    private const val MAX_OVERLAP = 0.3f
    private const val SCORE_CLIP = 100f

    /**
     * Anchor centres as fractions of the input. Stride 8 gives a 16x16 grid with 2 anchors per cell,
     * the three stride-16 layers share an 8x8 grid with 6 anchors per cell. The anchor size is fixed
     * at 1, so the centre is all that is needed.
     */
    val anchorX = FloatArray(ANCHOR_COUNT)
    val anchorY = FloatArray(ANCHOR_COUNT)

    init {
        var i = 0
        for ((grid, perCell) in listOf(16 to 2, 8 to 6)) {
            for (y in 0 until grid) for (x in 0 until grid) repeat(perCell) {
                anchorX[i] = (x + 0.5f) / grid
                anchorY[i] = (y + 0.5f) / grid
                i++
            }
        }
    }

    /**
     * [regressors] holds [ANCHOR_COUNT] x [VALUES_PER_ANCHOR] floats and [scores] one logit per anchor.
     * [contentWidth] and [contentHeight] are the fractions of the input that held the image, so the
     * returned boxes are relative to the frame and not to the letterboxed tensor.
     */
    fun decode(
        regressors: FloatBuffer,
        scores: FloatBuffer,
        contentWidth: Float,
        contentHeight: Float
    ): List<DetectedFace> {
        val candidates = ArrayList<DetectedFace>()
        for (i in 0 until ANCHOR_COUNT) {
            val logit = scores.get(i).coerceIn(-SCORE_CLIP, SCORE_CLIP)
            if (logit < 0f) continue // sigmoid(logit) < MIN_SCORE
            val score = 1f / (1f + exp(-logit))
            if (score < MIN_SCORE) continue
            val base = i * VALUES_PER_ANCHOR
            val centerX = regressors.get(base) / INPUT_SIZE + anchorX[i]
            val centerY = regressors.get(base + 1) / INPUT_SIZE + anchorY[i]
            val halfWidth = regressors.get(base + 2) / INPUT_SIZE / 2f
            val halfHeight = regressors.get(base + 3) / INPUT_SIZE / 2f
            candidates += DetectedFace(
                BoundingBox(centerX - halfWidth, centerY - halfHeight, centerX + halfWidth, centerY + halfHeight),
                score
            )
        }
        candidates.sortByDescending { it.score }

        // shortcut: greedy NMS where MediaPipe blends overlapping boxes (weighted NMS); boxes jitter a
        // little more between frames. Upgrade if the overlay needs to be steadier.
        val kept = ArrayList<DetectedFace>()
        for (candidate in candidates) {
            if (kept.none { overlap(it.bounds, candidate.bounds) > MAX_OVERLAP }) kept += candidate
        }

        val padX = (1f - contentWidth) / 2f
        val padY = (1f - contentHeight) / 2f
        return kept.map { face ->
            val box = face.bounds
            face.copy(
                bounds = BoundingBox(
                    left = ((box.left - padX) / contentWidth).coerceIn(0f, 1f),
                    top = ((box.top - padY) / contentHeight).coerceIn(0f, 1f),
                    right = ((box.right - padX) / contentWidth).coerceIn(0f, 1f),
                    bottom = ((box.bottom - padY) / contentHeight).coerceIn(0f, 1f)
                )
            )
        }
    }

    /** Intersection over union. */
    private fun overlap(a: BoundingBox, b: BoundingBox): Float {
        val width = min(a.right, b.right) - max(a.left, b.left)
        val height = min(a.bottom, b.bottom) - max(a.top, b.top)
        if (width <= 0f || height <= 0f) return 0f
        val intersection = width * height
        val union = (a.right - a.left) * (a.bottom - a.top) + (b.right - b.left) * (b.bottom - b.top) - intersection
        return if (union > 0f) intersection / union else 0f
    }
}
