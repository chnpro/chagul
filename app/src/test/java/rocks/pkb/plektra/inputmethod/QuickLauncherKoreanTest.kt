package rocks.pkb.plektra.inputmethod

import android.content.ClipData
import android.content.ClipboardManager
import android.os.Looper
import android.view.KeyEvent
import android.view.inputmethod.InputMethodInfo
import android.view.inputmethod.InputMethodManager
import android.view.inputmethod.InputMethodSubtype
import java.util.concurrent.TimeUnit
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.android.controller.ActivityController
import org.robolectric.annotation.Config
import rocks.pkb.plektra.CustomLanguageSwitchSettings
import rocks.pkb.plektra.R
import rocks.pkb.plektra.SettingsManager
import rocks.pkb.plektra.backup.BackupPreferenceContract
import rocks.pkb.plektra.commands.CommandExecutionResult
import rocks.pkb.plektra.commands.CommandExecutor
import rocks.pkb.plektra.commands.CommandKind
import rocks.pkb.plektra.commands.CommandLaunchSpec
import rocks.pkb.plektra.commands.CommandSourceId
import rocks.pkb.plektra.commands.CommandSurface
import rocks.pkb.plektra.commands.CommandTarget
import rocks.pkb.plektra.commands.NavCommandSource
import rocks.pkb.plektra.commands.PlektraCommandSource
import rocks.pkb.plektra.commands.displaySubtitle
import rocks.pkb.plektra.commands.displayTitle
import rocks.pkb.plektra.data.layout.LayoutFileStore
import rocks.pkb.plektra.data.layout.LayoutMapping
import rocks.pkb.plektra.data.layout.LayoutMappingRepository
import rocks.pkb.plektra.inputmethod.subtype.AdditionalSubtypeUtils
import rocks.pkb.plektra.inputmethod.subtype.InputStylePairResolver
import rocks.pkb.plektra.inputmethod.subtype.StylePair

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], shadows = [DirectBootImeLifecycleTest.SubtypeShadow::class])
class QuickLauncherKoreanTest {
    private val app get() = RuntimeEnvironment.getApplication()
    private val imm get() = app.getSystemService(InputMethodManager::class.java)
    private val clip get() = app.getSystemService(ClipboardManager::class.java)
    private lateinit var korean: InputMethodSubtype
    private lateinit var english: InputMethodSubtype
    private val fn = SwitchKey(403, 251, 257, "titan2elite_qwerty", false, "a".repeat(64))
    private val store = CustomLanguageSwitchSettings
    private val launches = mutableListOf<String>()
    private var controller: ActivityController<QuickLauncherActivity>? = null
    private val activity get() = checkNotNull(controller).get()
    private var time = 10000L
    private val ctrl = KeyEvent.META_CTRL_ON
    private val shift = KeyEvent.META_SHIFT_ON
    private val enter = KeyEvent.KEYCODE_ENTER
    private val del = KeyEvent.KEYCODE_DEL
    private val space = KeyEvent.KEYCODE_SPACE
    private val r = KeyEvent.KEYCODE_R

    @Before fun setUp() {
        SettingsManager.getPreferences(app).edit().clear().commit()
        SettingsManager.setLongPressModifier(app, "shift")
        SettingsManager.setLongPressThreshold(app, 500L)
        SettingsManager.setKeyboardLayout(app, "qwerty")
        val style = "ko_KR:" + LayoutFileStore.DUBEOLSIK
        SettingsManager.setCustomInputStyles(app, style)
        korean = AdditionalSubtypeUtils.createAdditionalSubtypesArray(style, app.assets, app).single()
        english = InputMethodSubtype.InputMethodSubtypeBuilder().setSubtypeLocale("en_US")
            .setSubtypeMode("keyboard").setSubtypeExtraValue("KeyboardLayoutSet=qwerty").build()
        shadowOf(imm).setInputMethodInfoList(listOf(
            InputMethodInfo(app.packageName, PhysicalKeyboardInputMethodService::class.java.name, "Plektra", null)
        ))
        shadowOf(imm).setCurrentInputMethodSubtype(korean)
        DirectBootImeLifecycleTest.SubtypeShadow.enabled = listOf(korean, english)
    }

    @After fun tearDown() {
        controller?.pause()?.stop()?.destroy()
        DirectBootImeLifecycleTest.SubtypeShadow.enabled = emptyList()
    }

    private fun command(label: String) = CommandTarget(
        id = label, source = CommandSourceId.Apps, kind = CommandKind.App, label = label,
        launch = CommandLaunchSpec.InternalAction("test-only"), searchTokens = listOf(label)
    )

