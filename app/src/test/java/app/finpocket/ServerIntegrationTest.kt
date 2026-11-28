package app.finpocket

import android.app.DownloadManager
import android.content.Context
import androidx.test.core.app.ApplicationProvider
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.io.File

/**
 * Runs the real download pipeline against a live Jellyfin server.
 * Skipped unless /tmp/claude-0/jftest.json describes a reachable test server.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class ServerIntegrationTest {
    private val cfgFile = File(System.getProperty("jf.config") ?: "/tmp/claude-0/jftest.json")

    @Test
    fun downloadPipelineAndSync() {
        assumeTrue(cfgFile.exists())
        val cfg = JSONObject(cfgFile.readText())
        assumeTrue(cfg.has("movie") && cfg.has("season") && cfg.has("ep1"))
        val ctx = ApplicationProvider.getApplicationContext<Context>()
        val server = "http://localhost:8096"

        assumeTrue(Net.ping(server) != null)
        val s = Session(server, cfg.getString("token"), cfg.getString("user"), Prefs.deviceId)
        Prefs.quality = Quality.AUTO
        Prefs.session = s

        val r = Downloader.enqueue(
            ctx,
            listOf(
                DownloadRequest(cfg.getString("movie"), null, "Film"),
                DownloadRequest(null, "$server/Items/${cfg.getString("season")}/Download?ApiKey=x", "Staffel")
            ), s
        )
        println("Result: $r")
        assertEquals(r.errors.toString(), 3, r.queued)

        val dm = ctx.getSystemService(Context.DOWNLOAD_SERVICE) as DownloadManager
        for (e in DownloadStore.all()) {
            val req = shadowOf(dm).getRequest(e.dmId)
            val sreq = shadowOf(req)
            println("${e.displayTitle} [${e.type}] q=${e.quality} status=${e.status} poster=${e.poster} seriesPoster=${e.seriesPoster} subs=${e.subtitles.map { it.title }} -> ${sreq.uri}")
            assertEquals(Status.DOWNLOADING, e.status)
            assertNotNull(e.poster)
            assertTrue(File(DownloadStore.mediaRoot(), e.poster!!).length() > 1000)
            assertTrue(sreq.requestHeaders.any { it.first == "Authorization" && it.second.contains("Token=\"${s.token}\"") })
        }
        val movie = DownloadStore.get(cfg.getString("movie"))!!
        assertEquals("Original", movie.quality)
        assertTrue(shadowOf(shadowOf(dm).getRequest(movie.dmId)).uri.toString().endsWith("/Items/${movie.itemId}/Download"))
        assertEquals(1, movie.subtitles.size)
        assertTrue(File(DownloadStore.mediaRoot(), movie.subtitles[0].file).readText().contains("Hallo Untertitel"))

        val ep = DownloadStore.get(cfg.getString("ep1"))!!
        assertEquals("Testserie", ep.seriesName)
        assertEquals(1, ep.seasonNumber); assertEquals(1, ep.episodeNumber)
        val epUri = shadowOf(shadowOf(dm).getRequest(ep.dmId)).uri.toString()
        assertTrue("DTS episode must be converted: $epUri", epUri.contains("/stream.mp4?") && epUri.contains("audioCodec=aac") && epUri.contains("videoCodec=h264"))

        // Persisted store survives a reload
        val raw = File(ctx.filesDir, "downloads.json").readText()
        assertTrue(raw.contains(movie.itemId))

        // Offline progress sync back to the server
        DownloadStore.update(movie.itemId) { it.positionMs = 42_000; it.needsSync = true }
        SyncManager.syncPending()
        assertFalse(DownloadStore.get(movie.itemId)!!.needsSync)
        val ud = Net.getJson(s, "/Items/${movie.itemId}?userId=${s.userId}")!!.getJSONObject("UserData")
        assertEquals(420_000_000L, ud.getLong("PlaybackPositionTicks"))

        DownloadStore.update(ep.itemId) { it.played = true; it.needsSync = true }
        SyncManager.syncPending()
        assertTrue(Net.getJson(s, "/Items/${ep.itemId}?userId=${s.userId}")!!.getJSONObject("UserData").getBoolean("Played"))

        // Deleting removes files
        DownloadStore.remove(movie.itemId)
        assertFalse(DownloadStore.dirFor(movie.itemId).exists())
        assertNull(DownloadStore.get(movie.itemId))
    }

    @Test
    fun camelCaseKeysAreNormalised() {
        val o = Net.pascal(JSONObject("""{"serverName":"x","mediaSources":[{"id":"a","mediaStreams":[{"type":"Video"}]}]}"""))
        assertEquals("x", o.getString("ServerName"))
        assertEquals("Video", o.getJSONArray("MediaSources").getJSONObject(0).getJSONArray("MediaStreams").getJSONObject(0).getString("Type"))
    }
}
