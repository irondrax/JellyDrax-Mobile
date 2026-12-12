package app.finpocket

import android.graphics.Color
import org.json.JSONObject

/** A colour palette. All colours are ARGB ints. */
data class Palette(
    val id: String,
    val name: String,
    val light: Boolean,
    val bg: Int,
    val bg2: Int,
    val surface: Int,
    val surface2: Int,
    val text: Int,
    val dim: Int,
    val accent: Int,
    val accent2: Int,
)

private fun c(hex: String) = Color.parseColor(hex)

object Themes {
    val presets = listOf(
        Palette("drax", "Drax", false, c("#0B0D17"), c("#1A1240"), c("#151A2E"), c("#202744"), c("#EEF0FF"), c("#9AA3C7"), c("#7C5CFF"), c("#00D4FF")),
        Palette("midnight", "Mitternacht (OLED)", false, c("#000000"), c("#000000"), c("#0E0E10"), c("#1C1C20"), c("#FFFFFF"), c("#8E8E93"), c("#0A84FF"), c("#5E5CE6")),
        Palette("classic", "Jellyfin Classic", false, c("#101010"), c("#101010"), c("#1C1C1C"), c("#2A2A2A"), c("#F2F2F2"), c("#A0A0A0"), c("#00A4DC"), c("#AA5CC3")),
        Palette("crimson", "Karmesin", false, c("#120709"), c("#2E0A12"), c("#1E0D11"), c("#2F151B"), c("#FFEFF1"), c("#C79CA4"), c("#F0324F"), c("#FF8A3D")),
        Palette("emerald", "Smaragd", false, c("#06110D"), c("#0A2C20"), c("#0E1D17"), c("#17302A"), c("#E9FFF6"), c("#8DBBA8"), c("#1ED58C"), c("#00B8D9")),
        Palette("sunset", "Sonnenuntergang", false, c("#140B12"), c("#3A1430"), c("#22131E"), c("#341B2D"), c("#FFF1EC"), c("#D1A6AB"), c("#FF7A45"), c("#FF3D8B")),
        Palette("ocean", "Ozean", false, c("#04121F"), c("#063050"), c("#0B2134"), c("#12314B"), c("#E6F4FF"), c("#8FB2CC"), c("#2BC0E4"), c("#4C7DFF")),
        Palette("nord", "Nord", false, c("#2E3440"), c("#3B4252"), c("#3B4252"), c("#434C5E"), c("#ECEFF4"), c("#B4BCCB"), c("#88C0D0"), c("#B48EAD")),
        Palette("dracula", "Dracula", false, c("#21222C"), c("#2E2440"), c("#2C2E3B"), c("#3B3E51"), c("#F8F8F2"), c("#A9ABB8"), c("#BD93F9"), c("#FF79C6")),
        Palette("gold", "Gold", false, c("#0F0D08"), c("#2A200B"), c("#1A1710"), c("#2B2517"), c("#FFF8E6"), c("#C2B697"), c("#E8B93C"), c("#F27A3C")),
        Palette("light", "Hell", true, c("#F4F5FA"), c("#E4E7F5"), c("#FFFFFF"), c("#ECEEF6"), c("#14161F"), c("#5C6274"), c("#5B3FE0"), c("#0089B8")),
    )

    /** Accent colours the user can pick instead of the theme's own. */
    val accents = listOf(
        "#7C5CFF", "#0A84FF", "#00A4DC", "#2BC0E4", "#1ED58C", "#9BE15D",
        "#E8B93C", "#FF7A45", "#F0324F", "#FF3D8B", "#BD93F9", "#B0B6C8",
    ).map(::c)

    fun byId(id: String) = presets.firstOrNull { it.id == id } ?: presets.first()
}

enum class Corners(val label: String, val cardPx: Int, val buttonPx: Int) {
    SHARP("Eckig", 4, 6), ROUND("Rund", 12, 999), EXTRA("Extra rund", 22, 999)
}

