package rocks.pkb.plektra

import android.Manifest
import android.bluetooth.BluetoothGatt
import android.bluetooth.BluetoothProfile
import android.os.Looper
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.mockito.Mockito.*
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [31, 33])
class FirmwarePermissionTest {
    private val app get() = RuntimeEnvironment.getApplication()

    @Test fun deniedDoesNotConnect() {
        shadowOf(app).denyPermissions(Manifest.permission.BLUETOOTH_CONNECT)
        val results = mutableListOf<String?>()
        ClicksFirmwareVersionReader.read(app, "synthetic") { results.add(it) }.close()
        assertEquals(listOf<String?>(null), results)
    }

    @Test fun revocationAndCloseFailureDeliverAtMostOneFailure() {
        shadowOf(app).grantPermissions(Manifest.permission.BLUETOOTH_CONNECT)
        val gatt = mock(BluetoothGatt::class.java)
        doThrow(SecurityException()).`when`(gatt).close()
        val results = mutableListOf<String?>()
        val session = ClicksFirmwareVersionReader.FirmwareReadSession(app) { results.add(it) }
        session.attach(gatt)
        shadowOf(app).denyPermissions(Manifest.permission.BLUETOOTH_CONNECT)
        repeat(2) { session.callback.onConnectionStateChange(gatt, BluetoothGatt.GATT_SUCCESS,
            BluetoothProfile.STATE_CONNECTED) }
        shadowOf(Looper.getMainLooper()).idle()
        session.close()
        verify(gatt).close()
        verify(gatt, never()).discoverServices()
        assertEquals(listOf<String?>(null), results)
    }

    @Test fun cancelledSessionIgnoresLateCallbacksEvenIfCloseIsDenied() {
        shadowOf(app).grantPermissions(Manifest.permission.BLUETOOTH_CONNECT)
        val gatt = mock(BluetoothGatt::class.java)
        doThrow(SecurityException()).`when`(gatt).close()
        val session = ClicksFirmwareVersionReader.FirmwareReadSession(app) { fail("Cancelled") }
        session.attach(gatt)
        repeat(2) { session.close() }
        session.callback.onConnectionStateChange(gatt, BluetoothGatt.GATT_SUCCESS, BluetoothProfile.STATE_CONNECTED)
        shadowOf(Looper.getMainLooper()).idle()
        verify(gatt).close()
        verify(gatt, never()).discoverServices()
    }
}
