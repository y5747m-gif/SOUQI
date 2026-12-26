package com.handmotion.ai.data

import androidx.room.Entity
import androidx.room.PrimaryKey

/**
 * A user-created gesture. Every field required by the spec is persisted so the
 * personal gesture library survives restarts and updates.
 *
 *  - [templateJson] carries the recorded 21-landmark samples (multi-template
 *    DTW template) via Gson: `StoredTemplate`.
 *  - [actionType] + [actionConfigJson] describe what the gesture does when
 *    recognised (e.g. LAUNCH_APP with {"packageName":"com.spotify.music"}).
 *  - [confidenceThreshold] gates acceptance (spec: "Recognition confidence").
 *  - [sampleCount] is the number of recorded repetitions.
 *  - [enabled] toggles recognition without deleting the gesture.
 *  - [requiredHand] null = either hand.
 */
@Entity(tableName = "gestures")
data class Gesture(
    @PrimaryKey val id: String,
    val name: String,
    val actionType: String,
    val actionConfigJson: String,
    val templateJson: String,
    val sampleCount: Int,
    val confidenceThreshold: Float,
    val requiredHand: String?,      // null = either
    val cancellationGestureId: String?,
    val createdAt: Long,
    val enabled: Boolean = true,
    val notes: String = ""
)

/**
 * A user-defined multi-gesture command: gesture1 -> gesture2 -> gesture3 -> action.
 * Config knobs from the spec: order (implicit in [gestureIdsJson]),
 * maximum time between gestures ([maxGapMs]), required hand ([requiredHand]),
 * recognition confidence ([minConfidence]), repetition count
 * ([repetitionCount]) and a cancellation gesture ([cancellationGestureId]).
 */
@Entity(tableName = "gesture_sequences")
data class GestureSequence(
    @PrimaryKey val id: String,
    val name: String,
    val actionType: String,
    val actionConfigJson: String,
    val gestureIdsJson: String,     // JSON array of gesture ids in order
    val maxGapMs: Long,
    val requiredHand: String?,
    val minConfidence: Float,
    val repetitionCount: Int,
    val cancellationGestureId: String?,
    val createdAt: Long,
    val enabled: Boolean = true
)
