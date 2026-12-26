package com.handmotion.ai.service

import android.app.Notification
import android.app.PendingIntent
import android.content.Intent
import android.os.Build
import android.os.IBinder
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.lifecycle.LifecycleService
import androidx.lifecycle.lifecycleScope
import com.handmotion.ai.HandMotionApplication
import com.handmotion.ai.MainActivity
import com.handmotion.ai.R
import com.handmotion.ai.data.HandMotionDatabase
import com.handmotion.ai.action.ActionDispatcher
import com.handmotion.ai.action.ActionType
import com.handmotion.ai.gesture.HandFeatureExtractor
import com.handmotion.ai.gesture.HandLandmarkerHelper
import com.handmotion.ai.gesture.HandSide
import com.handmotion.ai.gesture.RawFrame
import com.handmotion.ai.ui.CameraGesturePipeline
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray

/**
 * Foreground camera service that recognises the user's own gestures anywhere.
 *
 * Android requires a foreground service with foregroundServiceType="camera" for
 * background camera access; the persistent notification is mandatory — that is a
 * platform constraint, not a product choice.
 *
 * Recognition loop:
 *   frame → hand landmarker (on-device) → rolling window → multi-template DTW
 *   classifier → gesture event → per-gesture action + sequence matcher.
 *
 * The sequence matcher remembers the last recognised gestures with timestamps
 * and fires a sequence when:
 *   - their order matches the configured chain,
 *   - consecutive gestures happen within [GestureSequence.maxGapMs],
 *   - the configured required hand (if any) was used,
 *   - confidences clear the sequence-level minConfidence,
 *   - the chain repeated [repetitionCount] times,
 *   - and no cancellation gesture was performed meanwhile.
 */
class GestureDetectionService : LifecycleService() {

    private val helper by lazy { HandLandmarkerHelper(this) }

    private val window = ArrayDeque<RawFrame>()
    private val windowCapacity = 45
    private var lastAttemptAt = 0L
    private val attemptIntervalMs = 450L
    private val gestureCooldownMs = 2500L
    private val lastGestureFired = HashMap<String, Long>()
    private val sequenceProgress = HashMap<String, Int>()       // sequenceId -> consecutive matches
    private val sequenceLastMatch = HashMap<String, Long>()     // sequenceId -> last full match time
    private val recentEvents = ArrayDeque<Pair<String, Long>>() // gestureId -> ts
    private var lastHand: HandSide? = null
    private var db: HandMotionDatabase? = null

    companion object {
        private const val TAG = "GestureDetectionSvc"
        private const val NOTIFICATION_ID = 42
        private const val SEQUENCE_MEMORY_MS = 6000L
        const val ACTION_STOP = "com.handmotion.ai.action.STOP_DETECTION"

        @Volatile
        var isRunning: Boolean = false
            private set
    }

    override fun onCreate() {
        super.onCreate()
        isRunning = true
        if (!helper.init()) {
            Log.e(TAG, "Hand model failed to load — stopping detection")
            stopSelf()
            return
        }
        db = HandMotionDatabase.get(this)
        startForegroundWithNotification()

        CameraGesturePipeline.bind(
            context = this,
            lifecycleOwner = this,
            previewView = null,
            overlay = null,
            helper = helper
        ) { detection, timestampMs ->
            if (detection == null) return@bind
            lastHand = detection.hand
            synchronized(window) {
                window.addLast(RawFrame(timestampMs, detection.hand, detection.landmarks))
                while (window.size > windowCapacity) window.removeFirst()
            }
            maybeRecognize(timestampMs)
        }
    }

    override fun onDestroy() {
        isRunning = false
        helper.close()
        super.onDestroy()
    }