    private fun open(vararg labels: String) {
        val commands = labels.map(::command)
        val builder = Robolectric.buildActivity(QuickLauncherActivity::class.java)
        controller = builder
        builder.get().apply {
            commandSource = { commands }
            executeCommand = { launches.add(it.id) }
            keyboard = QuickLauncherKeyboard(app,
                identify = { event -> fn.takeIf { event.deviceId == 5 && it.matches(event) } },
                styles = { InputStylePairResolver(app).resolve("test", DirectBootImeLifecycleTest.SubtypeShadow.enabled) }
            )
        }
        builder.setup().windowFocusChanged(true)
    }

    private fun register() {
        val styles = InputStylePairResolver(app).resolve("test", listOf(korean, english))
        store.setPair(app, StylePair(styles.identify(korean), styles.identify(english)))
        assertTrue(store.register(app, fn))
        store.setEnabled(app, true)
        assertTrue(store.read(app).enabled)
    }

    private fun down(code: Int, meta: Int = 0, gap: Long = 120L, device: Int = 5): KeyEvent {
        time += gap
        return hardwareEdge(code, time, device = device, scan = if (code == fn.code) fn.scan else code,
            flags = KeyEvent.FLAG_FROM_SYSTEM, meta = meta).also { activity.dispatchKeyEvent(it) }
    }

    private fun up(event: KeyEvent, duration: Long = 25, canceled: Boolean = false) {
        val flags = if (canceled) event.flags or KeyEvent.FLAG_CANCELED else event.flags
        activity.dispatchKeyEvent(hardwareEdge(event.keyCode, event.downTime, event.downTime + duration,
            KeyEvent.ACTION_UP, device = event.deviceId, scan = event.scanCode, flags = flags, meta = event.metaState))
    }

    private fun key(code: Int, meta: Int = 0) = up(down(code, meta))
    private fun type(sequence: String, gap: Long = 120L) {
        for (ch in sequence) up(down(KeyEvent.KEYCODE_A + (ch.lowercaseChar() - 'a'),
            if (ch.isUpperCase()) shift else 0, gap))
    }

    private fun expect(text: String) = assertEquals(text, activity.debugQueryText())
    private fun results(vararg labels: String) = assertEquals(labels.toList(), activity.debugResults().map { it.id })
    private fun all() = key(KeyEvent.KEYCODE_A, ctrl)
    private fun paste(text: String) {
        clip.setPrimaryClip(ClipData.newPlainText("test", text))
        key(KeyEvent.KEYCODE_V, ctrl)
    }

    @Test fun physicalCompositionIncludesMovedFinalCompoundVowelAndCluster() {
        open()
        for ((keys, expected) in listOf("rk" to "가", "gks" to "한", "Rk" to "까",
            "zkzkdhxhr" to "카카오톡", "rhk" to "과", "rkqt" to "값", "rksk" to "가나")) {
            all()
            type(keys)
            expect(expected)
        }
    }

    @Test fun backspaceUndoesStepsButCommittedAndPastedSyllablesAreAtomic() {
        open()
        type("rkqt")
        for (text in listOf("갑", "가", "ㄱ", "")) {
            key(del)
            expect(text)
        }
        type("gks")
        key(enter)
        key(del)
        expect("")
        paste("한😀")
        key(del)
        expect("한")
        key(del)
        expect("")
    }

    @Test fun deletionCanReopenOnlyThePrefixMadeDuringThisComposition() {
        open()
        paste("앞")
        type("ekfrk")
        expect("앞달가")
        for (text in listOf("앞달ㄱ", "앞달", "앞다", "앞ㄷ", "앞", "")) {
            key(del)
            expect(text)
        }
    }

    @Test fun spaceAndPunctuationBreakTheComposition() {
        open()
        type("rk")
        key(space)
        type("sk")
        key(KeyEvent.KEYCODE_PERIOD)
        type("r")
        expect("가 나.ㄱ")
        repeat(3) { key(del) }
        expect("가 ")
    }

