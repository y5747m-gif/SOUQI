package com.handmotion.ai.action

/**
 * Every action the user can bind to one of their own gestures.
 * This is intentionally open: it includes app launching, media control,
 * volume, brightness, camera, system navigation, scrolling, settings,
 * accessibility actions, and user-defined action sequences.
 *
 * [params] describes the JSON fields the action configuration expects.
 * The Studio builds the action picker from this enum — there is no other path.
 */
enum class ActionType(
    val displayName: String,
    val category: String,
    val params: List<ActionParam> = emptyList()
) {
    // Apps
    LAUNCH_APP("Launch an app", "Apps",
        listOf(ActionParam("packageName", "Installed app package name, e.g. com.spotify.music"))),
    OPEN_SETTINGS("Open Android Settings", "System"),

    // Media & sound
    MEDIA_PLAY_PAUSE("Play / pause music", "Media"),
    VOLUME_UP("Volume up", "Audio",
        listOf(ActionParam("steps", "Number of volume steps (default 1)", isInt = true))),
    VOLUME_DOWN("Volume down", "Audio",
        listOf(ActionParam("steps", "Number of volume steps (default 1)", isInt = true))),
    MEDIA_NEXT("Next track", "Media"),
    MEDIA_PREVIOUS("Previous track", "Media"),

    // Display
    BRIGHTNESS_UP("Brightness up", "Display",
        listOf(ActionParam("percent", "Percent to raise (default 10)", isInt = true))),
    BRIGHTNESS_DOWN("Brightness down", "Display",
        listOf(ActionParam("percent", "Percent to lower (default 10)", isInt = true))),
    TOGGLE_AUTO_BRIGHTNESS("Toggle auto-brightness", "Display"),

    // Camera
    TAKE_PHOTO("Take a photo", "Camera"),

    // Navigation & system gestures
    GLOBAL_BACK("Back navigation", "Navigation"),
    GLOBAL_HOME("Go Home", "Navigation"),
    GLOBAL_RECENTS("Recent apps", "Navigation"),
    GLOBAL_NOTIFICATIONS("Open notifications", "Navigation"),
    GLOBAL_QUICK_SETTINGS("Open quick settings", "Navigation"),
    GLOBAL_LOCK_SCREEN("Lock the screen", "Navigation"),
    GLOBAL_SCREENSHOT("Take a screenshot", "Navigation"),
    GLOBAL_POWER_DIALOG("Power menu", "Navigation"),

    // Scrolling (performed via accessibility gesture dispatch)
    SCROLL_UP("Scroll up", "Scroll"),
    SCROLL_DOWN("Scroll down", "Scroll"),
    SCROLL_LEFT("Scroll left", "Scroll"),
    SCROLL_RIGHT("Scroll right", "Scroll"),

    // Accessibility actions
    ASSISTANT("Open Assistant", "Accessibility"),
    ACCESSIBILITY_MENU("Open Accessibility Menu", "Accessibility"),
    DICTATE("Show dictation / voice input", "Accessibility"),

    // User-defined action sequences
    RUN_ACTION_SEQUENCE("Run my action sequence", "Custom",
        listOf(ActionParam("steps", "JSON array of {type, config} steps to run in order"))),

    NONE("No action assigned", "None");

    companion object {
        fun fromName(name: String?): ActionType =
            entries.firstOrNull { it.name == name } ?: NONE

        fun categories(): List<String> = entries.map { it.category }.distinct()

        fun byCategory(category: String): List<ActionType> =
            entries.filter { it.category == category }
    }
}

/** A single configurable field for an action (drives the action editor UI). */
data class ActionParam(
    val key: String,
    val description: String,
    val isInt: Boolean = false
)
