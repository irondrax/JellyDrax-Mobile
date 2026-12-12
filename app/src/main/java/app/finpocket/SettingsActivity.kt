package app.finpocket

import android.content.Intent
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.text.format.Formatter
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.HorizontalScrollView
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.lifecycle.lifecycleScope
import app.finpocket.databinding.ActivitySettingsBinding
import com.google.android.material.button.MaterialButton
import com.google.android.material.chip.Chip
import com.google.android.material.chip.ChipGroup
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.google.android.material.materialswitch.MaterialSwitch
import com.google.android.material.slider.Slider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject

/**
 * Settings: a menu page plus one page per section (Design, Media Bar, Startseite, Downloads, Server).
 * Pages are built in code from the option definitions in [Opt]; every change re-applies the look as live preview.
 */
class SettingsActivity : AppCompatActivity() {
    private lateinit var b: ActivitySettingsBinding
    private var section: String? = null
    private var genreState = "idle" // idle | loading | error | nosession

    private fun dp(x: Int) = (x * resources.displayMetrics.density).toInt()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        WindowCompat.setDecorFitsSystemWindows(window, false)
        b = ActivitySettingsBinding.inflate(layoutInflater)
        setContentView(b.root)
        ViewCompat.setOnApplyWindowInsetsListener(b.root) { v, insets ->
            val bars = insets.getInsets(WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout())
            v.setPadding(bars.left, bars.top, bars.right, bars.bottom)
            insets
        }
        section = intent.getStringExtra(EXTRA_SECTION)
        if (section == S_UPDATES) {
            if (intent.getBooleanExtra(EXTRA_INSTALL, false)) Updater.known?.let { startUpdate(it) }
            else if (updState == "idle") checkForUpdate()
        }
        b.backButton.setOnClickListener { finish() }
        b.titleText.text = when (section) {
            S_DESIGN -> "Design"
            S_MEDIABAR -> "Media Bar"
            S_HOME -> "Startseite"
            S_DOWNLOADS -> "Downloads"
            S_SERVER -> "Server"
            S_UPDATES -> "Updates"
            else -> "Einstellungen"
        }
        if (section == S_HOME && Opt.genreCache.length() == 0) loadGenres()
        render()
    }

    override fun onResume() {
        super.onResume()
        render()
    }

    // ================================================================= rendering

    private fun render() {
        val y = b.scroll.scrollY
        val c = b.content
        c.removeAllViews()
        when (section) {
            S_DESIGN -> designPage(c)
            S_MEDIABAR -> mediaBarPage(c)
            S_HOME -> homePage(c)
            S_DOWNLOADS -> downloadsPage(c)
            S_SERVER -> serverPage(c)
            S_UPDATES -> updatesPage(c)
            else -> menuPage(c)
        }
        Ui.apply(this, b.root)
        tintSliders(c)
        b.scroll.post { b.scroll.scrollTo(0, y) }
    }

    private fun menuPage(c: LinearLayout) {
        val l = Ui.look
        val entries = listOf(
            Triple(S_DESIGN, "Design", "${l.p.name} · ${Opt.cardStyle.options.first { it.first == Opt.cardStyle.value }.second} · ${Corners.entries.first { it == Prefs.corners }.label}"),
            Triple(S_MEDIABAR, "Media Bar", if (Prefs.mediaBarEnabled) "${Prefs.mediaBarSource.label} · ${Prefs.mediaBarCount} Titel" else "Aus"),
            Triple(S_HOME, "Startseite", if (Opt.genresOn.value) "${Opt.enabledGenreObjects().length()} Genre-Rubriken" else "Genre-Rubriken aus"),
            Triple(S_DOWNLOADS, "Downloads", "${Prefs.quality.label.substringBefore(" (").substringBefore(" ·")}${if (Prefs.wifiOnly) " · nur WLAN" else ""}"),
            Triple(S_SERVER, "Server", Prefs.serverUrl.ifEmpty { "Nicht eingerichtet" }),
            Triple(S_UPDATES, "Updates", Updater.known?.takeIf { Updater.isNewer(it.version) }?.let { "Version ${it.version} verfügbar" }
                ?: "Version ${BuildConfig.VERSION_NAME} · ${if (Updater.autoCheck) "automatische Prüfung an" else "manuell"}"),
        )
        c.addView(space(8))
        entries.forEach { (key, title, sub) ->
            val row = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(dp(18), dp(16), dp(10), dp(16))
                tag = "card"
                isClickable = true
                foreground = getDrawable(android.R.drawable.list_selector_background)
                setOnClickListener { startActivity(Intent(this@SettingsActivity, SettingsActivity::class.java).putExtra(EXTRA_SECTION, key)) }
                layoutParams = LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(10) }
            }
            val texts = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; layoutParams = LinearLayout.LayoutParams(0, -2, 1f) }
            texts.addView(TextView(this).apply { text = title; textSize = 17f; setTypeface(typeface, Typeface.BOLD) })
            texts.addView(TextView(this).apply { text = sub; textSize = 13f; tag = "dim"; maxLines = 1; ellipsize = android.text.TextUtils.TruncateAt.END })
            row.addView(texts)
            row.addView(ImageView(this).apply { setImageResource(R.drawable.ic_chevron); tag = "icon"; layoutParams = LinearLayout.LayoutParams(dp(28), dp(28)) })
            c.addView(row)
        }
        c.addView(TextView(this).apply {
            text = "JellyDrax Mobile ${BuildConfig.VERSION_NAME}"; tag = "dim"; textSize = 12f; gravity = Gravity.CENTER
            setPadding(0, dp(18), 0, 0)
        })
    }

    private fun designPage(c: LinearLayout) {
        c.addView(title("Farben"))
        c.addView(card {
            it.addView(label("Theme"))
            it.addView(themeRow())
            it.addView(label("Akzentfarbe", top = 18))
            it.addView(accentRow())
            if (Prefs.customHue >= 0) it.addView(hueSlider())
            it.addView(toggle("OLED-Schwarz (spart Akku)", Prefs.oled) { v -> Prefs.oled = v })
            it.addView(toggle("Farbverlauf im Hintergrund", Prefs.gradient) { v -> Prefs.gradient = v })
            it.addView(toggle("Medienbilder im Hintergrund", Prefs.mediaBackdrops) { v -> Prefs.mediaBackdrops = v })
        })
        c.addView(title("Form & Schrift"))
        c.addView(card {
            it.addView(label("Ecken"))
            it.addView(chips(Corners.entries.map { e -> e.name to e.label }, Prefs.corners.name) { v -> Prefs.corners = Corners.valueOf(v) })
            listOf(Opt.cardStyle, Opt.cardSize, Opt.textSize).forEach { o -> it.addView(label(o.title, top = 14)); it.addView(choice(o)) }
            it.addView(toggle("JellyDrax-Schrift (Inter)", Prefs.ownFont) { v -> Prefs.ownFont = v })
            it.addView(toggle(Opt.cardTitles))
        })
        c.addView(title("Kopfzeile & Rubriken"))
        c.addView(card {
            listOf(Opt.header, Opt.sectionStyle).forEachIndexed { i, o -> it.addView(label(o.title, top = if (i == 0) 0 else 14)); it.addView(choice(o)) }
            it.addView(toggle(Opt.wordmark))
            it.addView(toggle(Opt.reduceMotion))
            it.addView(toggle("Eigenes CSS des Servers ignorieren", Prefs.ignoreServerCss) { v -> Prefs.ignoreServerCss = v })
            it.addView(hint("Das Design gilt für Bibliothek, Menüs und Dialoge. Den Video-Player lässt JellyDrax Mobile unverändert, damit Server-Plugins wie Intro Skipper dort wie gewohnt funktionieren."))
        })
    }

    private fun mediaBarPage(c: LinearLayout) {
        c.addView(card {
            it.addView(toggle("Media Bar auf der Startseite", Prefs.mediaBarEnabled) { v -> Prefs.mediaBarEnabled = v })
            it.addView(toggle("Media-Bar-Plugin des Servers ausblenden", Prefs.hideServerMediaBar) { v -> Prefs.hideServerMediaBar = v })
        })
        if (!Prefs.mediaBarEnabled) return
        c.addView(title("Inhalt"))
        c.addView(card {
            it.addView(label("Auswahl"))
            it.addView(chips(MediaBarSource.entries.map { e -> e.name to e.label }, Prefs.mediaBarSource.name) { v -> Prefs.mediaBarSource = MediaBarSource.valueOf(v) })
            it.addView(label(Opt.mbTypes.title, top = 14)); it.addView(choice(Opt.mbTypes))
            it.addView(slider({ n -> "Anzahl Titel: $n" }, 3, 20, Prefs.mediaBarCount) { v -> Prefs.mediaBarCount = v })
        })
        c.addView(title("Stil"))
        c.addView(card {
            it.addView(choice(Opt.mbStyle))
            it.addView(hint(when (Opt.mbStyle.value) {
                "poster" -> "Unscharfer Hintergrund, das Cover steht groß neben dem Text."
                "split" -> "Bild oben, Informationen darunter auf einer ruhigen Fläche."
                "glass" -> "Der Text liegt in einer Milchglas-Fläche über dem Bild."
                "minimal" -> "Nur Titel, Infozeile und Knöpfe."
                "peek" -> "Karten-Karussell: Die Nachbartitel schauen links und rechts herein. Antippen blättert hin."
                "magazine" -> "Große, fette Titel wie auf einem Magazin-Cover, Infos als Chips."
                else -> "Großes Kinobild, Text unten links."
            }))
        })
        c.addView(title("Aussehen"))
        c.addView(card {
            listOf(Opt.mbSize, Opt.mbLayout, Opt.mbAlign, Opt.mbTransition, Opt.mbIndicator).forEachIndexed { i, o ->
                it.addView(label(o.title, top = if (i == 0) 0 else 14)); it.addView(choice(o))
                if (o === Opt.mbSize) it.addView(hint(if (Opt.mbSize.value == "169")
                    "Das Hintergrundbild erscheint vollständig im Format 16:9, Titel und Infos stehen darunter. Der Zoom-Effekt ist dabei aus, damit nichts abgeschnitten wird."
                    else "Groß, Mittel und Klein füllen die Fläche, dabei wird das Bild an den Rändern beschnitten."))
            }
            it.addView(toggle("Langsamer Zoom auf das Hintergrundbild", Prefs.mediaBarKenBurns) { v -> Prefs.mediaBarKenBurns = v })
        })
        c.addView(title("Anzeigen"))
        c.addView(card {
            listOf(Opt.mbLogo, Opt.mbMeta, Opt.mbOverview, Opt.mbFav).forEach { t -> it.addView(toggle(t)) }
        })
        c.addView(title("Wechsel"))
        c.addView(card {
            it.addView(toggle(Opt.mbAutoplay))
            if (Opt.mbAutoplay.value) it.addView(slider({ n -> "Wechsel alle $n Sekunden" }, 4, 20, Prefs.mediaBarInterval) { v -> Prefs.mediaBarInterval = v })
        })
    }

    private fun homePage(c: LinearLayout) {
        c.addView(title("Rubriken des Servers"))
        c.addView(card {
            it.addView(toggle(Opt.mergeContinue))
            it.addView(hint("Angefangene Filme und Folgen stehen vorne, danach die nächsten Folgen deiner Serien. Eine Serie erscheint nur einmal."))
            it.addView(toggle(Opt.hideMyMediaTitle))
            it.addView(hint("Gilt für „Meine Medien“ und „Meine Medien (klein)“. Die Bibliotheken selbst bleiben sichtbar."))
        })
        c.addView(title("Genre-Rubriken"))
        c.addView(card {
            it.addView(toggle(Opt.genresOn))
            it.addView(hint("Zusätzliche Rubriken wie Action, Science-Fiction oder Fantasy. Wähle unten, welche Genres erscheinen."))
        })
        if (!Opt.genresOn.value) return
        c.addView(title("Darstellung"))
        c.addView(card {
            listOf(Opt.genrePos, Opt.genreSort, Opt.genreTypes, Opt.genreShape).forEachIndexed { i, o ->
                it.addView(label(o.title, top = if (i == 0) 0 else 14)); it.addView(choice(o))
            }
            it.addView(slider(Opt.genreCount.title, Opt.genreCount.from, Opt.genreCount.to, Opt.genreCount.value) { v -> Opt.genreCount.value = v })
        })
        c.addView(title("Genres"))
        c.addView(card { box ->
            val all = Opt.genreCache
            when {
                genreState == "loading" -> box.addView(hint("Lade Genres vom Server …"))
                all.length() == 0 && genreState == "nosession" -> box.addView(hint("Melde dich einmal in der Bibliothek an, dann kann JellyDrax die Genres deines Servers laden."))
                all.length() == 0 && genreState == "error" -> box.addView(hint("Die Genres konnten nicht geladen werden. Ist der Server erreichbar?"))
                all.length() == 0 -> box.addView(hint("Auf dem Server wurden keine Genres gefunden."))
                else -> {
                    val enabled = (Opt.genreEnabled ?: Opt.defaultGenres(all)).toMutableList()
                    box.addView(hint("${enabled.size} von ${all.length()} Genres eingeschaltet. Die Rubriken erscheinen in der Reihenfolge, in der du sie einschaltest."))
                    for (i in 0 until all.length()) {
                        val g = all.getJSONObject(i)
                        val id = g.getString("id")
                        val count = g.optInt("count", -1)
                        val label = g.getString("name") + if (count > 0) "  ($count)" else ""
                        box.addView(toggle(label, id in enabled) { on ->
                            val cur = (Opt.genreEnabled ?: Opt.defaultGenres(all)).toMutableList()
                            cur.remove(id); if (on) cur.add(id)
                            Opt.genreEnabled = cur
                        })
                    }
                }
            }
            box.addView(MaterialButton(this).apply {
                text = "Genres neu laden"; tag = "outline"
                layoutParams = LinearLayout.LayoutParams(-2, -2).apply { marginStart = dp(16); topMargin = dp(8) }
                setOnClickListener { loadGenres() }
            })
        })
    }

    private fun downloadsPage(c: LinearLayout) {
        c.addView(title("Qualität"))
        c.addView(card {
            it.addView(chips(Quality.entries.map { q -> q.name to q.label }, Prefs.quality.name, vertical = true) { v -> Prefs.quality = Quality.valueOf(v) })
            it.addView(hint("„Automatisch“ lädt die Originaldatei, wenn dein Handy sie abspielen kann. Sonst lässt es den Server nur das Nötige umwandeln (z. B. DTS-/TrueHD-Ton zu AAC). 1080p, 720p und 480p sparen Speicher, dafür muss der Server umwandeln."))
        })
        c.addView(title("Speicher"))
        c.addView(card {
            it.addView(toggle("Nur über WLAN herunterladen", Prefs.wifiOnly) { v -> Prefs.wifiOnly = v })
            val all = DownloadStore.all()
            it.addView(hint("${all.size} Downloads · ${Formatter.formatShortFileSize(this, all.sumOf { e -> e.sizeBytes })} belegt"))
            it.addView(MaterialButton(this).apply {
                text = "Alle Downloads löschen"; tag = "danger"
                layoutParams = LinearLayout.LayoutParams(-2, -2).apply { marginStart = dp(16); topMargin = dp(6) }
                setOnClickListener {
                    MaterialAlertDialogBuilder(this@SettingsActivity)
                        .setTitle("Alle Downloads löschen?")
                        .setMessage("Alle heruntergeladenen Medien werden von diesem Gerät entfernt.")
                        .setNegativeButton("Abbrechen", null)
                        .setPositiveButton("Löschen") { _, _ ->
                            Thread { DownloadStore.all().forEach { e -> DownloadStore.remove(e.itemId) }; runOnUiThread { render() } }.start()
                        }.show()
                }
            })
        })
    }

    private fun serverPage(c: LinearLayout) {
        c.addView(card {
            it.addView(TextView(this).apply {
                text = Prefs.serverUrl.ifEmpty { "Kein Server eingerichtet" }; textSize = 15f; setTextIsSelectable(true)
                setPadding(dp(16), dp(4), dp(16), dp(8))
            })
            it.addView(MaterialButton(this).apply {
                text = "Server ändern"; tag = "outline"
                layoutParams = LinearLayout.LayoutParams(-2, -2).apply { marginStart = dp(16) }
                setOnClickListener {
                    startActivity(Intent(this@SettingsActivity, MainActivity::class.java)
                        .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP)
                        .putExtra(MainActivity.EXTRA_ACTION, MainActivity.ACTION_CHANGE_SERVER))
                }
            })
        })
    }

    // ================================================================= updates

    private var updState = "idle" // idle | checking | error | downloading | installing
    private var updError: String? = null
    private var updProgress = 0

    private fun updatesPage(c: LinearLayout) {
        val rel = Updater.known
        val newer = rel != null && Updater.isNewer(rel.version)
        c.addView(card {
            it.addView(label("Installiert: JellyDrax Mobile ${BuildConfig.VERSION_NAME}"))
            it.addView(hint(when {
                updState == "checking" -> "Suche nach Updates …"
                updState == "error" -> "Prüfung fehlgeschlagen: ${updError ?: "unbekannter Fehler"}"
                newer -> "Version ${rel!!.version} ist verfügbar."
                rel != null -> "Du hast die neueste Version."
                else -> "Noch nicht geprüft."
            }))
            if (newer && rel != null) {
                if (updState == "downloading" || updState == "installing") {
                    it.addView(android.widget.ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal).apply {
                        max = 100; progress = updProgress; isIndeterminate = updState == "installing"
                        layoutParams = LinearLayout.LayoutParams(-1, dp(8)).apply { marginStart = dp(16); marginEnd = dp(16); topMargin = dp(6) }
                    })
                    it.addView(hint(if (updState == "installing") "Wird an Android übergeben …" else "Lade herunter … $updProgress %"))
                } else {
                    it.addView(MaterialButton(this).apply {
                        text = "Update auf ${rel.version} installieren"
                        layoutParams = LinearLayout.LayoutParams(-2, -2).apply { marginStart = dp(16); topMargin = dp(6) }
                        setOnClickListener { startUpdate(rel) }
                    })
                }
            }
            it.addView(MaterialButton(this).apply {
                text = "Nach Updates suchen"; tag = "outline"
                isEnabled = updState != "checking" && updState != "downloading"
                layoutParams = LinearLayout.LayoutParams(-2, -2).apply { marginStart = dp(16); topMargin = dp(6) }
                setOnClickListener { checkForUpdate() }
            })
        })
        if (newer && rel != null && rel.notes.isNotBlank()) {
            c.addView(title("Neu in ${rel.version}"))
            c.addView(card { it.addView(TextView(this).apply {
                text = rel.notes.replace(Regex("(?m)^#+\\s*"), "").replace("**", "")
                textSize = 14f; setPadding(dp(16), dp(2), dp(16), dp(6)); setTextIsSelectable(true)
            }) })
        }
        c.addView(title("Einstellungen"))
        c.addView(card {
            it.addView(toggle("Beim Start automatisch prüfen (höchstens täglich)", Updater.autoCheck) { v -> Updater.autoCheck = v })
            it.addView(hint("Updates kommen aus den Releases von github.com/${Updater.REPO}. Android installiert sie nur, wenn sie mit demselben Schlüssel signiert sind wie die installierte App."))
            it.addView(MaterialButton(this).apply {
                text = "Releases auf GitHub öffnen"; tag = "flat"
                layoutParams = LinearLayout.LayoutParams(-2, -2).apply { marginStart = dp(8) }
                setOnClickListener { runCatching { startActivity(Intent(Intent.ACTION_VIEW, android.net.Uri.parse(Updater.RELEASES_URL))) } }
            })
        })
    }

    private fun checkForUpdate() {
        updState = "checking"; updError = null; render()
        lifecycleScope.launch {
            val result = withContext(Dispatchers.IO) { runCatching { Updater.fetchLatest() } }
            updState = if (result.isSuccess) "idle" else "error"
            updError = result.exceptionOrNull()?.message ?: result.exceptionOrNull()?.javaClass?.simpleName
            render()
        }
    }

    private fun startUpdate(rel: Updater.Release) {
        if (!Updater.canInstall(this)) {
            MaterialAlertDialogBuilder(this)
                .setTitle("Installation erlauben")
                .setMessage("Damit JellyDrax Mobile sich selbst aktualisieren kann, erlaube einmalig „Apps aus dieser Quelle installieren“. Danach tippe erneut auf Update.")
                .setNegativeButton("Abbrechen", null)
                .setPositiveButton("Zu den Einstellungen") { _, _ ->
                    runCatching {
                        startActivity(Intent(android.provider.Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, android.net.Uri.parse("package:$packageName")))
                    }
                }.show()
            return
        }
        updState = "downloading"; updProgress = 0; render()
        lifecycleScope.launch {
            val result = withContext(Dispatchers.IO) {
                runCatching {
                    var last = -1
                    Updater.download(this@SettingsActivity, rel) { done, total ->
                        val pct = if (total > 0) (done * 100 / total).toInt() else 0
                        if (pct != last) { last = pct; runOnUiThread { updProgress = pct; render() } }
                    }
                }
            }
            val file = result.getOrNull()
            if (file == null) {
                updState = "error"; updError = result.exceptionOrNull()?.message; render(); return@launch
            }
            updState = "installing"; render()
            val installed = withContext(Dispatchers.IO) { runCatching { Updater.install(this@SettingsActivity, file) } }
            if (installed.isFailure) { updState = "error"; updError = installed.exceptionOrNull()?.message }
            else updState = "idle"
            render()
        }
    }

    // ================================================================= genres

    private fun loadGenres() {
        val s = Prefs.session
        if (s == null) { genreState = "nosession"; render(); return }
        genreState = "loading"; render()
        lifecycleScope.launch {
            val result = withContext(Dispatchers.IO) {
                Net.getJson(s, "/Genres?userId=${s.userId}&IncludeItemTypes=Movie,Series&Recursive=true&SortBy=SortName&Fields=ItemCounts&EnableTotalRecordCount=false")
            }
            if (result == null) { genreState = "error"; render(); return@launch }
            val items = result.optJSONArray("Items") ?: JSONArray()
            val out = JSONArray()
            for (i in 0 until items.length()) {
                val g = items.getJSONObject(i)
                val n = g.optInt("MovieCount", 0) + g.optInt("SeriesCount", 0)
                out.put(JSONObject().put("id", g.getString("Id")).put("name", g.getString("Name")).put("count", if (g.has("MovieCount") || g.has("SeriesCount")) n else -1))
            }
            Opt.genreCache = out
            if (Opt.genreEnabled == null) Opt.genreEnabled = Opt.defaultGenres(out)
            genreState = "idle"
            render()
        }
    }

    // ================================================================= building blocks

    private fun space(h: Int) = View(this).apply { layoutParams = LinearLayout.LayoutParams(-1, dp(h)) }

    private fun title(t: String) = TextView(this).apply {
        text = t; tag = "accent"; textSize = 13f; setTypeface(typeface, Typeface.BOLD)
        setPadding(dp(4), dp(20), dp(4), dp(8))
    }

    private fun label(t: String, top: Int = 0) = TextView(this).apply {
        text = t; textSize = 14f; setTypeface(typeface, Typeface.BOLD)
        setPadding(dp(16), dp(top), dp(16), dp(8))
    }

    private fun hint(t: String) = TextView(this).apply {
        text = t; tag = "dim"; textSize = 12f
        setPadding(dp(16), dp(6), dp(16), dp(6))
    }

    private fun card(build: (LinearLayout) -> Unit) = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        tag = "card"
        setPadding(0, dp(14), 0, dp(10))
        build(this)
    }

    private fun toggle(t: Toggle) = toggle(t.title, t.value) { t.value = it }

    private fun toggle(text: String, value: Boolean, set: (Boolean) -> Unit) = MaterialSwitch(this).apply {
        this.text = text
        textSize = 15f
        minHeight = dp(50)
        setPadding(dp(16), 0, dp(16), 0)
        isChecked = value
        layoutParams = LinearLayout.LayoutParams(-1, -2)
        setOnCheckedChangeListener { _, v -> set(v); render() }
    }

    private fun choice(o: Choice) = chips(o.options, o.value) { o.value = it }

    private fun chips(options: List<Pair<String, String>>, selected: String, vertical: Boolean = false, set: (String) -> Unit): View {
        val group = ChipGroup(this).apply {
            isSingleSelection = true
            isSelectionRequired = true
            chipSpacingHorizontal = dp(8)
            chipSpacingVertical = 0
            setPadding(dp(16), 0, dp(16), dp(4))
        }
        options.forEach { (key, label) ->
            group.addView(Chip(this, null, com.google.android.material.R.attr.chipStyle).apply {
                text = label
                isCheckable = true
                isChecked = key == selected
                checkedIcon = null
                isCheckedIconVisible = false
                setOnClickListener { if (key != selected) { set(key); render() } else isChecked = true }
            })
        }
        return group
    }

    private fun slider(title: (Int) -> String, from: Int, to: Int, value: Int, set: (Int) -> Unit): View {
        val box = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(0, dp(10), 0, 0) }
        val lbl = label(title(value))
        box.addView(lbl)
        box.addView(Slider(this).apply {
            valueFrom = from.toFloat(); valueTo = to.toFloat(); stepSize = 1f
            this.value = value.coerceIn(from, to).toFloat()
            isTickVisible = false
            tag = "slider"
            layoutParams = LinearLayout.LayoutParams(-1, -2).apply { marginStart = dp(8); marginEnd = dp(8) }
            addOnChangeListener { _, v, _ -> set(v.toInt()); lbl.text = title(v.toInt()) }
        })
        return box
    }

    private fun tintSliders(v: View) {
        val l = Ui.look
        if (v is Slider && v.tag == "slider") {
            v.thumbTintList = ColorStateList.valueOf(l.accent)
            v.trackActiveTintList = ColorStateList.valueOf(l.accent)
            v.trackInactiveTintList = ColorStateList.valueOf(l.surface2)
            v.haloTintList = ColorStateList.valueOf(Look.withAlpha(l.accent, 0.2f))
        }
        if (v is ViewGroup) for (i in 0 until v.childCount) tintSliders(v.getChildAt(i))
    }

    private fun scroller(row: LinearLayout) = HorizontalScrollView(this).apply {
        isHorizontalScrollBarEnabled = false
        clipToPadding = false
        setPadding(dp(12), 0, dp(12), 0)
        addView(row)
    }

    private fun themeRow(): View {
        val current = Ui.look
        val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        Themes.presets.forEach { p ->
            val selected = p.id == Prefs.themeId
            val tile = FrameLayout(this).apply {
                layoutParams = LinearLayout.LayoutParams(dp(104), dp(136)).apply { marginEnd = dp(10) }
                background = GradientDrawable(GradientDrawable.Orientation.TL_BR, intArrayOf(p.bg, p.bg2)).apply {
                    cornerRadius = dp(16).toFloat()
                    setStroke(if (selected) dp(3) else dp(1), if (selected) current.accent else Look.withAlpha(p.text, 0.15f))
                }
                contentDescription = p.name
                tag = "keep"
                setOnClickListener { Prefs.themeId = p.id; Prefs.accentOverride = 0; Prefs.customHue = -1; render() }
            }
            tile.addView(View(this).apply {
                background = GradientDrawable().apply { setColor(p.surface); cornerRadius = dp(8).toFloat() }
                layoutParams = FrameLayout.LayoutParams(dp(80), dp(42)).apply { gravity = Gravity.TOP or Gravity.CENTER_HORIZONTAL; topMargin = dp(14) }
            })
            tile.addView(View(this).apply {
                background = GradientDrawable().apply { setColor(p.surface2); cornerRadius = dp(4).toFloat() }
                layoutParams = FrameLayout.LayoutParams(dp(50), dp(8)).apply { gravity = Gravity.TOP or Gravity.START; topMargin = dp(24); marginStart = dp(22) }
            })
            tile.addView(View(this).apply {
                background = GradientDrawable(GradientDrawable.Orientation.LEFT_RIGHT, intArrayOf(p.accent, p.accent2)).apply { cornerRadius = dp(8).toFloat() }
                layoutParams = FrameLayout.LayoutParams(dp(56), dp(16)).apply { gravity = Gravity.TOP or Gravity.START; topMargin = dp(66); marginStart = dp(12) }
            })
            tile.addView(TextView(this).apply {
                text = p.name; setTextColor(p.text); textSize = 12f; setTypeface(typeface, Typeface.BOLD); maxLines = 2
                layoutParams = FrameLayout.LayoutParams(-1, -2).apply { gravity = Gravity.BOTTOM; marginStart = dp(12); marginEnd = dp(8); bottomMargin = dp(12) }
            })
            row.addView(tile)
        }
        return scroller(row)
    }

    private fun accentRow(): View {
        val p = Themes.byId(Prefs.themeId)
        val current = Ui.look
        val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        fun swatch(fill: GradientDrawable, selected: Boolean, label: String?, desc: String, onClick: () -> Unit) = FrameLayout(this).apply {
            layoutParams = LinearLayout.LayoutParams(dp(44), dp(44)).apply { marginEnd = dp(10) }
            background = fill.apply { shape = GradientDrawable.OVAL; setStroke(dp(if (selected) 3 else 0), current.p.text) }
            contentDescription = desc
            tag = "keep"
            setOnClickListener { onClick() }
            if (label != null) addView(TextView(this@SettingsActivity).apply {
                text = label; setTypeface(typeface, Typeface.BOLD); gravity = Gravity.CENTER
                setTextColor(Color.WHITE); setShadowLayer(4f, 0f, 1f, Color.BLACK)
                layoutParams = FrameLayout.LayoutParams(-1, -1)
            })
        }
        val custom = Prefs.customHue >= 0
        row.addView(swatch(GradientDrawable().apply { setColor(p.accent) }, !custom && Prefs.accentOverride == 0, "A", "Theme-Farbe") {
            Prefs.accentOverride = 0; Prefs.customHue = -1; render()
        })
        Themes.accents.forEach { col ->
            row.addView(swatch(GradientDrawable().apply { setColor(col) }, !custom && Prefs.accentOverride == col, null, "Akzentfarbe") {
                Prefs.accentOverride = col; Prefs.customHue = -1; render()
            })
        }
        val rainbow = GradientDrawable(GradientDrawable.Orientation.TL_BR, intArrayOf(
            Color.parseColor("#FF4D4D"), Color.parseColor("#FFD24D"), Color.parseColor("#4DFF88"), Color.parseColor("#4DB8FF"), Color.parseColor("#B84DFF")))
        row.addView(swatch(rainbow, custom, "+", "Eigene Farbe") {
            if (Prefs.customHue < 0) Prefs.customHue = 280
            render()
        })
        return scroller(row)
    }

    private fun hueSlider(): View {
        val box = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(0, dp(12), 0, 0) }
        box.addView(label("Eigene Farbe"))
        val bar = View(this).apply {
            background = GradientDrawable(GradientDrawable.Orientation.LEFT_RIGHT,
                IntArray(7) { i -> LookPrefs.customAccent(i * 60) }).apply { cornerRadius = dp(6).toFloat() }
            layoutParams = LinearLayout.LayoutParams(-1, dp(12)).apply { marginStart = dp(24); marginEnd = dp(24) }
            tag = "keep"
        }
        box.addView(bar)
        box.addView(Slider(this).apply {
            valueFrom = 0f; valueTo = 360f; stepSize = 1f; value = Prefs.customHue.coerceIn(0, 360).toFloat()
            isTickVisible = false
            tag = "slider"
            layoutParams = LinearLayout.LayoutParams(-1, -2).apply { marginStart = dp(8); marginEnd = dp(8) }
            addOnSliderTouchListener(object : Slider.OnSliderTouchListener {
                override fun onStartTrackingTouch(slider: Slider) {}
                override fun onStopTrackingTouch(slider: Slider) { Prefs.customHue = slider.value.toInt(); render() }
            })
        })
        return box
    }

    companion object {
        const val EXTRA_SECTION = "section"
        const val S_DESIGN = "design"
        const val S_MEDIABAR = "mediabar"
        const val S_HOME = "home"
        const val S_DOWNLOADS = "downloads"
        const val S_SERVER = "server"
        const val S_UPDATES = "updates"
        const val EXTRA_INSTALL = "install"
    }
}
