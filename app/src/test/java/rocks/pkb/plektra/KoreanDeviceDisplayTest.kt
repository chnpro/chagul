package rocks.pkb.plektra

import android.content.ContextWrapper
import java.io.File
import java.util.Locale
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import rocks.pkb.plektra.data.layout.LayoutFileStore

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], qualifiers = "en-rUS")
class KoreanDeviceDisplayTest {
    @get:Rule val folder = TemporaryFolder()
    private val app get() = RuntimeEnvironment.getApplication()
    private val ko by lazy { AppLocaleManager.wrapContext(app, "ko") }

    @Test fun descriptionsFollowOnlyBundledAssetsAndKeepTheOriginalMetadata() {
        val layouts = listOf(
            "Cyrillic_Translite", "arabic", "azerty", "bulgarian_phonetic",
            "bulgarian_phonetic_traditional", "german_multitap_qwertz", "greek", "korean_dubeolsik",
            "norwegian_multitap_qwerty", "qwertz", "russian_jcuken", "russian_standard",
            "russian_translit", "serbian_cyrillic", "turkish_multitap", "ukrainian", "uyghur",
            "vietnamese_telex_qwerty"
        )
        val vi = AppLocaleManager.wrapContext(app, "vi")
        for (id in layouts) {
            val raw = requireNotNull(LayoutFileStore.getLayoutMetadataFromAssets(app.assets, id))
            val translated = requireNotNull(layoutRowMetadata(ko, id))
            assertEquals(raw.name, translated.name)
            assertTrue(id, translated.description.any { it in '가'..'힣' })
            assertEquals(raw, layoutRowMetadata(app, id))
            assertEquals(raw, layoutRowMetadata(vi, id))
            assertEquals(raw, LayoutFileStore.displayMetadata(ko, id))
        }
        val text = requireNotNull(layoutRowMetadata(ko, "uyghur")).description
        for (key in listOf("Shift+M ئ", "Alt+N ،", "Alt+V ؟", "Alt+J ؛")) assertTrue(text.contains(key))
        assertEquals(LayoutFileStore.displayMetadata(ko, "qwerty"), layoutRowMetadata(ko, "qwerty"))
        assertNull(layoutRowMetadata(ko, "not_bundled"))
        assertNull(layoutRowMetadata(ko, "armenian_phonetic"))
    }

    @Test fun localDubeolsikAndCopiedDescriptionsAreNotTranslated() {
        val local = object : ContextWrapper(ko) {
            override fun getFilesDir(): File = folder.root
        }
        val raw = requireNotNull(LayoutFileStore.getLayoutMetadataFromAssets(ko.assets, "korean_dubeolsik"))
        for (id in listOf("korean_dubeolsik", "downloaded_copy")) {
            val file = if (id == "korean_dubeolsik") {
                File(LayoutFileStore.getLayoutsDirectory(local), "$id.json")
            } else LayoutFileStore.getLayoutFile(local, id)
            val content = """{"name":"Legacy","description":"${raw.description}","mappings":{"KEYCODE_Q":{"lowercase":"x","uppercase":"X"}}}"""
            file.writeText(content)
            val shown = requireNotNull(layoutRowMetadata(local, id))
            assertEquals("Legacy", shown.name)
            assertEquals(raw.description, shown.description)
            assertEquals(content, file.readText())
        }
    }

    @Test fun descriptiveLocaleNamesUseTheDisplayContextOnly() {
        val original = Locale.getDefault()
        val de = Locale.forLanguageTag("de-DE")
        assertEquals(de.getDisplayName(Locale.KOREAN), inputLocaleDisplayName(ko, "de_DE"))
        val english = AppLocaleManager.wrapContext(ko, "en")
        assertEquals(de.getDisplayName(Locale.ENGLISH), inputLocaleDisplayName(english, "de_DE"))
        assertEquals(original, Locale.getDefault())
    }

    @Test fun allCachedGattErrorsCanBeRedisplayedWithoutReconnecting() {
        val reasons = listOf(
            R.string.clicks_gatt_error_connect_start, R.string.clicks_gatt_error_connection_timeout,
            R.string.clicks_gatt_error_control_service, R.string.clicks_gatt_error_disconnected,
            R.string.clicks_gatt_error_not_bonded, R.string.clicks_gatt_error_notifications,
            R.string.clicks_gatt_error_operation_timeout, R.string.clicks_gatt_error_services
        )
        for (id in reasons) {
            val status = if (id == R.string.clicks_gatt_error_disconnected) 133 else null
            val failure = ClicksGattError(id, status)
            val cached = ClicksPowerKeyboardState(error = failure.text(app), gattError = failure)
            val korean = if (status == null) ko.getString(id) else ko.getString(id, status)
            assertEquals(korean, cached.displayError(ko))
            assertNotEquals(cached.error, cached.displayError(ko))
            assertEquals(cached.error, cached.displayError(app))
            assertEquals(status, cached.gattError?.status)
            assertNull(cached.copy(error = null).displayError(ko))
            assertFalse(cached.connected)
        }
    }

    @Test @Config(qualifiers = "ko-rKR")
    fun koreanSystemErrorFollowsExplicitEnglishAndThenReturnsToSystem() {
        val reason = ClicksGattError(R.string.clicks_gatt_error_disconnected, 8)
        val state = ClicksPowerKeyboardState(error = reason.text(app), gattError = reason)
        val en = AppLocaleManager.wrapContext(app, "en")
        assertEquals("Clicks Power Keyboard disconnected (GATT 8)", state.displayError(en))
        assertEquals("Clicks Power Keyboard 연결이 끊어졌습니다(GATT 8).",
            state.displayError(AppLocaleManager.wrapContext(app, null)))
    }

    @Test fun reconnectAndDurableSnapshotsDropBothErrorRepresentations() {
        val error = ClicksGattError(R.string.clicks_gatt_error_disconnected, 19)
        val state = ClicksPowerKeyboardState(error = error.text(ko), gattError = error, batteryPercent = 72)
        val codec = ClicksPowerKeyboardStateSnapshotCodec
        for (clean in listOf(codec.forStorage(state), codec.forOfflineDisplay(state), codec.forGattReconnect(state))) {
            assertNull(clean.error)
            assertNull(clean.gattError)
            assertNull(clean.displayError(app))
            assertEquals(72, clean.batteryPercent)
        }
        assertEquals("legacy", ClicksPowerKeyboardState(error = "legacy").displayError(ko))
    }
}
