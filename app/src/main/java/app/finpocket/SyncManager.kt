package app.finpocket

import org.json.JSONObject

/** Pushes playback progress made offline back to the server. */
object SyncManager {
    @Synchronized
    fun syncPending() {
        val s = Prefs.session ?: return
        val pending = DownloadStore.all().filter {
            it.needsSync && it.userId == s.userId && it.serverUrl.trimEnd('/') == s.serverUrl.trimEnd('/')
        }
        for (e in pending) {
            val body = JSONObject()
                .put("PlaybackPositionTicks", if (e.played) 0 else e.positionMs * 10_000)
                .put("Played", e.played)
            var code = Net.postJson(s, "/UserItems/${e.itemId}/UserData?userId=${s.userId}", body)
            if (code == 404 || code == 405) code = Net.postJson(s, "/Users/${s.userId}/Items/${e.itemId}/UserData", body)
            if (code == -1) return // offline, try later
            if (code in 200..299) DownloadStore.update(e.itemId) { it.needsSync = false }
        }
    }
}
