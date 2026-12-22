package com.donatellatech.pintacastmobile

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.net.wifi.WifiManager
import android.os.Build
import android.os.Looper
import android.os.PowerManager
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaSessionService

/**
 * Servicio que mantiene vivo el núcleo mientras el TV reproduce:
 * - este teléfono sirve los archivos de la cola aunque la app esté cerrada o la pantalla apagada;
 * - Media3 muestra la notificación con los controles (y pone el servicio en primer plano
 *   mientras se reproduce).
 */
class PlaybackService : MediaSessionService(), SenderEngine.Observer {

    private var session: MediaSession? = null
    private lateinit var player: RemotePlayer
    private var wakeLock: PowerManager.WakeLock? = null
    private var wifiLock: WifiManager.WifiLock? = null

    override fun onCreate() {
        super.onCreate()
        SenderEngine.ensureStarted(this)
        player = RemotePlayer(Looper.getMainLooper())
        val open = PendingIntent.getActivity(
            this, 0, Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        session = MediaSession.Builder(this, player).setSessionActivity(open).build()
        SenderEngine.addObserver(this)
    }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaSession? = session

    override fun onStatusChanged() {
        player.refresh()
        updateLocks()
    }

    override fun onQueueChanged() = player.refresh()

    override fun onDevicesChanged() = player.refresh()

    /** Con la app cerrada: si no se está reproduciendo nada, el servicio y el núcleo terminan. */
    override fun onTaskRemoved(rootIntent: Intent?) {
        val s = SenderEngine.status
        if (!(s.playing || s.state == "PAUSED_PLAYBACK")) stopSelf()
    }

    override fun onDestroy() {
        SenderEngine.removeObserver(this)
        session?.run {
            player.release()
            release()
        }
        session = null
        releaseLocks()
        SenderEngine.shutdown()
        super.onDestroy()
    }

    /** Mientras el TV reproduce o está en pausa, la wifi y el procesador no se duermen. */
    private fun updateLocks() {
        val s = SenderEngine.status
        val active = s.deviceId.isNotEmpty() && (s.playing || s.state == "PAUSED_PLAYBACK")
        if (active) acquireLocks() else releaseLocks()
    }

    @Suppress("DEPRECATION")
    private fun acquireLocks() {
        if (wakeLock == null) {
            val pm = getSystemService(Context.POWER_SERVICE) as PowerManager
            wakeLock = pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "PintaCast:serving").apply {
                setReferenceCounted(false)
                acquire(6 * 60 * 60 * 1000L)   // límite de seguridad: 6 h
            }
        }
        if (wifiLock == null) {
            val wm = applicationContext.getSystemService(Context.WIFI_SERVICE) as WifiManager
            val mode = if (Build.VERSION.SDK_INT >= 29) WifiManager.WIFI_MODE_FULL_LOW_LATENCY
                       else WifiManager.WIFI_MODE_FULL_HIGH_PERF
            wifiLock = wm.createWifiLock(mode, "PintaCast:serving").apply {
                setReferenceCounted(false)
                acquire()
            }
        }
    }

    private fun releaseLocks() {
        wakeLock?.let { if (it.isHeld) it.release() }
        wakeLock = null
        wifiLock?.let { if (it.isHeld) it.release() }
        wifiLock = null
    }
}
