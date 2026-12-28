package rocks.pkb.plektra

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.content.ContextCompat
import android.bluetooth.BluetoothGatt
import android.bluetooth.BluetoothGattCallback
import android.bluetooth.BluetoothGattCharacteristic
import android.bluetooth.BluetoothManager
import android.bluetooth.BluetoothProfile
import android.content.Context
import android.os.Handler
import android.os.Looper
import java.io.Closeable
import java.util.UUID

object ClicksFirmwareVersionReader {
    private val deviceInformationServiceUuid: UUID =
        UUID.fromString("0000180a-0000-1000-8000-00805f9b34fb")
    private val firmwareRevisionUuid: UUID =
        UUID.fromString("00002a26-0000-1000-8000-00805f9b34fb")

    private fun permitted(context: Context) = Build.VERSION.SDK_INT < Build.VERSION_CODES.S ||
        ContextCompat.checkSelfPermission(context, Manifest.permission.BLUETOOTH_CONNECT) ==
            PackageManager.PERMISSION_GRANTED

    fun read(
        context: Context,
        deviceName: String,
        onResult: (String?) -> Unit
    ): Closeable {
        val app = context.applicationContext
        try {
            if (permitted(app)) {
                val device = app.getSystemService(BluetoothManager::class.java)?.adapter
                    ?.bondedDevices?.firstOrNull { it.name == deviceName }
                if (device != null) {
                    val session = FirmwareReadSession(app, onResult)
                    val gatt = device.connectGatt(app, false, session.callback,
                        android.bluetooth.BluetoothDevice.TRANSPORT_LE)
                    session.attach(gatt)
                    return session
                }
            }
        } catch (_: SecurityException) {
            // Permission may have changed since the settings screen was shown.
        }
        onResult(null)
        return Closeable { }
    }

    fun isSupported(version: String): Boolean {
        val parts = version.trim()
            .removePrefix("v")
            .removePrefix("V")
            .split('.')
            .mapNotNull { part -> part.takeWhile(Char::isDigit).toIntOrNull() }
        if (parts.size < 2) return false
        val major = parts.getOrElse(0) { 0 }
        val minor = parts.getOrElse(1) { 0 }
        val patch = parts.getOrElse(2) { 0 }
        return major > 1 || major == 1 && (minor > 0 || minor == 0 && patch >= 9)
    }

    internal class FirmwareReadSession(
        private val context: Context,
        private val onResult: (String?) -> Unit
    ) : Closeable {
        private val handler = Handler(Looper.getMainLooper())
        private var completed = false
        private var gatt: BluetoothGatt? = null

        val callback = object : BluetoothGattCallback() {
            override fun onConnectionStateChange(gatt: BluetoothGatt, status: Int, newState: Int) = guarded {
                if (status == BluetoothGatt.GATT_SUCCESS && newState == BluetoothProfile.STATE_CONNECTED) {
                    val started = try {
                        gatt.discoverServices()
                    } catch (_: SecurityException) {
                        false
                    }
                    if (!started) finish(null)
                } else if (newState == BluetoothProfile.STATE_DISCONNECTED || status != BluetoothGatt.GATT_SUCCESS) {
                    finish(null)
                }
            }

            override fun onServicesDiscovered(gatt: BluetoothGatt, status: Int) = guarded {
                if (status != BluetoothGatt.GATT_SUCCESS) {
                    finish(null)
                    return@guarded
                }
                val characteristic = gatt
                    .getService(deviceInformationServiceUuid)
                    ?.getCharacteristic(firmwareRevisionUuid)
                val started = try {
                    characteristic != null && gatt.readCharacteristic(characteristic)
                } catch (_: SecurityException) {
                    false
                }
                if (!started) finish(null)
            }

            @Deprecated("Used on Android 12 and older")
            override fun onCharacteristicRead(
                gatt: BluetoothGatt,
                characteristic: BluetoothGattCharacteristic,
                status: Int
            ) = guarded {
                if (characteristic.uuid == firmwareRevisionUuid) {
                    finish(characteristic.value.takeIf { status == BluetoothGatt.GATT_SUCCESS }.toFirmwareString())
                }
            }

            override fun onCharacteristicRead(
                gatt: BluetoothGatt,
                characteristic: BluetoothGattCharacteristic,
                value: ByteArray,
                status: Int
            ) = guarded {
                if (characteristic.uuid == firmwareRevisionUuid) {
                    finish(value.takeIf { status == BluetoothGatt.GATT_SUCCESS }.toFirmwareString())
                }
            }
        }

        @Synchronized
        fun attach(connection: BluetoothGatt?) {
            if (completed) {
                release(connection)
                return
            }
            gatt = connection
            if (connection == null || !permitted(context)) finish(null)
            else handler.postDelayed({ finish(null) }, READ_TIMEOUT_MS)
        }

        @Synchronized
        private fun guarded(action: () -> Unit) {
            if (completed) return
            try {
                if (permitted(context)) action() else finish(null)
            } catch (_: SecurityException) {
                finish(null)
            }
        }

        private fun release(connection: BluetoothGatt?): Boolean = try {
            connection?.close()
            true
        } catch (_: SecurityException) {
            // A revoked grant may also prevent platform cleanup.
            false
        }

        @Synchronized
        private fun finish(version: String?) {
            if (completed) return
            completed = true
            handler.removeCallbacksAndMessages(null)
            val connection = gatt
            gatt = null
            val result = if (release(connection)) version else null
            handler.post { onResult(result?.takeIf { permitted(context) }) }
        }

        @Synchronized
        override fun close() {
            completed = true
            handler.removeCallbacksAndMessages(null)
            val connection = gatt
            gatt = null
            release(connection)
        }
    }

    private fun ByteArray?.toFirmwareString(): String? = this
        ?.toString(Charsets.UTF_8)
        ?.trim('\u0000', ' ', '\r', '\n', '\t')
        ?.takeIf { it.isNotBlank() }

    private const val READ_TIMEOUT_MS = 10_000L
}
