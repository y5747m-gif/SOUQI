package com.handmotion.ai.library

import android.app.AlertDialog
import android.content.Intent
import android.os.Bundle
import android.view.Gravity
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.Switch
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.lifecycleScope
import com.google.android.material.button.MaterialButton
import com.handmotion.ai.HandMotionApplication
import com.handmotion.ai.R
import com.handmotion.ai.action.ActionDispatcher
import com.handmotion.ai.action.ActionType
import com.handmotion.ai.data.Gesture
import com.handmotion.ai.sequence.SequenceEditorActivity
import com.handmotion.ai.studio.TestingLabActivity
import com.handmotion.ai.ui.ActionPicker
import com.handmotion.ai.ui.UiKit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Personal Gesture Library — everything the user has created.
 * Supports: edit action, duplicate, export (SAF JSON), import, delete, enable/disable.
 * Every gesture shows: name, recorded samples, trained-template size, confidence
 * threshold, assigned action, creation date, enabled state.
 */
class GestureLibraryActivity : AppCompatActivity() {

    private lateinit var listContainer: LinearLayout
    private lateinit var emptyView: TextView
    private lateinit var app: HandMotionApplication

    private val exportLauncher = registerForActivityResult(
        ActivityResultContracts.CreateDocument("application/json")
    ) { uri ->
        if (uri == null) return@registerForActivityResult
        lifecycleScope.launch {
            val json = withContext(Dispatchers.IO) { app.repository.exportLibraryJson() }
            runCatching { withContext(Dispatchers.IO) { app.repository.exportToUri(uri, json) } }
                .onSuccess { toast("Library exported") }
                .onFailure { toast("Export failed: ${it.message}") }
        }
    }

