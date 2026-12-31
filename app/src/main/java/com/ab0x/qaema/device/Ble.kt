package com.ab0x.qaema.device

import android.annotation.SuppressLint
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothManager
import android.bluetooth.BluetoothServerSocket
import android.bluetooth.BluetoothSocket
import android.bluetooth.le.*
import android.content.Context
import android.os.Handler
import android.os.HandlerThread
import android.os.SystemClock
import android.util.Log
import com.ab0x.qaema.core.Vault

/**
 * The link that needs no network at all. Each phone announces a small locked badge and opens a Bluetooth channel to a phone whose badge it can read.
 * There is no pairing dialog, because the shared code already proves who is who.
 */
@SuppressLint("MissingPermission")
class Ble(private val c: Context, private val vault: Vault, private val me: String, private val linked: (String) -> Boolean, private val wanted: () -> Boolean, private val eager: () -> Boolean, private val join: (BluetoothSocket, String?) -> Unit) {
    private val loop = HandlerThread("ble").apply { start() }; private val h = Handler(loop.looper)
    private var adapter: BluetoothAdapter? = null; private var door: BluetoothServerSocket? = null; private var adv: AdvertiseCallback? = null; private var scan: ScanCallback? = null
    private var eagerScan = false; private val met = HashMap<String, Long>(); private val rest = HashMap<String, Long>(); @Volatile private var dialing = false; @Volatile private var run = true
    @Volatile var working = false; private set

    init { h.post(::beat) }
    /** Runs every few seconds: starts what should be running, and recovers after Bluetooth was switched off and on. */
    private fun beat() {
        if (!run) return
        runCatching {
            val a = (c.getSystemService(Context.BLUETOOTH_SERVICE) as? BluetoothManager)?.adapter
            if (a == null || !a.isEnabled || !Access.radioOk(c)) down() else { adapter = a; if (door == null) announce(a); look(a) }
        }.onFailure { Log.w(TAG, "bluetooth: $it"); down() }
        h.postDelayed(::beat, 7000)
    }
    private fun down() {
        working = false; val a = adapter
        runCatching { scan?.let { a?.bluetoothLeScanner?.stopScan(it) } }; runCatching { adv?.let { a?.bluetoothLeAdvertiser?.stopAdvertising(it) } }; runCatching { door?.close() }
        scan = null; adv = null; door = null; met.clear()
    }
    private fun announce(a: BluetoothAdapter) {
        val s = a.listenUsingInsecureL2capChannel(); door = s
        Thread({ while (run && door === s) { val k = try { s.accept() } catch (e: Exception) { break }; Log.i(TAG, "bluetooth: answered"); join(k, null) }; h.post { if (door === s) { door = null; runCatching { adv?.let { a.bluetoothLeAdvertiser?.stopAdvertising(it) } }; adv = null } } }, "ble-door").apply { isDaemon = true; start() }
        val v = a.bluetoothLeAdvertiser ?: return
        val cb = object : AdvertiseCallback() { override fun onStartFailure(e: Int) { Log.w(TAG, "bluetooth: announcing refused $e") } }; adv = cb
        v.startAdvertising(AdvertiseSettings.Builder().setConnectable(true).setAdvertiseMode(AdvertiseSettings.ADVERTISE_MODE_BALANCED).setTxPowerLevel(AdvertiseSettings.ADVERTISE_TX_POWER_HIGH).build(),
            AdvertiseData.Builder().setIncludeDeviceName(false).addManufacturerData(MAKER, vault.badge(s.psm, me)).build(), cb)
        working = true
    }
    /** Scanning costs the most power, so it stops as soon as everyone known is connected. */
    private fun look(a: BluetoothAdapter) {
        val s = a.bluetoothLeScanner ?: return; val want = wanted() && !dialing; val fast = eager()
        if (scan != null && (!want || fast != eagerScan)) { runCatching { s.stopScan(scan) }; scan = null }
        if (!want || scan != null) return
        val cb = object : ScanCallback() {
            override fun onScanResult(t: Int, r: ScanResult) { h.post { runCatching { heard(r) } } }
            override fun onScanFailed(e: Int) { h.post { Log.w(TAG, "bluetooth: scan refused $e"); scan = null } }
        }
        scan = cb; eagerScan = fast
        s.startScan(listOf(ScanFilter.Builder().setManufacturerData(MAKER, byteArrayOf(0), byteArrayOf(0)).build()), ScanSettings.Builder().setScanMode(if (fast) ScanSettings.SCAN_MODE_LOW_LATENCY else ScanSettings.SCAN_MODE_LOW_POWER).build(), cb)
    }
    private fun heard(r: ScanResult) {
        val (channel, dev) = vault.readBadge(r.scanRecord?.getManufacturerSpecificData(MAKER) ?: return) ?: return
        val now = SystemClock.elapsedRealtime(); if (dev == me || dialing || linked(dev) || now < (rest[dev] ?: 0)) return
        // One side calls. The other steps in if nothing has happened for a while.
        val first = met.getOrPut(dev) { now }; if (me > dev && now - first < 15_000) return
        dialing = true; val d: BluetoothDevice = r.device
        Thread({
            var k: BluetoothSocket? = null
            try { k = d.createInsecureL2capChannel(channel); k.connect(); Log.i(TAG, "bluetooth: connected"); if (run && !linked(dev)) join(k, dev) else k.close() }
            catch (e: Exception) { Log.w(TAG, "bluetooth: call failed $e"); runCatching { k?.close() }; h.post { rest[dev] = SystemClock.elapsedRealtime() + 6000 } }
            finally { dialing = false; h.post { met.remove(dev) } }
        }, "ble-dial").apply { isDaemon = true; start() }
    }
    fun stop() { run = false; h.post { h.removeCallbacksAndMessages(null); down(); loop.quitSafely() } }
    companion object { const val MAKER = 0xFFFF; const val TAG = "Qaema" }
}
