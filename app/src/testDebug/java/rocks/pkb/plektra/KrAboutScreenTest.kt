package rocks.pkb.plektra

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.assertHasClickAction
import androidx.compose.ui.test.assertHasNoClickAction
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.text.TextLayoutResult
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import rocks.pkb.plektra.ui.theme.AppAppearancePreferences
import rocks.pkb.plektra.ui.theme.AppSettingsStyle
import rocks.pkb.plektra.ui.theme.AppThemeMode
import java.io.File
import java.security.MessageDigest

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], qualifiers = "en-rUS-w360dp-h800dp")
class KrAboutScreenTest {
    @get:Rule val compose = createEmptyComposeRule()
    private val context: Context = ApplicationProvider.getApplicationContext()
    private val english = "Chagul 챠글 is an independent fork of the open-source keyboard Plektra, focused on improving the Korean typing experience."
    private val korean = "Chagul 챠글은 오픈소스 키보드 Plektra를 기반으로 한국어 입력 환경을 개선하기 위해 개발된 독립적인 프로젝트입니다."

    private fun open(destination: SettingsDestination = SettingsDestination.About) =
        ActivityScenario.launch<SettingsActivity>(
            Intent(context, SettingsActivity::class.java).putSettingsPage(SettingsPage(destination))
        )

    private fun awaitText(label: String) {
        compose.waitUntil(timeoutMillis = 10_000) {
            compose.onAllNodesWithText(label).fetchSemanticsNodes().isNotEmpty()
        }
    }

    @Test
    fun englishIntroAndTechnicalRowUseSeparateVersionFields() {
        open().use {
            compose.onNodeWithText("Chagul 챠글").assertIsDisplayed()
            compose.onNodeWithText(english).assertIsDisplayed().assertHasNoClickAction()
            compose.onNodeWithText("Chagul 챠글 ${BuildConfig.VERSION_NAME} · Based on Plektra ${BuildConfig.UPSTREAM_VERSION}")
                .assertExists()
            compose.onNodeWithText(BuildInfo.getBuildInfoString()).assertExists()
            compose.onNodeWithText("Original Plektra project").assertExists()
        }
    }

    @Test
    fun koreanIntroAndSupportSearchIdentifyBothRecipients() {
        SettingsManager.setAppLanguageTag(context, "ko")
        open().use { scenario ->
            compose.onNodeWithText(korean).assertIsDisplayed()
            compose.onNodeWithText("원본 Plektra 프로젝트 후원").assertHasClickAction()
            scenario.onActivity { activity ->
                val results = SettingLinkRegistry.search(activity, "후원")
                val titles = results.associate { it.id to activity.getString(it.titleRes) }
                assertEquals("원본 Plektra 프로젝트 후원", titles["about.support_open_collective"])
                assertEquals("Ko-fi에서 Pastiera 원작자 후원", titles["about.support_ko_fi"])
            }
        }
    }

    @Test
    fun germanKeepsExistingTranslationAndFallsBackForNewIntro() {
        SettingsManager.setAppLanguageTag(context, "de")
        open().use {
            compose.onNodeWithText(english).assertExists()
            compose.onNodeWithText("Plektra · Projekt unterstützen").assertExists()
            compose.onNodeWithText("Original Plektra project").assertExists()
        }
    }

    @Test
    fun introUsesD1WithoutLauncherOrPrivateInputs() {
        val main = listOf(File("src/main"), File("app/src/main")).first { it.isDirectory }
        val source = main.resolve("java/rocks/pkb/plektra/AboutScreen.kt").readText()
        val intro = source.substringAfter("SettingsSectionScrollColumn(")
            .substringBefore("R.string.about_upstream_project")
        assertTrue(intro.contains("ChagulLogo(Modifier.size(40.dp))"))
        for (token in listOf("AppIcon", "SettingsManager", "packageManager", "BuildConfig.GIT_",
            "GITHUB_REPOSITORY", "GIT_COMMIT", "mailto:", "https://", "openUrl(")) {
            assertFalse(token, intro.contains(token))
        }
        val integration = main.parentFile.resolve("stableNoAccessibility/res")
        assertEquals("286b3f79a0b6ef9c950d45c6ad7601c29e6109e0659e20834acb816b55dfaa27",
            sha256(integration.resolve("mipmap-xxxhdpi/ic_chagul.png").readBytes()))
        for (locale in listOf("en", "ko")) {
            val localized = AppLocaleManager.wrapContext(context, locale)
            for (id in listOf(R.string.about_kr_intro, R.string.about_kr_version_summary,
                R.string.about_upstream_project, R.string.about_upstream_signing_note,
                R.string.about_kr_build_heading, R.string.about_upstream_imprint_note,
                R.string.about_upstream_credits, R.string.settings_support_creator_ko_fi,
                R.string.settings_support_open_collective)) {
                assertFalse(Regex("@|://|github[.]com|/Users/").containsMatchIn(localized.getString(id)))
            }
        }
    }

