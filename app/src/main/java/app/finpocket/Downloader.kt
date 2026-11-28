package app.finpocket

import android.app.DownloadManager
import android.content.Context
import android.net.Uri
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.net.URLEncoder

class DownloadRequest(val itemId: String?, val url: String?, val title: String?)

object Downloader {
    private val VIDEO_OK = setOf("h264", "avc", "hevc", "h265", "av1", "vp9", "vp8")
    private val AUDIO_OK = setOf("aac", "ac3", "eac3", "mp3", "opus", "flac", "vorbis", "alac", "mp2") // + pcm_*
    private val CONTAINER_OK = setOf("mkv", "matroska", "webm", "mp4", "m4v", "mov", "ts", "mpegts", "avi", "flv", "3gp", "mp3", "m4a", "flac", "ogg", "opus")
    private val SKIP_TYPES = setOf("Intro", "Outro", "Recap", "Preview", "Commercial")

    /** Result: number of items queued and a list of error messages. */
    data class Result(val queued: Int, val skipped: Int, val errors: List<String>)

    fun enqueue(ctx: Context, requests: List<DownloadRequest>, s: Session): Result {
        var queued = 0; var skipped = 0
        val errors = mutableListOf<String>()
        for (r in requests) {
            val id = r.itemId ?: r.url?.let { Regex("/Items/([0-9a-fA-F-]{32,36})/", RegexOption.IGNORE_CASE).find(it)?.groupValues?.get(1) }
            if (id == null) { errors += "${r.title ?: "?"}: unbekanntes Element"; continue }
            val item = fetchItem(s, id)
            if (item == null) { errors += "${r.title ?: id}: Metadaten nicht abrufbar"; continue }
            val items = if (item.optBoolean("IsFolder")) fetchChildren(s, id) else listOf(item)
            for (it in items) {
                when (val res = downloadOne(ctx, s, it)) {
                    null -> queued++
                    "" -> skipped++
                    else -> errors += res
                }
            }
        }
        return Result(queued, skipped, errors)
    }

    private fun enc(v: String) = URLEncoder.encode(v, "UTF-8")

    private fun fetchItem(s: Session, id: String): JSONObject? =
        Net.getJson(s, "/Items/$id?userId=${s.userId}")?.takeIf { it.has("Id") }
            ?: Net.getJson(s, "/Users/${s.userId}/Items/$id")

    private fun fetchChildren(s: Session, parentId: String): List<JSONObject> {
        val r = Net.getJson(
            s, "/Items?userId=${s.userId}&ParentId=$parentId&Recursive=true" +
                "&IncludeItemTypes=Movie,Episode,Video,MusicVideo&SortBy=ParentIndexNumber,IndexNumber,SortName" +
                "&Fields=MediaSources,Overview,Path"
        ) ?: return emptyList()
        val a = r.optJSONArray("Items") ?: return emptyList()
        return (0 until a.length()).map { a.getJSONObject(it) }.mapNotNull { child ->
            // Children lists may be thin; re-fetch the full item when media sources are missing.
            if (child.has("MediaSources")) child else fetchItem(s, child.getString("Id"))
        }
    }

