package ir.nava.music

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Intent
import android.graphics.BitmapFactory
import android.media.AudioAttributes
import android.media.MediaMetadata
import android.media.MediaPlayer
import android.media.session.MediaSession
import android.media.session.PlaybackState
import android.net.Uri
import android.os.IBinder
import android.os.PowerManager
import kotlin.random.Random
import org.json.JSONObject

class PlayerService : Service() {
    companion object {
        var queue: List<Track> = emptyList()
        var index: Int = -1
        var playing = false
        var shuffle = false
        var repeatOne = false
        var listener: (() -> Unit)? = null
        var signals: Signals? = null
        private var instance: PlayerService? = null
        val current: Track? get() = queue.getOrNull(index)
        fun removeLocal(uri: String) {
            val previous = current
            queue = queue.filterNot { !it.isPreview && it.uri == uri }
            index = queue.indexOfFirst { it.key == previous?.key }
            if (previous != null && index < 0) {
                playing = false
                instance?.apply {
                    player?.release()
                    player = null
                    stopForeground(STOP_FOREGROUND_REMOVE)
                    stopSelf()
                }
                listener?.invoke()
            }
        }
        fun positionMs(): Int = try { instance?.player?.currentPosition ?: 0 } catch (e: Exception) { 0 }
        fun durationMs(): Int = try { instance?.player?.duration ?: 0 } catch (e: Exception) { 0 }
        fun seekTo(ms: Int) { try { instance?.player?.seekTo(ms) } catch (e: Exception) {} }
    }