    private val importLauncher = registerForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri == null) return@registerForActivityResult
        lifecycleScope.launch {
            runCatching { withContext(Dispatchers.IO) { app.repository.importLibrary(uri) } }
                .onSuccess { n ->
                    app.reloadLibrary()
                    toast("Imported $n gesture(s)")
                }
                .onFailure { toast("Import failed: ${it.message}") }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        app = HandMotionApplication.get(this)
        setContentView(buildUi())

        lifecycleScope.launch {
            app.repository.observeGestures().collectLatest { gestures ->
                renderList(gestures)
            }
        }
    }

    private fun buildUi(): android.view.View {
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(UiKit.color(this@GestureLibraryActivity, R.color.ink))
        }

        val header = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(UiKit.dp(this@GestureLibraryActivity, 20f), UiKit.dp(this@GestureLibraryActivity, 16f), UiKit.dp(this@GestureLibraryActivity, 20f), UiKit.dp(this@GestureLibraryActivity, 8f))
        }
        header.addView(TextView(this).apply {
            setText("My Gestures")
            setTextSize(26f)
            setTextColor(UiKit.color(this@GestureLibraryActivity, R.color.text_primary))
            setTypeface(typeface, android.graphics.Typeface.BOLD)
        })
        header.addView(TextView(this).apply {
            setText("Your movements, your rules. Nothing is predefined.")
            setTextColor(UiKit.color(this@GestureLibraryActivity, R.color.text_secondary))
        })
        val buttonRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(0, UiKit.dp(this@GestureLibraryActivity, 10f), 0, 0)
        }
        buttonRow.addView(MaterialButton(this).apply {
            setText("Export")
            setOnClickListener { exportLauncher.launch("handmotion-library.json") }
        })
        buttonRow.addView(MaterialButton(this).apply {
            setText("Import")
            setOnClickListener { importLauncher.launch(arrayOf("application/json", "text/plain", "*/*")) }
        })
        buttonRow.addView(MaterialButton(this).apply {
            setText("Sequences →")
            setOnClickListener { startActivity(Intent(this@GestureLibraryActivity, SequenceEditorActivity::class.java)) }
        })
        header.addView(buttonRow)
        root.addView(header)

        emptyView = TextView(this).apply {
            setText("No gestures yet.\nOpen the Gesture Studio and record your first one — that is the only way gestures enter this library.")
            setTextColor(UiKit.color(this@GestureLibraryActivity, R.color.text_secondary))
            setPadding(UiKit.dp(this@GestureLibraryActivity, 24f), UiKit.dp(this@GestureLibraryActivity, 40f), UiKit.dp(this@GestureLibraryActivity, 24f), 0)
            visibility = android.view.View.GONE
        }
        root.addView(emptyView)

        val scroll = ScrollView(this)
        listContainer = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(UiKit.dp(this@GestureLibraryActivity, 16f), 0, UiKit.dp(this@GestureLibraryActivity, 16f), UiKit.dp(this@GestureLibraryActivity, 100f))
        }
        scroll.addView(listContainer)
        root.addView(scroll, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))
        return root
    }

    private fun renderList(gestures: List<Gesture>) {
        listContainer.removeAllViews()
        emptyView.visibility = if (gestures.isEmpty()) android.view.View.VISIBLE else android.view.View.GONE

        for (g in gestures) {
            val card = UiKit.card(this)
            val column = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(UiKit.dp(this@GestureLibraryActivity, 16f), UiKit.dp(this@GestureLibraryActivity, 14f), UiKit.dp(this@GestureLibraryActivity, 16f), UiKit.dp(this@GestureLibraryActivity, 14f))
            }

            // Title row: name + enabled switch
            val top = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
            val nameView = TextView(this).apply {
                setText(g.name)
                setTextSize(17f)
                setTextColor(UiKit.color(this@GestureLibraryActivity, R.color.text_primary))
                setTypeface(typeface, android.graphics.Typeface.BOLD)
                layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
            }
            val enabledSwitch = Switch(this).apply {
                isChecked = g.enabled
                setOnCheckedChangeListener { _, checked ->
                    lifecycleScope.launch {
                        withContext(Dispatchers.IO) { app.repository.setEnabled(g, checked) }
                        app.reloadLibrary()
                        toast(if (checked) "Enabled — “${g.name}” will be recognised" else "Disabled — “${g.name}” will not fire")
                    }
                }
            }
            top.addView(nameView); top.addView(enabledSwitch)
            column.addView(top)

            val action = ActionType.fromName(g.actionType)
            column.addView(TextView(this).apply {
                setText("Action: ${ActionDispatcher.describe(action, g.actionConfigJson)}")
                setTextColor(UiKit.color(this@GestureLibraryActivity, R.color.accent_soft))
                setTextSize(13f)
                setPadding(0, 6, 0, 0)
            })
            column.addView(TextView(this).apply {
                setText("${g.sampleCount} training samples · threshold ${"%.0f".format(g.confidenceThreshold * 100)}% · hand: ${g.requiredHand ?: "either"} · created ${android.text.format.DateFormat.getDateFormat(this@GestureLibraryActivity).format(java.util.Date(g.createdAt))}")
                setTextColor(UiKit.color(this@GestureLibraryActivity, R.color.text_secondary))
                setTextSize(11f)
                setPadding(0, 2, 0, 10)
            })

            // Action row
            val actions = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
            actions.addView(smallButton("Test") {
                startActivity(Intent(this@GestureLibraryActivity, TestingLabActivity::class.java).apply {
                    putExtra(TestingLabActivity.EXTRA_GESTURE_ID, g.id)
                })
            })
            actions.addView(smallButton("Re-assign action") {
                ActionPicker.pick(this@GestureLibraryActivity) { type, config ->
                    lifecycleScope.launch {
                        withContext(Dispatchers.IO) {
                            app.repository.saveGestureKeepId(g, type, config)
                        }
                        app.reloadLibrary()
                        toast("Action updated")
                    }
                }
            })
            actions.addView(smallButton("Duplicate") {
                lifecycleScope.launch {
                    withContext(Dispatchers.IO) { app.repository.duplicateGesture(g.id) }
                    app.reloadLibrary()
                    toast("Duplicated as “${g.name} (copy)”")
                }
            })
            actions.addView(smallButton("Delete") {
                AlertDialog.Builder(this@GestureLibraryActivity)
                    .setTitle("Delete “${g.name}”?")
                    .setMessage("The recorded samples and action binding will be removed from this device. Exported library files are not affected.")
                    .setPositiveButton("Delete") { _, _ ->
                        lifecycleScope.launch {
                            withContext(Dispatchers.IO) { app.repository.deleteGesture(g.id) }
                            app.reloadLibrary()
                            toast("Deleted")
                        }
                    }
                    .setNegativeButton("Keep", null)
                    .show()
            })
            column.addView(actions)

            card.addView(column)
            listContainer.addView(card)
        }
    }

    private fun smallButton(text: String, onClick: () -> Unit): MaterialButton =
        MaterialButton(this, null, com.google.android.material.R.attr.materialButtonOutlinedButtonStyle).apply {
            setText(text)
            setTextSize(11f)
            setOnClickListener { onClick() }
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { rightMargin = UiKit.dp(this@GestureLibraryActivity, 6f) }
        }

    private fun toast(msg: String) = Toast.makeText(this, msg, Toast.LENGTH_LONG).show()
}