    @Test fun cursorEditingAndSelectionDoNotReopenExistingText() {
        open()
        paste("A😀B")
        key(KeyEvent.KEYCODE_DPAD_LEFT)
        type("gks")
        expect("A😀한B")
        key(KeyEvent.KEYCODE_DPAD_LEFT, shift)
        key(KeyEvent.KEYCODE_C, ctrl)
        assertEquals("한", clip.primaryClip!!.getItemAt(0).text.toString())
        type("rk")
        expect("A😀가B")
        key(KeyEvent.KEYCODE_DPAD_LEFT)
        key(del)
        expect("A가B")
        key(KeyEvent.KEYCODE_MOVE_HOME)
        key(KeyEvent.KEYCODE_DPAD_RIGHT, shift)
        key(KeyEvent.KEYCODE_X, ctrl)
        expect("가B")
        key(KeyEvent.KEYCODE_MOVE_END)
        key(KeyEvent.KEYCODE_V, ctrl)
        expect("가BA")
    }

    @Test fun clipboardReplacementCancelsHoldAndCannotMergeIntoPastedSyllable() {
        open()
        val held = down(r)
        all()
        paste("가")
        shadowOf(Looper.getMainLooper()).idleFor(600, TimeUnit.MILLISECONDS)
        up(held, 620)
        type("s")
        expect("가ㄴ")
    }

    @Test fun doubleTapUsesConfiguredInclusiveDownTimeAndOffPreservesShift() {
        open()
        type("rrk")
        expect("ㄱ가")
        SettingsManager.setHangulDoubleTapEnabled(app, true)
        for (limit in listOf(100L, 200L, 400L)) {
            SettingsManager.setHangulDoubleTapIntervalMs(app, limit)
            for (gap in listOf(limit - 1, limit, limit + 1)) {
                all()
                type("rrk", gap)
                expect(if (gap <= limit) "까" else "ㄱ가")
            }
        }
        SettingsManager.setHangulDoubleTapEnabled(app, false)
        all()
        type("Rk")
        expect("까")
    }

    @Test fun sevenAlternatesAndApparentFinalAreReinterpretedBeforeRelease() {
        SettingsManager.setHangulDoubleTapEnabled(app, true)
        open()
        for ((keys, expected) in listOf("rrk" to "까", "eek" to "따", "qqk" to "빠", "ttk" to "싸",
            "wwk" to "짜", "doo" to "얘", "dpp" to "예", "dkqqk" to "아빠")) {
            all()
            type(keys)
            expect(expected)
        }
        all()
        type("dkq")
        val second = down(KeyEvent.KEYCODE_Q)
        expect("아ㅃ")
        up(second, canceled = true)
        expect("압")
    }

    @Test fun holdOfSecondPressKeepsFirstAndRepeatDoesNotTypeAgain() {
        SettingsManager.setHangulDoubleTapEnabled(app, true)
        open()
        type("r")
        val held = down(r)
        expect("ㄲ")
        activity.dispatchKeyEvent(KeyEvent.changeTimeRepeat(held, held.eventTime + 100, 1))
        up(held, 510)
        expect("ㄱㄲ")
        key(KeyEvent.KEYCODE_K)
        expect("ㄱ까")
    }

    @Test fun differentDeviceAndFocusBoundaryBreakPairsAndCancelDeferredHolds() {
        SettingsManager.setHangulDoubleTapEnabled(app, true)
        open()
        type("r")
        up(down(r, device = 6))
        expect("ㄱㄱ")
        all()
        val held = down(r)
        activity.onWindowFocusChanged(false)
        shadowOf(Looper.getMainLooper()).idleFor(600, TimeUnit.MILLISECONDS)
        activity.onWindowFocusChanged(true)
        up(held)
        type("rk")
        expect("ㄱ가")
    }

    @Test fun launcherReadsUiLanguageOnNextOpenWithoutForcingItsKeyboard() {
        shadowOf(imm).setCurrentInputMethodSubtype(english)
        SettingsManager.setAppLanguageTag(app, "ko")
        open()
        assertEquals("검색어를 입력하세요…", activity.getString(R.string.quick_launcher_search_placeholder))
        assertFalse(activity.keyboard.dubeolsik)
        SettingsManager.setAppLanguageTag(app, "en")
        controller!!.pause().stop().destroy()
        open()
        assertEquals("Start typing...", activity.getString(R.string.quick_launcher_search_placeholder))
        assertEquals(english, imm.currentInputMethodSubtype)
    }

    @Test fun displayPreferenceCannotResetLocalLanguageOrComposingSearch() {
        register()
        shadowOf(imm).setCurrentInputMethodSubtype(english)
        open("한글")
        key(fn.code)
        assertTrue(activity.keyboard.dubeolsik)
        val session = activity.keyboard
        type("gk")
        expect("하")
        SettingsManager.setAppLanguageTag(app, "ko")
        assertSame(session, activity.keyboard)
        assertTrue(activity.keyboard.dubeolsik)
        type("s")
        expect("한")
        SettingsManager.setAppLanguageTag(app, "en")
        type("rmf")
        expect("한글")
        assertEquals(english, imm.currentInputMethodSubtype)
        assertTrue(launches.isEmpty())
        key(enter)
        assertEquals(listOf("한글"), launches)
    }