/** The effective look: preset + user tweaks. */
data class Look(
    val p: Palette,
    val accent: Int,
    val oled: Boolean,
    val gradient: Boolean,
    val corners: Corners,
    val ownFont: Boolean,
) {
    val bg get() = if (oled && !p.light) Color.BLACK else p.bg
    val bg2 get() = if (oled && !p.light) Color.BLACK else p.bg2
    val surface get() = if (oled && !p.light) mix(p.surface, Color.BLACK, 0.35f) else p.surface
    val surface2 get() = if (oled && !p.light) mix(p.surface2, Color.BLACK, 0.25f) else p.surface2
    val onAccent get() = onColor(accent)
    val accent2 get() = if (accent == p.accent) p.accent2 else mix(accent, p.text, 0.25f)
    val divider get() = withAlpha(p.text, if (p.light) 0.12f else 0.10f)

    fun cssVars(): String {
        fun h(c: Int) = String.format("#%06X", 0xFFFFFF and c)
        fun ch(c: Int) = "${Color.red(c)} ${Color.green(c)} ${Color.blue(c)}"
        val bgImage = if (gradient && bg != bg2) "linear-gradient(160deg, ${h(bg)} 0%, ${h(bg2)} 100%)" else "none"
        return buildString {
            append(":root{")
            append("--jd-bg:${h(bg)};--jd-bg2:${h(bg2)};--jd-bg-ch:${ch(bg)};--jd-bg-image:$bgImage;")
            append("--jd-surface:${h(surface)};--jd-surface-ch:${ch(surface)};--jd-surface2:${h(surface2)};--jd-surface2-ch:${ch(surface2)};")
            append("--jd-surface3:${h(mix(surface2, p.text, 0.08f))};")
            append("--jd-text:${h(p.text)};--jd-text-ch:${ch(p.text)};--jd-dim:${h(p.dim)};")
            append("--jd-accent:${h(accent)};--jd-accent-ch:${ch(accent)};--jd-accent-dark:${h(mix(accent, Color.BLACK, 0.2f))};")
            append("--jd-on-accent:${h(onAccent)};--jd-accent2:${h(accent2)};--jd-on-accent2:${h(onColor(accent2))};")
            append("--jd-divider:rgba(${ch(p.text)} / ${if (p.light) 0.12 else 0.10});")
            append("--jd-radius:${corners.cardPx}px;--jd-btn-radius:${corners.buttonPx}px;")
            append("--jd-font:${if (ownFont) "'JD Inter', " else ""}'Noto Sans', system-ui, sans-serif;")
            append("--jd-scheme:${if (p.light) "light" else "dark"};")
            append("}")
        }
    }

    companion object {
        fun mix(a: Int, b: Int, t: Float): Int = Color.rgb(
            (Color.red(a) * (1 - t) + Color.red(b) * t).toInt(),
            (Color.green(a) * (1 - t) + Color.green(b) * t).toInt(),
            (Color.blue(a) * (1 - t) + Color.blue(b) * t).toInt(),
        )

        fun withAlpha(c: Int, a: Float) = Color.argb((a * 255).toInt(), Color.red(c), Color.green(c), Color.blue(c))

        fun luminance(c: Int): Double {
            fun ch(v: Int): Double { val s = v / 255.0; return if (s <= 0.03928) s / 12.92 else Math.pow((s + 0.055) / 1.055, 2.4) }
            return 0.2126 * ch(Color.red(c)) + 0.7152 * ch(Color.green(c)) + 0.0722 * ch(Color.blue(c))
        }

        /** Black or white, whichever reads better on [c]. */
        fun onColor(c: Int): Int {
            val l = luminance(c)
            val contrastWhite = 1.05 / (l + 0.05)
            val contrastBlack = (l + 0.05) / 0.05
            return if (contrastWhite >= contrastBlack) Color.WHITE else Color.parseColor("#0B0B10")
        }
    }
}

enum class MediaBarSource(val label: String) {
    RANDOM("Zufällig"), UNWATCHED("Zufällig, ungesehen"), LATEST("Neu hinzugefügt"),
    TOP_RATED("Am besten bewertet"), FAVORITES("Favoriten")
}

object LookPrefs {
    /** A vivid colour of the given hue that stays readable on dark and light backgrounds. */
    fun customAccent(hue: Int): Int = Color.HSVToColor(floatArrayOf(hue.toFloat(), 0.62f, 0.96f))

    fun current(): Look {
        val p = Themes.byId(Prefs.themeId)
        val hue = Prefs.customHue
        val acc = if (hue >= 0) customAccent(hue) else Prefs.accentOverride.takeIf { it != 0 } ?: p.accent
        return Look(p, acc, Prefs.oled, Prefs.gradient, Prefs.corners, Prefs.ownFont)
    }

    /** Configuration handed to the web layer (jellydrax.js). */
    fun webConfig(): String {
        val l = current()
        return JSONObject()
            .put("css", l.cssVars())
            .put("light", l.p.light)
            .put("ignoreServerCss", Prefs.ignoreServerCss)
            .put("backdrops", Prefs.mediaBackdrops)
            .put("design", Opt.json(Opt.cardSize, Opt.cardStyle, Opt.header, Opt.sectionStyle, Opt.cardTitles, Opt.wordmark, Opt.reduceMotion))
            .put("mediaBar", Opt.json(Opt.mbStyle, Opt.mbTypes, Opt.mbSize, Opt.mbLayout, Opt.mbAlign, Opt.mbTransition, Opt.mbIndicator,
                    Opt.mbAutoplay, Opt.mbLogo, Opt.mbMeta, Opt.mbOverview, Opt.mbFav)
                .put("enabled", Prefs.mediaBarEnabled)
                .put("source", Prefs.mediaBarSource.name)
                .put("count", Prefs.mediaBarCount)
                .put("interval", Prefs.mediaBarInterval)
                .put("kenBurns", Prefs.mediaBarKenBurns)
                .put("hideServerBar", Prefs.hideServerMediaBar))
            .put("home", Opt.json(Opt.mergeContinue, Opt.hideMyMediaTitle))
            .put("genres", Opt.json(Opt.genrePos, Opt.genreSort, Opt.genreTypes, Opt.genreShape, Opt.genreCount)
                .put("enabled", Opt.genresOn.value)
                .put("list", Opt.enabledGenreObjects()))
            .toString()
    }
}
