package com.handmotion.ai.ui

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.util.AttributeSet
import android.view.View
import com.google.mediapipe.tasks.components.containers.NormalizedLandmark

/**
 * Real-time 21-landmark hand skeleton overlay. Drawn on top of the camera
 * preview: circle for each landmark, polyline for the five fingers, plus
 * palm outline. Colour comes from the activity (green = hand detected,
 * red = mis-tracked / wrong hand).
 */
class SkeletonOverlayView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null
) : View(context, attrs) {

    private var landmarks: List<NormalizedLandmark>? = null
    private var drawWireframe = true
    private val dotColor = Color.parseColor("#7C5CFF")
    private val wristColor = Color.parseColor("#22D3A7")

    private val linePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#7C5CFF")
        style = Paint.Style.STROKE
        strokeWidth = 8f
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
    }
    private val dotPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = dotColor
        style = Paint.Style.FILL
    }
    private val wristPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = wristColor
        style = Paint.Style.FILL
    }
    private val labelPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.WHITE
        textSize = 42f
        isFakeBoldText = true
    }

    private val fingerChains = listOf(
        listOf(0, 1, 2, 3, 4),      // thumb
        listOf(0, 5, 6, 7, 8),      // index
        listOf(0, 9, 10, 11, 12),   // middle
        listOf(0, 13, 14, 15, 16),  // ring
        listOf(0, 17, 18, 19, 20)   // pinky
    )
    private val palmOutline = listOf(0, 5, 9, 13, 17, 0)

    var handednessLabel: String? = null
    /** frameWidth/frameHeight of the analysed frame after rotation (e.g. 0.75 for portrait). */
    var frameAspect: Float = -1f

    fun setLandmarks(lms: List<NormalizedLandmark>?) {
        landmarks = lms
        invalidate()
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val lms = landmarks ?: return
        if (lms.size != 21) return

        val w = width.toFloat()
        val h = height.toFloat()

        // Map normalized frame coords into the center-cropped FILL_CENTER content area.
        var offsetX = 0f
        var offsetY = 0f
        var contentW = w
        var contentH = h
        val fa = frameAspect
        if (fa > 0f && fa.isFinite()) {
            val viewAspect = w / h
            if (viewAspect > fa) {
                // View wider than frame → fill width, crop vertically.
                contentW = w
                contentH = w / fa
                offsetY = (h - contentH) / 2f
            } else {
                // View narrower/taller → fill height, crop horizontally.
                contentH = h
                contentW = h * fa
                offsetX = (w - contentW) / 2f
            }
        }
        val pts = lms.map { floatArrayOf(offsetX + it.x() * contentW, offsetY + it.y() * contentH) }

        if (drawWireframe) {
            for (chain in fingerChains) {
                for (i in 0 until chain.size - 1) {
                    canvas.drawLine(
                        pts[chain[i]][0], pts[chain[i]][1],
                        pts[chain[i + 1]][0], pts[chain[i + 1]][1], linePaint
                    )
                }
            }
            for (i in 0 until palmOutline.size - 1) {
                canvas.drawLine(
                    pts[palmOutline[i]][0], pts[palmOutline[i]][1],
                    pts[palmOutline[i + 1]][0], pts[palmOutline[i + 1]][1], linePaint
                )
            }
        }
        for (i in pts.indices) {
            val radius = if (i == 0) 14f else 10f
            canvas.drawCircle(pts[i][0], pts[i][1], radius, if (i == 0) wristPaint else dotPaint)
        }
        handednessLabel?.let { canvas.drawText(it, 24f, 60f, labelPaint) }
    }
}
