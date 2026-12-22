package com.donatellatech.pintacastmobile

import androidx.annotation.Keep

/**
 * Funciones del núcleo C++ (jni_sender.cpp). Todas encolan el trabajo en el hilo del núcleo
 * y vuelven enseguida: se pueden llamar desde el hilo principal.
 *
 * Los nombres y firmas deben coincidir con jni_sender.cpp.
 */
@Keep
object SenderNative {
    init {
        System.loadLibrary("pintacast")
    }

    /** Arranca el núcleo. [port]: puerto del servidor de archivos (prueba los siguientes si está ocupado). */
    external fun start(listener: SenderListener, port: Int, name: String): Boolean
    external fun stop()
    external fun refresh()
    external fun selectDevice(id: String)
    external fun setName(name: String)

    /** Elementos en JSON (ver [MediaImport]). */
    external fun addItems(json: String, playNow: Boolean)
    external fun removeFromQueue(index: Int)
    external fun moveInQueue(from: Int, to: Int)
    external fun clearQueue()
    external fun playIndex(index: Int)

    external fun play()
    external fun pause()
    external fun togglePause()
    external fun stopPlayback()
    external fun next()
    external fun previous()
    external fun seek(seconds: Double)
    external fun seekBy(delta: Double)
    external fun setVolume(volume: Int)
    external fun setMute(muted: Boolean)

    /** [type]: [Track.AUDIO] o [Track.SUBTITLE]; id = -1 desactiva los subtítulos. */
    external fun selectTrack(type: Int, id: Int)
    external fun setSpeed(speed: Double)
    external fun setSubtitleScale(scale: Double)
    external fun setSubtitleDelay(seconds: Double)

    /** [mode]: 0 desactivado, 1 al terminar este, 2 temporizador de [minutes] minutos. */
    external fun setSleep(mode: Int, minutes: Int)

    /** Índices de [keys] en orden natural ("Episodio 2" antes que "Episodio 10"). */
    external fun naturalOrder(keys: Array<String>): IntArray

    /** ¿Vídeo o audio según la extensión? */
    external fun isMediaName(name: String): Boolean
}

/**
 * Avisos del núcleo. Llegan desde SU hilo: hay que pasarlos al hilo principal y no llamar
 * de vuelta a [SenderNative] de forma síncrona desde aquí.
 */
@Keep
interface SenderListener {
    fun onDevices(json: String)
    fun onStatus(json: String)
    fun onQueue(json: String)

    /** Descriptor de archivo para leer [ref] (content://…); -1 si no se puede. El núcleo lo cierra. */
    fun openFd(ref: String): Int
}
