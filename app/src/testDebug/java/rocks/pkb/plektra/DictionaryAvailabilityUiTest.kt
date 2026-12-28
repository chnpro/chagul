package rocks.pkb.plektra

import android.app.Activity
import android.content.ContentProvider
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.content.pm.ProviderInfo
import android.database.MatrixCursor
import android.net.Uri
import android.provider.OpenableColumns
import androidx.activity.compose.LocalActivityResultRegistryOwner
import androidx.activity.result.ActivityResultRegistry
import androidx.activity.result.ActivityResultRegistryOwner
import androidx.activity.result.contract.ActivityResultContract
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Density
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.core.app.ActivityOptionsCompat
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.mockito.Mockito
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowContentResolver
import rocks.pkb.plektra.backup.DictionaryPackageBackup
import rocks.pkb.plektra.backup.PreferenceValue
import rocks.pkb.plektra.backup.RestoreInspectionResult
import rocks.pkb.plektra.backup.RestoreManager
import rocks.pkb.plektra.backup.RestoreResult
import rocks.pkb.plektra.core.suggestions.AndroidDictionaryRepository
import rocks.pkb.plektra.core.suggestions.UserDictionaryStore
import rocks.pkb.plektra.dictionaries.DictionaryRepositoryManager
import rocks.pkb.plektra.dictionaries.InstalledDictionariesScreen
import rocks.pkb.plektra.ui.theme.PlektraTheme
import java.io.File
import java.util.Locale
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], qualifiers = "en-rUS-w411dp-h1800dp")
class DictionaryAvailabilityUiTest {
    @get:Rule val compose = createComposeRule()
    private val app: Context = ApplicationProvider.getApplicationContext()

    private fun picker(uri: Uri) = object : ActivityResultRegistryOwner {
        override val activityResultRegistry = object : ActivityResultRegistry() {
            override fun <I, O> onLaunch(
                requestCode: Int, contract: ActivityResultContract<I, O>, input: I, options: ActivityOptionsCompat?
            ) {
                assertEquals(Intent.ACTION_OPEN_DOCUMENT, contract.createIntent(app, input).action)
                assertTrue(dispatchResult(requestCode, Activity.RESULT_OK, Intent().setData(uri)))
            }
        }
    }

