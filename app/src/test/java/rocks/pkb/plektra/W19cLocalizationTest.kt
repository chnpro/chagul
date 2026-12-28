package rocks.pkb.plektra

import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.TextView
import java.io.File
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import rocks.pkb.plektra.backup.BackupMetadata
import rocks.pkb.plektra.inputmethod.SwitchKey
import rocks.pkb.plektra.update.ReleaseNotesSummary

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], qualifiers = "en-rUS")
class W19cLocalizationTest {
    private val app get() = RuntimeEnvironment.getApplication()
    private val ko by lazy { AppLocaleManager.wrapContext(app, "ko") }

    @Before fun resetPreferences() {
        SettingsManager.getPreferences(app).edit().clear().commit()
    }

    @Test fun formattedValuesPreservePrecisionLineBreaksAndPrefixSpaces() {
        assertEquals("X = -1.25, 3번째 구역", ko.getString(R.string.trackpad_debug_axis_value_third, "X", -1.25, 3))
        assertEquals("5초", ko.getString(R.string.clicks_seconds_value, 5L))
        assertEquals(3, Regex("PRODUCT").findAll(ko.getString(R.string.tutorial_page_led_description, "PRODUCT")).count())
        assertEquals(2, ko.getString(R.string.w19c_trackpad_wait).lines().size)
        assertEquals(
            "트랙패드 이벤트를 기다리는 중입니다.\n트랙패드를 쓸면 여기에 이벤트가 표시됩니다.",
            ko.getString(R.string.w19c_trackpad_wait)
        )
        for (tag in listOf("en", "de")) {
            assertEquals(
                "Waiting for trackpad events…\nSwipe on the trackpad to see events here.",
                AppLocaleManager.wrapContext(app, tag).getString(R.string.w19c_trackpad_wait)
            )
        }
        listOf(R.string.event_action_label, R.string.event_keycode_label, R.string.event_scancode_label,
            R.string.event_unicode_label, R.string.event_output_label, R.string.debug_recorder_started_at)
            .forEach { assertTrue(ko.getString(it).endsWith(": ")) }
        assertEquals("입력 방법 선택", ko.getString(R.string.choose_input_method))
        assertEquals("Choose input method", app.getString(R.string.choose_input_method))
    }

    @Test fun releaseSummaryUsesLocalProductAndNoUpstreamLink() {
        for (tag in listOf("en", "de", "it", "fr")) {
            val context = AppLocaleManager.wrapContext(app, tag)
            assertEquals(ReleaseNotesSummary.fallback("1", tag), context.localReleaseNotes("1", tag))
        }
        val local = ko.localReleaseNotes("1", "ko-KR")
        assertEquals("Chagul 챠글 1", local.title)
        assertEquals(listOf("개인판과 별도로 설치되는 Chagul 챠글입니다."), local.highlights)
        assertTrue(local.improvements.isEmpty() && local.bugFixes.isEmpty())
        (local.highlights + local.improvements + local.bugFixes).forEach { line ->
            assertTrue(line.any { it in '가'..'힣' })
        }
        assertTrue(local.docsUrl == null && ReleaseNotesSummary.fallback("1").docsUrl == null)
    }

