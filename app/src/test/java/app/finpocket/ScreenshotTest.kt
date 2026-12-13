package app.finpocket

import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.view.View
import android.widget.ScrollView
import androidx.test.core.app.ApplicationProvider
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

/** Renders native screens to PNG files for visual review (no emulator needed). */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w412dp-h892dp-xxhdpi")
class ScreenshotTest {
    private val out = File("/tmp/claude-0/pw/native").apply { mkdirs() }

    private fun save(bmp: Bitmap, name: String) =
        File(out, "$name.png").outputStream().use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }

    private fun snap(root: View, name: String) {
        val bmp = Bitmap.createBitmap(root.width, root.height, Bitmap.Config.ARGB_8888)
        root.draw(Canvas(bmp))
        save(bmp, name)
    }

    /** Renders header + the whole scrollable content of a settings page. */
    private fun settingsPage(section: String?, name: String) {
        val intent = Intent(ApplicationProvider.getApplicationContext(), SettingsActivity::class.java)
        if (section != null) intent.putExtra(SettingsActivity.EXTRA_SECTION, section)
        val a = Robolectric.buildActivity(SettingsActivity::class.java, intent).setup().get()
        val root = a.findViewById<View>(R.id.root)
        val scroll = a.findViewById<ScrollView>(R.id.scroll)
        val inner = scroll.getChildAt(0)
        val w = root.width
        inner.measure(View.MeasureSpec.makeMeasureSpec(w, View.MeasureSpec.EXACTLY), View.MeasureSpec.UNSPECIFIED)
        inner.layout(0, 0, w, inner.measuredHeight)
        val headerH = scroll.top
        val bmp = Bitmap.createBitmap(w, headerH + inner.measuredHeight, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        c.drawColor(Ui.look.bg)
        root.draw(c)
        c.save(); c.translate(0f, headerH.toFloat()); c.drawColor(Ui.look.bg); inner.draw(c); c.restore()
        // redraw header on top
        c.save(); c.clipRect(0, 0, w, headerH); root.draw(c); c.restore()
        save(bmp, name)
    }

    @Test
    fun settings() {
        Prefs.themeId = "drax"; Prefs.accentOverride = 0; Prefs.customHue = -1
        Opt.genreCache = JSONArray().apply {
            listOf("Action" to 120, "Abenteuer" to 64, "Animation" to 31, "Comedy" to 88, "Drama" to 210, "Fantasy" to 45, "Horror" to 39, "Science Fiction" to 72, "Thriller" to 95)
                .forEachIndexed { i, (n, c) -> put(JSONObject().put("id", "g$i").put("name", n).put("count", c)) }
        }
        Opt.genreEnabled = null
        settingsPage(null, "set-menu")
        settingsPage(SettingsActivity.S_DESIGN, "set-design")
        settingsPage(SettingsActivity.S_MEDIABAR, "set-mediabar")
        settingsPage(SettingsActivity.S_HOME, "set-home")
        settingsPage(SettingsActivity.S_UPDATES, "set-updates")
        Prefs.customHue = 150
        settingsPage(SettingsActivity.S_DESIGN, "set-design-custom")
        Prefs.customHue = -1
    }

    @Test
    fun launcherIcon() {
        val ctx = ApplicationProvider.getApplicationContext<android.content.Context>()
        for ((name, res) in listOf("icon-launcher" to R.mipmap.ic_launcher, "logo-full" to R.drawable.logo_full)) {
            val d = androidx.core.content.ContextCompat.getDrawable(ctx, res)!!
            val bmp = Bitmap.createBitmap(432, 432, Bitmap.Config.ARGB_8888)
            d.setBounds(0, 0, 432, 432)
            d.draw(Canvas(bmp))
            save(bmp, name)
        }
    }

    @Test
    fun downloadsAndSetup() {
        Prefs.themeId = "drax"
        DownloadStore.put(DownloadEntry("a1", "http://x", "u", "Sternenfall", "Movie", null, null, null, null, 2023, null, 6_600_000, "Original", status = Status.DONE, sizeBytes = 2_400_000_000, positionMs = 2_000_000))
        DownloadStore.put(DownloadEntry("a2", "http://x", "u", "Der Anfang", "Episode", "Nordlicht", "s1", 1, 1, 2020, null, 2_700_000, "Konvertiert", status = Status.DOWNLOADING).apply { bytesSoFar = 300_000_000; bytesTotal = 800_000_000 })
        val d = Robolectric.buildActivity(DownloadsActivity::class.java).setup().get()
        snap(d.findViewById(android.R.id.content), "downloads")
        Prefs.serverUrl = ""
        val m = Robolectric.buildActivity(MainActivity::class.java, Intent(ApplicationProvider.getApplicationContext(), MainActivity::class.java)).setup().get()
        snap(m.findViewById(android.R.id.content), "setup")
    }
}
