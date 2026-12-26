package com.handmotion.ai

import android.app.Application
import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.os.Build
import com.handmotion.ai.data.GestureRepository
import com.handmotion.ai.gesture.Recognizer
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

/**
 * Application-wide state: the singleton recognizer (already loaded with the
 * user's enabled personal gestures) plus the repository. Recognition works
 * fully offline; the model file is checked for presence on startup so the UI
 * can warn the user if the bundled model is missing.
 */
class HandMotionApplication : Application() {

    val repository by lazy { GestureRepository(this) }
    val recognizer by lazy { Recognizer() }
    val appScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    override fun onCreate() {
        super.onCreate()
        createNotificationChannel()
        // Pre-load enabled gestures so first recognition is instant.
        appScope.launch {
            runCatching { repository.loadIntoRecognizer(recognizer) }
        }
    }

    fun reloadLibrary() {
        appScope.launch {
            runCatching { repository.loadIntoRecognizer(recognizer) }
        }
    }

    /** True when the bundled hand-landmarker model exists in assets. */
    fun isHandModelBundled(): Boolean = try {
        assets.open("hand_landmarker.task").close()
        true
    } catch (e: Exception) {
        false
    }

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                SERVICE_CHANNEL_ID,
                "Gesture detection",
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = "Persistent notification while HandMotion AI watches for your gestures"
            }
            getSystemService(NotificationManager::class.java)?.createNotificationChannel(channel)
        }
    }

    companion object {
        const val SERVICE_CHANNEL_ID = "handmotion_gesture_service"

        fun get(context: Context): HandMotionApplication =
            context.applicationContext as HandMotionApplication
    }
}
