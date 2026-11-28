package app.finpocket

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent

class DownloadCompleteReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val pending = goAsync()
        Thread {
            try { DownloadStore.refreshFromDownloadManager() } finally { pending.finish() }
        }.start()
    }
}
