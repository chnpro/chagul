package rocks.pkb.plektra.data.symbols

import android.content.Context
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import rocks.pkb.plektra.EmojiPagesSettings
import rocks.pkb.plektra.SettingsManager
import rocks.pkb.plektra.data.emoji.EmojiRepository

/** What the keyboard's picker and the SYM customization's pickers offer beside the emoji. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class PickerExtrasTest {
    private val context: Context get() = RuntimeEnvironment.getApplication()

    @Test
    fun absentCatalogStillAllowsSymbolSearchAndRecentKaomoji() {
        assertTrue(Kaomoji.entries(context).isEmpty())
        // The legacy JVM Paint shadow cannot establish device font coverage.
        // Model exactly one supported symbol while exercising the actual lookup and picker.
        val cache = SymbolSearch::class.java.getDeclaredField("glyphVerdicts").apply { isAccessible = true }
        @Suppress("UNCHECKED_CAST")
        val glyphs = cache.get(SymbolSearch) as MutableMap<String, Boolean>
        val prior = glyphs.put("@", true)
        try {
            checkMissingCatalog()
        } finally {
            if (prior == null) glyphs.remove("@") else glyphs["@"] = prior
        }
    }

    @Test
    fun syntheticGroupsSearchAndOffRetainLegacyRecentsWithoutCatalog() {
        val cache = Kaomoji::class.java.getDeclaredField("cached").apply { isAccessible = true }
        val saved = cache.get(Kaomoji)
        val enabled = EmojiPagesSettings.pickerSymbolsAndKaomoji(context)
        val group = EmojiRepository.KAOMOJI_CATEGORY_ID
        val one = "(=^1^=)"
        val two = "(=^2^=)"
        val third = "(~3~)"
        val old = "(~0~)"
        val entries = Kaomoji.parse(listOf(
            "## Animal | cat katze", "$one\talpha", "$two\tbeta",
            "## Mood | wave winken", "$third\tgoodbye tschüss"
        ))
        assertEquals(listOf(one, two, third), entries.map { it.kaomoji })
        try {
            EmojiPagesSettings.setPickerSymbolsAndKaomoji(context, true)
            Kaomoji.recents.add(context, old)
            Kaomoji.recents.add(context, two)
            cache.set(Kaomoji, entries)
            val picker = PickerExtras.load(context)
            assertEquals(listOf(two, old, one, third),
                picker.categories.single { it.id == group }.emojis.map { it.base })
            fun results(query: String) = picker.search(context, query)
                .filter { it.categoryId == group }.map { it.entry.base }
            assertEquals(listOf(two, one), results("cat"))
            assertEquals(results("cat"), results("katze"))
            assertEquals(listOf(third), results("winken"))
            assertEquals(listOf(third), results("goodbye"))
            assertEquals(listOf(third), results("tschüss"))
            EmojiPagesSettings.setPickerSymbolsAndKaomoji(context, false)
            val disabled = PickerExtras.load(context)
            assertTrue(disabled.categories.isEmpty())
            assertTrue(disabled.search(context, "katze").isEmpty())
            assertEquals(listOf(two, old), Kaomoji.recents.get(context))
        } finally {
            cache.set(Kaomoji, saved)
            EmojiPagesSettings.setPickerSymbolsAndKaomoji(context, enabled)
        }
    }


    private fun checkMissingCatalog() {
        val extras = PickerExtras.load(context)
        assertTrue(extras.categories.any { it.id == EmojiRepository.SYMBOLS_CATEGORY_ID && it.emojis.isNotEmpty() })
        assertTrue(extras.categories.none { it.id == EmojiRepository.KAOMOJI_CATEGORY_ID })
        assertTrue(extras.search(context, "@").any { it.entry.base == "@" })
        Kaomoji.recents.add(context, "(^o^)")
        assertEquals("(^o^)", PickerExtras.load(context).categories.single {
            it.id == EmojiRepository.KAOMOJI_CATEGORY_ID
        }.emojis.single().base)
        val parsed = Kaomoji.parse(listOf("## Animal | cat katze", "(=^.^=)", "(=o.o=)"))
        assertEquals(2, Kaomoji.search(parsed, "cat").size)
        assertEquals(Kaomoji.search(parsed, "cat"), Kaomoji.search(parsed, "katze"))
        assertEquals("(=o.o=)", Kaomoji.search(parsed, "katze", listOf("(=o.o=)")).first().kaomoji)
    }

    @Test
    fun kaomojiComeAsACategoryAndAsSearchResultsWhenTurnedOn() {
        SettingsManager.getPreferences(context).edit().clear().commit()
        Kaomoji.recents.add(context, "(ツ)")
        val extras = PickerExtras.load(context)
        val kaomoji = extras.categories.first { it.id == EmojiRepository.KAOMOJI_CATEGORY_ID }.emojis.map { it.base }
        assertEquals("recent ones first", "(ツ)", kaomoji.first())
        assertTrue(Kaomoji.all(context).all { it in kaomoji })
        val tableFlip = extras.search(context, "table flip")
        assertTrue(tableFlip.isNotEmpty() && tableFlip.all { it.categoryId == EmojiRepository.KAOMOJI_CATEGORY_ID })

        EmojiPagesSettings.setPickerSymbolsAndKaomoji(context, false)
        assertTrue(PickerExtras.load(context).categories.isEmpty())
        assertTrue(PickerExtras.load(context).search(context, "table flip").isEmpty())
    }
}
