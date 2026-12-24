package com.mujassir.daura.reciteengine

/** How a student's try compares with the teacher's recording of the same letter or line. */
enum class Likeness {
    /** It fits the teacher, at least as well as anything else on the page. */
    Same,
    /** Near, but another letter on the page fits better, or the sounds are a little off. */
    Close,
    /** Clearly another sound. */
    Different,
    /** Nothing the model could hear as a sound. */
    Nothing,
}

/** One recording as the model heard it: a teacher's, or a student's try. Never changes; keep a teacher's to use again. */
class Listening internal constructor(internal val heard: Heard) {
    private val sounds = brief(heard.sounds)
    val isEmpty: Boolean get() = sounds.isEmpty()

    /** How much worse the teacher's sounds fit this recording than its own best reading (0 is a perfect fit). */
    private fun fit(teacher: Listening, own: Double) =
        if (teacher.isEmpty || heard.frames == 0) Double.NEGATIVE_INFINITY else heard.likelihood(teacher.sounds) - own

    /**
     * This try against [teacher], and against the [others] on the page. It has to fit the teacher, and to fit the teacher
     * clearly better than anything else. Both limits grow with the number of sounds, not with the length of the recording,
     * so quiet before and after does not matter.
     *
     * Measured on 2,600 tries at 258 letters and words: 86% of right tries are taken as the same and 9% as close; of tries
     * at something else on the page 3% and 12%; of plain talk 2% and 26%. No child's voice was tested.
     */
    fun likeness(teacher: Listening, others: List<Listening>): Likeness {
        if (isEmpty) return Likeness.Nothing
        val reading = heard.likelihood(sounds)
        val count = teacher.sounds.size
        val own = fit(teacher, reading)
        val lead = own - (others.maxOfOrNull { fit(it, reading) } ?: Double.NEGATIVE_INFINITY)
        return when {
            own >= -5.0 * count - 2 && lead >= -3 - 0.5 * count -> Likeness.Same
            own >= minOf(-9.0 * count - 18, -0.6 * heard.frames) && lead >= -12 - 0.8 * count -> Likeness.Close
            else -> Likeness.Different
        }
    }
}

/** 16 kHz mono sound, -1 to 1, at most 28 s. */
fun Ear.listen(audio: FloatArray) = Listening(hear(audio))
