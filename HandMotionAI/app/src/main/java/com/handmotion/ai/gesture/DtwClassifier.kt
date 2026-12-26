package com.handmotion.ai.gesture


/**
 * Dynamic Time Warping classifier for variable-length gesture sequences.
 *
 * Each recorded repetition is stored as a sequence of 22-float frame vectors.
 * To recognise a live gesture we warp it against every stored sample and take
 * the minimum accumulated distance — this is the "personalised classifier" that
 * is trained simply by recording 3-5 repetitions of the user's own movement.
 *
 * A Sakoe-Chiba band keeps it fast (O(n·band)) and prevents pathological
 * alignments between very different-length sequences.
 */
object DtwClassifier {

    /**
     * Per-dimension weights applied inside the DTW cost. Joint angles are noisy
     * when fingers are nearly straight or fully curled (acos amplifies jitter),
     * so they count for less than geometry that is stable everywhere.
     * Order must match FrameFeature.vector(): 5 ext, 10 angles, 2 palm,
     * 2 vel, speed, pinch, spread.
     */
    private val DIM_WEIGHTS = floatArrayOf(
        1f, 1f, 1f, 1f, 1f,          // finger extensions
        0.35f, 0.35f, 0.35f, 0.35f, 0.35f, 0.35f, 0.35f, 0.35f, 0.35f, 0.35f,
        1f, 1f,                      // palm direction (cos, sin)
        1.2f, 1.2f,                  // wrist velocity direction — separates swipe directions
        0.8f,                        // speed
        1.2f,                        // pinch distance
        1f                           // finger spread
    )

    private fun weightedL2(a: FloatArray, b: FloatArray): Float {
        var s = 0f
        for (i in a.indices) {
            val w = if (i < DIM_WEIGHTS.size) DIM_WEIGHTS[i] else 1f
            val d = (a[i] - b[i]) * w
            s += d * d
        }
        return kotlin.math.sqrt(s)
    }

    /**
     * @return normalised DTW distance (cost divided by warping-path length).
     *         Lower is more similar. NaN if either sequence is empty.
     */
    fun distance(a: List<FloatArray>, b: List<FloatArray>, bandRatio: Float = 0.25f): Float {
        val n = a.size; val m = b.size
        if (n == 0 || m == 0) return Float.NaN
        val band = maxOf(0, (bandRatio * minOf(n, m)).toInt())

        // dp[i][j] = cost to align a[0..i) with b[0..j)
        val INF = Float.POSITIVE_INFINITY
        val dp = Array(n + 1) { FloatArray(m + 1) { INF } }
        dp[0][0] = 0f

        for (i in 1..n) {
            val jLow = maxOf(1, i - band)
            val jHigh = minOf(m, i + band)
            for (j in jLow..jHigh) {
                val cost = weightedL2(a[i - 1], b[j - 1])
                val best = minOf(dp[i - 1][j], dp[i][j - 1], dp[i - 1][j - 1])
                dp[i][j] = cost + best
            }
        }
        val total = dp[n][m]
        // Normalise by the warping path length (n+m) so absolute length does not dominate.
        return total / (n + m)
    }

    /**
     * Map a normalised DTW distance to a 0..1 confidence using a soft, monotonic
     * transform. `scale` lets a gesture be stricter (higher) or looser (lower).
     */
    fun toConfidence(d: Float, scale: Float = 1.0f): Float {
        if (d.isNaN() || d < 0f) return 0f
        return 1f / (1f + scale * d)
    }

    /** Convenience: aligned cost matrix for visualisation / debugging (optional). */
    fun align(a: List<FloatArray>, b: List<FloatArray>, bandRatio: Float = 0.25f): Array<FloatArray> {
        val n = a.size; val m = b.size
        val band = maxOf(0, (bandRatio * minOf(n, m)).toInt())
        val INF = Float.POSITIVE_INFINITY
        val dp = Array(n + 1) { FloatArray(m + 1) { INF } }
        dp[0][0] = 0f
        for (i in 1..n) {
            val jLow = maxOf(1, i - band)
            val jHigh = minOf(m, i + band)
            for (j in jLow..jHigh) {
                val cost = weightedL2(a[i - 1], b[j - 1])
                dp[i][j] = cost + minOf(dp[i - 1][j], dp[i][j - 1], dp[i - 1][j - 1])
            }
        }
        return dp
    }
}
