package ir.nava.music

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.bluetooth.BluetoothDevice
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.graphics.BitmapFactory
import android.media.AudioAttributes
import android.media.AudioDeviceCallback
import android.media.AudioDeviceInfo
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.media.MediaMetadata
import android.media.MediaPlayer
import android.media.session.MediaSession
import android.media.session.PlaybackState
import android.net.Uri
import android.os.IBinder
import android.os.PowerManager
import android.os.Handler
import android.os.Looper
import kotlin.random.Random
import org.json.JSONObject

class PlayerService : Service() {
    companion object {
        var queue: List<Track> = emptyList()
        var index: Int = -1
        var playing = false
        var loading = false
        var buffering = false
        var errorMessage: String? = null
        var errorKey: String? = null
        var shuffle = false
        var repeatOne = false
        @Volatile var onQueueEnd: (() -> Unit)? = null
        @Volatile var onNearEnd: (() -> Unit)? = null
        @Volatile var refillPending = false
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
        fun positionMs(): Int = try { if (loading || instance?.prepared != true) 0 else instance?.player?.currentPosition ?: 0 } catch (e: Exception) { 0 }
        fun durationMs(): Int = try { if (loading || instance?.prepared != true) 0 else (instance?.player?.duration ?: 0).coerceAtLeast(0) } catch (e: Exception) { 0 }
        fun seekTo(ms: Int) { try { if (!loading && instance?.prepared == true) instance?.player?.seekTo(ms) } catch (e: Exception) {} }
    }