    @Test fun registeredFnOnUpChangesOnlySearchAndKeepsMixedQuery() {
        register()
        val shared = LayoutMappingRepository.getLayout()
        val saved = SettingsManager.getKeyboardLayout(app)
        open("한Pro가")
        type("gks")
        val press = down(fn.code)
        assertTrue(activity.keyboard.dubeolsik)
        up(press)
        assertFalse(activity.keyboard.dubeolsik)
        up(press)
        type("Pro")
        key(fn.code)
        type("rk")
        expect("한Pro가")
        results("한Pro가")
        assertEquals(korean, imm.currentInputMethodSubtype)
        assertEquals(saved, SettingsManager.getKeyboardLayout(app))
        assertSame(shared, LayoutMappingRepository.getLayout())
    }

    @Test fun unregisteredDisabledAndRevokedKeysCannotSwitch() {
        open()
        key(fn.code)
        assertTrue(activity.keyboard.dubeolsik)
        register()
        val pending = down(fn.code)
        store.setEnabled(app, false)
        up(pending)
        key(fn.code)
        assertTrue(activity.keyboard.dubeolsik)
    }

    @Test fun fnRequiresTheRegisteredDeviceAndAnUnmodifiedSingleTap() {
        register()
        open()
        up(down(fn.code, device = 6))
        key(fn.code, shift)
        up(down(fn.code), 300)
        up(down(fn.code), canceled = true)
        val overlapped = down(fn.code)
        type("r")
        up(overlapped, 180)
        assertTrue(activity.keyboard.dubeolsik)
        val pending = down(fn.code)
        activity.onWindowFocusChanged(false)
        activity.onWindowFocusChanged(true)
        up(pending)
        assertTrue(activity.keyboard.dubeolsik)
        type("k")
        expect("ㄱㅏ")
    }

    @Test fun ctrlSpaceCyclesLocallyOnceAndHonorsDisabledSetting() {
        open()
        type("gks")
        val chord = down(space, ctrl)
        activity.dispatchKeyEvent(chord)
        activity.dispatchKeyEvent(KeyEvent.changeTimeRepeat(chord, chord.eventTime + 40, 1))
        up(chord)
        type("mail")
        expect("한mail")
        key(space, ctrl)
        type("rk")
        expect("한mail가")
        SettingsManager.setCtrlSpaceLayoutSwitchEnabled(app, false)
        key(space, ctrl)
        type("sk")
        expect("한mail가나")
        assertEquals(korean, imm.currentInputMethodSubtype)
    }

    @Test fun sameIdUserLayoutDoesNotEnableBundledComposition() {
        val name = LayoutFileStore.DUBEOLSIK
        assertTrue(LayoutFileStore.saveLayout(app, name, mapOf(
            r to LayoutMapping("ㄱ", "ㄲ"), KeyEvent.KEYCODE_K to LayoutMapping("ㅏ", "ㅏ")
        )))
        try {
            open()
            assertFalse(activity.keyboard.dubeolsik)
            type("rk")
            expect("ㄱㅏ")
        } finally {
            LayoutFileStore.deleteLayout(app, name)
        }
    }

    @Test fun hiddenStylesAndConflictingModifiersCannotChangeTheActiveMap() {
        register()
        SettingsManager.hideSystemInputStyle(app, "en_US", "qwerty")
        open()
        key(space, ctrl)
        assertTrue(activity.keyboard.dubeolsik)
        key(fn.code)
        assertTrue(activity.keyboard.dubeolsik)
        SettingsManager.showSystemInputStyle(app, "en_US", "qwerty")
        key(space, ctrl or KeyEvent.META_ALT_ON)
        assertTrue(activity.keyboard.dubeolsik)
        key(space, ctrl)
        assertFalse(activity.keyboard.dubeolsik)
    }

    @Test fun layoutOffLeavesPlatformTextAndBothSwitchesAlone() {
        register()
        SettingsManager.setQuickLauncherRespectKeyboardLayout(app, false)
        open()
        key(fn.code)
        key(space, ctrl)
        assertTrue(activity.keyboard.layout.isEmpty())
        type("rk")
        expect("rk")
    }

