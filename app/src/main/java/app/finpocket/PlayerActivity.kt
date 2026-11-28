package app.finpocket

import android.app.PictureInPictureParams
import android.content.Intent
import android.content.pm.ActivityInfo
import android.content.res.Configuration
import android.net.Uri
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.util.Rational
import android.view.View
import android.view.WindowManager
import android.widget.Toast
import androidx.annotation.OptIn
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.trackselection.DefaultTrackSelector
import androidx.media3.ui.PlayerView
import app.finpocket.databinding.ActivityPlayerBinding
import kotlinx.coroutines.launch
import java.util.Locale

@OptIn(UnstableApi::class)
class PlayerActivity : AppCompatActivity() {
    private lateinit var b: ActivityPlayerBinding
    private var player: ExoPlayer? = null
    private var entry: DownloadEntry? = null
    private val handler = Handler(Looper.getMainLooper())
    private var lastSave = 0L
    private var activeSegment: Segment? = null

    private val ticker = object : Runnable {
        override fun run() {
            updateSkipButton()
            val now = System.currentTimeMillis()
            if (now - lastSave > 10_000) { lastSave = now; saveProgress(false) }
            handler.postDelayed(this, 500)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        b = ActivityPlayerBinding.inflate(layoutInflater)
        setContentView(b.root)
        requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        WindowCompat.setDecorFitsSystemWindows(window, false)
        WindowInsetsControllerCompat(window, window.decorView).apply {
            hide(WindowInsetsCompat.Type.systemBars())
            systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        }
        b.closeButton.setOnClickListener { finish() }
        b.skipButton.setOnClickListener { activeSegment?.let { player?.seekTo(it.endMs) } }
        b.playerView.setControllerVisibilityListener(PlayerView.ControllerVisibilityListener { v ->
            b.topBar.visibility = v
        })
        b.playerView.setShowSubtitleButton(true)
        initPlayer()
        load(intent.getStringExtra(EXTRA_ID))
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        saveProgress(false)
        load(intent.getStringExtra(EXTRA_ID))
    }

    private fun initPlayer() {
        val lang = Locale.getDefault().language
        val selector = DefaultTrackSelector(this).apply {
            setParameters(buildUponParameters().setPreferredAudioLanguage(lang).setPreferredTextLanguage(null))
        }
        val renderers = DefaultRenderersFactory(this)
            .setEnableDecoderFallback(true)
            .setExtensionRendererMode(DefaultRenderersFactory.EXTENSION_RENDERER_MODE_ON)
        val p = ExoPlayer.Builder(this, renderers)
            .setTrackSelector(selector)
            .setSeekBackIncrementMs(10_000)
            .setSeekForwardIncrementMs(30_000)
            .setHandleAudioBecomingNoisy(true)
            .setAudioAttributes(AudioAttributes.Builder().setUsage(C.USAGE_MEDIA).setContentType(C.AUDIO_CONTENT_TYPE_MOVIE).build(), true)
            .build()
        p.addListener(object : Player.Listener {
            override fun onPlaybackStateChanged(state: Int) {
                if (state == Player.STATE_ENDED) onEnded()
            }

            override fun onPlayerError(error: PlaybackException) {
                Toast.makeText(
                    this@PlayerActivity,
                    "Wiedergabefehler: ${error.errorCodeName}. Tipp: In den Einstellungen „Automatisch“ als Download-Qualität wählen und neu herunterladen.",
                    Toast.LENGTH_LONG
                ).show()
            }
        })
        b.playerView.player = p
        player = p
    }

    private fun load(id: String?) {
        val e = id?.let { DownloadStore.get(it) }
        val video = e?.let { DownloadStore.resolve(it.videoFile) }
        if (e == null || video == null || !video.exists()) {
            Toast.makeText(this, "Datei nicht gefunden.", Toast.LENGTH_LONG).show()
            finish(); return
        }
        entry = e
        b.titleText.text = e.seriesName?.let { "$it – ${e.displayTitle}" } ?: e.displayTitle
        val subs = e.subtitles.mapNotNull { s ->
            val f = DownloadStore.resolve(s.file) ?: return@mapNotNull null
            if (!f.exists()) return@mapNotNull null
            MediaItem.SubtitleConfiguration.Builder(Uri.fromFile(f))
                .setMimeType(MimeTypes.APPLICATION_SUBRIP)
                .setLanguage(s.language)
                .setLabel(s.title)
                .build()
        }
        val item = MediaItem.Builder().setUri(Uri.fromFile(video)).setMediaId(e.itemId).setSubtitleConfigurations(subs).build()
        val p = player ?: return
        p.setMediaItem(item)
        val resumable = !e.played && e.positionMs > 30_000 && (e.runtimeMs == 0L || e.positionMs < e.runtimeMs * 0.95)
        if (resumable) {
            p.seekTo(e.positionMs)
            Toast.makeText(this, "Fortgesetzt bei ${fmt(e.positionMs)}", Toast.LENGTH_SHORT).show()
        }
        p.prepare()
        p.playWhenReady = true
    }

    private fun fmt(ms: Long): String {
        val s = ms / 1000
        return if (s >= 3600) String.format(Locale.ROOT, "%d:%02d:%02d", s / 3600, s / 60 % 60, s % 60)
        else String.format(Locale.ROOT, "%d:%02d", s / 60, s % 60)
    }

    private fun updateSkipButton() {
        val p = player ?: return
        val e = entry ?: return
        val pos = p.currentPosition
        val seg = e.segments.firstOrNull { pos >= it.startMs && pos < it.endMs - 1000 }
        activeSegment = seg
        val inPip = isInPictureInPictureMode
        if (seg == null || inPip) {
            b.skipButton.visibility = View.GONE
        } else {
            b.skipButton.text = when (seg.type) {
                "Intro" -> "Intro überspringen"
                "Outro" -> "Abspann überspringen"
                "Recap" -> "Rückblick überspringen"
                "Preview" -> "Vorschau überspringen"
                else -> "Überspringen"
            }
            b.skipButton.visibility = View.VISIBLE
        }
    }

    private fun saveProgress(ended: Boolean) {
        val p = player ?: return
        val e = entry ?: return
        val dur = if (p.duration > 0) p.duration else e.runtimeMs
        val pos = p.currentPosition
        val played = ended || (dur > 0 && pos > dur * 0.9)
        if (!played && pos < 5_000 && e.positionMs == 0L) return
        DownloadStore.update(e.itemId) {
            it.positionMs = if (played) 0 else pos
            if (played) it.played = true
            it.needsSync = true
        }
    }

    private fun nextEpisode(e: DownloadEntry): DownloadEntry? {
        if (e.type != "Episode" || e.seriesId == null) return null
        return DownloadStore.all()
            .filter { it.seriesId == e.seriesId && it.status == Status.DONE && it.itemId != e.itemId }
            .sortedWith(compareBy({ it.seasonNumber ?: 0 }, { it.episodeNumber ?: 0 }))
            .firstOrNull {
                val s = it.seasonNumber ?: 0; val n = it.episodeNumber ?: 0
                val cs = e.seasonNumber ?: 0; val cn = e.episodeNumber ?: 0
                s > cs || (s == cs && n > cn)
            }
    }

    private fun onEnded() {
        saveProgress(true)
        val e = entry ?: return
        val next = nextEpisode(e)
        if (next != null) {
            Toast.makeText(this, "Nächste Folge: ${next.displayTitle}", Toast.LENGTH_SHORT).show()
            DownloadStore.update(next.itemId) { if (it.played) { it.positionMs = 0 } }
            load(next.itemId)
        } else {
            finish()
        }
    }

    override fun onStart() {
        super.onStart()
        handler.post(ticker)
    }

    override fun onStop() {
        handler.removeCallbacks(ticker)
        saveProgress(false)
        if (!isInPictureInPictureMode) player?.pause()
        App.instance.appScope.launch { SyncManager.syncPending() }
        super.onStop()
    }

    override fun onDestroy() {
        player?.release()
        player = null
        super.onDestroy()
    }

    override fun onUserLeaveHint() {
        super.onUserLeaveHint()
        val p = player ?: return
        if (!p.isPlaying) return
        val vs = p.videoSize
        val ratio = if (vs.width > 0 && vs.height > 0) Rational(vs.width, vs.height) else Rational(16, 9)
        val clamped = when {
            ratio.toFloat() > 2.39f -> Rational(239, 100)
            ratio.toFloat() < 0.42f -> Rational(42, 100)
            else -> ratio
        }
        runCatching { enterPictureInPictureMode(PictureInPictureParams.Builder().setAspectRatio(clamped).build()) }
    }

    override fun onPictureInPictureModeChanged(isInPip: Boolean, newConfig: Configuration) {
        super.onPictureInPictureModeChanged(isInPip, newConfig)
        b.playerView.useController = !isInPip
        if (isInPip) { b.topBar.visibility = View.GONE; b.skipButton.visibility = View.GONE }
    }

    companion object {
        const val EXTRA_ID = "item_id"
    }
}
