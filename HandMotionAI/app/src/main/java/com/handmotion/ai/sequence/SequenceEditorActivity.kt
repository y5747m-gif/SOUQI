package com.handmotion.ai.sequence

import android.app.AlertDialog
import android.os.Bundle
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.SeekBar
import android.widget.Switch
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.lifecycleScope
import com.google.android.material.button.MaterialButton
import com.handmotion.ai.HandMotionApplication
import com.handmotion.ai.R
import com.handmotion.ai.action.ActionDispatcher
import com.handmotion.ai.action.ActionType
import com.handmotion.ai.data.Gesture
import com.handmotion.ai.data.GestureSequence
import com.handmotion.ai.ui.ActionPicker
import com.handmotion.ai.ui.UiKit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import java.util.UUID

/**
 * Build commands out of your own gestures:
 *   gesture 1 → gesture 2 → gesture 3 → execute action
 *
 * Configurable per the spec:
 *   - sequence order (the chain you build below)
 *   - maximum time between gestures ([maxGapMs])
 *   - required hand (LEFT / RIGHT / either)
 *   - recognition confidence ([minConfidence])
 *   - repetition count (how many times the whole chain must occur)
 *   - cancellation gesture (performing it clears in-progress sequence state)
 */
class SequenceEditorActivity : AppCompatActivity() {

    private lateinit var app: HandMotionApplication
    private val chain = ArrayList<Gesture>()
    private var allGestures: List<Gesture> = emptyList()

    private lateinit var chainContainer: LinearLayout
    private lateinit var actionSummary: TextView
    private lateinit var nameField: android.widget.EditText
    private lateinit var gapLabel: TextView
    private lateinit var confidenceLabel: TextView
    private lateinit var repetitionLabel: TextView
    private lateinit var handLabel: TextView
    private lateinit var cancelLabel: TextView
    private lateinit var existingContainer: LinearLayout

