package de.autoapp.obd

import android.annotation.SuppressLint
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothManager
import android.bluetooth.BluetoothSocket
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.Build
import androidx.core.content.ContextCompat
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.merge
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.withContext
import java.io.IOException
import java.util.UUID
import kotlin.concurrent.thread

/*
 * Klassisches Bluetooth (SPP) – das sprechen die meisten günstigen ELM327-Adapter. Gibt es nur auf Android.
 * Gekoppelte Geräte erscheinen sofort, neue tauchen während der Suche auf; beim ersten Verbinden fragt
 * Android nach der PIN (meist 1234 oder 0000).
 */

private val SPP_UUID: UUID = UUID.fromString("00001101-0000-1000-8000-00805F9B34FB")

private fun btAdapter(): BluetoothAdapter? =
    AndroidApp.contextOrNull?.getSystemService(BluetoothManager::class.java)?.adapter

class SppTransport(private val mac: String, private val name: String) : ObdTransport {
    override val description = "Bluetooth · $name"
    private val bytes = Channel<ByteArray>(Channel.UNLIMITED)
    private val closed = CompletableDeferred<Unit>()
    @Volatile private var socket: BluetoothSocket? = null
    private var log: (String) -> Unit = {}

    override val incoming: Flow<ByteArray> = bytes.receiveAsFlow()

    override fun setLogger(log: (String) -> Unit) { this.log = log }

    @SuppressLint("MissingPermission")
    override suspend fun open() = withContext(Dispatchers.IO) {
        val adapter = btAdapter() ?: throw ObdException("Dieses Gerät hat kein Bluetooth.")
        if (!adapter.isEnabled) throw ObdException("Bluetooth ist ausgeschaltet.")
        try {
            runCatching { adapter.cancelDiscovery() } // Suche bremst den Verbindungsaufbau stark
            val dev = adapter.getRemoteDevice(mac)
            val ways = listOf<Pair<String, () -> BluetoothSocket>>(
                "SPP" to { dev.createRfcommSocketToServiceRecord(SPP_UUID) },
                "SPP ohne Verschlüsselung" to { dev.createInsecureRfcommSocketToServiceRecord(SPP_UUID) },
                "Kanal 1" to {
                    dev.javaClass.getMethod("createRfcommSocket", Int::class.javaPrimitiveType).invoke(dev, 1) as BluetoothSocket
                },
            )
            for ((label, make) in ways) {
                val s = runCatching { make() }.getOrNull() ?: continue
                try {
                    s.connect()
                    socket = s
                    log("Bluetooth verbunden ($label): $name")
                    break
                } catch (e: IOException) {
                    log("Verbinden über $label ging nicht: ${e.message}")
                    runCatching { s.close() }
                }
            }
        } catch (e: SecurityException) {
            throw ObdException("Bluetooth-Berechtigung fehlt. In den Android-Einstellungen für die App „Geräte in der Nähe“ erlauben.")
        }
        val s = socket ?: throw ObdException(
            "Verbindung zu $name fehlgeschlagen. Zündung an? Adapter in den Bluetooth-Einstellungen gekoppelt (PIN meist 1234)?"
        )
        thread(name = "obd-bluetooth", isDaemon = true) {
            val buf = ByteArray(1024)
            try {
                val input = s.inputStream
                while (true) {
                    val n = input.read(buf)
                    if (n < 0) break
                    if (n > 0) bytes.trySend(buf.copyOf(n))
                }
            } catch (_: IOException) {
            }
            if (socket != null) log("⚠ Bluetooth getrennt: $name")
            closed.complete(Unit)
        }
        Unit
    }

    override suspend fun write(data: ByteArray) = withContext(Dispatchers.IO) {
        val s = socket ?: throw ObdException("Nicht verbunden")
        try {
            s.outputStream.write(data)
            s.outputStream.flush()
        } catch (e: IOException) {
            throw ObdException("Senden an den Adapter fehlgeschlagen: ${e.message}")
        }
    }

    override suspend fun close() {
        val s = socket
        socket = null
        withContext(Dispatchers.IO) { runCatching { s?.close() } }
        closed.complete(Unit)
    }

    override suspend fun awaitClosed() = closed.await()
}

/** Gekoppelte und gefundene klassische Bluetooth-Geräte (reine BLE-Geräte kommen über die BLE-Suche). */
class ClassicDiscovery : AdapterDiscovery {
    override val label = "Bluetooth"

    @SuppressLint("MissingPermission")
    override fun scan(): Flow<DiscoveredAdapter> = callbackFlow {
        val ctx = AndroidApp.contextOrNull
        val adapter = btAdapter()
        if (ctx == null || adapter == null || !adapter.isEnabled) {
            awaitClose { }
            return@callbackFlow
        }
        fun offer(d: BluetoothDevice, rssi: Int?) {
            try {
                if (d.type == BluetoothDevice.DEVICE_TYPE_LE) return
                val name = d.name ?: return
                trySend(DiscoveredAdapter(d.address, name, AdapterKind.CLASSIC, rssi) { SppTransport(d.address, name) })
            } catch (_: SecurityException) {
            }
        }
        try {
            adapter.bondedDevices.orEmpty().forEach { offer(it, null) }
        } catch (_: SecurityException) {
        }
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(c: Context, i: Intent) {
                if (i.action != BluetoothDevice.ACTION_FOUND) return
                val d = if (Build.VERSION.SDK_INT >= 33) i.getParcelableExtra(BluetoothDevice.EXTRA_DEVICE, BluetoothDevice::class.java)
                else @Suppress("DEPRECATION") i.getParcelableExtra(BluetoothDevice.EXTRA_DEVICE)
                val rssi = i.getShortExtra(BluetoothDevice.EXTRA_RSSI, Short.MIN_VALUE).toInt().takeIf { it != Short.MIN_VALUE.toInt() }
                d?.let { offer(it, rssi) }
            }
        }
        ContextCompat.registerReceiver(ctx, receiver, IntentFilter(BluetoothDevice.ACTION_FOUND), ContextCompat.RECEIVER_EXPORTED)
        runCatching { adapter.startDiscovery() }
        awaitClose {
            runCatching { adapter.cancelDiscovery() }
            runCatching { ctx.unregisterReceiver(receiver) }
        }
    }.flowOn(Dispatchers.Main)
}

private class AndroidDiscovery : AdapterDiscovery {
    override val label = "Bluetooth"
    override fun scan(): Flow<DiscoveredAdapter> = merge(BleDiscovery().scan(), ClassicDiscovery().scan())
}

internal actual fun mobileDiscovery(): AdapterDiscovery = AndroidDiscovery()

internal actual fun otherReconnect(adapter: RememberedAdapter): ObdTransport? =
    if (adapter.kind == AdapterKind.CLASSIC) SppTransport(adapter.id, adapter.name) else null