    private fun customize(label: String, alias: String = "", favorite: Boolean = false, hidden: Boolean = false) {
        SettingsManager.setQuickLauncherCommandCustomization(app,
            SettingsManager.QuickLauncherCommandCustomization(
                commandId = label, customSearch = alias, favorite = favorite, hidden = hidden
            ))
    }

    @Test fun realTimeNameExactPrefixAndExistingTypoRanking() {
        open("카카오톡", "카카오", "카카오톡 도구")
        type("zkzkdh")
        results("카카오", "카카오톡", "카카오톡 도구")
        type("xhr")
        results("카카오톡", "카카오톡 도구", "카카오")
        all()
        paste("카카오독")
        assertTrue(activity.debugResults().any { it.label == "카카오톡" })
    }

    @Test fun aliasExactPrefixAndHiddenEntryUseSavedDataEvenWhenAliasDisplayIsOff() {
        customize("Planner", " 일정 ")
        customize("Calendar", "일정표")
        customize("Secret", "일정", favorite = true, hidden = true)
        SettingsManager.setQuickLauncherShowAliasFirst(app, false)
        open("Calendar", "Secret", "Planner")
        type("dlfwjd")
        expect("일정")
        results("Planner", "Calendar")
        assertEquals("일정", SettingsManager.getQuickLauncherCommandCustomizations(app)["Planner"]?.customSearch)
    }

    @Test fun englishNamesAliasFavoriteOrderingAndLimitAreUnchanged() {
        shadowOf(imm).setCurrentInputMethodSubtype(english)
        customize("Mailbox", favorite = true)
        customize("Notes", "Inbox")
        SettingsManager.setQuickLauncherLimitResults(app, true)
        open("Mail", "Mailbox", "Work Mail", "Notes", "Mailman")
        results("Mailbox")
        type("mail")
        results("Mail", "Mailbox", "Mailman")
        all()
        type("INBOX")
        results("Notes")
    }

    @Test fun jamoAliasAndUnpairedEnterUpCannotStartTheOnlyCommand() {
        customize("Notes", "ㄱ")
        SettingsManager.setQuickLauncherAutoStartSingle(app, true)
        open("Notes")
        type("r")
        results("Notes")
        activity.dispatchKeyEvent(hardwareEdge(enter, time + 50, time + 70, KeyEvent.ACTION_UP))
        assertTrue(launches.isEmpty())
        key(enter)
        assertEquals(listOf("Notes"), launches)
        activity.debugSetCommands(listOf(command("Notes")))
        key(enter)
        assertEquals(listOf("Notes"), launches)
    }

    @Test fun transientSingleMatchAndLateLoadsNeverStartDirectHangul() {
        SettingsManager.setQuickLauncherAutoStartSingle(app, true)
        open("가계부", "각도기")
        type("rk")
        results("가계부")
        type("r")
        results("각도기")
        assertTrue(launches.isEmpty())
        activity.debugSetCommands(listOf(command("각도기")))
        key(space)
        activity.debugSetCommands(listOf(command("각도기")))
        assertTrue(launches.isEmpty())
        key(enter)
        assertEquals(listOf("각도기"), launches)
    }

    @Test fun enterConfirmsOnlyOnceDespiteDuplicateDownRepeatReleaseAndReplayedPress() {
        SettingsManager.setQuickLauncherAutoStartSingle(app, true)
        open("한글", "한")
        type("gks")
        assertTrue(launches.isEmpty())
        val first = down(enter)
        assertEquals(listOf("한"), launches)
        activity.dispatchKeyEvent(first)
        activity.dispatchKeyEvent(KeyEvent.changeTimeRepeat(first, first.eventTime + 5, 1))
        up(first)
        up(first)
        activity.dispatchKeyEvent(first)
        up(first)
        assertEquals(listOf("한"), launches)
        key(enter)
        key(enter)
        assertEquals(listOf("한"), launches)
    }

    @Test fun enterLaunchesTheFinalSyllableOnDownInsteadOfThePreviousMatch() {
        SettingsManager.setQuickLauncherAutoStartSingle(app, true)
        open("가계부", "각도기", "각")
        type("rk")
        results("가계부")
        val finalKey = down(r)
        expect("각")
        results("각", "각도기")
        assertTrue(launches.isEmpty())
        val press = down(enter)
        assertEquals(listOf("각"), launches)
        assertTrue(activity.debugIsClosing())
        up(finalKey)
        up(press)
        assertEquals(listOf("각"), launches)
    }

    @Test fun enterRanksTheCurrentCommandsEvenIfTheDisplayedMatchesAreStale() {
        open()
        val commands = mutableListOf(command("한글"))
        activity.debugSetCommands(commands)
        type("gks")
        results("한글")
        // Simulate a changed source before the next result refresh.
        commands.add(command("한"))
        key(enter)
        assertEquals(listOf("한"), launches)
    }

