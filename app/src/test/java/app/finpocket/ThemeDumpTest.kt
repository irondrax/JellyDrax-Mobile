package app.finpocket

import org.json.JSONObject
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

/** Dumps the web config of every preset so the web layer can be tested in a browser, and checks contrast. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class ThemeDumpTest {
    private fun contrast(a: Int, b: Int): Double {
        val la = Look.luminance(a); val lb = Look.luminance(b)
        return (maxOf(la, lb) + 0.05) / (minOf(la, lb) + 0.05)
    }

    @Test
    fun dumpAndCheck() {
        val out = JSONObject()
        for (p in Themes.presets) {
            Prefs.themeId = p.id; Prefs.accentOverride = 0
            val l = LookPrefs.current()
            val tc = contrast(l.p.text, l.bg); val dc = contrast(l.p.dim, l.surface); val ac = contrast(l.onAccent, l.accent)
            println("THEME ${p.id}: text/bg=${"%.1f".format(tc)} dim/surface=${"%.1f".format(dc)} onAccent/accent=${"%.1f".format(ac)}")
            assertTrue("${p.id} text contrast", tc >= 7.0)
            assertTrue("${p.id} dim contrast", dc >= 4.5)
            assertTrue("${p.id} button contrast", ac >= 3.0)
            out.put(p.id, JSONObject(LookPrefs.webConfig()))
        }
        for (a in Themes.accents) {
            val l = Look(Themes.presets[0], a, false, true, Corners.ROUND, true)
            assertTrue("accent ${Integer.toHexString(a)}", contrast(l.onAccent, a) >= 3.0)
        }
        val dir = File(System.getProperty("jd.dump") ?: "/tmp/claude-0/pw")
        if (dir.isDirectory) File(dir, "themes.json").writeText(out.toString(2))
    }
}
