package ir.nava.music

import android.Manifest
import android.app.*
import android.content.*
import android.content.pm.PackageManager
import android.database.ContentObserver
import android.graphics.*
import android.graphics.drawable.*
import android.net.Uri
import android.os.*
import android.provider.MediaStore
import android.view.*
import android.widget.*
import java.net.URL
import org.json.JSONArray
import org.json.JSONObject
import java.util.concurrent.Executors
import kotlin.math.abs

class MainActivity : Activity() {
    private val bg = Color.rgb(15,16,22)
    private val panel = Color.rgb(34,35,46)
    private val accent = Color.rgb(255,154,117)
    private val muted = Color.rgb(179,179,196)
    private val io = Executors.newFixedThreadPool(4)
    private val handler = Handler(Looper.getMainLooper())
    private lateinit var signals: Signals
    private var tracks = emptyList<Track>()
    private var suggestions = emptyList<Suggestion>()
    private var tab = 0
    private var likedOnly = false
    private var filter = ""
    private lateinit var list: ListView
    private lateinit var tasteText: TextView
    private lateinit var classificationBox: LinearLayout
    private lateinit var classificationText: TextView
    private lateinit var classificationRetry: TextView
    private var retryingLookup = false
    private lateinit var heading: TextView
    private lateinit var filters: LinearLayout
    private lateinit var filtersBar: HorizontalScrollView
    private var lastFingerprint = ""
    private var lastKnownCount = -1
    private var retriedMissed = false
    private var renderQueued = false
    private var stateTotals: Map<LookupState,Int> = emptyMap()
    private var stateTotalsFor: Map<String,LookupState>? = null
    private lateinit var exploreBox: LinearLayout
    private lateinit var gateBox: LinearLayout
    private lateinit var gateText: TextView
    private lateinit var drawer: FrameLayout
    private lateinit var drawerPanel: LinearLayout
    private lateinit var profileAvatar: ImageView
    private lateinit var profileName: TextView
    private lateinit var profileTaste: TextView
    private lateinit var profilePage: FrameLayout
    private lateinit var profilePhotoPreview: ImageView
    private lateinit var profileNameInput: EditText
    private var profilePhotoDraft = ""
    private lateinit var settingsPage: FrameLayout
    private var settingsRefresh: (() -> Unit)? = null
    private lateinit var logoWave: Glyph
    private var logoLoading = false
    private lateinit var pointsBadge: TextView
    private lateinit var pointsBadgeTouch: FrameLayout
    private lateinit var wheelPage: FrameLayout
    private lateinit var wheelView: WheelView
    private lateinit var wheelBalance: TextView
    private lateinit var wheelStatus: TextView
    private lateinit var spinButton: TextView
    private var wheelSpinning = false
    private val wheelTick = object : Runnable {
        override fun run() {
            if (::wheelPage.isInitialized && wheelPage.visibility == View.VISIBLE) {
                refreshWheel(); handler.postDelayed(this, 1000)
            }
        }
    }
    private lateinit var skeletonBox: LinearLayout
    private lateinit var skeletonWave: WaveformView
    private lateinit var skeletonText: TextView
    private val skeletonRows = mutableListOf<View>()
    private lateinit var playlistRow: LinearLayout
    private lateinit var artistShelf: LinearLayout
    private lateinit var artistRow: LinearLayout
    private var artistShelfSignature = ""
    private var artistDialog: Dialog? = null
    private var artistParentDialog: Dialog? = null
    private var artistReturnDialog: Dialog? = null
    private var artistReturnRefresh: (() -> Unit)? = null
    private var playerClosing = false
    private var npArtistSignature = ""
    private val artistPortraitWorker = lazy { ArtistPortraitLoader(applicationContext) }
    private val artistPortraitLoader by artistPortraitWorker
    private val portraitCache = object : android.util.LruCache<String, Bitmap>(4 * 1024) {
        override fun sizeOf(key: String, value: Bitmap) = maxOf(1, value.byteCount / 1024)
    }
    private lateinit var searchOverlay: LinearLayout
    private lateinit var overlayInput: EditText
    private lateinit var overlayStatus: TextView
    private val searchAdapter = Songs()
    private var searchResults = emptyList<Track>()
    private var activePhase = ""
    private var phaseTerms = emptyList<String>()
    private var searchMode = false
    private var searchVersion = 0
    private var playlistSignature = ""
    private val searchDebounce = Runnable { doSearch(overlayInput.text.toString().trim()) }
    private data class Phase(val name: String, val desc: String, val genre: String,
        val mood: String, val seeds: List<String>, val color: Int)
    private lateinit var miniBar: LinearLayout
    private lateinit var miniArt: ImageView
    private lateinit var miniPlay: Glyph
    private lateinit var miniTitle: TextView
    private lateinit var miniArtist: TextView
    private lateinit var nowPlaying: LinearLayout
    private lateinit var npArt: ImageView
    private lateinit var npTitle: TextView
    private lateinit var npArtist: TextView
    private lateinit var npSeek: WaveformView
    private lateinit var elapsed: TextView
    private lateinit var remaining: TextView
    private lateinit var npPlay: Glyph
    private lateinit var npLike: Glyph
    private lateinit var npDislike: Glyph
    private lateinit var npBg: ImageView
    private lateinit var npBgNext: ImageView
    private lateinit var npShade: View
    private var npBgKey: String? = null
    private lateinit var npDownload: Glyph
    private lateinit var npShare: Glyph
    private val nav = mutableListOf<Pair<Glyph,TextView>>()
    private val adapter = Songs()
    private var scanning = false
    private var lastScanAt = 0L
    @Volatile private var coverLoads = 0
    @Volatile private var coverMs = 0L
    @Volatile private var coverMissing = 0
    private var fetching = false
    private var rescan = false
    private var observing = false
    private var seeking = false
    private val catalog by lazy { GenreSearch(applicationContext) }
    private var originals = emptyList<Track>()
    @Volatile private var visible = false
    private val step = Runnable { searchNext() }

