package rocks.pkb.plektra

import android.graphics.BitmapFactory
import android.graphics.Color
import android.graphics.drawable.AdaptiveIconDrawable
import kotlin.math.hypot
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class AppIconResourcesTest {
    private val app get() = RuntimeEnvironment.getApplication()

    @Test fun onlyPublicAliasUsesTheInstalledPackageAndSourceNamespace() {
        val alias = LauncherAliases.component(BuildConfig.APPLICATION_ID)
        assertEquals(BuildConfig.APPLICATION_ID, alias.packageName)
        assertEquals("rocks.pkb.plektra.ChagulLauncherAlias", alias.className)
        val intent = android.content.Intent(android.content.Intent.ACTION_MAIN)
            .addCategory(android.content.Intent.CATEGORY_LAUNCHER).setPackage(app.packageName)
        assertEquals(listOf(alias.className),
            app.packageManager.queryIntentActivities(intent, 0).map { it.activityInfo.name })
    }

    @Test fun regularAndRoundAdaptiveIconsExposeDedicatedMonochromeLayers() {
        for (id in listOf(R.mipmap.ic_chagul, R.mipmap.ic_chagul_round)) {
            val drawable = app.getDrawable(id) as AdaptiveIconDrawable
            assertNotNull(drawable.foreground)
            assertNotNull(drawable.background)
            assertNotNull(drawable.monochrome)
        }
        assertEquals(Color.rgb(24, 24, 24), app.getColor(R.color.chagul_d1_background))
    }

    @Test fun d1LayersAreSquareAndKeepTheTransparentMargin() {
        val opts = BitmapFactory.Options().apply { inScaled = false }
        for (id in listOf(R.drawable.chagul_d1_foreground, R.drawable.chagul_d1_monochrome)) {
            val image = BitmapFactory.decodeResource(app.resources, id, opts)
            assertEquals(image.width, image.height)
            assertTrue(image.width in setOf(108, 162, 216, 324, 432))
            assertEquals(0, Color.alpha(image.getPixel(0, 0)))
            val center = (image.width - 1) / 2.0
            var radius = 0.0
            for (y in 0 until image.height) for (x in 0 until image.width) {
                if (Color.alpha(image.getPixel(x, y)) > 0) {
                    radius = maxOf(radius, hypot(x - center, y - center))
                }
            }
            assertTrue(radius in (image.width * 0.20)..(image.width * 0.49))
        }
    }
}
