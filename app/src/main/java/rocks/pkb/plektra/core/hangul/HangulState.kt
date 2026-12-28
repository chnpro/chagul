package rocks.pkb.plektra.core.hangul

// Unicode syllable order. Final index zero is reserved for a syllable without a final.
internal const val INITIALS = "ㄱㄲㄴㄷㄸㄹㅁㅂㅃㅅㅆㅇㅈㅉㅊㅋㅌㅍㅎ"
internal const val MEDIALS = "ㅏㅐㅑㅒㅓㅔㅕㅖㅗㅘㅙㅚㅛㅜㅝㅞㅟㅠㅡㅢㅣ"
internal const val FINALS = "ㄱㄲㄳㄴㄵㄶㄷㄹㄺㄻㄼㄽㄾㄿㅀㅁㅂㅄㅅㅆㅇㅈㅊㅋㅌㅍㅎ"
private val FINAL_COUNT = FINALS.length + 1

/**
 * Immutable snapshot of the active syllable or standalone compatibility jamo.
 * A standalone consonant occupies the initial slot unless it can only be a final (e.g. ㄳ).
 */
class HangulState internal constructor(
    val initial: Char? = null,
    val medial: Char? = null,
    val finalConsonant: Char? = null
) {
    val text: String = if (initial != null && medial != null) {
        val stem = INITIALS.indexOf(initial) * MEDIALS.length + MEDIALS.indexOf(medial)
        val tail = finalConsonant?.let { FINALS.indexOf(it) + 1 } ?: 0
        ('가' + (stem * FINAL_COUNT + tail)).toString()
    } else {
        (initial ?: medial ?: finalConsonant)?.toString().orEmpty()
    }

    companion object {
        val EMPTY = HangulState()

        /** Returns the three compatibility jamo slots of a modern syllable, or null outside 가..힣. */
        fun decompose(syllable: Char): HangulState? {
            if (syllable !in '가'..'힣') return null
            val offset = syllable - '가'
            val stem = offset / FINAL_COUNT
            return HangulState(
                initial = INITIALS[stem / MEDIALS.length],
                medial = MEDIALS[stem % MEDIALS.length],
                finalConsonant = FINALS.getOrNull(offset % FINAL_COUNT - 1)
            )
        }
    }
}