    /** Returns null when queued, "" when skipped (already present), or an error message. */
    private fun downloadOne(ctx: Context, s: Session, item: JSONObject): String? {
        val id = item.getString("Id")
        val name = item.optString("Name", id)
        DownloadStore.get(id)?.let {
            if (it.status == Status.DONE || it.status == Status.DOWNLOADING || it.status == Status.PREPARING) return ""
            DownloadStore.remove(id) // retry a failed download
        }
        val ms = item.optJSONArray("MediaSources")?.optJSONObject(0)
            ?: return "$name: keine Mediendatei vorhanden"
        val msId = ms.optString("Id", id)
        val streams = ms.optJSONArray("MediaStreams") ?: JSONArray()
        val streamList = (0 until streams.length()).map { streams.getJSONObject(it) }
        val video = streamList.firstOrNull { it.optString("Type") == "Video" }
        val audios = streamList.filter { it.optString("Type") == "Audio" }
        val audio = audios.firstOrNull { it.optBoolean("IsDefault") } ?: audios.firstOrNull()
        val vCodec = video?.optString("Codec")?.lowercase()
        val aCodec = audio?.optString("Codec")?.lowercase()
        val container = ms.optString("Container").split(',').first().lowercase().ifEmpty {
            ms.optString("Path").substringAfterLast('.', "mkv").lowercase()
        }

        val quality = Prefs.quality
        val videoOk = vCodec == null || vCodec in VIDEO_OK
        val audioOk = aCodec == null || aCodec in AUDIO_OK || aCodec.startsWith("pcm")
        val original = when (quality) {
            Quality.ORIGINAL -> true
            Quality.AUTO -> videoOk && audioOk && container in CONTAINER_OK
            else -> false
        }

        val dir = DownloadStore.dirFor(id).apply { mkdirs() }
        val isVideo = video != null
        val ext: String
        val path: String
        if (original) {
            ext = when (container) { "matroska" -> "mkv"; "mpegts" -> "ts"; "mov" -> "mp4"; else -> container }
            path = "/Items/$id/Download"
        } else if (!isVideo) {
            ext = "mp3"
            path = "/Audio/$id/stream.mp3?static=false&audioCodec=mp3&audioBitRate=320000&deviceId=${s.deviceId}"
        } else {
            ext = "mp4"
            val copyVideo = quality == Quality.AUTO && videoOk
            val vc = if (copyVideo && vCodec != null) vCodec.replace("h265", "hevc").replace("avc", "h264") else "h264"
            val sb = StringBuilder("/Videos/$id/stream.mp4?static=false")
            sb.append("&mediaSourceId=").append(enc(msId))
            sb.append("&deviceId=").append(enc(s.deviceId))
            sb.append("&videoCodec=").append(vc)
            sb.append("&audioCodec=aac&maxAudioChannels=6&audioBitRate=384000")
            audio?.let { sb.append("&audioStreamIndex=").append(it.optInt("Index")) }
            if (copyVideo) {
                sb.append("&allowVideoStreamCopy=true&videoBitRate=400000000")
            } else {
                sb.append("&allowVideoStreamCopy=true&videoBitRate=").append(quality.bitrate)
                sb.append("&maxWidth=").append(quality.maxWidth)
            }
            path = sb.toString()
        }
        val videoRel = "$id/video.$ext"

        val entry = DownloadEntry(
            itemId = id, serverUrl = s.serverUrl, userId = s.userId, name = name,
            type = item.optString("Type"),
            seriesName = item.optString("SeriesName").ifEmpty { null },
            seriesId = item.optString("SeriesId").ifEmpty { null },
            seasonNumber = if (item.has("ParentIndexNumber")) item.optInt("ParentIndexNumber") else null,
            episodeNumber = if (item.has("IndexNumber")) item.optInt("IndexNumber") else null,
            year = if (item.has("ProductionYear")) item.optInt("ProductionYear") else null,
            overview = item.optString("Overview").ifEmpty { null },
            runtimeMs = item.optLong("RunTimeTicks") / 10_000,
            quality = when {
                original -> "Original"
                quality == Quality.AUTO -> "Konvertiert"
                else -> quality.label.substringBefore(" ·")
            },
            videoFile = videoRel,
        )
        // Restore server-side resume position.
        item.optJSONObject("UserData")?.let { ud ->
            entry.positionMs = ud.optLong("PlaybackPositionTicks") / 10_000
            entry.played = ud.optBoolean("Played")
        }
        DownloadStore.put(entry)

        // Artwork
        if (Net.downloadTo(s, "/Items/$id/Images/Primary?fillHeight=600&quality=90", File(dir, "poster.jpg"))) entry.poster = "$id/poster.jpg"
        else if (entry.seriesId != null && Net.downloadTo(s, "/Items/${entry.seriesId}/Images/Primary?fillHeight=600&quality=90", File(dir, "poster.jpg"))) entry.poster = "$id/poster.jpg"
        if (entry.seriesId != null) {
            val sp = File(DownloadStore.mediaRoot(), "series/${entry.seriesId}.jpg")
            if (sp.exists() || Net.downloadTo(s, "/Items/${entry.seriesId}/Images/Primary?fillHeight=600&quality=90", sp)) entry.seriesPoster = "series/${entry.seriesId}.jpg"
        }

        // Subtitles: external ones always; embedded text ones when the container is re-encoded.
        val subs = mutableListOf<SubtitleFile>()
        streamList.filter { it.optString("Type") == "Subtitle" }.forEach { st ->
            val ext2 = st.optBoolean("IsExternal")
            val isText = st.optBoolean("IsTextSubtitleStream", st.optString("Codec").lowercase() in setOf("srt", "subrip", "ass", "ssa", "vtt", "webvtt", "mov_text", "text"))
            if (!isText) return@forEach
            if (!(ext2 || !original)) return@forEach
            val idx = st.optInt("Index")
            val f = File(dir, "sub_$idx.srt")
            if (Net.downloadTo(s, "/Videos/$id/${enc(msId)}/Subtitles/$idx/0/Stream.srt", f)) {
                val lang = st.optString("Language").ifEmpty { null }
                val title = st.optString("DisplayTitle").ifEmpty { st.optString("Title").ifEmpty { lang ?: "Untertitel $idx" } }
                subs += SubtitleFile("$id/sub_$idx.srt", lang, title)
            }
        }
        entry.subtitles = subs
        entry.segments = fetchSegments(s, id)

        // Queue the media file with the system download manager (survives app restarts, resumable).
        val dm = ctx.getSystemService(Context.DOWNLOAD_SERVICE) as DownloadManager
        val target = File(DownloadStore.mediaRoot(), videoRel)
        target.delete()
        val title = entry.seriesName?.let { "$it – ${entry.displayTitle}" } ?: entry.displayTitle
        val req = DownloadManager.Request(Uri.parse(s.serverUrl + path))
            .addRequestHeader("Authorization", Net.authHeader(s.token))
            .addRequestHeader("X-Emby-Token", s.token)
            .setTitle(title)
            .setDescription("JellyDrax Mobile · ${entry.quality}")
            .setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED)
            .setDestinationUri(Uri.fromFile(target))
            .setAllowedOverMetered(!Prefs.wifiOnly)
            .setAllowedOverRoaming(!Prefs.wifiOnly)
        return try {
            val dmId = dm.enqueue(req)
            DownloadStore.update(id) { it.dmId = dmId; it.status = Status.DOWNLOADING }
            null
        } catch (e: Exception) {
            DownloadStore.update(id) { it.status = Status.FAILED; it.error = e.message }
            "$name: ${e.message}"
        }
    }

    /** Media segments (Jellyfin 10.10+, filled by Intro Skipper) with fallbacks to older Intro Skipper APIs. */
    private fun fetchSegments(s: Session, id: String): List<Segment> {
        Net.getJson(s, "/MediaSegments/$id")?.optJSONArray("Items")?.let { a ->
            val list = (0 until a.length()).map { a.getJSONObject(it) }.mapNotNull {
                val t = it.optString("Type")
                if (t !in SKIP_TYPES) null
                else Segment(t, it.optLong("StartTicks") / 10_000, it.optLong("EndTicks") / 10_000)
            }
            if (list.isNotEmpty()) return list
        }
        val out = mutableListOf<Segment>()
        Net.getJson(s, "/Episode/$id/IntroSkipperSegments")?.let { o ->
            fun add(key: String, type: String) {
                val seg = o.optJSONObject(key) ?: return
                if (seg.has("Valid") && !seg.optBoolean("Valid")) return
                val st = if (seg.has("IntroStart")) seg.optDouble("IntroStart") else seg.optDouble("Start", -1.0)
                val en = if (seg.has("IntroEnd")) seg.optDouble("IntroEnd") else seg.optDouble("End", -1.0)
                if (st >= 0 && en > st) out += Segment(type, (st * 1000).toLong(), (en * 1000).toLong())
            }
            add("Introduction", "Intro"); add("Credits", "Outro"); add("Recap", "Recap"); add("Preview", "Preview")
        }
        if (out.isNotEmpty()) return out
        Net.getJson(s, "/Episode/$id/IntroTimestamps/v1")?.let { o ->
            if (o.optBoolean("Valid")) {
                val st = o.optDouble("IntroStart"); val en = o.optDouble("IntroEnd")
                if (en > st) out += Segment("Intro", (st * 1000).toLong(), (en * 1000).toLong())
            }
        }
        return out
    }
}
