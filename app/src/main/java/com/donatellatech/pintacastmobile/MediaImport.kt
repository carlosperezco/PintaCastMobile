package com.donatellatech.pintacastmobile

import android.content.ContentResolver
import android.content.Context
import android.net.Uri
import android.provider.DocumentsContract
import android.provider.OpenableColumns
import android.util.Log
import org.json.JSONArray
import org.json.JSONObject

/**
 * Convierte lo que elige el usuario (archivos, carpetas, listas .m3u, enlaces, «Compartir»)
 * en elementos para la cola, en el JSON que espera el núcleo:
 *
 *   {"title":"…","url":"https://…"}
 *   {"title":"…","name":"Película.mkv","ref":"content://…","subs":[{"name":"Película.srt","ref":"content://…"}]}
 *
 * Los subtítulos (.srt, .vtt, .ass) van con el vídeo del mismo nombre: «Película.srt» o «Película.es.srt».
 * Hilo de fondo: consulta el proveedor de documentos.
 */
object MediaImport {

    private const val TAG = "PintaCast"
    private val SUB_EXT = setOf("srt", "vtt", "ass", "ssa")
    private val URL_SCHEMES = setOf("http", "https", "rtsp", "rtmp", "mms")

    class Doc(val uri: Uri, val name: String)

    fun ext(name: String) = name.substringAfterLast('.', "").lowercase()
    fun stem(name: String) = name.substringBeforeLast('.', name)
    fun isSubtitle(name: String) = ext(name) in SUB_EXT
    fun isUrl(s: String) = (Uri.parse(s.trim()).scheme?.lowercase() ?: "") in URL_SCHEMES

