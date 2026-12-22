package com.donatellatech.pintacastmobile

import android.Manifest
import android.app.Activity
import android.app.AlertDialog
import android.content.Intent
import android.content.SharedPreferences
import android.content.pm.PackageManager
import android.content.res.Configuration
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.text.InputType
import android.util.Log
import android.view.View
import android.widget.AdapterView
import android.widget.ArrayAdapter
import android.widget.Button
import android.widget.EditText
import android.widget.ImageButton
import android.widget.LinearLayout
import android.widget.PopupMenu
import android.widget.SeekBar
import android.widget.Spinner
import android.widget.TextView
import android.widget.Toast
import androidx.core.content.IntentCompat
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.recyclerview.widget.ItemTouchHelper
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import java.util.Locale
import java.util.concurrent.Executors
import kotlin.math.abs
import kotlin.math.roundToInt
import org.json.JSONArray

/**
 * Pantalla principal de PintaCast: elegir el TV, armar la cola y controlar la reproducción.
 *
 * La lógica está en el núcleo C++ ([SenderNative]); aquí solo se muestra el estado que llega
 * de [SenderEngine] y se envían las órdenes. Si el TV reproduce la cola de otro PintaCast,
 * la lista muestra esa cola y las acciones se aplican a ella (modo «controlar»).
 */
class MainActivity : Activity(), SenderEngine.Observer {

    companion object {
        private const val TAG = "PintaCast"
        private const val REQ_FILES = 1
        private const val REQ_FOLDER = 2
        private const val REQ_OPEN_LIST = 3
        private const val REQ_SAVE_LIST = 4
        private const val REQ_NOTIFICATIONS = 5
        private const val PREF_LAST_DEVICE = "last_device"
        private const val PREF_ASKED_NOTIFICATIONS = "asked_notifications"
        private val SPEEDS = doubleArrayOf(0.75, 1.0, 1.25, 1.5, 1.75, 2.0)
        private val SLEEP_MINUTES = intArrayOf(15, 30, 45, 60, 90, 120)
    }

    private val main = Handler(Looper.getMainLooper())
    private val io = Executors.newSingleThreadExecutor()
    private lateinit var prefs: SharedPreferences

    private lateinit var devicesSpinner: Spinner
    private lateinit var deviceHint: TextView
    private lateinit var queueTitle: TextView
    private lateinit var queueList: RecyclerView
    private lateinit var queueEmpty: TextView
    private lateinit var nowTitle: TextView
    private lateinit var nowState: TextView
    private lateinit var seek: SeekBar
    private lateinit var pos: TextView
    private lateinit var dur: TextView
    private lateinit var toggle: ImageButton
    private lateinit var mute: ImageButton
    private lateinit var volume: SeekBar
    private lateinit var tracksRow: View
    private lateinit var audioBox: View
    private lateinit var subsBox: View
    private lateinit var audioSpinner: Spinner
    private lateinit var subsSpinner: Spinner

    private lateinit var adapter: QueueAdapter
    private lateinit var touchHelper: ItemTouchHelper

    private var updating = false        // cambios hechos por el programa: no se reenvían
    private var selectedId = ""
    private var userPicked = false
    private var pendingPlay = false     // reproducir en cuanto se elija un TV
    private var seeking = false
    private var dragging = false
    private var deviceIds = listOf<String>()
    private var audioIds = listOf<Int>()
    private var subIds = listOf<Int>()
    private var tracksKey = ""
    private var lastError = ""
    private var settingsView: View? = null
    private var settingsDialog: AlertDialog? = null

