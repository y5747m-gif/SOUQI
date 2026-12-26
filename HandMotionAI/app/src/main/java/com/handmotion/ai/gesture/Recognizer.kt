package com.handmotion.ai.gesture

import kotlin.system.measureTimeMillis

/**
 * The live recogniser. Holds the user's personal gesture library (each gesture
 * is a multi-template DTW classifier) and matches an incoming hand-movement
 * sequence against it — entirely on-device, no network.
 */
class Recognizer {

    data class Candidate(
        val gestureId: String,
        val name: String,
        val distance: Float,
        val confidence: Float
    )

    data class RecognitionResult(
        val best: Candidate?,
        val ranked: List<Candidate>,
        val latencyMs: Long,
        val frameCount: Int
    )

    private data class RuntimeTemplate(
        val gestureId: String,
        val name: String,
        val samples: List<List<FloatArray>>,  // pre-flattened frame vectors
        val config: RecognitionConfig
    )

    private val templates = LinkedHashMap<String, RuntimeTemplate>()

    fun size() = templates.size
    fun gestureIds() = templates.keys.toList()

    fun addOrUpdate(
        gestureId: String,
        name: String,
        stored: StoredTemplate,
        config: RecognitionConfig
    ) {
        val samples = stored.samples.map { sample ->
            sample.map { FrameFeature.fromVector(it.toFloatArray()) }.map { it.vector() }
        }
        templates[gestureId] = RuntimeTemplate(gestureId, name, samples, config)
    }

    fun remove(gestureId: String) {
        templates.remove(gestureId)
    }

    fun clear() = templates.clear()

    /**
     * Match a live sequence against every gesture in the library.
     * A gesture whose recorded [RecognitionConfig.requiredHand] does not match
     * the live hand is returned with confidence 0 (it can never win).
     */
    fun recognize(seq: SequenceFeatures): RecognitionResult {
        val live = seq.vector()
        val ranked = ArrayList<Candidate>()

        val latency = measureTimeMillis {
            for (t in templates.values) {
                if (t.config.requiredHand != null && t.config.requiredHand != seq.hand) {
                    ranked.add(Candidate(t.gestureId, t.name, Float.POSITIVE_INFINITY, 0f))
                    continue
                }

                var bestDist = Float.POSITIVE_INFINITY
                for (sample in t.samples) {
                    val d = DtwClassifier.distance(live, sample, t.config.dtwBandRatio)
                    if (d < bestDist) bestDist = d
                }
                val conf = DtwClassifier.toConfidence(bestDist, t.config.distanceScale)
                ranked.add(Candidate(t.gestureId, t.name, bestDist, conf))
            }
            ranked.sortByDescending { it.confidence }
        }

        // Best candidate must clear its own confidence threshold.
        val best = ranked.firstOrNull { it.confidence >= templates[it.gestureId]!!.config.confidenceThreshold }
        return RecognitionResult(best, ranked, latency, live.size)
    }

    /** Plaintext explanation of why/why-not for the Testing Lab. */
    fun explain(result: RecognitionResult): String {
        if (result.best == null) {
            val top = result.ranked.firstOrNull()
            return if (top == null) "No gestures in library."
            else "Top match '${top.name}' confidence ${"%.0f".format(top.confidence * 100)}% " +
                    "below its threshold."
        }
        return "Recognised '${result.best.name}' @ ${"%.0f".format(result.best.confidence * 100)}%, " +
                "${result.frameCount} frames, ${result.latencyMs} ms."
    }
}
