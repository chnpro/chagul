package rocks.pkb.plektra.data.variation

import rocks.pkb.plektra.SettingsManager
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class VariationRepositoryLayoutOverrideTest {

    @After
    fun tearDown() {
        File(RuntimeEnvironment.getApplication().filesDir, "variations.json").delete()
    }

    @Test
    fun qwertz_prioritizesGermanUmlautAndPercentVariations() {
        val context = RuntimeEnvironment.getApplication()

        val variations = VariationRepository.loadVariations(
            assets = context.assets,
            context = context,
            activeLayoutName = "qwertz"
        )

        assertEquals("ü", variations['u']?.first())
        assertEquals("Ü", variations['U']?.first())
        assertEquals("ö", variations['o']?.first())
        assertEquals("ä", variations['a']?.first())
        assertEquals("%", variations['p']?.first())
        assertEquals("%", variations['P']?.first())
    }

    @Test
    fun customVariationFile_isEnrichedWithBundledGermanLayoutOverrides() {
        val context = RuntimeEnvironment.getApplication()
        File(context.filesDir, "variations.json").writeText(
            """
            {
              "variations": {
                "u": ["ù", "ú"],
                "U": ["Ù", "Ú"]
              }
            }
            """.trimIndent()
        )

        val variations = VariationRepository.loadVariations(
            assets = context.assets,
            context = context,
            activeLayoutName = "qwertz"
        )

        assertEquals("ü", variations['u']?.first())
        assertEquals("Ü", variations['U']?.first())
        assertTrue(variations['u'].orEmpty().contains("ù"))
        assertEquals("%", variations['p']?.first())
    }

    @Test
    fun saveStaticVariationBasePreset_updatesOnlyBaseStaticRow() {
        val context = RuntimeEnvironment.getApplication()
        File(context.filesDir, "variations.json").writeText(
            """
            {
              "variations": {
                "a": ["á"]
              },
              "staticVariationsShift": ["{"],
              "staticVariationsAlt": ["<"]
            }
            """.trimIndent()
        )

        SettingsManager.saveStaticVariationBasePreset(
            context,
            SettingsManager.getDevChoiceStaticVariationBasePreset()
        )

        assertEquals(
            listOf("»", "«", ";", "!", "?", ",", ".", "–", "%"),
            VariationRepository.loadStaticVariations(context.assets, context)
        )
        assertEquals(listOf("{"), VariationRepository.loadStaticVariationsShift(context.assets, context))
        assertEquals(listOf("<"), VariationRepository.loadStaticVariationsAlt(context.assets, context))
        assertEquals(listOf("á"), VariationRepository.loadVariations(context.assets, context)['a'])
    }

    @Test fun emptyStaticSlotSurvivesStorageButReloadCompactsTheRow() {
        val context = RuntimeEnvironment.getApplication()
        val row = listOf("!", "", "?", "")
        SettingsManager.saveVariations(context, emptyMap(), row, row, row)
        val json = org.json.JSONObject(File(context.filesDir, "variations.json").readText())
        for (key in listOf("staticVariations", "staticVariationsShift", "staticVariationsAlt")) {
            val raw = json.getJSONArray(key)
            assertEquals(row, (0 until raw.length()).map { raw.getString(it) })
        }
        val neighbors = listOf("!", "?")
        assertEquals(neighbors, VariationRepository.loadStaticVariations(context.assets, context))
        assertEquals(neighbors, VariationRepository.loadStaticVariationsShift(context.assets, context))
        assertEquals(neighbors, VariationRepository.loadStaticVariationsAlt(context.assets, context))
        val hint = rocks.pkb.plektra.R.string.static_variation_input_hint
        val en = rocks.pkb.plektra.AppLocaleManager.wrapContext(context, "en")
        val ko = rocks.pkb.plektra.AppLocaleManager.wrapContext(context, "ko")
        val fallback = rocks.pkb.plektra.AppLocaleManager.wrapContext(context, "ja")
        assertEquals("Leave empty and save to remove the slot.", en.getString(hint))
        assertEquals("입력란을 비우고 저장하면 해당 내용이 지워집니다.", ko.getString(hint))
        assertEquals(en.getString(hint), fallback.getString(hint))
    }
}
