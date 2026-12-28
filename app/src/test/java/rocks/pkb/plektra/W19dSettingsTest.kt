package rocks.pkb.plektra

import android.content.Context
import android.net.Uri
import android.os.Looper
import androidx.activity.compose.setContent
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import rocks.pkb.plektra.commands.PlektraCommandSource
import rocks.pkb.plektra.ui.theme.KoreanDescriptionSize
import rocks.pkb.plektra.ui.theme.PlektraTheme
import java.util.concurrent.TimeUnit

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], qualifiers = "en-rUS")
class W19dSettingsTest {
    private val app: Context get() = RuntimeEnvironment.getApplication()
    private val ko by lazy { AppLocaleManager.wrapContext(app, "ko-KR") }
    private val registry = SettingLinkRegistry
    private val key = SettingsManager.KEY_APP_KOREAN_DESCRIPTION_SIZE

    @Before
    fun reset() {
        SettingsManager.getPreferences(app).edit().clear().commit()
    }

    @Test
    fun readsDoNotPersistDefaultsOrReplaceUnknownSettings() {
        val prefs = SettingsManager.getPreferences(app)
        fun size() = SettingsManager.getAppAppearancePreferences(ko).koreanDescriptionSize
        assertEquals(KoreanDescriptionSize.DEFAULT, size())
        assertFalse(prefs.contains(key))
        prefs.edit().putString(key, "future").commit()
        assertEquals(KoreanDescriptionSize.DEFAULT, size())
        assertEquals("future", prefs.getString(key, null))
        prefs.edit().putInt(key, 12).commit()
        assertEquals(KoreanDescriptionSize.DEFAULT, size())
        assertEquals(12, prefs.getInt(key, 0))
    }

    @Test
    fun descriptionStylesRespectTheDisplayLanguageAndKeepNoticesIntact() {
        val base = TextStyle(fontWeight = FontWeight.Normal, fontSize = 14.sp, lineHeight = 20.sp)
        val choices = listOf(
            Triple(KoreanDescriptionSize.SMALL, "small", 12),
            Triple(KoreanDescriptionSize.DEFAULT, "default", 13),
            Triple(KoreanDescriptionSize.LARGE, "large", 14)
        )
        for ((choice, stored, sp) in choices) {
            SettingsManager.setKoreanDescriptionSize(app, choice)
            assertEquals(stored, SettingsManager.getPreferences(app).getString(key, null))
            assertEquals(choice, SettingsManager.getAppAppearancePreferences(ko).koreanDescriptionSize)
            assertEquals(base.copy(fontSize = sp.sp), SettingsTypography.descriptionStyle(base, choice, "ko", false))
            assertSame(base, SettingsTypography.descriptionStyle(base, choice, "ko", true))
            assertSame(base, SettingsTypography.descriptionStyle(base, choice, "en", false))
        }
    }

    @Test
    fun openCompositionUpdatesAndRecreatedActivitiesReadTheStoredChoice() {
        SettingsManager.setAppLanguageTag(app, "ko")
        val controller = Robolectric.buildActivity(LocalizedComponentActivity::class.java).setup()
        try {
            val first = controller.get()
            var description: TextStyle? = null
            first.setContent {
                PlektraTheme(dynamicColor = false, applySystemBars = false) {
                    val style = SettingsTypography.description(isNotice = false)
                    SideEffect { description = style }
                }
            }
            val main = shadowOf(Looper.getMainLooper())
            main.idleFor(100, TimeUnit.MILLISECONDS)
            assertEquals(13.sp, description?.fontSize)
            assertFalse(SettingsManager.getPreferences(first).contains(key))
            SettingsManager.setKoreanDescriptionSize(first, KoreanDescriptionSize.SMALL)
            main.idleFor(100, TimeUnit.MILLISECONDS)
            assertEquals(12.sp, description?.fontSize)
            assertEquals(20.sp, description?.lineHeight)
            controller.recreate()
            assertTrue(first.isDestroyed)
            assertEquals(KoreanDescriptionSize.SMALL, SettingsManager.getAppAppearancePreferences(controller.get()).koreanDescriptionSize)
        } finally {
            controller.pause().stop().destroy()
        }
        val reopened = Robolectric.buildActivity(LocalizedComponentActivity::class.java).setup()
        try {
            assertEquals(KoreanDescriptionSize.SMALL, SettingsManager.getAppAppearancePreferences(reopened.get()).koreanDescriptionSize)
        } finally {
            reopened.pause().stop().destroy()
        }
    }