    private var lookupFilter: LookupState? = null
    private var states = emptyMap<String,LookupState>()
    private fun updateStates() {
        states = originals.associate { it.key to catalog.state(it,if (it.key in activeKeys) it.key else null) }
    }
    private fun chooseStatus() {
        val categories = LookupState.values().toList()
        val totals = states.values.groupingBy { it }.eachCount()
        val choices = listOf("همهٔ وضعیت‌ها  ·  ${tracks.size}") + categories.map { "${it.label}  ·  ${totals[it] ?: 0}" }
        AlertDialog.Builder(this).setTitle("وضعیت دریافت اطلاعات")
            .setSingleChoiceItems(choices.toTypedArray(),categories.indexOf(lookupFilter)+1) { dialog,index ->
                lookupFilter = categories.getOrNull(index-1)
                filter = ""; likedOnly = false; tab = 0
                dialog.dismiss()
                refreshSettings()
                closeSettings()
                render(true)
                lookupFilter?.let { toast("فیلتر وضعیت: " + it.label) }
            }.setNegativeButton("بستن",null).show()
    }
    private fun chooseDuration() {
        val values = listOf(0,20,30,60,90,120)
        val labels = values.map { if(it == 0) "بدون محدودیت" else "بیشتر از $it ثانیه" }
        AlertDialog.Builder(this).setTitle("مدت آهنگ برای جست‌وجوی آنلاین")
            .setSingleChoiceItems(labels.toTypedArray(),values.indexOf(catalog.minSeconds)) { d,index ->
                catalog.minSeconds = values[index]
                rebuildBatches()
                d.dismiss()
                updateStates(); render(true); searchNext(); refreshSettings()
            }.setNegativeButton("بستن",null).show()
    }
    private fun removeLocal(items: List<Suggestion>): List<Suggestion> {
        if (items.isEmpty()) return items
        val known = KnownSongs(originals + tracks)
        return items.filterNot { known.contains(it.track) }
    }
    private fun onlineOptions() {
        val dialog = Dialog(this)
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE)
        val body = row(true).apply {
            layoutDirection = View.LAYOUT_DIRECTION_RTL
            background = box(panel,24)
            setPadding(dp(20),dp(20),dp(20),dp(16))
        }
        body.put(label("منابع تشخیص سبک",19,Color.WHITE,true),-1)
        body.space(8)
        body.put(label("برای شناخت سبک، فقط نام پاک‌شدهٔ آهنگ و هنرمند جست‌وجو می‌شود؛ فایل صوتی و مسیر آن ارسال نمی‌شود. سبک هنرمند ممکن است تخمینی باشد.",13,muted).apply {
            maxLines = 6; ellipsize = null
        },-1)
        body.space(12)
        val choices = listOf(
            CatalogMode.APPLE to "جست‌وجوی اطلاعات با iTunes؛ حالت خودکار نصب جدید",
            CatalogMode.COMBINED to "iTunes و بررسی تکمیلی عنوان در فهرست فارسی نوا",
            CatalogMode.OFF to "فقط اطلاعات ذخیره‌شده و بررسی روی گوشی"
        )
        choices.forEach { (mode, details) ->
            val selected = catalog.mode == mode
            val item = row(true).apply {
                background = box(if (selected) Color.argb(50,255,154,117) else bg,15)
                setPadding(dp(13),dp(11),dp(13),dp(11))
                setOnClickListener {
                    catalog.setMode(mode)
                    handler.removeCallbacks(step)
                    rebuildBatches()
                    updateStates()
                    dialog.dismiss()
                    searchNext()
                    render()
                    refreshSettings()
                }
            }
            item.put(label(mode.title + if (selected) "  ✓" else "",15,if (selected) accent else Color.WHITE,true),-1)
            item.put(label(details,12,muted).apply { maxLines = 3; ellipsize = null },-1)
            body.put(item,-1); body.space(8)
        }
        body.put(label("بستن",14,accent,true).apply {
            gravity = Gravity.CENTER
            setPadding(0,dp(10),0,dp(10)); setOnClickListener { dialog.dismiss() }
        },-1)
        dialog.setContentView(body)
        dialog.window?.setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
        dialog.show()
        dialog.window?.setLayout((resources.displayMetrics.widthPixels - dp(40)).coerceAtMost(dp(420)),-2)
    }

    private fun retryClassification() {
        if (retryingLookup || !catalog.enabled || !hasAudio() || activeKeys.isNotEmpty()) return
        retryingLookup = true
        status()
        val snapshot = originals
        lookupPool.execute {
            runCatching { catalog.retryErrors(snapshot) }
            handler.post {
                if (isDestroyed) return@post
                retryingLookup = false
                updateStates(); rebuildBatches(); searchNext(); render()
            }
        }
    }

    private val lookupPool = Executors.newFixedThreadPool(3)
    private val activeKeys = mutableSetOf<String>()
    private val activeArtists = mutableSetOf<String>()
    private var batches = emptyList<List<Track>>()
    private fun rebuildBatches() {
        batches = originals.filter { catalog.pending(it) && catalog.batchDue(it.artist) }
            .groupBy { it.artist }.values.filter { it.size >= 3 }.sortedByDescending { it.size }
    }
    private fun searchNext() {
        handler.removeCallbacks(step)
        if (!visible || retryingLookup || !catalog.enabled || !hasAudio()) return
        val current = PlayerService.current?.key
        fun available(t: Track) = t.key !in activeKeys && t.artist !in activeArtists && catalog.pending(t)
        while (activeArtists.size < 3) {
            val playing = originals.firstOrNull { it.key == current && available(it) }
            val group = if (playing == null) batches.firstOrNull {
                it.first().artist !in activeArtists && catalog.batchDue(it.first().artist) && it.any(::available)
            } else null
            val first = playing ?: group?.firstOrNull(::available) ?: originals.firstOrNull(::available) ?: break
            val jobs = group?.filter(::available) ?: listOf(first)
            activeArtists.add(first.artist)
            activeKeys.addAll(jobs.map { it.key })
            lookupPool.execute {
                try {
                    if (visible && catalog.enabled && catalog.pending(first)) {
                        if (group != null) catalog.batch(jobs) else catalog.lookup(first)
                    }
                } finally {
                    handler.post {
                        if (!isDestroyed) {
                            activeArtists.remove(first.artist)
                            activeKeys.removeAll(jobs.map { it.key }.toSet())
                            val changes = jobs.associateBy { it.key }
                            var changed = false
                            val revised = tracks.mapIndexed { i, previous ->
                                val raw = changes[previous.key]
                                if (raw != null && originals.getOrNull(i) == raw) {
                                    val updated = catalog.cached(raw)
                                    if (updated != previous) changed = true
                                    updated
                                } else previous
                            }
                            if (changed) {
                                tracks = revised
                                suggestions = removeLocal(suggestions)
                                if (PlayerService.current?.key in changes.keys) refreshPlayerUi()
                            }
                            // only the finished jobs' states changed: no
                            // full 1700-track recompute + render per lookup
                            if (jobs.isNotEmpty()) {
                                val m = states.toMutableMap()
                                jobs.forEach { m[it.key] = catalog.state(it, null) }
                                states = m
                            }
                            searchNext()
                            if (changed || lookupFilter != null) queueRender()
                            else { status(); adapter.notifyDataSetChanged() }
                        }
                    }
                }
            }
        }
        if (activeArtists.isEmpty()) {
            // full round done: no-result/unknown tracks get another try
            // (fresh known metadata may match now), once per scan
            if (!retriedMissed && !retryingLookup && catalog.enabled && originals.isNotEmpty() &&
                states.values.any { it == LookupState.MISS }) {
                retriedMissed = true
                retryingLookup = true
                val snapshot = originals
                lookupPool.execute {
                    val n = runCatching { catalog.retryMissed(snapshot) }.getOrDefault(0)
                    if (n > 0) {
                        Telemetry.log("unknown_retry", JSONObject().put("count", n))
                        Telemetry.flush()
                    }
                    handler.post {
                        if (!isDestroyed) {
                            retryingLookup = false
                            updateStates()
                            rebuildBatches()
                            searchNext()
                            status()
                        }
                    }
                }
            }
            handler.postDelayed(step,60000)
        }
        else {
            // states for active jobs only; full 1784-track recompute on
            // main was a main_block source
            val m = states.toMutableMap()
            activeKeys.forEach { k -> originals.firstOrNull { it.key == k }
                ?.let { m[k] = catalog.state(it, k) } }
            states = m
            if (tab == 0) {
                if (lookupFilter == null) adapter.notifyDataSetChanged() else render()
            }
        }
        status()
    }

    private val update = Runnable { scan() }
    // Tracks whose download was started here; on completion they become full taste.
    private fun pendingDownload(t: Track) {
        val prefs = getSharedPreferences("nava_pending_dl", MODE_PRIVATE)
        val arr = try { JSONArray(prefs.getString("q", "[]")) } catch (e: Exception) { JSONArray() }
        arr.put(JSONObject().put("title", t.title).put("artist", t.artist)
            .put("genre", t.tags.genre).put("moods", JSONArray(t.tags.moods))
            .put("styles", JSONArray(t.tags.styles)).put("key", t.key)
            .put("at", System.currentTimeMillis()))
        while (arr.length() > 20) arr.remove(0)
        prefs.edit().putString("q", arr.toString()).apply()
    }
    private fun completePendingDownload() {
        val prefs = getSharedPreferences("nava_pending_dl", MODE_PRIVATE)
        val arr = try { JSONArray(prefs.getString("q", "[]")) } catch (e: Exception) { JSONArray() }
        if (arr.length() == 0) return
        // process the most recent pending entry; drop stale ones, never lose taste
        var o: org.json.JSONObject? = null
        for (i in arr.length() - 1 downTo 0) {
            val cand = arr.optJSONObject(i) ?: continue
            if (System.currentTimeMillis() - cand.optLong("at", 0L) <= 24 * 3600_000L) { o = cand; break }
        }
        prefs.edit().putString("q", "[]").apply()
        if (o == null) return
        fun list(k: String): List<String> {
            val a = o.optJSONArray(k) ?: return emptyList()
            return (0 until a.length()).map { a.optString(it) }
        }
        // Downloaded = full taste: strongest signal into the profile.
        val t = Track(0, o.optString("title"), o.optString("artist"), "", 0, 0, 0, 0, "", true)
        signals.recordDownload(t)
        Telemetry.log("taste_download", JSONObject()
            .put("genre", o.optString("genre")).put("moods", JSONArray(list("moods")))
            .put("styles", JSONArray(list("styles")))
            .put("artist", ArtistNames.primary(o.optString("artist")))
            .put("weight", "strongest").put("downloadsTotal", signals.downloaded().size))
        Telemetry.log("taste_snapshot", Telemetry.profileWithSources(recentProfile(tracks, signals), tracks, signals))
        Telemetry.flush()
    }
    private fun showDownload(t: Track) {
        // Same user-authorized connected library lookup as Explore. The
        // provider preview URI is not used as a downloadable full track.
        if (Points.state?.balance == 0) {
            toast("سکه کافی برای دانلود نداری")
            return
        }
        pendingDownload(t); SongSearch.show(this, io, t)
    }
    private fun shareLocal(t: Track) {
        if (t.isPreview) return
        val uri = runCatching { Uri.parse(t.uri) }.getOrNull()
        if (uri == null || uri.scheme != "content") {
            toast("اشتراک‌گذاری این آهنگ ممکن نیست"); return
        }
        val mime = runCatching { contentResolver.getType(uri) }.getOrNull()
            ?.takeIf { it.startsWith("audio/") } ?: "audio/*"
        val label = listOf(t.artist, t.title)
            .filter { it.isNotBlank() && it != "نامشخص" }.joinToString(" - ")
            .ifBlank { "آهنگ" }
        val send = Intent(Intent.ACTION_SEND).apply {
            type = mime
            putExtra(Intent.EXTRA_STREAM, uri)
            putExtra(Intent.EXTRA_TITLE, label)
            putExtra(Intent.EXTRA_SUBJECT, label)
            putExtra(Intent.EXTRA_TEXT, label)
            clipData = ClipData.newUri(contentResolver, label, uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        try {
            startActivity(Intent.createChooser(send, "اشتراک‌گذاری آهنگ").apply {
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            })
        } catch (_: Exception) {
            toast("برنامه‌ای برای اشتراک‌گذاری پیدا نشد")
        }
    }
    private val downloads = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            val id = intent.getLongExtra(DownloadManager.EXTRA_DOWNLOAD_ID,-1L)
            if (id < 0) return
            ManagedTransferAccounting.reconcile(context)
            if (!hasAudio()) return
            val manager = getSystemService(DOWNLOAD_SERVICE) as DownloadManager
            io.execute {
                val path = runCatching {
                    manager.query(DownloadManager.Query().setFilterById(id))?.use { c ->
                        if (!c.moveToFirst()) return@use null
                        val status = c.getInt(c.getColumnIndexOrThrow(DownloadManager.COLUMN_STATUS))
                        val bytes = c.getLong(c.getColumnIndexOrThrow(DownloadManager.COLUMN_TOTAL_SIZE_BYTES))
                        val bucket = when {
                            bytes < 0 -> "unknown"; bytes < 1_000_000 -> "<1MB"
                            bytes < 5_000_000 -> "1-5MB"; bytes < 10_000_000 -> "5-10MB"; else -> ">10MB"
                        }
                        // aggregate only: no title/filename/url/path in download logs
                        Telemetry.log("download_result", JSONObject()
                            .put("ok", status == DownloadManager.STATUS_SUCCESSFUL)
                            .put("sizeBucket", bucket)
                            .put("errorCategory", if (status == DownloadManager.STATUS_SUCCESSFUL) ""
                                else "status_$status"))
                        Telemetry.flush()
                        if (status == DownloadManager.STATUS_SUCCESSFUL)
                            handler.post { if (!isDestroyed) completePendingDownload() }
                        if (status != DownloadManager.STATUS_SUCCESSFUL) return@use null
                        val uri = Uri.parse(c.getString(c.getColumnIndexOrThrow(DownloadManager.COLUMN_LOCAL_URI)))
                        uri.path?.takeIf { uri.scheme == "file" && it.contains("/Download/Nava/") }
                    }
                }.getOrNull()
                if (path != null) android.media.MediaScannerConnection.scanFile(applicationContext,
                    arrayOf(path),null) { _,_ -> handler.post { if (!isDestroyed) scan(force = true) } }
                handler.postDelayed({ if (!isDestroyed) scan(force = true) },1200)
            }
        }
    }
    private val observer = object: ContentObserver(handler) {
        override fun onChange(selfChange: Boolean) {
            handler.removeCallbacks(update)
            handler.postDelayed(update,6000)
        }
    }
    private val tick = object: Runnable {
        override fun run() {
            if (nowPlaying.visibility == View.VISIBLE && !seeking) {
                val duration = PlayerService.durationMs().coerceAtLeast(0)
                val pos = PlayerService.positionMs().coerceAtLeast(0)
                npSeek.setProgress(if (duration > 0) pos.toFloat() / duration else 0f)
                npSeek.setState(PlayerService.loading || PlayerService.buffering, PlayerService.playing)
                elapsed.text = clock(pos.toLong())
                remaining.text = clock(duration.toLong())
            }
            handler.postDelayed(this,250)
        }
    }
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        pendingDelete = savedInstanceState?.getString("deleteUri")
        signals = Signals(this)
        PlayerService.signals = signals
        Telemetry.init(this)
        Telemetry.log("app_open")
        Telemetry.flush()
        // edge-to-edge: transparent bars, blur/gradient runs under them, light icons
        window.addFlags(WindowManager.LayoutParams.FLAG_DRAWS_SYSTEM_BAR_BACKGROUNDS)
        window.statusBarColor = Color.TRANSPARENT
        window.navigationBarColor = Color.TRANSPARENT
        @Suppress("DEPRECATION")
        window.decorView.systemUiVisibility = View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN or
            View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION or View.SYSTEM_UI_FLAG_LAYOUT_STABLE
        if (Build.VERSION.SDK_INT >= 30) {
            window.insetsController?.setSystemBarsAppearance(0,
                WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS or
                WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS)
        }
        buildUi()
        installQueueCallbacks()
        PlayerService.listener = { handler.post { refreshPlayerUi() } }
        val completed = IntentFilter(DownloadManager.ACTION_DOWNLOAD_COMPLETE)
        if (Build.VERSION.SDK_INT >= 33) registerReceiver(downloads,completed,Context.RECEIVER_EXPORTED)
        else registerReceiver(downloads,completed)
        requestAudioPermission()
        Updater.check(this) { render() }
        handleAudioIntent(intent)
    }

    override fun onNewIntent(intent: Intent?) { super.onNewIntent(intent); setIntent(intent); handleAudioIntent(intent) }
    private fun handleAudioIntent(intent: Intent?) {
        val uri: Uri = when (intent?.action) {
            Intent.ACTION_VIEW -> intent.data
            Intent.ACTION_SEND -> @Suppress("DEPRECATION") intent.getParcelableExtra<Uri>(Intent.EXTRA_STREAM)
            else -> null
        } ?: return
        io.execute {
            var name = "آهنگ"; var dur = 0L
            runCatching { contentResolver.query(uri, arrayOf(android.provider.OpenableColumns.DISPLAY_NAME), null, null, null)?.use {
                if (it.moveToFirst()) name = it.getString(0) ?: name } }
            runCatching { val r = android.media.MediaMetadataRetriever()
                r.setDataSource(this, uri)
                dur = r.extractMetadata(android.media.MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0L
                r.extractMetadata(android.media.MediaMetadataRetriever.METADATA_KEY_TITLE)?.let { if (it.isNotBlank()) name = it }
                r.release() }
            val title = name.substringBeforeLast('.').ifBlank { "آهنگ" }
            val track = Track(-(uri.toString().hashCode().toLong() and 0x7fffffffL), title,
                "نامشخص", "", dur, System.currentTimeMillis()/1000, 0, 0, uri.toString())
            handler.post {
                exploreQueueActive = false
                PlayerService.queue = listOf(track)
                startService(Intent(this, PlayerService::class.java).setAction("play_at").putExtra("i", 0))
                open(true)
            }
        }
    }
    private var watchdogAt = 0L
    private val watchdog = object : Runnable {
        override fun run() {
            val now = System.currentTimeMillis()
            if (watchdogAt > 0 && now - watchdogAt > 1200) {
                // main thread was blocked >~200ms beyond the 1s heartbeat
                Telemetry.log("main_block", JSONObject()
                    .put("blockedMs", now - watchdogAt - 1000).put("tab", tab)
                    .put("scanning", scanning).put("fetching", fetching))
                Telemetry.flush()
            }
            watchdogAt = now
            handler.postDelayed(this, 1000)
        }
    }
    private val transferReconcileTick = object : Runnable {
        override fun run() {
            ManagedTransferAccounting.reconcile(this@MainActivity)
            handler.postDelayed(this, 15_000)
        }
    }
    private val transferPointsListener = SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
        if (key == "balance") handler.post { if (!isDestroyed) refreshPoints() }
    }
    override fun onResume() {
        super.onResume()
        visible = true
        getSharedPreferences("nava_points", MODE_PRIVATE)
            .registerOnSharedPreferenceChangeListener(transferPointsListener)
        refreshPoints()
        handler.removeCallbacks(transferReconcileTick)
        handler.post(transferReconcileTick)
        watchdogAt = System.currentTimeMillis()
        handler.removeCallbacks(watchdog); handler.postDelayed(watchdog, 1000)
        refreshPlayerUi()
        handler.post(tick)
        if (hasAudio()) {
            watch()
            if (originals.isNotEmpty()) searchNext()
        }
    }
    override fun onPause() {
        getSharedPreferences("nava_points", MODE_PRIVATE)
            .unregisterOnSharedPreferenceChangeListener(transferPointsListener)
        handler.removeCallbacks(transferReconcileTick)
        handler.removeCallbacks(watchdog)
        handler.removeCallbacks(tick)
        visible = false
        handler.removeCallbacks(step)
        super.onPause()
    }
    override fun onDestroy() {
        val previousParent = artistParentDialog; artistParentDialog = null
        val previousArtist = artistDialog; artistDialog = null
        artistReturnDialog = null; artistReturnRefresh = null
        previousArtist?.dismiss(); previousParent?.dismiss()
        visible = false
        PlayerService.listener = null
        unregisterReceiver(downloads)
        if (observing) contentResolver.unregisterContentObserver(observer)
        handler.removeCallbacksAndMessages(null)
        feedVersion++
        feedWorker.shutdownNow()
        lookupPool.shutdownNow()
        if (artistPortraitWorker.isInitialized()) artistPortraitLoader.close()
        io.shutdownNow()
        super.onDestroy()
    }
    private fun hasAudio() = checkSelfPermission(audioPerm()) == PackageManager.PERMISSION_GRANTED
    private fun watch() {
        if (!observing) {
            contentResolver.registerContentObserver(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI,true,observer)
            observing = true
        }
        if (!scanning) scan()
    }
    private fun audioPerm() = if (Build.VERSION.SDK_INT >= 33)
        Manifest.permission.READ_MEDIA_AUDIO else Manifest.permission.READ_EXTERNAL_STORAGE

    private fun requestAudioPermission() {
        val perms = mutableListOf(audioPerm())
        if (Build.VERSION.SDK_INT >= 33) perms.add(Manifest.permission.POST_NOTIFICATIONS)
        if (checkSelfPermission(audioPerm()) == PackageManager.PERMISSION_GRANTED) { return }
        AlertDialog.Builder(this)
            .setTitle("دسترسی به آهنگ‌ها")
            .setMessage("نوا برای پیدا کردن آهنگ‌های گوشی و شناخت سلیقه‌ات به دسترسی فایل‌های صوتی نیاز دارد. آهنگ‌ها فقط روی گوشی خودت خوانده می‌شوند.")
            .setPositiveButton("اجازه می‌دم") { _, _ -> requestPermissions(perms.toTypedArray(), 1) }
            .setNegativeButton("الان نه") { _, _ -> tasteText.text = "بدون دسترسی به آهنگ‌ها نمی‌تونم سلیقه‌ت رو بشناسم" }
            .setCancelable(false).show()
    }

    private var pendingDelete: String? = null
    override fun onSaveInstanceState(outState: Bundle) {
        outState.putString("deleteUri",pendingDelete)
        super.onSaveInstanceState(outState)
    }
    private fun confirmDelete(t: Track) {
        if (t.isPreview || pendingDelete != null) return
        val uri = Uri.parse(t.uri)
        if (uri != ContentUris.withAppendedId(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI,t.id)) return
        AlertDialog.Builder(this).setTitle("حذف از گوشی؟")
            .setMessage("«${t.title}» از ${t.artist}\nفایل این آهنگ از حافظهٔ گوشی حذف می‌شود.")
            .setNegativeButton("لغو",null)
            .setPositiveButton("حذف از گوشی") { _,_ ->
                pendingDelete = t.uri
                when {
                    Build.VERSION.SDK_INT >= 30 -> try {
                        val request = MediaStore.createDeleteRequest(contentResolver,listOf(uri))
                        startIntentSenderForResult(request.intentSender,302,null,0,0,0)
                    } catch (_: Exception) { deleteFailed() }
                    Build.VERSION.SDK_INT <= 28 && checkSelfPermission(Manifest.permission.WRITE_EXTERNAL_STORAGE) != PackageManager.PERMISSION_GRANTED ->
                        requestPermissions(arrayOf(Manifest.permission.WRITE_EXTERNAL_STORAGE),301)
                    else -> deleteLegacy(uri,true)
                }
            }.show()
    }
    private fun deleteLegacy(uri: Uri, allowPrompt: Boolean) {
        try {
            if (contentResolver.delete(uri,null,null) == 1) deleted(uri) else deleteFailed()
        } catch (e: Exception) {
            if (Build.VERSION.SDK_INT == 29 && allowPrompt && e is RecoverableSecurityException) {
                try {
                    startIntentSenderForResult(e.userAction.actionIntent.intentSender,303,null,0,0,0)
                } catch (_: Exception) { deleteFailed() }
            } else deleteFailed()
        }
    }
    private fun deleteFailed() {
        pendingDelete = null
        toast("حذف فایل انجام نشد")
    }
    private fun deleted(uri: Uri) {
        pendingDelete = null
        PlayerService.removeLocal(uri.toString())
        refreshPlayerUi()
        toast("آهنگ از گوشی حذف شد")
        scan(force = true)
    }
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode,resultCode,data)
        if (requestCode == 401) {
            val uri = data?.data
            if (resultCode == RESULT_OK && uri != null &&
                ::profilePage.isInitialized && profilePage.visibility == View.VISIBLE) {
                // The document picker grants temporary read access. Persist it only on Save.
                profilePhotoDraft = uri.toString()
                showProfilePhoto(profilePhotoPreview, profilePhotoDraft)
            }
            return
        }
        if (requestCode != 302 && requestCode != 303) return
        val uri = pendingDelete?.let { Uri.parse(it) } ?: return
        if (resultCode != RESULT_OK) { pendingDelete = null; return }
        if (requestCode == 303) deleteLegacy(uri,false) else deleted(uri)
    }
    override fun onRequestPermissionsResult(code: Int, perms: Array<out String>, res: IntArray) {
        super.onRequestPermissionsResult(code, perms, res)
        if (code == 301) {
            val uri = pendingDelete?.let { Uri.parse(it) } ?: return
            if (res.firstOrNull() == PackageManager.PERMISSION_GRANTED) deleteLegacy(uri,false)
            else deleteFailed()
            return
        }
        if (checkSelfPermission(audioPerm()) == PackageManager.PERMISSION_GRANTED) watch()
        else tasteText.text = "دسترسی داده نشد؛ از تنظیمات گوشی به نوا دسترسی آهنگ‌ها را بده"
    }
    /** A song the user downloaded/liked/played from explore must be
        recognised in the local library with that known metadata,
        even if its filename says nothing (e.g. Hunt -> Big Shaggy). */
    private val featTail = Regex("""(?i)\b(feat|ft|featuring)\b.*""")
    private fun enrichKnown(local: List<Track>): List<Track> {
        val known = runCatching { signals.knownTracks() }.getOrDefault(emptyList())
            .filter { it.title.isNotBlank() && it.artist.isNotBlank() }
        if (known.isEmpty()) return local
        fun norm(v: String) = ArtistNames.compact(
            Library.stripSiteSuffix(v).replace(featTail, ""))
        val prepared = known.map { Triple(it, norm(it.title), ArtistNames.primary(it.artist)) }
        val byTitle = prepared.groupBy { it.second }
        return local.map { t ->
            if (t.artist != "نامشخص" && t.tags.genre != "نامشخص" &&
                !t.artist.contains(" - ")) return@map t
            val titleN = norm(t.title); val artistN = norm(t.artist)
            val combined = titleN + artistN
            val candidates = (byTitle[titleN] ?: emptyList()) + prepared.filter {
                it.second.length >= 3 && combined.contains(it.second) &&
                    combined.contains(it.third)
            }
            val hit = candidates.firstOrNull { (_, kt, ka) ->
                val titleMatch = kt.isNotBlank() && (kt == titleN ||
                    (kt.length >= 3 && combined.contains(kt)))
                val artistMatch = t.artist == "نامشخص" ||
                    ArtistNames.primary(t.artist) == ka || combined.contains(ka)
                titleMatch && artistMatch
            }?.first ?: return@map t
            t.copy(artist = hit.artist,
                title = if (t.title == "نامشخص" || titleN.contains(ArtistNames.primary(hit.artist)) ||
                    t.title.contains(" - ")) hit.title else t.title,
                catalogGenre = hit.genre.takeIf { it.isNotBlank() && it != "نامشخص" }
                    ?: t.catalogGenre)
        }
    }
    private fun scan(reset: Boolean = false, force: Boolean = false) {
        if (!hasAudio()) { requestAudioPermission(); return }
        if (scanning) { if (force || reset) rescan = true; return }
        // observer/resume bursts: never full-scan more than once per 20s
        // unless forced (pull/download/delete)
        if (!force && !reset && tracks.isNotEmpty() &&
            System.currentTimeMillis() - lastScanAt < 20_000) return
        lastScanAt = System.currentTimeMillis()
        scanning = true
        if (reset) { likedOnly = false; filter = ""; lookupFilter = null }
        status()
        io.execute {
            // repeat scans (every resume, observer bursts: 77 in logs) are
            // skipped when the library fingerprint + known metadata are
            // unchanged; a forced scan (pull, download, delete) always runs
            val fp = Library.fingerprint(this)
            val knownCount = runCatching { signals.knownTracks().size }.getOrDefault(0)
            if (!force && !reset && tracks.isNotEmpty() && fp.isNotEmpty() &&
                fp == lastFingerprint && knownCount == lastKnownCount) {
                handler.post {
                    scanning = false
                    if (!isDestroyed && rescan) { rescan = false; scan(force = true) }
                    else if (!isDestroyed) status()
                }
                return@execute
            }
            val result = runCatching {
                val enriched = enrichKnown(Library.read(this))
                val mapped = enriched.map(catalog::cached)
                val newStates = enriched.associate {
                    it.key to catalog.state(it, null) }
                val newBatches = enriched.filter {
                    catalog.pending(it) && catalog.batchDue(it.artist) }
                    .groupBy { it.artist }.values.filter { it.size >= 3 }
                    .sortedByDescending { it.size }
                // telemetry shares + taste profile: computed here, not on main
                Telemetry.log("library_scan", JSONObject()
                    .put("count", enriched.size)
                    .put("genres", Telemetry.shares(enriched.groupingBy { t -> t.tags.genre }.eachCount()
                        .entries.map { e -> e.key to e.value.toDouble() }.sortedByDescending { e -> e.second }, 12))
                    .put("unknownPct", if (enriched.isEmpty()) 0 else Math.round(
                        enriched.count { t -> t.tags.genre == "نامشخص" } * 1000.0 / enriched.size) / 10.0)
                    .put("topArtists", Telemetry.shares(enriched.groupingBy { t -> ArtistNames.primary(t.artist) }
                        .eachCount().entries.map { e -> e.key to e.value.toDouble() }
                        .sortedByDescending { e -> e.second }, 10)))
                Library.lastStats?.let { Telemetry.log("local_scan", it) }
                Telemetry.log("taste_snapshot",
                    Telemetry.profileWithSources(recentProfile(mapped, signals), mapped, signals))
                Telemetry.flush()
                Sync.syncAsync(this, mapped, signals) { handler.post { refreshProfile() } }
                listOf(enriched, mapped, newStates, newBatches)
            }
            handler.post {
                if (isDestroyed) return@post
                scanning = false
                result.onSuccess { parts ->
                    @Suppress("UNCHECKED_CAST")
                    val enriched = parts[0] as List<Track>
                    @Suppress("UNCHECKED_CAST")
                    val mapped = parts[1] as List<Track>
                    @Suppress("UNCHECKED_CAST")
                    states = parts[2] as Map<String, LookupState>
                    @Suppress("UNCHECKED_CAST")
                    batches = parts[3] as List<List<Track>>
                    lastFingerprint = fp; lastKnownCount = knownCount
                    retriedMissed = false
                    originals = enriched
                    tracks = mapped
                    suggestions = removeLocal(suggestions)
                    searchNext()
                }.onFailure {
                    Telemetry.log("error", JSONObject().put("where", "library_scan")
                        .put("error", it.javaClass.simpleName).put("message", (it.message ?: "").take(200)))
                    toast("خواندن آهنگ‌ها ممکن نشد")
                }
                render(reset && tab == 0)
                if (rescan) { rescan = false; scan(force = true) }
            }
        }
    }
    private val feedWorker = Executors.newSingleThreadExecutor()
    @Volatile private var feedVersion = 0
    private var feed: Explore.Feed? = null
    private var exploreStyle = ""
    private var recent = emptySet<String>()
    private var autoMore = true
    private var feedError = false
    private var exhausted = false
    private var loadingMore = false
    private var refillRound = 0
    private var refillAttempt = 0
    private var pendingRefill = false
    private var pendingPlayNext = false
    private var exploreQueueActive = false
    private fun remainingInQueue() =
        (PlayerService.queue.size - 1 - PlayerService.index).coerceAtLeast(0)
    private fun installQueueCallbacks() {
        PlayerService.onNearEnd = { handler.post {
            if (exploreQueueActive && !searchMode && remainingInQueue() <= 5)
                explore(true, reason = "prefetch")
        } }
        PlayerService.onQueueEnd = { handler.post {
            if (exploreQueueActive && !searchMode) {
                pendingPlayNext = true
                explore(true, playNext = true, reason = "next_at_end")
            } else {
                PlayerService.loading = false; PlayerService.buffering = false
                PlayerService.refillPending = false; refreshPlayerUi()
            }
        } }
    }

    private fun selectStyle(style: String) {
        activePhase = ""; phaseTerms = emptyList(); searchMode = false
        if (style != exploreStyle) {
            recent = suggestions.take(60).map { it.track.key }.toSet()
            suggestions = emptyList()
            exploreStyle = style
            render(true)
        }
        explore()
    }

    private fun explore(append: Boolean = false, playNext: Boolean = false,
                        reason: String = if (append) "append" else "initial") {
        installQueueCallbacks()
        if (Updater.updateRequired) { render(); return }
        if (append && fetching) {
            // Never lose a refill request that arrives mid-fetch (the old
            // code returned here and the queue dead-ended at the last track).
            pendingRefill = true
            if (playNext) pendingPlayNext = true
            Telemetry.log("explore_refill", JSONObject().put("reason", reason)
                .put("queued", true).put("remaining", remainingInQueue()))
            return
        }
        if (!append) { refillRound = 0; refillAttempt = 0; pendingRefill = false; pendingPlayNext = false
            if (PlayerService.refillPending) { PlayerService.refillPending = false
                PlayerService.loading = false; PlayerService.buffering = false } }
        if (playNext) pendingPlayNext = true
        val version = ++feedVersion
        val genre = exploreStyle
        val previous = if (append) feed else null
        if (!append && suggestions.isNotEmpty()) recent = suggestions.take(60).map { it.track.key }.toSet()
        val previousArtists = suggestions.take(4).flatMap { ArtistNames.credits(it.track.artist) }.toSet()
        val avoid = recent
        val queueBefore = PlayerService.queue.size
        val remainingBefore = remainingInQueue()
        fetching = true
        loadingMore = append
        autoMore = false
        feedError = false
        exhausted = false
        status()
        val known = originals + tracks
        val personal = if (catalog.enabled) tracks else emptyList()
        feedWorker.execute {
            if (version != feedVersion) return@execute
            val profile = recentProfile(if (genre.isEmpty()) personal else personal.filter { it.tags.genre == genre },signals)
            val session = previous ?: run {
                val terms = (phaseTerms + Explore.terms(profile,genre))
                    .distinctBy { ArtistNames.primary(it) }
                    .sortedBy { ArtistNames.primary(it) in previousArtists }
                Explore.Feed(genre,profile,terms)
            }
            session.loadSeen(signals)
            val library = KnownSongs(known)
            var requests = 0
            var ended = false
            var expandRound = refillRound
            var addedQueries = 0
            val fetchStart = System.currentTimeMillis()
            val hitsBefore = Explore.cacheHits
            // Endless refill: keep fetching (deeper seeds/pages/artists,
            // genre-locked) until the pool can actually serve a page.
            // A refill that yields only ~3 tracks schedules another,
            // deeper round instead of stopping (see handler below).
            val targetPool = if (append) 14 else 10
            val maxRequests = if (append) 42 else 24
            val pool = Executors.newFixedThreadPool(3)
            try {
                while (session.poolSize() < targetPool && requests < maxRequests) {
                    if (version != feedVersion) return@execute
                    val batch = mutableListOf<Pair<String, Int>>()
                    while (batch.size < 3 && requests + batch.size < maxRequests) {
                        val term = session.nextTerm() ?: break
                        if (term !in batch) batch.add(term)
                    }
                    if (batch.isEmpty()) {
                        if (expandRound >= 8) { ended = true; break }
                        val added = session.expand(
                            Explore.moreTerms(profile, genre, expandRound), expandRound)
                        addedQueries += added
                        expandRound++
                        if (added == 0 && session.queuedTerms() == 0) {
                            if (expandRound >= 8) { ended = true; break }
                            continue
                        }
                        continue
                    }
                    val futures = batch.map { (term, off) ->
                        pool.submit<List<Track>> { Explore.search(term, 50, offset = off) }
                    }
                    var failed = 0
                    futures.forEachIndexed { i, f ->
                        try { session.add(f.get(), library, signals) }
                        catch (_: Exception) { failed++ }
                    }
                    requests += batch.size
                    if (failed == batch.size && session.poolSize() == 0) break
                }
            } finally { pool.shutdown() }
            val fetchMs = System.currentTimeMillis() - fetchStart
            if (version != feedVersion) return@execute
            val page = session.page(avoid, if (append) 20 else 20)
            handler.post {
                if (isDestroyed || version != feedVersion) return@post
                feed = session
                refillRound = expandRound
                fetching = false
                val haveSuggestions = suggestions.map {
                    ArtistNames.seenKeys(it.track.artist, it.track.title) }.flatten().toSet()
                val next = removeLocal(page).filterNot { signals.isDismissed(it.track.key) }
                    .filter { t -> !append ||
                        ArtistNames.seenKeys(t.track.artist, t.track.title).none { it in haveSuggestions } }
                var addedToQueue = 0
                if (next.isNotEmpty()) {
                    // shown = seen forever: explore never repeats this list
                    signals.markExploreSeen(next.map { it.track })
                    if (append && exploreQueueActive) {
                        val have = PlayerService.queue.map {
                            ArtistNames.seenKeys(it.artist, it.title) }.flatten().toSet()
                        val fresh = next.map { it.track }
                            .filter { t -> ArtistNames.seenKeys(t.artist, t.title).none { it in have } }
                        PlayerService.queue = PlayerService.queue + fresh
                        addedToQueue = fresh.size
                    }
                    suggestions = if (append) suggestions + next else next
                }
                val faNext = next.count { it.track.tags.genre.endsWith("فارسی") ||
                    it.track.tags.genre == "سنتی" || KB.isPersianArtist(it.track.artist) }
                Telemetry.log("explore_result", JSONObject()
                    .put("append", append).put("style", genre).put("count", next.size)
                    .put("persianPct", if (next.isEmpty()) 0 else Math.round(faNext * 1000.0 / next.size) / 10.0)
                    .put("artists", Telemetry.shares(next.groupingBy { ArtistNames.primary(it.track.artist) }
                        .eachCount().entries.map { e -> e.key to e.value.toDouble() }
                        .sortedByDescending { e -> e.second }, 10))
                    .put("genres", Telemetry.shares(next.groupingBy { it.track.tags.genre }
                        .eachCount().entries.map { e -> e.key to e.value.toDouble() }
                        .sortedByDescending { e -> e.second }, 10))
                    .put("reasons", JSONArray(next.map { it.reason }.distinct().take(10)))
                    .put("reasonCounts", Telemetry.shares(next.groupingBy { it.reason }.eachCount()
                        .entries.map { it.key to it.value.toDouble() }.sortedByDescending { it.second }, 10))
                    .put("tasteSources", Telemetry.shares(signals.sourceStats(tracks)
                        .entries.map { it.key to it.value }, 10))
                    .put("downloadsInTaste", signals.downloaded().size)
                    .put("rejected", JSONObject(session.rejected as Map<*,*>))
                    .put("rejectedTotal", session.rejected.values.sum())
                    .put("ended", ended).put("fetchMs", fetchMs).put("requests", requests)
                    .put("cacheHits", Explore.cacheHits - hitsBefore).put("sources", JSONObject(Explore.sourceStats as Map<*,*>)))
                Telemetry.log("explore_refill", JSONObject()
                    .put("reason", reason).put("append", append)
                    .put("attempt", refillAttempt).put("expandRound", expandRound)
                    .put("addedQueries", addedQueries).put("requests", requests)
                    .put("pageCount", next.size).put("addedToQueue", addedToQueue)
                    .put("queueBefore", queueBefore).put("queueAfter", PlayerService.queue.size)
                    .put("remainingBefore", remainingBefore)
                    .put("remainingAfter", remainingInQueue())
                    .put("poolLeft", session.poolSize()).put("queuedTerms", session.queuedTerms())
                    .put("ended", ended).put("fetchMs", fetchMs)
                    .put("pendingPlayNext", pendingPlayNext))
                Telemetry.flush()
                val wantNext = pendingPlayNext
                val queuedAgain = pendingRefill
                pendingRefill = false
                if (wantNext && addedToQueue > 0 && PlayerService.index == queueBefore - 1) {
                    pendingPlayNext = false; refillAttempt = 0
                    PlayerService.refillPending = false
                    startService(Intent(this, PlayerService::class.java)
                        .setAction("play_at").putExtra("i", queueBefore))
                } else if (append && (wantNext || next.size < 5) &&
                    (wantNext || remainingInQueue() <= 5) && refillAttempt < 5) {
                    // +3-tracks-then-nothing fix: go one round deeper
                    // automatically instead of waiting for another next press.
                    refillAttempt++
                    if (wantNext) {
                        PlayerService.loading = true; PlayerService.buffering = true
                        refreshPlayerUi()
                    }
                    handler.postDelayed({
                        if (!isDestroyed && version == feedVersion && !searchMode)
                            explore(true, playNext = wantNext, reason = "retry_deeper")
                    }, 500L * refillAttempt)
                } else {
                    if (next.size >= 5) refillAttempt = 0
                    if (wantNext) {
                        pendingPlayNext = false
                        PlayerService.loading = false; PlayerService.buffering = false
                        PlayerService.refillPending = false
                        toast("آهنگ تازه‌ای پیدا نشد؛ دوباره بعدی را بزن")
                        refreshPlayerUi()
                    }
                }
                exhausted = ended && next.isEmpty() && refillAttempt >= 5
                feedError = next.isEmpty() && refillAttempt >= 5
                autoMore = next.isNotEmpty() || refillAttempt < 5
                if (tab == 1) render(!append && next.isNotEmpty()) else status()
                if (queuedAgain && !fetching && exploreQueueActive && !searchMode &&
                    remainingInQueue() <= 5 && !pendingPlayNext)
                    handler.post { explore(true, reason = "queued_prefetch") }
            }
        }
    }
    private var phaseLogSig = ""
    private fun phases(profile: Profile?): List<Phase> {
        val known = tracks.count { it.tags.genre != "نامشخص" }
        val played = tracks.count { signals.lastPlayed(it) > 0 }
        val personalized = profile != null && profile.genres.isNotEmpty() &&
            (known >= 8 || played >= 3 || profile.artists.size >= 3)
        fun pct(list: List<Pair<String,Double>>, i: Int): Int {
            val total = list.sumOf { it.second }; if (total <= 0) return 0
            return Math.round(list.getOrNull(i)?.second?.div(total)?.times(100) ?: 0.0).toInt()
        }
        fun colorFor(key: String): Int {
            val palette = listOf(
                Color.rgb(72,52,110), Color.rgb(150,62,52), Color.rgb(140,52,84),
                Color.rgb(46,70,58), Color.rgb(38,58,96), Color.rgb(96,74,34),
                Color.rgb(34,84,92), Color.rgb(104,44,96))
            return palette[Math.floorMod(key.hashCode(), palette.size)]
        }
        fun seedsFor(genre: String, mood: String = "", style: String = "",
                     extra: List<String> = emptyList()): List<String> {
            val mine = profile?.artists?.map { it.first }?.filter { a ->
                val t = KB.tagsFor(a, "")
                (genre.isEmpty() || t.genre == genre) &&
                    (mood.isEmpty() || mood in t.moods || style in t.styles)
            } ?: emptyList()
            val mineGenre = profile?.artists?.map { it.first }
                ?.filter { genre.isEmpty() || KB.tagsFor(it, "").genre == genre } ?: emptyList()
            return (extra + mine + mineGenre + KB.similarArtists(genre))
                .map { it.trim() }.filter { it.isNotBlank() && it != "نامشخص" }
                .distinctBy { ArtistNames.primary(it) }.take(8)
        }
        val boxes: List<Phase>
        if (!personalized) {
            // New user: clearly-labelled generic discovery, replaced by
            // personal boxes once library/plays give a real taste profile.
            boxes = listOf(
                Phase("شروع کشف","عمومی · چند آهنگ گوش بده تا شخصی بشه","رپ فارسی","غمگین/دپ",
                    seedsFor("رپ فارسی","غمگین/دپ"), colorFor("start-rap")),
                Phase("پاپ فارسی","عمومی · برای شناختن سلیقه‌ت","پاپ فارسی","عاشقانه",
                    seedsFor("پاپ فارسی","عاشقانه"), colorFor("start-pop")),
                Phase("آرام","عمومی · سبک‌های مختلف رو امتحان کن","","آرام",
                    listOf("Homayoun Shajarian","Mohsen Chavoshi","Sami Low","Reza Bahram"), colorFor("start-calm")),
                Phase("کشف عمومی","عمومی · از هر سبک کمی","","",
                    listOf("Yas","Mohsen Yeganeh","Hiphopologist","Shadmehr Aghili"), colorFor("start-mix")))
        } else {
            val prof = profile!!
            val g1 = prof.genres[0].first; val g2 = prof.genres.getOrNull(1)?.first
            val m1 = prof.moods.getOrNull(0)?.first ?: ""
            val m2 = prof.moods.getOrNull(1)?.first ?: ""
            val st1 = prof.styles.getOrNull(0)?.first ?: ""
            val topArtist = prof.artists.getOrNull(0)?.first
            val recentArtists = tracks.filter { signals.lastPlayed(it) > 0 }
                .sortedByDescending { signals.lastPlayed(it) }
                .map { it.artist }.filter { it != "نامشخص" }
                .distinctBy { ArtistNames.primary(it) }.take(6)
            val out = mutableListOf<Phase>()
            out += Phase(
                if (m1.isNotBlank()) "فاز $m1" else "فاز $g1",
                "$g1 · ${pct(prof.genres,0)}٪ سلیقه‌ت" + if (m1.isNotBlank()) " · حال‌وهوای $m1" else "",
                g1, m1, seedsFor(g1, m1), colorFor(g1 + m1))
            if (st1.isNotBlank()) out += Phase(
                "$g1 $st1", "سبک $st1 · ${pct(prof.styles,0)}٪ استایلت",
                g1, st1, seedsFor(g1, "", st1), colorFor(g1 + st1))
            if (topArtist != null) out += Phase(
                "رادیو $topArtist", "شبیه خواننده محبوبت، ولی تازه",
                KB.tagsFor(topArtist, "").genre.takeIf { it != "نامشخص" } ?: g1, m1,
                seedsFor(g1, m1, extra = listOf(topArtist)), colorFor("radio" + topArtist))
            if (recentArtists.size >= 2) out += Phase(
                "فاز اخیرت", "بر اساس آهنگ‌هایی که تازه گوش دادی",
                g1, m1, (recentArtists + seedsFor(g1, m1)).distinctBy { ArtistNames.primary(it) }.take(8),
                colorFor("recent" + recentArtists.first()))
            if (g2 != null && pct(prof.genres,1) >= 8) out += Phase(
                g2, "سبک دومت · ${pct(prof.genres,1)}٪ سلیقه‌ت",
                g2, m2, seedsFor(g2, m2), colorFor(g2 + m2))
            else if (m2.isNotBlank() && m2 != m1) out += Phase(
                "فاز $m2", "$g1 با حال‌وهوای $m2",
                g1, m2, seedsFor(g1, m2), colorFor(g1 + m2))
            out += Phase("کشف تازهٔ تو", "خواننده‌های عمیق‌تر $g1 که هنوز نشنیدی",
                g1, m1, seedsFor(g1, m1).reversed(), colorFor("discover" + g1 + (topArtist ?: "")))
            boxes = out.distinctBy { it.name }.take(6)
        }
        val sig = boxes.joinToString("|") { it.name + ":" + it.seeds.take(3).joinToString(",") } +
            "|p=$personalized"
        if (sig != phaseLogSig) {
            phaseLogSig = sig
            fun arr(list: List<Pair<String,Double>>?) = JSONArray().also { a ->
                list?.take(5)?.forEach { a.put(JSONObject().put("name", it.first)
                    .put("pct", pct(list, list.indexOf(it)))) } }
            Telemetry.log("phase_boxes", JSONObject()
                .put("personalized", personalized)
                .put("knownTracks", known).put("playedTracks", played)
                .put("genres", arr(profile?.genres)).put("moods", arr(profile?.moods))
                .put("styles", arr(profile?.styles))
                .put("topArtists", JSONArray(profile?.artists?.take(5)?.map { it.first } ?: emptyList<String>()))
                .put("boxes", JSONArray(boxes.map { it.name })))
            Telemetry.flush()
        }
        return boxes
    }
    private fun openPhase(phase: Phase) {
        activePhase = phase.name; phaseTerms = phase.seeds; searchMode = false
        exploreStyle = phase.genre; suggestions = emptyList(); feed = null
        Telemetry.log("phase_open", JSONObject().put("phase", phase.name)); Telemetry.flush()
        render(true); explore()
    }
    private fun doSearch(q: String) {
        if (q.length < 2) return
        val version = ++searchVersion
        searchMode = true
        overlayStatus.text = "در حال جست‌وجو…"
        io.execute {
            val profile = runCatching { recentProfile(tracks, signals) }.getOrNull()
            val genreScore = profile?.genres?.toMap() ?: emptyMap()
            val moodScore = profile?.moods?.toMap() ?: emptyMap()
            val styleScore = profile?.styles?.toMap() ?: emptyMap()
            val artistScore = profile?.artists?.associate { ArtistNames.primary(it.first) to it.second } ?: emptyMap()
            val needle = q.lowercase()
            fun score(t: Track, index: Int): Double {
                var v = -index * 0.35
                val title = t.title.lowercase(); val artist = t.artist.lowercase()
                if (title == needle) v += 90 else if (title.startsWith(needle)) v += 55
                else if (title.contains(needle)) v += 38
                if (artist == needle) v += 85 else if (artist.startsWith(needle)) v += 50
                else if (artist.contains(needle)) v += 34
                // taste-aware: what the user actually listens to ranks first
                // (e.g. a Persian-rap listener sees Persian rap results on top)
                v += (genreScore[t.tags.genre] ?: 0.0) * 70
                v += t.tags.moods.sumOf { moodScore[it] ?: 0.0 } * 28
                v += t.tags.styles.sumOf { styleScore[it] ?: 0.0 } * 16
                v += (artistScore[ArtistNames.primary(t.artist)] ?: 0.0) * 90
                if (t.tags.genre.endsWith("فارسی") || KB.isPersianArtist(t.artist)) v += 12
                if (!t.isPreview) v += 25
                return v
            }
            val local = tracks.filter {
                it.title.lowercase().contains(needle) || it.artist.lowercase().contains(needle)
            }
            val found = runCatching { Explore.search(q, 50) }.getOrDefault(emptyList())
                .filter { it.uri.startsWith("http") && !it.artworkUrl.isNullOrBlank() &&
                    it.title.lowercase() !in setOf("ahang jadid","آهنگ جدید","new song") }
            val pool = if (Explore.wantsRemix(q)) local + found
                else (local + found).filterNot { Explore.isRemix(it) }
            val ranked = pool
                .distinctBy { ArtistNames.primary(it.artist) + "|" + it.title.lowercase() }
                .withIndex().sortedByDescending { score(it.value, it.index) }
                .map { it.value }.take(40)
            handler.post {
                if (isDestroyed || version != searchVersion) return@post
                searchResults = ranked
                searchAdapter.items = ranked
                searchAdapter.notifyDataSetChanged()
                overlayStatus.text = if (ranked.isEmpty()) "چیزی پیدا نشد" else "${ranked.size} نتیجه · بر اساس سلیقه‌ت چیده شده"
                Telemetry.log("explore_search", JSONObject().put("count", ranked.size)
                    .put("topGenre", ranked.firstOrNull()?.tags?.genre ?: "")
                    .put("sources", JSONObject(Explore.sourceStats as Map<*,*>))); Telemetry.flush()
            }
        }
    }
    private fun openSearch() {
        searchOverlay.visibility = View.VISIBLE
        searchOverlay.alpha = 0f; searchOverlay.translationY = dp(24).toFloat()
        searchOverlay.animate().alpha(1f).translationY(0f).setDuration(220).start()
        overlayInput.requestFocus()
        val imm = getSystemService(INPUT_METHOD_SERVICE) as android.view.inputmethod.InputMethodManager
        handler.postDelayed({ imm.showSoftInput(overlayInput,
            android.view.inputmethod.InputMethodManager.SHOW_IMPLICIT) }, 120)
    }
    private fun closeSearch() {
        handler.removeCallbacks(searchDebounce); searchVersion++
        val imm = getSystemService(INPUT_METHOD_SERVICE) as android.view.inputmethod.InputMethodManager
        imm.hideSoftInputFromWindow(overlayInput.windowToken, 0)
        overlayInput.setText(""); searchResults = emptyList()
        searchAdapter.items = emptyList(); searchAdapter.notifyDataSetChanged()
        overlayStatus.text = ""
        searchMode = false
        searchOverlay.animate().alpha(0f).setDuration(160)
            .withEndAction { searchOverlay.visibility = View.GONE; searchOverlay.alpha = 1f }.start()
    }
    private fun buildSearchOverlay(): LinearLayout {
        val root = row(true).apply {
            setBackgroundColor(Color.BLACK); visibility = View.GONE; isClickable = true
            setPadding(dp(16), dp(10), dp(16), 0)
        }
        val bar = row().apply {
            background = box(Color.rgb(24,24,32), 22); setPadding(dp(8), dp(2), dp(8), dp(2))
        }
        bar.put(icon("close","بستن",muted,20) { closeSearch() }, 40, 50)
        overlayInput = EditText(this).apply {
            hint = "آهنگ یا خواننده…"; setHintTextColor(muted); setTextColor(Color.WHITE)
            textSize = 17f; background = null; maxLines = 1
            imeOptions = android.view.inputmethod.EditorInfo.IME_ACTION_SEARCH
            setOnEditorActionListener { _,_,_ -> handler.removeCallbacks(searchDebounce)
                doSearch(text.toString().trim()); true }
            addTextChangedListener(object: android.text.TextWatcher {
                override fun beforeTextChanged(c: CharSequence?, a: Int, b: Int, d: Int) {}
                override fun onTextChanged(c: CharSequence?, a: Int, b: Int, d: Int) {}
                override fun afterTextChanged(e: android.text.Editable?) {
                    handler.removeCallbacks(searchDebounce)
                    val q = e.toString().trim()
                    if (q.length >= 2) handler.postDelayed(searchDebounce, 450)
                    else { searchVersion++; searchResults = emptyList()
                        searchAdapter.items = emptyList(); searchAdapter.notifyDataSetChanged()
                        overlayStatus.text = "" }
                }
            })
        }
        bar.put(overlayInput, 0, 50, 1f)
        bar.put(icon("compass","جست‌وجو",accent,22) {
            handler.removeCallbacks(searchDebounce); doSearch(overlayInput.text.toString().trim())
        }, 44, 50)
        root.put(bar, -1)
        overlayStatus = label("", 12, muted).apply { setPadding(dp(6), dp(10), dp(6), dp(4)) }
        root.put(overlayStatus, -1)
        val results = ListView(this).apply {
            divider = null; isVerticalScrollBarEnabled = false
            adapter = searchAdapter
            setOnItemClickListener { _,_,index,_ ->
                val item = searchResults.getOrNull(index) ?: return@setOnItemClickListener
                // search mode: play only this song, never auto-advance to next
                signals.recordKnown(item)
                exploreQueueActive = false
                PlayerService.queue = listOf(item)
                startService(Intent(context,PlayerService::class.java)
                    .setAction("play_at").putExtra("i",0))
                open(true)
            }
        }
        root.put(results, -1, 0, 1f)
        return root
    }
    private fun browseHeading(title: String, onMore: () -> Unit): LinearLayout = row().apply {
        setPadding(dp(16), 0, dp(16), 0)
        put(label(title, 12, muted, true), 0, 27, 1f)
        put(label("بیشتر  ‹", 12, accent, true).apply {
            gravity = Gravity.CENTER; isFocusable = true; isClickable = true
            contentDescription = "نمایش همهٔ $title"
            setOnClickListener { onMore() }
        }, 76, 36)
    }
    private fun allBrowseArtists(profile: Profile?): List<String> {
        val recent = (tracks + suggestions.map { it.track } + listOfNotNull(PlayerService.current))
            .distinctBy { it.key }.filter { signals.lastPlayed(it) > 0 }
            .sortedByDescending { signals.lastPlayed(it) }.map { it.artist }
        return BrowseRanking.artists(ArtistLikes.names(this), profile?.artists?.map { it.first }.orEmpty(),
            recent, suggestions.map { it.track.artist }, tracks.map { it.artist })
    }
    private fun openBrowse(title: String, subtitle: String, columns: Int, count: Int,
                           cell: (Int, Dialog) -> View) {
        val dialog = Dialog(this, android.R.style.Theme_Material_NoActionBar)
        val root = row(true).apply {
            layoutDirection = View.LAYOUT_DIRECTION_RTL
            setBackgroundColor(bg); setPadding(dp(14),dp(10),dp(14),dp(10))
        }
        root.put(row().apply {
            put(label(title,22,Color.WHITE,true),0,48,1f)
            put(label("بازگشت  ‹",14,accent,true).apply {
                gravity = Gravity.CENTER; isFocusable = true; setOnClickListener { dialog.dismiss() }
            },84,48)
        },-1)
        root.put(label(subtitle,12,muted).apply { setPadding(dp(4),0,dp(4),dp(10)); maxLines = 2 },-1)
        val grid = GridView(this).apply {
            numColumns = columns; horizontalSpacing = dp(8); verticalSpacing = dp(8)
            stretchMode = GridView.STRETCH_COLUMN_WIDTH; isVerticalScrollBarEnabled = false
            adapter = object : BaseAdapter() {
                override fun getCount() = count
                override fun getItem(position: Int) = position
                override fun getItemId(position: Int) = position.toLong()
                override fun getView(position: Int, old: View?, parent: ViewGroup): View = cell(position, dialog)
            }
        }
        root.put(grid,-1,0,1f)
        if (count == 0) root.put(label("هنوز موردی برای نمایش وجود ندارد",14,muted).apply {
            gravity = Gravity.CENTER },-1,64)
        dialog.setContentView(root); dialog.show()
        dialog.window?.apply { setLayout(-1,-1); setBackgroundDrawable(ColorDrawable(bg)); statusBarColor = bg; navigationBarColor = bg }
    }
    private fun showAllArtists() {
        val profile = runCatching { recentProfile(tracks,signals) }.getOrNull()
        val artists = allBrowseArtists(profile)
        val entries = ArtistBrowse.index(artists,tracks.filterNot { it.isPreview }.map {
            ArtistBrowse.Evidence(it.artist,it.tags.genre)
        }) { KB.tagsFor(it,"").genre }
        val genres = ArtistBrowse.genres(entries,profile?.genres.orEmpty())
        val cols = if (resources.configuration.screenWidthDp >= 550) 4 else 3
        val cardWidth = ((resources.configuration.screenWidthDp - 28 - (cols - 1) * 8) / cols)
            .coerceIn(84,144)
        val cardHeight = (cardWidth * .94f).toInt().coerceIn(86,132)
        val dialog = Dialog(this,android.R.style.Theme_Material_NoActionBar)
        val root = row(true).apply {
            layoutDirection = View.LAYOUT_DIRECTION_RTL
            setBackgroundColor(bg)
            setPadding(dp(14),dp(8),dp(14),dp(10))
            isFocusableInTouchMode = true
        }
        root.put(row().apply {
            put(label("همهٔ هنرمندان",22,Color.WHITE,true),0,46,1f)
            put(label("بازگشت  ‹",14,accent,true).apply {
                gravity = Gravity.CENTER; isFocusable = true; setOnClickListener { dialog.dismiss() }
            },84,46)
        },-1)
        val search = EditText(this).apply {
            hint = "جست‌وجوی هنرمند…"
            setHintTextColor(muted); setTextColor(Color.WHITE)
            textSize = 15f
            background = null
            maxLines = 1
            setSingleLine(true)
            imeOptions = android.view.inputmethod.EditorInfo.IME_ACTION_DONE
            setPadding(dp(12),0,dp(8),0)
            gravity = Gravity.RIGHT or Gravity.CENTER_VERTICAL
            contentDescription = "جست‌وجوی نام هنرمند در فهرست"
            setOnEditorActionListener { _,_,_ ->
                val imm = getSystemService(INPUT_METHOD_SERVICE) as android.view.inputmethod.InputMethodManager
                imm.hideSoftInputFromWindow(windowToken,0)
                true
            }
        }
        val searchBar = row().apply {
            background = box(panel,17)
            setPadding(dp(5),0,dp(5),0)
            put(search,0,44,1f)
            put(icon("close","پاک‌کردن جست‌وجو",muted,18) { search.setText("") },36,44)
        }
        root.put(searchBar,-1); root.space(4)
        val filters = row()
        val filterScroll = HorizontalScrollView(this).apply {
            isHorizontalScrollBarEnabled = false
            addView(filters)
        }
        root.put(filterScroll,-1,40)
        val subtitle = label("",12,muted).apply {
            setPadding(dp(2),dp(1),dp(2),dp(5))
        }
        root.put(subtitle,-1)
        var genre = ""
        var visible = entries
        val cards = object : BaseAdapter() {
            override fun getCount() = visible.size
            override fun getItem(position: Int) = visible[position]
            override fun getItemId(position: Int) = position.toLong()
            override fun getView(position: Int,old: View?,parent: ViewGroup): View {
                val item = visible[position]
                return (old as? ArtistPhotoCard ?: ArtistPhotoCard(cardWidth,false).apply {
                    layoutParams = AbsListView.LayoutParams(-1,dp(cardHeight))
                }).apply {
                    bind(item.name,item.genre) {
                        val imm = getSystemService(INPUT_METHOD_SERVICE) as android.view.inputmethod.InputMethodManager
                        imm.hideSoftInputFromWindow(search.windowToken,0)
                        openArtistFromBrowse(item.name,dialog)
                    }
                }
            }
        }
        val empty = label("هنرمندی پیدا نشد",15,muted).apply {
            gravity = Gravity.CENTER
            visibility = View.GONE
        }
        val grid = GridView(this).apply {
            numColumns = cols; horizontalSpacing = dp(8); verticalSpacing = dp(8)
            stretchMode = GridView.STRETCH_COLUMN_WIDTH
            isVerticalScrollBarEnabled = false
            adapter = cards
        }
        root.put(grid,-1,0,1f)
        root.put(empty,-1,64)
        val chips = linkedMapOf<String,TextView>()
        fun refresh() {
            visible = ArtistBrowse.filter(entries,search.text.toString(),genre)
            cards.notifyDataSetChanged()
            grid.setSelection(0)
            empty.visibility = if (visible.isEmpty()) View.VISIBLE else View.GONE
            grid.visibility = if (visible.isEmpty()) View.GONE else View.VISIBLE
            subtitle.text = if (visible.size == entries.size)
                "${faNum(visible.size)} هنرمند · به ترتیب علاقه‌مندی‌ها و سلیقه"
                else "${faNum(visible.size)} از ${faNum(entries.size)} هنرمند"
            chips.forEach { (key,chip) ->
                val selected = key == genre
                chip.background = box(if (selected) accent else panel,16)
                chip.setTextColor(if (selected) bg else Color.WHITE)
                chip.isSelected = selected
                chip.contentDescription = chip.text.toString() + if (selected) "، انتخاب‌شده" else ""
            }
        }
        (listOf("") + genres).forEach { key ->
            val chip = label(if (key.isBlank()) "همه" else key,12,Color.WHITE,true).apply {
                gravity = Gravity.CENTER; setPadding(dp(13),0,dp(13),0)
                isFocusable = true
                setOnClickListener { genre = key; refresh() }
            }
            chips[key] = chip
            filters.put(chip,-2,32); filters.space(6)
        }
        search.addTextChangedListener(object : android.text.TextWatcher {
            override fun beforeTextChanged(s: CharSequence?,start: Int,count: Int,after: Int) {}
            override fun onTextChanged(s: CharSequence?,start: Int,before: Int,count: Int) {}
            override fun afterTextChanged(s: android.text.Editable?) { refresh() }
        })
        refresh()
        dialog.setContentView(root)
        root.requestFocus()
        dialog.show()
        dialog.window?.apply {
            setLayout(-1,-1); setBackgroundDrawable(ColorDrawable(bg))
            statusBarColor = bg; navigationBarColor = bg
            setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_HIDDEN or
                WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE)
        }
        filterScroll.post { filterScroll.scrollTo(filters.width,0) }
    }
    private fun allBrowsePhases(profile: Profile?): List<Phase> {
        val existing = phases(profile)
        val tags = tracks.map { it.tags }
        val preferred = profile?.artists?.map { it.first }.orEmpty()
        fun selectedArtists(genre: String = "", mood: String = "", style: String = ""): List<String> {
            fun matches(t: Tags) = (genre.isBlank() || t.genre == genre) &&
                (mood.isBlank() || mood in t.moods) && (style.isBlank() || style in t.styles)
            val matching = tracks.filter { matches(it.tags) }.map { it.artist }
            val ranked = BrowseRanking.artists(emptyList(), preferred.filter { matches(KB.tagsFor(it,"")) },
                emptyList(), emptyList(), matching)
            return (ranked + (if (genre.isNotBlank()) KB.similarArtists(genre) else emptyList()) +
                    listOf(mood,style).filter { it.isNotBlank() }).filter { it.isNotBlank() && it != "نامشخص" }
                .distinctBy(ArtistNames::primary).take(8)
        }
        val palette = listOf(Color.rgb(85,57,125), Color.rgb(150,62,52), Color.rgb(140,52,84),
            Color.rgb(46,90,75), Color.rgb(38,70,120), Color.rgb(116,84,38), Color.rgb(34,84,92))
        fun tint(key: String) = palette[Math.floorMod(key.hashCode(),palette.size)]
        val gs = BrowseRanking.rankedLabels(KB.browseGenres(),tags.map { it.genre },profile?.genres.orEmpty())
        val ms = BrowseRanking.rankedLabels(KB.browseMoods(),tags.flatMap { it.moods },profile?.moods.orEmpty())
        val ss = BrowseRanking.rankedLabels(KB.browseStyles(),tags.flatMap { it.styles },profile?.styles.orEmpty())
        val candidates = mutableListOf<Pair<Double,Phase>>()
        fun add(values: List<String>, weights: List<Pair<String,Double>>, kind: Int) {
            val rank = weights.toMap(); val denom = weights.sumOf { it.second }.coerceAtLeast(.0001)
            for (value in values) {
                val phase = when (kind) {
                    0 -> Phase(value,"ژانر",value,"",selectedArtists(genre=value),tint(value))
                    1 -> Phase("فاز $value","حال‌وهوا","",value,selectedArtists(mood=value),tint("m$value"))
                    else -> Phase(value,"استایل","",value,selectedArtists(style=value),tint("s$value"))
                }
                candidates += ((rank[value] ?: 0.0) / denom) to phase
            }
        }
        add(gs,profile?.genres.orEmpty(),0); add(ms,profile?.moods.orEmpty(),1); add(ss,profile?.styles.orEmpty(),2)
        return (existing + candidates.sortedByDescending { it.first }.map { it.second }).distinctBy { it.name }
    }
    private fun showAllPlaylists() {
        val profile = runCatching { recentProfile(tracks,signals) }.getOrNull()
        val phases = allBrowsePhases(profile)
        openBrowse("همهٔ پلی‌لیست‌ها", "${faNum(phases.size)} پلی‌لیست · بر اساس سلیقه، ژانر و حال‌وهوا",2,phases.size) { i, dialog ->
            playlistCard(phases[i]) { dialog.dismiss(); openPhase(phases[i]) }.apply {
                layoutParams = AbsListView.LayoutParams(-1,dp(98))
            }
        }
    }
    private fun buildExploreBox() {
        val card = row().apply {
            background = box(panel, 22); setPadding(dp(16), dp(4), dp(16), dp(4))
            isClickable = true
            setOnClickListener { openSearch() }
        }
        card.put(icon("compass","جست‌وجو",muted,20), 30, 48)
        card.put(label("جست‌وجوی آهنگ یا خواننده…", 15, muted), 0, 48, 1f)
        exploreBox.put(FrameLayout(this).apply {
            setPadding(dp(16), dp(2), dp(16), dp(8)); addView(card, -1, -2)
        }, -1)
        exploreBox.put(browseHeading("پلی‌لیست‌ها") { showAllPlaylists() },-1)
        playlistRow = row().apply { setPadding(dp(16), dp(2), dp(16), dp(5)) }
        exploreBox.put(HorizontalScrollView(this).apply {
            isHorizontalScrollBarEnabled = false; addView(playlistRow)
        }, -1, 92)
        // Compact landscape artist cards; no extra vertical column below them.
        artistShelf = row(true).apply { visibility = View.GONE }
        artistShelf.put(browseHeading("هنرمندان") { showAllArtists() }, -1)
        artistRow = row().apply { setPadding(dp(16),0,dp(16),0) }
        artistShelf.put(HorizontalScrollView(this).apply {
            isHorizontalScrollBarEnabled = false
            addView(artistRow)
        }, -1, 72)
        exploreBox.put(artistShelf, -1)
    }
    private fun refreshArtistShelf(profile: Profile?) {
        val played = (tracks + suggestions.map { it.track } + listOfNotNull(PlayerService.current))
            .distinctBy { it.key }.filter { signals.lastPlayed(it) > 0 }
            .sortedByDescending { signals.lastPlayed(it) }.take(30).map { it.artist }
        val artists = (ArtistLikes.names(this) + ArtistShelf.recommend(played,
            profile?.artists?.map { it.first }.orEmpty(), suggestions.map { it.track.artist }))
            .flatMap(ArtistShelf::names).distinctBy(ArtistNames::primary).take(8)
        artistShelf.visibility = if (artists.isEmpty()) View.GONE else View.VISIBLE
        // Portraits arrive directly into existing cards without resetting scroll.
        val sig = artists.joinToString("|") { name -> ArtistNames.primary(name) + ":" + name }
        if (sig == artistShelfSignature) return
        artistShelfSignature = sig
        artistRow.removeAllViews()
        for (name in artists) {
            val card = ArtistPhotoCard(100,true).apply {
                bind(name,"") { showArtistPage(name) }
            }
            artistRow.put(card,100,68)
            artistRow.space(8)
        }
    }

    /** Shared full-bleed photo card for shelf and grid, rebind-safe when
        GridView recycles views. Only visible attached cards request photos. */
    private inner class ArtistPhotoCard(private val diameter: Int,private val compact: Boolean) :
        FrameLayout(this@MainActivity) {
        private val image = ImageView(this@MainActivity).apply {
            scaleType = ImageView.ScaleType.CENTER_CROP
            visibility = View.INVISIBLE
            importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
        }
        private val title = label("",if (compact) 11 else 13,Color.WHITE,true).apply {
            maxLines = 2
            ellipsize = android.text.TextUtils.TruncateAt.END
            includeFontPadding = false
            gravity = Gravity.CENTER
            setShadowLayer(dp(2).toFloat(),0f,dp(1).toFloat(),Color.BLACK)
            importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
        }
        private val genreLabel = label("",10,Color.rgb(222,222,232)).apply {
            gravity = Gravity.CENTER
            includeFontPadding = false
            importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
        }
        private var boundName = ""
        private var binding = 0
        private var requested = false
        private var portraitRetries = 0
        private var retryAt = 0L
        private var observer: ViewTreeObserver? = null
        private val preDraw = ViewTreeObserver.OnPreDrawListener {
            requestIfVisible(); true
        }
        private val retryPortrait = Runnable {
            retryAt = 0L; requested = false
            watch()
            requestIfVisible()
        }
        init {
            clipToOutline = true
            isFocusable = true; isClickable = true
            addView(image,FrameLayout.LayoutParams(-1,-1))
            addView(View(this@MainActivity).apply {
                background = GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM,
                    intArrayOf(0x00000000,0x33000000,0xE8101018.toInt()))
                importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
            },FrameLayout.LayoutParams(-1,-1))
            val caption = row(true).apply {
                setPadding(dp(5),0,dp(5),dp(if (compact) 6 else 8))
                put(title,-1); put(genreLabel,-1)
            }
            addView(caption,FrameLayout.LayoutParams(-1,-2,Gravity.BOTTOM))
        }
        fun bind(name: String,genre: String,onClick: () -> Unit) {
            if (boundName != name) {
                boundName = name
                binding++
                removeCallbacks(retryPortrait)
                portraitRetries = 0
                retryAt = 0L; requested = false
                image.setImageDrawable(null); image.visibility = View.INVISIBLE
                val colors = Cover.paletteFor(ArtistNames.primary(name))
                // Neutral color treatment for an unavailable/unverified portrait;
                // never use initials, album artwork, or a different artist.
                background = GradientDrawable(GradientDrawable.Orientation.TL_BR,
                    intArrayOf(colors[1],panel,bg)).apply {
                    cornerRadius = dp(if (compact) 13 else 15).toFloat()
                }
            }
            title.text = name
            genreLabel.text = genre
            genreLabel.visibility = if (compact || genre.isBlank()) View.GONE else View.VISIBLE
            contentDescription = "نمایش آثار $name" + if (genre.isBlank()) "" else "، $genre"
            setOnClickListener { onClick() }
            watch()
        }
        override fun onAttachedToWindow() {
            super.onAttachedToWindow()
            if (retryAt > 0L) postDelayed(retryPortrait,(retryAt-SystemClock.uptimeMillis()).coerceAtLeast(0L))
            else watch()
        }
        override fun onDetachedFromWindow() {
            removeCallbacks(retryPortrait)
            unwatch(); super.onDetachedFromWindow()
        }
        private fun watch() {
            if (!isAttachedToWindow || requested || boundName.isBlank() || observer?.isAlive == true) return
            val tree = viewTreeObserver
            if (tree.isAlive) { observer = tree; tree.addOnPreDrawListener(preDraw) }
        }
        private fun unwatch() {
            observer?.takeIf { it.isAlive }?.removeOnPreDrawListener(preDraw)
            observer = null
        }
        private fun requestIfVisible() {
            if (requested || !isAttachedToWindow || !isShown || width <= 0 || height <= 0 ||
                !getGlobalVisibleRect(Rect())) return
            requested = true
            unwatch()
            val token = binding
            val name = boundName
            loadArtistPortrait(name,diameter,if (compact) 1 else 0) { bitmap ->
                if (!isDestroyed && token == binding && name == boundName) {
                    if (bitmap != null) {
                        image.setImageBitmap(bitmap); image.visibility = View.VISIBLE
                        retryAt = 0L
                        removeCallbacks(retryPortrait)
                    } else if (portraitRetries < 2) {
                        // At most two retries per binding, respecting resolver
                        // backoff, and never issuing work while off-screen.
                        portraitRetries++
                        val delay = artistPortraitRetryDelay(name).coerceAtLeast(2_000L)
                        retryAt = SystemClock.uptimeMillis() + delay
                        removeCallbacks(retryPortrait)
                        if (isAttachedToWindow) postDelayed(retryPortrait,delay)
                    }
                }
            }
        }
    }

    // These image-only requests are bounded and never redirected to another host.
    private val artistImagePending = mutableMapOf<String,MutableList<(Bitmap?) -> Unit>>()
    private val artistImageFailures = linkedMapOf<String,Long>()
    private fun loadArtistImage(url: String, target: Int, portrait: Boolean, done: (Bitmap?) -> Unit) {
        if (portrait && !ArtistPortraits.validImageUrl(url) ||
            !portrait && ArtistCatalog.imageUrl(url) == null) { done(null); return }
        val key = "$url@$target"
        portraitCache[key]?.let { done(it); return }
        if (System.currentTimeMillis() - (artistImageFailures[key] ?: 0) < 60_000) { done(null); return }
        artistImagePending[key]?.let { it.add(done); return }
        artistImagePending[key] = mutableListOf(done)
        io.execute {
            val bitmap = runCatching {
                val conn = URL(url).openConnection() as java.net.HttpURLConnection
                conn.instanceFollowRedirects = false
                conn.connectTimeout = 4000; conn.readTimeout = 5000
                try {
                    if (conn.responseCode != 200 || conn.contentType?.startsWith("image/") != true ||
                        conn.contentLength > 1_048_576) return@runCatching null
                    val bytes = conn.inputStream.use { input ->
                        val buf = ByteArray(8192); val out = java.io.ByteArrayOutputStream()
                        while (true) {
                            val n = input.read(buf); if (n < 0) break
                            if (out.size() + n > 1_048_576) return@runCatching null
                            out.write(buf, 0, n)
                        }
                        out.toByteArray()
                    }
                    decodeSized(bytes, target)
                } finally { conn.disconnect() }
            }.getOrNull()
            if (bitmap != null) portraitCache.put(key,bitmap)
            handler.post {
                val callbacks = artistImagePending.remove(key).orEmpty()
                if (bitmap == null) {
                    artistImageFailures[key] = System.currentTimeMillis()
                    if (artistImageFailures.size > 120)
                        artistImageFailures.keys.firstOrNull()?.let { artistImageFailures.remove(it) }
                }
                if (!isDestroyed) callbacks.forEach { it(bitmap) }
            }
        }
    }

    /** Shared visible-cell API: diameter is in dp; callback runs on the UI thread. */
    private fun artistPortraitRetryDelay(name: String): Long = artistPortraitLoader.retryDelay(name)

    private fun loadArtistPortrait(name: String, diameter: Int, priority: Int = 0, done: (Bitmap?) -> Unit) {
        if (isDestroyed) return
        artistPortraitLoader.load(name,dp(diameter),priority) { bmp ->
            if (!isDestroyed) done(bmp)
        }
    }

    private fun artistAvatar(name: String, diameter: Int, onPortrait: ((Bitmap) -> Unit)? = null): FrameLayout {
        val palette = intArrayOf(Color.rgb(108,62,79), Color.rgb(54,76,106),
            Color.rgb(81,65,112), Color.rgb(64,91,81), Color.rgb(116,78,54))
        val color = palette[Math.floorMod(ArtistNames.primary(name).hashCode(), palette.size)]
        val radius = if (onPortrait != null) 27 else diameter
        val view = FrameLayout(this).apply {
            background = GradientDrawable(GradientDrawable.Orientation.TL_BR,
                intArrayOf(color, panel)).apply {
                cornerRadius = dp(radius).toFloat()
                setStroke(dp(1), Color.argb(70,255,255,255))
            }
            clipToOutline = true
        }
        val initials = label(ArtistShelf.initials(name), if (diameter > 100) 44 else if (diameter > 50) 22 else 15,
            Color.WHITE, true).apply {
            gravity = Gravity.CENTER
            importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
        }
        view.addView(initials, FrameLayout.LayoutParams(-1,-1))
        val image = art(radius).apply {
            visibility = View.GONE
            contentDescription = "تصویر هنرمند $name"
        }
        view.addView(image, FrameLayout.LayoutParams(-1,-1))
        fun display(bmp: Bitmap) {
            if (isDestroyed) return
            image.setImageBitmap(bmp); image.visibility = View.VISIBLE
            initials.visibility = View.GONE
            onPortrait?.invoke(bmp)
        }
        // GridView may bind measurement or offscreen cells. Wait until the
        // actual avatar is visible before starting any disk/network request.
        var loaded = false
        var loading = false
        var nextAttempt = 0L
        val rect = Rect()
        lateinit var preDraw: android.view.ViewTreeObserver.OnPreDrawListener
        preDraw = android.view.ViewTreeObserver.OnPreDrawListener {
            if (!loaded && !loading && !isDestroyed && view.isShown &&
                view.getGlobalVisibleRect(rect) && rect.width() >= dp(12) && rect.height() >= dp(12) &&
                System.currentTimeMillis() >= nextAttempt) {
                loading = true
                loadArtistPortrait(name,diameter,2) { bmp ->
                    loading = false
                    if (bmp != null && !isDestroyed) {
                        loaded = true
                        if (view.viewTreeObserver.isAlive) view.viewTreeObserver.removeOnPreDrawListener(preDraw)
                        display(bmp)
                    } else if (!isDestroyed) {
                        val delay = artistPortraitRetryDelay(name)
                        nextAttempt = System.currentTimeMillis() + delay
                        view.postDelayed({ if (view.isAttachedToWindow) view.invalidate() },delay)
                    }
                }
            }
            true
        }
        view.addOnAttachStateChangeListener(object : View.OnAttachStateChangeListener {
            override fun onViewAttachedToWindow(v: View) {
                if (!loaded) view.viewTreeObserver.addOnPreDrawListener(preDraw)
            }
            override fun onViewDetachedFromWindow(v: View) {
                if (view.viewTreeObserver.isAlive) view.viewTreeObserver.removeOnPreDrawListener(preDraw)
            }
        })
        return view
    }

    private fun openArtistFromBrowse(name: String, parent: Dialog) {
        parent.hide()
        artistParentDialog = parent
        showArtistPage(name)
    }
    private fun showArtistPage(name: String) {
        // Replacing an artist from a credited name in the player must not
        // briefly reopen the hidden browse list underneath it.
        val previous = artistDialog
        artistDialog = null
        if (artistReturnDialog === previous) { artistReturnDialog = null; artistReturnRefresh = null }
        previous?.dismiss()
        val dialog = Dialog(this, android.R.style.Theme_Material_NoActionBar)
        artistDialog = dialog
        val column = row(true).apply {
            layoutDirection = View.LAYOUT_DIRECTION_RTL
            setBackgroundColor(bg)
        }
        val head = row().apply { setPadding(dp(16),0,dp(16),0) }
        head.put(label("هنرمند",19,Color.WHITE,true),0,48,1f)
        head.put(label("بازگشت  ›",14,accent,true).apply {
            gravity = Gravity.CENTER
            setOnClickListener { dialog.dismiss() }; isFocusable = true
        },92,48)
        column.put(head,-1,48)

        // Hero and list section scroll together; back stays visible.
        val content = row(true)
        val hero = FrameLayout(this).apply {
            background = GradientDrawable(GradientDrawable.Orientation.TL_BR,
                intArrayOf(Cover.paletteFor(ArtistNames.primary(name))[1],panel,bg))
            clipChildren = true
        }
        val blurredPortrait = ImageView(this).apply {
            scaleType = ImageView.ScaleType.CENTER_CROP
            alpha = .9f
            importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
        }
        hero.addView(blurredPortrait,FrameLayout.LayoutParams(-1,-1))
        hero.addView(View(this).apply {
            background = GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM,
                intArrayOf(0x40101016,0x70101016,bg))
        },FrameLayout.LayoutParams(-1,-1))
        val heroColumn = row(true).apply {
            gravity = Gravity.CENTER
            setPadding(dp(22),dp(18),dp(22),dp(18))
        }
        val diameter = if (resources.configuration.screenWidthDp < 340) 138 else 166
        val portrait = artistAvatar(name,diameter) { samePortrait ->
            io.execute {
                val blurred = runCatching { Cover.blurred(samePortrait) }.getOrNull()
                handler.post {
                    if (artistDialog === dialog && !isDestroyed && blurred != null)
                        blurredPortrait.setImageBitmap(blurred)
                }
            }
        }
        heroColumn.put(portrait,diameter,diameter)
        heroColumn.space(12)
        heroColumn.put(label(name,28,Color.WHITE,true).apply {
            gravity = Gravity.CENTER; maxLines = 2
        },-1)
        heroColumn.space(5)
        heroColumn.put(label("دنیای موسیقی این هنرمند",13,muted).apply { gravity = Gravity.CENTER },-1)
        heroColumn.space(10)
        val likeGlyph = icon("like","",muted,19).apply {
            importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
        }
        val likeText = label("",13,Color.WHITE,true).apply {
            importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
            gravity = Gravity.CENTER
        }
        val likeChip = row().apply {
            setPadding(dp(12),0,dp(12),0)
            gravity = Gravity.CENTER
            isFocusable = true; isClickable = true
            put(likeGlyph,27,48); space(5); put(likeText)
        }
        fun refreshArtistLike() {
            val liked = ArtistLikes.isLiked(this,name)
            likeChip.isSelected = liked
            likeChip.background = box(if (liked) Color.rgb(77,45,43) else Color.rgb(49,50,62),24)
            likeText.text = if (liked) "هنرمند محبوب" else "پسندیدن هنرمند"
            likeGlyph.set(if (liked) "liked" else "like",if (liked) accent else muted,"")
            likeChip.contentDescription = if (liked) "هنرمند محبوب، برداشتن پسند" else "پسندیدن هنرمند"
        }
        likeChip.setOnClickListener {
            ArtistLikes.toggle(this,name)
            refreshArtistLike()
            artistShelfSignature = ""
            if (tab == 1) refreshExploreBox()
        }
        refreshArtistLike()
        heroColumn.put(likeChip,-2,48)
        hero.addView(heroColumn,FrameLayout.LayoutParams(-1,-2,Gravity.CENTER))
        content.put(hero,-1,if (resources.configuration.screenWidthDp < 340) 320 else 348)

        val local = tracks.filter { !it.isPreview && ArtistShelf.matches(it.artist,name) }.distinctBy { it.key }
        val cached = ArtistCatalog.selectPreviews(name,suggestions.map { it.track })
        var remote = emptyList<Track>()
        var songs = emptyList<Track>()
        val section = row(true).apply { setPadding(dp(20),dp(8),dp(20),dp(10)) }
        section.put(label("آهنگ‌ها",22,Color.WHITE,true),-1); section.space(5)
        val description = label("",13,muted).apply { maxLines = 2 }
        section.put(description,-1)
        val state = row().apply {
            background = box(panel,14); setPadding(dp(12),0,dp(12),0)
            visibility = View.GONE
        }
        val catalogProgress = ProgressBar(this,null,android.R.attr.progressBarStyleSmall).apply {
            isIndeterminate = true; indeterminateTintList = android.content.res.ColorStateList.valueOf(accent)
        }
        state.put(catalogProgress,20,20); state.space(8)
        val status = label("",12,muted).apply { maxLines = 3 }
        state.put(status,0,-2,1f)
        val retry = label("تلاش دوباره",12,accent,true).apply {
            gravity = Gravity.CENTER; isFocusable = true; visibility = View.GONE
        }
        state.put(retry,94,48)
        section.space(5); section.put(state,-1,-2)
        content.put(section,-1)

        val rows = object : BaseAdapter() {
            override fun getCount() = songs.size
            override fun getItem(position: Int) = songs[position]
            override fun getItemId(position: Int) = position.toLong()
            override fun getView(position: Int, old: View?, parent: android.view.ViewGroup): View {
                val item = getItem(position)
                val active = item.key == PlayerService.current?.key
                val card = row().apply {
                    setPadding(dp(9),dp(6),dp(9),dp(6)); background = box(panel,15)
                }
                val cover = art(12)
                loadArt(item,cover,false,dp(144))
                card.put(cover,50,50); card.space(10)
                card.put(row(true).apply {
                    put(label(item.title,15,if (active) accent else Color.WHITE,true),-1)
                    val credit = ArtistTrackCredits.display(item.artist,item.title)
                    if (credit.isNotBlank()) { space(2); put(label(credit,11,muted),-1) }
                },0,-2,1f)
                if (item.isPreview) card.put(icon("download","دانلود ${item.title}",accent,19) {
                    showDownload(item)
                },36,48)
                card.put(icon("play","پخش ${item.title}",accent,19),36,48)
                return FrameLayout(this@MainActivity).apply {
                    setPadding(dp(16),0,dp(16),dp(6)); addView(card,FrameLayout.LayoutParams(-1,-2))
                }
            }
        }
        val artistList = ListView(this).apply {
            divider = null; isVerticalScrollBarEnabled = false
            clipToPadding = false
            addHeaderView(content,null,false)
            adapter = rows
            setOnItemClickListener { parent, _, index, _ ->
                val selected = index - headerViewsCount
                val item = songs.getOrNull(selected) ?: return@setOnItemClickListener
                if (item.isPreview) signals.recordKnown(item)
                // Same playback entry point as Explore, no external page launch.
                exploreQueueActive = false; PlayerService.queue = songs.toList()
                startService(Intent(context,PlayerService::class.java).setAction("play_at").putExtra("i",selected))
                // Keep the entire artist list, including its current scroll,
                // alive behind the full player instead of discarding it.
                val clickedList = parent as ListView
                val first = clickedList.firstVisiblePosition
                val top = clickedList.getChildAt(0)?.top ?: 0
                artistReturnDialog = dialog
                artistReturnRefresh = {
                    rows.notifyDataSetChanged()
                    clickedList.post { clickedList.setSelectionFromTop(first,top) }
                }
                dialog.hide()
                if (nowPlaying.visibility != View.VISIBLE) open(true)
            }
        }
        column.put(artistList,-1,0,1f)
        fun refreshRows() {
            val seen = local.map { ArtistNames.canonTitle(it.title) }.toMutableSet()
            songs = local + (remote + cached).filter {
                val key = ArtistNames.canonTitle(it.title)
                key.isNotBlank() && seen.add(key)
            }
            description.text = "${faNum(songs.size)} آهنگ"
            rows.notifyDataSetChanged()
        }
        var loading = false
        fun loadCatalog() {
            if (loading) return
            loading = true
            state.visibility = View.VISIBLE
            catalogProgress.visibility = View.VISIBLE; retry.visibility = View.GONE
            state.minimumHeight = dp(43)
            status.text = "در حال دریافت آهنگ‌ها…"
            io.execute {
                val found = runCatching { ArtistCatalog.previewRows(name) }
                handler.post {
                    if (artistDialog !== dialog || isDestroyed) return@post
                    loading = false; catalogProgress.visibility = View.GONE
                    if (found.isFailure) {
                        state.visibility = View.VISIBLE; retry.visibility = View.VISIBLE
                        status.text = "اطلاعات کاتالوگ در دسترس نیست."
                    } else {
                        remote = found.getOrDefault(emptyList())
                        refreshRows()
                        state.visibility = if (remote.isEmpty()) View.VISIBLE else View.GONE
                        if (remote.isEmpty()) { retry.visibility = View.VISIBLE; status.text = "پیش‌نمایش دیگری پیدا نشد." }
                    }
                }
            }
        }
        retry.setOnClickListener { loadCatalog() }
        refreshRows()
        dialog.setContentView(column)
        dialog.setOnDismissListener {
            if (artistDialog === dialog) {
                artistDialog = null
                if (artistReturnDialog === dialog) { artistReturnDialog = null; artistReturnRefresh = null }
                val parent = artistParentDialog
                artistParentDialog = null
                if (!isDestroyed && !isFinishing && parent != null) parent.show()
            }
        }
        dialog.show()
        dialog.window?.apply {
            setLayout(-1,-1)
            setBackgroundDrawable(ColorDrawable(bg))
            statusBarColor = bg; navigationBarColor = bg
            decorView.systemUiVisibility = 0
        }
        // Local songs appear immediately; metadata is retrieved asynchronously.
        loadCatalog()
    }
    private fun refreshExploreBox() {
        if (!::exploreBox.isInitialized) return
        exploreBox.visibility = if (tab == 1) View.VISIBLE else View.GONE
        if (tab != 1) return
        val profile = runCatching { recentProfile(tracks, signals) }.getOrNull()
        refreshArtistShelf(profile)
        val currentPhases = phases(profile)
        val sig = activePhase + "|" + currentPhases.joinToString("|") {
            it.name + ":" + it.desc + ":" + it.seeds.take(3).joinToString(",") }
        if (sig == playlistSignature) return
        playlistSignature = sig
        playlistRow.removeAllViews()
        currentPhases.forEachIndexed { index, phase ->
            val card = playlistCard(phase) { openPhase(phase) }
            card.alpha = 0f; card.translationY = dp(18).toFloat()
            card.animate().alpha(1f).translationY(0f).setStartDelay(index * 70L).setDuration(320).start()
            playlistRow.put(card, 184, 78); playlistRow.space(8)
        }
    }
    private fun playlistCard(phase: Phase, onClick: () -> Unit): FrameLayout {
            val light = Color.rgb(
                minOf(255, Color.red(phase.color) + 70),
                minOf(255, Color.green(phase.color) + 55),
                minOf(255, Color.blue(phase.color) + 55))
            val card = FrameLayout(this).apply {
                background = GradientDrawable(GradientDrawable.Orientation.TL_BR,
                    intArrayOf(light, phase.color, Color.rgb(12,12,18))).apply {
                    cornerRadius = dp(18).toFloat()
                    setStroke(dp(if (phase.name == activePhase) 2 else 1),
                        if (phase.name == activePhase) accent else Color.argb(70,255,255,255))
                }
                isClickable = true
                setOnClickListener {
                    animate().scaleX(0.96f).scaleY(0.96f).setDuration(90)
                        .withEndAction { scaleX = 1f; scaleY = 1f; onClick() }.start()
                }
            }
            // Compact mini-card: meaningful color and play affordance remain,
            // but keep most of Explore's vertical space available for songs.
            card.contentDescription = phase.name + "، " + phase.desc + "، پخش بی‌نهایت"
            card.addView(icon("wave","",Color.argb(55,255,255,255),58).apply {
                translationX = -dp(8).toFloat(); translationY = dp(29).toFloat()
            }, FrameLayout.LayoutParams(dp(70), dp(70), Gravity.BOTTOM or Gravity.START))
            val body = row().apply { setPadding(dp(12), dp(8), dp(12), dp(8)) }
            val copy = row(true)
            copy.put(label(phase.name, 15, Color.WHITE, true).apply { maxLines = 2 }, -1)
            copy.space(3)
            copy.put(label("∞ بی‌نهایت · " + phase.desc, 10, Color.argb(225,255,255,255)), -1)
            body.put(copy, 0, -2, 1f)
            body.space(5)
            body.put(icon("play","",Color.WHITE,18).apply {
                background = box(Color.argb(55,0,0,0), 14)
            }, 30, 30)
            card.addView(body, FrameLayout.LayoutParams(-1, -1))
        return card
    }
    private fun scheduleMore() {
        if (tab != 1 || fetching || !autoMore || searchMode) return
        handler.removeCallbacks(more)
        handler.post(more)
    }
    private val more = Runnable {
        if (tab == 1 && autoMore && !fetching && suggestions.isNotEmpty() &&
            list.lastVisiblePosition >= suggestions.size - 6) explore(true)
    }

    private fun dp(n: Int) = (n * resources.displayMetrics.density + 0.5f).toInt()
    private fun clock(ms: Long) = java.lang.String.format(java.util.Locale.US,"%d:%02d",ms/60000,ms/1000%60)
    private fun toast(message: String) = Toast.makeText(this,message,Toast.LENGTH_SHORT).show()
    private fun box(color: Int, r: Int) = GradientDrawable().apply { setColor(color); cornerRadius = dp(r).toFloat() }
    private fun row(vertical: Boolean = false) = LinearLayout(this).apply {
        orientation = if (vertical) LinearLayout.VERTICAL else LinearLayout.HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
    }
    private fun label(value: String, size: Int, ink: Int = Color.WHITE, bold: Boolean = false) = TextView(this).apply {
        text = value; textSize = size.toFloat(); setTextColor(ink)
        if (bold) typeface = Typeface.DEFAULT_BOLD
        maxLines = 1; ellipsize = android.text.TextUtils.TruncateAt.END
        textAlignment = View.TEXT_ALIGNMENT_GRAVITY
        gravity = Gravity.RIGHT or Gravity.CENTER_VERTICAL
    }
    private fun LinearLayout.put(v: View, w: Int = -2, h: Int = -2, weight: Float = 0f) {
        addView(v,LinearLayout.LayoutParams(if(w>0) dp(w) else w,if(h>0) dp(h) else h,weight))
    }
    private fun LinearLayout.space(n: Int) = put(View(context),n,n)
    private fun icon(name: String, desc: String, color: Int = muted, size: Int = 23, action: (() -> Unit)? = null) =
        Glyph(this,name,desc,color,size).apply {
            if (action != null) setOnClickListener { action() }
            isFocusable = false
        }
    private open inner class Sleeve(private val radius: Int) : ImageView(this@MainActivity) {
        private val mask = Path()
        override fun onSizeChanged(w: Int,h: Int,oldW: Int,oldH: Int) {
            super.onSizeChanged(w,h,oldW,oldH)
            mask.reset()
            val r = dp(radius).toFloat()
            mask.addRoundRect(0f,0f,w.toFloat(),h.toFloat(),r,r,Path.Direction.CW)
        }
        override fun onDraw(canvas: Canvas) {
            canvas.save()
            canvas.clipPath(mask)
            super.onDraw(canvas)
            canvas.restore()
        }
    }
    private fun art(radius: Int) = Sleeve(radius).apply {
        background = box(panel,radius); clipToOutline = true
        scaleType = ImageView.ScaleType.CENTER_CROP
    }

    private fun profilePrefs() = getSharedPreferences("nava_profile", MODE_PRIVATE)
    private fun buildDrawer(): FrameLayout {
        val wrap = FrameLayout(this).apply { visibility = View.GONE; layoutDirection = View.LAYOUT_DIRECTION_RTL }
        val scrim = View(this).apply { setBackgroundColor(Color.argb(170,0,0,0))
            setOnClickListener { closeDrawer() } }
        wrap.addView(scrim,-1,-1)
        drawerPanel = row(true).apply {
            setBackgroundColor(Color.rgb(22,23,32)); setPadding(dp(20),dp(18),dp(20),dp(18))
            isClickable = true
        }
        val headRow = row().apply { gravity = Gravity.CENTER_VERTICAL }
        profileAvatar = art(32).apply {
            contentDescription = "پروفایل نوا"
            setOnClickListener { openProfile() }
        }
        headRow.put(profileAvatar,64,64); headRow.space(12)
        val names = row(true)
        profileName = label("",18,Color.WHITE,true)
        profileTaste = label("",13,muted)
        names.put(profileName,-1); names.put(profileTaste,-1)
        headRow.put(names,0,-2,1f)
        drawerPanel.put(headRow,-1); drawerPanel.space(18)
        drawerPanel.put(actionRow("پروفایل  ‹","نام و عکس پروفایل") { openProfile() },-1)
        drawerPanel.space(10)
        drawerPanel.put(label("تنظیمات  ‹",16,Color.WHITE,true).apply {
            background = box(panel,14); setPadding(dp(14),dp(15),dp(14),dp(15))
            setOnClickListener { closeDrawer(); openSettings() } },-1)
        drawerPanel.space(10)
        drawerPanel.put(label("ارسال لاگ، مکث هدفون و پخش‌کننده پیش‌فرض",12,muted),-1)
        drawerPanel.put(View(this),-1,0,1f)
        val ver = runCatching { packageManager.getPackageInfo(packageName,0).versionName }.getOrDefault("")
        drawerPanel.put(label("نوا نسخه $ver",13,muted))
        drawerPanel.put(label("موزیک‌پلیر شخصی با اکسپلور بر اساس سلیقه‌ت",12,muted))
        val lp = FrameLayout.LayoutParams(dp(300),-1).apply { gravity = Gravity.END }
        wrap.addView(drawerPanel,lp)
        return wrap
    }
    private fun refreshSettings() { settingsRefresh?.invoke() }
    private fun toggleRow(title: String, desc: String, get: () -> Boolean,
                          set: (Boolean) -> Unit): LinearLayout {
        val r = row().apply { background = box(panel,16); setPadding(dp(16),dp(13),dp(16),dp(13)) }
        val texts = row(true)
        texts.put(label(title,15,Color.WHITE,true),-1)
        texts.put(label(desc,12,muted).apply { maxLines = 2 },-1)
        r.put(texts,0,-2,1f); r.space(10)
        val sw = Switch(this).apply {
            isChecked = get(); showText = false
            thumbTintList = android.content.res.ColorStateList(
                arrayOf(intArrayOf(android.R.attr.state_checked), intArrayOf()),
                intArrayOf(accent, Color.rgb(150,150,165)))
            trackTintList = android.content.res.ColorStateList(
                arrayOf(intArrayOf(android.R.attr.state_checked), intArrayOf()),
                intArrayOf(Color.argb(120,255,154,117), Color.rgb(62,63,78)))
            setOnCheckedChangeListener { _, on -> set(on) }
        }
        r.put(sw)
        r.setOnClickListener { sw.isChecked = !sw.isChecked }
        r.tag = sw
        return r
    }
    private fun actionRow(title: String, desc: String, click: () -> Unit): LinearLayout {
        val r = row(true).apply { background = box(panel,16)
            setPadding(dp(16),dp(13),dp(16),dp(13)); setOnClickListener { click() } }
        r.put(label(title,15,Color.WHITE,true),-1)
        r.put(label(desc,12,muted).apply { maxLines = 3 },-1)
        return r
    }
    private fun buildSettingsPage(): FrameLayout {
        val wrap = FrameLayout(this).apply { visibility = View.GONE
            setBackgroundColor(bg); layoutDirection = View.LAYOUT_DIRECTION_RTL; isClickable = true }
        val scroll = ScrollView(this).apply { isVerticalScrollBarEnabled = false }
        val col = row(true).apply { setPadding(dp(20),dp(14),dp(20),dp(28)) }
        val head = row()
        head.put(label("تنظیمات",24,Color.WHITE,true),0,-2,1f)
        head.put(label("بستن ✕",14,accent,true).apply {
            setPadding(dp(10),dp(8),dp(10),dp(8)); setOnClickListener { closeSettings() } })
        col.put(head,-1); col.space(18)
        val logRow = toggleRow("ارسال لاگ","فقط رفتار اکسپلور، سلیقه و خطاها برای بهتر شدن آپدیت‌ها فرستاده می‌شود؛ فایل صوتی یا مسیر آن ارسال نمی‌شود.",
            { Telemetry.enabled() }) { on -> Telemetry.setEnabled(on); render() }
        col.put(logRow,-1); col.space(10)
        val hpRow = toggleRow("مکث با قطع هدفون","هدفون سیمی یا بلوتوثی جدا شود آهنگ فوری مکث می‌کند",
            { profilePrefs().getBoolean("headphonePause",true) }) { on ->
            profilePrefs().edit().putBoolean("headphonePause",on).apply() }
        col.put(hpRow,-1); col.space(10)
        val syncRow = toggleRow("همگام‌سازی پروفایل",
            "بدون ثبت‌نام؛ سلیقه، لایک‌ها و تنظیمات با شناسه دستگاه روی سرور نوا ذخیره می‌شود. مسیر فایل آهنگ‌ها فرستاده نمی‌شود.",
            { Sync.enabled(this) }) { on -> Sync.setEnabled(this, on)
                if (on) Sync.syncAsync(this, tracks, signals) }
        col.put(syncRow,-1); col.space(10)
        lateinit var coverRow: LinearLayout
        fun coverText() = "کیفیت کاور: " + listOf("اقتصادی","معمولی","بالا")[profilePrefs().getInt("coverQuality",1)]
        coverRow = actionRow(coverText(),"برای عوض کردن بزن") {
            val q = (profilePrefs().getInt("coverQuality",1) + 1) % 3
            profilePrefs().edit().putInt("coverQuality",q).apply()
            (coverRow.getChildAt(0) as TextView).text = coverText(); toast("کیفیت کاور عوض شد") }
        col.put(coverRow,-1); col.space(18)
        col.put(label("بررسی کتابخانه",16,Color.WHITE,true),-1); col.space(8)
        fun statusText() = "فیلتر وضعیت: " + (lookupFilter?.label ?: "همه")
        fun durationText() = "مدت آهنگ: " + if (catalog.minSeconds == 0) "بدون محدودیت"
            else "بیش از " + faNum(catalog.minSeconds) + " ثانیه"
        fun sourceText() = "منبع تشخیص سبک: " + if (!catalog.enabled) "خاموش"
            else if (catalog.usePersian) "ترکیبی" else "فقط اپل"
        val lookupRow = actionRow(statusText(),"نمایش وضعیت دریافت اطلاعات در کتابخانه") { chooseStatus() }
        col.put(lookupRow,-1); col.space(10)
        val durationRow = actionRow(durationText(),"حداقل مدت برای بررسی آنلاین آهنگ") { chooseDuration() }
        col.put(durationRow,-1); col.space(10)
        val sourceRow = actionRow(sourceText(),"فقط عنوان و نام هنرمند؛ انتخاب منابع آنلاین یا خاموش") { onlineOptions() }
        col.put(sourceRow,-1); col.space(18)
        col.put(actionRow("پخش‌کننده پیش‌فرض آهنگ",
            "اندروید دسته جدا برای موسیقی ندارد؛ یک فایل MP3 را در فایل‌منیجر باز کن و نوا را با «همیشه» انتخاب کن. این دکمه تنظیمات «باز کردن به‌صورت پیش‌فرض» نوا را باز می‌کند.") {
            val opened = runCatching { startActivity(Intent(
                android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                Uri.parse("package:" + packageName))); true }.getOrDefault(false)
            if (!opened) toast("تنظیمات اپ باز نشد")
            else toast("«باز کردن به‌صورت پیش‌فرض» را بزن؛ اگر نبود، MP3 را از فایل‌منیجر با نوا باز کن")
        },-1); col.space(10)
        col.put(actionRow("بررسی آپدیت","نسخه تازه نوا را همین حالا چک کن") {
            Updater.check(this, true) { render() } },-1); col.space(18)
        val ver = runCatching { packageManager.getPackageInfo(packageName,0).versionName }.getOrDefault("")
        col.put(label("نوا نسخه $ver",13,muted),-1)
        scroll.addView(col,-1,-2)
        wrap.addView(scroll,-1,-1)
        settingsRefresh = {
            (logRow.tag as Switch).isChecked = Telemetry.enabled()
            (hpRow.tag as Switch).isChecked = profilePrefs().getBoolean("headphonePause",true)
            (syncRow.tag as Switch).isChecked = Sync.enabled(this)
            (coverRow.getChildAt(0) as TextView).text = coverText()
            (lookupRow.getChildAt(0) as TextView).text = statusText()
            (durationRow.getChildAt(0) as TextView).text = durationText()
            (sourceRow.getChildAt(0) as TextView).text = sourceText()
        }
        return wrap
    }
    private fun openSettings() {
        refreshSettings()
        settingsPage.visibility = View.VISIBLE; settingsPage.alpha = 0f
        settingsPage.translationX = -dp(36).toFloat()
        settingsPage.animate().alpha(1f).translationX(0f).setDuration(220).start()
    }
    private fun closeSettings() {
        settingsPage.animate().alpha(0f).translationX(-dp(24).toFloat()).setDuration(180)
            .withEndAction { settingsPage.visibility = View.GONE; settingsPage.alpha = 1f
                settingsPage.translationX = 0f }.start()
    }
    private fun updateLogoAnimation() {
        if (!::logoWave.isInitialized) return
        val loading = scanning || fetching || PlayerService.loading || PlayerService.buffering
        if (loading == logoLoading) return
        logoLoading = loading
        logoWave.animate().cancel()
        if (loading) {
            fun pulse() {
                if (!logoLoading || !logoWave.isAttachedToWindow) return
                logoWave.animate().scaleY(1.3f).setDuration(380)
                    .setInterpolator(android.view.animation.AccelerateDecelerateInterpolator())
                    .withEndAction {
                        if (!logoLoading) return@withEndAction
                        logoWave.animate().scaleY(0.78f).setDuration(380)
                            .setInterpolator(android.view.animation.AccelerateDecelerateInterpolator())
                            .withEndAction { pulse() }.start()
                    }.start()
            }
            pulse()
        } else {
            logoWave.animate().scaleY(1f).scaleX(1f).rotation(0f).setDuration(180).start()
        }
    }
    private fun refreshProfile() {
        if (!::profileName.isInitialized) return
        profileName.text = profilePrefs().getString("name","")?.ifBlank { null } ?: "کاربر نوا"
        val prof = runCatching { recentProfile(tracks, signals) }.getOrNull()
        val g = prof?.genres?.firstOrNull()?.first; val m = prof?.moods?.firstOrNull()?.first
        profileTaste.text = listOfNotNull(g,m).joinToString(" · ").ifBlank { "سلیقه‌ت در حال ساخته شدنه" }
        showProfilePhoto(profileAvatar, profilePrefs().getString("photo","").orEmpty())
        refreshSettings()
    }
    private fun openDrawer() {
        refreshProfile()
        drawer.visibility = View.VISIBLE; drawer.alpha = 0f
        drawerPanel.translationX = -dp(320).toFloat()
        drawer.animate().alpha(1f).setDuration(180).start()
        drawerPanel.animate().translationX(0f).setDuration(240)
            .setInterpolator(android.view.animation.DecelerateInterpolator()).start()
    }
    private fun closeDrawer() {
        drawerPanel.animate().translationX(-dp(320).toFloat()).setDuration(200).start()
        drawer.animate().alpha(0f).setDuration(200)
            .withEndAction { drawer.visibility = View.GONE; drawer.alpha = 1f }.start()
    }
    private fun pickProfilePhoto() {
        val i = Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
            type = "image/*"; addCategory(Intent.CATEGORY_OPENABLE)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION)
        }
        runCatching { startActivityForResult(i, 401) }
    }
    private fun showProfilePhoto(target: ImageView, photo: String) {
        // Do not allow an older image decode to overwrite a newer selection.
        if (target.tag == photo && target.drawable != null) return
        target.tag = photo
        target.setImageBitmap(Cover.placeholder("نوا","",300))
        if (photo.isBlank()) return
        io.execute {
            val bmp = runCatching {
                val uri = Uri.parse(photo)
                val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it,null,bounds) }
                var sample = 1
                while (maxOf(bounds.outWidth,bounds.outHeight) / sample > 640) sample *= 2
                val options = BitmapFactory.Options().apply { inSampleSize = sample }
                contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it,null,options) }
            }.getOrNull()
            handler.post {
                if (!isDestroyed && target.tag == photo && bmp != null) target.setImageBitmap(bmp)
            }
        }
    }

    private fun buildProfilePage(): FrameLayout {
        val wrap = FrameLayout(this).apply {
            visibility = View.GONE; setBackgroundColor(bg)
            layoutDirection = View.LAYOUT_DIRECTION_RTL
            isClickable = true; isFocusableInTouchMode = true
        }
        val scroll = ScrollView(this).apply {
            isFillViewport = true; isVerticalScrollBarEnabled = false
        }
        val col = row(true).apply { setPadding(dp(20),dp(14),dp(20),dp(28)) }
        val head = row()
        head.put(label("پروفایل",24,Color.WHITE,true),0,-2,1f)
        head.put(label("بازگشت ‹",14,accent,true).apply {
            gravity = Gravity.CENTER
            setPadding(dp(14),0,dp(14),0)
            background = box(panel,14)
            contentDescription = "بازگشت از پروفایل"
            setOnClickListener { closeProfile() }
        },-2,48)
        col.put(head,-1); col.space(9)
        col.put(label("نام و تصویر خودت را شخصی‌سازی کن",13,muted).apply {
            maxLines = 2
        },-1)
        col.space(20)
        val photoCard = row(true).apply {
            background = box(panel,24)
            setPadding(dp(20),dp(24),dp(20),dp(22))
            gravity = Gravity.CENTER_HORIZONTAL
        }
        val portrait = FrameLayout(this).apply {
            background = GradientDrawable().apply {
                setColor(Color.argb(40,255,154,117)); cornerRadius = dp(58).toFloat()
                setStroke(dp(2),accent)
            }
            setPadding(dp(4),dp(4),dp(4),dp(4))
        }
        profilePhotoPreview = art(52).apply {
            contentDescription = "عکس پروفایل"
            setOnClickListener { pickProfilePhoto() }
        }
        portrait.addView(profilePhotoPreview,-1,-1)
        photoCard.put(portrait,112,112); photoCard.space(14)
        photoCard.put(label("عکس پروفایل",16,Color.WHITE,true).apply {
            gravity = Gravity.CENTER
        },-1)
        photoCard.space(10)
        photoCard.put(label("انتخاب عکس",14,accent,true).apply {
            gravity = Gravity.CENTER
            setPadding(dp(18),0,dp(18),0)
            background = box(Color.argb(38,255,154,117),15)
            setOnClickListener { pickProfilePhoto() }
        },-2,48)
        col.put(photoCard,-1); col.space(14)
        val nameCard = row(true).apply {
            background = box(panel,20); setPadding(dp(16),dp(16),dp(16),dp(16))
        }
        nameCard.put(label("نام نمایشی",15,Color.WHITE,true),-1)
        nameCard.space(10)
        profileNameInput = EditText(this).apply {
            hint = "اسمت"
            setTextColor(Color.WHITE); setHintTextColor(muted)
            textSize = 16f; setSingleLine(true)
            inputType = android.text.InputType.TYPE_CLASS_TEXT or
                android.text.InputType.TYPE_TEXT_VARIATION_PERSON_NAME
            imeOptions = android.view.inputmethod.EditorInfo.IME_ACTION_DONE
            gravity = Gravity.RIGHT or Gravity.CENTER_VERTICAL
            textDirection = View.TEXT_DIRECTION_FIRST_STRONG
            background = GradientDrawable().apply {
                setColor(bg); cornerRadius = dp(14).toFloat()
                setStroke(dp(1),Color.rgb(65,66,81))
            }
            setPadding(dp(14),0,dp(14),0)
            contentDescription = "نام نمایشی پروفایل"
        }
        nameCard.put(profileNameInput,-1,56)
        col.put(nameCard,-1); col.space(20)
        col.put(label("ذخیره تغییرات",16,Color.rgb(31,21,20),true).apply {
            gravity = Gravity.CENTER; background = box(accent,17)
            setOnClickListener { saveProfile() }
        },-1,54)
        col.space(8)
        col.put(label("انصراف",14,muted,true).apply {
            gravity = Gravity.CENTER; setOnClickListener { closeProfile() }
        },-1,48)
        scroll.addView(col,-1,-2); wrap.addView(scroll,-1,-1)
        return wrap
    }

    private fun openProfile() {
        if (profilePage.visibility == View.VISIBLE) return
        closeDrawer()
        profileNameInput.setText(profilePrefs().getString("name","").orEmpty())
        profilePhotoDraft = profilePrefs().getString("photo","").orEmpty()
        showProfilePhoto(profilePhotoPreview,profilePhotoDraft)
        profilePage.animate().cancel()
        profilePage.visibility = View.VISIBLE
        profilePage.requestFocus()
        profilePage.alpha = 0f; profilePage.translationX = -dp(30).toFloat()
        profilePage.animate().alpha(1f).translationX(0f).setDuration(220).start()
    }

    private fun saveProfile() {
        val prefs = profilePrefs()
        val oldPhoto = prefs.getString("photo","").orEmpty()
        if (profilePhotoDraft != oldPhoto && profilePhotoDraft.isNotBlank()) {
            val kept = runCatching {
                contentResolver.takePersistableUriPermission(
                    Uri.parse(profilePhotoDraft), Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }.isSuccess
            if (!kept) {
                toast("امکان ذخیره این عکس نیست؛ عکس دیگری انتخاب کن")
                return
            }
        }
        prefs.edit().putString("name",profileNameInput.text.toString().trim())
            .putString("photo",profilePhotoDraft).apply()
        refreshProfile()
        closeProfile()
        toast("پروفایل ذخیره شد")
    }

    private fun closeProfile() {
        if (profilePage.visibility != View.VISIBLE) return
        (getSystemService(INPUT_METHOD_SERVICE) as android.view.inputmethod.InputMethodManager)
            .hideSoftInputFromWindow(profileNameInput.windowToken,0)
        profileNameInput.clearFocus()
        profilePage.animate().cancel()
        profilePage.animate().alpha(0f).translationX(-dp(24).toFloat()).setDuration(180)
            .withEndAction {
                profilePage.visibility = View.GONE; profilePage.alpha = 1f
                profilePage.translationX = 0f
            }.start()
    }

    private fun faNum(n: Int): String =
        n.toString().map { if (it.isDigit()) "۰۱۲۳۴۵۶۷۸۹"[it - '0'] else it }.joinToString("")
    private fun refreshPoints() {
        if (::pointsBadge.isInitialized) {
            val balance = Points.state?.balance ?: Points.cached(this)
            pointsBadge.text = if (balance > 999) faNum(999) + "+" else faNum(balance)
            pointsBadgeTouch.contentDescription = "موجودی " + faNum(balance) + " سکه؛ باز کردن گردونه شانس"
        }
        if (::wheelBalance.isInitialized)
            wheelBalance.text = "امتیاز تو: " + faNum(Points.state?.balance ?: Points.cached(this))
    }
    private fun buildWheelPage(): FrameLayout {
        val wrap = FrameLayout(this).apply { visibility = View.GONE
            setBackgroundColor(bg); layoutDirection = View.LAYOUT_DIRECTION_RTL; isClickable = true }
        val col = row(true).apply { gravity = Gravity.CENTER_HORIZONTAL
            setPadding(dp(24),dp(16),dp(24),dp(28)) }
        val head = row()
        head.put(label("گردونه شانس روزانه",24,Color.WHITE,true),0,-2,1f)
        head.put(label("بستن ✕",14,accent,true).apply {
            setPadding(dp(10),dp(8),dp(10),dp(8)); setOnClickListener { closeWheel() } })
        col.put(head,-1); col.space(6)
        wheelBalance = label("",16,Color.rgb(255,196,86),true).apply { gravity = Gravity.CENTER }
        col.put(wheelBalance,-1); col.space(14)
        wheelView = WheelView(this)
        col.put(wheelView,320,320); col.space(18)
        wheelStatus = label("",15,muted).apply { gravity = Gravity.CENTER; maxLines = 2 }
        col.put(wheelStatus,-1); col.space(16)
        spinButton = label("بچرخون 🎡",17,bg,true).apply {
            gravity = Gravity.CENTER; background = box(accent,26)
            setPadding(dp(34),dp(14),dp(34),dp(14)); setOnClickListener { spinWheel() }
        }
        col.put(spinButton); col.space(12)
        col.put(label("هر روز یک بار؛ نیمه‌شب به وقت تهران از نو می‌شه.",12,muted).apply {
            gravity = Gravity.CENTER },-1)
        wrap.addView(col,-1,-1)
        return wrap
    }
    private fun openWheel() {
        refreshPoints(); refreshWheel()
        wheelPage.visibility = View.VISIBLE; wheelPage.alpha = 0f
        wheelPage.animate().alpha(1f).setDuration(200).start()
        handler.removeCallbacks(wheelTick); handler.post(wheelTick)
        Points.fetch(this) { handler.post { if (!isDestroyed) { refreshPoints(); refreshWheel() } } }
    }
    private fun closeWheel() {
        handler.removeCallbacks(wheelTick)
        wheelPage.animate().alpha(0f).setDuration(180)
            .withEndAction { wheelPage.visibility = View.GONE; wheelPage.alpha = 1f }.start()
    }
    private fun refreshWheel() {
        if (!::wheelStatus.isInitialized || wheelSpinning) return
        refreshPoints()
        val st = Points.state
        when {
            st == null -> { wheelStatus.text = "در حال گرفتن امتیاز از سرور…"; spinButton.alpha = 0.5f }
            st.canSpin -> { wheelStatus.text = "شانس امروزت آماده‌ست!"; spinButton.alpha = 1f
                spinButton.text = "بچرخون 🎡" }
            else -> {
                val ms = Points.remainingMs(); val sec = ms / 1000
                wheelStatus.text = "شانس امروز رو زدی؛ بعدی تا " +
                    faNum((sec/3600).toInt()) + ":" + faNum(((sec%3600)/60).toInt()).padStart(2,'۰') +
                    ":" + faNum((sec%60).toInt()).padStart(2,'۰') + " دیگه"
                spinButton.alpha = 0.45f; spinButton.text = "فردا دوباره بیا"
            }
        }
    }
    private fun spinWheel() {
        val st = Points.state
        if (wheelSpinning || st == null || !st.canSpin) return
        wheelSpinning = true; spinButton.alpha = 0.5f
        wheelStatus.text = "داره می‌چرخه…"
        Points.spin(this) { result ->
            handler.post {
                if (isDestroyed) return@post
                if (result == null || result.segment < 0) {
                    wheelSpinning = false
                    wheelStatus.text = "ارتباط با سرور نشد؛ دوباره تلاش کن."
                    Points.fetch(this) { handler.post { refreshPoints(); refreshWheel() } }
                    return@post
                }
                val target = -(result.segment * 45f + 22.5f)
                val from = wheelView.rotationDeg
                var delta = (target - from) % 360f; if (delta < 0) delta += 360f
                val to = from + 360f * 5 + delta
                android.animation.ValueAnimator.ofFloat(from, to).apply {
                    duration = 4600
                    interpolator = android.view.animation.DecelerateInterpolator(1.6f)
                    addUpdateListener { wheelView.rotationDeg = it.animatedValue as Float }
                    addListener(object : android.animation.AnimatorListenerAdapter() {
                        override fun onAnimationEnd(a: android.animation.Animator) {
                            wheelSpinning = false
                            refreshPoints()
                            wheelStatus.text = if (result.reward > 0)
                                "🎉 " + faNum(result.reward) + " امتیاز بردی!" else "امروز امتیازی نیومد."
                            wheelStatus.scaleX = 0.7f; wheelStatus.scaleY = 0.7f
                            wheelStatus.animate().scaleX(1.15f).scaleY(1.15f).setDuration(260)
                                .withEndAction { wheelStatus.animate().scaleX(1f).scaleY(1f)
                                    .setDuration(180).start() }.start()
                            pointsBadge.animate().scaleX(1.35f).scaleY(1.35f).setDuration(240)
                                .withEndAction { pointsBadge.animate().scaleX(1f).scaleY(1f)
                                    .setDuration(200).start() }.start()
                            handler.postDelayed({ refreshWheel() }, 1600)
                            Telemetry.log("wheel_spin", JSONObject().put("reward", result.reward)
                                .put("balance", result.balance))
                        }
                    })
                    start()
                }
            }
        }
    }
    private fun buildUi() {
        val root = FrameLayout(this).apply { setBackgroundColor(bg); layoutDirection = View.LAYOUT_DIRECTION_RTL }
        val main = row(true)
        val head = row().apply { setPadding(dp(16),dp(5),dp(16),dp(1)) }
        val titles = row(true).apply { setPadding(dp(8),0,0,0) }
        heading = label("",27,Color.WHITE,true)
        tasteText = label("",13,muted)
        titles.put(heading,-1)
        titles.put(tasteText,-1)
        // Classification replaces (rather than adds to) the library subtitle.
        // User prefers a text-only progress subtitle, with retry on error.
        classificationBox = row().apply {
            visibility = View.GONE
            gravity = Gravity.CENTER_VERTICAL
            minimumHeight = dp(20)
        }
        classificationText = label("",12,muted).apply {
            includeFontPadding = false
        }
        classificationBox.put(classificationText,0,-2,1f)
        classificationRetry = label("تلاش دوباره",11,accent,true).apply {
            visibility = View.GONE
            gravity = Gravity.CENTER
            includeFontPadding = false
            minimumHeight = dp(36)
            minWidth = dp(56)
            setPadding(dp(4),0,dp(4),0)
            isFocusable = true
            setOnClickListener { retryClassification() }
        }
        classificationBox.put(classificationRetry)
        titles.put(classificationBox,-1)
        head.put(titles,0,-2,1f)
        // Keep the logo in a single header row; the balance is an attached badge.
        val logo = FrameLayout(this).apply {
            clipChildren = false; clipToPadding = false
            minimumHeight = dp(56)
        }
        val logoTop = row().apply {
            gravity = Gravity.CENTER_VERTICAL; isClickable = true; isFocusable = true
            contentDescription = "منوی نوا"
            setOnClickListener {
                animate().cancel()
                animate().scaleX(0.82f).scaleY(0.82f).rotation(-6f).setDuration(110)
                    .withEndAction { animate().scaleX(1f).scaleY(1f).rotation(0f).setDuration(260)
                        .setInterpolator(android.view.animation.OvershootInterpolator(2.4f)).start() }.start()
                openDrawer()
            }
        }
        logoTop.put(label("نوا",21,accent,true)); logoTop.space(6)
        logoWave = icon("wave","",accent,28)
        logoTop.put(logoWave,30,44)
        logo.addView(logoTop,FrameLayout.LayoutParams(-2,dp(56),Gravity.RIGHT or Gravity.CENTER_VERTICAL).apply {
            leftMargin = dp(24)
        })
        // Notification-like badge overlapping the wave's lower corner.
        // The circular pill is visually compact, but its separate hit target is 48dp.
        pointsBadge = label("۰",13,bg,true).apply {
            gravity = Gravity.CENTER
            minWidth = dp(28); minHeight = dp(24)
            background = GradientDrawable().apply {
                setColor(Color.rgb(255,196,86)); cornerRadius = dp(14).toFloat()
                setStroke(dp(2),bg)
            }
            setPadding(dp(7),0,dp(7),0)
            importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
        }
        pointsBadgeTouch = FrameLayout(this).apply {
            minimumWidth = dp(48); minimumHeight = dp(48)
            isFocusable = true
            addView(pointsBadge,FrameLayout.LayoutParams(-2,-2,Gravity.BOTTOM or Gravity.LEFT))
            setOnClickListener { openWheel() }
        }
        logo.addView(pointsBadgeTouch,FrameLayout.LayoutParams(-2,dp(48),Gravity.BOTTOM or Gravity.LEFT))
        refreshPoints()
        // logo is static when idle; it animates only while loading / on click
        head.put(logo)
        main.put(head,-1)
        filters = row().apply { setPadding(dp(16),0,dp(16),0) }
        filtersBar = HorizontalScrollView(this).apply {
            isHorizontalScrollBarEnabled = false; addView(filters)
        }
        main.put(filtersBar,-1,44)
        exploreBox = row(true).apply { visibility = View.GONE }
        buildExploreBox()
        main.put(exploreBox,-1)
        gateBox = row(true).apply {
            visibility = View.GONE; gravity = Gravity.CENTER
            setPadding(dp(28),dp(36),dp(28),dp(28))
        }
        gateBox.put(icon("wave","",accent,44),64,64)
        gateBox.put(label("اول نوا رو آپدیت کن",21,Color.WHITE,true))
        gateText = label("",14,muted).apply { gravity = Gravity.CENTER }
        gateBox.put(gateText,-1)
        gateBox.space(14)
        gateBox.put(label("دانلود و نصب آپدیت",15,bg,true).apply {
            gravity = Gravity.CENTER; background = box(accent,24)
            setPadding(dp(26),dp(13),dp(26),dp(13))
            setOnClickListener { Updater.startUpdate(this@MainActivity) }
        })
        gateBox.space(10)
        gateBox.put(label("آهنگ‌های گوشی و پخش همیشه کار می‌کنن؛ فقط اکسپلور تا آپدیت بسته‌ست.",12,muted).apply { gravity = Gravity.CENTER })
        main.put(gateBox,-1)
        skeletonBox = row(true).apply {
            visibility = View.GONE; setPadding(dp(20), dp(14), dp(20), dp(8))
        }
        skeletonText = label("در حال چیدن آهنگ‌ها بر اساس سلیقه‌ت…", 15, Color.WHITE, true)
        skeletonBox.put(skeletonText, -1)
        skeletonWave = WaveformView(this).apply { setTrack("skeleton"); setState(true, false) }
        skeletonBox.put(skeletonWave, -1, 54)
        repeat(5) {
            val r = row().apply { setPadding(0, dp(8), 0, dp(8)) }
            r.put(View(this).apply { background = box(panel, 14) }, 56, 56); r.space(12)
            val lines = row(true)
            lines.put(View(this).apply { background = box(panel, 8) }, 170, 16); lines.space(8)
            lines.put(View(this).apply { background = box(Color.rgb(26,27,38), 8) }, 110, 13)
            r.put(lines, 0, -2, 1f)
            skeletonRows.add(r); skeletonBox.put(r, -1)
        }
        main.put(skeletonBox, -1)
        list = object : ListView(this) {
            private var origin = 0f
            private var pulling = false
            override fun onTouchEvent(event: MotionEvent): Boolean {
                val distance = event.y - origin
                when(event.actionMasked) {
                    MotionEvent.ACTION_DOWN -> { origin = event.y; pulling = !canScrollVertically(-1) }
                    MotionEvent.ACTION_MOVE -> if (pulling) {
                        if (distance < -dp(6) || canScrollVertically(-1)) pulling = false
                        else if (distance > dp(12)) {
                            translationY = (distance * 0.32f).coerceAtMost(dp(45).toFloat())
                            tasteText.text = if (distance > dp(78)) "برای تازه‌سازی رها کن" else "برای تازه‌سازی پایین بکش"
                        }
                    }
                    MotionEvent.ACTION_UP,MotionEvent.ACTION_CANCEL -> {
                        val refresh = pulling && distance > dp(78) && event.actionMasked == MotionEvent.ACTION_UP
                        animate().translationY(0f).setDuration(160).start()
                        if (refresh) { if (tab == 0) scan(true) else explore() }
                        status()
                        pulling = false
                    }
                }
                return super.onTouchEvent(event)
            }
        }.apply {
            divider = null; isVerticalScrollBarEnabled = false
            adapter = this@MainActivity.adapter
            setOnScrollListener(object: AbsListView.OnScrollListener {
                override fun onScrollStateChanged(view: AbsListView, state: Int) {}
                override fun onScroll(view: AbsListView, first: Int, visible: Int, total: Int) {
                    if (tab == 1 && total > 0 && visible > 0 && first + visible >= total-5 && autoMore && !fetching) {
                        scheduleMore()
                    }
                }
            })
            setOnItemLongClickListener { _,_,index,_ ->
                val item = this@MainActivity.adapter.items.getOrNull(index)
                if (item != null && !item.isPreview) { confirmDelete(item); true } else false
            }
            setOnItemClickListener { _,_,index,_ ->
                val nowClick = System.currentTimeMillis()
                if (nowClick - lastItemClickAt < 400) return@setOnItemClickListener
                lastItemClickAt = nowClick
                if (index !in this@MainActivity.adapter.items.indices) return@setOnItemClickListener
                this@MainActivity.adapter.items.getOrNull(index)
                    ?.takeIf { it.isPreview }?.let { signals.recordKnown(it) }
                exploreQueueActive = tab == 1
                PlayerService.queue = this@MainActivity.adapter.items
                startService(Intent(context,PlayerService::class.java).setAction("play_at").putExtra("i",index))
                open(true)
            }
        }
        main.put(list,-1,0,1f)
        miniBar = row().apply {
            background = box(panel,20); setPadding(dp(5),dp(9),dp(10),dp(9))
            setOnClickListener { open(true) }; visibility = View.GONE
            // swipe left = next, swipe right = previous (same as player);
            // tap still opens; play/next buttons are clickable children and
            // consume their own touches before this listener ever sees them
            var downX = 0f; var downY = 0f; var dragging = false; var swiping = false
            setOnTouchListener { v, e ->
                when (e.actionMasked) {
                    MotionEvent.ACTION_DOWN -> {
                        downX = e.rawX; downY = e.rawY; dragging = false
                        animate().cancel(); translationX = 0f; alpha = 1f; false
                    }
                    MotionEvent.ACTION_MOVE -> {
                        val dx = e.rawX - downX; val dy = e.rawY - downY
                        if (!dragging && abs(dx) > dp(14) && abs(dx) > abs(dy) * 1.4f) dragging = true
                        if (dragging) {
                            translationX = dx * 0.82f
                            alpha = 1f - (abs(dx) / width.coerceAtLeast(1)).coerceAtMost(0.45f)
                            true
                        } else false
                    }
                    MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                        val dx = e.rawX - downX
                        if (dragging && e.actionMasked == MotionEvent.ACTION_UP && abs(dx) > dp(56) && !swiping) {
                            swiping = true
                            val dir = if (dx < 0) -1f else 1f
                            animate().translationX(dir * width * 0.72f).alpha(0f).setDuration(150)
                                .withEndAction {
                                    send(if (dx < 0) "next" else "previous_track")
                                    translationX = -dir * width * 0.45f
                                    animate().translationX(0f).alpha(1f).setDuration(220)
                                        .setInterpolator(android.view.animation.DecelerateInterpolator())
                                        .withEndAction { swiping = false }.start()
                                }.start()
                            dragging = false; true
                        } else if (dragging) {
                            dragging = false
                            animate().translationX(0f).alpha(1f).setDuration(190)
                                .setInterpolator(android.view.animation.DecelerateInterpolator()).start()
                            true
                        } else false
                    }
                    else -> false
                }
            }
        }
        miniArt = art(13); miniBar.put(miniArt,48,48); miniBar.space(12)
        miniTitle = label("",15,Color.WHITE,true); miniArtist = label("",12,muted)
        miniBar.put(row(true).apply { put(miniTitle,-1); put(miniArtist,-1) },0,-2,1f)
        miniPlay = icon("play","پخش",accent,26) { send("toggle") }
        miniBar.put(miniPlay,48,48)
        miniBar.put(icon("next","بعدی",Color.WHITE) { send("next") },46,48)
        main.put(FrameLayout(this).apply {
            setPadding(dp(12),dp(4),dp(12),0); addView(miniBar,-1,-2)
        },-1)
        val bottom = row()
        listOf("آهنگ‌ها","اکسپلور").forEachIndexed { index, text ->
            val g = icon(if(index == 0) "library" else "compass","")
            val title = label(text,14,muted,true)
            nav.add(g to title)
            bottom.put(row().apply {
                gravity = Gravity.CENTER
                put(g,32,44); space(4); put(title)
                setOnClickListener {
                    if (tab == index) { if (adapter.count > 0) list.smoothScrollToPosition(0) }
                    else { tab = index; render(true) }
                    if (index == 1) Updater.check(this@MainActivity) { req ->
                        if (!req && suggestions.isEmpty()) explore() else render() }
                }
            },0,62,1f)
        }
        main.put(bottom,-1)
        root.addView(main,-1,-1)
        drawer = buildDrawer()
        root.addView(drawer,-1,-1)
        profilePage = buildProfilePage()
        root.addView(profilePage,-1,-1)
        settingsPage = buildSettingsPage()
        root.addView(settingsPage,-1,-1)
        wheelPage = buildWheelPage()
        root.addView(wheelPage,-1,-1)
        Points.fetch(this) { handler.post { if (!isDestroyed) refreshPoints() } }
        searchOverlay = buildSearchOverlay()
        root.addView(searchOverlay,-1,-1)
        fun bgLayer() = ImageView(this).apply {
            scaleType = ImageView.ScaleType.CENTER_CROP
            visibility = View.GONE
        }
        npBg = bgLayer(); npBgNext = bgLayer().apply { alpha = 0f }
        npShade = View(this).apply {
            visibility = View.GONE
            background = GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM,
                intArrayOf(Color.argb(70, 8, 8, 14), Color.argb(120, 8, 8, 14),
                    Color.argb(215, 10, 10, 16), Color.rgb(12, 12, 18)))
        }
        root.addView(npBg,-1,-1); root.addView(npBgNext,-1,-1); root.addView(npShade,-1,-1)
        nowPlaying = player()
        root.addView(nowPlaying,-1,-1)
        setContentView(root)
        root.setOnApplyWindowInsetsListener { _, insets ->
            val top = insets.systemWindowInsetTop; val bottom = insets.systemWindowInsetBottom
            main.setPadding(0, top, 0, bottom)
            searchOverlay.setPadding(dp(16), top + dp(10), dp(16), bottom)
            drawerPanel.setPadding(dp(20), top + dp(18), dp(20), bottom + dp(18))
            profilePage.setPadding(0, top, 0, bottom)
            settingsPage.setPadding(0, top, 0, bottom)
            wheelPage.setPadding(0, top, 0, bottom)
            nowPlaying.setPadding(dp(16), top, dp(16), bottom + dp(12))
            insets
        }
        root.requestApplyInsets()
        render()
    }
    private fun refreshSkeleton() {
        if (!::skeletonBox.isInitialized) return
        val show = tab == 1 && !Updater.updateRequired && fetching && suggestions.isEmpty()
        if (show && skeletonBox.visibility != View.VISIBLE) {
            skeletonText.text = if (activePhase.isNotEmpty())
                "در حال ساختن پلی‌لیست «$activePhase»…" else "در حال چیدن آهنگ‌ها بر اساس سلیقه‌ت…"
            skeletonBox.visibility = View.VISIBLE
            skeletonBox.alpha = 0f; skeletonBox.translationY = dp(14).toFloat()
            skeletonBox.animate().alpha(1f).translationY(0f).setDuration(260).start()
            skeletonWave.setState(true, false)
            skeletonRows.forEachIndexed { i, r ->
                r.animate().cancel(); r.alpha = 0.35f
                r.animate().alpha(0.9f).setStartDelay(i * 130L).setDuration(520)
                    .withEndAction {
                        if (skeletonBox.visibility == View.VISIBLE)
                            r.animate().alpha(0.35f).setDuration(520).start()
                    }.start()
            }
            // keep shimmering while fetching
            handler.postDelayed({ if (skeletonBox.visibility == View.VISIBLE) refreshSkeletonPulse() }, 1100)
        } else if (!show && skeletonBox.visibility == View.VISIBLE) {
            skeletonWave.setState(false, false)
            skeletonBox.animate().alpha(0f).setDuration(180)
                .withEndAction { skeletonBox.visibility = View.GONE; skeletonBox.alpha = 1f }.start()
            list.alpha = 0f; list.translationY = dp(12).toFloat()
            list.animate().alpha(1f).translationY(0f).setDuration(300).start()
        }
        list.visibility = if (show) View.GONE else View.VISIBLE
    }
    private fun refreshSkeletonPulse() {
        if (skeletonBox.visibility != View.VISIBLE) return
        skeletonRows.forEachIndexed { i, r ->
            r.animate().cancel()
            r.animate().alpha(0.9f).setStartDelay(i * 130L).setDuration(520)
                .withEndAction { r.animate().alpha(0.35f).setDuration(520).start() }.start()
        }
        handler.postDelayed({ refreshSkeletonPulse() }, 1150)
    }
    private fun classificationProgress(): CatalogProgress {
        if (stateTotalsFor !== states) {
            stateTotals = states.values.groupingBy { it }.eachCount()
            stateTotalsFor = states
        }
        return CatalogProgress.from(stateTotals)
    }

    private fun updateClassificationProgress(progress: CatalogProgress) {
        if (!::classificationBox.isInitialized) return
        val show = tab == 0 && (scanning || (catalog.enabled && progress.total > 0 && (!progress.complete || retryingLookup)))
        classificationBox.visibility = if (show) View.VISIBLE else View.GONE
        tasteText.visibility = if (show) View.GONE else View.VISIBLE
        if (!show) return
        val needsRetry = !scanning && !retryingLookup && progress.needsRetry
        classificationRetry.visibility = if (needsRetry) View.VISIBLE else View.GONE
        val percent = faNum(progress.percent) + "٪"
        classificationText.text = when {
            scanning -> "خواندن کتابخانه…"
            retryingLookup -> "$percent · بازبینی"
            needsRetry -> "$percent · خطا"
            else -> "$percent · تشخیص سبک"
        }
        classificationText.contentDescription = when {
            scanning -> "در حال خواندن کتابخانه"
            retryingLookup -> "آماده‌سازی دوبارهٔ بررسی؛ $percent بررسی شد"
            needsRetry -> "خطا در اتصال؛ $percent بررسی شد"
            else -> "پیشرفت تشخیص سبک آهنگ‌ها، $percent"
        }
    }

    private fun status() {
        updateLogoAnimation()
        refreshSkeleton()
        val progress = classificationProgress()
        updateClassificationProgress(progress)
        tasteText.text = when {
            tab == 1 && Updater.updateRequired -> "برای اکسپلور اول آپدیت کن"
            tab == 1 && fetching && loadingMore -> "در حال گرفتن آهنگ‌های بیشتر…"
            tab == 1 && exhausted -> "پیشنهاد تازه‌ای نمانده، دوباره تازه‌سازی کن"
            tab == 1 && feedError -> "برای ادامه روی «تلاش دوباره» بزن"
            tab == 1 && fetching -> "در حال یافتن پیشنهادهای تازه…"
            tab == 1 && suggestions.isEmpty() -> "برای تلاش دوباره پایین بکش"
            tab == 1 && searchMode -> "نتیجه جست‌وجو"
            tab == 1 && activePhase.isNotEmpty() -> "پلی‌لیست بی‌نهایت «$activePhase»"
            tab == 1 -> exploreStyle.ifBlank { "بر اساس پخش‌ها و آهنگ‌های اخیر" }
            scanning -> "در حال بررسی آهنگ‌ها…"
            !hasAudio() && tracks.isEmpty() -> "برای دسترسی به آهنگ‌ها پایین بکش"
            tracks.isEmpty() -> "هنوز آهنگی اینجا نیست"
            catalog.enabled && progress.complete && !retryingLookup -> faNum(tracks.size) + " آهنگ · بررسی انجام شد"
            else -> faNum(tracks.size) + " آهنگ"
        }
    }
    /** Lookup completions arrive in bursts; rebuilding chips/list each
        time was main-thread churn. Coalesce to at most ~3 renders/sec. */
    private fun queueRender() {
        if (renderQueued) return
        renderQueued = true
        handler.postDelayed({ renderQueued = false; if (!isDestroyed) render() }, 350)
    }
    private var lastTab = -1
    private var chipSignature = ""
    private var lastItemClickAt = 0L
    private var shownErrorKey: String? = null
    private fun render(reset: Boolean = false) {
        heading.text = if (tab == 0) "کتابخانه" else "برای تو"
        nav.forEachIndexed { index, (g,t) ->
            g.ink = if (index == tab) accent else muted
            g.invalidate(); t.setTextColor(g.ink)
        }
        val all = if (tab == 0) tracks else if (Updater.updateRequired) emptyList()
            else suggestions.map { it.track }
        val facets = if (tab == 0) LibraryFilters.choices(all.map { it.tags }, filter) else emptyList()
        val chosen = facets.firstOrNull { it.key == filter }
        if (tab == 0 && chosen == null) filter = ""
        adapter.items = if (tab == 1) all else all.filter {
            (lookupFilter == null || states[it.key] == lookupFilter) &&
                (!likedOnly || signals.isLiked(it.key)) && (chosen == null || chosen.matches(it.tags))
        }
        val chipSig = "$tab|${facets.joinToString(",") { it.key }}|$filter|$likedOnly|" +
            "${lookupFilter?.name}|$feedError"
        val rebuildChips = chipSig != chipSignature
        if (rebuildChips) { chipSignature = chipSig; filters.removeAllViews() }
        fun chip(text: String, active: Boolean, click: () -> Unit) {
            val item = label(text,13,if(active) bg else Color.WHITE,true).apply {
                setPadding(dp(14),0,dp(14),0); background = box(if(active) accent else panel,20)
                isSelected = active
                contentDescription = if (active) "$text، انتخاب‌شده" else text
                setOnClickListener { click() }
            }
            filters.put(item,-2,36); filters.space(8)
        }
        if (rebuildChips && tab == 0) {
            chip("همه",!likedOnly && filter.isEmpty() && lookupFilter == null) {
                lookupFilter = null; filter = ""; likedOnly = false; render(true)
            }
            chip("محبوب‌ها",likedOnly) {
                lookupFilter = null; filter = ""; likedOnly = !likedOnly; render(true)
            }
            facets.forEach { facet ->
                chip(facet.title,facet.key == filter) {
                    lookupFilter = null
                    filter = if (filter == facet.key) "" else facet.key
                    likedOnly = false; render(true)
                }
            }
        } else if (rebuildChips && feedError) {
            chip("تلاش دوباره",false) { explore(true) }
        }
        if (lastTab != tab || (tab == 0 && reset && filter.isEmpty())) {
            lastTab = tab
            val scroller = filters.parent as HorizontalScrollView
            scroller.post { scroller.scrollTo(filters.width,0) }
        }
        // in explore the chip row is empty: its 52dp was the big blank
        // gap above the search box in the screenshot
        if (::filtersBar.isInitialized)
            filtersBar.visibility = if (tab == 1 && !feedError) View.GONE else View.VISIBLE
        val gated = tab == 1 && Updater.updateRequired
        if (::gateBox.isInitialized) {
            gateBox.visibility = if (gated) View.VISIBLE else View.GONE
            if (gated) gateText.text = "نسخه ${Updater.remoteName} آماده‌ست" +
                if (Updater.remoteNotes.isNotBlank()) "\n${Updater.remoteNotes}" else ""
            if (gated) { exploreBox.visibility = View.GONE; skeletonBox.visibility = View.GONE }
        }
        refreshExploreBox()
        if (gated) exploreBox.visibility = View.GONE
        status()
        adapter.notifyDataSetChanged()
        if (reset && adapter.count > 0) list.setSelection(0)
    }
    private fun ratingButtons(like: Glyph, dislike: Glyph, t: Track) {
        val rating = signals.rating(t.key)
        like.set(if (rating > 0) "liked" else "like", if (rating > 0) accent else muted,
            if (rating > 0) "برداشتن لایک" else "لایک")
        dislike.set(if (rating < 0) "disliked" else "dislike",
            if (rating < 0) Color.rgb(255, 107, 107) else muted,
            if (rating < 0) "برداشتن دیسلایک" else "دیسلایک")
        fun press(g: Glyph, value: Int) {
            g.setOnClickListener {
                val now = if (signals.rating(t.key) == value) 0 else value
                signals.setRating(t.key, now)
                if (now > 0 && t.isPreview) signals.recordKnown(t)
                // animated fill/unfill pop
                g.animate().cancel(); g.scaleX = 0.6f; g.scaleY = 0.6f
                g.animate().scaleX(1.25f).scaleY(1.25f).setDuration(140)
                    .withEndAction { g.animate().scaleX(1f).scaleY(1f).setDuration(120).start() }.start()
                if (value < 0) signals.bumpArtistDislike(t.artist, if (now < 0) 1.0 else -1.0)
                Telemetry.log(when (now) { 1 -> "like"; -1 -> "dislike"; else -> "unrate" },
                    Telemetry.track(t))
                Telemetry.flush()
                g.scaleX = 0.72f; g.scaleY = 0.72f
                g.animate().scaleX(1f).scaleY(1f).setDuration(200)
                    .setInterpolator(android.view.animation.OvershootInterpolator(2.2f)).start()
                if (now < 0 && t.isPreview) {
                    suggestions = suggestions.filterNot { it.track.key == t.key }
                }
                render()
                PlayerService.current?.let { cur ->
                    val curTrack = tracks.firstOrNull { it.key == cur.key } ?: cur
                    ratingButtons(npLike, npDislike, curTrack)
                }
            }
        }
        press(like, 1); press(dislike, -1)
    }
    private inner class SongRow : LinearLayout(this@MainActivity) {
        val cover = art(13)
        val title = label("",16,Color.WHITE,true)
        val artist = label("",13,muted)
        val time = label("",12,muted)
        val lookup = label("",10,muted)
        val metaBox = row(true).apply { gravity = Gravity.CENTER }
        val like = icon("like","لایک",muted,20)
        val dislike = icon("dislike","دیسلایک",muted,20)
        val download = icon("download","دانلود",accent)
        val close = icon("close","حذف پیشنهاد",muted,18)
        init {
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(8),dp(6),dp(16),dp(6))
            put(cover,50,50); space(10)
            put(row(true).apply { put(title,-1); space(2); put(artist,-1) },0,-2,1f)
            space(5)
            time.gravity = Gravity.CENTER; lookup.gravity = Gravity.CENTER
            metaBox.put(time,-1); metaBox.put(lookup,-1)
            put(metaBox,if (resources.configuration.screenWidthDp < 360) 54 else 67,-2)
            put(download,40,48); put(like,40,48); put(close,36,48)
        }
    }
    private inner class Songs : BaseAdapter() {
        var items = emptyList<Track>()
        override fun getCount() = items.size
        override fun getItem(i:Int) = items.getOrNull(i)
        override fun getItemId(i:Int) = items.getOrNull(i)?.id ?: AdapterView.INVALID_ROW_ID
        override fun getView(i:Int,old:View?,parent:ViewGroup):View {
            val r = old as? SongRow ?: SongRow()
            val t = items.getOrNull(i) ?: return View(this@MainActivity)
            if (t.isPreview && i >= items.size - 6) scheduleMore()
            val active = t.key == PlayerService.current?.key
            r.title.text = t.title
            r.title.setTextColor(if(active) accent else Color.WHITE)
            r.artist.text = (if (t.isPreview && resources.configuration.screenWidthDp < 360) listOf(t.artist) else listOf(t.artist,t.tags.genre)).distinct().filter { it != "نامشخص" }.joinToString("  ·  ").ifBlank { "هنرمند نامشخص" }
            r.metaBox.visibility = if (t.isPreview) View.GONE else View.VISIBLE
            r.time.text = if(t.isPreview || t.durationMs<=0) "" else clock(t.durationMs)
            val state = states[t.key]
            r.lookup.visibility = if (t.isPreview || state == null) View.GONE else View.VISIBLE
            r.lookup.text = state?.label
            r.lookup.setTextColor(when(state) {
                LookupState.ARTIST -> Color.rgb(174,184,255)
                LookupState.FOUND, LookupState.BOTH, LookupState.INDEX -> Color.rgb(115,222,177)
                LookupState.SEARCHING -> accent
                else -> muted
            })
            r.download.visibility = if(t.isPreview) View.VISIBLE else View.GONE
            r.close.set(if (t.isPreview) "close" else "more",muted,
                if (t.isPreview) "حذف پیشنهاد" else "گزینه‌های " + t.title)
            r.download.contentDescription = "دانلود " + t.title
            r.download.setOnClickListener { showDownload(t) }
            r.close.setOnClickListener {
                if (!t.isPreview) {
                    PopupMenu(this@MainActivity,r.close).apply {
                        menu.add("حذف از گوشی")
                        setOnMenuItemClickListener { confirmDelete(t); true }
                        show()
                    }
                    return@setOnClickListener
                }
                signals.bump(t.key,"dismiss")
                Telemetry.log("dismiss", Telemetry.track(t))
                suggestions = suggestions.filterNot { it.track.key == t.key }; render()
            }
            // library: pretty like only (animated fill/unfill, for playlists)
            // explore list: no like/dislike icons at all
            r.like.visibility = if (t.isPreview) View.GONE else View.VISIBLE
            if (!t.isPreview) ratingButtons(r.like,r.dislike,t)
            loadArt(t,r.cover,true,dp(168))
            return r
        }
    }
    private fun send(action: String) = startService(Intent(this,PlayerService::class.java).setAction(action))
    private var direction = 0
    private var shownKey: String? = null
    private fun settleCover() {
        npArt.animate().cancel()
        npArt.animate().translationX(0f).translationY(0f).alpha(1f)
            .setDuration(240).setInterpolator(android.view.animation.DecelerateInterpolator()).start()
    }
    private fun slide(action: String, axis: Int) {
        direction = axis
        npArt.animate().cancel()
        val distance = npArt.width.toFloat()
        npArt.animate().translationX(if (axis == 2) 0f else axis*distance)
            .translationY(if (axis == 2) -distance else 0f).alpha(0f).setDuration(145)
            .withEndAction {
                send(action)
                handler.postDelayed({ if (direction == axis) { direction = 0; settleCover() } },650)
            }.start()
    }
    private fun enterCover(t: Track) {
        if (shownKey != null && nowPlaying.visibility == View.VISIBLE && (shownKey != t.key || direction != 0)) {
            val axis = if (direction == 0) -1 else direction
            npArt.animate().cancel()
            npArt.translationX = if (axis == 2) 0f else -axis*npArt.width.toFloat()
            npArt.translationY = if (axis == 2) npArt.height.toFloat() else 0f
            npArt.alpha = 0.3f
            settleCover()
            listOf(npTitle,npArtist).forEach {
                it.alpha = 0.1f
                it.translationY = dp(12).toFloat()
                it.animate().translationY(0f).alpha(1f).setDuration(250).start()
            }
        }
        direction = 0
        shownKey = t.key
    }
    private fun player(): LinearLayout {
        val sheet = object: LinearLayout(this) {
            private var x0 = 0f
            private var y0 = 0f
            private var skip = false
            override fun dispatchTouchEvent(e: MotionEvent): Boolean {
                if (e.actionMasked == MotionEvent.ACTION_DOWN) {
                    x0 = e.x; y0 = e.y
                    direction = 0; npArt.animate().cancel()
                    val bounds = Rect()
                    skip = npSeek.getGlobalVisibleRect(bounds) && bounds.contains(e.rawX.toInt(),e.rawY.toInt())
                }
                val dx = e.x - x0; val dy = e.y - y0
                if (!skip && e.actionMasked == MotionEvent.ACTION_MOVE) {
                    val horizontal = abs(dx) > abs(dy)
                    npArt.translationX = if (horizontal) dx else 0f
                    npArt.translationY = if (!horizontal && dy < 0) dy else 0f
                    translationY = if (!horizontal && dy > 0) dy * 0.7f else 0f
                    npArt.alpha = 1f - (maxOf(abs(dx),abs(dy)) / width.coerceAtLeast(1)).coerceAtMost(0.65f)
                }
                if (!skip && e.actionMasked == MotionEvent.ACTION_UP && maxOf(abs(dx),abs(dy)) > dp(60)) {
                    val cancel = MotionEvent.obtain(e)
                    cancel.action = MotionEvent.ACTION_CANCEL; super.dispatchTouchEvent(cancel); cancel.recycle()
                    if (dy > abs(dx)) { settleCover(); open(false) }
                    else {
                        translationY = 0f
                        if (abs(dx) > abs(dy)) {
                            if (dx < 0) slide("next",-1) else slide("previous_track",1)
                        } else slide("next",2)
                    }
                    return true
                }
                if (e.actionMasked == MotionEvent.ACTION_UP || e.actionMasked == MotionEvent.ACTION_CANCEL) {
                    settleCover()
                    animate().translationY(0f).setDuration(160).start()
                }
                return super.dispatchTouchEvent(e)
            }
        }.apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            isClickable = true
            visibility = View.GONE
            setBackgroundColor(Color.TRANSPARENT)
            setPadding(dp(16),0,dp(16),dp(12))
        }
        val top = row()
        top.put(icon("down","بستن پخش‌کننده",Color.WHITE,24) { open(false) },48,48)
        top.put(label("در حال پخش",14,Color.WHITE,true).apply { gravity = Gravity.CENTER },0,-2,1f)
        npDownload = icon("download","دانلود",accent) {
            PlayerService.current?.let { showDownload(it) }
        }
        npShare = icon("share","اشتراک‌گذاری آهنگ",accent) {
            val current = PlayerService.current
            val local = current?.let { song -> tracks.firstOrNull { it.key == song.key } ?: song }
            local?.let { shareLocal(it) }
        }
        // One top-left slot: download for previews, share for local files.
        top.put(FrameLayout(this).apply {
            addView(npDownload,FrameLayout.LayoutParams(-1,-1))
            addView(npShare,FrameLayout.LayoutParams(-1,-1))
        },48,48); sheet.put(top,-1,58)
        npArt = object: Sleeve(26) {
            override fun onMeasure(w:Int,h:Int) {
                val n = minOf(MeasureSpec.getSize(w),MeasureSpec.getSize(h))
                setMeasuredDimension(n,n)
            }
        }.apply { background = box(panel,26); clipToOutline = true; scaleType = ImageView.ScaleType.CENTER_CROP }
        sheet.put(FrameLayout(this).apply {
            setPadding(dp(14),dp(6),dp(14),dp(8))
            addView(npArt,FrameLayout.LayoutParams(-1,-1,Gravity.CENTER))
        },-1,0,1f)
        // RTL row: first child sits rightmost. Like right of the title,
        // dislike on the left, title/artist centred between them.
        val info = row().apply { setPadding(dp(8),dp(8),dp(8),dp(4)) }
        npTitle = label("",23,Color.WHITE,true).apply { gravity = Gravity.CENTER }
        npArtist = label("",14,muted).apply {
            gravity = Gravity.CENTER; maxLines = 2
            movementMethod = android.text.method.LinkMovementMethod.getInstance()
            highlightColor = Color.TRANSPARENT
        }
        npLike = icon("like","لایک",muted,27)
        npDislike = icon("dislike","دیسلایک",muted,27)
        info.put(npLike,48,48)
        info.put(row(true).apply { put(npTitle,-1); space(4); put(npArtist,-1) },0,-2,1f)
        info.put(npDislike,48,48); sheet.put(info,-1)
        npSeek = WaveformView(this).apply {
            layoutDirection = View.LAYOUT_DIRECTION_LTR
            accent = this@MainActivity.accent
            muted = this@MainActivity.muted
            contentDescription = "نوار پخش"
            onSeek = { fraction, finished ->
                seeking = !finished
                elapsed.text = clock((PlayerService.durationMs() * fraction).toLong())
                if (finished)
                    PlayerService.seekTo((PlayerService.durationMs() * fraction).toInt())
            }
        }
        sheet.put(npSeek,-1,56)
        elapsed = label("0:00",12,muted); remaining = label("0:00",12,muted)
        sheet.put(row().apply {
            layoutDirection = View.LAYOUT_DIRECTION_LTR; setPadding(dp(16),0,dp(16),0)
            elapsed.gravity = Gravity.LEFT; put(elapsed,0,-2,1f); put(remaining)
        },-1)
        val controls = row().apply { layoutDirection = View.LAYOUT_DIRECTION_LTR }
        fun mode(name:String,desc:String,active:Boolean,change:(Boolean)->Unit) {
            val g = icon(name,desc,if(active) accent else muted)
            g.isSelected = active
            g.setOnClickListener {
                g.isSelected = !g.isSelected; change(g.isSelected)
                g.set(name,if(g.isSelected) accent else muted,desc)
            }
            controls.put(g,0,48,1f)
        }
        mode("shuffle","پخش تصادفی",PlayerService.shuffle) { PlayerService.shuffle = it }
        controls.put(icon("prev","قبلی",Color.WHITE,31) { send("previous_track") },0,56,1.3f)
        npPlay = icon("play","پخش",bg,34) { send("toggle") }.apply {
            background = box(accent,40)
            foreground = RippleDrawable(android.content.res.ColorStateList.valueOf(0x44ffffff), null, box(Color.WHITE,40))
        }
        controls.put(npPlay,74,74)
        controls.put(icon("next","بعدی",Color.WHITE,31) { send("next") },0,56,1.3f)
        mode("repeat","تکرار آهنگ",PlayerService.repeatOne) { PlayerService.repeatOne = it }
        sheet.put(controls,-1,106)
        return sheet
    }
    private var startX = 0f
    private var startY = 0f
    private var raisePlayer = false
    override fun dispatchTouchEvent(e: MotionEvent): Boolean {
        if (e.actionMasked == MotionEvent.ACTION_DOWN) {
            startX = e.rawX; startY = e.rawY
            val point = IntArray(2)
            miniBar.getLocationOnScreen(point)
            raisePlayer = nowPlaying.visibility != View.VISIBLE && miniBar.isShown &&
                PlayerService.current != null && startY >= point[1]
        }
        if (raisePlayer) {
            val dy = startY - e.rawY
            if (e.pointerCount > 1 || e.actionMasked == MotionEvent.ACTION_CANCEL) raisePlayer = false
            else if (e.actionMasked == MotionEvent.ACTION_UP) {
                raisePlayer = false
                if (dy > dp(46) && dy > abs(e.rawX-startX) && PlayerService.current != null) {
                    val cancel = MotionEvent.obtain(e)
                    cancel.action = MotionEvent.ACTION_CANCEL
                    super.dispatchTouchEvent(cancel)
                    cancel.recycle()
                    open(true)
                    return true
                }
            }
        }
        return super.dispatchTouchEvent(e)
    }

    private fun open(show: Boolean) {
        if (!show && playerClosing) return
        playerClosing = !show
        nowPlaying.animate().cancel()
        if (show) {
            refreshPlayerUi()
            listOf(npBg, npBgNext, npShade).forEach { it.visibility = View.VISIBLE }
            npBg.alpha = 1f; npShade.alpha = 1f
            nowPlaying.visibility = View.VISIBLE
            nowPlaying.translationY = nowPlaying.height.coerceAtLeast(dp(240)).toFloat()
            nowPlaying.animate().translationY(0f).setDuration(250).start()
        } else {
            listOf(npBg, npShade).forEach {
                it.animate().alpha(0f).setDuration(210)
                    .withEndAction { it.visibility = View.GONE; it.alpha = 1f }.start()
            }
            npBgNext.visibility = View.GONE; npBgNext.alpha = 0f
            nowPlaying.animate().translationY(nowPlaying.height.toFloat()).setDuration(210)
                .withEndAction {
                    nowPlaying.visibility = View.GONE
                    playerClosing = false
                    val returnDialog = artistReturnDialog
                    val refresh = artistReturnRefresh
                    artistReturnDialog = null; artistReturnRefresh = null
                    if (returnDialog != null && artistDialog === returnDialog && !isDestroyed && !isFinishing) {
                        returnDialog.show()
                        refresh?.invoke()
                    }
                }.start()
        }
    }
    override fun onBackPressed() {
        when {
            ::profilePage.isInitialized && profilePage.visibility == View.VISIBLE -> closeProfile()
            ::settingsPage.isInitialized && settingsPage.visibility == View.VISIBLE -> closeSettings()
            ::drawer.isInitialized && drawer.visibility == View.VISIBLE -> closeDrawer()
            nowPlaying.visibility == View.VISIBLE -> open(false)
            ::searchOverlay.isInitialized && searchOverlay.visibility == View.VISIBLE -> closeSearch()
            else -> super.onBackPressed()
        }
    }
    private fun refreshPlayerUi() {
        val current = PlayerService.current
        val t = current?.let { song -> tracks.firstOrNull { it.key == song.key } ?: song }
        miniBar.visibility = if(t == null) View.GONE else View.VISIBLE
        if (t == null) return
        miniTitle.text = t.title; npTitle.text = t.title
        miniArtist.text = t.artist
        val artistSignature = t.artist + "|" + t.tags.genre
        if (artistSignature != npArtistSignature) {
            npArtistSignature = artistSignature
            val names = ArtistShelf.names(t.artist)
            val subtitle = android.text.SpannableStringBuilder()
            for ((i, name) in names.withIndex()) {
                if (i > 0) subtitle.append("  ·  ")
                val start = subtitle.length; subtitle.append(name)
                subtitle.setSpan(object : android.text.style.ClickableSpan() {
                    override fun onClick(widget: View) { showArtistPage(name) }
                    override fun updateDrawState(ds: android.text.TextPaint) {
                        ds.color = accent; ds.isUnderlineText = false
                    }
                }, start, subtitle.length, android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
            }
            if (names.isEmpty()) subtitle.append("هنرمند نامشخص")
            if (t.tags.genre != "نامشخص") subtitle.append("  ·  " + t.tags.genre)
            npArtist.text = subtitle
        }
        npDownload.visibility = if (t.isPreview) View.VISIBLE else View.INVISIBLE
        npShare.visibility = if (t.isPreview) View.INVISIBLE else View.VISIBLE
        npShare.contentDescription = "اشتراک‌گذاری " + t.title
        listOf(miniPlay,npPlay).forEach {
            if(PlayerService.playing) it.set("pause",it.ink,"مکث") else it.set("play",it.ink,"پخش")
            it.spinner = PlayerService.loading || PlayerService.buffering
        }
        updateLogoAnimation()
        val err = PlayerService.errorMessage
        if (err != null && PlayerService.errorKey == t.key && shownErrorKey != t.key) {
            shownErrorKey = t.key; toast(err)
        }
        if (PlayerService.loading) tasteText.text = "در حال بارگذاری پیش‌نمایش…"
        ratingButtons(npLike,npDislike,t)
        enterCover(t)
        npSeek.setTrack(t.key)
        npSeek.setState(PlayerService.loading || PlayerService.buffering, PlayerService.playing)
        // hi-res target in raw pixels (screen width), not dp: dp(1080) was
        // ~3000px and made cover loads average 685ms
        val hiRes = minOf(resources.displayMetrics.widthPixels,
            when (profilePrefs().getInt("coverQuality", 1)) { 0 -> 540; 2 -> 1440; else -> 1080 })
        loadArt(t,miniArt,true,dp(144)); loadArt(t,npArt,false,hiRes)
        paintNpBackground(t,artCache[t.key + "@" + hiRes] ?: artCache[t.key + "@" + dp(168)])
        // preload next track's cover once so skipping feels instant
        val next = PlayerService.queue.getOrNull(PlayerService.index + 1)
        if (next != null && next.key != preloadedKey) {
            preloadedKey = next.key
            if (artCache[next.key + "@" + hiRes] == null)
                loadArt(next, ImageView(this), false, hiRes)
        }
        if (lastUiKey != t.key) { lastUiKey = t.key; adapter.notifyDataSetChanged() }
    }
    private var preloadedKey: String? = null
    private var lastUiKey: String? = null
    private var npBgBmpId = 0
    // byte-bounded cache (~32MB) instead of 48 full-size bitmaps
    private val artCache = object : android.util.LruCache<String,Bitmap>(32 * 1024) {
        override fun sizeOf(key: String, value: Bitmap) = value.byteCount / 1024
    }
    private val missing = mutableSetOf<String>()
    private val coverInFlight = mutableSetOf<String>()
    private fun paintNpBackground(t: Track, bmp: Bitmap?) {
        // same track + same bitmap: blur already painted, don't redo on io
        if (npBgKey == t.key && (bmp == null || bmp.generationId == npBgBmpId)) return
        if (bmp != null) npBgBmpId = bmp.generationId
        val source = bmp ?: Cover.placeholder(t.title, t.artist)
        io.execute {
            val blurred = Cover.blurred(source)
            handler.post {
                if (isDestroyed || PlayerService.current?.key != t.key) return@post
                if (npBgKey == null || nowPlaying.visibility != View.VISIBLE) {
                    npBg.setImageBitmap(blurred); npBg.alpha = 1f
                } else if (npBgKey != t.key) {
                    npBgNext.setImageBitmap(blurred)
                    npBgNext.visibility = View.VISIBLE
                    npBgNext.alpha = 0f
                    npBgNext.animate().alpha(1f).setDuration(450).withEndAction {
                        npBg.setImageBitmap(blurred); npBgNext.alpha = 0f
                        npBgNext.visibility = View.GONE
                    }.start()
                } else npBg.setImageBitmap(blurred)
                npBgKey = t.key
            }
        }
    }

    private fun decodeSized(bytes: ByteArray, target: Int): Bitmap? {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
        if (bounds.outWidth <= 0) return null
        var sample = 1
        while (bounds.outWidth / (sample * 2) >= target && bounds.outHeight / (sample * 2) >= target) sample *= 2
        val opts = BitmapFactory.Options().apply {
            inSampleSize = sample; inPreferredConfig = Bitmap.Config.ARGB_8888
        }
        return BitmapFactory.decodeByteArray(bytes, 0, bytes.size, opts)
    }

    private fun loadArt(t: Track, iv: ImageView, animate: Boolean = true, target: Int = 512) {
        val cacheKey = t.key + "@" + target
        iv.tag = cacheKey
        artCache[cacheKey]?.let { iv.setImageBitmap(it); return }
        // progressive: any smaller cached copy first, else light placeholder (no main-thread heavy draw)
        val smaller = artCache[t.key + "@" + dp(168)] ?: artCache[t.key + "@" + dp(144)]
        iv.setImageBitmap(smaller ?: Cover.placeholder(t.title, t.artist, 192))
        if (cacheKey in missing || cacheKey in coverInFlight) return
        coverInFlight.add(cacheKey)
        io.execute {
            val coverStart = System.currentTimeMillis()
            var bmp: Bitmap? = null
            try {
                bmp = when {
                    !t.isPreview && target > 400 -> {
                        // local hi-res: embedded picture first, album art fallback
                        val embedded = runCatching {
                            val r = android.media.MediaMetadataRetriever()
                            try { r.setDataSource(this, Uri.parse(t.uri)); r.embeddedPicture }
                            finally { r.release() }
                        }.getOrNull()
                        embedded?.let { decodeSized(it, target) }
                            ?: if (t.albumId > 0) contentResolver.openInputStream(
                                Uri.parse("content://media/external/audio/albumart/${t.albumId}"))
                                ?.use { decodeSized(it.readBytes(), target) } else null
                    }
                    !t.isPreview && t.albumId > 0 -> contentResolver.openInputStream(
                        Uri.parse("content://media/external/audio/albumart/${t.albumId}"))
                        ?.use { decodeSized(it.readBytes(), target) }
                    t.artworkUrl != null -> {
                        val conn = URL(t.artworkUrl).openConnection() as java.net.HttpURLConnection
                        conn.connectTimeout = 6000; conn.readTimeout = 8000
                        try { conn.inputStream.use { decodeSized(it.readBytes(), target) } }
                        finally { conn.disconnect() }
                    }
                    else -> null
                }
            } catch (e: Exception) {}
            coverLoads++; coverMs += System.currentTimeMillis() - coverStart
            if (bmp == null) coverMissing++
            if (coverLoads % 20 == 0) Telemetry.log("cover_load", JSONObject()
                .put("loads", coverLoads).put("avgMs", coverMs / coverLoads)
                .put("missing", coverMissing).put("cacheKB", artCache.size())
                .put("target", target))
            if (bmp == null) handler.post { missing.add(cacheKey); coverInFlight.remove(cacheKey) }
            else { artCache.put(cacheKey, bmp); handler.post { coverInFlight.remove(cacheKey) } }
            if (bmp != null) handler.post {
                if (isDestroyed) return@post
                if (iv.tag == cacheKey) {
                    iv.setImageBitmap(bmp)
                    if (animate) { iv.alpha = 0.55f; iv.animate().alpha(1f).setDuration(220).start() }
                }
                if (PlayerService.current?.key == t.key) paintNpBackground(t, bmp)
            }
        }
    }

}