    private var player: MediaPlayer? = null
    private var session: MediaSession? = null
    private var startedAt = 0L
    private val failedKeys = mutableSetOf<String>()
    private var consecutiveFailures = 0
    private var lastKey: String? = null
    private var lastEndAt = 0L

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate(); instance = this
        Telemetry.init(this)
        if (signals == null) signals = Signals(this)
        val nm = getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(NotificationChannel("play", "پخش نوا", NotificationManager.IMPORTANCE_LOW))
        session = MediaSession(this, "nava").apply {
            setCallback(object : MediaSession.Callback() {
                override fun onPlay() = resume()
                override fun onPause() = pause()
                override fun onSkipToNext() = next(auto = false)
                override fun onSkipToPrevious() = prev()
                override fun onSeekTo(pos: Long) = seekTo(pos.toInt())
            })
            isActive = true
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            "play_at" -> { index = intent.getIntExtra("i", 0); playCurrent() }
            "toggle" -> if (playing) pause() else resume()
            "next" -> next(auto = false)
            "prev" -> prev()
            "previous_track" -> prev(true)
            "stop" -> { pause(); stopForeground(STOP_FOREGROUND_REMOVE); stopSelf() }
        }
        return START_STICKY
    }

    private fun recordStay(completed: Boolean) {
        val t = current ?: return; val sig = signals ?: return
        val dur = durationMs(); if (dur <= 0) return
        val ratio = positionMs().toDouble() / dur
        val signal = when {
            completed || ratio > 0.85 -> { sig.bump(t.key, "complete"); sig.bump(t.key, "stayed"); "complete" }
            ratio > 0.5 -> { sig.bump(t.key, "stayed", 0.6); "stayed" }
            ratio < 0.25 && System.currentTimeMillis() - startedAt > 3000 -> { sig.bump(t.key, "skip"); "skip" }
            else -> null
        }
        if (signal != null) Telemetry.log("signal", Telemetry.track(t)
            .put("signal", signal).put("ratio", Math.round(ratio * 100) / 100.0))
    }

    private fun playCurrent() {
        val t = current ?: return
        // validate preview URL before touching MediaPlayer (error -38 loop guard)
        if (t.isPreview && (t.uri.isBlank() || !t.uri.startsWith("http"))) {
            if (failedKeys.add(t.key)) Telemetry.log("preview_result", Telemetry.track(t)
                .put("ok", false).put("errorCategory", "bad_preview_url"))
            if (++consecutiveFailures < 3 && queue.size > 1) { index = (index + 1) % queue.size; playCurrent() }
            else { playing = false; update() }
            return
        }
        val sig = signals
        // ریپیت: همان آهنگ دوباره یا برگشت سریع به آن = علاقه قوی
        if (sig != null) {
            if (lastKey == t.key && System.currentTimeMillis() - lastEndAt < 10 * 60_000) {
                sig.bump(t.key, "repeat")
                Telemetry.log("signal", Telemetry.track(t).put("signal", "repeat"))
            }
            sig.bump(t.key, "plays")
        }
        lastKey = t.key
        try {
            player?.release()
            player = MediaPlayer().apply {
                setAudioAttributes(AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA)
                    .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC).build())
                setWakeMode(applicationContext, PowerManager.PARTIAL_WAKE_LOCK)
                setDataSource(applicationContext, Uri.parse(t.uri))
                setOnPreparedListener {
                    consecutiveFailures = 0
                    it.start(); playing = true; startedAt = System.currentTimeMillis(); update()
                    Telemetry.log("play_start", Telemetry.track(t))
                    if (t.isPreview) Telemetry.log("preview_result", Telemetry.track(t).put("ok", true))
                }
                setOnCompletionListener {
                    recordStay(completed = true); lastEndAt = System.currentTimeMillis()
                    if (repeatOne) { signals?.bump(t.key, "repeat"); playCurrent() } else next(auto = true)
                }
                setOnErrorListener { mp, what, extra ->
                    // dedupe: log each failed track once, release errored player,
                    // auto-skip failed preview once, cap consecutive failures
                    val first = failedKeys.add(t.key)
                    if (first) {
                        Telemetry.log("error", Telemetry.track(t).put("where", "player")
                            .put("what", what).put("extra", extra))
                        if (t.isPreview) Telemetry.log("preview_result", Telemetry.track(t)
                            .put("ok", false).put("what", what))
                        Telemetry.flush()
                    }
                    try { mp.release() } catch (e: Exception) {}
                    if (player === mp) player = null
                    playing = false; update()
                    if (t.isPreview && ++consecutiveFailures < 3 && queue.size > 1) {
                        index = (index + 1) % queue.size
                        playCurrent()
                    }
                    true
                }
                prepareAsync()
            }
        } catch (e: Exception) {
            playing = false
            Telemetry.log("error", Telemetry.track(t).put("where", "play_current")
                .put("error", e.javaClass.simpleName).put("message", (e.message ?: "").take(200)))
        }
        startForeground(1, buildNotification())
        update()
    }

    private fun resume() {
        if (player == null) {
            if (index < 0 && queue.isNotEmpty()) index = 0
            // never restart an errored/failed preview in a loop
            if (current?.key in failedKeys && queue.size > 1) index = (index + 1) % queue.size
            consecutiveFailures = 0
            playCurrent(); return
        }
        try { player?.start(); playing = true } catch (e: Exception) {
            try { player?.release() } catch (_: Exception) {}
            player = null; playing = false
        }
        startForeground(1, buildNotification()); update()
    }

    private fun pause() {
        try { player?.pause() } catch (e: Exception) {}
        playing = false; lastEndAt = System.currentTimeMillis()
        getSystemService(NotificationManager::class.java).notify(1, buildNotification())
        update()
    }

    private fun next(auto: Boolean) {
        if (queue.isEmpty()) return
        if (!auto) recordStay(completed = false)
        lastEndAt = System.currentTimeMillis()
        index = if (shuffle && queue.size > 1) {
            var n = index; while (n == index) n = Random.nextInt(queue.size); n
        } else (index + 1) % queue.size
        playCurrent()
    }

    private fun prev(force: Boolean = false) {
        if (queue.isEmpty()) return
        if (!force && positionMs() > 4000) { seekTo(0); return }
        recordStay(completed = false)
        index = (index - 1 + queue.size) % queue.size
        playCurrent()
    }

    private fun update() {
        val t = current
        session?.setMetadata(MediaMetadata.Builder()
            .putString(MediaMetadata.METADATA_KEY_TITLE, t?.title ?: "نوا")
            .putString(MediaMetadata.METADATA_KEY_ARTIST, t?.artist ?: "")
            .putLong(MediaMetadata.METADATA_KEY_DURATION, durationMs().toLong()).build())
        session?.setPlaybackState(PlaybackState.Builder()
            .setState(if (playing) PlaybackState.STATE_PLAYING else PlaybackState.STATE_PAUSED,
                positionMs().toLong(), 1f)
            .setActions(PlaybackState.ACTION_PLAY or PlaybackState.ACTION_PAUSE or
                PlaybackState.ACTION_SKIP_TO_NEXT or PlaybackState.ACTION_SKIP_TO_PREVIOUS or
                PlaybackState.ACTION_SEEK_TO).build())
        listener?.invoke()
    }

    private fun actionIntent(action: String, code: Int): PendingIntent =
        PendingIntent.getService(this, code,
            Intent(this, PlayerService::class.java).setAction(action),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)

    private fun buildNotification(): Notification {
        val t = current
        val open = PendingIntent.getActivity(this, 0, Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        val b = Notification.Builder(this, "play")
            .setSmallIcon(android.R.drawable.ic_media_play)
            .setContentTitle(t?.title ?: "نوا")
            .setContentText(t?.artist ?: "")
            .setContentIntent(open)
            .setVisibility(Notification.VISIBILITY_PUBLIC)
            .addAction(android.R.drawable.ic_media_previous, "قبلی", actionIntent("prev", 1))
            .addAction(if (playing) android.R.drawable.ic_media_pause else android.R.drawable.ic_media_play,
                if (playing) "توقف" else "پخش", actionIntent("toggle", 2))
            .addAction(android.R.drawable.ic_media_next, "بعدی", actionIntent("next", 3))
            .setStyle(Notification.MediaStyle().setMediaSession(session?.sessionToken)
                .setShowActionsInCompactView(0, 1, 2))
        try {
            if (t != null && !t.isPreview && t.albumId > 0) {
                val uri = Uri.parse("content://media/external/audio/albumart/${t.albumId}")
                contentResolver.openInputStream(uri)?.use {
                    b.setLargeIcon(BitmapFactory.decodeStream(it))
                }
            }
        } catch (e: Exception) {}
        return b.build()
    }

    override fun onDestroy() {
        player?.release(); session?.release(); instance = null; super.onDestroy()
    }
}
