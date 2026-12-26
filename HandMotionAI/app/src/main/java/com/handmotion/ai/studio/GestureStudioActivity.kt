package com.handmotion.ai.studio

import android.Manifest
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.View
import android.view.ViewGroup
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.SeekBar
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.camera.core.PreviewView
import androidx.lifecycle.lifecycleScope
import com.google.android.material.button.MaterialButton
import com.handmotion.ai.HandMotionApplication
import com.handmotion.ai.R
import com.handmotion.ai.action.ActionDispatcher
import com.handmotion.ai.action.ActionType

import com.handmotion.ai.gesture.HandFeatureExtractor
import com.handmotion.ai.gesture.HandLandmarkerHelper
import com.handmotion.ai.gesture.HandSide
import com.handmotion.ai.gesture.RawFrame
import com.handmotion.ai.gesture.Recognizer
import com.handmotion.ai.gesture.RecordingSession
import com.handmotion.ai.ui.ActionPicker
import com.handmotion.ai.ui.CameraGesturePipeline
import com.handmotion.ai.ui.SkeletonOverlayView
import com.handmotion.ai.ui.UiKit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.UUID

/**
 * The Gesture Studio — the core of the product.
 *
 * Workflow:
 *   1. Click "Create New Gesture".            -> this screen, name & hand & confidence
 *   2. Open the live camera.                   -> CameraX preview + real-time skeleton
 *   3. Click "Start Recording".                -> captures a sample
 *   4-6. Perform any hand movement; we record  -> 21 landmarks / frame + features
 *        the landmark sequence, angles, distances,
 *        direction, speed and duration.
 *   7. Repeat 3-5 times.                       -> up to MAX_SAMPLES repetitions
 *   8. Analyze all recorded samples.            -> stats text under the capture button
 *   9. Train/configure a personal classifier.   -> multi-template DTW (per-gesture)
 *  10. Show a recognition preview.              -> the Testing Lab, live stats
 *  11. Save the gesture.                        -> persisted in Room; action bound
 */
class GestureStudioActivity : AppCompatActivity() {

    companion object {
        const val MAX_SAMPLES = 5
        const val MIN_SAMPLES = 3
        private const val MAX_SAMPLE_MS = 8000L
        private const val TEST_WINDOW_FRAMES = 45
        private const val TEST_DEBOUNCE_MS = 700L
    }

    private lateinit var previewView: PreviewView
    private lateinit var overlay: SkeletonOverlayView
    private lateinit var handHint: TextView
    private lateinit var recordButton: MaterialButton
    private lateinit var analyzeText: TextView
    private lateinit var sampleDots: TextView
    private lateinit var nameField: EditText
    private lateinit var actionSummary: TextView
    private lateinit var saveButton: android.widget.Button
    private lateinit var testButton: android.widget.Button
    private lateinit var statsText: TextView
    private lateinit var confidenceLabel: TextView
    private lateinit var handButtons: Map<String, MaterialButton>

    private val helper by lazy { HandLandmarkerHelper(this) }
    private val handler = Handler(Looper.getMainLooper())
    private var requiredHand: HandSide? = null
    private var confidence = 0.70f
    private var selectedAction: ActionType = ActionType.NONE
    private var selectedActionConfig: String = "{}"
    private var session: RecordingSession? = null
    private var capturing = false
    private var sampleTimer: Runnable? = null

    // Testing-lab state
    private var testing = false
    private val rawWindow = ArrayDeque<RawFrame>(TEST_WINDOW_FRAMES)
    private var lastAttemptAt = 0L
    private var testRecognizer: Recognizer? = null
    private lateinit var testGestureId: String
    private lateinit var testingLab: TestingLab