    @Test fun enterWithNoFinalMatchCommitsWithoutLaunchingTheEarlierResult() {
        SettingsManager.setQuickLauncherAutoStartSingle(app, true)
        open("가계부")
        type("rk")
        results("가계부")
        type("r")
        results()
        key(enter)
        expect("각")
        assertFalse(activity.debugIsClosing())
        key(del)
        expect("")
        assertTrue(launches.isEmpty())
    }

    @Test fun lateMatchAfterEnterRequiresANewPressEvenAfterRepeatAndReplay() {
        SettingsManager.setQuickLauncherAutoStartSingle(app, true)
        open()
        type("gks")
        val press = down(enter)
        activity.debugSetCommands(listOf(command("한")))
        results("한")
        activity.dispatchKeyEvent(press)
        activity.dispatchKeyEvent(KeyEvent.changeTimeRepeat(press, press.eventTime + 900, 1))
        shadowOf(Looper.getMainLooper()).idleFor(1800, TimeUnit.MILLISECONDS)
        up(press, 1800)
        up(press, 1800)
        activity.dispatchKeyEvent(press)
        up(press, 1800)
        assertTrue(launches.isEmpty())
        up(down(enter, gap = 2000))
        assertEquals(listOf("한"), launches)
    }

    @Test fun heldEnterDoesNotRetryAFailedCommandOrLaunchAReplacement() {
        SettingsManager.setQuickLauncherAutoStartSingle(app, true)
        open("한")
        activity.executeCommand = {
            launches.add(it.id)
            false
        }
        type("gks")
        val press = down(enter)
        assertEquals(listOf("한"), launches)
        assertFalse(activity.debugIsClosing())
        activity.debugSetCommands(listOf(command("한글")))
        activity.dispatchKeyEvent(KeyEvent.changeTimeRepeat(press, press.eventTime + 600, 1))
        up(press, 800)
        activity.dispatchKeyEvent(press)
        up(press, 800)
        assertEquals(listOf("한"), launches)
        key(del)
        expect("")
    }

    @Test fun unfocusedEnterCannotLaunchOnFocusReturnOrResultRefresh() {
        SettingsManager.setQuickLauncherAutoStartSingle(app, true)
        open("한글")
        type("gks")
        activity.onWindowFocusChanged(false)
        val press = down(enter)
        activity.onWindowFocusChanged(true)
        activity.debugSetCommands(listOf(command("한")))
        up(press)
        activity.dispatchKeyEvent(press)
        up(press)
        assertTrue(launches.isEmpty())
        key(enter)
        assertEquals(listOf("한"), launches)
    }

    @Test fun touchExecutesOnlyTheChosenVisibleCommandOnceWhileComposing() {
        SettingsManager.setQuickLauncherAutoStartSingle(app, true)
        open("메모", "메모장")
        type("apah")
        activity.selectCommand(command("사라짐"))
        assertTrue(launches.isEmpty())
        activity.selectCommand(command("메모장"))
        activity.selectCommand(command("메모장"))
        assertEquals(listOf("메모장"), launches)
    }

    @Test fun normalAutoStartResumesAfterFullReplacementWithEnglish() {
        SettingsManager.setQuickLauncherAutoStartSingle(app, true)
        open("가", "Mail")
        type("rk")
        key(space, ctrl)
        type("m")
        expect("가m")
        assertTrue(launches.isEmpty())
        all()
        type("m")
        assertEquals(listOf("Mail"), launches)
    }

    @Test fun lostFocusAndDismissalBlockLateResultsAndQueuedPresses() {
        SettingsManager.setQuickLauncherAutoStartSingle(app, true)
        open()
        type("rk")
        activity.onWindowFocusChanged(false)
        activity.debugSetCommands(listOf(command("가")))
        activity.onWindowFocusChanged(true)
        val back = down(KeyEvent.KEYCODE_BACK)
        activity.debugSetCommands(listOf(command("가")))
        up(back)
        key(enter)
        assertTrue(activity.debugIsClosing())
        assertTrue(launches.isEmpty())
    }

    @Test fun symTogglePreservesAssignedKeyAndSessionStateDoesNotSurviveReopen() {
        register()
        SettingsManager.setQuickLauncherShortcut(app, space)
        open()
        type("rk")
        key(fn.code)
        key(space, KeyEvent.META_SYM_ON)
        assertTrue(activity.isFinishing)
        controller!!.pause().stop().destroy()
        open()
        expect("")
        assertTrue(activity.keyboard.dubeolsik)
        assertEquals(space, SettingsManager.getQuickLauncherShortcutKey(app))
        assertTrue(launches.isEmpty())
    }

