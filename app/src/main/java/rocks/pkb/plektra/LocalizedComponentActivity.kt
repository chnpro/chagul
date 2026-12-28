package rocks.pkb.plektra

import android.content.Context
import androidx.activity.ComponentActivity

open class LocalizedComponentActivity : ComponentActivity() {
    private var attachedLanguage: String? = null
    private var recreationRequested = false

    // Editors and live overlays (including QuickLauncher) keep their current session.
    protected open val refreshLanguageOnResume = false

    override fun attachBaseContext(newBase: Context) {
        attachedLanguage = SettingsManager.getAppLanguageTag(newBase)
        super.attachBaseContext(AppLocaleManager.wrapContext(newBase, attachedLanguage))
    }

    override fun onResume() {
        super.onResume()
        if (refreshLanguageOnResume) refreshAppLanguage()
    }

    internal fun refreshAppLanguage() {
        if (recreationRequested || isFinishing || isDestroyed) return
        if (attachedLanguage == SettingsManager.getAppLanguageTag(this)) return
        recreationRequested = true
        recreate()
    }
}
