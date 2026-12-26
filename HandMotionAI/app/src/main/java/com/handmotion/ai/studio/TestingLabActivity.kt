package com.handmotion.ai.studio

import android.Manifest
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.camera.core.PreviewView
import androidx.lifecycle.lifecycleScope
import com.google.android.material.button.MaterialButton
import com.handmotion.ai.HandMotionApplication
import com.handmotion.ai.R
import com.handmotion.ai.gesture.HandFeatureExtractor
import com.handmotion.ai.gesture.HandLandmarkerHelper
import com.handmotion.ai.gesture.HandSide
import com.handmotion.ai.gesture.RawFrame
import com.handmotion.ai.gesture.Recognizer
import com.handmotion.ai.ui.CameraGesturePipeline
import com.handmotion.ai.ui.SkeletonOverlayView
import com.handmotion.ai.ui.UiKit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Testing Lab for already-saved gestures. Pick a gesture from the library,
 * then attempt it repeatedly. The lab reports honest numbers: hits, false
 * detections (another gesture fired), rejected attempts, latency — never a
 * "100% accurate" promise based on the training samples.
 *
 * Launched with an optional `gestureId` extra (null = show a picker of all gestures).
 */
class TestingLabActivity : AppCompatActivity() {

    companion object {
        const val EXTRA_GESTURE_ID = "gestureId"
        private const val TEST_WINDOW_FRAMES = 45
        private const val TEST_DEBOUNCE_MS = 600L
    }

    private val helper by lazy { HandLandmarkerHelper(this) }
    private val handler = Handler(Looper.getMainLooper())

    private lateinit var titleView: TextView
    private lateinit var previewView: PreviewView
    private lateinit var overlay: SkeletonOverlayView
    private lateinit var statsView: TextView
    private lateinit var holdBadge: TextView
    private lateinit var testButton: MaterialButton

    private var expectedId: String? = null
    private var expectedName: String = ""
    private var testing = false
    private var recognizer = Recognizer()
    private lateinit var lab: TestingLab
    private val rawWindow = ArrayDeque<RawFrame>(TEST_WINDOW_FRAMES)
    private var lastAttemptAt = 0L

