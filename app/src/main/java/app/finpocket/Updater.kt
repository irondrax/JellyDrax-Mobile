package app.finpocket

import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInstaller
import android.os.Build
import android.widget.Toast
import okhttp3.Request
import org.json.JSONObject
import java.io.File

/** In-app updates from the GitHub releases of the JellyDrax Mobile repository. */
object Updater {
    const val REPO = "irondrax/JellyDrax-Mobile"
    const val RELEASES_URL = "https://github.com/$REPO/releases"
    private const val API_LATEST = "https://api.github.com/repos/$REPO/releases/latest"
    private const val CHECK_INTERVAL_MS = 20 * 60 * 60 * 1000L // at most about once a day

    data class Release(
        val version: String,
        val notes: String,
        val apkUrl: String,
        val apkName: String,
        val apkSize: Long,
        val pageUrl: String,
    )

    var autoCheck: Boolean
        get() = Prefs.bool("upd_auto", true)
        set(v) = Prefs.setBool("upd_auto", v)

    private var lastCheck: Long
        get() = Prefs.str("upd_last", "0").toLongOrNull() ?: 0
        set(v) = Prefs.setStr("upd_last", v.toString())

    var skippedVersion: String
        get() = Prefs.str("upd_skip", "")
        set(v) = Prefs.setStr("upd_skip", v)

    /** Cached result of the last successful check (survives restarts). */
    var known: Release?
        get() = runCatching { parse(JSONObject(Prefs.str("upd_known", ""))) }.getOrNull()
        private set(v) = Prefs.setStr("upd_known", v?.let { r ->
            JSONObject().put("tag_name", r.version).put("body", r.notes).put("html_url", r.pageUrl)
                .put("assets", org.json.JSONArray().put(JSONObject().put("name", r.apkName)
                    .put("browser_download_url", r.apkUrl).put("size", r.apkSize))).toString()
        } ?: "")

    fun dueForAutoCheck() = autoCheck && System.currentTimeMillis() - lastCheck > CHECK_INTERVAL_MS

    /** "1.10.2" > "1.9" etc. Non-numeric suffixes are ignored. */
    fun isNewer(remote: String, local: String = BuildConfig.VERSION_NAME): Boolean {
        fun parts(v: String) = v.trim().removePrefix("v").removePrefix("V").split('.', '-', '+')
            .map { p -> p.takeWhile { it.isDigit() }.toIntOrNull() ?: 0 }
        val a = parts(remote); val b = parts(local)
        for (i in 0 until maxOf(a.size, b.size)) {
            val x = a.getOrElse(i) { 0 }; val y = b.getOrElse(i) { 0 }
            if (x != y) return x > y
        }
        return false
    }

    private fun parse(o: JSONObject): Release? {
        val tag = o.optString("tag_name").removePrefix("v").removePrefix("V").ifEmpty { return null }
        val assets = o.optJSONArray("assets") ?: return null
        val apk = (0 until assets.length()).map { assets.getJSONObject(it) }
            .firstOrNull { it.optString("name").endsWith(".apk", true) } ?: return null
        return Release(
            version = tag,
            notes = o.optString("body").trim(),
            apkUrl = apk.getString("browser_download_url"),
            apkName = apk.optString("name"),
            apkSize = apk.optLong("size"),
            pageUrl = o.optString("html_url", RELEASES_URL),
        )
    }

    /** Blocking. Returns the latest release or throws with a readable message. */
    fun fetchLatest(): Release {
        val req = Request.Builder().url(API_LATEST)
            .header("Accept", "application/vnd.github+json")
            .header("User-Agent", "JellyDrax-Mobile/${BuildConfig.VERSION_NAME}")
            .build()
        Net.client.newCall(req).execute().use { r ->
            when {
                r.code == 404 -> throw IllegalStateException("Im Repository gibt es noch kein Release.")
                r.code == 403 || r.code == 429 -> throw IllegalStateException("GitHub begrenzt gerade die Anfragen. Bitte später erneut versuchen.")
                !r.isSuccessful -> throw IllegalStateException("GitHub antwortet mit Fehler ${r.code}.")
            }
            val rel = parse(JSONObject(r.body!!.string())) ?: throw IllegalStateException("Das neueste Release enthält keine APK-Datei.")
            lastCheck = System.currentTimeMillis()
            known = rel
            return rel
        }
    }

