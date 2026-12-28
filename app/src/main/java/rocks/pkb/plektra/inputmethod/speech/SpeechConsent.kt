package rocks.pkb.plektra.inputmethod.speech

import rocks.pkb.plektra.ExternalAccess
import rocks.pkb.plektra.PublicAccess
import android.content.Context
import rocks.pkb.plektra.Privacy
import rocks.pkb.plektra.R

/** The one confirmed destination and transmission mode on this installation. */
internal object SpeechConsent {
    private const val KEY = "voice_scope_v1"

    fun scope(provider: SpeechProvider, model: SpeechModel) =
        "${provider.name}/${model.protocol.name}/${model.id}"

    fun current(context: Context): String {
        val provider = SpeechSettings.provider(context)
        return scope(provider, SpeechSettings.model(context, provider))
    }

    fun notice(context: Context) = when (SpeechSettings.provider(context)) {
        SpeechProvider.SYSTEM -> R.string.voice_system
        SpeechProvider.FUTO -> R.string.voice_futo
        SpeechProvider.OPENAI, SpeechProvider.OPENROUTER -> R.string.voice_unavailable
    }

    fun offered(context: Context, access: ExternalAccess = PublicAccess) =
        access.offers(SpeechSettings.selection(context))

    fun canDelegate(context: Context, provider: SpeechProvider): Boolean =
        Privacy.interactive(context) && SpeechSettings.selection(context) == provider &&
            confirmed(context, current(context))

    fun confirm(context: Context, requested: String, access: ExternalAccess = PublicAccess) {
        if (!Privacy.restoring && Privacy.interactive(context) && offered(context, access) && requested == current(context)) {
            Privacy.local(context).edit().putString(KEY, requested).apply()
        }
    }

    fun confirmed(context: Context, requested: String, access: ExternalAccess = PublicAccess) =
        !Privacy.restoring && offered(context, access) && requested == Privacy.local(context).getString(KEY, null) && current(context) == requested

    fun hasConfirmation(context: Context) = Privacy.local(context).contains(KEY)

    fun revoke(context: Context) {
        clear(context)
        Privacy.changed()
    }

    fun clear(context: Context) { Privacy.local(context).edit().remove(KEY).apply() }
}