    @Test
    fun languageChangesAndSystemDefaultResolveTheSameLinkWithoutResettingTheSize() {
        val id = "app_appearance.korean_description_size"
        val link = Uri.parse(registry.buildLink(id))
        SettingsManager.setKoreanDescriptionSize(app, KoreanDescriptionSize.SMALL)
        fun checkLanguage(system: Context, overrideTag: String?, visible: Boolean) {
            SettingsManager.setAppLanguageTag(app, overrideTag)
            val display = AppLocaleManager.wrapContext(system)
            val entry = registry.byId(requireNotNull(registry.parseSettingLinkUri(link)))!!
            val target = registry.visibleTarget(display, entry)
            assertEquals(SettingsDestination.AppAppearance, target.route.destination)
            assertEquals(if (visible) id else "main.app_appearance", target.id)
            assertEquals(visible, registry.search(display, "한국어 설명 글자 크기").any { it.id == id })
            assertEquals(visible, registry.search(display, "Korean description text size").any { it.id == id })
            assertEquals(KoreanDescriptionSize.SMALL, SettingsManager.getAppAppearancePreferences(display).koreanDescriptionSize)
        }
        checkLanguage(app, "ko", true)
        checkLanguage(ko, "en", false)
        checkLanguage(app, "ko", true)
        checkLanguage(ko, null, true)
        checkLanguage(app, null, false)
    }

    @Test
    fun sixPairsGetDistinctResultTitlesWithoutChangingTheDetailOrRoute() {
        val titles = mapOf(
            "main.nav_mode" to "설정 열기 · 네비게이션(Nav) 모드",
            "nav_mode.enabled" to "사용 여부 · 네비게이션(Nav) 모드",
            "text_expansion.snippets.tab" to "단축문자 · Tab으로 선택",
            "text_expansion.emoji_symbols.tab" to "이모지 및 기호 · Tab으로 선택",
            "text_expansion.snippets.enter" to "단축문자 · Enter로 선택",
            "text_expansion.emoji_symbols.enter" to "이모지 및 기호 · Enter로 선택",
            "text_expansion.snippets.space" to "단축문자 · Space로 확장 (정확히 일치)",
            "text_expansion.emoji_symbols.space" to "이모지 및 기호 · Space로 확장 (정확히 일치)",
            "text_expansion.snippets.prefix_space" to "단축문자 · Space로 선택 (앞부분 일치)",
            "text_expansion.emoji_symbols.prefix_space" to "이모지 및 기호 · Space로 선택 (앞부분 일치)",
            "text_expansion.snippets.presentation" to "단축문자 · 일치 항목 표시 위치",
            "text_expansion.emoji_symbols.presentation" to "이모지 및 기호 · 일치 항목 표시 위치"
        )
        assertEquals(titles.keys, registry.entries.filter { it.koreanResultTitleRes(ko) != null }.map { it.id }.toSet())
        for ((id, title) in titles) {
            val entry = registry.byId(id)!!
            assertEquals(title, ko.getString(requireNotNull(entry.koreanResultTitleRes(ko))))
            assertNull(entry.koreanResultTitleRes(app))
            assertEquals(entry.titleRes, entry.displayTitleRes(ko))
            val destination = if (id.startsWith("text_expansion.")) SettingsDestination.TextInput else SettingsDestination.NavMode
            assertEquals(destination, entry.route.destination)
            val selected = registry.search(ko, ko.getString(entry.titleRes)).single { it.id == id }
            assertEquals(entry, registry.visibleTarget(ko, selected))
            assertEquals(entry, registry.visibleTarget(ko, entry))
        }
        assertFalse(registry.search(ko, "설정 열기").any { it.id == "main.nav_mode" })
    }

