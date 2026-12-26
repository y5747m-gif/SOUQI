package com.handmotion.ai.action

import android.content.Context
import android.content.Intent
import android.media.AudioManager
import android.view.KeyEvent

/** Media-session key events for play/pause, next, previous. */
object MediaKeySender {
    fun send(context: Context, keyCode: Int) {
        val am = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager ?: return
        am.dispatchMediaKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, keyCode))
        am.dispatchMediaKeyEvent(KeyEvent(KeyEvent.ACTION_UP, keyCode))
    }

    fun playPause(context: Context) = send(context, KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE)
    fun next(context: Context) = send(context, KeyEvent.KEYCODE_MEDIA_NEXT)
    fun previous(context: Context) = send(context, KeyEvent.KEYCODE_MEDIA_PREVIOUS)
}

/** Volume steps using AudioManager stream music. */
object VolumeController {
    fun adjust(context: Context, up: Boolean, steps: Int) {
        val am = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager ?: return
        val dir = if (up) AudioManager.ADJUST_RAISE else AudioManager.ADJUST_LOWER
        val flags = AudioManager.FLAG_SHOW_UI
        repeat(steps.coerceIn(1, 15)) {
            am.adjustStreamVolume(AudioManager.STREAM_MUSIC, dir, flags)
        }
    }
}

/**
 * Brightness via Settings.System. Requires the user to grant the special
 * WRITE_SETTINGS permission; if it has not been granted we open the grant screen
 * instead of crashing and report status to the caller.
 */
object BrightnessController {
    sealed class Result {
        object Changed : Result()
        object NeedPermission : Result()
    }

    fun adjust(context: Context, up: Boolean, percent: Int): Result {
        return try {
            if (!android.provider.Settings.System.canWrite(context)) {
                return Result.NeedPermission
            }
            val resolver = context.contentResolver
            val current = android.provider.Settings.System.getInt(
                resolver, android.provider.Settings.System.SCREEN_BRIGHTNESS, 128
            )
            val step = (255 * (percent.coerceIn(1, 100)) / 100).coerceAtLeast(8)
            val target = (current + if (up) step else -step).coerceIn(0, 255)
            // Turn off automatic adjustment when setting a manual level, otherwise it fights us.
            android.provider.Settings.System.putInt(
                resolver,
                android.provider.Settings.System.SCREEN_BRIGHTNESS_MODE,
                android.provider.Settings.System.SCREEN_BRIGHTNESS_MODE_MANUAL
            )
            android.provider.Settings.System.putInt(
                resolver, android.provider.Settings.System.SCREEN_BRIGHTNESS, target
            )
            Result.Changed
        } catch (e: Exception) {
            Result.NeedPermission
        }
    }

    fun toggleAuto(context: Context): Boolean {
        return try {
            if (!android.provider.Settings.System.canWrite(context)) return false
            val resolver = context.contentResolver
            val mode = android.provider.Settings.System.getInt(
                resolver, android.provider.Settings.System.SCREEN_BRIGHTNESS_MODE,
                android.provider.Settings.System.SCREEN_BRIGHTNESS_MODE_MANUAL
            )
            val next = if (mode == android.provider.Settings.System.SCREEN_BRIGHTNESS_MODE_MANUAL)
                android.provider.Settings.System.SCREEN_BRIGHTNESS_MODE_AUTOMATIC
            else android.provider.Settings.System.SCREEN_BRIGHTNESS_MODE_MANUAL
            android.provider.Settings.System.putInt(
                resolver, android.provider.Settings.System.SCREEN_BRIGHTNESS_MODE, next
            )
            true
        } catch (e: Exception) {
            false
        }
    }

    fun grantIntent(): Intent = Intent(android.provider.Settings.ACTION_MANAGE_WRITE_SETTINGS).apply {
        flags = Intent.FLAG_ACTIVITY_NEW_TASK
    }
}