    @Test fun altMappingAndEscapeRetainExistingBehavior() {
        shadowOf(imm).setCurrentInputMethodSubtype(english)
        open("Mail")
        key(KeyEvent.KEYCODE_A, KeyEvent.META_ALT_ON)
        expect("a")
        key(KeyEvent.KEYCODE_ESCAPE)
        assertTrue(activity.isFinishing)
        assertTrue(launches.isEmpty())
    }

    @Test fun searchDoesNotPersistItsLanguageOrAlterBackupEligibility() {
        register()
        customize("Notes", "메모", favorite = true)
        val before = store.read(app)
        val aliases = SettingsManager.getQuickLauncherCommandCustomizations(app)
        open("Notes")
        type("apah")
        key(fn.code)
        key(KeyEvent.KEYCODE_ESCAPE)
        assertEquals(before, store.read(app))
        assertEquals(aliases, SettingsManager.getQuickLauncherCommandCustomizations(app))
        for (key in listOf(SettingsManager.KEY_HANGUL_DOUBLE_TAP, SettingsManager.KEY_HANGUL_DOUBLE_TAP_INTERVAL,
            SettingsManager.KEY_LANGUAGE_SWITCH_PAIR, "quick_launcher_command_customizations", "launcher_shortcuts")) {
            assertTrue(key, BackupPreferenceContract.isExportable("plektra_prefs", key))
        }
        for (key in listOf(SettingsManager.KEY_LANGUAGE_SWITCH_REGISTRATION, SettingsManager.KEY_LANGUAGE_SWITCH_ENABLED)) {
            assertFalse(key, BackupPreferenceContract.isExportable("plektra_prefs", key))
        }
    }

    @Test fun translatedNamesDoNotEnterTheIndexOrChangeTiesAliasAndEnterTarget() {
        val fixed = PlektraCommandSource().getCommands(app).single { it.id == PlektraCommandSource.COMMAND_TOGGLE_SOFTWARE_KEYBOARD_MODE }
        val other = command("Toggle Keyboard More")
        SettingsManager.setAppLanguageTag(app, "ko")
        SettingsManager.setQuickLauncherAutoStartSingle(app, false)
        customize(fixed.id, alias = "별칭")
        val saved = SettingsManager.getQuickLauncherCommandCustomizations(app)
        open()
        activity.debugSetCommands(listOf(other, fixed))
        assertEquals("키보드 모드 전환", fixed.displayTitle(activity))
        assertEquals("화면 키보드와 물리 키보드 간 전환", fixed.displaySubtitle(activity))

        // Robolectric gives the localized activity its own clipboard.
        fun pasteAndExpect(text: String) {
            activity.getSystemService(ClipboardManager::class.java)
                .setPrimaryClip(ClipData.newPlainText("test", text))
            key(KeyEvent.KEYCODE_V, ctrl)
            expect(text)
        }

        pasteAndExpect("키보드 모드 전환")
        results()
        all()
        pasteAndExpect("별칭")
        results(fixed.id)
        all()
        pasteAndExpect("toggle keyboard")
        results(fixed.id, other.id)
        assertEquals("Toggle Keyboard Mode", activity.debugResults().first().label)
        assertEquals(saved, SettingsManager.getQuickLauncherCommandCustomizations(app))
        key(enter)
        assertEquals(listOf(fixed.id), launches)
    }

