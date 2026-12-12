package app.finpocket

import org.json.JSONArray
import org.json.JSONObject

/** A single-choice option, shown as chips. */
class Choice(val key: String, val title: String, val options: List<Pair<String, String>>, val def: String) {
    var value: String
        get() = Prefs.str(key, def).takeIf { v -> options.any { it.first == v } } ?: def
        set(v) = Prefs.setStr(key, v)
}

/** An on/off option. */
class Toggle(val key: String, val title: String, val def: Boolean, val hint: String? = null) {
    var value: Boolean
        get() = Prefs.bool(key, def)
        set(v) = Prefs.setBool(key, v)
}

/** A numeric option, shown as a slider. */
class Range(val key: String, val title: (Int) -> String, val from: Int, val to: Int, val def: Int) {
    var value: Int
        get() = Prefs.int(key, def).coerceIn(from, to)
        set(v) = Prefs.setInt(key, v)
}

private val TYPES = listOf("all" to "Filme & Serien", "movies" to "Nur Filme", "series" to "Nur Serien")

object Opt {
    // ------------------------------------------------------------ Design
    val textSize = Choice("text_size", "Textgröße", listOf("90" to "Klein", "100" to "Normal", "112" to "Groß", "125" to "Sehr groß"), "100")
    val cardSize = Choice("card_size", "Kartengröße", listOf("s" to "Klein", "m" to "Normal", "l" to "Groß"), "m")
    val cardStyle = Choice("card_style", "Kartenstil", listOf("shadow" to "Schatten", "flat" to "Flach", "outline" to "Rahmen", "glow" to "Leuchten"), "shadow")
    val header = Choice("header_style", "Kopfzeile", listOf("glass" to "Milchglas", "solid" to "Deckend", "transparent" to "Transparent"), "glass")
    val sectionStyle = Choice("section_style", "Rubriktitel", listOf("bar" to "Farbbalken", "plain" to "Schlicht", "accent" to "Akzentfarbe", "underline" to "Unterstrichen"), "bar")
    val cardTitles = Toggle("card_titles", "Titel unter Covern", true)
    val wordmark = Toggle("wordmark", "„JellyDrax Mobile“-Schriftzug in der Kopfzeile", true)
    val reduceMotion = Toggle("reduce_motion", "Animationen reduzieren", false)

    // ------------------------------------------------------------ Media Bar
    val mbStyle = Choice("mb_style", "Stil", listOf(
        "cinema" to "Kino", "poster" to "Poster", "split" to "Geteilt", "glass" to "Glas",
        "minimal" to "Minimal", "peek" to "Karussell", "magazine" to "Magazin"), "cinema")
    val mbTypes = Choice("mb_types", "Medientyp", TYPES, "all")
    val mbSize = Choice("mb_size", "Größe", listOf("l" to "Groß", "m" to "Mittel", "s" to "Klein", "169" to "16:9 – ganzes Bild"), "l")
    val mbLayout = Choice("mb_layout", "Form", listOf("full" to "Volle Breite", "card" to "Karte"), "full")
    val mbAlign = Choice("mb_align", "Ausrichtung", listOf("left" to "Links", "center" to "Zentriert"), "left")
    val mbTransition = Choice("mb_transition", "Übergang", listOf("fade" to "Überblenden", "slide" to "Schieben", "zoom" to "Zoom"), "fade")
    val mbIndicator = Choice("mb_indicator", "Anzeige", listOf("dots" to "Punkte", "bar" to "Zeitbalken", "counter" to "Zähler", "none" to "Keine"), "dots")
    val mbAutoplay = Toggle("mb_autoplay", "Automatisch weiterblättern", true)
    val mbLogo = Toggle("mb_logo", "Logo statt Titel (wenn vorhanden)", true)
    val mbMeta = Toggle("mb_meta", "Jahr, Bewertung, Laufzeit, Genres", true)
    val mbOverview = Toggle("mb_overview", "Beschreibung", true)
    val mbFav = Toggle("mb_fav", "Favoriten-Knopf", true)

    // ------------------------------------------------------------ Home page
    val mergeContinue = Toggle("merge_continue", "„Weiterschauen“ und „Als Nächstes“ zu einer Reihe zusammenfassen", true)
    val hideMyMediaTitle = Toggle("hide_mymedia_title", "Überschrift „Meine Medien“ ausblenden", true)

    // ------------------------------------------------------------ Genre rows
    val genresOn = Toggle("genres_on", "Genre-Rubriken auf der Startseite", true)
    val genrePos = Choice("genre_pos", "Position", listOf("top" to "Über den Server-Rubriken", "bottom" to "Darunter"), "top")
    val genreSort = Choice("genre_sort", "Reihenfolge in der Rubrik", listOf("random" to "Zufällig", "latest" to "Neueste", "rating" to "Beste Bewertung", "name" to "A–Z"), "random")
    val genreTypes = Choice("genre_types", "Medientyp", TYPES, "all")
    val genreShape = Choice("genre_shape", "Kartenform", listOf("poster" to "Poster", "wide" to "Breitbild"), "poster")
    val genreCount = Range("genre_count", { "Titel je Rubrik: $it" }, 6, 30, 16)

    /** Genres known from the server: [{id, name}] */
    var genreCache: JSONArray
        get() = runCatching { JSONArray(Prefs.str("genre_cache", "[]")) }.getOrDefault(JSONArray())
        set(v) = Prefs.setStr("genre_cache", v.toString())

    /** Ids of genres shown as rows, in display order. null = never chosen yet. */
    var genreEnabled: List<String>?
        get() = Prefs.str("genre_enabled", "").takeIf { it.isNotEmpty() }?.let { s ->
            runCatching { JSONArray(s).let { a -> (0 until a.length()).map { a.getString(it) } } }.getOrNull()
        }
        set(v) = Prefs.setStr("genre_enabled", v?.let { JSONArray(it).toString() } ?: "")

    private val popular = listOf(
        "action", "science fiction", "sci-fi", "science-fiction", "fantasy", "comedy", "komödie",
        "thriller", "horror", "animation", "adventure", "abenteuer", "krimi", "crime"
    )

    /** Picks a sensible default selection the first time genres are loaded. */
    fun defaultGenres(all: JSONArray): List<String> {
        val list = (0 until all.length()).map { all.getJSONObject(it) }
        return popular.mapNotNull { p -> list.firstOrNull { it.getString("name").lowercase() == p }?.getString("id") }
            .distinct().take(6)
    }

    fun enabledGenreObjects(): JSONArray {
        val all = genreCache
        val byId = (0 until all.length()).associate { all.getJSONObject(it).let { o -> o.getString("id") to o } }
        val ids = genreEnabled ?: defaultGenres(all)
        return JSONArray().apply { ids.mapNotNull { byId[it] }.forEach { put(it) } }
    }

    fun json(vararg items: Any): JSONObject = JSONObject().apply {
        items.forEach {
            when (it) {
                is Choice -> put(it.key, it.value)
                is Toggle -> put(it.key, it.value)
                is Range -> put(it.key, it.value)
            }
        }
    }
}
