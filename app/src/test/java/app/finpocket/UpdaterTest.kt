package app.finpocket

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class UpdaterTest {
    @Test
    fun versionComparison() {
        assertTrue(Updater.isNewer("1.3.1", "1.3.0"))
        assertTrue(Updater.isNewer("v1.4.0", "1.3.9"))
        assertTrue(Updater.isNewer("1.10.0", "1.9.9"))
        assertTrue(Updater.isNewer("2.0", "1.99.99"))
        assertFalse(Updater.isNewer("1.3.0", "1.3.0"))
        assertFalse(Updater.isNewer("1.2.9", "1.3.0"))
        assertFalse(Updater.isNewer("1.3", "1.3.0"))
        assertFalse(Updater.isNewer("1.3.0-beta", "1.3.0"))
    }

    /** Talks to the real GitHub API; only runs when asked to (-Djd.liveUpdate=true). */
    @Test
    fun liveRelease() {
        org.junit.Assume.assumeTrue(System.getProperty("jd.liveUpdate") == "true")
        val rel = Updater.fetchLatest()
        println("LIVE latest=${rel.version} apk=${rel.apkName} size=${rel.apkSize} url=${rel.apkUrl}")
        val ctx = androidx.test.core.app.ApplicationProvider.getApplicationContext<android.content.Context>()
        val f = Updater.download(ctx, rel) { _, _ -> }
        println("LIVE downloaded=${f.length()} bytes")
        assertTrue(f.length() == rel.apkSize)
    }
}
