package rocks.pkb.plektra.inputmethod

import android.Manifest
import android.content.Intent
import android.content.pm.ResolveInfo
import android.content.pm.ServiceInfo
import android.os.Bundle
import android.os.Looper
import android.speech.RecognitionService
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.text.InputType
import android.view.KeyEvent
import android.view.inputmethod.EditorInfo
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowLog
import org.robolectric.shadows.ShadowSpeechRecognizer
import rocks.pkb.plektra.SettingsManager
import rocks.pkb.plektra.inputmethod.speech.SpeechProvider
import rocks.pkb.plektra.inputmethod.speech.SpeechSettings

/** Only Robolectric's recognizer sees these synthetic bundles. No microphone or network. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class HangulSpeechInputTest : HangulInputFixture() {
    init {
        if (android.os.Build.VERSION.SDK_INT < 33) {
            // Robolectric does not automatically grant the merged AndroidX signature permission.
            shadowOf(app).grantPermissions("${app.packageName}.DYNAMIC_RECEIVER_NOT_EXPORTED_PERMISSION")
        }
    }

    private val bar get() = field("candidatesBarController").get(service) as CandidatesBarController

    @Before
    fun useSystemRecognizer() {
        shadowOf(app).grantPermissions(Manifest.permission.RECORD_AUDIO)
        val fake = ResolveInfo().apply {
            serviceInfo = ServiceInfo().apply {
                applicationInfo = app.applicationInfo
                packageName = app.packageName
                name = "MockRecognitionService"
            }
        }
        shadowOf(app.packageManager).addResolveInfoForIntent(Intent(RecognitionService.SERVICE_INTERFACE), fake)
        assertEquals(SpeechProvider.SYSTEM, SpeechSettings.provider(app))
        val consent = rocks.pkb.plektra.inputmethod.speech.SpeechConsent
        consent.confirm(app, consent.current(app))
    }

    @Test
    fun deniedMicrophoneAndUnconfirmedProviderNeverOpenRecognizer() {
        val consent = rocks.pkb.plektra.inputmethod.speech.SpeechConsent
        consent.clear(app)
        bar.onSpeechRecognitionRequested!!.invoke()
        assertNull(ShadowSpeechRecognizer.getLatestSpeechRecognizer())
        assertNull(field("pendingSpeechRecognition").get(service))
        consent.confirm(app, consent.current(app))
        shadowOf(app).denyPermissions(Manifest.permission.RECORD_AUDIO)
        bar.onSpeechRecognitionRequested!!.invoke()
        app.sendBroadcast(android.content.Intent(PermissionRequestActivity.ACTION_PERMISSION_DENIED).setPackage(app.packageName))
        shadowOf(Looper.getMainLooper()).idle()
        assertNull(field("pendingSpeechRecognition").get(service))
        assertNull(ShadowSpeechRecognizer.getLatestSpeechRecognizer())
    }

    private fun results(text: String) = Bundle().apply {
        putStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION, arrayListOf(text))
    }

    private fun begin(language: String? = "ko-KR"): ShadowSpeechRecognizer {
        bar.onSpeechRecognitionRequested!!.invoke()
        shadowOf(Looper.getMainLooper()).idle()
        val recognizer = shadowOf(requireNotNull(ShadowSpeechRecognizer.getLatestSpeechRecognizer()))
        val intent = requireNotNull(recognizer.lastRecognizerIntent)
        assertEquals(language != null, intent.hasExtra(RecognizerIntent.EXTRA_LANGUAGE))
        assertEquals(language, intent.getStringExtra(RecognizerIntent.EXTRA_LANGUAGE))
        assertTrue(intent.getBooleanExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, false))
        recognizer.triggerOnReadyForSpeech(Bundle())
        return recognizer
    }

    @Test
    fun recognitionAndDeletionOfItsTrailingSpaceNeverOwnASnippet() {
        SettingsManager.setPrefixlessEnabled(app, true)
        assertTrue(SettingsManager.editSnippet(app, emptyMap(), null, "확인", "unexpected", true))
        val speech = begin()
        speech.triggerOnPartialResults(results("확인"))
        speech.triggerOnEndOfSpeech()
        speech.triggerOnResults(results("확인"))
        editor.expect("확인 ")
        press(KeyEvent.KEYCODE_DEL)
        press(KeyEvent.KEYCODE_SPACE)
        editor.expect("확인 ")
    }

    @Test
    fun doubleTapCannotSpanRecognitionStartAndNoMatch() {
        SettingsManager.setHangulDoubleTapEnabled(app, true)
        fun tap() {
            time += 100
            val key = KeyEvent.KEYCODE_R
            service.onKeyDown(key, hardwareEdge(key, time))
            service.onKeyUp(key, hardwareEdge(key, time, time + 20, KeyEvent.ACTION_UP))
        }
        tap()
        val speech = begin()
        editor.expect("ㄱ")
        speech.triggerOnError(SpeechRecognizer.ERROR_NO_MATCH)
        shadowOf(Looper.getMainLooper()).idle()
        tap()
        editor.expect("ㄱㄱ", "ㄱ")
        tap()
        editor.expect("ㄱㄲ", "ㄲ")
    }

    @Test
    fun partialAndFinalReplaceOnlySpeechAndBothKeyboardsResumeWithFreshHistory() {
        SettingsManager.setSoftwareKeyboardMode(app, SettingsManager.SoftwareKeyboardMode.FORCE_VIRTUAL)
        start()
        service.setInputView(service.onCreateInputView())
        service.onWindowShown()
        val screen = bar.letterView()
        type("rks")
        screen.touchKey("k")
        editor.expect("가나", "나")
        val speech = begin()
        editor.expect("가나")
        val firstLog = ShadowLog.getLogs().size
        speech.triggerOnPartialResults(results("모의중간"))
        editor.expect("가나 모의중간", " 모의중간")
        speech.triggerOnPartialResults(results("모의수정"))
        editor.expect("가나 모의수정", " 모의수정")
        speech.triggerOnEndOfSpeech()
        speech.triggerOnResults(results("모의최종"))
        speech.triggerOnPartialResults(results("낡은결과"))
        speech.triggerOnResults(results("중복결과"))
        editor.expect("가나 모의최종 ")
        assertFalse(field("isSpeechRecognitionActive").getBoolean(service))
        screen.touchKey("r")
        type("k")
        editor.expect("가나 모의최종 가", "가")
        screen.touchKey("backspace")
        press(KeyEvent.KEYCODE_DEL)
        editor.expect("가나 모의최종 ")
        assertFalse(ShadowLog.getLogs().drop(firstLog).any { it.msg.orEmpty().contains("모의") })
    }

    @Test
    fun trackpadWordDeletionFinishesSpeechAndRejectsLateResults() {
        SettingsManager.setSwipeToDelete(app, true)
        SettingsManager.setSwipeToDeleteProvider(app, SettingsManager.SWIPE_TO_DELETE_PROVIDER_TITAN2_KEYCODE)
        type("rk")
        val speech = begin()
        speech.triggerOnPartialResults(results("임시"))
        editor.expect("가 임시", " 임시")
        press(322)
        editor.expect("가 ")
        speech.triggerOnResults(results("늦음"))
        type("sk")
        editor.expect("가 나", "나")
    }

    @Test
    fun repeatedSpeechChordDoesNotRearmCtrlOrAltForTheNextSyllable() {
        SettingsManager.setAltCtrlSpeechShortcutEnabled(app, true)
        type("rk")
        press(KeyEvent.KEYCODE_CTRL_LEFT) {
            press(KeyEvent.KEYCODE_ALT_LEFT, KeyEvent.META_CTRL_ON) {
                shadowOf(Looper.getMainLooper()).idle()
                val repeat = KeyEvent(time, time + 10, KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_ALT_LEFT,
                    1, KeyEvent.META_CTRL_ON)
                assertTrue(service.onKeyDown(repeat.keyCode, repeat))
            }
        }
        editor.expect("가")
        val speech = shadowOf(requireNotNull(ShadowSpeechRecognizer.getLatestSpeechRecognizer()))
        speech.triggerOnReadyForSpeech(Bundle())
        speech.triggerOnPartialResults(results("임시"))
        editor.expect("가 임시", " 임시")
        type("sk")
        speech.triggerOnResults(results("지연"))
        editor.expect("가 임시나", "나")
    }

    @Test
    fun keyboardInterruptsThePreviewBeforeAQueuedResultCanOverwriteNewHangul() {
        type("rk")
        val speech = begin()
        speech.triggerOnPartialResults(results("임시"))
        type("sk")
        speech.triggerOnResults(results("늦음"))
        speech.triggerOnPartialResults(results("지연"))
        editor.expect("가 임시나", "나")
        press(KeyEvent.KEYCODE_DEL)
        editor.expect("가 임시ㄴ", "ㄴ")
    }

    @Test
    fun languageChangeRejectsOldResultsEvenAfterSwitchingBack() {
        type("rk")
        val korean = begin()
        switchTo(englishQwerty())
        val english = begin("en-US")
        korean.triggerOnPartialResults(results("무시"))
        korean.triggerOnResults(results("무시"))
        english.triggerOnResults(results("hello"))
        editor.expect("가 hello ")
        switchTo(style("ko_KR", layout))
        type("sk")
        korean.triggerOnResults(results("지연"))
        editor.expect("가 hello 나", "나")
    }

    @Test
    fun restartReusedEditorNewEditorAndUnbindAllInvalidateResults() {
        type("rksk")
        val first = begin()
        start(editor, restarting = true)
        first.triggerOnResults(results("지연"))
        press(KeyEvent.KEYCODE_DEL)
        editor.expect("가")
        val second = begin()
        val previous = editor
        start(HangulTestEditor("새"), restarting = true)
        second.triggerOnPartialResults(results("무시"))
        second.triggerOnResults(results("무시"))
        previous.expect("가")
        editor.expect("새")
        val last = begin()
        service.onUnbindInput()
        last.triggerOnResults(results("지연"))
        editor.expect("새")
    }

    @Test
    fun restartedConnectionCannotReplaceThePreviewWithNewJamo() {
        type("rk")
        val old = begin()
        old.triggerOnPartialResults(results("임시"))
        val replacement = BatchedHangulConnection(editor)
        start(editor, restarting = true, connection = replacement)
        editor.expect("가 임시")
        type("sk")
        old.triggerOnResults(results("무시"))
        editor.expect("가 임시나", "나")
        assertEquals(0, replacement.readsWithPendingEdits)
    }

    @Test
    fun englishCapitalizationAndSpacingUseTheCaretBeforeTheFirstPartial() {
        SettingsManager.setAutoCapitalizeFirstLetter(app, true)
        SettingsManager.setAutoCapitalizeAfterPeriod(app, true)
        switchTo(englishQwerty())
        start()
        val speech = begin("en-US")
        speech.triggerOnPartialResults(results("hello"))
        editor.expect("Hello", "Hello")
        speech.triggerOnPartialResults(results("hello there"))
        speech.triggerOnResults(results("hello there. welcome"))
        editor.expect("Hello there. Welcome ")
    }

    @Test
    fun noMatchKeepsThePreviousWordCommittedAndRejectsAnyLateFinal() {
        type("gksrmf")
        val speech = begin()
        speech.triggerOnError(SpeechRecognizer.ERROR_NO_MATCH)
        shadowOf(Looper.getMainLooper()).idle()
        press(KeyEvent.KEYCODE_DEL)
        speech.triggerOnResults(results("지연"))
        editor.expect("한")
        assertEquals(1, editor.ordinaryDeletes)
    }

    @Test
    fun passwordFieldsNeverRequestRecordingAndPrivateEditorsDoNotLearn() {
        for (type in listOf(InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD,
            InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_WEB_PASSWORD,
            InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD,
            InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_VARIATION_PASSWORD)) {
            start(type = type)
            bar.onSpeechRecognitionRequested!!.invoke()
            assertNull(ShadowSpeechRecognizer.getLatestSpeechRecognizer())
            assertNull(field("pendingSpeechRecognition").get(service))
        }
        start(action = EditorInfo.IME_ACTION_NONE or EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING)
        val speech = begin()
        speech.triggerOnResults(results("비공개"))
        editor.expect("비공개 ")
        val state = field("inputContextState").get(service) as rocks.pkb.plektra.core.InputContextState
        assertTrue(state.shouldDisablePersonalizedLearning)
    }

    @Test
    @Config(sdk = [29, 30, 31, 32, 33, 34])
    fun internalBroadcastRequiresRealGrantAndRefreshesSubtypes() {
        fun send(action: String) {
            app.sendBroadcast(Intent(action).setPackage(app.packageName))
            shadowOf(Looper.getMainLooper()).idle()
        }
        shadowOf(app).denyPermissions(Manifest.permission.RECORD_AUDIO)
        bar.onSpeechRecognitionRequested!!.invoke()
        assertTrue(field("pendingSpeechRecognition").get(service) === editor)
        send(PermissionRequestActivity.ACTION_PERMISSION_GRANTED)
        assertNull(ShadowSpeechRecognizer.getLatestSpeechRecognizer())
        assertNull(field("pendingSpeechRecognition").get(service))

        bar.onSpeechRecognitionRequested!!.invoke()
        assertTrue(field("pendingSpeechRecognition").get(service) === editor)
        shadowOf(app).grantPermissions(Manifest.permission.RECORD_AUDIO)
        send(PermissionRequestActivity.ACTION_PERMISSION_GRANTED)
        val recognizer = requireNotNull(ShadowSpeechRecognizer.getLatestSpeechRecognizer())
        send(PermissionRequestActivity.ACTION_PERMISSION_GRANTED)
        assertTrue(recognizer === ShadowSpeechRecognizer.getLatestSpeechRecognizer())
        ShadowLog.clear()
        send(rocks.pkb.plektra.AppBroadcastActions.ADDITIONAL_SUBTYPES_UPDATED)
        assertEquals(1, ShadowLog.getLogs().count { it.msg == "Additional subtypes updated, refreshing..." })
    }

    @Test
    fun permissionGrantCannotStartRecordingInAnotherField() {
        shadowOf(app).denyPermissions(Manifest.permission.RECORD_AUDIO)
        type("rk")
        bar.onSpeechRecognitionRequested!!.invoke()
        editor.expect("가")
        assertNull(ShadowSpeechRecognizer.getLatestSpeechRecognizer())
        assertTrue(field("pendingSpeechRecognition").get(service) === editor)
        start()
        shadowOf(app).grantPermissions(Manifest.permission.RECORD_AUDIO)
        val receiver = field("permissionResultReceiver").get(service) as android.content.BroadcastReceiver
        receiver.onReceive(app, Intent(PermissionRequestActivity.ACTION_PERMISSION_GRANTED))
        assertNull(ShadowSpeechRecognizer.getLatestSpeechRecognizer())
        assertNull(field("pendingSpeechRecognition").get(service))
    }

    @Test
    @Config(sdk = [33], qualifiers = "fr-rCA")
    fun liveSystemIntentKeepsItalianAndFallsBackOnlyAfterBothCandidatesAreUnavailable() {
        checkRequests("fr-CA", "ko_KR" to "ko-KR", "en_US" to "en-US", "it_IT" to "it-IT",
            "fr_CA" to null, "ko_KR" to "ko-KR", "" to null)
    }

    @Test
    @Config(sdk = [33], qualifiers = "ko-rKR")
    fun koreanDeviceIsUsedAfterRejectedOrEmptyInputLanguage() {
        checkRequests("ko-KR", "fr_CA" to "ko-KR", "" to "ko-KR")
    }

    @Test
    @Config(sdk = [33], qualifiers = "en-rUS")
    fun englishDeviceIsUsedAfterRejectedOrEmptyInputLanguage() {
        checkRequests("en-US", "fr_CA" to "en-US", "" to "en-US")
    }

    @Test
    @Config(sdk = [33], qualifiers = "it-rIT")
    fun italianDeviceIsAValidCandidateAndDoesNotOverrideEnglish() {
        checkRequests("it-IT", "fr_CA" to "it-IT", "" to "it-IT", "en_US" to "en-US")
    }

    private fun checkRequests(device: String, vararg cases: Pair<String, String?>) {
        val imm = app.getSystemService(android.view.inputmethod.InputMethodManager::class.java)
        assertEquals(device, service.resources.configuration.locales[0].toLanguageTag())
        var previous: ShadowSpeechRecognizer? = null
        for ((source, expected) in cases) {
            shadowOf(imm).setCurrentInputMethodSubtype(
                android.view.inputmethod.InputMethodSubtype.InputMethodSubtypeBuilder()
                    .setSubtypeLocale(source).setSubtypeMode("keyboard").build()
            )
            val speech = begin(expected)
            val intent = requireNotNull(speech.lastRecognizerIntent)
            assertEquals(RecognizerIntent.ACTION_RECOGNIZE_SPEECH, intent.action)
            assertEquals(RecognizerIntent.LANGUAGE_MODEL_FREE_FORM,
                intent.getStringExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL))
            assertEquals(service.packageName, intent.getStringExtra(RecognizerIntent.EXTRA_CALLING_PACKAGE))
            assertEquals(5, intent.getIntExtra(RecognizerIntent.EXTRA_MAX_RESULTS, -1))
            assertEquals(service.imeStrings.getString(rocks.pkb.plektra.R.string.speech_recognition_prompt),
                intent.getStringExtra(RecognizerIntent.EXTRA_PROMPT))
            val silence = SpeechSettings.silenceMs(service).takeIf { it > 0 } ?: 60_000L
            assertEquals(silence, intent.getLongExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_COMPLETE_SILENCE_LENGTH_MILLIS, -1L))
            assertEquals(silence, intent.getLongExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_POSSIBLY_COMPLETE_SILENCE_LENGTH_MILLIS, -1L))
            assertEquals(if (expected == null) 7 else 8, requireNotNull(intent.extras).size())
            previous?.triggerOnPartialResults(results("stale"))
            previous?.triggerOnResults(results("stale"))
            editor.expect("")
            speech.triggerOnError(SpeechRecognizer.ERROR_NO_MATCH)
            shadowOf(Looper.getMainLooper()).idle()
            previous = speech
        }
    }

    @Test
    fun oldCloudSelectionCannotStartAfterRecreationOrRepeatedHardwareChords() {
        val consent = rocks.pkb.plektra.inputmethod.speech.SpeechConsent
        val prefs = SettingsManager.getPreferences(app)
        SettingsManager.setAltCtrlSpeechShortcutEnabled(app, true)
        for (name in listOf("OPENROUTER", "OPENAI", "unknown")) {
            prefs.edit().putString("speech_provider", name).commit()
            val requested = consent.current(app)
            rocks.pkb.plektra.Privacy.local(app).edit().putString("voice_scope_v1", requested).commit()
            assertFalse(consent.confirmed(app, requested))
            service.onFinishInput()
            service.onUnbindInput()
            controller.destroy()
            createService()
            assertNull(ShadowSpeechRecognizer.getLatestSpeechRecognizer())
            assertNull(field("cloudSpeechController").get(service))
            repeat(2) {
                bar.onSpeechRecognitionRequested!!.invoke()
                press(KeyEvent.KEYCODE_CTRL_LEFT) {
                    press(KeyEvent.KEYCODE_ALT_LEFT, KeyEvent.META_CTRL_ON) {}
                }
            }
            shadowOf(Looper.getMainLooper()).idle()
            assertNull(ShadowSpeechRecognizer.getLatestSpeechRecognizer())
            assertNull(field("pendingSpeechRecognition").get(service))
            assertNull(field("speechConnection").get(service))
            assertNull(field("cloudSpeechController").get(service))
            assertEquals(name, prefs.getString("speech_provider", null))
            assertEquals(requested, rocks.pkb.plektra.Privacy.local(app).getString("voice_scope_v1", null))
            editor.expect("")
        }
    }

    @Test
    fun missingFutoNeverFallsThroughToTheSystemRecognizer() {
        SpeechSettings.setProvider(app, SpeechProvider.FUTO)
        val consent = rocks.pkb.plektra.inputmethod.speech.SpeechConsent
        consent.confirm(app, consent.current(app))
        assertTrue(consent.confirmed(app, consent.current(app)))
        bar.onSpeechRecognitionRequested!!.invoke()
        shadowOf(Looper.getMainLooper()).idle()
        assertNull(ShadowSpeechRecognizer.getLatestSpeechRecognizer())
        assertNull(field("pendingSpeechRecognition").get(service))
        assertNull(field("cloudSpeechController").get(service))
        assertEquals(SpeechProvider.FUTO, SpeechSettings.selection(app))
    }

    @Test
    fun lockWithdrawalAndMicrophoneRevocationRejectLateResults() {
        val consent = rocks.pkb.plektra.inputmethod.speech.SpeechConsent
        val keyguard = shadowOf(app.getSystemService(android.app.KeyguardManager::class.java))
        keyguard.setKeyguardLocked(true)
        bar.onSpeechRecognitionRequested!!.invoke()
        assertNull(ShadowSpeechRecognizer.getLatestSpeechRecognizer())
        keyguard.setKeyguardLocked(false)
        val first = begin()
        consent.revoke(app)
        first.triggerOnResults(results("late"))
        assertFalse(consent.hasConfirmation(app))
        editor.expect("")
        consent.confirm(app, consent.current(app))
        val second = begin()
        shadowOf(app).denyPermissions(Manifest.permission.RECORD_AUDIO)
        second.triggerOnPartialResults(results("ignored"))
        second.triggerOnResults(results("late"))
        editor.expect("")
    }
}
