package rocks.pkb.plektra

import android.content.res.Configuration
import android.graphics.Bitmap
import android.graphics.Canvas
import androidx.activity.ComponentActivity
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.unit.Density
import java.io.File
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadows.ShadowDialog

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], qualifiers = "en-w411dp-h460dp-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class RestoreScopeDialogTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

    @Test fun compactNormalCancelHasNoRestoreCallback() = checkDialog(1f, false, null)
    @Test fun compactLargeBodyScrollLeavesFullAndCancelAccessible() = checkDialog(1.5f, false, true)
    @Test fun compactLargePartialKeepsSwitchChoice() = checkDialog(1.5f, false, false)
    @Test fun pairImportExplainsRegistrationAndAllowsCancellation() = checkDialog(1.5f, true, null)

    @Test fun filesOnlyDoNotOfferToUnregisterTheLanguageSwitch() {
        val calls = mutableListOf<Boolean>()
        val activity = compose.activity
        val summary = activity.getString(R.string.restore_inventory, 0, 2)
        compose.setContent {
            RestoreScopeDialog(false, {}, calls::add, hasSwitchScope = false, inventory = summary)
        }
        compose.onNodeWithText(summary, substring = true).assertExists()
        compose.onNodeWithText(activity.getString(R.string.restore_switch_confirm)).assertDoesNotExist()
        compose.onNodeWithText(activity.getString(R.string.restore_supported_items)).performClick()
        compose.runOnIdle { assertEquals(listOf(false), calls) }
    }

    private fun checkDialog(scale: Float, pair: Boolean, full: Boolean?) {
        val calls = mutableListOf<Boolean>()
        var cancelled = false
        val activity = compose.activity
        // Dialog has its own window and obtains its density from its resources.
        for (res in listOf(activity.resources, activity.applicationContext.resources)) {
            val config = Configuration(res.configuration).apply { fontScale = scale }
            @Suppress("DEPRECATION")
            res.updateConfiguration(config, res.displayMetrics)
        }
        val prefs = SettingsManager.getPreferences(activity)
        val before = prefs.all
        compose.setContent {
            CompositionLocalProvider(LocalDensity provides Density(2f, scale)) {
                RestoreScopeDialog(pair, { cancelled = true }, calls::add)
            }
        }
        fun button(id: Int) = compose.onNodeWithText(activity.getString(id))
            .assertIsDisplayed().assertIsEnabled().assertHasClickAction()
        fun buttons() {
            button(android.R.string.cancel)
            if (pair) {
                button(R.string.restore_switch_confirm)
                compose.onNodeWithText(activity.getString(R.string.restore_switch_partial)).assertDoesNotExist()
            } else {
                button(R.string.restore_switch_full)
                button(R.string.restore_switch_partial)
            }
        }
        fun capture(position: String) {
            val dir = System.getenv("PLEKTRA_RESTORE_RENDER") ?: return
            compose.runOnIdle {
                val decor = requireNotNull(ShadowDialog.getLatestDialog().window).decorView
                val bitmap = Bitmap.createBitmap(decor.width, decor.height, Bitmap.Config.ARGB_8888)
                decor.draw(Canvas(bitmap))
                File(dir, "pair-$pair-$scale-$position.png").outputStream().use {
                    assertTrue(bitmap.compress(Bitmap.CompressFormat.PNG, 100, it))
                }
                bitmap.recycle()
            }
        }
        buttons()
        assertEquals(scale, compose.onNode(isDialog(), useUnmergedTree = true)
            .fetchSemanticsNode().root!!.density.fontScale, 0.01f)
        capture("start")
        val body = compose.onNode(hasScrollAction() and hasText(activity.getString(
            if (pair) R.string.restore_switch_pair_message else R.string.restore_switch_scope_message), substring = true)
            and hasText(activity.getString(R.string.restore_overwrite), substring = true))
        body.assertIsDisplayed()
        val range = body.fetchSemanticsNode().config[SemanticsProperties.VerticalScrollAxisRange]
        if (scale == 1.5f && !pair) assertTrue(range.maxValue() > 0f)
        if (range.maxValue() > 0f) {
            body.performSemanticsAction(SemanticsActions.ScrollBy) { it(0f, range.maxValue()) }
            compose.waitForIdle()
            assertEquals(range.maxValue(), range.value(), 1f)
            buttons()
            capture("end")
        }
        assertTrue(calls.isEmpty())
        button(when (full) {
            null -> android.R.string.cancel
            false -> R.string.restore_switch_partial
            true -> R.string.restore_switch_full
        }).performClick()
        compose.runOnIdle {
            assertEquals(full == null, cancelled)
            assertEquals(listOfNotNull(full), calls)
            assertEquals(before, prefs.all)
        }
    }
}
