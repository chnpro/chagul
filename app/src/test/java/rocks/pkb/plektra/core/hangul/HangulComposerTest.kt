package rocks.pkb.plektra.core.hangul

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class HangulComposerTest {

    @Test
    fun aSyllableGrowsWithoutCommittingIntermediateSteps() {
        val composer = HangulComposer()
        assertEquals(HangulResult("", "ㅎ", true), composer.input('ㅎ'))
        assertEquals(HangulResult("", "하", true), composer.input('ㅏ'))
        val beforeFinal = composer.state
        assertEquals(HangulResult("", "한", true), composer.input('ㄴ'))
        assertEquals('ㅎ', composer.state.initial)
        assertEquals('ㅏ', composer.state.medial)
        assertEquals('ㄴ', composer.state.finalConsonant)
        assertEquals("하", beforeFinal.text)
        assertNull(beforeFinal.finalConsonant)
    }

    @Test
    fun wordsPreserveEveryCommittedSyllableInOrder() {
        assertComposition("ㅎㅏㄴㄱㅡㄹ", "한글")
        assertComposition("ㄷㅐㅎㅏㄴㅁㅣㄴㄱㅜㄱ", "대한민국")
        assertComposition("ㅇㅏㄴㄴㅕㅇㅎㅏㅅㅔㅇㅛ", "안녕하세요")
        assertComposition("ㅇㅣㄹㄱ", "읽")
    }

    @Test
    fun eachModernCompatibilityJamoCanStandAlone() {
        for (jamo in '\u3131'..'\u3163') {
            assertDeletion(jamo.toString(), jamo.toString(), "")
        }
        assertComposition("ㄳㅏ", "ㄳㅏ")
        assertComposition("ㅏㄴㅏ", "ㅏ나")
        assertComposition("ㅣㅜ", "ㅣㅜ")
    }

    @Test
    fun onlyStandardCompoundVowelsJoinAndUndoInInputOrder() {
        assertVowel("ㅗㅏ", "ㅘ", "와", "오")
        assertVowel("ㅗㅐ", "ㅙ", "왜", "오")
        assertVowel("ㅗㅣ", "ㅚ", "외", "오")
        assertVowel("ㅜㅓ", "ㅝ", "워", "우")
        assertVowel("ㅜㅔ", "ㅞ", "웨", "우")
        assertVowel("ㅜㅣ", "ㅟ", "위", "우")
        assertVowel("ㅡㅣ", "ㅢ", "의", "으")
    }

    @Test
    fun nonstandardVowelSequencesStartANewStandaloneVowel() {
        assertComposition("ㅏㅣ", "ㅏㅣ")
        assertComposition("ㅓㅣ", "ㅓㅣ")
        assertComposition("ㅑㅣ", "ㅑㅣ")
        assertComposition("ㅕㅣ", "ㅕㅣ")
        assertComposition("ㄱㅗㅏㅣ", "과ㅣ")
        assertComposition("ㅇㅜㅓㅣ", "워ㅣ")
        assertComposition("ㅗㅗㅏ", "ㅗㅘ")
    }

    @Test
    fun allFinalClustersFormUndoAndSplitBeforeAVowel() {
        assertCluster("ㄴㅓㄱㅅ", 'ㄳ', "넋", "넉", "사")
        assertCluster("ㅇㅏㄴㅈ", 'ㄵ', "앉", "안", "자")
        assertCluster("ㅇㅏㄴㅎ", 'ㄶ', "않", "안", "하")
        assertCluster("ㄷㅏㄹㄱ", 'ㄺ', "닭", "달", "가")
        assertCluster("ㅅㅏㄹㅁ", 'ㄻ', "삶", "살", "마")
        assertCluster("ㅂㅏㄹㅂ", 'ㄼ', "밟", "발", "바")
        assertCluster("ㄱㅗㄹㅅ", 'ㄽ', "곬", "골", "사")
        assertCluster("ㅎㅏㄹㅌ", 'ㄾ', "핥", "할", "타")
        assertCluster("ㅇㅡㄹㅍ", 'ㄿ', "읊", "을", "파")
        assertCluster("ㅅㅣㄹㅎ", 'ㅀ', "싫", "실", "하")
        assertCluster("ㄱㅏㅂㅅ", 'ㅄ', "값", "갑", "사")
    }

    @Test
    fun aSingleFinalMovesToTheNextInitial() {
        val composer = assertComposition("ㅎㅏㄴ", "한")
        assertEquals(HangulResult("하", "나", true), composer.input('ㅏ'))
        assertEquals('ㄴ', composer.state.initial)
        assertNull(composer.state.finalConsonant)
        assertComposition("ㄱㅗㅏㄴㅣ", "과니")
        assertComposition("ㅂㅏㅇㅓ", "바어")
        assertComposition("ㄱㅏㄴㅏㄷㅏ", "가나다")
    }

    @Test
    fun onlyTheSecondConsonantOfAClusterMoves() {
        assertComposition("ㄷㅏㄹㄱㅏ", "달가")
        assertComposition("ㄱㅏㅂㅅㅣ", "갑시")
        assertComposition("ㅇㅏㄴㅈㅏ", "안자")
        assertComposition("ㅇㅣㄹㄱㅗㅏ", "일과")
    }

    @Test
    fun explicitDoubleFinalsMoveIntact() {
        val giyeok = assertComposition("ㅇㅏㄲ", "앆")
        assertEquals(HangulResult("아", "까", true), giyeok.input('ㅏ'))
        val siot = assertComposition("ㅇㅏㅆ", "았")
        assertEquals(HangulResult("아", "싸", true), siot.input('ㅏ'))
        assertComposition("ㅇㅏㄲㅏ", "아까")
    }

    @Test
    fun illegalFinalsAndInvalidClustersBeginANewComposition() {
        for (consonant in "ㄸㅃㅉ") {
            val composer = assertComposition("ㄱㅏ", "가")
            assertEquals(HangulResult("가", consonant.toString(), true), composer.input(consonant))
        }
        assertComposition("ㄱㅏㄸㅏ", "가따")
        assertComposition("ㄱㅏㄴㄱ", "간ㄱ")
        assertComposition("ㄱㅏㄴㄱㅏ", "간가")
        assertComposition("ㄱㅏㅂㅅㅅㅣ", "값시")
        assertComposition("ㄱㅏㄲㅅㅏ", "갂사")
    }

    @Test
    fun repeatedKeysAcrossSyllablesStaySeparate() {
        assertComposition("ㅎㅏㄱㄱㅛ", "학교")
        assertComposition("ㄱㅜㄱㄱㅏ", "국가")
        assertComposition("ㄱㅏㄱㄱㅏㄱ", "각각")
        assertComposition("ㅇㅏㄱㄱㅏ", "악가")
        assertComposition("ㅇㅏㅅㅅㅏ", "앗사")
    }

    @Test
    fun standaloneAbbreviationsAndRepeatedJamoArePreserved() {
        for (keys in listOf("ㅋㅋㅋ", "ㅎㅎㅎ", "ㅠㅠ", "ㄱㄱ", "ㄱㅅ", "ㄴㅈ", "ㄹㄱ", "ㅂㅅ")) {
            assertComposition(keys, keys)
        }
        for (jamo in "ㄱㄷㅂㅅㅈㅐㅔㅑㅕ") {
            assertComposition("$jamo$jamo", "$jamo$jamo")
        }
        assertComposition("ㄱㄱㅏ", "ㄱ가")
        assertComposition("ㄱㅅㅏ", "ㄱ사")
    }

    @Test
    fun shiftedConsonantsAndVowelsEachTakeOneInput() {
        assertDeletion("ㄲㅏ", "까", "ㄲ", "")
        assertDeletion("ㄸㅏ", "따", "ㄸ", "")
        assertDeletion("ㅃㅏ", "빠", "ㅃ", "")
        assertDeletion("ㅆㅏ", "싸", "ㅆ", "")
        assertDeletion("ㅉㅏ", "짜", "ㅉ", "")
        assertDeletion("ㅇㅒ", "얘", "ㅇ", "")
        assertDeletion("ㅇㅖ", "예", "ㅇ", "")
        assertDeletion("ㅂㅏㄲ", "밖", "바", "ㅂ", "")
        assertDeletion("ㅇㅣㅆ", "있", "이", "ㅇ", "")
    }

    @Test
    fun backspaceReversesOnlyTheActualInputsOfTheActiveSyllable() {
        assertDeletion("ㅎㅏㄴ", "한", "하", "ㅎ", "")
        assertDeletion("ㄱㅗㅏ", "과", "고", "ㄱ", "")
        assertDeletion("ㄷㅏㄹㄱ", "닭", "달", "다", "ㄷ", "")
        assertDeletion("ㄱㅗㅏㄴㅎ", "괂", "관", "과", "고", "ㄱ", "")
        assertDeletion("ㄱㅘ", "과", "ㄱ", "")
        assertDeletion("ㄷㅏㄺ", "닭", "다", "ㄷ", "")
    }

    @Test
    fun deletionAfterMovementStopsAtTheNewSyllableBoundary() {
        assertDeletion("ㅎㅏㄴㅏ", "하나", "ㄴ", "")
        assertDeletion("ㄷㅏㄹㄱㅏ", "달가", "ㄱ", "")
        assertDeletion("ㅇㅏㄲㅏ", "아까", "ㄲ", "")
        assertDeletion("ㅇㅣㄹㄱㅗㅏ", "일과", "고", "ㄱ", "")
        assertDeletion("ㄱㅅ", "ㄱㅅ", "")
    }

    @Test
    fun eachResultEmitsOnlyTheNewlyCommittedPrefix() {
        val composer = assertComposition("ㅎㅏㄴ", "한")
        assertEquals(HangulResult("한", "ㄱ", true), composer.input('ㄱ'))
        assertEquals(HangulResult("", "그", true), composer.input('ㅡ'))
        assertEquals(HangulResult("", "글", true), composer.input('ㄹ'))
        assertEquals(HangulResult("글", "", true), composer.commit())
        assertEquals(HangulResult("", "", false), composer.commit())
        assertEquals(HangulResult("", "", false), composer.backspace())
        assertEquals(HangulResult("", "ㅏ", true), composer.input('ㅏ'))
    }

    @Test
    fun explicitCommitPreventsJoiningWithTheVeryNextInput() {
        val composer = assertComposition("ㄱ", "ㄱ")
        assertEquals(HangulResult("ㄱ", "", true), composer.commit())
        assertEquals(HangulResult("", "ㅗ", true), composer.input('ㅗ'))
        assertEquals(HangulResult("ㅗ", "", true), composer.commit())
        assertEquals(HangulResult("", "ㅏ", true), composer.input('ㅏ'))
    }

    @Test
    fun resetDiscardsEvenPartiallyDeletedInput() {
        val composer = assertComposition("ㄷㅏㄹㄱ", "닭")
        composer.backspace()
        composer.reset()
        assertEquals("", composer.state.text)
        assertEquals(HangulResult("", "", false), composer.backspace())
        assertEquals(HangulResult("", "ㅏ", true), composer.input('ㅏ'))
        composer.reset()
        assertEquals(HangulResult("", "", false), composer.commit())
    }

    @Test
    fun emptyBackspaceIsNotConsumed() {
        val composer = HangulComposer()
        assertEquals(HangulResult("", "", false), composer.backspace())
        composer.input('ㄱ')
        assertEquals(HangulResult("", "", true), composer.backspace())
        assertEquals(HangulResult("", "", false), composer.backspace())
    }

    @Test
    fun unsupportedCharactersLeaveCompositionForTheCallerToResolve() {
        val composer = assertComposition("ㄱㅗ", "고")
        for (character in " .\nA한\u1100\u3164") {
            assertEquals(HangulResult("", "고", false), composer.input(character))
        }
        assertEquals(HangulResult("", "과", true), composer.input('ㅏ'))
    }

    @Test
    fun independentTargetsDoNotShareInputOrDeletionHistory() {
        val first = assertComposition("ㄱㅗ", "고")
        val second = assertComposition("ㄷㅏㄹ", "달")
        assertEquals(HangulResult("", "과", true), first.input('ㅏ'))
        assertEquals(HangulResult("", "닭", true), second.input('ㄱ'))
        assertEquals(HangulResult("", "고", true), first.backspace())
        second.reset()
        assertEquals(HangulResult("고", "", true), first.commit())
        assertEquals(HangulResult("", "", false), second.backspace())
    }

    private fun assertVowel(keys: String, vowel: String, syllable: String, stem: String) {
        assertDeletion(keys, vowel, keys.take(1), "")
        assertDeletion("ㅇ$keys", syllable, stem, "ㅇ", "")
        assertDeletion("ㅇ$vowel", syllable, "ㅇ", "")
    }

    private fun assertCluster(keys: String, cluster: Char, syllable: String, remaining: String, next: String) {
        val composer = assertComposition(keys, syllable)
        assertEquals(keys, cluster, composer.state.finalConsonant)
        assertEquals(keys, HangulResult("", remaining, true), composer.backspace())
        assertEquals(keys, HangulResult("", syllable, true), composer.input(keys.last()))
        assertEquals(keys, HangulResult(remaining, next, true), composer.input('ㅏ'))

        val direct = assertComposition(keys.dropLast(2) + cluster, syllable)
        assertEquals(keys, HangulResult(remaining, next, true), direct.input('ㅏ'))
    }

    private fun assertDeletion(keys: String, text: String, vararg afterEachBackspace: String) {
        val composer = assertComposition(keys, text)
        for (expected in afterEachBackspace) {
            assertEquals(keys, HangulResult("", expected, true), composer.backspace())
        }
        assertEquals(keys, HangulResult("", "", false), composer.backspace())
    }

    private fun assertComposition(keys: String, expected: String): HangulComposer {
        val composer = HangulComposer()
        val committed = StringBuilder()
        for (key in keys) {
            val result = composer.input(key)
            assertTrue(keys, result.consumed)
            committed.append(result.committedText)
            assertEquals(keys, result.composingText, composer.state.text)
        }
        assertEquals(keys, expected.dropLast(1), committed.toString())
        assertEquals(keys, expected.takeLast(1), composer.state.text)
        return composer
    }
}
