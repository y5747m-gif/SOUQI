package com.handmotion.ai.studio

import com.handmotion.ai.gesture.Recognizer

/**
 * Statistics collector for the Gesture Testing Lab.
 *
 * The spec is explicit: never claim 100% accuracy from training samples alone.
 * So the lab separates "training accuracy" from "live test accuracy" and reports
 * honest numbers: how many test attempts detected the expected gesture, how many
 * produced a false detection (a different gesture fired), how many were rejected
 * (no gesture recognized), and recognition latency.
 */
class TestingLab(expectedGestureId: String) {

    enum class AttemptKind { HIT, FALSE_DETECTION, REJECTED }

    data class Attempt(
        val kind: AttemptKind,
        val detectedId: String?,
        val confidence: Float,
        val distance: Float,
        val latencyMs: Long
    )

    data class Summary(
        val attempts: Int,
        val hits: Int,
        val falseDetections: Int,
        val rejected: Int,
        val accuracy: Float,            // hits / attempts, 0 when no attempts yet
        val falseDetectionRate: Float,
        val avgLatencyMs: Long,
        val maxLatencyMs: Long,
        val minConfidence: Float,
        val lastDetectedName: String?
    )

    private val expected = expectedGestureId
    private val attempts = ArrayList<Attempt>()

    fun record(result: Recognizer.RecognitionResult?) {
        val attempt = if (result == null || result.best == null) {
            val top = result?.ranked?.firstOrNull()
            Attempt(AttemptKind.REJECTED, top?.gestureId, top?.confidence ?: 0f,
                top?.distance ?: Float.NaN, result?.latencyMs ?: 0L)
        } else if (result.best!!.gestureId == expected) {
            Attempt(AttemptKind.HIT, result.best!!.gestureId, result.best!!.confidence,
                result.best!!.distance, result.latencyMs)
        } else {
            Attempt(AttemptKind.FALSE_DETECTION, result.best!!.gestureId, result.best!!.confidence,
                result.best!!.distance, result.latencyMs)
        }
        attempts.add(attempt)
    }

    fun summary(lastDetectedName: String?): Summary {
        val n = attempts.size
        if (n == 0) {
            return Summary(0, 0, 0, 0, 0f, 0f, 0L, 0L, 1f, lastDetectedName)
        }
        val hits = attempts.count { it.kind == AttemptKind.HIT }
        val falses = attempts.count { it.kind == AttemptKind.FALSE_DETECTION }
        val rejected = n - hits - falses
        val latencies = attempts.map { it.latencyMs }
        return Summary(
            attempts = n,
            hits = hits,
            falseDetections = falses,
            rejected = rejected,
            accuracy = hits.toFloat() / n,
            falseDetectionRate = falses.toFloat() / n,
            avgLatencyMs = latencies.average().toLong(),
            maxLatencyMs = latencies.max(),
            minConfidence = attempts.filter { it.kind == AttemptKind.HIT }.minOfOrNull { it.confidence } ?: 0f,
            lastDetectedName = lastDetectedName
        )
    }

    fun clear() = attempts.clear()

    fun size() = attempts.size
}