    @Test fun originalEnglishAndLocalizedTitlesFindTheirOwnAvailableRows() {
        SettingsManager.setTrackpadProvider(ko, SettingsManager.TRACKPAD_PROVIDER_SHIZUKU)
        SettingsManager.setTitan2EliteRoundedCornerInsetsEnabled(ko, true)
        val ids = listOf(
            "main.advanced",
            "main.accessibility",
            "accessibility.live_read",
            "accessibility.read_second_row",
            "accessibility.suggestions_delay",
            "accessibility.bounce_keys",
            "accessibility.bounce_keys_character_keys",
            "accessibility.bounce_keys_modifier_keys",
            "accessibility.bounce_keys_space",
            "accessibility.bounce_keys_enter",
            "accessibility.bounce_keys_backspace",
            "accessibility.overlapping_keys",
            "advanced.trackpad_gestures",
            "advanced.backup",
            "advanced.restore",
            "advanced.share_save_folder",
            "advanced.share_gallery_album",
            "advanced.swipe_incremental_threshold",
            "advanced.clipboard_retention_time",
            "advanced.sensitive_clipboard_retention_time",
            "advanced.experimental_candidates_view",
            "advanced.show_tutorial",
            "advanced.show_release_notes_tutorial",
            "trackpad.gestures_enabled",
            "trackpad.provider",
            "trackpad.shizuku_device",
            "trackpad.sensitivity",
            "trackpad.suggestion_swipe_threshold",
            "trackpad.delete_swipe_threshold",
            "trackpad.debug",
            "advanced.notes",
            "advanced.key_correction",
            "advanced.typing_training",
            "advanced.typing_training_reminder",
            "advanced.corner_calibration",
            "accessibility.bounce_keys_delay",
            "trackpad.add_word",
            "trackpad.add_word_full_width",
            "trackpad.swipe_to_delete",
            "trackpad.swipe_to_delete_provider",
            "advanced.typing_works",
            "advanced.typing_works_test"
        )
        assertEquals(42, ids.distinct().size)
        assertEquals(18, SettingLinkRegistry.w19cEnglishSearchTitles.size)
        for (id in ids) {
            val row = requireNotNull(SettingLinkRegistry.byId(id))
            val visible = id != "advanced.typing_training_reminder"
            assertEquals(id, visible, row.isAvailable(ko))
            for (query in listOf(app.getString(row.titleRes), ko.getString(row.displayTitleRes(ko)))) {
                assertEquals("$id / $query", visible, SettingLinkRegistry.search(ko, query).any { it.id == id })
            }
        }
        SettingsManager.setTrackpadProvider(ko, SettingsManager.TRACKPAD_PROVIDER_NATIVE_IME)
        assertFalse(SettingLinkRegistry.search(ko, "Shizuku input device").any { it.id == "trackpad.shizuku_device" })
        SettingsManager.setTitan2EliteRoundedCornerInsetsEnabled(ko, false)
        val corner = requireNotNull(SettingLinkRegistry.byId("advanced.corner_calibration"))
        assertEquals(rocks.pkb.plektra.inputmethod.DisplayCorners.hasRoundedDisplay(ko),
            SettingLinkRegistry.search(ko, "Display corner calibration").any { it.id == corner.id })
        for ((id, query) in mapOf(
            "advanced.share_save_folder" to "공유 directory",
            "advanced.share_gallery_album" to "사진 album",
            "advanced.swipe_incremental_threshold" to "감도 cursor",
            "accessibility.suggestions_delay" to "지연 timeout"
        )) assertTrue(query, SettingLinkRegistry.search(ko, query).any { it.id == id })
        assertFalse(SettingLinkRegistry.search(app, "단어 추천 변경 안내").any { it.id == "accessibility.live_read" })
    }

    @Test fun recoveryRequiresTheEntireKnownMessageAndPreservesTheActualDirectory() {
        val path = "cache/restore_26fc0271-0c1a-4b51-ba4f-b0d88ea931ad/rollback"
        val reason = "Import failed and recovery is incomplete. Check notes, settings, Nav mappings, pre-unlock keyboard. " +
            "Do not clear the app cache. Check remaining recovery files in $path"
        val message = ko.backupReasonText(reason)
        assertTrue(message.contains("메모, 설정, 네비게이션(Nav) 모드 키 할당, 최초 잠금 해제 전 키보드 설정"))
        assertTrue(message.contains("앱 캐시를 지우지 마세요."))
        assertTrue(message.contains(path))
        assertEquals(reason, app.backupReasonText(reason))
        assertEquals("백업 파일을 열 수 없습니다.", ko.backupReasonText("Unable to open source backup"))
        for (unknown in listOf("Unable to open source backup!", "Unknown", reason + "!", "prefix $reason",
            reason.replace("notes", "notes2"), reason.replace("settings", "future item"),
            reason.replace(", ", ","), reason.replace("restore_", "changed_"))) {
            assertEquals(unknown, ko.backupReasonText(unknown))
        }
    }

    @Test fun aRealNameEqualToTheFallbackIsPreserved() {
        val file = File(app.cacheDir, "w19c-test-meta.json")
        fun parse(source: String): BackupMetadata {
            file.writeText("""{"sourceDevice":$source}""")
            return requireNotNull(BackupMetadata.fromFile(file))
        }
        val absent = parse("{}")
        val named = parse("""{"displayName":"Unknown device"}""")
        assertEquals(absent, named)
        assertEquals(named.toJsonString(), absent.toJsonString())
        assertEquals("알 수 없는 기기", ko.backupSourceName(absent, requireNotNull(absent.sourceDevice).displayName))
        assertEquals("Unknown device", ko.backupSourceName(named, requireNotNull(named.sourceDevice).displayName))
    }

