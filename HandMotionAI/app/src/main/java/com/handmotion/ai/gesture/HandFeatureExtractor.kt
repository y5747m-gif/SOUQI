package com.handmotion.ai.gesture

import com.google.mediapipe.tasks.components.containers.NormalizedLandmark
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Turns raw 21-landmark hand poses into a scale- and translation-invariant
 * feature sequence. Translation is removed by subtracting the wrist; scale is
 * removed by dividing by the wrist→middle-MCP reference length.
 */
object HandFeatureExtractor {

    const val WRIST = 0
    // MediaPipe Hands landmark indices (thumb..pinky).
    private val FINGER_TIP = intArrayOf(4, 8, 12, 16, 20)
    private val FINGER_MCP = intArrayOf(2, 5, 9, 13, 17)
    private val FINGER_PIP = intArrayOf(3, 6, 10, 14, 18)
    private val FINGER_DIP = intArrayOf(4, 7, 11, 15, 19)

    /**
     * Build a full feature sequence from raw frames (already 21 landmarks each).
     * An exponential moving average (alpha = SMOOTH_ALPHA) is applied to landmark
     * coordinates before feature extraction. This kills per-frame jitter that
     * otherwise dominates frame-to-frame deltas (velocity direction and speed),
     * while barely affecting sustained pose changes.
     */
    const val SMOOTH_ALPHA = 0.55f

    fun buildSequence(frames: List<RawFrame>): SequenceFeatures {
        require(frames.isNotEmpty()) { "Cannot build a sequence from 0 frames" }
        val hand = frames.first().hand
        var smoothed: List<FloatArray>? = null
        var prevWrist: FloatArray? = null
        var prevT = frames.first().t
        var cumPath = 0f
        var speedSum = 0f
        var speedCount = 0
        val out = ArrayList<FrameFeature>(frames.size)

        for ((i, f) in frames.withIndex()) {
            val rawPts = f.lm.map { p -> floatArrayOf(p.x(), p.y()) }
            val pts = smoothed?.let { prev ->
                rawPts.mapIndexed { k, p ->
                    floatArrayOf(
                        SMOOTH_ALPHA * p[0] + (1 - SMOOTH_ALPHA) * prev[k][0],
                        SMOOTH_ALPHA * p[1] + (1 - SMOOTH_ALPHA) * prev[k][1]
                    )
                }
            } ?: rawPts
            smoothed = pts
            val ref = maxOf(1e-4f, hypot(pts[9][0] - pts[WRIST][0], pts[9][1] - pts[WRIST][1]))
            val wrist = pts[WRIST]
            // Wrist-relative, scale-normalised 2D coordinates.
            val n = pts.map { p -> floatArrayOf((p[0] - wrist[0]) / ref, (p[1] - wrist[1]) / ref) }

            val fingerExt = FloatArray(5) { k ->
                val tip = n[FINGER_TIP[k]]; val mcp = n[FINGER_MCP[k]]
                hypot(tip[0] - mcp[0], tip[1] - mcp[1])
            }
            val jointAngles = FloatArray(10) {
                when (it) {
                    0 -> angle(n[WRIST], n[2], n[3])     // thumb CMC
                    1 -> angle(n[2], n[3], n[4])         // thumb IP
                    in 2..5 -> {
                        val f = it - 2
                        angle(n[FINGER_MCP[f]], n[FINGER_PIP[f]], n[FINGER_DIP[f]])
                    }
                    else -> {
                        val f = it - 6
                        angle(n[WRIST], n[FINGER_MCP[f]], n[FINGER_PIP[f]])
                    }
                }
            }
            val middleMcp = n[9]
            // Wrist is the local origin after normalization, so palm direction is simply
            // the angle of the wrist→middle-MCP vector.
            val palmDir = atan2(middleMcp[1], middleMcp[0])

            val pinch = hypot(n[4][0] - n[8][0], n[4][1] - n[8][1])
            var spread = 0f
            for (k in 0..3) {
                spread += hypot(n[FINGER_TIP[k]][0] - n[FINGER_TIP[k + 1]][0],
                                n[FINGER_TIP[k]][1] - n[FINGER_TIP[k + 1]][1])
            }
            spread /= 4f

            // Wrist velocity direction & speed (wrist-relative frame to frame).
            var velDir = 0f
            var speed = 0f
            if (prevWrist != null && i > 0) {
                val dt = maxOf(1f, (f.t - prevT).toFloat()) / 1000f
                val dx = (wrist[0] - prevWrist!![0]) / ref
                val dy = (wrist[1] - prevWrist!![1]) / ref
                velDir = atan2(dy, dx)
                val disp = hypot(dx, dy)
                speed = (disp / dt).coerceIn(0f, 3f)
                cumPath += disp
                speedSum += speed; speedCount++
            }
            prevWrist = floatArrayOf(wrist[0], wrist[1])
            prevT = f.t

            out.add(FrameFeature(
                fingerExt = fingerExt,
                jointAngles = jointAngles,
                palmDirCos = cos(palmDir),
                palmDirSin = sin(palmDir),
                velDirCos = if (i == 0) 1f else cos(velDir),
                velDirSin = if (i == 0) 0f else sin(velDir),
                speed = speed,
                pinch = pinch,
                spread = spread
            ))
        }

        val durMs = frames.last().t - frames.first().t
        val meanSpeed = if (speedCount > 0) speedSum / speedCount else 0f
        return SequenceFeatures(
            frames = out,
            durationMs = durMs,
            meanSpeed = meanSpeed,
            pathLength = cumPath,
            refLength = refLength(frames.first().lm),
            hand = hand
        )
    }

    fun refLength(lm: List<NormalizedLandmark>): Float {
        val w = lm[WRIST]; val m = lm[9]
        return maxOf(1e-4f, hypot(m.x() - w.x(), m.y() - w.y()))
    }

    private fun vec(p: NormalizedLandmark) = floatArrayOf(p.x(), p.y())
    /** Interior angle (radians) at `b` formed by a-b-c. */
    private fun angle(a: FloatArray, b: FloatArray, c: FloatArray): Float {
        val v1x = a[0] - b[0]; val v1y = a[1] - b[1]
        val v2x = c[0] - b[0]; val v2y = c[1] - b[1]
        val d1 = hypot(v1x, v1y); val d2 = hypot(v2x, v2y)
        if (d1 < 1e-6f || d2 < 1e-6f) return 0f
        var cosA = (v1x * v2x + v1y * v2y) / (d1 * d2)
        cosA = cosA.coerceIn(-1f, 1f)
        return kotlin.math.acos(cosA)
    }

    fun distance(a: NormalizedLandmark, b: NormalizedLandmark) =
        hypot(a.x() - b.x(), a.y() - b.y())

    fun angleBetween(a: NormalizedLandmark, b: NormalizedLandmark, c: NormalizedLandmark): Float =
        angle(vec(a), vec(b), vec(c))

    /** 2D direction (radians) from a→b. */
    fun direction(a: NormalizedLandmark, b: NormalizedLandmark): Float =
        atan2(b.y() - a.y(), b.x() - a.x())

    fun l2(a: FloatArray, b: FloatArray): Float {
        var s = 0f
        for (i in a.indices) { val d = a[i] - b[i]; s += d * d }
        return sqrt(s)
    }
}