    override fun onBind(intent: Intent): IBinder? {
        super.onBind(intent)
        return null
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            stopSelf()
            return START_NOT_STICKY
        }
        return START_STICKY
    }

    private fun startForegroundWithNotification() {
        val openApp = PendingIntent.getActivity(
            this, 0, Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        val stopIntent = PendingIntent.getService(
            this, 1, Intent(this, GestureDetectionService::class.java).setAction(ACTION_STOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        val notification: Notification = NotificationCompat.Builder(this, HandMotionApplication.SERVICE_CHANNEL_ID)
            .setContentTitle(getString(R.string.app_name))
            .setContentText(getString(R.string.notif_detection_text))
            .setSmallIcon(android.R.drawable.ic_menu_view)
            .setContentIntent(openApp)
            .setOngoing(true)
            .addAction(android.R.drawable.ic_media_pause, "Stop", stopIntent)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .build()

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            startForeground(
                NOTIFICATION_ID,
                notification,
                android.content.pm.ServiceInfo.FOREGROUND_SERVICE_TYPE_CAMERA
            )
        } else {
            startForeground(NOTIFICATION_ID, notification)
        }
    }

    private fun maybeRecognize(timestampMs: Long) {
        if (timestampMs - lastAttemptAt < attemptIntervalMs) return
        val frames: List<RawFrame>
        synchronized(window) { frames = window.toList() }
        if (frames.size < 20) return

        // Require real movement so a still hand never fires a gesture.
        val first = frames.first(); val last = frames.last()
        if (HandFeatureExtractor.distance(first.lm[9], last.lm[9]) < 0.08f && frames.size < windowCapacity) return

        val seq = try {
            HandFeatureExtractor.buildSequence(frames)
        } catch (e: Exception) {
            return
        }
        lastAttemptAt = timestampMs

        lifecycleScope.launch {
            val app = HandMotionApplication.get(applicationContext)
            val result = withContext(Dispatchers.Default) { app.recognizer.recognize(seq) }
            val best = result.best ?: return@launch

            val now = System.currentTimeMillis()
            synchronized(recentEvents) {
                recentEvents.addLast(best.gestureId to now)
                while (recentEvents.size > 12) recentEvents.removeFirst()
            }

            val lastFired = lastGestureFired[best.gestureId] ?: 0L
            if (now - lastFired >= gestureCooldownMs) {
                lastGestureFired[best.gestureId] = now
                handleGestureEvent(best.gestureId, best.confidence, now)
            } else {
                // Cool down the single-gesture action but still let sequences progress.
                checkSequences(best.gestureId, best.confidence, now, fireActions = false)
            }
        }
    }

    private suspend fun handleGestureEvent(gestureId: String, confidence: Float, now: Long) {
        val database = db ?: return
        val gesture = withContext(Dispatchers.IO) { database.gestureDao().getById(gestureId) }

        // Sequences get first claim on the event: if a chain completes, the
        // single gesture's own action is suppressed so it feels like one command.
        val sequenceFired = checkSequences(gestureId, confidence, now, fireActions = true)

        if (!sequenceFired && gesture != null && gesture.enabled) {
            val action = ActionType.fromName(gesture.actionType)
            val outcome = withContext(Dispatchers.Default) {
                ActionDispatcher.execute(applicationContext, action, gesture.actionConfigJson)
            }
            Log.i(TAG, "Gesture '${gesture.name}' -> $action: ${outcome.detail}")
        }
    }

    private suspend fun checkSequences(
        triggerGestureId: String,
        triggerConfidence: Float,
        now: Long,
        fireActions: Boolean
    ): Boolean {
        val database = db ?: return false
        val sequences = withContext(Dispatchers.IO) { database.sequenceDao().listEnabled() }
        if (sequences.isEmpty()) return false

        synchronized(recentEvents) {
            while (recentEvents.isNotEmpty() && now - recentEvents.first().second > SEQUENCE_MEMORY_MS) {
                recentEvents.removeFirst()
            }
        }
        val events: List<Pair<String, Long>> = synchronized(recentEvents) { recentEvents.toList() }

        var fired = false
        for (sequence in sequences) {
            val chainIds = runCatching {
                val arr = JSONArray(sequence.gestureIdsJson)
                (0 until arr.length()).map { arr.getString(it) }
            }.getOrNull() ?: continue
            if (chainIds.size < 2) continue

            // Required-hand gate.
            if (sequence.requiredHand != null &&
                lastHand != null &&
                lastHand!!.name != sequence.requiredHand
            ) continue

            // Cancellation gesture resets progress.
            val canceller = sequence.cancellationGestureId
            if (canceller != null && events.any { it.first == canceller }) {
                sequenceProgress[sequence.id] = 0
                synchronized(recentEvents) { recentEvents.removeAll { it.first == canceller } }
                continue
            }

            // Does the most recent event window end with this chain, respecting
            // the maximum gap between consecutive gestures?
            val tail = events.takeLast(chainIds.size)
            if (tail.size != chainIds.size) continue
            if (tail.map { it.first } != chainIds) continue
            var gapsOk = true
            for (i in 1 until tail.size) {
                if (tail[i].second - tail[i - 1].second > sequence.maxGapMs) { gapsOk = false; break }
            }
            if (!gapsOk) continue
            if (triggerConfidence < sequence.minConfidence) continue

            // Chain matched — count repetitions across consecutive matches.
            val lastMatch = sequenceLastMatch[sequence.id] ?: 0L
            val count = if (now - lastMatch <= SEQUENCE_MEMORY_MS) (sequenceProgress[sequence.id] ?: 0) + 1 else 1
            sequenceProgress[sequence.id] = count
            sequenceLastMatch[sequence.id] = now

            // Consume the chain so it doesn't double-fire.
            synchronized(recentEvents) {
                repeat(chainIds.size) { if (recentEvents.isNotEmpty()) recentEvents.removeLast() }
            }

            if (count >= sequence.repetitionCount) {
                sequenceProgress[sequence.id] = 0
                if (fireActions) {
                    val action = ActionType.fromName(sequence.actionType)
                    val outcome = withContext(Dispatchers.Default) {
                        ActionDispatcher.execute(applicationContext, action, sequence.actionConfigJson)
                    }
                    Log.i(TAG, "Sequence '${sequence.name}' fired -> $action: ${outcome.detail}")
                }
                fired = true
            }
        }
        return fired
    }
}