    private var player: MediaPlayer? = null
    private var session: MediaSession? = null
    private var startedAt = 0L
    private val failedKeys = mutableSetOf<String>()
    private var consecutiveFailures = 0
    private var lastKey: String? = null
    private var lastEndAt = 0L
    private var generation = 0
    private var lastPlayAt = 0L
    private var lastToggleAt = 0L
    @Volatile var prepared = false
    private var lastSkipAt = 0L
    private val retriedKeys = mutableSetOf<String>()
    private val mainHandler = Handler(Looper.getMainLooper())
    private var notifArtId = -1L
    private var notifArt: android.graphics.Bitmap? = null
    // headphone safety: disconnect/focus-loss pauses instantly and never
    // auto-resumes on reconnect; only an explicit play press resumes
    private var wantPlay = false
    private var pausedByDisconnect = false
    private var audioManager: AudioManager? = null
    private var focusRequest: AudioFocusRequest? = null
    private val focusListener = AudioManager.OnAudioFocusChangeListener { change ->
        when (change) {
            AudioManager.AUDIOFOCUS_LOSS,
            AudioManager.AUDIOFOCUS_LOSS_TRANSIENT ->
                pauseForDisconnect("audio_focus_loss")
            AudioManager.AUDIOFOCUS_LOSS_TRANSIENT_CAN_DUCK ->
                try { player?.setVolume(0.2f, 0.2f) } catch (e: Exception) {}
            AudioManager.AUDIOFOCUS_GAIN ->
                // restore volume only; NEVER auto-resume after a disconnect
                try { player?.setVolume(1f, 1f) } catch (e: Exception) {}
        }
    }
    private val noisyReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            when (intent.action) {
                AudioManager.ACTION_AUDIO_BECOMING_NOISY ->
                    pauseForDisconnect("becoming_noisy")
                BluetoothDevice.ACTION_ACL_DISCONNECTED ->
                    pauseForDisconnect("bluetooth_disconnected")
                Intent.ACTION_HEADSET_PLUG ->
                    if (intent.getIntExtra("state", 1) == 0)
                        pauseForDisconnect("wired_unplugged")
            }
        }
    }
    private val deviceCallback = object : AudioDeviceCallback() {
        override fun onAudioDevicesRemoved(removed: Array<out AudioDeviceInfo>) {
            val sinkGone = removed.any { d ->
                d.isSink && d.type in intArrayOf(
                    AudioDeviceInfo.TYPE_WIRED_HEADSET,
                    AudioDeviceInfo.TYPE_WIRED_HEADPHONES,
                    AudioDeviceInfo.TYPE_BLUETOOTH_A2DP,
                    AudioDeviceInfo.TYPE_BLUETOOTH_SCO,
                    AudioDeviceInfo.TYPE_USB_HEADSET,
                    AudioDeviceInfo.TYPE_BLE_HEADSET,
                    AudioDeviceInfo.TYPE_HEARING_AID)
            }
            if (sinkGone) pauseForDisconnect("audio_device_removed")
        }
    }
    private fun requestFocus() {
        val am = audioManager ?: return
        val req = focusRequest ?: AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN)
            .setAudioAttributes(AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_MEDIA)
                .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC).build())
            .setOnAudioFocusChangeListener(focusListener)
            .setWillPauseWhenDucked(false)
            .build().also { focusRequest = it }
        runCatching { am.requestAudioFocus(req) }
    }
    private fun pauseForDisconnect(reason: String) {
        if (reason != "audio_focus_loss" &&
            !getSharedPreferences("nava_profile", MODE_PRIVATE).getBoolean("headphonePause", true)) return
        if (!playing && !loading) return
        pausedByDisconnect = true
        wantPlay = false
        Telemetry.log("auto_pause", JSONObject().put("reason", reason))
        Telemetry.flush()
        pause()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate(); instance = this
        audioManager = getSystemService(AudioManager::class.java)
        registerReceiver(noisyReceiver, IntentFilter().apply {
            addAction(AudioManager.ACTION_AUDIO_BECOMING_NOISY)
            addAction(BluetoothDevice.ACTION_ACL_DISCONNECTED)
            addAction(Intent.ACTION_HEADSET_PLUG)
        })
        runCatching { audioManager?.registerAudioDeviceCallback(deviceCallback, null) }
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
            "play_at" -> {
                val now = System.currentTimeMillis(); val target = intent.getIntExtra("i", 0)
                if (now - lastPlayAt < 350 && target == index && (playing || loading)) return START_STICKY
                lastPlayAt = now; index = target; playCurrent()
            }
            "toggle" -> {
                val now = System.currentTimeMillis()
                if (now - lastToggleAt < 300) return START_STICKY
                lastToggleAt = now
                if (playing) pause() else if (!loading) resume()
            }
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

    private fun maybePrefetch() {
        // Endless explore: start refilling while <=5 tracks remain so the
        // queue never reaches a dead end in the first place.
        if (!shuffle && queue.any { it.isPreview } && queue.size - 1 - index <= 5)
            onNearEnd?.invoke()
    }
    private fun playCurrent() {
        val t = current ?: return
        maybePrefetch()
        wantPlay = true; pausedByDisconnect = false
        requestFocus()
        val gen = ++generation
        errorMessage = null; errorKey = null; loading = true; buffering = false; prepared = false
        // validate preview URL before touching MediaPlayer (error -38 loop guard)
        if (t.isPreview && (t.uri.isBlank() || !t.uri.startsWith("http"))) {
            if (failedKeys.add(t.key)) Telemetry.log("preview_result", Telemetry.track(t)
                .put("ok", false).put("errorCategory", "bad_preview_url"))
            playing = false; loading = false
            errorKey = t.key; errorMessage = "پیش‌نمایش این آهنگ پخش نشد"
            update()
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
            if (t.isPreview) sig.markExploreSeen(listOf(t))
        }
        lastKey = t.key
        try {
            player?.apply {
                setOnPreparedListener(null); setOnCompletionListener(null); setOnErrorListener(null)
                try { reset() } catch (e: Exception) {}
                release()
            }
            player = MediaPlayer().apply {
                setAudioAttributes(AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA)
                    .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC).build())
                setWakeMode(applicationContext, PowerManager.PARTIAL_WAKE_LOCK)
                setDataSource(applicationContext, Uri.parse(t.uri))
                setOnPreparedListener {
                    if (gen != generation) { try { it.release() } catch (e: Exception) {}; return@setOnPreparedListener }
                    loading = false; buffering = false; consecutiveFailures = 0; prepared = true; retriedKeys.remove(t.key)
                    if (!wantPlay) { playing = false; update(); return@setOnPreparedListener }
                    it.start(); playing = true; startedAt = System.currentTimeMillis(); update()
                    Telemetry.log("play_start", Telemetry.track(t))
                    if (t.isPreview) Telemetry.log("preview_result", Telemetry.track(t).put("ok", true))
                }
                setOnInfoListener { _, what, _ ->
                    if (gen == generation) {
                        when (what) {
                            MediaPlayer.MEDIA_INFO_BUFFERING_START -> { buffering = true; update() }
                            MediaPlayer.MEDIA_INFO_BUFFERING_END -> { buffering = false; update() }
                        }
                    }
                    true
                }
                setOnCompletionListener {
                    if (gen != generation) return@setOnCompletionListener
                    loading = false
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
                    if (gen != generation) return@setOnErrorListener true
                    prepared = false
                    // local -38: file often just downloaded / MediaStore not
                    // settled yet. Retry SAME track once after a beat instead
                    // of erroring out (Hunt / First Class in logs).
                    if (!t.isPreview && retriedKeys.add(t.key)) {
                        try { mp.release() } catch (e: Exception) {}
                        if (player === mp) player = null
                        loading = true; playing = false; update()
                        mainHandler.postDelayed({
                            if (gen == generation && current?.key == t.key && wantPlay) playCurrent()
                        }, 900)
                        return@setOnErrorListener true
                    }
                    try { mp.release() } catch (e: Exception) {}
                    if (player === mp) player = null
                    // NEVER auto-advance on preview error: stay on this track,
                    // show error, wait for user. (was: skip chain + lag)
                    playing = false; loading = false; buffering = false
                    errorKey = t.key
                    errorMessage = if (t.isPreview) "پیش‌نمایش این آهنگ پخش نشد؛ بعدی را خودت بزن" else "این آهنگ پخش نشد"
                    update()
                    true
                }
                prepareAsync()
            }
        } catch (e: Exception) {
            playing = false; loading = false
            errorKey = t.key; errorMessage = "این آهنگ پخش نشد"
            Telemetry.log("error", Telemetry.track(t).put("where", "play_current")
                .put("error", e.javaClass.simpleName).put("message", (e.message ?: "").take(200)))
        }
        startForeground(1, buildNotification())
        update()
    }

    private fun resume() {
        // explicit user/headset play press: the only way back after an
        // auto-pause; reconnecting headphones alone never resumes
        wantPlay = true; pausedByDisconnect = false
        requestFocus()
        if (player == null) {
            if (index < 0 && queue.isNotEmpty()) index = 0
            // user explicitly pressed play: retry SAME track once, never skip chain
            current?.key?.let { failedKeys.remove(it) }
            consecutiveFailures = 0
            playCurrent(); return
        }
        if (!prepared) { update(); return } // start() before prepare = -38/invalid state
        try { player?.start(); playing = true } catch (e: Exception) {
            try { player?.release() } catch (_: Exception) {}
            player = null; playing = false
        }
        startForeground(1, buildNotification()); update()
    }

    private fun pause() {
        wantPlay = false
        // pause() before prepare throws invalid-state; wantPlay=false is
        // enough, prepared listener will not start it
        if (prepared) try { player?.pause() } catch (e: Exception) {}
        playing = false; loading = false; buffering = false; lastEndAt = System.currentTimeMillis()
        getSystemService(NotificationManager::class.java).notify(1, buildNotification())
        update()
    }

    private fun next(auto: Boolean) {
        if (queue.isEmpty()) return
        val nowSkip = System.currentTimeMillis()
        if (!auto && nowSkip - lastSkipAt < 280) return
        lastSkipAt = nowSkip
        if (!auto) recordStay(completed = false)
        lastEndAt = System.currentTimeMillis()
        // Explore/preview queue never wraps to the same list: at the end
        // ask for a fresh refill instead of repeating from the top.
        if (!shuffle && index >= queue.size - 1 && queue.any { it.isPreview }) {
            // Next at the very end: show loading and ask for a refill;
            // MainActivity advances to the first fresh track when it lands.
            playing = false; loading = true; buffering = true; refillPending = true
            errorMessage = null; errorKey = null; update()
            Telemetry.log("explore_refill", JSONObject().put("reason", "next_at_end")
                .put("remaining", 0).put("queueSize", queue.size))
            Telemetry.flush()
            onQueueEnd?.invoke(); return
        }
        index = if (shuffle && queue.size > 1) {
            var n = index; while (n == index) n = Random.nextInt(queue.size); n
        } else (index + 1) % queue.size
        playCurrent()
    }

    private fun prev(force: Boolean = false) {
        if (queue.isEmpty()) return
        val nowSkip = System.currentTimeMillis()
        if (nowSkip - lastSkipAt < 280) return
        lastSkipAt = nowSkip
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
                if (notifArtId != t.albumId) {
                    notifArtId = t.albumId
                    val uri = Uri.parse("content://media/external/audio/albumart/${t.albumId}")
                    notifArt = contentResolver.openInputStream(uri)?.use { input ->
                        val bytes = input.readBytes()
                        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
                        var sample = 1
                        while (bounds.outWidth / (sample * 2) >= 160) sample *= 2
                        BitmapFactory.decodeByteArray(bytes, 0, bytes.size,
                            BitmapFactory.Options().apply { inSampleSize = sample })
                    }
                }
                notifArt?.let { b.setLargeIcon(it) }
            }
        } catch (e: Exception) {}
        return b.build()
    }

    override fun onDestroy() {
        runCatching { unregisterReceiver(noisyReceiver) }
        runCatching { audioManager?.unregisterAudioDeviceCallback(deviceCallback) }
        focusRequest?.let { runCatching { audioManager?.abandonAudioFocusRequest(it) } }
        player?.release(); session?.release(); instance = null; super.onDestroy()
    }
}
