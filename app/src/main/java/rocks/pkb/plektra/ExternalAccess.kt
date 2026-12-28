package rocks.pkb.plektra

import rocks.pkb.plektra.inputmethod.speech.SpeechProvider

/** Product capabilities. Never inferred from a restored preference, URL or credential. */
internal interface ExternalAccess {
    val cloudSpeech: Boolean
    val repositories: Boolean
    fun offers(provider: SpeechProvider?): Boolean = when (provider) {
        SpeechProvider.SYSTEM, SpeechProvider.FUTO -> true
        SpeechProvider.OPENAI, SpeechProvider.OPENROUTER -> cloudSpeech
        null -> false
    }
}

// Both stable variants have exactly the same policy. Other implementations live in JVM tests.
internal object PublicAccess : ExternalAccess {
    override val cloudSpeech = false
    override val repositories = false
}