    @Test fun fnGuidanceDoesNotChangeTheRegisteredKeyOrHangulDoubleTap() {
        val key = SwitchKey(403, 251, 257, "titan2elite_qwerty", false, "a".repeat(64))
        assertTrue(CustomLanguageSwitchSettings.register(app, key))
        SettingsManager.setHangulDoubleTapEnabled(app, true)
        SettingsManager.setHangulDoubleTapIntervalMs(app, 250L)
        val before = CustomLanguageSwitchSettings.read(app)
        assertTrue(ko.getString(R.string.tutorial_page_led_description, "P").contains("Fn을 Ctrl로 바꾸지 마세요"))
        assertTrue(ko.getString(R.string.settings_accessibility_second_row_description).contains("건너뜁니다"))
        assertTrue(ko.getString(R.string.settings_accessibility_live_read_description).contains("요청합니다"))
        assertTrue(ko.getString(R.string.clicks_launcher_interception_service_label).contains("Clicks"))
        assertTrue(ko.getString(R.string.clicks_launcher_interception_service_description).contains("직접 설정"))
        assertEquals(key, before.key)
        assertEquals(before, CustomLanguageSwitchSettings.read(ko))
        assertTrue(SettingsManager.getHangulDoubleTapEnabled(ko))
        assertEquals(250L, SettingsManager.getHangulDoubleTapIntervalMs(ko))
    }

    @Test fun cornerButtonsSpeakActionsWhileRetainingTheirSymbols() {
        checkCornerControls(
            "ko", "적용", "화면 가장자리와 윤곽을 비교하세요. 적용을 누르기 전까지는 미리보기만 바뀝니다.",
            "모서리 크기", "줄이기", "늘리기"
        )
        checkCornerControls(
            "de", "Anwenden", "Kontur direkt am Displayrand vergleichen. Änderungen sind zunächst nur in der " +
                "Vorschau sichtbar und werden erst beim Anwenden gespeichert.",
            "Eckgröße", "verringern", "erhöhen"
        )
        checkCornerControls(
            "en", "Apply", "Compare the outline with the edge of the screen. Changes are only saved when you " +
                "apply them. Until then, they appear in the preview.",
            "Corner size", "Decrease", "Increase"
        )
    }

    private fun checkCornerControls(
        tag: String, applyLabel: String, help: String, size: String, decrease: String, increase: String
    ) {
        SettingsManager.setAppLanguageTag(app, tag)
        fun texts(view: View): List<TextView> = when (view) {
            is TextView -> listOf(view)
            is ViewGroup -> (0 until view.childCount).flatMap { texts(view.getChildAt(it)) }
            else -> emptyList()
        }
        val controller = Robolectric.buildActivity(CornerCalibrationActivity::class.java).setup()
        try {
            val activity = controller.get()
            val views = texts(activity.window.decorView)
            val all = views.filterIsInstance<Button>()
            assertTrue(tag, views.any { it.text.toString() == help })
            assertTrue(tag, all.any { it.text.toString() == applyLabel && it.hasOnClickListeners() })
            val sliders = listOf(
                R.string.w19c_corner_size, R.string.w19c_corner_offset, R.string.w19c_corner_squircle,
                R.string.w19c_corner_x, R.string.w19c_corner_y
            ).map { activity.getString(it) }
            assertEquals(size, sliders.first())
            for ((symbol, action) in mapOf("−" to decrease, "+" to increase)) {
                val labels = all.filter { it.text.toString() == symbol }.map { it.contentDescription.toString() }
                assertEquals(5, labels.distinct().size)
                assertEquals("$tag $symbol", sliders.map { if (tag == "en") "$action $it" else "$it $action" }, labels)
                if (tag == "ko") {
                    assertTrue(labels.all { it.endsWith(" $action") })
                    assertTrue("모서리 크기 $action" in labels)
                }
            }
        } finally {
            controller.pause().stop().destroy()
        }
    }
}
