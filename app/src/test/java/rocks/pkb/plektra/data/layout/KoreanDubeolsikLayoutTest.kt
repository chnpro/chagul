package rocks.pkb.plektra.data.layout

import android.view.KeyEvent
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import rocks.pkb.plektra.core.hangul.HangulComposer
import rocks.pkb.plektra.data.mappings.DeviceSymMappingRepository
import rocks.pkb.plektra.data.mappings.KeyMappingLoader

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class KoreanDubeolsikLayoutTest {
    private val context get() = RuntimeEnvironment.getApplication()
    private val layoutId = "korean_dubeolsik"
    private val keys = "QWERTYUIOPASDFGHJKLZXCVBNM"
    private val shifted = "QWERTOP".zip("ㅃㅉㄸㄲㅆㅒㅖ").toMap()

    private fun code(key: Char) = KeyEvent.KEYCODE_A + (key - 'A')

    private fun load() = requireNotNull(JsonLayoutLoader.loadLayout(context.assets, layoutId))

    @Test
    fun bundledAsset_declaresOnlyTheSame26LetterKeysAsQwerty() {
        val assets = context.assets
        assertEquals(1, JsonLayoutLoader.getAvailableLayouts(assets).count { it == layoutId })
        val json = requireNotNull(BundledLayoutAssets.openLayout(assets, layoutId)).bufferedReader().use {
            JSONObject(it.readText())
        }
        // Also check the raw keys, since the loader skips unsupported key names.
        assertEquals(keys.map { "KEYCODE_$it" }.toSet(), json.getJSONObject("mappings").keys().asSequence().toSet())
        val layout = load()
        assertEquals(requireNotNull(JsonLayoutLoader.loadLayout(assets, "qwerty")).keys, layout.keys)
        assertTrue(layout.values.all { !it.multiTapEnabled && it.taps.isEmpty() && it.alt == null })
    }

    @Test
    fun unshiftedLetters_followAllThreeDubeolsikRows() {
        val layout = load()
        val expected = "ㅂㅈㄷㄱㅅㅛㅕㅑㅐㅔ" + "ㅁㄴㅇㄹㅎㅗㅓㅏㅣ" + "ㅋㅌㅊㅍㅠㅜㅡ"
        keys.forEachIndexed { index, key ->
            val mapping = layout.getValue(code(key))
            assertEquals(key.toString(), expected[index].toString(), LayoutMappingRepository.resolveText(mapping, false))
        }
    }

    @Test
    fun shiftAndOneShotShift_selectExactlySevenAlternates() {
        val previous = LayoutMappingRepository.getLayout()
        try {
            val layout = LayoutMappingRepository.loadLayout(context.assets, layoutId, context)
            assertFalse(LayoutMappingRepository.supportsAutoCapitalization)
            keys.forEach { key ->
                val keyCode = code(key)
                val expected = shifted[key]?.toString() ?: layout.getValue(keyCode).lowercase
                assertEquals("Shift+$key", expected, LayoutMappingRepository.getCharacterStringWithModifiers(
                    keyCode, isShiftPressed = true, capsLockEnabled = false, shiftOneShot = false
                ))
                assertEquals("One-shot $key", expected, LayoutMappingRepository.getCharacterStringWithModifiers(
                    keyCode, isShiftPressed = false, capsLockEnabled = false, shiftOneShot = true
                ))
            }
        } finally {
            LayoutMappingRepository.setLayout(previous)
        }
    }

    @Test
    fun titan2EliteNumbersSymbolsAndControlKeys_keepTheirDeviceMappings() {
        val layout = load()
        val base = DeviceSymMappingRepository.load(context.assets, context, "titan2elite_qwerty")
        assertEquals("3", base[KeyEvent.KEYCODE_R])
        assertEquals("@", base[KeyEvent.KEYCODE_P])
        assertEquals(base, LayoutMappingRepository.applyAltMappings(base, layout))
        val ctrl = KeyMappingLoader.loadCtrlKeyMappings(context.assets)
        assertEquals(KeyMappingLoader.CtrlMapping("action", "move_word_left"), ctrl[KeyEvent.KEYCODE_N])
        listOf(
            KeyEvent.KEYCODE_0, KeyEvent.KEYCODE_COMMA, KeyEvent.KEYCODE_PERIOD, KeyEvent.KEYCODE_SPACE,
            KeyEvent.KEYCODE_ENTER, KeyEvent.KEYCODE_DEL, KeyEvent.KEYCODE_ALT_LEFT, KeyEvent.KEYCODE_CTRL_LEFT,
            KeyEvent.KEYCODE_SHIFT_LEFT, KeyEvent.KEYCODE_FUNCTION
        ).forEach { assertFalse(it in layout) }
    }

    @Test
    fun bothLayers_emitSingleHangulCompatibilityJamoAcceptedByComposer() {
        load().values.forEach { mapping ->
            listOf(mapping.lowercase, mapping.uppercase).forEach { text ->
                val jamo = text.single()
                assertEquals(Character.UnicodeScript.HANGUL, Character.UnicodeScript.of(jamo.code))
                assertTrue(jamo in 'ㄱ'..'ㅣ')
                val result = HangulComposer().input(jamo)
                assertTrue(result.consumed)
                assertEquals("", result.committedText)
                assertEquals(text, result.composingText)
            }
        }
    }
}
