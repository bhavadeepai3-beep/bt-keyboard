package com.example.btkeyboard

import android.annotation.SuppressLint
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothHidDevice
import android.bluetooth.BluetoothHidDeviceAppSdpSettings
import android.bluetooth.BluetoothManager
import android.bluetooth.BluetoothProfile
import android.content.Context
import android.os.Handler
import android.os.Looper
import java.util.concurrent.Executors

/** Makes the phone act as a Bluetooth HID keyboard. */
@SuppressLint("MissingPermission")
class HidKeyboard(
    private val ctx: Context,
    private val onStatus: (String) -> Unit
) {
    private val adapter: BluetoothAdapter? =
        ctx.getSystemService(BluetoothManager::class.java)?.adapter
    private val exec = Executors.newSingleThreadExecutor()
    private var hid: BluetoothHidDevice? = null

    @Volatile
    var host: BluetoothDevice? = null
        private set

    @Volatile
    private var registered = false

    val isConnected: Boolean get() = host != null

    // Standard keyboard, report ID 1: [modifiers, reserved, key1..key6]
    private val descriptor = byteArrayOf(
        0x05, 0x01, 0x09, 0x06, 0xA1.toByte(), 0x01,
        0x85.toByte(), 0x01,
        0x05, 0x07, 0x19, 0xE0.toByte(), 0x29, 0xE7.toByte(),
        0x15, 0x00, 0x25, 0x01, 0x75, 0x01, 0x95.toByte(), 0x08, 0x81.toByte(), 0x02,
        0x95.toByte(), 0x01, 0x75, 0x08, 0x81.toByte(), 0x01,
        0x95.toByte(), 0x05, 0x75, 0x01, 0x05, 0x08, 0x19, 0x01, 0x29, 0x05, 0x91.toByte(), 0x02,
        0x95.toByte(), 0x01, 0x75, 0x03, 0x91.toByte(), 0x01,
        0x95.toByte(), 0x06, 0x75, 0x08, 0x15, 0x00, 0x25, 0x65, 0x05, 0x07,
        0x19, 0x00, 0x29, 0x65, 0x81.toByte(), 0x00,
        0xC0.toByte()
    )

    private val callback = object : BluetoothHidDevice.Callback() {
        override fun onAppStatusChanged(pluggedDevice: BluetoothDevice?, registered: Boolean) {
            this@HidKeyboard.registered = registered
            onStatus(if (registered) "Ready. Pair or connect to PC." else "Keyboard not registered.")
        }

        override fun onConnectionStateChanged(device: BluetoothDevice, state: Int) {
            when (state) {
                BluetoothProfile.STATE_CONNECTED -> {
                    host = device
                    onStatus("Connected: ${device.name ?: device.address}")
                }
                BluetoothProfile.STATE_DISCONNECTED -> {
                    if (host?.address == device.address) host = null
                    onStatus("Disconnected")
                }
                BluetoothProfile.STATE_CONNECTING -> onStatus("Connecting...")
            }
        }
    }

    private val listener = object : BluetoothProfile.ServiceListener {
        override fun onServiceConnected(profile: Int, proxy: BluetoothProfile) {
            if (profile != BluetoothProfile.HID_DEVICE) return
            val h = proxy as BluetoothHidDevice
            hid = h
            doRegister(h)
        }

        override fun onServiceDisconnected(profile: Int) {
            hid = null
            registered = false
            host = null
        }
    }

    fun start() {
        val a = adapter
        if (a == null || !a.isEnabled) {
            onStatus("Turn Bluetooth on.")
            return
        }
        val ok = a.getProfileProxy(ctx, listener, BluetoothProfile.HID_DEVICE)
        if (!ok) onStatus("This phone has no HID device profile.")
    }

    fun pairedDevices(): List<BluetoothDevice> = adapter?.bondedDevices?.toList() ?: emptyList()

    val isRegistered: Boolean get() = registered

    private fun doRegister(h: BluetoothHidDevice) {
        val sdp = BluetoothHidDeviceAppSdpSettings(
            "BT Keyboard", "Phone keyboard", "BtKeyboard",
            BluetoothHidDevice.SUBCLASS1_KEYBOARD, descriptor
        )
        val ok = h.registerApp(sdp, null, null, exec, callback)
        if (!ok) onStatus("registerApp failed. Another app may hold the HID role. Tap Re-register.")
    }

    /** Drop and redo registration. Fixes stuck HID role. */
    fun reregister() {
        val h = hid
        if (h == null) {
            start()
            return
        }
        try {
            host?.let { h.disconnect(it) }
            h.unregisterApp()
        } catch (_: Exception) {
        }
        registered = false
        host = null
        onStatus("Re-registering...")
        Handler(Looper.getMainLooper()).postDelayed({ hid?.let { doRegister(it) } }, 800)
    }

    /** Returns null if connect started, else a reason text. */
    fun connect(device: BluetoothDevice): String? {
        val h = hid ?: return "HID service not ready. Tap Re-register."
        if (!registered) return "Keyboard not registered yet. Tap Re-register, wait for Ready."
        if (device.bondState != BluetoothDevice.BOND_BONDED) {
            return "Not paired. Pair phone from PC first."
        }
        if (h.connect(device)) return null
        return "Phone refused to start connect. Connect from PC side: " +
            "PC Bluetooth list > tap this phone > Connect."
    }

    fun disconnect() {
        host?.let { hid?.disconnect(it) }
    }

    /** Press a key with modifiers. */
    fun press(mod: Int, key: Int): Boolean {
        val h = host ?: return false
        val r = byteArrayOf(mod.toByte(), 0, key.toByte(), 0, 0, 0, 0, 0)
        return hid?.sendReport(h, 1, r) == true
    }

    /** Release all keys. */
    fun release(): Boolean {
        val h = host ?: return false
        return hid?.sendReport(h, 1, ByteArray(8)) == true
    }

    fun stop() {
        try {
            hid?.unregisterApp()
        } catch (_: Exception) {
        }
        hid?.let { adapter?.closeProfileProxy(BluetoothProfile.HID_DEVICE, it) }
        hid = null
        host = null
    }
}
