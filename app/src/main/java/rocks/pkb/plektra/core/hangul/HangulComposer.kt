package rocks.pkb.plektra.core.hangul

/**
 * Replace the previous composition with [committedText] followed by [composingText].
 * Only the latter remains editable by the composer. When [consumed] is false, nothing changed.
 */
data class HangulResult(
    val committedText: String,
    val composingText: String,
    val consumed: Boolean
)

/** One independent composer per input target. The caller owns all committed text. */
class HangulComposer internal constructor(
    private val onPrefix: ((List<HangulState>) -> Unit)?
) {
    constructor() : this(null)

    /** Only restore steps that this composer previously emitted for the verified prefix. */
    internal fun restore(verifiedSteps: List<HangulState>) {
        steps.clear()
        steps.addAll(verifiedSteps)
    }

    internal fun snapshot(): List<HangulState> = steps.toList()

    internal class Replacement(
        val prefix: List<HangulState>,
        val active: List<HangulState>
    )

    /** Replay only the active syllable, without publishing a prefix to the real word history. */
    internal fun reinterpret(before: List<HangulState>, shifted: Char): Replacement {
        var prefix = emptyList<HangulState>()
        val preview = HangulComposer { prefix = it }
        preview.restore(before)
        check(preview.input(shifted).consumed)
        return Replacement(prefix, preview.snapshot())
    }

    // At most one initial, two vowel inputs and two final inputs. A direct jamo takes one step.
    private val steps = ArrayDeque<HangulState>(5)

    internal val hasSingleStep: Boolean get() = steps.size == 1

    val state: HangulState
        get() = steps.lastOrNull() ?: HangulState.EMPTY

    /** Accepts one modern compatibility jamo. The caller decides when other inputs end composition. */
    fun input(jamo: Char): HangulResult = when (jamo) {
        in MEDIALS -> inputVowel(jamo)
        in INITIALS, in FINALS -> inputConsonant(jamo)
        else -> result(consumed = false)
    }

    /**
     * Undo one input in the active composition. Direct compounds and shifted jamo are atomic.
     * After a final moves, deleting the vowel leaves the moved initial in the new composition.
     * Both deletion policies still need comparison with the iPhone Korean keyboard.
     */
    fun backspace(): HangulResult {
        if (steps.isEmpty()) return result(consumed = false)
        steps.removeLast()
        return result()
    }

    /** Emit the active text once and forget its input history. */
    fun commit(): HangulResult {
        val text = state.text
        reset()
        return result(committedText = text, consumed = text.isNotEmpty())
    }

    /** Discard the composition without emitting text. */
    fun reset() {
        steps.clear()
    }

    private fun inputConsonant(consonant: Char): HangulResult {
        val current = state
        if (current.initial != null && current.medial != null) {
            val tail = current.finalConsonant
            val nextFinal = if (tail == null) {
                consonant.takeIf { it in FINALS }
            } else {
                FINAL_CLUSTERS[tail to consonant]
            }
            if (nextFinal != null) return extend(HangulState(current.initial, current.medial, nextFinal))
        }

        // Outside a syllable, adjacent consonants stay separate even for pairs like ㄱㅅ.
        val next = if (consonant in INITIALS) {
            HangulState(initial = consonant)
        } else {
            HangulState(finalConsonant = consonant)
        }
        return start(next)
    }

    private fun inputVowel(vowel: Char): HangulResult {
        val current = state
        val medial = current.medial
        val tail = current.finalConsonant
        if (medial == null) {
            if (current.initial != null) return extend(HangulState(current.initial, vowel))
        } else if (tail != null) {
            // Only a cluster leaves a consonant behind. ㄲ and ㅆ move as a whole.
            val parts = FINAL_PARTS[tail]
            val prefix = HangulState(current.initial, medial, parts?.first)
            onPrefix?.let { save ->
                // The last input moved to the next syllable. For a directly typed cluster
                // its remaining half was never a separate step, so keep that half here.
                val preceding = steps.dropLast(1)
                save(if (preceding.last().text == prefix.text) preceding else preceding + prefix)
            }
            val moved = parts?.second ?: tail
            reset()
            steps.addLast(HangulState(initial = moved))
            return extend(HangulState(moved, vowel), prefix.text)
        } else {
            val combined = COMPOUND_VOWELS[medial to vowel]
            if (combined != null) return extend(HangulState(current.initial, combined))
        }
        return start(HangulState(medial = vowel))
    }

    private fun start(next: HangulState): HangulResult {
        val committed = state.text
        if (steps.isNotEmpty()) onPrefix?.invoke(steps.toList())
        reset()
        return extend(next, committed)
    }

    private fun extend(next: HangulState, committedText: String = ""): HangulResult {
        steps.addLast(next)
        return result(committedText)
    }

    private fun result(committedText: String = "", consumed: Boolean = true) =
        HangulResult(committedText, state.text, consumed)

    private companion object {
        val COMPOUND_VOWELS = mapOf(
            ('ㅗ' to 'ㅏ') to 'ㅘ', ('ㅗ' to 'ㅐ') to 'ㅙ', ('ㅗ' to 'ㅣ') to 'ㅚ',
            ('ㅜ' to 'ㅓ') to 'ㅝ', ('ㅜ' to 'ㅔ') to 'ㅞ', ('ㅜ' to 'ㅣ') to 'ㅟ',
            ('ㅡ' to 'ㅣ') to 'ㅢ'
        )
        val FINAL_CLUSTERS = mapOf(
            ('ㄱ' to 'ㅅ') to 'ㄳ', ('ㄴ' to 'ㅈ') to 'ㄵ', ('ㄴ' to 'ㅎ') to 'ㄶ',
            ('ㄹ' to 'ㄱ') to 'ㄺ', ('ㄹ' to 'ㅁ') to 'ㄻ', ('ㄹ' to 'ㅂ') to 'ㄼ',
            ('ㄹ' to 'ㅅ') to 'ㄽ', ('ㄹ' to 'ㅌ') to 'ㄾ', ('ㄹ' to 'ㅍ') to 'ㄿ',
            ('ㄹ' to 'ㅎ') to 'ㅀ', ('ㅂ' to 'ㅅ') to 'ㅄ'
        )
        val FINAL_PARTS = FINAL_CLUSTERS.entries.associate { (parts, cluster) -> cluster to parts }
    }
}
