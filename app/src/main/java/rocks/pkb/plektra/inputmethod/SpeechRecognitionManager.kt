package rocks.pkb.plektra.inputmethod

import rocks.pkb.plektra.AppLocaleManager
import android.Manifest
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.util.Log
import android.view.inputmethod.InputConnection
import android.view.inputmethod.InputMethodManager
import android.widget.Toast
import androidx.core.content.ContextCompat
import rocks.pkb.plektra.R
import rocks.pkb.plektra.inputmethod.speech.SpeechConsent
import rocks.pkb.plektra.inputmethod.speech.SpeechProvider
import rocks.pkb.plektra.SettingsManager
import rocks.pkb.plektra.inputmethod.AutoCapitalizeHelper
import rocks.pkb.plektra.inputmethod.subtype.AdditionalSubtypeUtils.localeString
import java.util.Locale

/**
 * Manages speech recognition using SpeechRecognizer.
 * Handles initialization, recognition, and text insertion with real-time updates.
 */
class SpeechRecognitionManager(
    private val context: Context,
    private val inputConnectionProvider: () -> InputConnection?,
    private val onError: ((String) -> Unit)? = null,
    private val onRecognitionStateChanged: ((Boolean) -> Unit)? = null,
    private val shouldDisableAutoCapitalize: () -> Boolean = { false },
    private val onAudioLevelChanged: ((Float) -> Unit)? = null,
    private val onProcessing: (() -> Unit)? = null,
    private val onRecognizedText: ((String) -> Unit)? = null
) {
    companion object {
        private const val TAG = "SpeechRecognitionMgr"

        internal fun normalizeSubtypeLocaleToLanguageTag(subtypeLocale: String?): String? {
            val normalized = subtypeLocale
                ?.trim()
                ?.replace('_', '-')
                ?.takeIf { it.isNotEmpty() }
                ?: return null

            val locale = Locale.forLanguageTag(normalized)
            return if (locale.language.isNullOrEmpty()) null else locale.toLanguageTag()
        }

        private fun preferredLanguageTag(imeSubtypeLocale: String?, deviceLocale: Locale?): String? =
            normalizeSubtypeLocaleToLanguageTag(imeSubtypeLocale)?.takeUnless(AppLocaleManager::isFrench)
                ?: deviceLocale?.toLanguageTag()?.takeIf { it.isNotEmpty() && !AppLocaleManager.isFrench(it) }

        // The separate direct-transcription path still requires a non-null language.
        internal fun buildRecognitionLanguageTag(imeSubtypeLocale: String?, deviceLocale: Locale?): String =
            preferredLanguageTag(imeSubtypeLocale, deviceLocale) ?: "it-IT"
    }

    private val recordingDeadline = rocks.pkb.plektra.inputmethod.speech.SpeechRecordingDeadline { stopRecognition() }
    private var speechRecognizer: SpeechRecognizer? = null
    private var acceptingResults = false
    internal var isComposingPartialText: Boolean = false
        private set

    /**
     * Normalizes punctuation words (e.g., "punto" -> ".") in recognized text.
     */
    private fun normalizePunctuationWords(text: String): String {
        var normalized = text
        
        // Italian punctuation words to symbols
        val punctuationMap = mapOf(
            " punto " to ". ",
            " punto" to ".",
            "punto " to ". ",
            " virgola " to ", ",
            " virgola" to ",",
            "virgola " to ", ",
            " punto e virgola " to "; ",
            " punto e virgola" to ";",
            " punto e virgola" to "; ",
            " due punti " to ": ",
            " due punti" to ":",
            "due punti " to ": ",
            " punto interrogativo " to "? ",
            " punto interrogativo" to "?",
            " punto interrogativo" to "? ",
            " punto esclamativo " to "! ",
            " punto esclamativo" to "!",
            " punto esclamativo" to "! "
        )
        
        // Replace in order of length (longer first to avoid partial matches)
        val sortedEntries = punctuationMap.entries.sortedByDescending { it.key.length }
        for ((word, symbol) in sortedEntries) {
            normalized = normalized.replace(word, symbol, ignoreCase = true)
        }
        
        return normalized
    }

    // Keep only formatting decisions from the original caret. Later partials
    // move the caret, so reading it again would use the recognizer's own text.
    private var partialPrefix = ""
    private var capitalizePartial = false

    private fun capitalizeFirst(connection: InputConnection): Boolean =
        !shouldDisableAutoCapitalize() && SettingsManager.getAutoCapitalizeFirstLetter(context) &&
            AutoCapitalizeHelper.shouldAutoCapitalizeAtCursor(context, connection, false)

    private fun prefix(connection: InputConnection): String =
        if (connection.getTextBeforeCursor(1, 0)?.lastOrNull()?.isLetter() == true) " " else ""

    private fun capitalized(text: String, enabled: Boolean): String =
        if (enabled && text.firstOrNull()?.isLowerCase() == true) {
            text.replaceFirstChar { it.titlecase(Locale.getDefault()) }
        } else text

    private fun formatTextWithAutoCapitalization(text: String): String {
        if (text.isEmpty() || shouldDisableAutoCapitalize()) return text
        val connection = inputConnectionProvider() ?: return text
        val capitalize = if (isComposingPartialText) capitalizePartial else capitalizeFirst(connection)
        var formatted = capitalized(text, capitalize)

        // Capitalize after sentence-ending punctuation (., !, ?)
        if (SettingsManager.getAutoCapitalizeAfterPeriod(context)) {
            // Pattern: trova . ! o ? seguito da spazio e una lettera minuscola
            formatted = formatted.replace(Regex("([.!?]\\s+)([a-z])")) { matchResult ->
                matchResult.groupValues[1] + matchResult.groupValues[2].uppercase()
            }
        }
        
        return formatted
    }

    /**
     * Ensures SpeechRecognizer is initialized with a RecognitionListener.
     */
    private fun ensureSpeechRecognizer() {
        if (speechRecognizer == null) {
            if (!SpeechRecognizer.isRecognitionAvailable(context)) {
                Log.w(TAG, "Speech recognition is not available on this device")
                return
            }
            
            // Create SpeechRecognizer - let system find the best available service
            Log.d(TAG, "Creating SpeechRecognizer instance")
            speechRecognizer = SpeechRecognizer.createSpeechRecognizer(context)?.apply {
                setRecognitionListener(object : RecognitionListener {
                    override fun onReadyForSpeech(params: Bundle?) {
                        if (!acceptingResults) return
                        recordingDeadline.start(rocks.pkb.plektra.inputmethod.speech.SpeechSettings.maxDurationMs(context))
                        Log.d(TAG, "Speech recognition ready for speech")
                        // Notify that recognition is active (hint will be shown by the UI)
                        onRecognitionStateChanged?.invoke(true)
                    }

                    override fun onBeginningOfSpeech() {
                        Log.d(TAG, "Speech recognition: beginning of speech")
                    }

                    override fun onRmsChanged(rmsdB: Float) {
                        if (!acceptingResults) return
                        // Update UI feedback based on audio level
                        onAudioLevelChanged?.invoke(rmsdB)
                    }

                    override fun onBufferReceived(buffer: ByteArray?) {
                        // Optional
                    }

                    override fun onEndOfSpeech() {
                        if (!acceptingResults) return
                        recordingDeadline.cancel()
                        onProcessing?.invoke()
                        Log.d(TAG, "Speech recognition: end of speech detected")
                        // The system automatically detected silence after speech
                        // onResults() will be called next with the final recognition result
                    }

                    override fun onError(error: Int) {
                        if (!acceptingResults) return
                        acceptingResults = false
                        recordingDeadline.cancel()
                        // Clear partial text on error
                        if (isComposingPartialText) {
                            clearPartialText()
                        }
                        
                        onRecognitionStateChanged?.invoke(false)
                        val errorMessage = when (error) {
                            SpeechRecognizer.ERROR_AUDIO -> "ERROR_AUDIO - Audio recording error"
                            SpeechRecognizer.ERROR_CLIENT -> "ERROR_CLIENT - Other client side errors"
                            SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> "ERROR_INSUFFICIENT_PERMISSIONS - Insufficient permissions"
                            SpeechRecognizer.ERROR_NETWORK -> "ERROR_NETWORK - Network related errors"
                            SpeechRecognizer.ERROR_NETWORK_TIMEOUT -> "ERROR_NETWORK_TIMEOUT - Network operation timed out"
                            SpeechRecognizer.ERROR_NO_MATCH -> "ERROR_NO_MATCH - No recognition result matched"
                            SpeechRecognizer.ERROR_RECOGNIZER_BUSY -> "ERROR_RECOGNIZER_BUSY - RecognitionService busy"
                            SpeechRecognizer.ERROR_SERVER -> "ERROR_SERVER - Server sends error status"
                            SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> "ERROR_SPEECH_TIMEOUT - No speech input"
                            else -> "UNKNOWN_ERROR($error)"
                        }
                        Log.w(TAG, "Speech recognition error: $errorMessage")
                        
                        // Show user-friendly error message
                        val userMessage = when (error) {
                            SpeechRecognizer.ERROR_NO_MATCH -> context.imeStrings.getString(R.string.speech_recognition_error_no_match)
                            SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> context.imeStrings.getString(R.string.speech_recognition_error_timeout)
                            SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> context.imeStrings.getString(R.string.speech_recognition_error_permission)
                            SpeechRecognizer.ERROR_NETWORK -> context.imeStrings.getString(R.string.speech_recognition_error_network)
                            else -> context.imeStrings.getString(R.string.speech_recognition_error_generic)
                        }
                        if (error != SpeechRecognizer.ERROR_NO_MATCH && error != SpeechRecognizer.ERROR_SPEECH_TIMEOUT) {
                            Toast.makeText(context, userMessage, Toast.LENGTH_SHORT).show()
                        }
                        onError?.invoke(userMessage)
                    }

                    override fun onResults(results: Bundle) {
                        if (!acceptingResults) return
                        acceptingResults = false
                        recordingDeadline.cancel()
                        val text = results.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull()
                        if (text.isNullOrEmpty()) {
                            clearPartialText()
                        } else {
                            replacePartialWithFinalText(normalizePunctuationWords(text))
                        }
                        onRecognitionStateChanged?.invoke(false)
                    }

                    override fun onPartialResults(partialResults: Bundle?) {
                        if (!acceptingResults) return
                        val matches = partialResults?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                        val partialText = matches?.firstOrNull() ?: ""
                        
                        if (partialText.isNotEmpty()) {
                            // Insert/update partial text in real-time
                            updatePartialSpeechText(partialText)
                            onRecognizedText?.invoke(normalizePunctuationWords(partialText))
                        } else {
                            Log.d(TAG, "Speech recognition partial results: none")
                        }
                    }

                    override fun onEvent(eventType: Int, params: Bundle?) {
                        // Optional
                    }
                })
            }
            Log.d(TAG, "SpeechRecognizer initialized")
        }
    }

    // RecognitionListener already runs on the main thread. A second queued edit
    // could arrive after the IME handed the composing span back to the keyboard.
    private fun updatePartialSpeechText(text: String) {
        val connection = inputConnectionProvider() ?: return
        try {
            if (!isComposingPartialText) {
                partialPrefix = prefix(connection)
                capitalizePartial = capitalizeFirst(connection)
            }
            val formatted = capitalized(text, capitalizePartial)
            // Keep the caret after the preview, including when typing interrupts dictation.
            if (connection.setComposingText(partialPrefix + formatted, 1)) isComposingPartialText = true
        } catch (e: Exception) {
            Log.e(TAG, "Error updating partial text (${e.javaClass.simpleName})")
        }
    }

    private fun replacePartialWithFinalText(finalText: String) {
        val connection = inputConnectionProvider() ?: return
        try {
            val leading = if (isComposingPartialText) partialPrefix else prefix(connection)
            // commitText replaces a composing span and leaves the usual trailing space.
            val formatted = formatTextWithAutoCapitalization(finalText)
            if (connection.commitText(leading + formatted + " ", 1)) isComposingPartialText = false
        } catch (e: Exception) {
            Log.e(TAG, "Error replacing with final text (${e.javaClass.simpleName})")
        } finally {
            if (isComposingPartialText) clearPartialText()
        }
    }

    private fun clearPartialText() {
        if (!isComposingPartialText) return
        isComposingPartialText = false
        try {
            inputConnectionProvider()?.finishComposingText()
        } catch (e: Exception) {
            Log.e(TAG, "Error clearing partial text (${e.javaClass.simpleName})")
        }
    }

    /**
     * Starts voice input using SpeechRecognizer.
     */
    fun startRecognition() {
        // Check if RECORD_AUDIO permission is granted
        if (ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) 
            != android.content.pm.PackageManager.PERMISSION_GRANTED) {
            Log.e(TAG, "RECORD_AUDIO permission not granted")
            onError?.invoke(context.imeStrings.getString(R.string.speech_recognition_error_permission))
            return
        }
        
        fun ready() = SpeechConsent.canDelegate(context, SpeechProvider.SYSTEM) &&
            inputConnectionProvider() != null &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) ==
                android.content.pm.PackageManager.PERMISSION_GRANTED
        if (!ready()) return
        try {
            ensureSpeechRecognizer()
        } catch (_: RuntimeException) {
            onError?.invoke(context.imeStrings.getString(R.string.speech_recognition_error_not_available))
            return
        }

        if (speechRecognizer == null) {
            Log.e(TAG, "Cannot start speech recognition: SpeechRecognizer not available")
            onError?.invoke(context.imeStrings.getString(R.string.speech_recognition_error_not_available))
            return
        }
        
        try {
            val deviceLocale = context.resources.configuration.locales[0]
            val imeSubtypeLocale = context
                .getSystemService(InputMethodManager::class.java)
                ?.currentInputMethodSubtype
                ?.localeString()
            val languageTag = preferredLanguageTag(
                imeSubtypeLocale = imeSubtypeLocale,
                deviceLocale = deviceLocale
            )

            Log.d(
                TAG,
                "Speech locale source: subtype=$imeSubtypeLocale, device=${deviceLocale?.toLanguageTag()}, using=$languageTag"
            )
            
            val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                // A fresh request without this extra lets the system recognizer choose.
                languageTag?.let { putExtra(RecognizerIntent.EXTRA_LANGUAGE, it) }
                val silenceMs = rocks.pkb.plektra.inputmethod.speech.SpeechSettings.silenceMs(context).takeIf { it > 0 } ?: 60000L
                putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_COMPLETE_SILENCE_LENGTH_MILLIS, silenceMs)
                putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_POSSIBLY_COMPLETE_SILENCE_LENGTH_MILLIS, silenceMs)
                putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
                putExtra(RecognizerIntent.EXTRA_CALLING_PACKAGE, context.packageName)
                putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 5)
                putExtra(RecognizerIntent.EXTRA_PROMPT, context.imeStrings.getString(R.string.speech_recognition_prompt))
            }
            
            Log.d(TAG, "Starting speech recognition with language: $languageTag")
            if (!ready()) return
            acceptingResults = true
            speechRecognizer?.startListening(intent)
            Log.d(TAG, "Speech recognition started via SpeechRecognizer")
        } catch (e: SecurityException) {
            acceptingResults = false
            Log.e(TAG, "Security exception starting speech recognition - permission denied (${e.javaClass.simpleName})")
            onError?.invoke(context.imeStrings.getString(R.string.speech_recognition_error_permission))
        } catch (e: Exception) {
            acceptingResults = false
            Log.e(TAG, "Unable to start speech recognition (${e.javaClass.simpleName})")
            onError?.invoke(context.imeStrings.getString(R.string.speech_recognition_error_generic))
        }
    }

    /**
     * Stops voice input if active.
     */
    fun cancelRecognition() {
        acceptingResults = false
        recordingDeadline.cancel()
        speechRecognizer?.cancel()
        if (isComposingPartialText) {
            // The editor may have already removed the span or selected new text.
            // Finishing alone never replaces that selection with an empty string.
            clearPartialText()
        }
    }

    fun stopRecognition() {
        recordingDeadline.cancel()
        speechRecognizer?.stopListening()
        Log.d(TAG, "Speech recognition stopped")
    }

    /**
     * Destroys the SpeechRecognizer instance.
     */
    fun destroy() {
        acceptingResults = false
        recordingDeadline.cancel()
        speechRecognizer?.destroy()
        speechRecognizer = null
        // Clear any partial text
        if (isComposingPartialText) {
            clearPartialText()
        }
        Log.d(TAG, "SpeechRecognizer destroyed")
    }
}
