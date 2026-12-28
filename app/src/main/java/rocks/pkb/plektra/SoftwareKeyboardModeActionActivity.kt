package rocks.pkb.plektra

import android.app.Activity
import android.os.Bundle
import android.widget.Toast

class SoftwareKeyboardModeActionActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        handleIntent()
        finish()
    }

    override fun onNewIntent(intent: android.content.Intent?) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleIntent()
        finish()
    }

    private fun handleIntent() {
        if (intent?.action != SoftwareKeyboardModeActions.ACTION_TOGGLE) {
            return
        }
        val next = SoftwareKeyboardModeActions.toggleTemporaryMode(this)
        if (SettingsManager.getSoftwareKeyboardModeToggleToastsEnabled(this)) {
            Toast.makeText(this, SoftwareKeyboardModeActions.labelFor(this, next), Toast.LENGTH_SHORT).show()
        }
    }
}
