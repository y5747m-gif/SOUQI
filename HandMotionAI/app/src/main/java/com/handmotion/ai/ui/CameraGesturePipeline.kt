package com.handmotion.ai.ui

import android.content.Context
import android.Manifest
import android.content.pm.PackageManager
import android.graphics.Bitmap
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.ImageProxy
import androidx.camera.core.Preview
import androidx.camera.core.PreviewView
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.core.content.ContextCompat
import androidx.lifecycle.LifecycleOwner
import com.handmotion.ai.gesture.HandLandmarkerHelper
import java.util.concurrent.Executors

/**
 * Shared CameraX wiring: PreviewView + RGBA analysis stream feeding the
 * MediaPipe hand landmarker. Converts each frame to a Bitmap and reports the
 * detected hand (if any) on the analyzer thread.
 */
object CameraGesturePipeline {

    private val analysisExecutor = Executors.newSingleThreadExecutor()

    fun bind(
        context: Context,
        lifecycleOwner: LifecycleOwner,
        previewView: PreviewView?,      // null for headless (service) use
        overlay: SkeletonOverlayView?,
        helper: HandLandmarkerHelper,
        onDetection: (HandLandmarkerHelper.Detection?, Long) -> Unit
    ) {
        val cameraProviderFuture = ProcessCameraProvider.getInstance(context)
        cameraProviderFuture.addListener({
            try {
                val provider = cameraProviderFuture.get()
                val preview = previewView?.let {
                    Preview.Builder().build().also { p -> p.setSurfaceProvider(it.surfaceProvider) }
                }
                // RGBA_8888 gives us a Bitmap without YUV->NV21 conversion code.
                val analysis = ImageAnalysis.Builder()
                    .setOutputImageFormat(ImageAnalysis.OUTPUT_IMAGE_FORMAT_RGBA_8888)
                    .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
                    .build()
                var frameIndex = 0L
                analysis.setAnalyzer(analysisExecutor) { proxy ->
                    frameIndex++
                    // Throttle to ~15 fps to keep CPU reasonable.
                    if (frameIndex % 2L != 0L) { proxy.close(); return@setAnalyzer }
                    val bitmap = proxy.toRgbaBitmap()?.let {
                        rotateBitmap(it, proxy.imageInfo.rotationDegrees)
                    }
                    val ts = proxy.imageInfo.timestamp / 1_000_000L
                    val rot = proxy.imageInfo.rotationDegrees
                    val aspect = if (rot == 90 || rot == 270) proxy.height.toFloat() / proxy.width else proxy.width.toFloat() / proxy.height
                    overlay?.frameAspect = aspect
                    proxy.close()
                    if (bitmap == null) { onDetection(null, ts); return@setAnalyzer }
                    val detection = helper.detect(bitmap, ts)
                    onDetection(detection, ts)
                }
                provider.unbindAll()
                val selector = CameraSelector.DEFAULT_FRONT_CAMERA
                if (preview != null) {
                    provider.bindToLifecycle(lifecycleOwner, selector, preview, analysis)
                } else {
                    provider.bindToLifecycle(lifecycleOwner, selector, analysis)
                }
                overlay?.let {
                    // Front camera preview is mirrored — mirror the overlay to match what the user sees.
                    it.scaleX = -1f
                }
            } catch (e: Exception) {
                onDetection(null, -1L)
            }
        }, ContextCompat.getMainExecutor(context))
    }

    fun hasCameraPermission(context: Context): Boolean =
        ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) ==
            PackageManager.PERMISSION_GRANTED

    /** Convert an RGBA_8888 ImageProxy plane to a Bitmap. */
    private fun ImageProxy.toRgbaBitmap(): Bitmap? {
        val plane = planes.firstOrNull() ?: return null
        val buffer = plane.buffer
        val pixelStride = plane.pixelStride
        val rowStride = plane.rowStride
        val width = width
        val height = height
        val rowPadding = maxOf(0, rowStride - pixelStride * width)
        return try {
            val bmp = Bitmap.createBitmap(width + rowPadding / pixelStride, height, Bitmap.Config.ARGB_8888)
            buffer.rewind()
            bmp.copyPixelsFromBuffer(buffer)
            if (rowPadding == 0) bmp
            else Bitmap.createBitmap(bmp, 0, 0, width, height)
        } catch (e: Exception) {
            null
        }
    }

    // RGBA conversion helpers below keep the file self-contained.
    private fun rotateBitmap(bitmap: Bitmap, rotationDegrees: Int): Bitmap {
        if (rotationDegrees == 0) return bitmap
        val matrix = android.graphics.Matrix().apply { postRotate(rotationDegrees.toFloat()) }
        return Bitmap.createBitmap(bitmap, 0, 0, bitmap.width, bitmap.height, matrix, true)
    }
}