    private fun sha256(bytes: ByteArray) =
        MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }

    @Test
    fun launcherChoiceSurvivesAbout() {
        val prefs = SettingsManager.getPreferences(context)
        for (variant in AppIconVariant.entries) {
            prefs.edit().putString(SettingsManager.KEY_APP_ICON_VARIANT, variant.preferenceValue).commit()
            open().use { compose.onNodeWithText(english).assertExists() }
            assertEquals(variant.preferenceValue, prefs.getString(SettingsManager.KEY_APP_ICON_VARIANT, null))
        }
    }

    private fun tap(scenario: ActivityScenario<SettingsActivity>, label: String, expected: String) {
        compose.onNodeWithText(label).performScrollTo().performClick()
        scenario.onActivity {
            val intent = requireNotNull(shadowOf(it).nextStartedActivity)
            assertEquals(Intent.ACTION_VIEW, intent.action)
            assertEquals(expected, intent.dataString)
            assertNull(intent.extras)
            assertNull(shadowOf(it).nextStartedActivity)
        }
    }

    @Test
    fun homeKeepsItsDistinctDonationTarget() {
        open(SettingsDestination.Main).use {
            tap(it, "Support the original Plektra project", "https://pkb.rocks/donate")
        }
    }

    @Test
    fun aboutKeepsCollectiveAndGithubTargets() {
        open().use {
            tap(it, "Support the original Plektra project", "https://opencollective.com/plektra")
            tap(it, "Star Plektra on GitHub", "https://github.com/pkb-rocks/plektra")
        }
    }

    @Test
    fun creatorDeepLinkOnlyNavigatesUntilExplicitTap() {
        val intent = Intent(context, SettingsActivity::class.java).apply {
            data = Uri.parse("${rocks.pkb.plektra.BuildConfig.APPLICATION_ID}://setting/about.support_ko_fi")
        }
        ActivityScenario.launch<SettingsActivity>(intent).use { scenario ->
            val label = "Support Pastiera's original creator on Ko-fi"
            awaitText(label)
            compose.waitForIdle()
            compose.onNodeWithText(label).assertHasClickAction().assertIsDisplayed()
            scenario.onActivity { assertNull(shadowOf(it).nextStartedActivity) }
            tap(scenario, label, "https://ko-fi.com/palsoftware")
        }
    }

    @Test
    fun guideIsLocalAndUsesKoreanOrDefaultEnglish() {
        for (locale in listOf("ko", "en", "de")) {
            SettingsManager.setAppLanguageTag(context, locale)
            val localized = AppLocaleManager.wrapContext(context, locale)
            val title = localized.getString(R.string.about_privacy_guide)
            val heading = if (locale == "ko") "Chagul 챠글 개인정보 안내" else "Chagul privacy guide"
            val guide = if (locale == "ko") "privacy-ko.md" else "privacy.md"
            val body = context.assets.open("common/$guide").bufferedReader().use { it.readText() }
            val paragraphs = body.trim().split("\n\n")
            val isKo = locale == "ko"
            assertEquals(if (isKo) "개인정보 안내" else "Privacy guide", title)
            assertEquals("# $heading", paragraphs[0])
            val opening = if (isKo) {
                "이 안내는 챠글이 정보를 처리하는 방법을 설명합니다. 안내를 열어도 외부에 요청을 보내거나 기능 사용에 동의한 것으로 처리하지 않습니다."
            } else {
                "This guide explains how Chagul handles information. Opening this guide makes no network request and grants no permissions or consent."
            }
            assertEquals(opening, paragraphs[1])
            assertEquals(if (isKo) "개발자　chnpro" else "Developer　chnpro", paragraphs[2])
            val label = if (isKo) "지원 및 개인정보 문의　" else "Support and privacy contact　"
            assertTrue(paragraphs[3].startsWith(label))
            assertEquals(1, body.count { it == '@' })
            assertTrue(paragraphs[3].removePrefix(label).matches(Regex("""[^\s@]+@gmail\.com""")))
            val markers = if (isKo) listOf(
                "개인정보 열람·정정·삭제", "가상의 예문", "실제 입력한 문장", "진단 원문은 보내지 마세요",
                "개인 개발자 chnpro", "보낸 메일과 휴지통의 해당 사본도 직접 삭제합니다.",
                "다른 정보와 분리해 보관", "보관 의무가 끝나면 지체 없이 삭제합니다.",
                "원격으로 열람하거나 삭제할 수는 없습니다.",
                "이 안내는 Chagul 챠글 1.0.0의 첫 공식 공개일부터 적용됩니다."
            ) else listOf(
                "access, correct or delete personal data", "made-up examples", "real typing samples",
                "raw diagnostic logs", "The individual developer, chnpro", "including copies in Sent and Trash",
                "kept separately for the required period", "deleted promptly when that obligation ends.",
                "remotely in response to an email.",
                "This notice takes effect on the date of the first official public release of Chagul 1.0.0."
            )
            listOf(4, 5, 5, 5, 6, 6, 6, 6, 7, 8).zip(markers).forEach { (index, marker) ->
                assertTrue(marker, paragraphs[index].contains(marker))
                assertEquals(marker, body.indexOf(marker), body.lastIndexOf(marker))
            }
            assertTrue(paragraphs[9].startsWith("## 1. "))
            assertFalse(body.contains("개발자는 문의를 검토할 때 발신 주소와"))
            assertFalse(body.contains("When reviewing your request, the developer can see"))
            assertFalse(paragraphs[6].contains("30"))
            val topics = if (locale == "ko") {
                listOf("이 설치에서 기록을 허용", "이전 설정값만으로", "기기 밖에서 처리", "암호화되지 않습니다", "공개 이슈")
            } else {
                listOf("allow it on this installation", "Saved settings alone", "processed off the device", "unencrypted", "public issues")
            }
            (topics + listOf(heading, "QuickLauncher", "INTERNET", "FUTO", "ctrl_key_mappings.json"))
                .forEach { assertTrue(it, body.contains(it)) }
            assertEquals(listOf("1", "2", "3", "4", "4.1", "5", "6", "7", "8", "9"),
                body.lines().filter { it.startsWith("## ") }.map { it.removePrefix("## ").substringBefore(". ") })
            open().use { scenario ->
                compose.onNodeWithText(title).performScrollTo().performClick()
                awaitText(heading)
                compose.onNodeWithText(heading).assertIsDisplayed()
                scenario.onActivity { assertNull(shadowOf(it).nextStartedActivity) }
                compose.onNodeWithText(localized.getString(android.R.string.ok)).performClick()
                compose.onNodeWithText(heading).assertDoesNotExist()
            }
        }
    }

    @Test
    fun noticesOpenThePackagedLicenseWithoutAnExternalIntent() {
        val notices = context.assets.open("common/third_party_notices.md").bufferedReader().use { it.readText() }
        val icon = notices.substringAfter("## D1 icon notice · D1 아이콘 안내\n\n", "")
            .substringBefore("\n\n## Other included material under review")
        for (term in listOf(
            "이 안내를 포함한 판이 공식 공개되면", "완성 아이콘 PNG 20개 중 chnpro가 권리를 보유하고 허락할 수 있는 부분에 한해",
            "영리 목적을 포함해", "변경 사실을 표시", "보증·지원한다고 허위로 표시",
            "별도의 상표 사용권이나 폰트 파일 등 제3자 자료에 대한 권리를 부여하지 않습니다.",
            "Android 연결·색상 XML은 이 이미지 허락의 범위에 포함되지 않습니다.",
            "적용되는 자유 소프트웨어 라이선스가 보장하는 권리를 제한하지 않습니다.",
            "When a release containing this notice is officially published", "20 finished PNG icons, including commercially",
            "to the extent that chnpro owns and can license the relevant rights", "identify changes",
            "claim endorsement or support by chnpro", "no separate trademark licence or rights to third-party materials",
            "The Android icon and colour XML files are outside the scope of this image permission.",
            "This notice does not limit rights under applicable free software licences."
        )) {
            assertTrue(term, icon.contains(term))
            assertEquals(term, notices.indexOf(term), notices.lastIndexOf(term))
        }
        fun checkBlock(start: String, end: String, expected: String) {
            assertTrue(notices.contains(start))
            assertEquals(notices.indexOf(start), notices.lastIndexOf(start))
            val block = notices.substring(notices.indexOf(start)).substringBefore(end)
            assertEquals(expected, sha256(block.toByteArray(Charsets.UTF_8)))
        }
        checkBlock("MIT License\n\nCopyright (c) 2021 RikkaW", "\n\n## OkHttp",
            "64870037f294b6f2b75c8ebe77cc0702acb3b64f86b4b0e58bf8558525303686")
        checkBlock("Mozilla Public License Version 2.0\n=", "\n## ",
            "3f3d9e0024b1921b067d6f7f88deb4a60cbe7a78e76c64e3f1d7fc3b779b9d04")
        listOf("4,241 English aliases", "142 manual aliases", "92a93573", "142 names to 115 symbols",
            "TypeQ25 (8bb0c834)", "astroboii47 (6dd657ef)", "Pastiera PR 259", "138 pairs",
            "corrected ldquo, lsquo and rsquo", "added rdquo", "Cal Henderson MIT notice for emoji data",
            "scope for the manual symbol list remains unconfirmed",
            "root before and at the introduction",
            "Chagul emoji compatibility rules", "2,717 exact sequences", "seven thresholds", "DerivedAge",
            "1,703 sequences previously assigned a positive level below 29", "19 former zero-level entries",
            "holding-hands variants and handshake skin tones", "Noto Color Emoji 2.057",
            "scope of corresponding source", "18 catalog entries",
            "new contributions to the policy tools", "Unicode data retain Unicode License v3",
            "18 names and 17 short descriptions", "126 technical values",
            "new display text that chnpro owns and can license",
            "AOSP Noto", "XK has an explicit", "Earlier table and contributors", "E17.0 and E18.0", "OpenBoard PR 504", "2,427 matching assignments",
            "estimates for API 34 and 35", "Google and Emojipedia", "163 new E17.0 sequences",
            "Flux-Sniffer-Mods added SymbolPages.kt", "e2665313", "palsoftware in 9f60823c",
            "ad62d4eb", "153 shared symbols", "seven pages of 23 positions", "PickerExtras.kt", "19 entries for runtime glyph checks",
            "UnihertzVendorParcelTest.kt", "57ca28bb", "10ecc147", "9394cad7", "cache empty results",
            "Chagul replaced 38 interface vectors", "check_box_outline_blank", "ic_keyboard_24",
            "ic_status_modifier_sym", "ic_notes_table", "modifier_keys_24"
        ).forEach { assertTrue(it, notices.contains(it)) }

        assertTrue(notices.contains("https://raw.githubusercontent.com/publicsuffix/list/a312abe0e11421aff8fe909a5e02f36b7c5d28de/public_suffix_list.dat"))
        assertTrue(notices.contains("https://raw.githubusercontent.com/pkb-rocks/plektra/fc54597c5492fe6682aac9816a4b9b14851ed8a9/docs/typing-training.md#generated-texts"))
        SettingsManager.setAppLanguageTag(context, "en")
        open().use { scenario ->
            compose.onNodeWithText("Notices and licenses").performScrollTo().performClick()
            awaitText("GPL-3.0")
            compose.onNodeWithText("GPL-3.0").performClick()
            compose.waitUntil(timeoutMillis = 10_000) {
                compose.onAllNodesWithText("GNU GENERAL PUBLIC LICENSE", substring = true).fetchSemanticsNodes().isNotEmpty()
            }
            scenario.onActivity { assertNull(shadowOf(it).nextStartedActivity) }
        }
    }

    @Test
    fun originalNoticesAndImprintRemainAvailable() {
        val credits = context.assets.open("common/about_credits.md").use { it.readBytes() }
        // Preserve all prior credits. Only the pointer to the D1 notice may follow them.
        val existing = credits.copyOfRange(0, 9481)
        assertEquals("31092038fb6415154cd5bef25338c2af2bcab7d80164b0daed8c49123cb02f40", sha256(existing))
        assertEquals(
            "\nFor the Chagul launcher icons, see the D1 icon notice in Notices and licenses. " +
                "It explains the scope and effective date of the permission for the finished PNGs.\n",
            credits.copyOfRange(existing.size, credits.size).decodeToString()
        )
        val prior = credits.copyOfRange(0, 9157)
        assertEquals("3f14521faaf6ec1204c7aa7eff6ab4e0609d8b0059ab44aae8dc98f39abd9ebb", sha256(prior))
        val text = prior.decodeToString()
        assertTrue(credits.decodeToString().contains("GPL-3.0-only to the extent that chnpro owns and can license it"))
        assertFalse(text.contains("D1 artwork"))
        assertFalse(text.contains("optional downloads"))
        val historical = text
            .replace("Chagul launcher artwork based on EarlyFont’s 제주돌담체", "Chagul D1 artwork")
            .replace("The catalog lists 18 dictionaries for local file and backup checks. Chagul does not download dictionaries or layouts.", "The dictionary catalog describes optional downloads.")
            .replace("The Chagul launcher artwork", "The D1 launcher artwork")
            .replace("Chagul emoji compatibility rules", "Chagul compatibility policy P")
            .encodeToByteArray()
        assertEquals("82e146f350d3b21258fdd4995ed9a2ccc1dba6ef790a2c1a1403bf70cc5947f5", sha256(historical.copyOfRange(0, 5857)))
        assertEquals("0c997a14bec4c31e78a1ccab9c4436ba533b3a5bebc93b0297efe0aceb696817", sha256(historical.copyOfRange(0, 6349)))
        assertEquals("12356ff2653498afa35dd9b6823b36217fc634d66d896274a6712112ac101deb", sha256(historical.copyOfRange(0, 6718)))
        assertEquals("8bc664302ce4f781ad56d131e2421579c10ef7bd03c9af5869a2f4bc03f5a014", sha256(historical.copyOfRange(0, 7003)))
        assertEquals("2ef12d54fec50d2a5941b27a039f2720c0faf2ef2d76d121c50f95e25b1c423f", sha256(historical.copyOfRange(0, 7414)))
        assertEquals("a32dc509d1bbad818430ca45e6b992ac878475370d12d9d6acf88771adccd2a5", sha256(historical.copyOfRange(0, 7783)))
        assertEquals("e3ad3da937b578d8156d5fca14c9f94a7ddf05643e4a9f57983a5d978239a4d0", sha256(historical.copyOfRange(0, 8113)))
        assertEquals("7738caa499a15b72466c6f2406be8549b45b49096300f9fd2c5d07998621b542", sha256(historical.copyOfRange(0, 8470)))
        assertEquals("68a3e71749fd4f8080af3c8ec61d8dfef955df6383dfebbd879595d9fc4c11f9", sha256(historical.copyOfRange(0, 8750)))
        assertEquals("2588d4c2c05fa610d6fcfe5983aedef6e1454e85390151f98e6b3cea6b21958b", sha256(historical))
        val notices = context.assets.open("common/third_party_notices.md").bufferedReader().use { it.readText() }
        for (item in listOf("EarlyFont", "제주돌담체", "HeliBoard", "Chagul emoji compatibility rules", "DerivedAge", "AOSP Noto",
            "TypeQ25", "astroboii47", "Pastiera PR 259",
            "Helium314", "Eran Leshem", "Andrea Palumbo",
            "MajeurAndroid", "OpenBoard PR 504", "palsoftware", "Flux-Sniffer-Mods", "e2665313")) {
            assertTrue(credits.decodeToString().contains(item))
            assertTrue(notices.contains(item))
        }
        assertTrue(notices.contains("SymLayoutController.kt") && notices.contains("SymbolSearch.kt"))
        open().use {
            awaitText("Open Source Notices")
            for (id in listOf(R.string.about_upstream_imprint_note, R.string.about_imprint_details,
                R.string.about_imprint_current_pdf, R.string.about_upstream_credits, R.string.about_build_info)) {
                compose.onNodeWithText(context.getString(id)).assertExists()
            }
            compose.onNodeWithText("Plektra IME - Palsoftware 2026").assertExists()
            compose.onNodeWithText("Unicode License v3", substring = true).assertExists()
            compose.onNodeWithText("eellak GSOC 2019 Greek Morphological Dictionary")
                .performScrollTo().assertIsDisplayed()
        }
    }

    @Test
    fun playAndSbomVisibilityTrackPackagedVariant() {
        open().use {
            awaitText("Open Source Notices")
            val play = BuildConfig.DISTRIBUTION_CHANNEL == "play"
            for (id in listOf(R.string.about_play_build_title, R.string.about_signing_attestations,
                R.string.about_upstream_signing_note)) {
                val node = compose.onNodeWithText(context.getString(id))
                if (play) node.assertExists() else node.assertDoesNotExist()
            }
            val label = context.getString(R.string.about_sbom_export)
            if (BuildConfig.SBOM_ENABLED) awaitText(label)
            else compose.onNodeWithText(label).assertDoesNotExist()
        }
    }

    @Test
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    @Config(sdk = [33], qualifiers = "en-rUS-w320dp-h640dp", fontScale = 1.5f)
    fun narrowLargeTextStaysInlineInBothStylesAndThemes() {
        for (style in AppSettingsStyle.entries) {
            for (mode in listOf(AppThemeMode.LIGHT, AppThemeMode.DARK)) {
                SettingsManager.setAppAppearancePreferences(context,
                    AppAppearancePreferences(themeMode = mode, settingsStyle = style, dynamicColor = false))
                open().use {
                    awaitText("Open Source Notices")
                    for (label in listOf(english, "Original Plektra credits and notices", "Open Source Notices")) {
                        val node = compose.onNodeWithText(label, useUnmergedTree = true)
                        node.performScrollTo().assertIsDisplayed()
                        val layouts = mutableListOf<TextLayoutResult>()
                        node.fetchSemanticsNode().config[SemanticsActions.GetTextLayoutResult].action?.invoke(layouts)
                        val layout = layouts.single()
                        assertFalse(layout.hasVisualOverflow)
                        assertFalse((0 until layout.lineCount).any(layout::isLineEllipsized))
                    }
                }
            }
        }
    }

    @Test fun oldVoiceLinksOnlyOpenLocalStatusAndRemovalControls() {
        val settings = rocks.pkb.plektra.inputmethod.speech.SpeechSettings
        val old = rocks.pkb.plektra.inputmethod.speech.SpeechProvider.OPENAI
        settings.setProvider(context, old)
        for ((id, title) in listOf("speech.model" to R.string.speech_model_title,
                "speech.credentials" to R.string.speech_api_key_title)) {
            val request = Intent(context, SettingsActivity::class.java).apply {
                data = Uri.parse(SettingLinkRegistry.buildLink(id))
            }
            ActivityScenario.launch<SettingsActivity>(request).use { scenario ->
                val label = context.getString(title)
                awaitText(label)
                compose.waitForIdle()
                compose.onNodeWithText(label).assertIsDisplayed()
                compose.onNodeWithText(context.getString(R.string.voice_unavailable)).assertExists()
                compose.onNodeWithText(context.getString(R.string.speech_key_save)).assertDoesNotExist()
                compose.onNodeWithText(context.getString(R.string.speech_models_refresh)).assertDoesNotExist()
                assertEquals(old, settings.selection(context))
                scenario.onActivity { assertNull(shadowOf(it).nextStartedActivity) }
            }
        }
    }
}
