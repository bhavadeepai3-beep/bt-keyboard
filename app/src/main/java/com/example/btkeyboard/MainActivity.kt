package com.example.btkeyboard

import android.Manifest
import android.annotation.SuppressLint
import android.app.Activity
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothDevice
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.text.Editable
import android.text.TextWatcher
import android.view.View
import android.view.WindowManager
import android.widget.ArrayAdapter
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.RadioButton
import android.widget.SeekBar
import android.widget.Spinner
import android.widget.TextView
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

@SuppressLint("MissingPermission")
class MainActivity : Activity() {

    private lateinit var kb: HidKeyboard
    private lateinit var typer: Typer
    private var ready = false

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val queue = Channel<suspend () -> Unit>(Channel.UNLIMITED)
    private var typingJob: Job? = null
    private var suppress = false
    private var paired: List<BluetoothDevice> = emptyList()

    private lateinit var status: TextView
    private lateinit var spinner: Spinner
    private lateinit var liveInput: EditText
    private lateinit var clipPreview: EditText

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        setContentView(R.layout.activity_main)

        status = findViewById(R.id.status)
        spinner = findViewById(R.id.spinnerDevices)
        liveInput = findViewById(R.id.liveInput)
        clipPreview = findViewById(R.id.clipPreview)

        setupUi()
        ensurePermissions()
    }

    // ---------- permissions + init ----------

    private fun neededPerms(): Array<String> =
        if (Build.VERSION.SDK_INT >= 31)
            arrayOf(Manifest.permission.BLUETOOTH_CONNECT, Manifest.permission.BLUETOOTH_ADVERTISE)
        else emptyArray()

    private fun ensurePermissions() {
        val missing = neededPerms().filter { checkSelfPermission(it) != PackageManager.PERMISSION_GRANTED }
        if (missing.isEmpty()) initBt() else requestPermissions(missing.toTypedArray(), 1)
    }

    override fun onRequestPermissionsResult(code: Int, perms: Array<out String>, results: IntArray) {
        super.onRequestPermissionsResult(code, perms, results)
        if (results.isNotEmpty() && results.all { it == PackageManager.PERMISSION_GRANTED }) initBt()
        else say("Bluetooth permission needed.")
    }

    private fun initBt() {
        if (ready) return
        ready = true
        kb = HidKeyboard(this) { msg -> say(msg) }
        typer = Typer(kb)
        kb.start()
        refreshPaired()
        scope.launch { for (job in queue) job() } // live keys run in order
    }

    private fun say(msg: String) = runOnUiThread { status.text = msg }

    private fun refreshPaired() {
        paired = kb.pairedDevices()
        val names = paired.map {
            val kind = when (it.bluetoothClass?.majorDeviceClass) {
                android.bluetooth.BluetoothClass.Device.Major.COMPUTER -> "PC"
                android.bluetooth.BluetoothClass.Device.Major.PHONE -> "phone"
                android.bluetooth.BluetoothClass.Device.Major.AUDIO_VIDEO -> "audio/TV"
                else -> "other"
            }
            "${it.name ?: it.address} ($kind)"
        }
        spinner.adapter = ArrayAdapter(this, android.R.layout.simple_spinner_dropdown_item, names)
    }

    // ---------- UI ----------

    private fun setupUi() {
        findViewById<Button>(R.id.btnDiscoverable).setOnClickListener {
            val i = Intent(BluetoothAdapter.ACTION_REQUEST_DISCOVERABLE)
                .putExtra(BluetoothAdapter.EXTRA_DISCOVERABLE_DURATION, 300)
            startActivity(i)
        }
        findViewById<Button>(R.id.btnRefresh).setOnClickListener { if (ready) refreshPaired() }
        findViewById<Button>(R.id.btnConnect).setOnClickListener {
            if (!ready) return@setOnClickListener
            val d = paired.getOrNull(spinner.selectedItemPosition)
            if (d == null) say("No paired device. Pair from PC first.")
            else kb.connect(d)?.let { say(it) }
        }
        findViewById<Button>(R.id.btnReregister).setOnClickListener { if (ready) kb.reregister() }

        val panelLive = findViewById<LinearLayout>(R.id.panelLive)
        val panelClip = findViewById<LinearLayout>(R.id.panelClip)
        findViewById<RadioButton>(R.id.modeLive).setOnClickListener {
            panelLive.visibility = View.VISIBLE
            panelClip.visibility = View.GONE
        }
        findViewById<RadioButton>(R.id.modeClip).setOnClickListener {
            panelLive.visibility = View.GONE
            panelClip.visibility = View.VISIBLE
        }

        // Live mode: send each text change as keys
        liveInput.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, st: Int, c: Int, a: Int) {}
            override fun afterTextChanged(s: Editable?) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {
                if (suppress || !ready) return
                val added = s?.subSequence(start, start + count)?.toString() ?: ""
                val out = "\b".repeat(before) + added
                if (out.isNotEmpty()) queue.trySend { typer.direct(out) }
            }
        })
        fun special(id: Int, key: Int) = findViewById<Button>(id).setOnClickListener {
            if (ready) queue.trySend {
                kb.press(0, key); delay(6); kb.release()
            }
        }
        special(R.id.kEnter, KeyMap.ENTER)
        special(R.id.kBksp, KeyMap.BACKSPACE)
        special(R.id.kTab, KeyMap.TAB)
        special(R.id.kEsc, KeyMap.ESC)
        special(R.id.kLeft, KeyMap.LEFT)
        special(R.id.kUp, KeyMap.UP)
        special(R.id.kDown, KeyMap.DOWN)
        special(R.id.kRight, KeyMap.RIGHT)
        findViewById<Button>(R.id.kClear).setOnClickListener {
            suppress = true
            liveInput.setText("")
            suppress = false
        }

        // Clipboard mode
        findViewById<Button>(R.id.btnPaste).setOnClickListener { loadClipboard() }
        val humanOptions = findViewById<LinearLayout>(R.id.humanOptions)
        val styleHuman = findViewById<RadioButton>(R.id.styleHuman)
        findViewById<RadioButton>(R.id.styleDirect).setOnClickListener { humanOptions.visibility = View.GONE }
        styleHuman.setOnClickListener { humanOptions.visibility = View.VISIBLE }

        val seekWpm = findViewById<SeekBar>(R.id.seekWpm)
        val wpmLabel = findViewById<TextView>(R.id.wpmLabel)
        val seekMist = findViewById<SeekBar>(R.id.seekMist)
        val mistLabel = findViewById<TextView>(R.id.mistLabel)
        seekWpm.setOnSeekBarChangeListener(simpleSeek { wpmLabel.text = "Speed: ${it + 20} WPM" })
        seekMist.setOnSeekBarChangeListener(simpleSeek { mistLabel.text = "Mistakes: $it%" })

        findViewById<Button>(R.id.btnStart).setOnClickListener {
            if (!ready) return@setOnClickListener
            if (!kb.isConnected) {
                say("Not connected to PC.")
                return@setOnClickListener
            }
            val text = clipPreview.text.toString()
            if (text.isEmpty()) {
                say("Nothing to type. Load clipboard.")
                return@setOnClickListener
            }
            val human = styleHuman.isChecked
            val wpm = seekWpm.progress + 20
            val mist = seekMist.progress
            typingJob?.cancel()
            typingJob = scope.launch {
                try {
                    for (s in 3 downTo 1) {
                        say("Click target box on PC. Start in $s")
                        delay(1000)
                    }
                    say("Typing...")
                    val skipped = if (human) typer.human(text, wpm, mist) else typer.direct(text)
                    say(if (skipped > 0) "Done. Skipped $skipped char (no key for it)." else "Done.")
                } catch (e: CancellationException) {
                    say("Stopped.")
                    throw e
                } finally {
                    kb.release()
                }
            }
        }
        findViewById<Button>(R.id.btnStop).setOnClickListener { typingJob?.cancel() }
    }

    private fun simpleSeek(on: (Int) -> Unit) = object : SeekBar.OnSeekBarChangeListener {
        override fun onProgressChanged(s: SeekBar, p: Int, fromUser: Boolean) = on(p)
        override fun onStartTrackingTouch(s: SeekBar) {}
        override fun onStopTrackingTouch(s: SeekBar) {}
    }

    private fun loadClipboard() {
        val cm = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        val text = cm.primaryClip?.getItemAt(0)?.coerceToText(this)?.toString() ?: ""
        clipPreview.setText(text)
        val bad = KeyMap.unsupported(KeyMap.normalize(text))
        say(if (bad > 0) "Loaded. $bad char have no key and will be skipped." else "Loaded ${text.length} chars.")
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        // Android only lets the focused app read clipboard
        if (hasFocus && ready && clipPreview.text.isEmpty() &&
            findViewById<View>(R.id.panelClip).visibility == View.VISIBLE
        ) loadClipboard()
    }

    override fun onDestroy() {
        super.onDestroy()
        typingJob?.cancel()
        scope.cancel()
        if (ready) kb.stop()
    }
}
