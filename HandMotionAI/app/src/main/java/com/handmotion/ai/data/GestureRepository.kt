package com.handmotion.ai.data

import android.content.Context
import android.net.Uri
import com.google.gson.Gson
import com.google.gson.reflect.TypeToken
import com.handmotion.ai.gesture.HandSide
import com.handmotion.ai.gesture.RecognitionConfig
import com.handmotion.ai.gesture.Recognizer
import com.handmotion.ai.gesture.StoredTemplate
import kotlinx.coroutines.flow.Flow
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID

/**
 * High-level operations on the personal gesture library.
 *
 * Export format (`handmotion-library` v1) is plain JSON so it can be shared,
 * backed up or re-imported on another device. Import assigns fresh ids to any
 * colliding gestures and remaps sequence references accordingly, so imported
 * sequences keep pointing at the imported gestures.
 */
class GestureRepository(private val context: Context) {

    private val db = HandMotionDatabase.get(context)
    private val gestureDao = db.gestureDao()
    private val sequenceDao = db.sequenceDao()
    private val gson = Gson()

    companion object {
        const val EXPORT_FORMAT = "handmotion-library"
        const val EXPORT_VERSION = 1
    }

    fun observeGestures(): Flow<List<Gesture>> = gestureDao.observeAll()
    fun observeSequences(): Flow<List<GestureSequence>> = sequenceDao.observeAll()
    suspend fun getGesture(id: String) = gestureDao.getById(id)
    suspend fun listGestures() = gestureDao.listAll()
    suspend fun listSequences() = sequenceDao.listAll()

    suspend fun saveGesture(
        name: String,
        actionType: com.handmotion.ai.action.ActionType,
        actionConfigJson: String,
        template: StoredTemplate,
        confidenceThreshold: Float,
        requiredHand: HandSide?,
        cancellationGestureId: String?,
        notes: String = ""
    ): Gesture {
        val id = UUID.randomUUID().toString()
        val gesture = Gesture(
            id = id,
            name = name.trim().ifEmpty { "Untitled gesture" },
            actionType = actionType.name,
            actionConfigJson = actionConfigJson,
            templateJson = gson.toJson(template.copy(gestureId = id)),
            sampleCount = template.samples.size,
            confidenceThreshold = confidenceThreshold.coerceIn(0f, 1f),
            requiredHand = requiredHand?.name,
            cancellationGestureId = cancellationGestureId,
            createdAt = System.currentTimeMillis(),
            enabled = true,
            notes = notes
        )
        gestureDao.upsert(gesture)
        return gesture
    }

    /** Replace the training samples of an existing gesture (re-record without losing the action). */
    suspend fun replaceTemplate(gesture: Gesture, template: StoredTemplate): Gesture {
        val updated = gesture.copy(
            templateJson = gson.toJson(template.copy(gestureId = gesture.id)),
            sampleCount = template.samples.size
        )
        gestureDao.upsert(updated)
        return updated
    }

    /** Re-bind an existing gesture to a new action, keeping its recorded samples. */
    suspend fun saveGestureKeepId(existing: Gesture, type: com.handmotion.ai.action.ActionType, config: String) {
        gestureDao.upsert(existing.copy(actionType = type.name, actionConfigJson = config))
    }

    suspend fun setEnabled(gesture: Gesture, enabled: Boolean) {
        gestureDao.upsert(gesture.copy(enabled = enabled))
    }

    suspend fun setEnabledSequence(sequence: GestureSequence, enabled: Boolean) {
        sequenceDao.upsert(sequence.copy(enabled = enabled))
    }

    /** Create an exact copy with fresh ids and a "(copy)" suffix. */
    suspend fun duplicateGesture(id: String): Gesture? {
        val original = gestureDao.getById(id) ?: return null
        val newId = UUID.randomUUID().toString()
        val t = gson.fromJson(original.templateJson, StoredTemplate::class.java)
            .copy(gestureId = newId, recordedAt = System.currentTimeMillis())
        val copy = original.copy(
            id = newId,
            name = "${original.name} (copy)",
            templateJson = gson.toJson(t),
            createdAt = System.currentTimeMillis(),
            enabled = true
        )
        gestureDao.upsert(copy)
        return copy
    }

    suspend fun deleteGesture(id: String) {
        gestureDao.deleteById(id)
    }

