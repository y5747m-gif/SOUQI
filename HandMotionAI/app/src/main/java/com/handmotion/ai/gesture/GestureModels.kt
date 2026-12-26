package com.handmotion.ai.gesture

import com.google.mediapipe.tasks.components.containers.NormalizedLandmark

/**
 * Core data models for the personalized gesture engine.
 *
 * The product philosophy: HandMotion AI does NOT ship with predefined gestures.
 * Every gesture is a user-recorded sequence of 21 MediaPipe hand landmarks that
 * we turn into a scale/translation-invariant feature sequence and recognise with
 * a multi-template Dynamic Time Warping (DTW) classifier — fully offline.
 */

enum class HandSide { LEFT, RIGHT }

/** A single 21-landmark hand pose captured at one instant. */
data class RawFrame(
    val t: Long,                       // timestamp (ms)
    val hand: HandSide,
    val lm: List<NormalizedLandmark>   // exactly 21 landmarks
)

/**
 * Per-frame feature vector. Designed to be invariant to hand size and position
 * so the same gesture performed further from or closer to the camera is recognised
 * equally. Angles that live on the unit circle (palm direction, wrist velocity
 * direction) are stored as (cos, sin) so Euclidean DTW distance handles the
 * ±π wraparound correctly.
 *
 * Layout (22 floats):
 *  [0..4]   finger extension (tip→MCP distance / reference length), thumb..pinky
 *  [5..14]  joint angles (radians): thumb CMC & IP, PIP of index..pinky, MCP of index..pinky
 *  [15]     palm direction  cos   (wrist→middle-MCP)
 *  [16]     palm direction  sin
 *  [17]     wrist velocity  cos   (frame-to-frame wrist movement)
 *  [18]     wrist velocity  sin
 *  [19]     instantaneous speed   (mean landmark displacement / ref / dt, capped)
 *  [20]     pinch distance        (thumb-tip→index-tip / ref)
 *  [21]     finger spread         (mean adjacent fingertip distance / ref)
 */
data class FrameFeature(
    val fingerExt: FloatArray,   // 5
    val jointAngles: FloatArray, // 10
    val palmDirCos: Float,
    val palmDirSin: Float,
    val velDirCos: Float,
    val velDirSin: Float,
    val speed: Float,
    val pinch: Float,
    val spread: Float
) {
    fun vector(): FloatArray {
        val out = FloatArray(SIZE)
        fingerExt.copyInto(out, 0)
        jointAngles.copyInto(out, 5)
        out[15] = palmDirCos
        out[16] = palmDirSin
        out[17] = velDirCos
        out[18] = velDirSin
        out[19] = speed
        out[20] = pinch
        out[21] = spread
        return out
    }

    companion object {
        const val SIZE = 22
        fun fromVector(v: FloatArray): FrameFeature {
            require(v.size == SIZE) { "FrameFeature vector must be $SIZE long, got ${v.size}" }
            return FrameFeature(
                v.copyOfRange(0, 5),
                v.copyOfRange(5, 15),
                v[15], v[16], v[17], v[18], v[19], v[20], v[21]
            )
        }
    }

    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (javaClass != other?.javaClass) return false
        other as FrameFeature
        return fingerExt.contentEquals(other.fingerExt) &&
                jointAngles.contentEquals(other.jointAngles) &&
                palmDirCos == other.palmDirCos && palmDirSin == other.palmDirSin &&
                velDirCos == other.velDirCos && velDirSin == other.velDirSin &&
                speed == other.speed && pinch == other.pinch && spread == other.spread
    }

    override fun hashCode(): Int {
        var r = fingerExt.contentHashCode()
        r = 31 * r + jointAngles.contentHashCode()
        r = 31 * r + palmDirCos.hashCode()
        r = 31 * r + palmDirSin.hashCode()
        r = 31 * r + velDirCos.hashCode()
        r = 31 * r + velDirSin.hashCode()
        r = 31 * r + speed.hashCode()
        r = 31 * r + pinch.hashCode()
        r = 31 * r + spread.hashCode()
        return r
    }
}

/**
 * A full gesture attempt (one repetition): an ordered, time-aligned list of
 * per-frame features plus aggregate metrics used for reporting & QA.
 */
data class SequenceFeatures(
    val frames: List<FrameFeature>,
    val durationMs: Long,
    val meanSpeed: Float,
    val pathLength: Float,   // cumulative normalized landmark movement
    val refLength: Float,
    val hand: HandSide
) {
    fun vector(): List<FloatArray> = frames.map { it.vector() }
    val frameCount get() = frames.size
}

/** Configuration that controls how a single gesture is recognised. */
data class RecognitionConfig(
    val confidenceThreshold: Float = 0.70f,  // 0..1, min confidence to accept
    val requiredHand: HandSide? = null,      // null = either hand
    val dtwBandRatio: Float = 0.25f,         // Sakoe-Chiba band as fraction of length
    val distanceScale: Float = 1.0f          // higher = stricter matching
)

/**
 * The serialisable, JSON-friendly form of a trained classifier.
 * `samples` are raw per-frame feature vectors; recognition compares a live
 * sequence against every sample and takes the minimum DTW distance.
 */
data class StoredTemplate(
    val gestureId: String,
    val hand: HandSide,
    val samples: List<List<List<Float>>>,  // sample -> frame -> vector (SIZE floats)
    val refLengths: List<Float> = emptyList(),
    val durationsMs: List<Long> = emptyList(),
    val recordedAt: Long = System.currentTimeMillis()
)