    private val permissionsLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted -> if (granted) startCamera() else toast("Camera permission is required to record gestures") }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        testGestureId = "candidate-${UUID.randomUUID()}"
        setContentView(buildUi())
        if (!helper.init()) {
            toast("Hand model not loaded — see the model banner on the home screen")
        }
        if (CameraGesturePipeline.hasCameraPermission(this)) startCamera()
        else permissionsLauncher.launch(Manifest.permission.CAMERA)
    }

    override fun onDestroy() {
        sampleTimer?.let { handler.removeCallbacks(it) }
        helper.close()
        super.onDestroy()
    }

    // ------------------------------------------------------------------ UI

    private fun buildUi(): View {
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(UiKit.color(this@GestureStudioActivity, R.color.ink))
        }

        // Camera preview area (fixed height) with the skeleton overlay.
        val previewFrame = android.widget.FrameLayout(this).apply {
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, UiKit.dp(this@GestureStudioActivity, 300f))
        }
        previewView = PreviewView(this).apply { scaleType = PreviewView.ScaleType.FILL_CENTER }
        overlay = SkeletonOverlayView(this)
        handHint = TextView(this).apply {
            setText("Show your hand")
            setTextColor(0xFFFFFFFF.toInt())
            setBackgroundColor(0x66000000)
            setPadding(16, 6, 16, 6)
        }
        previewFrame.addView(previewView, ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
        previewFrame.addView(overlay, ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
        previewFrame.addView(handHint, android.widget.FrameLayout.LayoutParams(
            android.view.ViewGroup.LayoutParams.WRAP_CONTENT,
            android.view.ViewGroup.LayoutParams.WRAP_CONTENT,
            android.view.Gravity.TOP or android.view.Gravity.START
        ).apply { setMargins(12, 12, 0, 0) })
        root.addView(previewFrame)

        val scroll = android.widget.ScrollView(this).apply {
            layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f)
        }
        val column = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(UiKit.dp(this@GestureStudioActivity, 20f), UiKit.dp(this@GestureStudioActivity, 16f), UiKit.dp(this@GestureStudioActivity, 20f), UiKit.dp(this@GestureStudioActivity, 32f))
        }
        scroll.addView(column)
        root.addView(scroll)

        column.addView(TextView(this).apply {
            setText("Gesture Studio")
            setTextColor(UiKit.color(this@GestureStudioActivity, R.color.text_primary))
            setTextSize(26f)
            setTypeface(typeface, android.graphics.Typeface.BOLD)
        })
        column.addView(TextView(this).apply {
            setText("Record a movement you own. Repeat it 3–5 times and the on-device classifier learns it — it does not need a predefined gesture pack.")
            setTextColor(UiKit.color(this@GestureStudioActivity, R.color.text_secondary))
            setPadding(0, 4, 0, 12)
        })

        // Step 1 — name, hand, confidence
        column.addView(UiKit.sectionTitle(this, "1 · NAME & SETTINGS"))
        nameField = EditText(this).apply {
            hint = "Gesture name (e.g. “Peace twirl”)"
            setTextColor(UiKit.color(this@GestureStudioActivity, R.color.text_primary))
            setHintTextColor(UiKit.color(this@GestureStudioActivity, R.color.text_secondary))
        }
        column.addView(nameField)

        column.addView(TextView(this).apply {
            setText("Required hand")
            setTextColor(UiKit.color(this@GestureStudioActivity, R.color.text_secondary))
            setPadding(0, 12, 0, 4)
        })
        val handRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        val either = handChip("Either", selected = true) { chooseHand(null) }
        val left = handChip("Left") { chooseHand(HandSide.LEFT) }
        val right = handChip("Right") { chooseHand(HandSide.RIGHT) }
        handButtons = mapOf("Either" to either, "Left" to left, "Right" to right)
        either.strokeColor = android.content.res.ColorStateList.valueOf(UiKit.color(this@GestureStudioActivity, R.color.mint))
        handRow.addView(either); handRow.addView(left); handRow.addView(right)
        column.addView(handRow)

        confidenceLabel = UiKit.bodyText(this, "Acceptance confidence: 70%", 13f)
        confidenceLabel.setPadding(0, 12, 0, 0)
        column.addView(confidenceLabel)
        val seek = SeekBar(this).apply {
            max = 50
            progress = 20 // 0.50 + 20*0.01 = 0.70
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(sb: SeekBar?, p: Int, fromUser: Boolean) {
                    confidence = 0.50f + p * 0.01f
                    confidenceLabel.setText("Acceptance confidence: ${(confidence * 100).toInt()}%  (forgiving ←→ strict)")
                }
                override fun onStartTrackingTouch(sb: SeekBar?) {}
                override fun onStopTrackingTouch(sb: SeekBar?) {}
            })
        }
        column.addView(seek)

        // Step 2 — record samples
        column.addView(UiKit.sectionTitle(this, "2 · RECORD 3–5 REPETITIONS"))
        sampleDots = TextView(this).apply {
            setText("○ ○ ○ ○ ○  samples 0/5 — need $MIN_SAMPLES minimum")
            setTextColor(UiKit.color(this@GestureStudioActivity, R.color.mint))
            setTextSize(14f)
        }
        column.addView(sampleDots)
        recordButton = MaterialButton(this).apply {
            setText("Start Recording · Sample 1")
            setOnClickListener { toggleRecording() }
        }
        column.addView(recordButton)
        val reRecord = MaterialButton(this, null, com.google.android.material.R.attr.materialButtonOutlinedButtonStyle).apply {
            setText("Re-record all samples")
            setOnClickListener {
                session?.clear()
                refreshSampleUi()
                analyzeText.setText("Samples cleared.")
                toast("Samples cleared")
            }
        }
        column.addView(reRecord)
        analyzeText = UiKit.bodyText(this, "No samples recorded yet. Perform the movement slowly first, then naturally.", 13f)
        analyzeText.setPadding(0, 8, 0, 0)
        column.addView(analyzeText)

        // Step 3 — bind an action
        column.addView(UiKit.sectionTitle(this, "3 · ASSIGN AN ACTION"))
        actionSummary = UiKit.bodyText(this, "Action: not assigned yet — tap below to connect this gesture to your phone.", 13f)
        column.addView(actionSummary)
        val chooseAction = UiKit.accentButton(this, "Choose action…") {
            ActionPicker.pick(this) { type, config ->
                selectedAction = type
                selectedActionConfig = config
                actionSummary.setText("Action: ${ActionDispatcher.describe(type, config)}")
            }
        }
        column.addView(chooseAction)

        // Step 4 — testing lab
        column.addView(UiKit.sectionTitle(this, "4 · TEST BEFORE SAVING (TESTING LAB)"))
        column.addView(UiKit.bodyText(this,
            "Expected: this gesture. Detected: whatever the classifier hears. Nothing here claims 100% accuracy — test on fresh attempts, not on training footage.",
            12f))
        testButton = UiKit.accentButton(this, "Start testing") { toggleTesting() }
        column.addView(testButton)
        statsText = UiKit.bodyText(this, "Attempts: 0 · hits 0 · false 0 · rejected 0", 12f)
        statsText.setPadding(0, 10, 0, 0)
        column.addView(statsText)

        // Save
        saveButton = UiKit.accentButton(this, "Save gesture") { saveGesture() }
        saveButton.setPadding(0, 24, 0, 0)
        column.addView(saveButton)

        return root
    }

    private fun handChip(label: String, selected: Boolean = false, onClick: () -> Unit): MaterialButton {
        return MaterialButton(
            this, null,
            if (selected) com.google.android.material.R.attr.materialButtonOutlinedButtonStyle
            else com.google.android.material.R.attr.materialButtonOutlinedButtonStyle
        ).apply {
            setText(label)
            isCheckable = false
            setOnClickListener {
                onClick()
                handButtons.forEach { (k, b) -> b.strokeColor = android.content.res.ColorStateList.valueOf(if (k == label) UiKit.color(this@GestureStudioActivity, R.color.mint) else UiKit.color(this@GestureStudioActivity, R.color.outline)) }
            }
        }
    }

    private fun chooseHand(hand: HandSide?) {
        requiredHand = hand
        // If no samples are recorded yet, the session can safely follow the new hand choice.
        if (session?.sampleCount == 0) session = null
        handHint.setText(if (hand == null) "Either hand" else if (hand == HandSide.LEFT) "Left hand" else "Right hand")
    }

    // ------------------------------------------------------------- camera

    private fun startCamera() {
        CameraGesturePipeline.bind(
            context = this,
            lifecycleOwner = this,
            previewView = previewView,
            overlay = overlay,
            helper = helper
        ) { detection, timestampMs ->
            handler.post { onDetection(detection, timestampMs) }
        }
    }

    private fun onDetection(detection: HandLandmarkerHelper.Detection?, timestampMs: Long) {
        overlay.setLandmarks(detection?.landmarks)
        overlay.handednessLabel = detection?.let { if (it.hand == HandSide.LEFT) "LEFT" else "RIGHT" }
        handHint.setText(
            if (detection == null) "No hand in frame"
            else if (capturing) "● REC sample ${(session?.sampleCount ?: 0) + 1}"
            else if (testing) "Testing…"
            else if (requiredHand != null) (if (requiredHand == HandSide.LEFT) "Left" else "Right") + " hand" else "Hand detected"
        )

        if (detection == null) return

        // --- Recording path ---
        if (capturing && session != null) {
            session?.addFrame(detection.landmarks, timestampMs)
        }

        // Keep a rolling raw window for live recognition.
        rawWindow.addLast(RawFrame(timestampMs, detection.hand, detection.landmarks))
        while (rawWindow.size > TEST_WINDOW_FRAMES) rawWindow.removeFirst()

        // --- Testing path ---
        if (testing) {
            maybeRecognize(timestampMs)
        }
    }

    // ---------------------------------------------------------- recording

    private fun toggleRecording() {
        if (session == null) session = RecordingSession(requiredHand ?: HandSide.RIGHT)
        if (capturing) endSample() else startSample()
    }

    private fun startSample() {
        val s = session ?: return
        if (s.sampleCount >= MAX_SAMPLES) {
            toast("Maximum $MAX_SAMPLES samples reached — save or re-record")
            return
        }
        s.startSample()
        capturing = true
        rawWindow.clear()
        recordButton.setText("Stop sample early (auto-stops at ${MAX_SAMPLE_MS / 1000}s)")
        sampleTimer = handler.postDelayed({ if (capturing) endSample() }, MAX_SAMPLE_MS)
    }

    private fun endSample() {
        val s = session ?: return
        val seq = s.endSample()
        capturing = false
        sampleTimer?.let { handler.removeCallbacks(it) }
        if (seq == null || seq.frameCount < 8) {
            toast("That sample was too short — keep your hand visible for at least ~1 second")
        } else {
            toast("Sample ${s.sampleCount} captured: ${seq.frameCount} frames · ${seq.durationMs} ms")
        }
        refreshSampleUi()
        if (seq != null) analyzeText.setText(s.analyze())
        if (s.sampleCount >= MAX_SAMPLES) {
            recordButton.isEnabled = false
            recordButton.setText("All $MAX_SAMPLES samples recorded")
        } else {
            recordButton.isEnabled = true
            recordButton.setText("Start Recording · Sample ${s.sampleCount + 1}")
        }
    }

    private fun refreshSampleUi() {
        val n = session?.sampleCount ?: 0
        val filled = "●".repeat(n)
        val empty = "○".repeat(MAX_SAMPLES - n)
        sampleDots.setText("$filled$empty  samples $n/$MAX_SAMPLES — need $MIN_SAMPLES minimum")
        if (n >= MIN_SAMPLES) analyzeText.setText(session?.analyze() ?: analyzeText.text)
    }

    // ------------------------------------------------------------ testing

    private fun toggleTesting() {
        if (testing) {
            testing = false
            testButton.setText("Start testing")
            return
        }
        val s = session
        if (s == null || s.sampleCount < MIN_SAMPLES) {
            toast("Record at least $MIN_SAMPLES samples before testing")
            return
        }
        // Build a temporary recognizer: this candidate + the existing library.
        val recognizer = Recognizer()
        lifecycleScope.launch {
            val app = HandMotionApplication.get(this@GestureStudioActivity)
            app.repository.loadIntoRecognizer(recognizer)
            val template = s.buildTemplate(testGestureId)
            recognizer.addOrUpdate(
                testGestureId,
                nameField.text?.toString()?.ifBlank { "Candidate" } ?: "Candidate",
                template,
                com.handmotion.ai.gesture.RecognitionConfig(confidenceThreshold = confidence, requiredHand = requiredHand)
            )
            testRecognizer = recognizer
            testing = true
            rawWindow.clear()
            testButton.setText("Stop testing")
            statsText.setText("Attempts: 0 · hits 0 · false 0 · rejected 0")
        }
    }

    private fun maybeRecognize(timestampMs: Long) {
        if (timestampMs - lastAttemptAt < TEST_DEBOUNCE_MS) return
        val frames = rawWindow.toList()
        if (frames.size < 20) return
        val recognizer = testRecognizer ?: return

        // Only fire when there is actual motion (path length above a small threshold).
        val first = frames.first()
        val last = frames.last()
        val travel = HandFeatureExtractor.distance(first.lm[9], last.lm[9])
        if (travel < 0.08f && frames.size < TEST_WINDOW_FRAMES) return

        val seq = try {
            HandFeatureExtractor.buildSequence(frames)
        } catch (e: Exception) {
            return
        }
        val result = recognizer.recognize(seq)
        lastAttemptAt = timestampMs
        testingLab.record(result)

        val summary = testingLab.summary(result.best?.name)
        statsText.setText(
            "Expected: your gesture\n" +
                "Detected: ${result.best?.name ?: "nothing above threshold"} " +
                "(${"%.0f".format((result.best?.confidence ?: 0f) * 100)}%)\n" +
                "Attempts: ${summary.attempts} · hits ${summary.hits} · false ${summary.falseDetections} · rejected ${summary.rejected}\n" +
                "Accuracy on test attempts: ${"%.0f".format(summary.accuracy * 100)}%  " +
                "(NOT a guarantee — test different speeds, distances, lighting)\n" +
                "Avg latency ${summary.avgLatencyMs} ms (max ${summary.maxLatencyMs} ms)"
        )
    }

    // -------------------------------------------------------------- save

    private fun saveGesture() {
        val s = session
        if (s == null || s.sampleCount < MIN_SAMPLES) {
            toast("Record at least $MIN_SAMPLES samples first")
            return
        }
        val name = nameField.text?.toString()?.trim().orEmpty()
        if (name.isEmpty()) {
            toast("Give your gesture a name")
            return
        }
        saveButton.isEnabled = false
        val template = s.buildTemplate(testGestureId)
        lifecycleScope.launch {
            val app = HandMotionApplication.get(this@GestureStudioActivity)
            val gesture = withContext(Dispatchers.IO) {
                app.repository.saveGesture(
                    name = name,
                    actionType = selectedAction,
                    actionConfigJson = selectedActionConfig,
                    template = template,
                    confidenceThreshold = confidence,
                    requiredHand = requiredHand,
                    cancellationGestureId = null
                )
            }
            app.reloadLibrary()
            withContext(Dispatchers.Main) {
                toast("“${gesture.name}” saved — ${gesture.sampleCount} samples, action: ${ActionDispatcher.describe(selectedAction, selectedActionConfig)}")
                setResult(RESULT_OK)
                finish()
            }
        }
    }

    private fun toast(msg: String) = Toast.makeText(this, msg, Toast.LENGTH_LONG).show()
}
