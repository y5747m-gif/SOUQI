package com.handmotion.ai.gesture

import android.content.Context
import android.graphics.Bitmap
import com.google.mediapipe.framework.image.BitmapImageBuilder
import com.google.mediapipe.framework.image.MPImage
import com.google.mediapipe.tasks.components.containers.NormalizedLandmark
import com.google.mediapipe.tasks.core.BaseOptions
import com.google.mediapipe.tasks.core.Delegate
import com.google.mediapipe.tasks.vision.handlandmarker.HandLandmarker

/**
 * Thin wrapper around MediaPipe Tasks-Vision HandLandmarker.
 *
 * Runs fully on-device (CPU/GPU delegate). Given a camera frame it returns the
 * 21 hand landmarks plus the detected hand side. The rest of the app (recording,
 * recognition) is built on top of this single primitive — we never depend on any
 * predefined gesture; only on the raw landmarks the user moves their hand through.
 */
class HandLandmarkerHelper(private val context: Context) {

    private var landmarker: HandLandmarker? = null
    var errorListener: ((String) -> Unit)? = null

    data class Detection(
        val landmarks: List<NormalizedLandmark>,  // 21
        val hand: HandSide,
        val score: Float
    )

    /** Load the bundled model. Returns false (and reports via errorListener) on failure. */
    fun init(modelAsset: String = "hand_landmarker.task", useGpu: Boolean = true): Boolean {
        return try {
            val base = BaseOptions.builder()
                .setModelAssetPath(modelAsset)
                .setDelegate(if (useGpu) Delegate.GPU else Delegate.CPU)
                .build()
            val options = HandLandmarker.HandLandmarkerOptions.builder()
                .setBaseOptions(base)
                .setRunningMode(HandLandmarker.RUNNING_MODE_VIDEO)
                .setNumHands(1)
                .setMinHandDetectionConfidence(0.5f)
                .setMinHandPresenceConfidence(0.5f)
                .setMinTrackingConfidence(0.5f)
                .build()
            landmarker = HandLandmarker.createFromOptions(context, options)
            true
        } catch (e: Exception) {
            errorListener?.invoke(e.message ?: "HandLandmarker init failed")
            false
        }
    }

    fun isReady() = landmarker != null

    fun detect(bitmap: Bitmap, timestampMs: Long): Detection? =
        detect(BitmapImageBuilder(bitmap).build(), timestampMs)

    private fun detect(mpImage: MPImage, timestampMs: Long): Detection? {
        val lm = landmarker ?: return null
        return try {
            val result = lm.detectForVideo(mpImage, timestampMs)
            if (result.landmarks().isEmpty()) return null
            val lms = result.landmarks()[0]
            val handed = result.handednesses().firstOrNull()?.firstOrNull()
            val name = handed?.categoryName()?.lowercase() ?: "right"
            val side = if (name.contains("left")) HandSide.LEFT else HandSide.RIGHT
            Detection(lms, side, handed?.score() ?: 1f)
        } catch (e: Exception) {
            null
        }
    }

    fun close() {
        landmarker?.close()
        landmarker = null
    }
}
