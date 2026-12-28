package rocks.pkb.plektra

import android.view.KeyEvent
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import java.util.Locale
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import rocks.pkb.plektra.data.layout.JsonLayoutLoader
import rocks.pkb.plektra.data.layout.LayoutFileStore
import rocks.pkb.plektra.inputmethod.subtype.AdditionalSubtypeUtils

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class KoreanLayoutPickerTest {
    @get:Rule val compose = createComposeRule()
    private val context get() = RuntimeEnvironment.getApplication()
    private val id = "korean_dubeolsik"
    private val name = "Personal keyboard"

    @Before
    fun importLayout() {
        val json = """{"name":"$name","mappings":{"KEYCODE_Q":{"lowercase":"x","uppercase":"X"}}}"""
        assertTrue(LayoutFileStore.saveLayoutFromJson(context, id, json) is LayoutFileStore.LayoutImportResult.Success)
        SettingsManager.setKeyboardLayout(context, id)
        SettingsManager.setCustomInputStyles(context, "ko:$id")
    }

    @Test
    fun existingCustomLayoutStillLoadsWithoutFileOrSelectionChanges() {
        val file = LayoutFileStore.getLayoutFile(context, id)
        val bytes = file.readBytes()
        assertEquals(1, JsonLayoutLoader.getAvailableLayouts(context.assets, context).count { it == id })
        val style = AdditionalSubtypeUtils.createAdditionalSubtypesArray("ko:$id", context.assets, context).single()
        val selected = AdditionalSubtypeUtils.resolveInputStyleLayout(context.assets, context, style)
        assertEquals("x", JsonLayoutLoader.loadLayout(context.assets, selected, context)?.get(KeyEvent.KEYCODE_Q)?.lowercase)
        assertEquals(id, SettingsManager.getKeyboardLayout(context))
        assertEquals("ko:$id", SettingsManager.getCustomInputStyles(context))
        assertArrayEquals(bytes, file.readBytes())
    }

    @Test
    fun customLayoutKeepsItsRegionalSubtypeIdAndCapabilities() {
        val subtype = AdditionalSubtypeUtils.createAdditionalSubtypesArray("ko_KR:$id", context.assets, context).single()
        assertEquals("plektra-subtype-v2|ko_KR|$id".hashCode(), subtype.hashCode())
        assertTrue(subtype.containsExtraValueKey("AsciiCapable"))
    }

    @Test
    fun invalidOverrideFallsBackToBundledOutputAndNameWithoutRewritingFile() {
        val file = LayoutFileStore.getLayoutFile(context, id)
        val invalid = """{"name":"$name","mappings":"invalid"}"""
        file.writeText(invalid)
        assertEquals("ㅂ", JsonLayoutLoader.loadLayout(context.assets, id, context)?.get(KeyEvent.KEYCODE_Q)?.lowercase)
        assertEquals("한국어 · 두벌식 (Dubeolsik)", AdditionalSubtypeUtils.buildSubtypeDisplayName(
            context, context.assets, Locale.KOREA, "ko", id
        ))
        assertEquals(invalid, file.readText())
    }

    @Test
    fun pickerNamesTheLayoutThatActuallyLoads() {
        compose.setContent {
            KeyboardLayoutSettingsScreen(locale = "ko", initialLayout = id, pickerMode = true,
                onBack = {}, onLayoutSelected = { _, _ -> })
        }
        compose.onNodeWithText(name).assertExists()
        compose.onNodeWithText("두벌식 (Dubeolsik)").assertDoesNotExist()
    }

    @Test
    fun subtypeLabelUsesCustomName() {
        assertEquals("한국어 · $name", AdditionalSubtypeUtils.buildSubtypeDisplayName(
            context, context.assets, Locale.KOREA, "ko", id
        ))
    }

    @Test
    @Config(sdk = [34])
    fun android14SubtypeDisplaysTheUserLayoutName() {
        val subtype = AdditionalSubtypeUtils.createAdditionalSubtypesArray("ko:$id", context.assets, context).single()
        assertEquals("한국어 · $name", subtype.getDisplayName(context, context.packageName, context.applicationInfo).toString())
    }

    @Test
    fun legacyAndroidDoesNotCallCustomLayoutDubeolsik() {
        val subtype = AdditionalSubtypeUtils.createAdditionalSubtypesArray("ko:$id", context.assets, context).single()
        assertEquals("한국어", context.getString(subtype.nameResId))
    }
}
