package com.donatellatech.pintacastmobile

import android.content.Context
import android.net.Uri
import android.net.wifi.WifiManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.util.Log

/**
 * El núcleo del transmisor dentro de la app (uno por proceso).
 *
 * - Lo arranca la actividad o el servicio, lo que llegue antes; lo para el servicio al terminar.
 * - Guarda el último estado recibido y avisa a los observadores en el hilo principal.
 * - Abre los archivos content:// cuando el TV los pide ([openFd]).
 */
object SenderEngine : SenderListener {

    /** Avisos en el hilo principal. */
    interface Observer {
        fun onDevicesChanged() {}
        fun onStatusChanged() {}
        fun onQueueChanged() {}
    }

    private const val TAG = "PintaCast"
    private const val PORT = 39530

    private val main = Handler(Looper.getMainLooper())
    private val observers = mutableListOf<Observer>()
    private lateinit var app: Context
    private var multicastLock: WifiManager.MulticastLock? = null

    var running = false
        private set
    var devices: List<Device> = emptyList()
        private set
    var status = Status()
        private set
    var queue = QueueState()
        private set

    /** Nombre con el que otros PintaCast ven la cola de este teléfono. */
    val displayName: String
        get() = "PintaCast (" + Build.MODEL + ")"

    /** Arranca el núcleo si no está en marcha. Hilo principal. */
    fun ensureStarted(context: Context): Boolean {
        if (running) return true
        app = context.applicationContext
        // Sin este bloqueo, muchos teléfonos descartan el multicast (SSDP) y no se ve ningún TV.
        try {
            val wifi = app.getSystemService(Context.WIFI_SERVICE) as WifiManager
            multicastLock = wifi.createMulticastLock("PintaCast").apply {
                setReferenceCounted(false)
                acquire()
            }
        } catch (e: Exception) {
            Log.w(TAG, "MulticastLock: $e")
        }
        running = SenderNative.start(this, PORT, displayName)
        if (!running) Log.e(TAG, "No se pudo arrancar el núcleo")
        return running
    }

    /** Para el núcleo (lo llama el servicio al terminar). Hilo principal. */
    fun shutdown() {
        if (!running) return
        SenderNative.stop()
        running = false
        multicastLock?.let { if (it.isHeld) it.release() }
        multicastLock = null
        devices = emptyList()
        status = Status()
        queue = QueueState()
    }

    fun addObserver(o: Observer) {
        if (o !in observers) observers.add(o)
    }

    fun removeObserver(o: Observer) {
        observers.remove(o)
    }

    // --- SenderListener (hilo del núcleo) ---
    override fun onDevices(json: String) {
        val d = Device.parseList(json)
        main.post {
            devices = d
            observers.toList().forEach { it.onDevicesChanged() }
        }
    }

    override fun onStatus(json: String) {
        val s = Status.parse(json)
        main.post {
            status = s
            observers.toList().forEach { it.onStatusChanged() }
        }
    }

    override fun onQueue(json: String) {
        val q = QueueState.parse(json)
        main.post {
            queue = q
            observers.toList().forEach { it.onQueueChanged() }
        }
    }

    override fun openFd(ref: String): Int = try {
        app.contentResolver.openFileDescriptor(Uri.parse(ref), "r")?.detachFd() ?: -1
    } catch (e: Exception) {
        Log.w(TAG, "No se puede abrir $ref: $e")
        -1
    }
}
