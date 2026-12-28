package rocks.pkb.plektra

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class FlavorBuildConfigTest {
    @Test
    fun channelIdentityMatchesBuildConfig() {
        assertEquals("chnpro/chagul", BuildConfig.GITHUB_REPOSITORY)
        assertEquals("stableNoAccessibility", BuildConfig.FLAVOR)
        val suffix = when (BuildConfig.BUILD_TYPE) {
            "debug" -> ".debug"
            "release" -> ""
            else -> error(BuildConfig.BUILD_TYPE)
        }
        val id = "io.github.chnpro.chagul$suffix"
        assertEquals(id, BuildConfig.APPLICATION_ID)
        assertEquals("$id.action.TOGGLE_SOFTWARE_KEYBOARD_MODE", SoftwareKeyboardModeActions.ACTION_TOGGLE)
        assertEquals("$id.KEYBOARD_FILES_RESTORED", AppBroadcastActions.KEYBOARD_FILES_RESTORED)
        assertEquals("$id.ACTION_USER_DICTIONARY_UPDATED", AppBroadcastActions.USER_DICTIONARY_UPDATED)
        assertEquals("$id.ACTION_ADDITIONAL_SUBTYPES_UPDATED", AppBroadcastActions.ADDITIONAL_SUBTYPES_UPDATED)
        assertEquals("stable", BuildConfig.RELEASE_CHANNEL)
        assertEquals("direct", BuildConfig.DISTRIBUTION_CHANNEL)
        assertEquals("no-accessibility", BuildConfig.APK_VARIANT)
        assertFalse(BuildConfig.ENABLE_ACCESSIBILITY_SERVICE)
        assertFalse(BuildConfig.ENABLE_GITHUB_UPDATE_CHECKS)
        assertEquals("", BuildConfig.TYPING_TRAINING_UPLOAD_URL)
        assertEquals("1.0.0", BuildConfig.VERSION_NAME)
        assertTrue(BuildConfig.VERSION_CODE > 0)
    }
}