    /** Blocking download with progress (bytes, total). */
    fun download(ctx: Context, rel: Release, progress: (Long, Long) -> Unit): File {
        val dir = File(ctx.cacheDir, "updates").apply { mkdirs() }
        dir.listFiles()?.forEach { it.delete() }
        val target = File(dir, "JellyDrax-Mobile-${rel.version}.apk")
        val req = Request.Builder().url(rel.apkUrl).header("User-Agent", "JellyDrax-Mobile/${BuildConfig.VERSION_NAME}").build()
        Net.client.newBuilder().readTimeout(60, java.util.concurrent.TimeUnit.SECONDS).build()
            .newCall(req).execute().use { r ->
                if (!r.isSuccessful) throw IllegalStateException("Download fehlgeschlagen (HTTP ${r.code}).")
                val body = r.body!!
                val total = body.contentLength().takeIf { it > 0 } ?: rel.apkSize
                var done = 0L
                target.outputStream().use { out ->
                    body.byteStream().use { input ->
                        val buf = ByteArray(64 * 1024)
                        while (true) {
                            val n = input.read(buf)
                            if (n < 0) break
                            out.write(buf, 0, n)
                            done += n
                            progress(done, total)
                        }
                    }
                }
            }
        if (rel.apkSize > 0 && target.length() != rel.apkSize) throw IllegalStateException("Die Datei ist unvollständig. Bitte erneut versuchen.")
        return target
    }

    fun canInstall(ctx: Context) = ctx.packageManager.canRequestPackageInstalls()

    /** Hands the APK to the system installer. Android only accepts it if it is signed with the same key. */
    fun install(ctx: Context, apk: File) {
        val installer = ctx.packageManager.packageInstaller
        val params = PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL).apply {
            setAppPackageName(ctx.packageName)
            if (Build.VERSION.SDK_INT >= 31) setRequireUserAction(PackageInstaller.SessionParams.USER_ACTION_NOT_REQUIRED)
        }
        val id = installer.createSession(params)
        installer.openSession(id).use { session ->
            session.openWrite("base.apk", 0, apk.length()).use { out ->
                apk.inputStream().use { it.copyTo(out) }
                session.fsync(out)
            }
            val intent = Intent(ctx, UpdateReceiver::class.java).setAction(UpdateReceiver.ACTION)
            val flags = PendingIntent.FLAG_UPDATE_CURRENT or (if (Build.VERSION.SDK_INT >= 31) PendingIntent.FLAG_MUTABLE else 0)
            session.commit(PendingIntent.getBroadcast(ctx, id, intent, flags).intentSender)
        }
    }
}

/** Receives the installer's status and shows the confirmation screen when Android asks for it. */
class UpdateReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        when (val status = intent.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE)) {
            PackageInstaller.STATUS_PENDING_USER_ACTION -> {
                @Suppress("DEPRECATION")
                val confirm = if (Build.VERSION.SDK_INT >= 33) intent.getParcelableExtra(Intent.EXTRA_INTENT, Intent::class.java)
                else intent.getParcelableExtra(Intent.EXTRA_INTENT)
                confirm?.let { context.startActivity(it.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
            }
            PackageInstaller.STATUS_SUCCESS -> {}
            else -> {
                val msg = intent.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE).orEmpty()
                val text = when (status) {
                    PackageInstaller.STATUS_FAILURE_ABORTED -> "Update abgebrochen."
                    PackageInstaller.STATUS_FAILURE_CONFLICT, PackageInstaller.STATUS_FAILURE_INCOMPATIBLE ->
                        "Update nicht möglich: Die Datei ist anders signiert als die installierte App."
                    PackageInstaller.STATUS_FAILURE_STORAGE -> "Update nicht möglich: zu wenig Speicher."
                    else -> "Update fehlgeschlagen. $msg".trim()
                }
                Toast.makeText(context, text, Toast.LENGTH_LONG).show()
            }
        }
    }

    companion object {
        const val ACTION = "app.finpocket.UPDATE_STATUS"
    }
}
