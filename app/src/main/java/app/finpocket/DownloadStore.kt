package app.finpocket

import android.app.DownloadManager
import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

data class Segment(val type: String, val startMs: Long, val endMs: Long)
data class SubtitleFile(val file: String, val language: String?, val title: String)

enum class Status { PREPARING, DOWNLOADING, DONE, FAILED }

class DownloadEntry(
    val itemId: String,
    val serverUrl: String,
    val userId: String,
    val name: String,
    val type: String,
    val seriesName: String?,
    val seriesId: String?,
    val seasonNumber: Int?,
    val episodeNumber: Int?,
    val year: Int?,
    val overview: String?,
    val runtimeMs: Long,
    val quality: String,
    var dmId: Long = -1,
    var status: Status = Status.PREPARING,
    var error: String? = null,
    var videoFile: String = "",
    var poster: String? = null,
    var seriesPoster: String? = null,
    var subtitles: List<SubtitleFile> = emptyList(),
    var segments: List<Segment> = emptyList(),
    var positionMs: Long = 0,
    var played: Boolean = false,
    var needsSync: Boolean = false,
    var sizeBytes: Long = 0,
    val addedAt: Long = System.currentTimeMillis(),
) {
    // Transient progress (not persisted)
    @Transient var bytesSoFar: Long = 0
    @Transient var bytesTotal: Long = -1

    val displayTitle: String
        get() = if (type == "Episode" && seriesName != null) {
            val se = buildString {
                if (seasonNumber != null) append("S").append(seasonNumber)
                if (episodeNumber != null) append("E").append(episodeNumber)
            }
            if (se.isNotEmpty()) "$se · $name" else name
        } else name

    fun toJson(): JSONObject = JSONObject().apply {
        put("itemId", itemId); put("serverUrl", serverUrl); put("userId", userId)
        put("name", name); put("type", type); put("seriesName", seriesName); put("seriesId", seriesId)
        put("seasonNumber", seasonNumber); put("episodeNumber", episodeNumber); put("year", year)
        put("overview", overview); put("runtimeMs", runtimeMs); put("quality", quality)
        put("dmId", dmId); put("status", status.name); put("error", error); put("videoFile", videoFile)
        put("poster", poster); put("seriesPoster", seriesPoster)
        put("subtitles", JSONArray().apply {
            subtitles.forEach { put(JSONObject().put("file", it.file).put("language", it.language).put("title", it.title)) }
        })
        put("segments", JSONArray().apply {
            segments.forEach { put(JSONObject().put("type", it.type).put("start", it.startMs).put("end", it.endMs)) }
        })
        put("positionMs", positionMs); put("played", played); put("needsSync", needsSync)
        put("sizeBytes", sizeBytes); put("addedAt", addedAt)
    }

    companion object {
        private fun JSONObject.str(k: String): String? = if (isNull(k)) null else optString(k).ifEmpty { null }
        private fun JSONObject.int(k: String): Int? = if (isNull(k) || !has(k)) null else optInt(k)

        fun fromJson(o: JSONObject) = DownloadEntry(
            itemId = o.getString("itemId"), serverUrl = o.optString("serverUrl"), userId = o.optString("userId"),
            name = o.optString("name"), type = o.optString("type"), seriesName = o.str("seriesName"),
            seriesId = o.str("seriesId"), seasonNumber = o.int("seasonNumber"), episodeNumber = o.int("episodeNumber"),
            year = o.int("year"), overview = o.str("overview"), runtimeMs = o.optLong("runtimeMs"),
            quality = o.optString("quality"), dmId = o.optLong("dmId", -1),
            status = runCatching { Status.valueOf(o.getString("status")) }.getOrDefault(Status.FAILED),
            error = o.str("error"), videoFile = o.optString("videoFile"), poster = o.str("poster"),
            seriesPoster = o.str("seriesPoster"),
            subtitles = o.optJSONArray("subtitles")?.let { a ->
                (0 until a.length()).map { i -> a.getJSONObject(i).let { SubtitleFile(it.getString("file"), it.str("language"), it.optString("title")) } }
            } ?: emptyList(),
            segments = o.optJSONArray("segments")?.let { a ->
                (0 until a.length()).map { i -> a.getJSONObject(i).let { Segment(it.getString("type"), it.getLong("start"), it.getLong("end")) } }
            } ?: emptyList(),
            positionMs = o.optLong("positionMs"), played = o.optBoolean("played"), needsSync = o.optBoolean("needsSync"),
            sizeBytes = o.optLong("sizeBytes"), addedAt = o.optLong("addedAt"),
        )
    }
}

/** Persists downloaded items as a JSON file in private storage. */
object DownloadStore {
    private lateinit var ctx: Context
    private lateinit var file: File
    private val entries = LinkedHashMap<String, DownloadEntry>()
    private val listeners = mutableSetOf<() -> Unit>()

