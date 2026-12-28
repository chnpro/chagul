package rocks.pkb.plektra

import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import rocks.pkb.plektra.data.symbols.Kaomoji
import rocks.pkb.plektra.dictionaries.DictionaryRepositoryManager
import rocks.pkb.plektra.training.TypingTrainingContent

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class PackagedMaterialTest {
    private val app get() = RuntimeEnvironment.getApplication()

    @Test fun catalogDescribesExternalPackagesOnly() {
        val items = DictionaryRepositoryManager.offlineCatalog(app).items
        assertEquals(18, items.size)
        assertFalse(items.any { it.id == "fr_base" || AppLocaleManager.isFrench(it.languageTag) })
        assertEquals(18, items.map { it.filename }.distinct().size)
        for (item in items) {
            assertTrue(item.bytes > 0 && Regex("[a-f0-9]{64}").matches(item.sha256))
            assertTrue(item.url.startsWith("https://github.com/pkb-rocks/plektra-dict/releases/download/"))
            assertTrue(item.url.endsWith("/" + item.filename))
        }
        assertFalse(app.assets.list("common/dictionaries_serialized").orEmpty().any { it.endsWith(".dict") })
        assertEquals(listOf("user_defaults.json"), app.assets.list("common/dictionaries").orEmpty().toList())
    }

    @Test fun omittedCollectionsStayUnavailable() {
        val assets = app.assets
        assertTrue(Kaomoji.entries(app).isEmpty())
        assertFalse("kaomoji.txt" in assets.list("common/kaomoji").orEmpty())
        assertFalse(assets.list("typing-training").orEmpty().any { it.endsWith(".txt") })
        assertEquals(37, assets.list("typing-training/content").orEmpty().size)
        for (language in TypingTrainingContent.languages(assets)) {
            assertFalse(TypingTrainingContent.WORDS in TypingTrainingContent.contentTypes(assets, language))
        }
        for (pack in listOf("click", "typewriter")) {
            assertEquals(0, app.resources.getIdentifier("typing_${pack}_normal_1", "raw", app.packageName))
        }
    }
}
