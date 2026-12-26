package com.handmotion.ai.action

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.provider.MediaStore
import android.util.Log
import org.json.JSONObject

/**
 * The central dispatcher: given an action type + its JSON config, execute it.
 * Everything the user can bind to a gesture flows through here.
 *
 * [runUserSequence] makes an action config itself a list of actions, letting the
 * user programme e.g. "launch Spotify, then set volume to a level, then send a
 * media play event" as one gesture. Nested sequences are refused (depth guard).
 */
object ActionDispatcher {

    private const val TAG = "ActionDispatcher"

    /** Result-friendly description of what happened (surfaced in the Testing Lab / UI). */
    data class Outcome(val success: Boolean, val detail: String)

    fun describe(type: ActionType, configJson: String): String = when (type) {
        ActionType.LAUNCH_APP -> "Launch ${configJson.str("packageName").ifEmpty { "app" }}"
        ActionType.VOLUME_UP -> "Volume +${configJson.int("steps", 1)}"
        ActionType.VOLUME_DOWN -> "Volume -${configJson.int("steps", 1)}"
        ActionType.BRIGHTNESS_UP -> "Brightness +${configJson.int("percent", 10)}%"
        ActionType.BRIGHTNESS_DOWN -> "Brightness -${configJson.int("percent", 10)}%"
        ActionType.RUN_ACTION_SEQUENCE -> "Run action sequence (${configJson.steps().size} steps)"
        else -> type.displayName
    }

    fun execute(context: Context, type: ActionType, configJson: String, depth: Int = 0): Outcome {
        if (type == ActionType.RUN_ACTION_SEQUENCE) {
            if (depth > 0) return Outcome(false, "Nested action sequences are not allowed")
            val steps = configJson.steps()
            if (steps.isEmpty()) return Outcome(false, "Empty action sequence")
            var ok = true
            val details = StringBuilder()
            steps.forEachIndexed { i, step ->
                val sub = execute(
                    context,
                    ActionType.fromName(step.optString("type")),
                    step.optString("config", "{}"),
                    depth + 1
                )
                if (!sub.success) ok = false
                details.append("[${i + 1}] ${sub.detail}\n")
            }
            return Outcome(ok, details.toString().trim())
        }

        return try {
            when (type) {
                ActionType.LAUNCH_APP -> launchApp(context, configJson)
                ActionType.OPEN_SETTINGS -> {
                    context.startActivity(Intent(android.provider.Settings.ACTION_SETTINGS).addNewTask())
                    Outcome(true, "Opened Settings")
                }
                ActionType.MEDIA_PLAY_PAUSE -> { MediaKeySender.playPause(context); Outcome(true, "Play/pause sent") }
                ActionType.MEDIA_NEXT -> { MediaKeySender.next(context); Outcome(true, "Next track sent") }
                ActionType.MEDIA_PREVIOUS -> { MediaKeySender.previous(context); Outcome(true, "Previous track sent") }
                ActionType.VOLUME_UP -> { VolumeController.adjust(context, true, configJson.int("steps", 1)); Outcome(true, "Volume up") }
                ActionType.VOLUME_DOWN -> { VolumeController.adjust(context, false, configJson.int("steps", 1)); Outcome(true, "Volume down") }
                ActionType.BRIGHTNESS_UP, ActionType.BRIGHTNESS_DOWN -> {
                    val up = type == ActionType.BRIGHTNESS_UP
                    when (val r = BrightnessController.adjust(context, up, configJson.int("percent", 10))) {
                        BrightnessController.Result.Changed -> Outcome(true, if (up) "Brightness up" else "Brightness down")
                        BrightnessController.Result.NeedPermission -> {
                            context.startActivity(BrightnessController.grantIntent())
                            Outcome(false, "WRITE_SETTINGS permission needed — opened grant screen")
                        }
                    }
                }
                ActionType.TOGGLE_AUTO_BRIGHTNESS -> {
                    val toggled = BrightnessController.toggleAuto(context)
                    Outcome(toggled, if (toggled) "Auto-brightness toggled" else "Grant WRITE_SETTINGS to toggle auto-brightness")
                }
                ActionType.TAKE_PHOTO -> takePhoto(context)
                ActionType.GLOBAL_BACK, ActionType.GLOBAL_HOME, ActionType.GLOBAL_RECENTS,
                ActionType.GLOBAL_NOTIFICATIONS, ActionType.GLOBAL_QUICK_SETTINGS,
                ActionType.GLOBAL_LOCK_SCREEN, ActionType.GLOBAL_SCREENSHOT,
                ActionType.GLOBAL_POWER_DIALOG -> {
                    if (AccessibilityActionService.perform(type)) Outcome(true, type.displayName)
                    else Outcome(false, "Enable HandMotion AI in Accessibility settings for: ${type.displayName}")
                }
                ActionType.SCROLL_UP, ActionType.SCROLL_DOWN, ActionType.SCROLL_LEFT, ActionType.SCROLL_RIGHT -> {
                    if (AccessibilityActionService.performScroll(type)) Outcome(true, type.displayName)
                    else Outcome(false, "Enable HandMotion AI in Accessibility settings to scroll")
                }
                ActionType.ASSISTANT -> {
                    val ok = tryAssistant(context)
                    Outcome(ok, if (ok) "Assistant opened" else "No assistant installed")
                }
                ActionType.ACCESSIBILITY_MENU -> Outcome(
                    false,
                    "Open Settings > Accessibility > Accessibility Menu and assign it there"
                )
                ActionType.DICTATE -> {
                    val ok = tryVoiceInput(context)
                    Outcome(ok, if (ok) "Voice input opened" else "Voice input unavailable")
                }
                ActionType.RUN_ACTION_SEQUENCE -> Outcome(false, "unreachable") // handled above
                ActionType.NONE -> Outcome(false, "No action assigned")
            }
        } catch (e: Exception) {
            Log.w(TAG, "Action $type failed", e)
            Outcome(false, e.message ?: "Action failed")
        }
    }