    @Test fun navTitlesAreBoundToSourceAndIdAndNeverRewriteSavedLabels() {
        val ko = rocks.pkb.plektra.AppLocaleManager.wrapContext(app, "ko")
        val en = rocks.pkb.plektra.AppLocaleManager.wrapContext(app, "en")
        val nav = NavCommandSource().getCommands(app)
        assertEquals(29, nav.size)
        assertTrue(nav.all { it.defaultSurfaces == setOf(CommandSurface.NavMode) })
        val item = nav.single { it.id == "nav.action.select_all" }
        assertEquals("전체 선택", item.displayTitle(ko))
        assertEquals("Select all", item.displayTitle(en))
        val de = rocks.pkb.plektra.AppLocaleManager.wrapContext(app, "de")
        assertEquals("Select all", item.displayTitle(de))
        assertEquals("Select all", item.label)
        assertEquals(CommandLaunchSpec.NavAction("action", "select_all"), item.launch)
        val saved = SettingsManager.LauncherShortcut(
            type = SettingsManager.LauncherShortcut.TYPE_COMMAND, commandId = item.id,
            commandSource = item.source.storageValue, commandTitle = "Old title", commandLaunch = item.launch
        )
        assertEquals("전체 선택", saved.displayTitle(ko))
        assertEquals("Old title", saved.displayTitle(en))
        assertEquals("Old title", saved.copy(commandSource = null).displayTitle(ko))
        assertEquals("Old title", saved.copy(commandId = "unknown").displayTitle(ko))
        assertEquals("Old title", saved.copy(commandSource = CommandSourceId.Apps.storageValue).displayTitle(ko))
        assertEquals(item.launch, saved.commandLaunch)
        assertEquals("Old title", saved.commandTitle)
        val external = command("App title").copy(id = item.id)
        assertEquals("App title", external.displayTitle(ko))
        val plektra = PlektraCommandSource().getCommands(app)
        val toggle = plektra.single { CommandSurface.QuickLauncher in it.defaultSurfaces }
        assertEquals(PlektraCommandSource.COMMAND_TOGGLE_SOFTWARE_KEYBOARD_MODE, toggle.id)
        SettingsManager.setLauncherCommand(app, r, toggle.id, toggle.source.storageValue,
            toggle.kind.name, toggle.label, toggle.subtitle, toggle.launch)
        val assigned = requireNotNull(SettingsManager.getLauncherShortcut(app, r))
        assertEquals("키보드 모드 전환", assigned.displayTitle(ko))
        assertEquals(toggle.label, assigned.displayTitle(en))
        val reloaded = requireNotNull(SettingsManager.getLauncherShortcut(app, r))
        assertEquals(toggle.id, reloaded.commandId)
        assertEquals(toggle.source.storageValue, reloaded.commandSource)
        assertEquals(toggle.label, reloaded.commandTitle)
        assertEquals(toggle.subtitle, reloaded.commandSubtitle)
        assertEquals(toggle.launch, reloaded.commandLaunch)
        val restored = saved.copy(commandSource = CommandSourceId.Plektra.storageValue,
            commandId = PlektraCommandSource.COMMAND_QUICK_LAUNCHER, commandTitle = "Plektra QuickLauncher")
        for (locale in listOf(ko, en, de)) {
            assertEquals("Chagul 챠글 QuickLauncher", restored.displayTitle(locale))
            assertEquals("Plektra QuickLauncher", restored.commandTitle)
        }
        assertEquals("Chagul 챠글 QuickLauncher", plektra.single { it.id == PlektraCommandSource.COMMAND_QUICK_LAUNCHER }.displayTitle(ko))
    }
}

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class QuickLauncherEditorIsolationTest : HangulInputFixture() {
    @Test fun openingSettlesOriginalSpanAndSearchNeverWritesThroughTheOriginalConnection() {
        type("gks")
        editor.expect("한", "한")
        val original = service.currentInputConnection
        val launcher = Robolectric.buildActivity(QuickLauncherActivity::class.java)
        launcher.get().apply {
            commandSource = { emptyList() }
            executeCommand = { error("No command expected") }
        }
        launcher.setup().windowFocusChanged(true)
        val activity = launcher.get()
        editor.expect("한")
        assertEquals("", activity.debugQueryText())
        for (code in listOf(KeyEvent.KEYCODE_R, KeyEvent.KEYCODE_K)) {
            time += 150
            activity.onKeyDown(code, hardwareEdge(code, time))
            activity.onKeyUp(code, hardwareEdge(code, time, time + 20, KeyEvent.ACTION_UP))
        }
        assertEquals("가", activity.debugQueryText())
        activity.finish()
        launcher.pause().stop().destroy()
        assertSame(original, service.currentInputConnection)
        editor.expect("한")
        type("sk")
        editor.expect("한나", "나")
    }

    @Test fun visibleErrorFollowsDisplayLanguageWhileInternalReasonStaysEnglish() {
        for (tag in listOf("ko", "en")) {
            val context = rocks.pkb.plektra.AppLocaleManager.wrapContext(app, tag)
            val result = CommandExecutor(context).execute(CommandLaunchSpec.InternalAction("unknown-test-action"))
            assertEquals(CommandExecutionResult.Failed("Unknown action"), result)
            assertEquals(if (tag == "ko") "알 수 없는 동작입니다." else "Unknown action",
                org.robolectric.shadows.ShadowToast.getTextOfLatestToast())
        }
    }
}