    fun init(c: Context) {
        ctx = c.applicationContext
        file = File(ctx.filesDir, "downloads.json")
        if (file.exists()) runCatching {
            val a = JSONArray(file.readText())
            for (i in 0 until a.length()) DownloadEntry.fromJson(a.getJSONObject(i)).let { entries[it.itemId] = it }
        }
        // Anything stuck in PREPARING from a killed process is failed.
        synchronized(this) { entries.values.filter { it.status == Status.PREPARING }.forEach { it.status = Status.FAILED; it.error = "Abgebrochen" } }
    }

    fun mediaRoot(): File = File(ctx.getExternalFilesDir(null) ?: ctx.filesDir, "media")
    fun dirFor(itemId: String) = File(mediaRoot(), itemId)
    fun resolve(rel: String?) = rel?.let { File(mediaRoot(), it) }

    @Synchronized fun all(): List<DownloadEntry> = entries.values.toList()
    @Synchronized fun get(id: String) = entries[id]

    fun put(e: DownloadEntry) {
        synchronized(this) { entries[e.itemId] = e }
        save()
    }

    fun update(id: String, block: (DownloadEntry) -> Unit) {
        synchronized(this) { entries[id]?.let(block) }
        save()
    }

    fun remove(id: String) {
        val e = synchronized(this) { entries.remove(id) } ?: return
        if (e.dmId >= 0) runCatching { dm().remove(e.dmId) }
        dirFor(id).deleteRecursively()
        save()
    }

    fun save() {
        val json = synchronized(this) { JSONArray().apply { entries.values.forEach { put(it.toJson()) } }.toString() }
        synchronized(file) {
            val tmp = File(file.path + ".tmp")
            tmp.writeText(json)
            tmp.renameTo(file)
        }
        notifyListeners()
    }

    fun addListener(l: () -> Unit) = synchronized(listeners) { listeners.add(l) }
    fun removeListener(l: () -> Unit) = synchronized(listeners) { listeners.remove(l) }
    private fun notifyListeners() = synchronized(listeners) { listeners.toList() }.forEach { it() }

    private fun dm() = ctx.getSystemService(Context.DOWNLOAD_SERVICE) as DownloadManager

    /** Pulls progress / completion state from the system DownloadManager. */
    fun refreshFromDownloadManager() {
        val active = all().filter { it.status == Status.DOWNLOADING && it.dmId >= 0 }
        if (active.isEmpty()) return
        var changed = false
        val q = DownloadManager.Query().setFilterById(*active.map { it.dmId }.toLongArray())
        val seen = HashSet<Long>()
        runCatching {
            dm().query(q)?.use { c ->
                val iId = c.getColumnIndexOrThrow(DownloadManager.COLUMN_ID)
                val iSt = c.getColumnIndexOrThrow(DownloadManager.COLUMN_STATUS)
                val iSo = c.getColumnIndexOrThrow(DownloadManager.COLUMN_BYTES_DOWNLOADED_SO_FAR)
                val iTo = c.getColumnIndexOrThrow(DownloadManager.COLUMN_TOTAL_SIZE_BYTES)
                val iRe = c.getColumnIndexOrThrow(DownloadManager.COLUMN_REASON)
                while (c.moveToNext()) {
                    val id = c.getLong(iId); seen.add(id)
                    val e = active.firstOrNull { it.dmId == id } ?: continue
                    e.bytesSoFar = c.getLong(iSo); e.bytesTotal = c.getLong(iTo)
                    when (c.getInt(iSt)) {
                        DownloadManager.STATUS_SUCCESSFUL -> synchronized(this) {
                            e.status = Status.DONE
                            e.sizeBytes = resolve(e.videoFile)?.length() ?: e.bytesSoFar
                            changed = true
                        }
                        DownloadManager.STATUS_FAILED -> synchronized(this) {
                            e.status = Status.FAILED
                            e.error = failReason(c.getInt(iRe))
                            changed = true
                        }
                    }
                }
            }
        }
        // Download vanished from the system queue (e.g. cancelled from the notification)
        active.filter { it.dmId !in seen }.forEach { e ->
            synchronized(this) {
                val f = resolve(e.videoFile)
                if (f != null && f.exists() && f.length() > 0) { e.status = Status.DONE; e.sizeBytes = f.length() }
                else { e.status = Status.FAILED; e.error = "Abgebrochen" }
            }
            changed = true
        }
        if (changed) save() else notifyListeners()
    }

    private fun failReason(r: Int) = when (r) {
        401, 403 -> "Keine Berechtigung (Server-Download-Recht prüfen)"
        404 -> "Datei auf dem Server nicht gefunden"
        DownloadManager.ERROR_INSUFFICIENT_SPACE -> "Nicht genug Speicherplatz"
        DownloadManager.ERROR_HTTP_DATA_ERROR, DownloadManager.ERROR_CANNOT_RESUME -> "Verbindung unterbrochen"
        else -> "Fehler ($r)"
    }
}
