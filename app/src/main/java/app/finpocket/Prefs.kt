package app.finpocket

import android.content.Context
import android.content.SharedPreferences
import java.util.UUID

/** Download quality modes. */
enum class Quality(val label: String, val maxWidth: Int, val bitrate: Int) {
    AUTO("Automatisch (Original, falls kompatibel)", 0, 0),
    ORIGINAL("Original (immer unverändert)", 0, 0),
    P1080("1080p · ca. 8 Mbit/s", 1920, 8_000_000),
    P720("720p · ca. 4 Mbit/s", 1280, 4_000_000),
    P480("480p · ca. 1,5 Mbit/s", 854, 1_500_000);
}

data class Session(val serverUrl: String, val token: String, val userId: String, val deviceId: String) {
    val isValid get() = serverUrl.isNotBlank() && token.isNotBlank() && userId.isNotBlank()
}

object Prefs {
    private lateinit var p: SharedPreferences

    fun init(ctx: Context) {
        p = ctx.getSharedPreferences("finpocket", Context.MODE_PRIVATE)
        if (!p.contains("device_id")) p.edit().putString("device_id", UUID.randomUUID().toString().replace("-", "")).apply()
    }

    val deviceId: String get() = p.getString("device_id", "")!!

    fun str(k: String, d: String): String = p.getString(k, d) ?: d
    fun setStr(k: String, v: String) = p.edit().putString(k, v).apply()
    fun bool(k: String, d: Boolean) = p.getBoolean(k, d)
    fun setBool(k: String, v: Boolean) = p.edit().putBoolean(k, v).apply()
    fun int(k: String, d: Int) = p.getInt(k, d)
    fun setInt(k: String, v: Int) = p.edit().putInt(k, v).apply()

    /** Hue (0..360) of the user's own accent colour; -1 = not used. */
    var customHue: Int
        get() = p.getInt("custom_hue", -1)
        set(v) = p.edit().putInt("custom_hue", v).apply()

    var serverUrl: String
        get() = p.getString("server_url", "")!!
        set(v) = p.edit().putString("server_url", v).apply()

    var quality: Quality
        get() = runCatching { Quality.valueOf(p.getString("quality", Quality.AUTO.name)!!) }.getOrDefault(Quality.AUTO)
        set(v) = p.edit().putString("quality", v.name).apply()

    /** Set when the user chose "open anyway": skip the reachability check on start. */
    var skipCheck: Boolean
        get() = p.getBoolean("skip_check", false)
        set(v) = p.edit().putBoolean("skip_check", v).apply()

    var lanAsked: Boolean
        get() = p.getBoolean("lan_asked", false)
        set(v) = p.edit().putBoolean("lan_asked", v).apply()

    // ---- Design
    var themeId: String
        get() = p.getString("theme", "drax")!!
        set(v) = p.edit().putString("theme", v).apply()
    /** 0 = use the theme's accent. */
    var accentOverride: Int
        get() = p.getInt("accent", 0)
        set(v) = p.edit().putInt("accent", v).apply()
    var oled: Boolean
        get() = p.getBoolean("oled", false)
        set(v) = p.edit().putBoolean("oled", v).apply()
    var gradient: Boolean
        get() = p.getBoolean("gradient", true)
        set(v) = p.edit().putBoolean("gradient", v).apply()
    var corners: Corners
        get() = runCatching { Corners.valueOf(p.getString("corners", Corners.ROUND.name)!!) }.getOrDefault(Corners.ROUND)
        set(v) = p.edit().putString("corners", v.name).apply()
    var ownFont: Boolean
        get() = p.getBoolean("own_font", true)
        set(v) = p.edit().putBoolean("own_font", v).apply()
    /** Show media artwork behind pages instead of the uniform theme background. */
    var mediaBackdrops: Boolean
        get() = p.getBoolean("media_backdrops", false)
        set(v) = p.edit().putBoolean("media_backdrops", v).apply()
    var ignoreServerCss: Boolean
        get() = p.getBoolean("ignore_server_css", true)
        set(v) = p.edit().putBoolean("ignore_server_css", v).apply()

    // ---- Media Bar
    var mediaBarEnabled: Boolean
        get() = p.getBoolean("mb_enabled", true)
        set(v) = p.edit().putBoolean("mb_enabled", v).apply()
    var mediaBarSource: MediaBarSource
        get() = runCatching { MediaBarSource.valueOf(p.getString("mb_source", MediaBarSource.RANDOM.name)!!) }.getOrDefault(MediaBarSource.RANDOM)
        set(v) = p.edit().putString("mb_source", v.name).apply()
    var mediaBarCount: Int
        get() = p.getInt("mb_count", 10)
        set(v) = p.edit().putInt("mb_count", v).apply()
    var mediaBarInterval: Int
        get() = p.getInt("mb_interval", 8)
        set(v) = p.edit().putInt("mb_interval", v).apply()
    var mediaBarKenBurns: Boolean
        get() = p.getBoolean("mb_kenburns", true)
        set(v) = p.edit().putBoolean("mb_kenburns", v).apply()
    var hideServerMediaBar: Boolean
        get() = p.getBoolean("mb_hide_server", true)
        set(v) = p.edit().putBoolean("mb_hide_server", v).apply()

    var wifiOnly: Boolean
        get() = p.getBoolean("wifi_only", false)
        set(v) = p.edit().putBoolean("wifi_only", v).apply()

    var session: Session?
        get() {
            val s = Session(
                p.getString("s_server", "")!!, p.getString("s_token", "")!!,
                p.getString("s_user", "")!!, deviceId
            )
            return if (s.isValid) s else null
        }
        set(v) {
            p.edit().putString("s_server", v?.serverUrl ?: "").putString("s_token", v?.token ?: "")
                .putString("s_user", v?.userId ?: "").apply()
        }
}
