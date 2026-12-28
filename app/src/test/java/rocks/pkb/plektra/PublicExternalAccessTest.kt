package rocks.pkb.plektra

import android.Manifest
import android.content.Context
import android.media.AudioRecord
import android.net.Uri
import kotlinx.coroutines.*
import okhttp3.OkHttpClient
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.mockito.Mockito.*
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import rocks.pkb.plektra.backup.*
import rocks.pkb.plektra.data.layout.*
import rocks.pkb.plektra.dictionaries.*
import rocks.pkb.plektra.inputmethod.speech.*
import java.io.File
import java.util.concurrent.atomic.AtomicInteger
import java.util.zip.ZipFile

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class PublicExternalAccessTest {
    private val app get() = RuntimeEnvironment.getApplication()

    // Count at creation of Call or WebSocket, before DNS, sockets or actual transport.
    private class Probe {
        val calls = AtomicInteger()
        val sockets = AtomicInteger()
        val client = mock(OkHttpClient::class.java) { invocation ->
            when (invocation.method.name) {
                "newCall" -> { calls.incrementAndGet(); error("fake HTTP") }
                "newWebSocket" -> { sockets.incrementAndGet(); error("fake socket") }
                else -> RETURNS_DEFAULTS.answer(invocation)
            }
        }
    }

    private val batch = SpeechRequest(SpeechProvider.OPENAI, SpeechModel("synthetic", "Synthetic"), "dummy", "ko-KR", 1)
    private val live = batch.copy(model = SpeechModels.openAiDefaults.first())
    private val router = batch.copy(provider = SpeechProvider.OPENROUTER, model = SpeechModels.openRouterDefaults.first())

    @Test fun directSpeechBoundariesAndRetryNeverReachTransport() = runBlocking {
        val probe = Probe()
        val recorder = mock(SpeechAudioRecorder::class.java)
        suspend fun exercise(access: ExternalAccess) {
            val api = SpeechApiClient(probe.client, access = access)
            val socket = OpenAiLiveSpeechClient(probe.client, access = access)
            for (request in listOf(batch, router)) {
                assertTrue(runCatching { api.validateKey(request.provider, request.apiKey) }.isFailure)
                assertTrue(runCatching { api.transcribe(request, RecordedSpeech(ByteArray(64))) }.isFailure)
            }
            assertTrue(runCatching { api.models() }.isFailure)
            assertTrue(runCatching { api.prepareRequest(router) }.isFailure)
            assertTrue(runCatching { socket.transcribe(live, recorder, { _, _ -> }, {}, {}) }.isFailure)
        }
        repeat(2) { exercise(PublicAccess) }
        assertEquals(0, probe.calls.get())
        assertEquals(0, probe.sockets.get())
        verifyNoInteractions(recorder)
        exercise(SyntheticAccess)
        assertEquals(6, probe.calls.get())
        assertEquals(1, probe.sockets.get())
    }

    @Test fun noPreparationRecordingOrDelayedResultsWhenUnavailable() {
        val testScope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
        try {
            var opened = 0
            var recordings = 0
            var prepared = 0
            var sent = 0
            var received = 0
            val factory = {
                opened++
                object : SpeechAudioRecorder {
                    override fun finish() {}
                    override suspend fun record(silenceMs: Long, onLevel: (Float, Long?) -> Unit): RecordedSpeech {
                        recordings++
                        return RecordedSpeech(ByteArray(64))
                    }
                }
            }
            var active = true
            val access = object : ExternalAccess {
                override val cloudSpeech get() = active
                override val repositories = false
            }
            val wait = CompletableDeferred<Unit>()
            fun controller(policy: ExternalAccess) = SpeechSessionController(
                policy, testScope, factory,
                { _, _ -> sent++; SpeechResult("fake") }, {}, { _, _ -> }, { _, _, _ -> received++ },
                { throw it }, prepareRequest = { prepared++; wait.await(); it }, liveRecorderFactory = factory
            )
            val closed = controller(PublicAccess)
            repeat(2) {
                for (request in listOf(batch, router, live)) {
                    closed.start(request)
                    closed.toggleStop()
                    assertEquals(SpeechState.IDLE, closed.state)
                }
            }
            assertEquals(listOf(0, 0, 0, 0, 0), listOf(opened, recordings, prepared, sent, received))
            val pending = controller(access)
            pending.start(router)
            active = false
            wait.complete(Unit)
            assertEquals(listOf(1, 1, 1, 0, 0), listOf(opened, recordings, prepared, sent, received))
            controller(SyntheticAccess).start(batch)
            assertEquals(listOf(2, 2, 2, 1, 1), listOf(opened, recordings, prepared, sent, received))
        } finally { testScope.cancel() }
    }

    @Test fun pcmStopsBeforeADeviceOrTemporaryRecordingIsOpened() {
        shadowOf(app).grantPermissions(Manifest.permission.RECORD_AUDIO)
        val device = mock(AudioRecord::class.java)
        val pcm = PcmSpeechRecorder(app, cacheDir = app.cacheDir)
        assertThrows(IllegalStateException::class.java) {
            runBlocking { pcm.captureFrom(device, 0, { _, _ -> fail() }, true) { fail() } }
        }
        verify(device, never()).startRecording()
        verify(device).release()
        assertTrue(app.cacheDir.listFiles().orEmpty().none { it.name.endsWith(".pcm") })
    }

    @Test fun catalogAndFileRequestsAreBlockedBeforePromptsOrConnections() = runBlocking {
        val probe = Probe()
        val catalog = DictionaryRepositoryManager.offlineCatalog(app)
        assertEquals(18, catalog.items.size)
        val dictionary = catalog.items.first { it.id == "en_base" }
        val layout = LayoutItem("zz", "dummy.json", "https://example.invalid/sample", 4L, "", "", "Synthetic", "", "zz")
        val original = DictionaryFileInstaller.destination(app, dictionary.filename)
        original.parentFile!!.mkdirs()
        original.writeText("synthetic before")
        val before = original.readBytes()
        var prompts = 0
        val confirm: suspend (String) -> Boolean = { prompts++; true }
        suspend fun exercise(policy: ExternalAccess) {
            assertTrue(DictionaryRepositoryManager.fetchManifest(policy) { probe.client }.isFailure)
            assertTrue(LayoutRepositoryManager.fetchManifest(policy) { probe.client }.isFailure)
            val d = DictionaryRepositoryManager.downloadDictionary(app, dictionary, confirm, policy, { probe.client })
            val l = LayoutRepositoryManager.downloadLayout(app, layout, confirm, policy, { probe.client })
            assertEquals(if (policy.repositories) DownloadResult.CopyError else DownloadResult.Cancelled, d)
            assertEquals(if (policy.repositories) LayoutDownloadResult.CopyError else LayoutDownloadResult.Cancelled, l)
            assertArrayEquals(before, original.readBytes())
        }
        repeat(2) { exercise(PublicAccess) }
        assertEquals(0, prompts)
        assertEquals(0, probe.calls.get())
        exercise(SyntheticAccess)
        assertEquals(1, prompts)
        assertEquals(4, probe.calls.get())
        assertFalse(LayoutFileStore.layoutExists(app, "dummy"))
    }

    @Test fun archivePreservesOldProviderWithoutExportingLocalSecretsOrEnablingIt() = runBlocking {
        val prefs = SettingsManager.getPreferences(app)
        val keys = app.getSharedPreferences("speech_credentials", Context.MODE_PRIVATE)
        val usage = app.getSharedPreferences("speech_usage", Context.MODE_PRIVATE)
        SpeechSettings.setProvider(app, SpeechProvider.OPENROUTER)
        val scope = SpeechConsent.current(app)
        SpeechConsent.confirm(app, scope, SyntheticAccess)
        assertTrue(SpeechConsent.confirmed(app, scope, SyntheticAccess))
        keys.edit().putString("OPENROUTER", "synthetic-local-key").commit()
        usage.edit().putString("OPENROUTER:local", "synthetic-local-stats").commit()
        val archive = File.createTempFile("voice-test", ".zip", app.cacheDir)
        val uri = Uri.fromFile(archive)
        assertTrue(BackupManager.createBackup(app, uri) is BackupResult.Success)
        val original = archive.readBytes()
        ZipFile(archive).use { zip ->
            val entries = zip.entries().asSequence().toList()
            assertTrue(entries.isNotEmpty())
            for (entry in entries) {
                val raw = entry.name + zip.getInputStream(entry).use { it.readBytes().toString(Charsets.ISO_8859_1) }
                for (value in listOf("speech_credentials", "voice_scope_v1", "privacy_local", scope,
                        "synthetic-local-key", "synthetic-local-stats", "speech_usage")) assertFalse(raw.contains(value))
            }
        }
        prefs.edit().clear().commit()
        SpeechConsent.clear(app)
        val success = RestoreManager.restore(app, uri) as RestoreResult.Success
        assertTrue("plektra_prefs:speech_provider" in success.preferencesSummary.appliedKeys)
        assertEquals(SpeechProvider.OPENROUTER, SpeechSettings.selection(app))
        assertFalse(SpeechConsent.hasConfirmation(app))
        assertFalse(SpeechConsent.offered(app))
        assertEquals("synthetic-local-key", keys.getString("OPENROUTER", null))
        assertEquals("synthetic-local-stats", usage.getString("OPENROUTER:local", null))
        assertArrayEquals(original, archive.readBytes())
    }
}