    suspend fun saveSequence(sequence: GestureSequence) {
        sequenceDao.upsert(sequence)
    }

    suspend fun deleteSequence(id: String) {
        sequenceDao.deleteById(id)
    }

    /** Load all enabled gestures into the recognizer (called on app start and after changes). */
    suspend fun loadIntoRecognizer(recognizer: Recognizer) {
        recognizer.clear()
        for (g in gestureDao.listEnabled()) {
            addGestureToRecognizer(recognizer, g)
        }
    }

    fun addGestureToRecognizer(recognizer: Recognizer, g: Gesture) {
        val template = runCatching { gson.fromJson(g.templateJson, StoredTemplate::class.java) }.getOrNull()
            ?: return
        val required = g.requiredHand?.let { runCatching { HandSide.valueOf(it) }.getOrNull() }
        recognizer.addOrUpdate(
            g.id,
            g.name,
            template,
            RecognitionConfig(
                confidenceThreshold = g.confidenceThreshold,
                requiredHand = required
            )
        )
    }

    // ---------- Export / import ----------

    /** Serialize the whole library (gestures + sequences) to a JSON string. */
    suspend fun exportLibraryJson(): String {
        val gestures = gestureDao.listAll()
        val sequences = sequenceDao.listAll()
        val root = JSONObject()
        root.put("format", EXPORT_FORMAT)
        root.put("version", EXPORT_VERSION)
        root.put("exportedAt", System.currentTimeMillis())
        root.put("gestures", JSONArray(gson.toJson(gestures)))
        root.put("sequences", JSONArray(gson.toJson(sequences)))
        return root.toString(2)
    }

    fun exportToUri(uri: Uri, json: String) {
        context.contentResolver.openOutputStream(uri, "w")?.use { os ->
            os.write(json.toByteArray(Charsets.UTF_8))
        } ?: error("Cannot open output stream for $uri")
    }

    /**
     * Import a library file. Existing gestures are kept; imported gestures receive
     * fresh ids when their id already exists locally. Returns the number imported.
     */
    suspend fun importLibrary(uri: Uri): Int {
        val json = context.contentResolver.openInputStream(uri)?.bufferedReader()?.use { it.readText() }
            ?: throw IllegalStateException("Cannot read file")
        val root = JSONObject(json)
        require(root.optString("format") == EXPORT_FORMAT) { "Not a HandMotion AI library file" }

        val idRemap = HashMap<String, String>()
        var imported = 0

        val gesturesArr = root.optJSONArray("gestures") ?: JSONArray()
        val gestureType = object : TypeToken<List<Gesture>>() {}.type
        val importedGestures: List<Gesture> = gson.fromJson(gesturesArr.toString(), gestureType)
        for (g in importedGestures) {
            val ok = runCatching {
                val exists = gestureDao.getById(g.id) != null
                val newId = if (exists) UUID.randomUUID().toString() else g.id
                if (newId != g.id) {
                    idRemap[g.id] = newId
                    val t = gson.fromJson(g.templateJson, StoredTemplate::class.java)
                        .copy(gestureId = newId)
                    gestureDao.upsert(g.copy(id = newId, templateJson = gson.toJson(t)))
                } else {
                    gestureDao.upsert(g)
                }
            }.isSuccess
            if (ok) imported++
        }

        val sequencesArr = root.optJSONArray("sequences") ?: JSONArray()
        val sequenceType = object : TypeToken<List<GestureSequence>>() {}.type
        val importedSequences: List<GestureSequence> = gson.fromJson(sequencesArr.toString(), sequenceType)
        for (seq in importedSequences) {
            // Remap gesture references and the cancellation gesture (skip malformed rows).
            runCatching {
                val ids = runCatching {
                    JSONArray(seq.gestureIdsJson).let { arr -> (0 until arr.length()).map { arr.getString(it) } }
                }.getOrDefault(emptyList())
                val remappedIds = ids.map { idRemap[it] ?: it }
                val remappedCancel = seq.cancellationGestureId?.let { idRemap[it] ?: it }
                val newId = if (sequenceDao.getById(seq.id) != null) UUID.randomUUID().toString() else seq.id
                sequenceDao.upsert(
                    seq.copy(
                        id = newId,
                        gestureIdsJson = JSONArray(remappedIds).toString(),
                        cancellationGestureId = remappedCancel
                    )
                )
            }
        }
        return imported
    }
}
