package rocks.pkb.plektra

import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.text.TextLayoutResult
import org.junit.Assert.*
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import rocks.pkb.plektra.ui.theme.PlektraTheme

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], qualifiers = "ko-rKR-w574dp-h640dp-300dpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class KoreanReleaseDisplayTest {
    @get:Rule val compose = createComposeRule()
    private val app get() = RuntimeEnvironment.getApplication()

    @Before fun setup() {
        RuntimeEnvironment.setFontScale(1.3f)
    }

    private fun fits(text: String) {
        val node = compose.onNodeWithText(text, useUnmergedTree = true).assertIsDisplayed().fetchSemanticsNode()
        val results = mutableListOf<TextLayoutResult>()
        node.config[SemanticsActions.GetTextLayoutResult].action!!.invoke(results)
        val layout = results.single()
        val last = layout.lineCount - 1
        // Paragraph width can include unused space in the parent. Compare the
        // actual line advances and baselines with the clipped semantics bounds.
        val visible = node.boundsInRoot
        println("R6_MEASURE lines=${layout.lineCount} bottom=${layout.getLineBottom(last)} visible=$visible")
        assertFalse(text, layout.didOverflowHeight)
        for (line in 0..last) {
            assertFalse(text, layout.isLineEllipsized(line))
            assertTrue(text, layout.getLineRight(line) - layout.getLineLeft(line) <= visible.width + 1f)
        }
        assertEquals(text, text.length, layout.getLineEnd(last))
        assertTrue(text, layout.getLineBottom(last) <= node.boundsInRoot.height + 1f)
        println("R6_FIT lines=${layout.lineCount} h=${layout.size.height} window=${app.resources.displayMetrics.widthPixels}×${app.resources.displayMetrics.heightPixels} dpi=${app.resources.displayMetrics.densityDpi}")
    }

    @Test fun languageHeadingDescriptionAndEmptyStateFitWithoutChangingInput() {
        val before = SettingsManager.getKeyboardLayout(app)
        compose.setContent { PlektraTheme(settingsWindow = true) { LanguagesScreen() } }
        fits("입력 언어 추가")
        fits("Android 입력 방법 목록에 언어를 추가합니다. 사전이 설치된 언어 중 시스템 언어는 제외됩니다.")
        fits("추가할 수 있는 언어가 없습니다. 설치된 사전과 시스템 언어를 확인하세요.")
        assertEquals(before, SettingsManager.getKeyboardLayout(app))
    }

    @Test @Config(qualifiers = "ko-rKR-w360dp-h480dp-300dpi")
    fun narrowLanguageTextCanGrowWithFontScale() {
        RuntimeEnvironment.setFontScale(1.5f)
        compose.setContent { PlektraTheme(settingsWindow = true) { LanguagesScreen() } }
        fits(app.getString(R.string.languages_description))
        fits(app.getString(R.string.languages_no_available))
    }

    @Test fun koreanRestoreOnlyShowsActualTargetsAfterReviewAndCancelDoesNotApply() = review(false, true)
    @Test @Config(qualifiers = "en-rUS-w574dp-h640dp-300dpi")
    fun englishRestoreWaitsForReviewAndAppliesOnlyTheSelectedScope() = review(true, false)

    private fun review(apply: Boolean, korean: Boolean) {
        val name = "합성-%1\$s-80% & \"#\"-" + "Ab한글".repeat(30) + ".dict"
        val other = "가상-Layout_02.json"
        val inventory = app.getString(R.string.restore_inventory, 0, 2)
        val review = if (korean) "교체할 사전·배열 파일명 보기" else "Show dictionary and layout files to replace"
        val choices = mutableListOf<Boolean>()
        var canceled = 0
        val prefs = SettingsManager.getPreferences(app)
        val before = prefs.all
        compose.setContent {
            PlektraTheme {
                RestoreScopeDialog(false, { canceled++ }, choices::add, inventory = inventory,
                    replacements = listOf(name, other))
            }
        }
        compose.onNodeWithText(inventory, substring = true).assertIsDisplayed()
        for (target in listOf(name, other)) compose.onNodeWithText(target, substring = true).assertDoesNotExist()
        val partial = if (korean) "부분 복원 · 키 유지" else "Partial · Keep key"
        val full = if (korean) "전체 복원 · 키 삭제" else "Full · Remove key"
        for (button in listOf(partial, full)) compose.onNodeWithText(button).assertDoesNotExist()
        fits(review)
        compose.onNodeWithText(review).performClick()
        val heading = if (korean) "복원 시 교체되는 파일" else "Restoring replaces these files"
        compose.onNodeWithText("$heading\n$name\n$other", substring = true).assertIsDisplayed()
        compose.onNodeWithText(review).assertDoesNotExist()
        assertEquals(0, canceled)
        assertTrue(choices.isEmpty())
        for (button in listOf(partial, full)) {
            fits(button)
            compose.onNodeWithText(button).assertHasClickAction().assertIsEnabled()
        }
        compose.onNodeWithText(if (apply) partial else app.getString(android.R.string.cancel)).performClick()
        compose.runOnIdle {
            assertEquals(if (apply) listOf(false) else emptyList<Boolean>(), choices)
            assertEquals(if (apply) 0 else 1, canceled)
            assertEquals(before, prefs.all)
        }
    }

    @Test fun noArgumentPercentAndIndexedFormattingStayDistinctInBothLocales() {
        val mixed = "A#\n가나다 100% & %s \"test\""
        for (tag in listOf("ko", "en", "ko")) {
            val display = AppLocaleManager.wrapContext(app, tag)
            val description = display.getString(R.string.titan2_elite_max_icon_shrink_description)
            assertEquals(1, description.count { it == '%' })
            assertTrue(description.contains("0%"))
            assertTrue(display.getString(R.string.titan2_elite_max_icon_shrink_title, 20).contains("20%"))
            assertEquals(if (tag == "ko") "아직 적용되지 않음 · $mixed 지원 예정" else "Not active yet: $mixed is planned.",
                display.getString(R.string.app_enter_behaviour_status_not_active, mixed))
            assertEquals(if (tag == "ko") "알트/엔터/시프트" else "Alt/Enter/Shift",
                listOf(R.string.software_keyboard_accessibility_alt, R.string.software_keyboard_accessibility_enter,
                    R.string.software_keyboard_accessibility_shift).joinToString("/") { display.getString(it) })
            assertTrue(display.resources.getStringArray(R.array.predefined_subtypes).isEmpty())
        }
    }
}
