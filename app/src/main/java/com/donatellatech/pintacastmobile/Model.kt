package com.donatellatech.pintacastmobile

import org.json.JSONArray
import org.json.JSONObject

/** Televisor o receptor DLNA de la red. */
data class Device(
    val id: String,
    val name: String,
    val model: String,
    val address: String,
    val pintaTV: Boolean,
) {
    companion object {
        fun parseList(json: String): List<Device> = try {
            val a = JSONArray(json)
            List(a.length()) { i ->
                val o = a.getJSONObject(i)
                Device(o.optString("id"), o.optString("name"), o.optString("model"), o.optString("address"),
                    o.optBoolean("pintaTV"))
            }
        } catch (e: Exception) {
            emptyList()
        }
    }
}

/** Pista de audio o de subtítulos (solo con PintaTV). */
data class Track(val type: Int, val id: Int, val label: String, val selected: Boolean) {
    companion object {
        const val AUDIO = 0
        const val SUBTITLE = 1
    }
}

/** Estado del dispositivo elegido. */
data class Status(
    val deviceId: String = "",
    val reachable: Boolean = false,
    /** PLAYING, PAUSED_PLAYBACK, STOPPED, TRANSITIONING, NO_MEDIA_PRESENT o vacío. */
    val state: String = "",
    val position: Double = 0.0,
    val duration: Double = 0.0,
    val volume: Int = -1,
    val muted: Boolean = false,
    val current: Int = -1,
    val error: String = "",
    val errorDetail: String = "",
    val speed: Double = 1.0,
    val subScale: Double = 1.0,
    val subDelay: Double = 0.0,
    val canSpeed: Boolean = false,
    val canSubScale: Boolean = false,
    val canSubDelay: Boolean = false,
    /** off, after_current o timer. */
    val sleep: String = "off",
    val sleepRemaining: Int = 0,
    val tracks: List<Track> = emptyList(),
) {
    val playing get() = state == "PLAYING" || state == "TRANSITIONING"

    companion object {
        fun parse(json: String): Status = try {
            val o = JSONObject(json)
            val caps = o.optJSONObject("caps") ?: JSONObject()
            val t = o.optJSONArray("tracks") ?: JSONArray()
            Status(
                deviceId = o.optString("deviceId"),
                reachable = o.optBoolean("reachable"),
                state = o.optString("state"),
                position = o.optDouble("position", 0.0),
                duration = o.optDouble("duration", 0.0),
                volume = o.optInt("volume", -1),
                muted = o.optBoolean("muted"),
                current = o.optInt("current", -1),
                error = o.optString("error"),
                errorDetail = o.optString("errorDetail"),
                speed = o.optDouble("speed", 1.0),
                subScale = o.optDouble("subScale", 1.0),
                subDelay = o.optDouble("subDelay", 0.0),
                canSpeed = caps.optBoolean("speed"),
                canSubScale = caps.optBoolean("subScale"),
                canSubDelay = caps.optBoolean("subDelay"),
                sleep = o.optString("sleep", "off"),
                sleepRemaining = o.optInt("sleepRemaining", 0),
                tracks = List(t.length()) { i ->
                    val x = t.getJSONObject(i)
                    Track(x.optInt("type"), x.optInt("id"), x.optString("label"), x.optBoolean("selected"))
                },
            )
        } catch (e: Exception) {
            Status()
        }
    }
}

/** Elemento de la cola tal como lo muestra el núcleo. */
data class QueueEntry(
    val title: String,
    val local: Boolean,
    val subtitles: Int,
    /** Enlace (elementos remotos). */
    val url: String,
    /** content://… (archivos de este teléfono), para guardar listas. */
    val ref: String,
)

/** Cola mostrada: la propia o la de otro PintaCast (modo «controlar»). */
data class QueueState(
    val items: List<QueueEntry> = emptyList(),
    val current: Int = -1,
    val remote: Boolean = false,
    val owner: String = "",
) {
    companion object {
        fun parse(json: String): QueueState = try {
            val o = JSONObject(json)
            val a = o.optJSONArray("items") ?: JSONArray()
            QueueState(
                items = List(a.length()) { i ->
                    val x = a.getJSONObject(i)
                    QueueEntry(x.optString("title"), x.optBoolean("local"), x.optInt("subtitles"),
                        x.optString("url"), x.optString("ref"))
                },
                current = o.optInt("current", -1),
                remote = o.optBoolean("remote"),
                owner = o.optString("owner"),
            )
        } catch (e: Exception) {
            QueueState()
        }
    }
}
