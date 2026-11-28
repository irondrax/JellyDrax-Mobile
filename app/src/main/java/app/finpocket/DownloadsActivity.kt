package app.finpocket

import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.StatFs
import android.text.format.Formatter
import android.util.LruCache
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.PopupMenu
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import app.finpocket.databinding.ActivityDownloadsBinding
import app.finpocket.databinding.ItemDownloadBinding
import app.finpocket.databinding.ItemHeaderBinding
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.util.concurrent.Executors

class DownloadsActivity : AppCompatActivity() {
    private lateinit var b: ActivityDownloadsBinding
    private val adapter = Adapter()
    private val handler = Handler(Looper.getMainLooper())
    private val io = Executors.newSingleThreadExecutor()
    private val listener: () -> Unit = { runOnUiThread { render() } }

    private val poll = object : Runnable {
        override fun run() {
            if (!io.isShutdown && DownloadStore.all().any { it.status == Status.DOWNLOADING }) io.execute { DownloadStore.refreshFromDownloadManager() }
            handler.postDelayed(this, 1500)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        WindowCompat.setDecorFitsSystemWindows(window, false)
        b = ActivityDownloadsBinding.inflate(layoutInflater)
        setContentView(b.root)
        ViewCompat.setOnApplyWindowInsetsListener(b.root) { v, insets ->
            val bars = insets.getInsets(WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout())
            v.setPadding(bars.left, bars.top, bars.right, bars.bottom)
            insets
        }
        b.list.layoutManager = LinearLayoutManager(this)
        b.list.adapter = adapter
        b.backButton.setOnClickListener { finish() }
        b.settingsButton.setOnClickListener { startActivity(Intent(this, SettingsActivity::class.java)) }
        b.filterGroup.setOnCheckedStateChangeListener { _, _ -> render() }
    }

    override fun onStart() {
        super.onStart()
        Ui.apply(this, b.root)
        b.list.adapter = adapter // recreate rows so they pick up a changed theme
        DownloadStore.addListener(listener)
        io.execute { DownloadStore.refreshFromDownloadManager() }
        handler.post(poll)
        render()
    }

    override fun onStop() {
        DownloadStore.removeListener(listener)
        handler.removeCallbacks(poll)
        super.onStop()
    }

    override fun onDestroy() {
        // Release the worker threads and cached covers of this screen.
        io.shutdown()
        decoder.shutdownNow()
        bitmaps.evictAll()
        super.onDestroy()
    }

    private sealed class Row {
        data class Header(val title: String, val image: String?) : Row()
        class Item(val e: DownloadEntry) : Row()
    }

    private fun render() {
        val all = DownloadStore.all()
        val showMovies = !b.chipSeries.isChecked
        val showSeries = !b.chipMovies.isChecked
        val rows = mutableListOf<Row>()
        val movies = all.filter { it.type != "Episode" }.sortedBy { it.name.lowercase() }
        if (showMovies && movies.isNotEmpty()) {
            rows += Row.Header("Filme & Videos", null)
            movies.forEach { rows += Row.Item(it) }
        }
        if (showSeries) {
            all.filter { it.type == "Episode" }
                .groupBy { it.seriesId ?: it.seriesName ?: "?" }
                .values.sortedBy { (it.first().seriesName ?: "").lowercase() }
                .forEach { eps ->
                    rows += Row.Header(eps.first().seriesName ?: "Serie", eps.firstNotNullOfOrNull { it.seriesPoster })
                    eps.sortedWith(compareBy({ it.seasonNumber ?: 0 }, { it.episodeNumber ?: 0 })).forEach { rows += Row.Item(it) }
                }
        }
        adapter.submit(rows)
        b.emptyText.visibility = if (all.isEmpty()) View.VISIBLE else View.GONE

        val used = all.sumOf { if (it.status == Status.DONE) it.sizeBytes else it.bytesSoFar }
        val free = runCatching { StatFs(DownloadStore.mediaRoot().apply { mkdirs() }.path).availableBytes }.getOrDefault(0L)
        b.storageText.text = "${all.count { it.status == Status.DONE }} offline verfügbar · belegt ${Formatter.formatShortFileSize(this, used)} · frei ${Formatter.formatShortFileSize(this, free)}"
    }

    private fun play(e: DownloadEntry) {
        if (e.status != Status.DONE) {
            Toast.makeText(this, if (e.status == Status.FAILED) "Download fehlgeschlagen: ${e.error ?: ""}" else "Wird noch heruntergeladen …", Toast.LENGTH_SHORT).show()
            return
        }
        startActivity(Intent(this, PlayerActivity::class.java).putExtra(PlayerActivity.EXTRA_ID, e.itemId))
    }

    private fun showMenu(anchor: View, e: DownloadEntry) {
        val pm = PopupMenu(this, anchor)
        if (e.status == Status.DONE) pm.menu.add(0, 1, 0, "Abspielen")
        if (e.status == Status.DONE && e.positionMs > 0 && !e.played) pm.menu.add(0, 2, 0, "Von Anfang an abspielen")
        if (e.status == Status.DONE) pm.menu.add(0, 3, 0, if (e.played) "Als ungesehen markieren" else "Als gesehen markieren")
        if (e.status == Status.FAILED) pm.menu.add(0, 4, 0, "Erneut versuchen")
        pm.menu.add(0, 5, 0, if (e.status == Status.DOWNLOADING) "Abbrechen" else "Löschen")
        pm.setOnMenuItemClickListener { mi ->
            when (mi.itemId) {
                1 -> play(e)
                2 -> { DownloadStore.update(e.itemId) { it.positionMs = 0 }; play(e) }
                3 -> {
                    DownloadStore.update(e.itemId) { it.played = !it.played; it.positionMs = 0; it.needsSync = true }
                    App.instance.appScope.launch { SyncManager.syncPending() }
                }
                4 -> retry(e)
                5 -> MaterialAlertDialogBuilder(this)
                    .setTitle("Download löschen?")
                    .setMessage("„${e.displayTitle}“ wird von diesem Gerät entfernt. Auf dem Server bleibt alles erhalten.")
                    .setNegativeButton("Abbrechen", null)
                    .setPositiveButton("Löschen") { _, _ -> io.execute { DownloadStore.remove(e.itemId) } }
                    .show()
            }
            true
        }
        pm.show()
    }

    private fun retry(e: DownloadEntry) {
        val s = Prefs.session
        if (s == null) { Toast.makeText(this, "Bitte zuerst online anmelden.", Toast.LENGTH_SHORT).show(); return }
        Toast.makeText(this, "Starte erneut …", Toast.LENGTH_SHORT).show()
        App.instance.appScope.launch {
            val r = Downloader.enqueue(applicationContext, listOf(DownloadRequest(e.itemId, null, e.name)), s)
            withContext(Dispatchers.Main) {
                if (r.errors.isNotEmpty()) Toast.makeText(this@DownloadsActivity, r.errors.first(), Toast.LENGTH_LONG).show()
            }
        }
    }

    // ------------------------------------------------------------ adapter

    private val bitmaps = object : LruCache<String, Bitmap>(24 * 1024 * 1024) {
        override fun sizeOf(key: String, value: Bitmap) = value.byteCount
    }
    private val decoder = Executors.newFixedThreadPool(2)

    private fun loadImage(view: ImageView, rel: String?) {
        view.tag = rel
        if (rel == null) { view.setImageDrawable(null); return }
        bitmaps.get(rel)?.let { view.setImageBitmap(it); return }
        view.setImageDrawable(null)
        if (decoder.isShutdown) return
        decoder.execute {
            val f: File = DownloadStore.resolve(rel) ?: return@execute
            val bmp = runCatching { BitmapFactory.decodeFile(f.path, BitmapFactory.Options().apply { inSampleSize = 2 }) }.getOrNull() ?: return@execute
            bitmaps.put(rel, bmp)
            runOnUiThread { if (view.tag == rel) view.setImageBitmap(bmp) }
        }
    }

    private inner class Adapter : RecyclerView.Adapter<RecyclerView.ViewHolder>() {
        private var rows: List<Row> = emptyList()

        fun submit(r: List<Row>) { rows = r; notifyDataSetChanged() }

        override fun getItemCount() = rows.size
        override fun getItemViewType(position: Int) = if (rows[position] is Row.Header) 0 else 1

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): RecyclerView.ViewHolder {
            val inf = LayoutInflater.from(parent.context)
            val v = if (viewType == 0) ItemHeaderBinding.inflate(inf, parent, false).root
            else ItemDownloadBinding.inflate(inf, parent, false).root
            Ui.tint(v)
            return object : RecyclerView.ViewHolder(v) {}
        }

        override fun onBindViewHolder(holder: RecyclerView.ViewHolder, position: Int) {
            when (val row = rows[position]) {
                is Row.Header -> {
                    val hb = ItemHeaderBinding.bind(holder.itemView)
                    hb.headerText.text = row.title
                    hb.headerImage.visibility = if (row.image != null) View.VISIBLE else View.GONE
                    loadImage(hb.headerImage, row.image)
                }
                is Row.Item -> bindItem(ItemDownloadBinding.bind(holder.itemView), row.e)
            }
        }

        private fun bindItem(ib: ItemDownloadBinding, e: DownloadEntry) {
            ib.title.text = e.displayTitle
            ib.subtitle.text = listOfNotNull(
                e.year?.toString(),
                if (e.runtimeMs > 0) "${e.runtimeMs / 60000} min" else null,
                e.quality.ifEmpty { null },
                if (e.subtitles.isNotEmpty()) "${e.subtitles.size} UT" else null
            ).joinToString(" · ")
            ib.poster.setBackgroundColor(Ui.look.surface2)
            loadImage(ib.poster, e.poster)
            when (e.status) {
                Status.DONE -> {
                    val pct = if (e.played) 100 else if (e.runtimeMs > 0) (e.positionMs * 100 / e.runtimeMs).toInt() else 0
                    ib.progress.isIndeterminate = false
                    ib.progress.progress = pct
                    ib.progress.visibility = if (pct > 0) View.VISIBLE else View.INVISIBLE
                    ib.status.text = buildString {
                        append("✓ Offline · ").append(Formatter.formatShortFileSize(this@DownloadsActivity, e.sizeBytes))
                        if (e.played) append(" · gesehen")
                        else if (e.positionMs > 0) append(" · ${e.positionMs / 60000} min angesehen")
                        if (e.needsSync) append(" · Sync ausstehend")
                    }
                    ib.status.setTextColor(Ui.look.p.dim)
                }
                Status.DOWNLOADING, Status.PREPARING -> {
                    ib.progress.visibility = View.VISIBLE
                    if (e.bytesTotal > 0) {
                        ib.progress.isIndeterminate = false
                        ib.progress.progress = (e.bytesSoFar * 100 / e.bytesTotal).toInt()
                        ib.status.text = "Lädt … ${Formatter.formatShortFileSize(this@DownloadsActivity, e.bytesSoFar)} / ${Formatter.formatShortFileSize(this@DownloadsActivity, e.bytesTotal)}"
                    } else {
                        ib.progress.isIndeterminate = true
                        ib.status.text = if (e.status == Status.PREPARING) "Wird vorbereitet …"
                        else if (e.bytesSoFar > 0) "Lädt (Server konvertiert) … ${Formatter.formatShortFileSize(this@DownloadsActivity, e.bytesSoFar)}"
                        else if (Prefs.wifiOnly) "In Warteschlange (wartet ggf. auf WLAN)" else "In Warteschlange …"
                    }
                    ib.status.setTextColor(Ui.look.accent)
                }
                Status.FAILED -> {
                    ib.progress.visibility = View.INVISIBLE
                    ib.status.text = "Fehlgeschlagen: ${e.error ?: "unbekannt"}"
                    ib.status.setTextColor(getColor(R.color.danger))
                }
            }
            ib.root.setOnClickListener { play(e) }
            ib.root.setOnLongClickListener { showMenu(ib.menuButton, e); true }
            ib.menuButton.setOnClickListener { showMenu(it, e) }
        }
    }
}
