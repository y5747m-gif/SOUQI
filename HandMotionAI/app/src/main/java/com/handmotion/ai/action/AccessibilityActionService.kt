package com.handmotion.ai.action

import android.R
import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.GestureDescription
import android.accessibilityservice.AccessibilityServiceInfo
import android.content.Intent
import android.graphics.Path
import android.view.accessibility.AccessibilityEvent

/**
 * Accessibility service that executes the system-level actions bound to the
 * user's gestures: global back/home/recents, notifications, quick settings,
 * lock screen, screenshots and scrolling.
 *
 * The dispatcher calls [AccessibilityActionService.perform] which works only
 * while this service is bound (the user enables it in Settings -> Accessibility).
 * Every other action (media, volume, brightness, app launch, sequence) does NOT
 * depend on this service and works without it.
 */
class AccessibilityActionService : AccessibilityService() {

    companion object {
        @Volatile
        var instance: AccessibilityActionService? = null
            private set

        fun isEnabled(): Boolean = instance != null

        /**
         * Resolve a global action constant lazily and defensively: some of these
         * constants do not exist on older API levels (the app's minSdk is 26), so a
         * plain field reference could crash class initialisation there.
         */
        private fun globalActionFor(action: ActionType): Int? = try {
            when (action) {
                ActionType.GLOBAL_BACK -> AccessibilityService.GLOBAL_ACTION_BACK
                ActionType.GLOBAL_HOME -> AccessibilityService.GLOBAL_ACTION_HOME
                ActionType.GLOBAL_RECENTS -> AccessibilityService.GLOBAL_ACTION_RECENTS
                ActionType.GLOBAL_NOTIFICATIONS -> AccessibilityService.GLOBAL_ACTION_NOTIFICATIONS
                ActionType.GLOBAL_QUICK_SETTINGS -> AccessibilityService.GLOBAL_ACTION_QUICK_SETTINGS
                ActionType.GLOBAL_LOCK_SCREEN -> AccessibilityService.GLOBAL_ACTION_LOCK_SCREEN
                ActionType.GLOBAL_POWER_DIALOG -> AccessibilityService.GLOBAL_ACTION_POWER_DIALOG
                else -> null
            }
        } catch (t: Throwable) {
            null
        }

        /**
         * Perform a global action. Returns true if the service handled it.
         * Scrolling is handled by [performScroll].
         */
        fun perform(action: ActionType): Boolean {
            val svc = instance ?: return false
            globalActionFor(action)?.let { return svc.performGlobalAction(it) }
            if (action == ActionType.GLOBAL_SCREENSHOT) {
                // GLOBAL_ACTION_TAKE_SCREENSHOT was added in API 28.
                return try {
                    svc.performGlobalAction(AccessibilityService.GLOBAL_ACTION_TAKE_SCREENSHOT)
                } catch (t: Throwable) {
                    false
                }
            }
            return false
        }

        fun performScroll(action: ActionType): Boolean {
            val svc = instance ?: return false
            val dm = svc.resources.displayMetrics
            val w = dm.widthPixels.toFloat()
            val h = dm.heightPixels.toFloat()
            val path = Path()
            val margin = 0.18f
            when (action) {
                ActionType.SCROLL_UP -> { path.moveTo(w / 2f, h * 0.72f); path.lineTo(w / 2f, h * 0.28f) }
                ActionType.SCROLL_DOWN -> { path.moveTo(w / 2f, h * 0.28f); path.lineTo(w / 2f, h * 0.72f) }
                ActionType.SCROLL_LEFT -> { path.moveTo(w * 0.78f, h / 2f); path.lineTo(w * 0.22f, h / 2f) }
                ActionType.SCROLL_RIGHT -> { path.moveTo(w * 0.22f, h / 2f); path.lineTo(w * 0.78f, h / 2f) }
                else -> return false
            }
            val stroke = GestureDescription.StrokeDescription(path, 0L, 420L, false)
            return svc.dispatchGesture(GestureDescription.Builder().addStroke(stroke).build(), null, null)
        }
    }

    override fun onServiceConnected() {
        super.onServiceConnected()
        instance = this
        val info = serviceInfo ?: AccessibilityServiceInfo().apply {
            canRetrieveWindowContent = false
            feedbackType = AccessibilityEvent.TYPE_VIEW_CLICKED
        }
        serviceInfo = info
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {}

    override fun onInterrupt() {}

    override fun onDestroy() {
        instance = null
        super.onDestroy()
    }
}