    private fun awaitText(text: String) {
        compose.waitUntil(5_000) { compose.onAllNodes(hasText(text)).fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithText(text).assertIsDisplayed()
    }

    @Test fun catalogLabelsDoNotBecomeLookupKeysOrInstalledLanguages() {
        val items = DictionaryRepositoryManager.offlineCatalog(app).items
        val snapshot = StyleDictionaries.read(app)
        val available = getAvailableInputStyleLocales(app, snapshot)
        assertEquals(18, items.size)
        assertEquals(18, items.distinctBy { it.name }.size)
        assertEquals(available.distinct().sorted(), available)
        for (item in items) {
            assertTrue(item.name.substringBefore(" · ").isNotBlank())
            assertTrue(item.name.endsWith(" · ${item.languageTag}"))
            assertEquals(if (item.id == "gd_base") "" else item.filename, item.shortDescription)
            assertEquals("${item.id}.dict", item.filename)
            assertTrue(item.languageTag in available)
            assertFalse(item.name in available || item.filename in available)
            assertEquals(StyleDictionaryStatus.LISTED, snapshot.status(item.languageTag))
        }
    }

    private fun checkInstalledRows(language: String) {
        assertEquals(language, app.resources.configuration.locales[0].language)
        val items = DictionaryRepositoryManager.offlineCatalog(app).items
        val files = listOf("en", "de").map { installTestDictionary(app, it, "sample") }
        try {
            compose.setContent {
                CompositionLocalProvider(LocalDensity provides Density(LocalDensity.current.density, 1.3f)) {
                    InstalledDictionariesScreen(onBack = {})
                }
            }
            val snapshot = StyleDictionaries.read(app)
            // Local names and language codes determine the rows, even for catalog filenames.
            val rows = listOf("de", "en").map { code ->
                val item = items.single { it.id == "${code}_base" }
                assertEquals(StyleDictionaryStatus.PRESENT, snapshot.status(item.languageTag))
                compose.onNodeWithText(item.name, substring = true).assertDoesNotExist()
                compose.onNodeWithText(item.filename, substring = true).assertDoesNotExist()
                compose.onNodeWithText(app.getString(R.string.installed_dictionaries_language_code,
                    code.uppercase(Locale.ROOT))).assertIsDisplayed()
                val locale = Locale.forLanguageTag(code)
                val label = locale.getDisplayLanguage(locale).replaceFirstChar { it.titlecase(locale) }
                compose.onNodeWithText(label).assertIsDisplayed().fetchSemanticsNode().boundsInRoot
            }
            assertTrue(rows.first().bottom <= rows.last().top)
            compose.onNodeWithContentDescription(app.getString(R.string.installed_dictionaries_refresh))
                .assertDoesNotExist()
        } finally {
            files.forEach { it.delete() }
        }
    }

    @Test fun englishInstalledRowsAtLargeFontUseLocalNamesAndOrder() = checkInstalledRows("en")

    @Test @Config(qualifiers = "ko-rKR-w411dp-h1800dp")
    fun koreanInstalledRowsAtLargeFontUseLocalNamesAndOrder() = checkInstalledRows("ko")

    @Test fun localImportViaPickerAddsOneVerifiedDictionaryWithoutFetchingCatalog() {
        val uri = Uri.parse("content://synthetic.dictionary/document/one")
        val name = "de_base.dict"
        val target = File(app.filesDir, "${DictionaryPackageBackup.DIRECTORY}/$name")
        val data = """{"normalizedIndex":{"synthwort":[{"word":"Synthwort","frequency":210,"source":0}]},"prefixCache":{}}""".encodeToByteArray()
        val provider = object : ContentProvider() {
            override fun onCreate() = true
            override fun getType(uri: Uri) = "application/octet-stream"
            override fun query(uri: Uri, p: Array<out String>?, s: String?, a: Array<out String>?, o: String?) =
                MatrixCursor(arrayOf(OpenableColumns.DISPLAY_NAME)).apply { addRow(arrayOf(name)) }
            override fun insert(uri: Uri, values: ContentValues?): Uri = error("unexpected insert")
            override fun delete(uri: Uri, s: String?, a: Array<out String>?): Int = error("unexpected delete")
            override fun update(uri: Uri, v: ContentValues?, s: String?, a: Array<out String>?): Int = error("unexpected update")
        }
        provider.attachInfo(app, ProviderInfo().apply { authority = uri.authority })
        ShadowContentResolver.registerProviderInternal(requireNotNull(uri.authority), provider)
        shadowOf(app.contentResolver).registerInputStream(uri, data.inputStream())
        val owner = picker(uri)
        var refreshes = 0
        assertFalse(target.exists())
        assertFalse(AndroidDictionaryRepository.hasDictionaryForLocale(app, Locale.GERMAN))
        val catalog = DictionaryRepositoryManager.offlineCatalog(app)
        val entry = catalog.items.single { it.id == "de_base" }
        assertEquals(name, entry.filename)
        assertEquals("https://github.com/pkb-rocks/plektra-dict/releases/download/v2/de_base.dict", entry.url)
        try {
            compose.setContent {
                CompositionLocalProvider(LocalActivityResultRegistryOwner provides owner) {
                    InstalledDictionariesScreen(fetchCatalog = { refreshes++; Result.success(catalog) }, onBack = {})
                }
            }
            compose.onNodeWithText(app.getString(R.string.dictionary_offline)).assertIsDisplayed()
            val installed = app.getString(R.string.installed_dictionaries_installed_badge)
            compose.onNodeWithText(installed).assertDoesNotExist()
            compose.onNodeWithContentDescription(app.getString(R.string.installed_dictionaries_import)).performClick()
            awaitText(app.getString(R.string.installed_dictionaries_import_success, name))
            compose.onNodeWithText(installed).assertIsDisplayed()
            compose.onNodeWithText(app.getString(R.string.installed_dictionaries_imported_badge)).assertIsDisplayed()
            assertEquals(0, refreshes)
            assertArrayEquals(data, target.readBytes())
            val repo = AndroidDictionaryRepository(app, app.assets, UserDictionaryStore(), Locale.GERMAN)
            runBlocking(Dispatchers.IO) { repo.loadIfNeeded() }
            assertTrue(repo.isKnownWord("Synthwort"))
        } finally { target.delete() }
    }

    private fun checkEmptyLanguages(korean: Boolean) {
        assertTrue(app.assets.list("common/dictionaries_serialized").orEmpty().none { it.endsWith(".dict") })
        compose.setContent { PlektraTheme { LanguagesScreen() } }
        val message = app.getString(R.string.languages_no_available)
        compose.onNodeWithText(message).assertIsDisplayed()
        assertTrue(message, message.contains(if (korean) "설치된 사전" else "installed dictionaries"))
        assertTrue(message, message.contains(if (korean) "시스템 언어" else "system languages"))
    }

    @Test fun englishEmptyLanguageListExplainsDictionaryAvailability() = checkEmptyLanguages(false)

    @Test @Config(qualifiers = "ko-rKR-w411dp-h1800dp")
    fun koreanEmptyLanguageListExplainsDictionaryAvailability() = checkEmptyLanguages(true)

    // A reference to an earlier release and one to the current catalog, with no dictionary payload.
    private fun referenceZip(): File {
        val catalog = DictionaryRepositoryManager.offlineCatalog(app).items
        val packs = JSONArray()
        for (language in listOf("de", "en")) {
            val pack = catalog.single { it.id == "${language}_base" }
            val hash = if (language == "de") "8c1463df544915197822d41ff2ec3ca498d9ac43c25dddfe81d6a16540166307"
                       else pack.sha256
            packs.put(JSONObject().put("id", pack.id).put("filename", pack.filename).put("sha256", hash))
        }
        val settings = JSONObject().put("long_press_threshold", PreferenceValue.fromAny(400L)!!.toJson())
        val file = File.createTempFile("references", ".zip", app.cacheDir)
        ZipOutputStream(file.outputStream()).use { zip ->
            fun entry(path: String, value: JSONObject) {
                zip.putNextEntry(ZipEntry(path))
                zip.write(value.toString().encodeToByteArray())
                zip.closeEntry()
            }
            entry("files/${DictionaryPackageBackup.MANIFEST}", JSONObject().put("schemaVersion", 1).put("packs", packs))
            entry("prefs/plektra_prefs.json", JSONObject().put("entries", settings))
        }
        return file
    }

    @Test fun referencesNeverInstallFilesOrBuildRequestsOnTheRestoreWorker() = runBlocking(Dispatchers.IO) {
        val file = referenceZip()
        val uri = Uri.fromFile(file)
        try {
            Mockito.mockConstruction(Request.Builder::class.java).use { builders ->
                val inspection = RestoreManager.inspect(app, uri) as RestoreInspectionResult.Success
                assertTrue(R.string.restore_group_dictionaries in inspection.groupLabels)
                assertTrue(inspection.replacementNames().isEmpty())
                val result = RestoreManager.restore(app, uri, inspection = inspection) as RestoreResult.Success
                assertEquals(listOf("de", "en"), result.fileSummary.missingDictionaries)
                assertTrue(result.fileSummary.restoredFiles.isEmpty())
                assertTrue(result.fileSummary.skippedFiles.isEmpty())
                assertFalse(AndroidDictionaryRepository.hasDictionaryForLocale(app, Locale.GERMAN))
                assertFalse(AndroidDictionaryRepository.hasDictionaryForLocale(app, Locale.ENGLISH))
                assertEquals(0, builders.constructed().size)
                Request.Builder() // Observer control only. No URL, request or connection.
                assertEquals(1, builders.constructed().size)
            }
        } finally { file.delete() }
    }

    private fun checkRestore(korean: Boolean) {
        val file = referenceZip()
        val owner = picker(Uri.fromFile(file))
        val privateFile = installTestDictionary(app, "de", "localword")
        val before = privateFile.readBytes()
        val prefs = SettingsManager.getPreferences(app)
        UserDictionaryStore().addWord(app, "Personalentry")
        val words = requireNotNull(prefs.getString("user_dictionary_entries", null))
        prefs.edit().putLong("long_press_threshold", 450L).putBoolean("suggestions_bold", true).commit()
        try {
            compose.setContent {
                CompositionLocalProvider(LocalActivityResultRegistryOwner provides owner) {
                    PlektraTheme { AdvancedSettingsScreen(onBack = {}) }
                }
            }
            compose.onNodeWithText(app.getString(R.string.restore_from_file)).performScrollTo().performClick()
            val confirm = app.getString(R.string.restore_switch_partial)
            awaitText(confirm)
            assertEquals(450L, prefs.getLong("long_press_threshold", -1L))
            compose.onNodeWithText(confirm).performClick()
            val message = app.getString(R.string.restore_missing_dictionary_packs, "de, en")
            awaitText(message)
            compose.onNodeWithText(app.getString(R.string.restore_completed)).assertDoesNotExist()
            assertEquals(400L, prefs.getLong("long_press_threshold", -1L))
            assertTrue(prefs.getBoolean("suggestions_bold", false))
            assertEquals(words, prefs.getString("user_dictionary_entries", null))
            assertArrayEquals(before, privateFile.readBytes())
            assertFalse(AndroidDictionaryRepository.hasDictionaryForLocale(app, Locale.ENGLISH))
            assertTrue(message, message.contains(if (korean) "버전이 다" else "differ"))
            assertTrue(message, message.contains(if (korean) "가져올" else "import"))
        } finally {
            file.delete()
            privateFile.delete()
        }
    }

    @Test fun englishRestoreRetainsPrivateDictionaryAndExplainsMismatchedReferences() = checkRestore(false)

    @Test @Config(qualifiers = "ko-rKR-w411dp-h1800dp")
    fun koreanRestoreRetainsPrivateDictionaryAndExplainsMismatchedReferences() = checkRestore(true)
}