    @Test
    fun allFifteenEnglishQueriesReachTheirOwnEntries() {
        val queries = mapOf(
            "text_expansion.snippets.tab" to "Accept with Tab",
            "text_expansion.snippets.enter" to "Accept with Enter",
            "text_expansion.snippets.space" to "Expand exact match with Space",
            "text_expansion.snippets.prefix_space" to "Accept prefix match with Space",
            "text_expansion.emoji_symbols.tab" to "Accept with Tab",
            "text_expansion.emoji_symbols.enter" to "Accept with Enter",
            "text_expansion.emoji_symbols.space" to "Expand exact match with Space",
            "text_expansion.emoji_symbols.prefix_space" to "Accept prefix match with Space",
            "text_expansion.snippets.presentation" to "Show matches in",
            "text_expansion.emoji_symbols.presentation" to "Show matches in",
            "main.speech_recognition" to "Voice input",
            "main.text_input" to "Smart Features",
            "main.status_bar_buttons" to "Keyboard bar",
            "main.customization" to "More Customization",
            "main.app_enter_behavior" to "Enter key behaviour"
        )
        assertEquals(queries.keys, registry.koreanEnglishTitleIds)
        queries.forEach { (id, query) ->
            assertEquals(id, query, app.getString(registry.byId(id)!!.titleRes))
            assertEquals(id, 1, registry.search(ko, query).count { it.id == id })
        }
    }

    @Test
    fun aboutKeepsTheOriginalEnglishTextAndHintsAlongsideKorean() {
        val queries = mapOf(
            "about.plektra_github" to listOf(
                "깃허브", "별표", "소스 코드", "릴리스", "이슈", "Star Plektra on GitHub",
                "Source and issue tracker for the original Plektra project.", "on", "original", "issue tracker",
                "Plektra project", "successor"
            ),
            "about.support_ko_fi" to listOf("원작자", "후원", "기부", "커피", "Andrea Palumbo", "donate")
        )
        queries.forEach { (id, terms) ->
            terms.forEach { query -> assertTrue(query, registry.search(ko, query).any { it.id == id }) }
        }
        assertEquals("기기 D%1 · 키보드 K/2", ko.getString(R.string.settings_device_keyboard_info, "D%1", "K/2"))
    }

    @Test
    fun onlyBundledKoreanAndUyghurDescriptionsExpandInKorean() {
        for (layout in listOf("korean_dubeolsik", "uyghur")) {
            assertEquals(Int.MAX_VALUE, layoutDescriptionMaxLines(ko, layout, false))
            assertEquals(2, layoutDescriptionMaxLines(ko, layout, true))
            assertEquals(2, layoutDescriptionMaxLines(app, layout, false))
        }
        assertEquals(2, layoutDescriptionMaxLines(ko, "qwerty", false))
    }

    @Test
    fun navPreviewFollowsCommandIdentityAndLeavesSearchAndCustomLabelsAlone() {
        val command = PlektraCommandSource().getCommands(ko).single { it.id == "plektra.toggle_software_keyboard_mode" }
        assertEquals("키보드 모드 전환", command.navPreviewLabel(ko))
        assertEquals("Toggle Keyboard Mode", command.navPreviewLabel(app))
        assertEquals("Toggle Keyboard Mode", command.label)
        assertEquals(listOf("Keyboard", "Software", "Virtual", "Hardware", "Toggle"), command.searchTokens)
        assertEquals("Paste", command.copy(id = "nav.paste", label = "Paste").navPreviewLabel(ko))
        assertEquals("내 명령", command.copy(id = "custom", label = "내 명령").navPreviewLabel(ko))
    }
}
