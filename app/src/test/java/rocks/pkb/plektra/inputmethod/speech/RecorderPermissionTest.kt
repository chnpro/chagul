package rocks.pkb.plektra.inputmethod.speech

import rocks.pkb.plektra.SyntheticAccess
import android.Manifest
import android.media.AudioRecord
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.mockito.Mockito.*
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class RecorderPermissionTest {
    private val app get() = RuntimeEnvironment.getApplication()

    @Test fun deniedBeforeStartReleasesWithoutPublishing() {
        val device = mock(AudioRecord::class.java)
        `when`(device.state).thenReturn(AudioRecord.STATE_INITIALIZED)
        shadowOf(app).denyPermissions(Manifest.permission.RECORD_AUDIO)
        val recorder = PcmSpeechRecorder(app, access = SyntheticAccess, cacheDir = app.cacheDir)
        assertThrows(IllegalStateException::class.java) {
            runBlocking { recorder.captureFrom(device, 1000, { _, _ -> fail() }, true) { fail() } }
        }
        verify(device, never()).startRecording()
        verify(device).release()
        assertTrue(app.cacheDir.listFiles()!!.none { it.name.endsWith(".pcm") })
    }

    @Test fun revokedDuringReadDropsChunkAndStopsAndReleasesOnce() {
        val device = mock(AudioRecord::class.java)
        shadowOf(app).grantPermissions(Manifest.permission.RECORD_AUDIO)
        `when`(device.state).thenReturn(AudioRecord.STATE_INITIALIZED)
        `when`(device.recordingState).thenReturn(AudioRecord.RECORDSTATE_RECORDING)
        `when`(device.read(any(ShortArray::class.java), anyInt(), anyInt(), anyInt())).thenAnswer {
            shadowOf(app).denyPermissions(Manifest.permission.RECORD_AUDIO)
            16
        }
        val recorder = PcmSpeechRecorder(app, access = SyntheticAccess)
        assertThrows(IllegalStateException::class.java) {
            runBlocking { recorder.captureFrom(device, 1000, { _, _ -> fail() }, false) { fail() } }
        }
        verify(device).startRecording()
        verify(device).stop()
        verify(device).release()
    }
}