    private var maxGapMs = 1200L
    private var minConfidence = 0.6f
    private var repetitionCount = 1
    private var requiredHand: com.handmotion.ai.gesture.HandSide? = null
    private var cancellationGestureId: String? = null
    private var selectedAction: ActionType = ActionType.NONE
    private var selectedActionConfig: String = "{}"

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        app = HandMotionApplication.get(this)
        setContentView(buildUi())
        lifecycleScope.launch {
            allGestures = withContext(Dispatchers.IO) { app.repository.listGestures() }
            renderChain()
            renderExisting()
        }
    }

    private fun buildUi(): android.view.View {
        val (scroll, column) = UiKit.rootScreen(this)

        column.addView(TextView(this).apply {
            setText("Gesture Sequences")
            setTextSize(26f)
            setTextColor(UiKit.color(this@SequenceEditorActivity, R.color.text_primary))
            setTypeface(typeface, android.graphics.Typeface.BOLD)
        })
        column.addView(TextView(this).apply {
            setText("Chain two or more of your gestures into a single command. Example: Peace → Circle → Snap runs your action.")
            setTextColor(UiKit.color(this@SequenceEditorActivity, R.color.text_secondary))
            setPadding(0, 4, 0, 12)
        })

        // Name
        nameField = android.widget.EditText(this).apply {
            hint = "Sequence name (e.g. “Launch focus mode”)"
            setTextColor(UiKit.color(this@SequenceEditorActivity, R.color.text_primary))
            setHintTextColor(UiKit.color(this@SequenceEditorActivity, R.color.text_secondary))
        }
        column.addView(nameField)

        // Chain builder
        column.addView(UiKit.sectionTitle(this, "SEQUENCE ORDER (tap to add gestures)"))
        column.addView(UiKit.accentButton(this, "Add gesture to chain…") { pickGestureForChain() })
        chainContainer = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(0, UiKit.dp(this@SequenceEditorActivity, 8f), 0, 0)
        }
        column.addView(chainContainer)

        // Knobs
        column.addView(UiKit.sectionTitle(this, "TIMING & RECOGNITION"))

        gapLabel = UiKit.bodyText(this, "Max time between gestures: 1.2 s", 13f)
        column.addView(gapLabel)
        column.addView(SeekBar(this).apply {
            max = 28 // 0.2s + n * 0.1s, up to 3.0s
            progress = 10
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(sb: SeekBar?, p: Int, fromUser: Boolean) {
                    maxGapMs = 200L + p * 100L
                    gapLabel.setText("Max time between gestures: %.1f s".format(maxGapMs / 1000f))
                }
                override fun onStartTrackingTouch(sb: SeekBar?) {}
                override fun onStopTrackingTouch(sb: SeekBar?) {}
            })
        })

        confidenceLabel = UiKit.bodyText(this, "Sequence confidence: 60%", 13f)
        confidenceLabel.setPadding(0, 10, 0, 0)
        column.addView(confidenceLabel)
        column.addView(SeekBar(this).apply {
            max = 40
            progress = 10 // 0.50 + 10*0.01 = 0.60
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(sb: SeekBar?, p: Int, fromUser: Boolean) {
                    minConfidence = 0.50f + p * 0.01f
                    confidenceLabel.setText("Sequence confidence: ${(minConfidence * 100).toInt()}%")
                }
                override fun onStartTrackingTouch(sb: SeekBar?) {}
                override fun onStopTrackingTouch(sb: SeekBar?) {}
            })
        })

        repetitionLabel = UiKit.bodyText(this, "Repetition count: 1", 13f)
        repetitionLabel.setPadding(0, 10, 0, 0)
        column.addView(repetitionLabel)
        val repRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        repRow.addView(smallStepper("−") { setRepetition((repetitionCount - 1).coerceAtLeast(1)) })
        repRow.addView(smallStepper("+") { setRepetition((repetitionCount + 1).coerceAtMost(9)) })
        column.addView(repRow)

        handLabel = UiKit.bodyText(this, "Required hand: either", 13f)
        handLabel.setPadding(0, 10, 0, 0)
        column.addView(handLabel)
        val handRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        handRow.addView(smallStepper("Either") { setHand(null) })
        handRow.addView(smallStepper("Left") { setHand(com.handmotion.ai.gesture.HandSide.LEFT) })
        handRow.addView(smallStepper("Right") { setHand(com.handmotion.ai.gesture.HandSide.RIGHT) })
        column.addView(handRow)

        cancelLabel = UiKit.bodyText(this, "Cancellation gesture: none", 13f)
        cancelLabel.setPadding(0, 10, 0, 0)
        column.addView(cancelLabel)
        column.addView(smallStepper("Choose cancellation gesture…") { pickCancellationGesture() })

        // Action
        column.addView(UiKit.sectionTitle(this, "WHEN THE CHAIN MATCHES…"))
        actionSummary = UiKit.bodyText(this, "Action: not assigned yet", 13f)
        column.addView(actionSummary)
        column.addView(UiKit.accentButton(this, "Choose action…") {
            ActionPicker.pick(this) { type, config ->
                selectedAction = type
                selectedActionConfig = config
                actionSummary.setText("Action: ${ActionDispatcher.describe(type, config)}")
            }
        })

        column.addView(UiKit.accentButton(this, "Save sequence") { saveSequence() }.also {
            it.setPadding(0, UiKit.dp(this@SequenceEditorActivity, 20f), 0, 0)
        })

        // Existing sequences
        column.addView(UiKit.sectionTitle(this, "SAVED SEQUENCES"))
        existingContainer = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        column.addView(existingContainer)

        return scroll
    }

    private fun smallStepper(text: String, onClick: () -> Unit): MaterialButton =
        MaterialButton(this, null, com.google.android.material.R.attr.materialButtonOutlinedButtonStyle).apply {
            setText(text)
            setOnClickListener { onClick() }
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { rightMargin = UiKit.dp(this@SequenceEditorActivity, 6f) }
        }

    private fun setRepetition(n: Int) {
        repetitionCount = n
        repetitionLabel.setText("Repetition count: $n")
    }

    private fun setHand(hand: com.handmotion.ai.gesture.HandSide?) {
        requiredHand = hand
        handLabel.setText("Required hand: ${hand?.name?.lowercase() ?: "either"}")
    }

    private fun pickCancellationGesture() {
        val options = listOf("None") + allGestures.map { it.name }
        AlertDialog.Builder(this)
            .setTitle("Cancellation gesture")
            .setItems(options.toTypedArray()) { _, which ->
                cancellationGestureId = if (which == 0) null else allGestures[which - 1].id
                cancelLabel.setText("Cancellation gesture: ${options[which]}")
            }
            .show()
    }

    private fun pickGestureForChain() {
        if (allGestures.isEmpty()) {
            toast("No saved gestures yet — record some in the Studio first")
            return
        }
        AlertDialog.Builder(this)
            .setTitle("Add to chain")
            .setItems(allGestures.map { it.name }.toTypedArray()) { _, which ->
                chain.add(allGestures[which])
                renderChain()
            }
            .show()
    }

    private fun renderChain() {
        chainContainer.removeAllViews()
        chainContainer.addView(TextView(this).apply {
            setText(if (chain.isEmpty()) "Chain is empty — add at least two gestures." else "Chain (${chain.size} steps):")
            setTextColor(UiKit.color(this@SequenceEditorActivity, R.color.text_secondary))
            setTextSize(12f)
        })
        chain.forEachIndexed { index, gesture ->
            val row = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                setPadding(0, UiKit.dp(this@SequenceEditorActivity, 6f), 0, 0)
            }
            row.addView(TextView(this).apply {
                setText("${index + 1}.  ${gesture.name}")
                setTextColor(UiKit.color(this@SequenceEditorActivity, R.color.text_primary))
                setTextSize(16f)
                setPadding(0, UiKit.dp(this@SequenceEditorActivity, 4f), 0, 0)
                layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
            })
            row.addView(smallStepper("↑") { move(index, -1) })
            row.addView(smallStepper("↓") { move(index, +1) })
            row.addView(smallStepper("✕") {
                chain.removeAt(index)
                renderChain()
            })
            chainContainer.addView(row)
        }
    }

    private fun move(index: Int, delta: Int) {
        val target = index + delta
        if (target < 0 || target >= chain.size) return
        val item = chain.removeAt(index)
        chain.add(target, item)
        renderChain()
    }

    private fun saveSequence() {
        val name = nameField.text?.toString()?.trim().orEmpty()
        if (name.isEmpty()) { toast("Give the sequence a name"); return }
        if (chain.size < 2) { toast("A sequence needs at least two gestures"); return }
        if (selectedAction == ActionType.NONE) { toast("Assign an action to this sequence"); return }

        val sequence = GestureSequence(
            id = UUID.randomUUID().toString(),
            name = name,
            actionType = selectedAction.name,
            actionConfigJson = selectedActionConfig,
            gestureIdsJson = JSONArray(chain.map { it.id }).toString(),
            maxGapMs = maxGapMs,
            requiredHand = requiredHand?.name,
            minConfidence = minConfidence,
            repetitionCount = repetitionCount,
            cancellationGestureId = cancellationGestureId,
            createdAt = System.currentTimeMillis(),
            enabled = true
        )
        lifecycleScope.launch {
            withContext(Dispatchers.IO) { app.repository.saveSequence(sequence) }
            app.reloadLibrary()
            withContext(Dispatchers.Main) {
                toast("Sequence “$name” saved — ${chain.size} gestures → ${ActionDispatcher.describe(selectedAction, selectedActionConfig)}")
                chain.clear()
                nameField.setText("")
                renderChain()
                renderExisting()
            }
        }
    }

    private fun renderExisting() {
        lifecycleScope.launch {
            val sequences = withContext(Dispatchers.IO) { app.repository.listSequences() }
            withContext(Dispatchers.Main) {
                existingContainer.removeAllViews()
                if (sequences.isEmpty()) {
                    existingContainer.addView(TextView(this@SequenceEditorActivity).apply {
                        setText("No sequences saved yet.")
                        setTextColor(UiKit.color(this@SequenceEditorActivity, R.color.text_secondary))
                    })
                    return@withContext
                }
                for (seq in sequences) {
                    val ids = JSONArray(seq.gestureIdsJson)
                    val chainNames = (0 until ids.length()).map { i ->
                        allGestures.firstOrNull { it.id == ids.getString(i) }?.name ?: "?"
                    }
                    val card = UiKit.card(this@SequenceEditorActivity)
                    val column = LinearLayout(this@SequenceEditorActivity).apply {
                        orientation = LinearLayout.VERTICAL
                        setPadding(UiKit.dp(this@SequenceEditorActivity, 16f), UiKit.dp(this@SequenceEditorActivity, 12f), UiKit.dp(this@SequenceEditorActivity, 16f), UiKit.dp(this@SequenceEditorActivity, 12f))
                    }
                    column.addView(TextView(this@SequenceEditorActivity).apply {
                        setText(seq.name)
                        setTypeface(typeface, android.graphics.Typeface.BOLD)
                        setTextColor(UiKit.color(this@SequenceEditorActivity, R.color.text_primary))
                        setTextSize(16f)
                    })
                    column.addView(TextView(this@SequenceEditorActivity).apply {
                        setText("${chainNames.joinToString(" → ")}  ·  gap ≤ ${seq.maxGapMs / 1000f}s  ·  reps ${seq.repetitionCount}  ·  conf ${(seq.minConfidence * 100).toInt()}%")
                        setTextColor(UiKit.color(this@SequenceEditorActivity, R.color.text_secondary))
                        setTextSize(11f)
                    })
                    column.addView(TextView(this@SequenceEditorActivity).apply {
                        setText("→ ${ActionDispatcher.describe(ActionType.fromName(seq.actionType), seq.actionConfigJson)}")
                        setTextColor(UiKit.color(this@SequenceEditorActivity, R.color.accent_soft))
                        setTextSize(13f)
                        setPadding(0, 4, 0, 8)
                    })
                    val row = LinearLayout(this@SequenceEditorActivity).apply { orientation = LinearLayout.HORIZONTAL }
                    val toggle = Switch(this@SequenceEditorActivity).apply {
                        isChecked = seq.enabled
                        setOnCheckedChangeListener { _, checked ->
                            lifecycleScope.launch {
                                withContext(Dispatchers.IO) { app.repository.setEnabledSequence(seq, checked) }
                                app.reloadLibrary()
                            }
                        }
                    }
                    row.addView(toggle)
                    row.addView(smallStepper("Delete") {
                        AlertDialog.Builder(this@SequenceEditorActivity)
                            .setTitle("Delete sequence “${seq.name}”?")
                            .setPositiveButton("Delete") { _, _ ->
                                lifecycleScope.launch {
                                    withContext(Dispatchers.IO) { app.repository.deleteSequence(seq.id) }
                                    app.reloadLibrary()
                                    renderExisting()
                                }
                            }
                            .setNegativeButton("Keep", null)
                            .show()
                    })
                    column.addView(row)
                    card.addView(column)
                    existingContainer.addView(card)
                }
            }
        }
    }

    private fun toast(msg: String) = Toast.makeText(this, msg, Toast.LENGTH_LONG).show()
}
