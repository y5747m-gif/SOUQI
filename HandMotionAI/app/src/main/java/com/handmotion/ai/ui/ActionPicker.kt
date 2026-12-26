package com.handmotion.ai.ui

import android.app.AlertDialog
import android.content.Context
import android.text.InputType
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.TextView
import com.handmotion.ai.action.ActionParam
import com.handmotion.ai.action.ActionType
import org.json.JSONArray
import org.json.JSONObject

/**
 * The "what does this gesture do?" picker shown after recording.
 * Flow: pick a category -> pick an action -> fill in its parameters.
 * Result is delivered as (ActionType, config JSON) to [onPick].
 */
object ActionPicker {

    fun pick(context: Context, onPick: (ActionType, String) -> Unit) {
        val categories = ActionType.categories()
        AlertDialog.Builder(context)
            .setTitle("Choose what this gesture does")
            .setItems(categories.toTypedArray()) { _, which ->
                showActions(context, categories[which], onPick)
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    private fun showActions(
        context: Context,
        category: String,
        onPick: (ActionType, String) -> Unit
    ) {
        val actions = ActionType.byCategory(category)
        AlertDialog.Builder(context)
            .setTitle(category)
            .setItems(actions.map { it.displayName }.toTypedArray()) { _, which ->
                val action = actions[which]
                if (action.params.isEmpty()) onPick(action, "{}")
                else showParamEditor(context, action, onPick)
            }
            .setNegativeButton("Back") { _, _ -> pick(context, onPick) }
            .show()
    }

    private fun showParamEditor(
        context: Context,
        action: ActionType,
        onPick: (ActionType, String) -> Unit
    ) {
        val container = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(context, 20), dp(context, 12), dp(context, 20), dp(context, 4))
        }
        val fields = HashMap<String, EditText>()
        for (param in action.params) {
            val label = TextView(context).apply {
                text = param.description
                setTextColor(0xFFA9A9B8.toInt())
                textSize = 12f
            }
            val input = EditText(context).apply {
                hint = param.key
                inputType = if (param.isInt) InputType.TYPE_CLASS_NUMBER else InputType.TYPE_CLASS_TEXT
                if (param.key == "steps" && action == ActionType.RUN_ACTION_SEQUENCE) {
                    setText("""[{"type":"MEDIA_PLAY_PAUSE"},{"type":"VOLUME_UP","config":{"steps":2}}]""")
                }
            }
            fields[param.key] = input
            container.addView(label)
            container.addView(input)
        }

        AlertDialog.Builder(context)
            .setTitle(action.displayName)
            .setView(container)
            .setPositiveButton("Assign") { _, _ ->
                val config = JSONObject()
                for ((key, field) in fields) {
                    val raw = field.text.toString().trim()
                    if (raw.isEmpty()) continue
                    when {
                        action == ActionType.RUN_ACTION_SEQUENCE && key == "steps" ->
                            runCatching { config.put("steps", JSONArray(raw)) }
                                .onFailure { config.put("steps", JSONArray()) }
                        else -> {
                            val p = action.params.first { it.key == key }
                            if (p.isInt) runCatching { raw.toInt() }.getOrNull()?.let { config.put(key, it) }
                            else config.put(key, raw)
                        }
                    }
                }
                onPick(action, config.toString())
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    private fun dp(context: Context, value: Int) =
        (value * context.resources.displayMetrics.density).toInt()
}
