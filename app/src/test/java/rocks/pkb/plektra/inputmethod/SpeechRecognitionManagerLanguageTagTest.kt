package rocks.pkb.plektra.inputmethod

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.util.Locale

class SpeechRecognitionManagerLanguageTagTest {

    @Test
    fun koreanAliasesPreserveTheSelectedRegionAndNeverOverrideAnotherSubtype() {
        for ((tag, expected) in listOf("ko" to "ko", "ko_KR" to "ko-KR", "ko-KR" to "ko-KR")) {
            assertEquals(expected, SpeechRecognitionManager.buildRecognitionLanguageTag(tag, Locale.US))
        }
        assertEquals("en-US", SpeechRecognitionManager.buildRecognitionLanguageTag("en_US", Locale.KOREA))
        assertEquals("ko-KR", SpeechRecognitionManager.buildRecognitionLanguageTag(null, Locale.KOREA))
    }

    @Test
    fun `uses ime subtype locale when available`() {
        val tag = SpeechRecognitionManager.buildRecognitionLanguageTag(
            imeSubtypeLocale = "en_FR",
            deviceLocale = Locale.US
        )

        assertEquals("en-FR", tag)
        assertEquals("en-US", SpeechRecognitionManager.buildRecognitionLanguageTag("fr_CA", Locale.US))
        assertEquals("it-IT", SpeechRecognitionManager.buildRecognitionLanguageTag("fr-BE", Locale.FRANCE))
    }

    @Test
    fun `falls back to device locale when subtype locale missing`() {
        val tag = SpeechRecognitionManager.buildRecognitionLanguageTag(
            imeSubtypeLocale = null,
            deviceLocale = Locale.UK
        )

        assertEquals("en-GB", tag)
    }

    @Test
    fun `normalizes subtype locale with underscore`() {
        assertEquals(
            "it-IT",
            SpeechRecognitionManager.normalizeSubtypeLocaleToLanguageTag("it_IT")
        )
    }

    @Test
    fun `supports multiple common subtype locales`() {
        assertEquals("de-DE", SpeechRecognitionManager.normalizeSubtypeLocaleToLanguageTag("de_DE"))
        assertEquals("pt-BR", SpeechRecognitionManager.normalizeSubtypeLocaleToLanguageTag("pt_BR"))
        assertEquals("fr", SpeechRecognitionManager.normalizeSubtypeLocaleToLanguageTag("fr"))
        assertEquals("es-ES", SpeechRecognitionManager.normalizeSubtypeLocaleToLanguageTag("es-ES"))
    }

    @Test
    fun `supports script locales from subtype`() {
        assertEquals(
            "sr-Latn-RS",
            SpeechRecognitionManager.normalizeSubtypeLocaleToLanguageTag("sr_Latn_RS")
        )
    }

    @Test
    fun `returns null for invalid subtype locale`() {
        assertNull(SpeechRecognitionManager.normalizeSubtypeLocaleToLanguageTag("___"))
    }
}