    // =========================================================================
    // Ciclo de vida
    // =========================================================================
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)
        prefs = getSharedPreferences("settings", MODE_PRIVATE)
        setupInsets()
        bindViews()
        if (!SenderEngine.ensureStarted(this)) toast(getString(R.string.error_start))
        // El servicio mantiene el núcleo vivo (y los archivos servidos) con la app cerrada.
        startService(Intent(this, PlaybackService::class.java))
        askNotificationPermission()
        selectedId = SenderEngine.status.deviceId
        SenderEngine.addObserver(this)
        onDevicesChanged()
        onQueueChanged()
        onStatusChanged()
        handleShare(intent)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleShare(intent)
    }

    override fun onDestroy() {
        SenderEngine.removeObserver(this)
        settingsDialog?.dismiss()
        io.shutdown()
        super.onDestroy()
    }

    private fun setupInsets() {
        val root = findViewById<View>(R.id.root)
        WindowCompat.setDecorFitsSystemWindows(window, false)
        val night = (resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES
        WindowInsetsControllerCompat(window, root).apply {
            isAppearanceLightStatusBars = !night
            isAppearanceLightNavigationBars = !night
        }
        ViewCompat.setOnApplyWindowInsetsListener(root) { v, insets ->
            val b = insets.getInsets(
                WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout() or WindowInsetsCompat.Type.ime()
            )
            v.setPadding(b.left, b.top, b.right, b.bottom)
            WindowInsetsCompat.CONSUMED
        }
    }

    private fun askNotificationPermission() {
        if (Build.VERSION.SDK_INT < 33 || prefs.getBoolean(PREF_ASKED_NOTIFICATIONS, false)) return
        if (checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
            prefs.edit().putBoolean(PREF_ASKED_NOTIFICATIONS, true).apply()
            requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), REQ_NOTIFICATIONS)
        }
    }

    // =========================================================================
    // Vistas
    // =========================================================================
    private fun bindViews() {
        devicesSpinner = findViewById(R.id.devices)
        deviceHint = findViewById(R.id.deviceHint)
        queueTitle = findViewById(R.id.queueTitle)
        queueList = findViewById(R.id.queue)
        queueEmpty = findViewById(R.id.queueEmpty)
        nowTitle = findViewById(R.id.nowTitle)
        nowState = findViewById(R.id.nowState)
        seek = findViewById(R.id.seek)
        pos = findViewById(R.id.pos)
        dur = findViewById(R.id.dur)
        toggle = findViewById(R.id.toggle)
        mute = findViewById(R.id.mute)
        volume = findViewById(R.id.volume)
        tracksRow = findViewById(R.id.tracksRow)
        audioBox = findViewById(R.id.audioBox)
        subsBox = findViewById(R.id.subsBox)
        audioSpinner = findViewById(R.id.audio)
        subsSpinner = findViewById(R.id.subs)

        findViewById<View>(R.id.refresh).setOnClickListener { SenderNative.refresh() }
        findViewById<View>(R.id.menu).setOnClickListener { showMenu(it) }
        findViewById<View>(R.id.addFiles).setOnClickListener { pickFiles() }
        findViewById<View>(R.id.addFolder).setOnClickListener { pickFolder() }
        findViewById<View>(R.id.addUrl).setOnClickListener { askUrl() }
        findViewById<View>(R.id.prev).setOnClickListener { SenderNative.previous() }
        findViewById<View>(R.id.next).setOnClickListener { SenderNative.next() }
        findViewById<View>(R.id.stop).setOnClickListener { SenderNative.stopPlayback() }
        findViewById<Button>(R.id.more).setOnClickListener { showSettings() }
        toggle.setOnClickListener {
            if (selectedId.isEmpty()) toast(getString(R.string.error_no_device)) else SenderNative.togglePause()
        }
        mute.setOnClickListener { SenderNative.setMute(!SenderEngine.status.muted) }

        devicesSpinner.onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
            override fun onItemSelected(parent: AdapterView<*>?, view: View?, position: Int, id: Long) {
                if (updating) return
                val devId = deviceIds.getOrNull(position) ?: return
                if (devId.isEmpty() || devId == selectedId) return
                userPicked = true
                selectDevice(devId)
            }

            override fun onNothingSelected(parent: AdapterView<*>?) {}
        }

        seek.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(sb: SeekBar, progress: Int, fromUser: Boolean) {
                if (fromUser) pos.text = fmt(progress.toDouble())
            }

            override fun onStartTrackingTouch(sb: SeekBar) {
                seeking = true
            }

            override fun onStopTrackingTouch(sb: SeekBar) {
                seeking = false
                SenderNative.seek(sb.progress.toDouble())
            }
        })
        volume.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(sb: SeekBar, progress: Int, fromUser: Boolean) {
                if (fromUser) SenderNative.setVolume(progress)
            }

            override fun onStartTrackingTouch(sb: SeekBar) {}
            override fun onStopTrackingTouch(sb: SeekBar) {}
        })

        audioSpinner.onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
            override fun onItemSelected(parent: AdapterView<*>?, view: View?, position: Int, id: Long) {
                val trackId = audioIds.getOrNull(position) ?: return
                val selected = SenderEngine.status.tracks.firstOrNull { it.type == Track.AUDIO && it.selected }?.id
                if (!updating && trackId != selected) SenderNative.selectTrack(Track.AUDIO, trackId)
            }

            override fun onNothingSelected(parent: AdapterView<*>?) {}
        }
        subsSpinner.onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
            override fun onItemSelected(parent: AdapterView<*>?, view: View?, position: Int, id: Long) {
                val trackId = subIds.getOrNull(position) ?: return
                val selected = SenderEngine.status.tracks.firstOrNull { it.type == Track.SUBTITLE && it.selected }?.id ?: -1
                if (!updating && trackId != selected) SenderNative.selectTrack(Track.SUBTITLE, trackId)
            }

            override fun onNothingSelected(parent: AdapterView<*>?) {}
        }

        adapter = QueueAdapter(
            onPlay = { index ->
                if (selectedId.isEmpty()) toast(getString(R.string.error_no_device)) else SenderNative.playIndex(index)
            },
            onStartDrag = { holder -> touchHelper.startDrag(holder) },
        )
        queueList.layoutManager = LinearLayoutManager(this)
        queueList.adapter = adapter
        touchHelper = ItemTouchHelper(object : ItemTouchHelper.SimpleCallback(
            ItemTouchHelper.UP or ItemTouchHelper.DOWN, ItemTouchHelper.START or ItemTouchHelper.END,
        ) {
            private var from = -1
            private var to = -1

            override fun isLongPressDragEnabled() = false

            override fun onMove(rv: RecyclerView, vh: RecyclerView.ViewHolder, target: RecyclerView.ViewHolder): Boolean {
                val a = vh.bindingAdapterPosition
                val b = target.bindingAdapterPosition
                if (a == RecyclerView.NO_POSITION || b == RecyclerView.NO_POSITION) return false
                if (from < 0) from = a
                to = b
                adapter.moveLocal(a, b)
                return true
            }

            override fun onSwiped(vh: RecyclerView.ViewHolder, direction: Int) {
                val p = vh.bindingAdapterPosition
                if (p != RecyclerView.NO_POSITION) SenderNative.removeFromQueue(p)
            }

            override fun onSelectedChanged(vh: RecyclerView.ViewHolder?, actionState: Int) {
                super.onSelectedChanged(vh, actionState)
                if (actionState == ItemTouchHelper.ACTION_STATE_DRAG) dragging = true
            }

            override fun clearView(rv: RecyclerView, vh: RecyclerView.ViewHolder) {
                super.clearView(rv, vh)
                if (dragging) {
                    dragging = false
                    if (from >= 0 && to >= 0 && from != to) SenderNative.moveInQueue(from, to)
                    else adapter.submit(SenderEngine.queue)
                }
                from = -1
                to = -1
            }
        })
        touchHelper.attachToRecyclerView(queueList)
    }

    private fun selectDevice(id: String) {
        selectedId = id
        prefs.edit().putString(PREF_LAST_DEVICE, id).apply()
        SenderNative.selectDevice(id)
        // Lo añadido antes de elegir el TV (p. ej. «Compartir»): se empieza ya.
        if (pendingPlay && SenderEngine.queue.items.isNotEmpty()) SenderNative.playIndex(0)
        pendingPlay = false
    }

    // =========================================================================
    // Avisos del núcleo
    // =========================================================================
    override fun onDevicesChanged() {
        val list = SenderEngine.devices
        deviceIds = listOf("") + list.map { it.id }
        val labels = listOf(getString(R.string.choose_device)) +
            list.map { if (it.pintaTV) it.name + " · " + getString(R.string.badge_pintatv) else it.name }
        updating = true
        devicesSpinner.adapter = ArrayAdapter(this, android.R.layout.simple_spinner_item, labels).apply {
            setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item)
        }
        devicesSpinner.setSelection(deviceIds.indexOf(selectedId).coerceAtLeast(0), false)
        updating = false
        deviceHint.visibility = if (list.isEmpty()) View.VISIBLE else View.GONE

        // Se vuelve a elegir el último TV usado en cuanto aparece.
        if (selectedId.isEmpty() && !userPicked) {
            val last = prefs.getString(PREF_LAST_DEVICE, "") ?: ""
            val i = deviceIds.indexOf(last)
            if (last.isNotEmpty() && i > 0) {
                selectDevice(last)
                updating = true
                devicesSpinner.setSelection(i, false)
                updating = false
            }
        }
    }

    override fun onQueueChanged() {
        val q = SenderEngine.queue
        if (!dragging) adapter.submit(q)
        queueEmpty.visibility = if (q.items.isEmpty()) View.VISIBLE else View.GONE
        queueTitle.text = if (q.remote) getString(R.string.queue_of, q.owner) else getString(R.string.queue)
        if (q.remote) queueTitle.setOnClickListener { toast(getString(R.string.remote_hint), true) }
        else queueTitle.setOnClickListener(null)
        updateNowTitle()
    }

    override fun onStatusChanged() {
        val s = SenderEngine.status
        updating = true
        updateNowTitle()
        nowState.text = stateText(s)
        if (!seeking) {
            seek.max = maxOf(1, s.duration.toInt())
            seek.progress = s.position.toInt()
            pos.text = fmt(s.position)
        }
        dur.text = fmt(s.duration)
        seek.isEnabled = s.duration > 0
        toggle.setImageResource(if (s.playing) R.drawable.ic_pause else R.drawable.ic_play)
        volume.isEnabled = s.volume >= 0
        if (s.volume >= 0 && !volume.isPressed) volume.progress = s.volume
        mute.setImageResource(if (s.muted) R.drawable.ic_volume_off else R.drawable.ic_volume)
        updateTracks(s)
        updateSettingsDialog()
        updating = false
        if (s.error.isNotEmpty() && s.error != lastError) toast(errorText(s.error, s.errorDetail))
        lastError = s.error
    }

    private fun updateNowTitle() {
        nowTitle.text = SenderEngine.queue.items.getOrNull(SenderEngine.status.current)?.title ?: ""
    }

    private fun stateText(s: Status): String {
        if (s.deviceId.isEmpty()) return ""
        if (!s.reachable) return getString(R.string.state_unreachable)
        val base = getString(
            when (s.state) {
                "PLAYING" -> R.string.state_playing
                "PAUSED_PLAYBACK" -> R.string.state_paused
                "TRANSITIONING" -> R.string.state_loading
                "STOPPED" -> R.string.state_stopped
                else -> R.string.state_nothing
            }
        )
        return when {
            s.sleep == "timer" && s.sleepRemaining > 0 -> "$base · 💤 " + fmt(s.sleepRemaining.toDouble())
            s.sleep == "after_current" -> "$base · 💤"
            else -> base
        }
    }

    private fun errorText(key: String, detail: String): String {
        val text = when (key) {
            "error.load" -> getString(R.string.error_load)
            "error.play" -> getString(R.string.error_play)
            "error.no_device" -> getString(R.string.error_no_device)
            else -> key
        }
        return if (detail.isEmpty()) text else "$text ($detail)"
    }

    private fun updateTracks(s: Status) {
        val key = s.tracks.joinToString("|") { "${it.type}:${it.id}:${it.selected}:${it.label}" }
        if (key == tracksKey) return
        tracksKey = key
        val audio = s.tracks.filter { it.type == Track.AUDIO }
        val subs = s.tracks.filter { it.type == Track.SUBTITLE }
        tracksRow.visibility = if (audio.size > 1 || subs.isNotEmpty()) View.VISIBLE else View.GONE
        audioBox.visibility = if (audio.size > 1) View.VISIBLE else View.GONE
        subsBox.visibility = if (subs.isNotEmpty()) View.VISIBLE else View.GONE

        audioIds = audio.map { it.id }
        audioSpinner.adapter = spinnerAdapter(audio.map { it.label })
        audioSpinner.setSelection(audio.indexOfFirst { it.selected }.coerceAtLeast(0), false)

        subIds = listOf(-1) + subs.map { it.id }
        subsSpinner.adapter = spinnerAdapter(listOf(getString(R.string.subtitles_off)) + subs.map { it.label })
        subsSpinner.setSelection(subs.indexOfFirst { it.selected } + 1, false)
    }

    private fun spinnerAdapter(labels: List<String>) =
        ArrayAdapter(this, android.R.layout.simple_spinner_item, labels).apply {
            setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item)
        }

    // =========================================================================
    // Ajustes de la sesión: subtítulos, velocidad y apagado (no se guardan)
    // =========================================================================
    private fun showSettings() {
        val v = layoutInflater.inflate(R.layout.dialog_settings, null)
        settingsView = v
        val speed = v.findViewById<Spinner>(R.id.speed)
        speed.adapter = spinnerAdapter(SPEEDS.map { fmtSpeed(it) })
        val sleep = v.findViewById<Spinner>(R.id.sleep)
        sleep.adapter = spinnerAdapter(
            listOf(getString(R.string.sleep_off), getString(R.string.sleep_after)) +
                SLEEP_MINUTES.map { getString(R.string.sleep_minutes, it) }
        )
        v.findViewById<View>(R.id.subSmaller).setOnClickListener {
            SenderNative.setSubtitleScale(maxOf(0.3, round1(SenderEngine.status.subScale - 0.1)))
        }
        v.findViewById<View>(R.id.subBigger).setOnClickListener {
            SenderNative.setSubtitleScale(minOf(4.0, round1(SenderEngine.status.subScale + 0.1)))
        }
        v.findViewById<View>(R.id.subEarlier).setOnClickListener {
            SenderNative.setSubtitleDelay(round1(SenderEngine.status.subDelay - 0.1))
        }
        v.findViewById<View>(R.id.subLater).setOnClickListener {
            SenderNative.setSubtitleDelay(round1(SenderEngine.status.subDelay + 0.1))
        }
        speed.onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
            override fun onItemSelected(parent: AdapterView<*>?, view: View?, position: Int, id: Long) {
                val value = SPEEDS.getOrNull(position) ?: return
                if (abs(value - SenderEngine.status.speed) > 0.01) SenderNative.setSpeed(value)
            }

            override fun onNothingSelected(parent: AdapterView<*>?) {}
        }
        sleep.onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
            override fun onItemSelected(parent: AdapterView<*>?, view: View?, position: Int, id: Long) {
                val now = SenderEngine.status.sleep
                when {
                    position == 0 -> if (now != "off") SenderNative.setSleep(0, 0)
                    position == 1 -> if (now != "after_current") SenderNative.setSleep(1, 0)
                    sleep.tag != position -> SenderNative.setSleep(2, SLEEP_MINUTES[position - 2])
                }
                sleep.tag = position
            }

            override fun onNothingSelected(parent: AdapterView<*>?) {}
        }
        // Selección inicial según el estado (sin enviar nada: los oyentes comparan con el estado).
        speed.setSelection(nearestSpeed(SenderEngine.status.speed), false)
        val st = SenderEngine.status.sleep
        val initialSleep = when (st) {
            "after_current" -> 1
            "timer" -> nearestSleep(SenderEngine.status.sleepRemaining)
            else -> 0
        }
        sleep.tag = initialSleep
        sleep.setSelection(initialSleep, false)

        settingsDialog = AlertDialog.Builder(this)
            .setTitle(R.string.settings_title)
            .setView(v)
            .setPositiveButton(R.string.ok, null)
            .setOnDismissListener {
                settingsDialog = null
                settingsView = null
            }
            .show()
        updateSettingsDialog()
    }

    private fun updateSettingsDialog() {
        val v = settingsView ?: return
        val s = SenderEngine.status
        val hasSubs = s.tracks.any { it.type == Track.SUBTITLE }
        v.findViewById<View>(R.id.subSizeRow).visibility = if (s.canSubScale && hasSubs) View.VISIBLE else View.GONE
        v.findViewById<View>(R.id.subDelayRow).visibility = if (s.canSubDelay && hasSubs) View.VISIBLE else View.GONE
        v.findViewById<View>(R.id.speedRow).visibility = if (s.canSpeed) View.VISIBLE else View.GONE
        v.findViewById<View>(R.id.onlyPinta).visibility =
            if (!s.canSpeed && !s.canSubScale && !s.canSubDelay) View.VISIBLE else View.GONE
        v.findViewById<TextView>(R.id.subSize).text = "${(s.subScale * 100).roundToInt()} %"
        v.findViewById<TextView>(R.id.subDelay).text = String.format(Locale.US, "%.1f", s.subDelay)
        val speed = v.findViewById<Spinner>(R.id.speed)
        val wanted = nearestSpeed(s.speed)
        if (speed.selectedItemPosition != wanted) speed.setSelection(wanted, false)
        v.findViewById<TextView>(R.id.sleepLeft).text =
            if (s.sleep == "timer" && s.sleepRemaining > 0) getString(R.string.sleep_left, fmt(s.sleepRemaining.toDouble())) else ""
        val sleep = v.findViewById<Spinner>(R.id.sleep)
        if (s.sleep == "off" && sleep.selectedItemPosition != 0) {
            sleep.tag = 0
            sleep.setSelection(0, false)
        }
    }

    private fun nearestSpeed(v: Double) = SPEEDS.indices.minByOrNull { abs(SPEEDS[it] - v) } ?: 1

    private fun nearestSleep(remainingSec: Int): Int {
        val m = remainingSec / 60.0
        return 2 + (SLEEP_MINUTES.indices.firstOrNull { SLEEP_MINUTES[it] >= m } ?: SLEEP_MINUTES.lastIndex)
    }

    private fun round1(v: Double) = (v * 10).roundToInt() / 10.0

    private fun fmtSpeed(v: Double): String {
        val t = if (v == v.toLong().toDouble()) v.toLong().toString() else v.toString()
        return "$t×"
    }

    // =========================================================================
    // Añadir a la cola
    // =========================================================================
    private fun pickFiles() {
        val i = Intent(Intent.ACTION_OPEN_DOCUMENT)
            .addCategory(Intent.CATEGORY_OPENABLE)
            .setType("*/*")
            .putExtra(Intent.EXTRA_ALLOW_MULTIPLE, true)
            .putExtra(
                Intent.EXTRA_MIME_TYPES,
                arrayOf("video/*", "audio/*", "image/*", "application/x-subrip", "text/*", "application/octet-stream"),
            )
        startActivityForResult(i, REQ_FILES)
    }

    private fun pickFolder() {
        startActivityForResult(Intent(Intent.ACTION_OPEN_DOCUMENT_TREE), REQ_FOLDER)
    }

    private fun openList() {
        val i = Intent(Intent.ACTION_OPEN_DOCUMENT)
            .addCategory(Intent.CATEGORY_OPENABLE)
            .setType("*/*")
            .putExtra(
                Intent.EXTRA_MIME_TYPES,
                arrayOf(
                    "audio/x-mpegurl", "audio/mpegurl", "application/vnd.apple.mpegurl", "application/x-mpegurl",
                    "text/*", "application/octet-stream",
                ),
            )
        startActivityForResult(i, REQ_OPEN_LIST)
    }

    private fun saveList() {
        val i = Intent(Intent.ACTION_CREATE_DOCUMENT)
            .addCategory(Intent.CATEGORY_OPENABLE)
            .setType("audio/x-mpegurl")
            .putExtra(Intent.EXTRA_TITLE, "PintaCast.m3u8")
        startActivityForResult(i, REQ_SAVE_LIST)
    }

    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (resultCode != RESULT_OK || data == null) return
        when (requestCode) {
            REQ_FILES -> {
                val uris = mutableListOf<Uri>()
                data.clipData?.let { c -> for (k in 0 until c.itemCount) uris.add(c.getItemAt(k).uri) }
                data.data?.let { uris.add(it) }
                uris.forEach { keepAccess(it) }
                importAsync { MediaImport.fromUris(this, uris, openNow = false) }
            }
            REQ_FOLDER -> data.data?.let { tree ->
                keepAccess(tree)
                importAsync { MediaImport.fromTree(this, tree) }
            }
            REQ_OPEN_LIST -> data.data?.let { uri ->
                io.execute {
                    val text = try {
                        contentResolver.openInputStream(uri)?.use { it.readBytes().toString(Charsets.UTF_8) }
                    } catch (e: Exception) {
                        null
                    }
                    if (text == null) {
                        main.post { toast(getString(R.string.list_read_error)) }
                        return@execute
                    }
                    val (items, skipped) = MediaImport.fromM3u(this, text)
                    main.post {
                        if (skipped > 0) toast(getString(R.string.list_skipped, skipped), true)
                        addItems(items)
                    }
                }
            }
            REQ_SAVE_LIST -> data.data?.let { uri ->
                val text = MediaImport.toM3u(SenderEngine.queue)
                io.execute {
                    val ok = try {
                        contentResolver.openOutputStream(uri, "wt")?.use { it.write(text.toByteArray(Charsets.UTF_8)) } != null
                    } catch (e: Exception) {
                        false
                    }
                    main.post { toast(getString(if (ok) R.string.list_saved else R.string.list_save_error)) }
                }
            }
        }
    }

    /** Conserva el permiso de lectura (para servir el archivo más tarde y para las listas guardadas). */
    private fun keepAccess(uri: Uri) {
        try {
            contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
        } catch (e: Exception) {
            Log.d(TAG, "Sin permiso persistente para $uri")
        }
    }

    private fun importAsync(work: () -> JSONArray) {
        io.execute {
            val items = try {
                work()
            } catch (e: Exception) {
                Log.w(TAG, "Importar: $e")
                JSONArray()
            }
            main.post { addItems(items) }
        }
    }

    private fun addItems(items: JSONArray) {
        if (items.length() == 0) {
            toast(getString(R.string.nothing_found))
            return
        }
        val q = SenderEngine.queue
        val hasDevice = selectedId.isNotEmpty()
        // Cola vacía y TV elegido: se empieza a reproducir enseguida.
        val playNow = q.items.isEmpty() && hasDevice
        if (q.items.isEmpty() && !hasDevice) pendingPlay = true
        SenderNative.addItems(items.toString(), playNow)
        if (items.length() > 1) toast(getString(R.string.added, items.length()))
    }

    private fun askUrl() {
        val pad = (16 * resources.displayMetrics.density).toInt()
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(pad + pad / 2, pad / 2, pad + pad / 2, 0)
        }
        val url = EditText(this).apply {
            hint = getString(R.string.url_hint)
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_URI
            isSingleLine = true
        }
        val title = EditText(this).apply {
            hint = getString(R.string.url_name_hint)
            isSingleLine = true
        }
        box.addView(url)
        box.addView(title)
        AlertDialog.Builder(this)
            .setTitle(R.string.url_title)
            .setView(box)
            .setNegativeButton(R.string.cancel, null)
            .setPositiveButton(R.string.add) { _, _ ->
                val u = url.text.toString().trim()
                if (MediaImport.isUrl(u)) addItems(JSONArray().put(MediaImport.urlItem(u, title.text.toString().trim())))
                else toast(getString(R.string.error_url))
            }
            .show()
    }

    /** «Compartir» desde otra app: archivos (se abren ya: el permiso es temporal) o un enlace. */
    private fun handleShare(intent: Intent?) {
        intent ?: return
        when (intent.action) {
            Intent.ACTION_SEND -> {
                val uri = IntentCompat.getParcelableExtra(intent, Intent.EXTRA_STREAM, Uri::class.java)
                if (uri != null) {
                    importAsync { MediaImport.fromUris(this, listOf(uri), openNow = true) }
                } else {
                    val text = intent.getStringExtra(Intent.EXTRA_TEXT) ?: ""
                    val link = Regex("""(https?|rtsp)://\S+""").find(text)?.value
                    if (link != null) {
                        addItems(JSONArray().put(MediaImport.urlItem(link, intent.getStringExtra(Intent.EXTRA_SUBJECT) ?: "")))
                    } else {
                        toast(getString(R.string.error_url))
                    }
                }
            }
            Intent.ACTION_SEND_MULTIPLE -> {
                val uris = IntentCompat.getParcelableArrayListExtra(intent, Intent.EXTRA_STREAM, Uri::class.java)
                if (!uris.isNullOrEmpty()) importAsync { MediaImport.fromUris(this, uris, openNow = true) }
            }
            else -> return
        }
        intent.action = Intent.ACTION_MAIN   // no repetir al recrear la actividad
    }

    // =========================================================================
    // Menú
    // =========================================================================
    private fun showMenu(anchor: View) {
        val q = SenderEngine.queue
        val popup = PopupMenu(this, anchor)
        popup.menu.add(0, 1, 0, R.string.open_list)
        popup.menu.add(0, 2, 1, R.string.save_list).isEnabled = !q.remote && q.items.isNotEmpty()
        popup.menu.add(0, 3, 2, R.string.clear_queue).isEnabled = q.items.isNotEmpty()
        popup.menu.add(0, 4, 3, R.string.about)
        popup.setOnMenuItemClickListener {
            when (it.itemId) {
                1 -> openList()
                2 -> saveList()
                3 -> SenderNative.clearQueue()
                4 -> showAbout()
            }
            true
        }
        popup.show()
    }

    private fun showAbout() {
        AlertDialog.Builder(this)
            .setTitle(getString(R.string.app_name) + " " + BuildConfig.VERSION_NAME)
            .setMessage(R.string.about_text)
            .setPositiveButton(R.string.ok, null)
            .show()
    }

    // =========================================================================
    private fun toast(text: String, long: Boolean = false) {
        Toast.makeText(this, text, if (long) Toast.LENGTH_LONG else Toast.LENGTH_SHORT).show()
    }

    private fun fmt(seconds: Double): String {
        val s = maxOf(0, seconds.toInt())
        val h = s / 3600
        val m = (s / 60) % 60
        val x = s % 60
        return if (h > 0) String.format(Locale.US, "%d:%02d:%02d", h, m, x) else String.format(Locale.US, "%d:%02d", m, x)
    }
}
