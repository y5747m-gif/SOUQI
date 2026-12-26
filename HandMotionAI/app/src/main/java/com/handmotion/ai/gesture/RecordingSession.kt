package com.handmotion.ai.gesture

import com.google.mediapipe.tasks.components.containers.NormalizedLandmark

/**
 * Accumulates one or more recorded repetitions ("samples") of a user's gesture.
 * The Studio asks the user to perform the movement 3-5 times; each repetition
 * becomes one sample used to train the personalised DTW classifier.
 */
class RecordingSession(private val hand: HandSide) {

    private val samples = ArrayList<List<RawFrame>>()
    private var current: ArrayList<RawFrame>? = null

    val sampleCount get() = samples.size
    val isRecording get() = current != null
    val totalFrames get() = samples.sumOf { it.size }

    /** Begin capturing a new repetition. Discards any in-progress sample. */
    fun startSample() {
        current = ArrayList()
    }

    /** Append one detected hand pose. Returns true if accepted. */
    fun addFrame(landmarks: List<NormalizedLandmark>, t: Long): Boolean {
        val c = current ?: return false
        if (landmarks.size != 21) return false
        c.add(RawFrame(t, hand, landmarks.toList()))
        return true
    }

    /** Finish the current repetition and return its extracted features. */
    fun endSample(): SequenceFeatures? {
        val c = current ?: return null
        current = null
        if (c.isEmpty()) return null
        val seq = HandFeatureExtractor.buildSequence(c)
        samples.add(c)
        return seq
    }

    fun cancelSample() { current = null }

    fun durationsMs(): List<Long> = samples.map { it.last().t - it.first().t }
    fun refLengths(): List<Float> = samples.map { HandFeatureExtractor.refLength(it.first().lm) }

    /** Analysis summary used by the Studio before saving. */
    fun analyze(): String {
        if (samples.isEmpty()) return "No samples recorded yet."
        val durs = durationsMs()
        val avg = durs.average()
        val fps = if (avg > 0) (samples.sumOf { it.size } / samples.size) / (avg / 1000.0) else 0.0
        return "Samples: ${samples.size} | avg duration %.2f s | ~%.0f fps | frames: ${totalFrames}".format(
            avg / 1000.0, fps
        )
    }

    /** Build the serialisable, trained classifier from all recorded samples. */
    fun buildTemplate(gestureId: String): StoredTemplate {
        val sampleVecs = samples.map { sample ->
            val seq = HandFeatureExtractor.buildSequence(sample)
            seq.frames.map { it.vector().toList() }
        }
        return StoredTemplate(
            gestureId = gestureId,
            hand = hand,
            samples = sampleVecs,
            refLengths = refLengths(),
            durationsMs = durationsMs()
        )
    }

    fun clear() {
        samples.clear()
        current = null
    }
}