    private fun launchApp(context: Context, configJson: String): Outcome {
        val pkg = configJson.str("packageName").trim()
        if (pkg.isEmpty()) return Outcome(false, "Missing packageName")
        val intent = context.packageManager.getLaunchIntentForPackage(pkg)
            ?: return Outcome(false, "App not installed: $pkg")
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        context.startActivity(intent)
        return Outcome(true, "Launched $pkg")
    }

    private fun takePhoto(context: Context): Outcome {
        // Launching the stock camera is the most reliable cross-device "take photo".
        val intent = Intent(MediaStore.ACTION_IMAGE_CAPTURE).addNewTask()
        return try {
            context.startActivity(intent)
            Outcome(true, "Camera opened")
        } catch (e: ActivityNotFoundException) {
            Outcome(false, "No camera app available")
        }
    }

    private fun tryAssistant(context: Context): Boolean {
        return try {
            val i = Intent(Intent.ACTION_VOICE_COMMAND).addNewTask()
            context.startActivity(i)
            true
        } catch (e: Exception) {
            try {
                val i = Intent(Intent.ACTION_ASSIST).addNewTask()
                context.startActivity(i)
                true
            } catch (e2: Exception) {
                false
            }
        }
    }

    private fun tryVoiceInput(context: Context): Boolean {
        // There is no public intent for the keyboard's mic button; open the
        // Default Assistant as the closest supported "dictation" surface.
        return tryAssistant(context)
    }

    private fun Intent.addNewTask(): Intent = apply { addFlags(Intent.FLAG_ACTIVITY_NEW_TASK) }

    // --- JSON helpers ---
    private fun String.obj(): JSONObject = try { JSONObject(this) } catch (e: Exception) { JSONObject() }
    private fun String.str(key: String): String = obj().optString(key, "")
    private fun String.int(key: String, def: Int): Int = obj().optInt(key, def)
    private fun String.steps(): List<JSONObject> {
        val raw = obj().optJSONArray("steps") ?: return emptyList()
        return (0 until raw.length()).mapNotNull { raw.optJSONObject(it) }
    }
}