    fun displayName(cr: ContentResolver, uri: Uri): String {
        try {
            cr.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
                if (c.moveToFirst() && !c.isNull(0)) return c.getString(0)
            }
        } catch (e: Exception) {
            Log.w(TAG, "Nombre de $uri: $e")
        }
        return Uri.decode(uri.lastPathSegment ?: "").substringAfterLast('/').ifEmpty { "?" }
    }

    /** Ordena por [key] en orden natural (el mismo que el núcleo y la versión de PC). */
    fun <T> naturalSort(list: List<T>, key: (T) -> String): List<T> {
        if (list.size < 2) return list
        val order = SenderNative.naturalOrder(list.map(key).toTypedArray())
        return order.map { list[it] }
    }

    fun urlItem(url: String, title: String = ""): JSONObject =
        JSONObject().put("url", url.trim()).put("title", title)

    /** Vídeos con sus subtítulos. [openNow]: abrir ya los archivos (contenido compartido). */
    private fun items(cr: ContentResolver, media: List<Doc>, subs: List<Doc>, openNow: Boolean): JSONArray {
        val out = JSONArray()
        for (m in media) {
            val st = stem(m.name).lowercase()
            val o = JSONObject().put("title", stem(m.name)).put("name", m.name).put("ref", m.uri.toString())
            if (openNow) o.put("fd", openFd(cr, m.uri))
            val sa = JSONArray()
            for (s in subs) {
                val ss = stem(s.name).lowercase()
                if (ss == st || ss.startsWith("$st.")) {
                    val so = JSONObject().put("name", s.name).put("ref", s.uri.toString())
                    if (openNow) so.put("fd", openFd(cr, s.uri))
                    sa.put(so)
                }
            }
            if (sa.length() > 0) o.put("subs", sa)
            out.put(o)
        }
        return out
    }

    private fun openFd(cr: ContentResolver, uri: Uri): Int = try {
        cr.openFileDescriptor(uri, "r")?.detachFd() ?: -1
    } catch (e: Exception) {
        -1
    }

    /** Archivos elegidos o compartidos (los subtítulos sueltos se asocian a su vídeo). */
    fun fromUris(context: Context, uris: List<Uri>, openNow: Boolean): JSONArray {
        val cr = context.contentResolver
        val docs = uris.distinct().map { Doc(it, displayName(cr, it)) }
        val subs = docs.filter { isSubtitle(it.name) }
        val media = naturalSort(docs.filter { !isSubtitle(it.name) }) { it.name }
        return items(cr, media, subs, openNow)
    }

    /** Vídeos y audios de una carpeta y sus subcarpetas, en orden natural por ruta. */
    fun fromTree(context: Context, tree: Uri): JSONArray {
        val cr = context.contentResolver
        val media = mutableListOf<Pair<String, Doc>>()   // (ruta relativa, documento)
        val subs = mutableListOf<Doc>()

        fun walk(docId: String, prefix: String, depth: Int) {
            if (depth > 4) return
            val children = DocumentsContract.buildChildDocumentsUriUsingTree(tree, docId)
            val cols = arrayOf(
                DocumentsContract.Document.COLUMN_DOCUMENT_ID,
                DocumentsContract.Document.COLUMN_DISPLAY_NAME,
                DocumentsContract.Document.COLUMN_MIME_TYPE,
            )
            val dirs = mutableListOf<Pair<String, String>>()
            try {
                cr.query(children, cols, null, null, null)?.use { c ->
                    while (c.moveToNext()) {
                        val id = c.getString(0) ?: continue
                        val name = c.getString(1) ?: continue
                        val mime = c.getString(2) ?: ""
                        if (name.startsWith(".")) continue
                        if (mime == DocumentsContract.Document.MIME_TYPE_DIR) {
                            dirs.add(id to name)
                        } else {
                            val doc = Doc(DocumentsContract.buildDocumentUriUsingTree(tree, id), name)
                            when {
                                isSubtitle(name) -> subs.add(doc)
                                SenderNative.isMediaName(name) -> media.add(("$prefix$name") to doc)
                            }
                        }
                    }
                }
            } catch (e: Exception) {
                Log.w(TAG, "Carpeta $docId: $e")
            }
            for ((id, name) in dirs) walk(id, "$prefix$name/", depth + 1)
        }

        walk(DocumentsContract.getTreeDocumentId(tree), "", 0)
        val sorted = naturalSort(media) { it.first }.map { it.second }
        return items(cr, sorted, subs, false)
    }

    /**
     * Lista .m3u / .m3u8: enlaces y direcciones content:// (de listas guardadas en este teléfono).
     * Devuelve los elementos y cuántas entradas se omitieron (rutas de otro equipo, etc.).
     */
    fun fromM3u(context: Context, text: String): Pair<JSONArray, Int> {
        val cr = context.contentResolver
        val out = JSONArray()
        var skipped = 0
        var title = ""
        for (raw in text.removePrefix("\uFEFF").lines()) {
            val line = raw.trim()
            if (line.isEmpty()) continue
            if (line.startsWith("#")) {
                if (line.startsWith("#EXTINF:", ignoreCase = true)) title = line.substringAfter(',', "").trim()
                continue
            }
            when {
                isUrl(line) -> out.put(urlItem(line, title))
                line.startsWith("content://") -> {
                    val uri = Uri.parse(line)
                    val name = displayName(cr, uri)
                    // Solo si todavía se puede leer (permiso guardado al añadirlo).
                    val readable = try {
                        cr.openFileDescriptor(uri, "r")?.close()
                        true
                    } catch (e: Exception) {
                        false
                    }
                    if (readable && name != "?") {
                        out.put(JSONObject().put("title", title.ifEmpty { stem(name) }).put("name", name).put("ref", line))
                    } else {
                        skipped++
                    }
                }
                else -> skipped++
            }
            title = ""
        }
        return out to skipped
    }

    /** La cola como lista .m3u8: enlaces y direcciones content:// de este teléfono. */
    fun toM3u(queue: QueueState): String {
        val sb = StringBuilder("#EXTM3U\n")
        for (e in queue.items) {
            val target = when {
                e.url.isNotEmpty() -> e.url
                e.ref.isNotEmpty() -> e.ref
                else -> continue
            }
            sb.append("#EXTINF:-1,").append(e.title.replace('\n', ' ')).append('\n').append(target).append('\n')
        }
        return sb.toString()
    }
}
