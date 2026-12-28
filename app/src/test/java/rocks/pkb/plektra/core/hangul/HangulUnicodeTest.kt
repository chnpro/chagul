package rocks.pkb.plektra.core.hangul

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.text.Normalizer

class HangulUnicodeTest {

    @Test
    fun everyModernSyllableMatchesUnicodeNfdAndRecomposesFromItsCompatibilityJamo() {
        // Map the JVM's conjoining jamo to compatibility characters independently of the engine.
        val leading = "ㄱㄲㄴㄷㄸㄹㅁㅂㅃㅅㅆㅇㅈㅉㅊㅋㅌㅍㅎ"
        val vowels = "ㅏㅐㅑㅒㅓㅔㅕㅖㅗㅘㅙㅚㅛㅜㅝㅞㅟㅠㅡㅢㅣ"
        val trailing = "ㄱㄲㄳㄴㄵㄶㄷㄹㄺㄻㄼㄽㄾㄿㅀㅁㅂㅄㅅㅆㅇㅈㅊㅋㅌㅍㅎ"

        for (syllable in '\uAC00'..'\uD7A3') {
            val text = syllable.toString()
            val nfd = Normalizer.normalize(text, Normalizer.Form.NFD)
            val initial = leading[nfd[0] - '\u1100']
            val medial = vowels[nfd[1] - '\u1161']
            val tail = nfd.getOrNull(2)?.let { trailing[it - '\u11A8'] }

            val parts = checkNotNull(HangulState.decompose(syllable)) { text }
            assertEquals(text, initial, parts.initial)
            assertEquals(text, medial, parts.medial)
            assertEquals(text, tail, parts.finalConsonant)
            assertEquals(text, parts.text)
            assertSyllable("$initial$medial" + tail?.toString().orEmpty(), text)
        }
    }

    @Test
    fun dubeolsikInputsProduceAll11172SyllablesInUnicodeOrder() {
        val initials = "ㄱㄲㄴㄷㄸㄹㅁㅂㅃㅅㅆㅇㅈㅉㅊㅋㅌㅍㅎ"
        val vowels = "ㅏ ㅐ ㅑ ㅒ ㅓ ㅔ ㅕ ㅖ ㅗ ㅗㅏ ㅗㅐ ㅗㅣ ㅛ ㅜ ㅜㅓ ㅜㅔ ㅜㅣ ㅠ ㅡ ㅡㅣ ㅣ".split(' ')
        val finals = listOf(
            "", "ㄱ", "ㄲ", "ㄱㅅ", "ㄴ", "ㄴㅈ", "ㄴㅎ", "ㄷ", "ㄹ", "ㄹㄱ", "ㄹㅁ", "ㄹㅂ", "ㄹㅅ", "ㄹㅌ",
            "ㄹㅍ", "ㄹㅎ", "ㅁ", "ㅂ", "ㅂㅅ", "ㅅ", "ㅆ", "ㅇ", "ㅈ", "ㅊ", "ㅋ", "ㅌ", "ㅍ", "ㅎ"
        )
        var codePoint = 0xAC00
        for (initial in initials) {
            for (vowel in vowels) {
                for (tail in finals) {
                    assertSyllable("$initial$vowel$tail", codePoint.toChar().toString())
                    codePoint++
                }
            }
        }
        assertEquals(0xD7A3, codePoint - 1)
    }

    @Test
    fun decompositionRejectsCharactersOutsideTheModernSyllableRange() {
        for (character in listOf('\uABFF', '\uD7A4', 'ㄱ', 'ㅘ', 'A')) {
            assertNull(HangulState.decompose(character))
        }
    }

    private fun assertSyllable(keys: String, expected: String) {
        val composer = HangulComposer()
        for (key in keys) {
            val result = composer.input(key)
            assertTrue(keys, result.consumed)
            assertEquals(keys, "", result.committedText)
            assertEquals(keys, composer.state.text, result.composingText)
        }
        assertEquals(keys, expected, composer.state.text)
        assertEquals(keys, HangulResult(expected, "", true), composer.commit())
    }
}