    private val permissionsLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted -> if (granted) startCamera() else toast("Camera permission is required") }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(buildUi())

        if (!helper.init()) toast("Hand model not loaded — record a gesture once model is present")

        expectedId = intent?.getStringExtra(EXTRA_GESTURE_ID)
        lab = TestingLab(expectedId ?: "")

        lifecycleScope.launch {
            reloadRecognizer()
        }
        if (CameraGesturePipeline.hasCameraPermission(this)) startCamera()
        else permissionsLauncher.launch(Manifest.permission.CAMERA)
    }

    override fun onDestroy() {
        helper.close()
        super.onDestroy()
    }

    private suspend fun reloadRecognizer() {
        val app = HandMotionApplication.get(this)
        recognizer = Recognizer()
        app.repository.loadIntoRecognizer(recognizer)
        val target = expectedId?.let { withContext(Dispatchers.IO) { app.repository.getGesture(it) } }
            ?: withContext(Dispatchers.IO) { app.repository.listGestures().firstOrNull() }
        expectedId = target?.id
        expectedName = target?.name ?: "No saved gestures yet"
        lab = TestingLab(expectedId ?: "")
        withContext(Dispatchers.Main) {
            titleView.setText(if (target == null) expectedName else "Testing: $expectedName")
            statsView.setText(if (target == null) "Record your first gesture in the Studio, then come back here."
            else "Attempts: 0 · hits 0 · false 0 · rejected 0\nPerform the gesture, then wait ~1 s between reps.")
        }
    }

    private fun buildUi(): android.view.View {
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(UiKit.color(this@TestingLabActivity, R.color.ink))
        }

        val previewFrame = android.widget.FrameLayout(this).apply {
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, UiKit.dp(this@TestingLabActivity, 280f))
        }
        val preview = PreviewView(this).apply { scaleType = PreviewView.ScaleType.FILL_CENTER }
        overlay = SkeletonOverlayView(this)
        holdBadge = TextView(this).apply {
            setText("Camera on — press Start testing")
            setTextColor(0xFFFFFFFF.toInt())
            setBackgroundColor(0x66000000)
            setPadding(16, 6, 16, 6)
        }
        previewFrame.addView(preview, ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
        previewFrame.addView(overlay, ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
        previewFrame.addView(holdBadge, android.widget.FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT,
            Gravity.TOP or Gravity.START).apply { setMargins(12, 12, 0, 0) })
        root.addView(previewFrame)

        val column = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(UiKit.dp(this@TestingLabActivity, 20f), UiKit.dp(this@TestingLabActivity, 16f), UiKit.dp(this@TestingLabActivity, 20f), UiKit.dp(this@TestingLabActivity, 24f))
        }
        root.addView(column, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))

        column.addView(TextView(this).apply {
            setText("Gesture Testing Lab")
            setTextSize(24f)
            setTextColor(UiKit.color(this@TestingLabActivity, R.color.text_primary))
            setTypeface(typeface, android.graphics.Typeface.BOLD)
        })
        titleView = TextView(this).apply {
            setText("Loading…")
            setTextSize(16f)
            setTextColor(UiKit.color(this@TestingLabActivity, R.color.accent_soft))
            setPadding(0, 8, 0, 12)
        }
        column.addView(titleView)

        testButton = UiKit.accentButton(this, "Start testing") { toggleTesting() }
        column.addView(testButton)

        statsView = TextView(this).apply {
            setTextColor(UiKit.color(this@TestingLabActivity, R.color.text_primary))
            setTextSize(13f)
            setPadding(0, 16, 0, 0)
        }
        column.addView(statsView)

        column.addView(UiKit.bodyText(this,
            "Honest metrics, always: accuracy counts only live attempts you perform now. Confidence thresholds, speed, distance, lighting and hand side all change the result — a gesture that works 9/10 here is not guaranteed forever.",
            11f))
        return root
    }

    private fun toggleTesting() {
        if (expectedId == null) { toast("No saved gesture selected"); return }
        testing = !testing
        rawWindow.clear()
        if (testing) {
            lab.clear()
            testButton.setText("Stop testing")
            holdBadge.setText("Testing…")
        } else {
            testButton.setText("Start testing")
            holdBadge.setText("Camera on")
        }
    }

    private fun startCamera() {
        CameraGesturePipeline.bind(this, this, previewView, overlay, helper) { detection, ts ->
            handler.post { onDetection(detection, ts) }
        }
    }

    private fun onDetection(detection: HandLandmarkerHelper.Detection?, ts: Long) {
        overlay.setLandmarks(detection?.landmarks)
        overlay.handednessLabel = detection?.let { if (it.hand == HandSide.LEFT) "LEFT" else "RIGHT" }
        if (detection == null || !testing) return
        rawWindow.addLast(RawFrame(ts, detection.hand, detection.landmarks))
        while (rawWindow.size > TEST_WINDOW_FRAMES) rawWindow.removeFirst()
        maybeRecognize(ts)
    }

    private fun maybeRecognize(ts: Long) {
        if (ts - lastAttemptAt < TEST_DEBOUNCE_MS) return
        val frames = rawWindow.toList()
        if (frames.size < 20) return
        val first = frames.first(); val last = frames.last()
        val travel = HandFeatureExtractor.distance(first.lm[9], last.lm[9])
        if (travel < 0.08f && frames.size < TEST_WINDOW_FRAMES) return
        val seq = try {
            HandFeatureExtractor.buildSequence(frames)
        } catch (e: Exception) { return }
        val result = recognizer.recognize(seq)
        lastAttemptAt = ts
        lab.record(result)
        val s = lab.summary(result.best?.name)
        statsView.setText(
            "Expected: $expectedName\n" +
                "Detected: ${result.best?.name ?: "nothing above threshold"} (${"%.0f".format((result.best?.confidence ?: 0f) * 100)}%)\n" +
                "Attempts: ${s.attempts} · hits ${s.hits} · false ${s.falseDetections} · rejected ${s.rejected}\n" +
                "Accuracy on test attempts: ${"%.0f".format(s.accuracy * 100)}% — never a 100% guarantee\n" +
                "Avg latency ${s.avgLatencyMs} ms · max ${s.maxLatencyMs} ms"
        )
    }

    private fun toast(msg: String) = Toast.makeText(this, msg, Toast.LENGTH_LONG).show()
}
