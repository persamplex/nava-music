package ir.nava.music

import android.Manifest
import android.animation.ValueAnimator
import android.app.Activity
import android.app.AlertDialog
import android.content.ContentUris
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Outline
import android.graphics.Paint
import android.graphics.Typeface
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.MediaStore
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.ViewOutlineProvider
import android.view.animation.DecelerateInterpolator
import android.view.animation.OvershootInterpolator
import android.widget.BaseAdapter
import android.widget.FrameLayout
import android.widget.HorizontalScrollView
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ListView
import android.widget.SeekBar
import android.widget.TextView
import android.widget.Toast
import java.net.URL
import java.util.concurrent.Executors
import kotlin.math.abs
import kotlin.math.sin

class MainActivity : Activity() {
    private val bg = Color.parseColor("#0B0B0F")
    private val card = Color.parseColor("#17171F")
    private val cardStroke = Color.parseColor("#262633")
    private val accent = Color.parseColor("#1ED760")
    private val muted = Color.parseColor("#A7A7B3")
    private lateinit var signals: Signals
    private var tracks: List<Track> = emptyList()
    private var suggestions: List<Suggestion> = emptyList()
    private var tab = 0
    private lateinit var list: ListView
    private lateinit var tasteText: TextView
    private lateinit var chipsRow: LinearLayout
    private lateinit var miniBar: LinearLayout
    private lateinit var miniTitle: TextView
    private lateinit var miniArtist: TextView
    private lateinit var miniArt: ImageView
    private lateinit var miniPlay: TextView
    private lateinit var nowPlaying: LinearLayout
    private lateinit var npArt: ImageView
    private lateinit var npTitle: TextView
    private lateinit var npArtist: TextView
    private lateinit var npTags: TextView
    private lateinit var npSeek: SeekBar
    private lateinit var npPlay: TextView
    private lateinit var npLike: TextView
    private lateinit var npTime: TextView
    private lateinit var navPlayer: TextView
    private lateinit var navExplore: TextView
    private val handler = Handler(Looper.getMainLooper())
    private val io = Executors.newFixedThreadPool(3)
    private val artCache = mutableMapOf<String, Bitmap?>()
    private var seeking = false
    private var dataVersion = 0
    private val animatedRows = mutableSetOf<String>()
    private var lastNpKey: String? = null
    private var miniShown = false

    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()
    private fun tv(text: String, size: Float, color: Int = Color.WHITE, bold: Boolean = false) =
        TextView(this).apply {
            this.text = text; textSize = size; setTextColor(color)
            if (bold) typeface = Typeface.DEFAULT_BOLD
            includeFontPadding = false
        }
    private fun round(color: Int, radius: Int = 20, stroke: Int? = null) = GradientDrawable().apply {
        setColor(color); cornerRadius = dp(radius).toFloat()
        if (stroke != null) setStroke(dp(1), stroke)
    }
    private fun roundedClip(v: View, radiusDp: Int) {
        v.clipToOutline = true
        v.outlineProvider = object : ViewOutlineProvider() {
            override fun getOutline(view: View, outline: Outline) {
                outline.setRoundRect(0, 0, view.width, view.height, dp(radiusDp).toFloat())
            }
        }
    }
    private fun pop(v: View, scale: Float = 1.35f) {
        v.animate().cancel()
        v.scaleX = 1f; v.scaleY = 1f
        v.animate().scaleX(scale).scaleY(scale).setDuration(110)
            .withEndAction {
                v.animate().scaleX(1f).scaleY(1f).setDuration(220)
                    .setInterpolator(OvershootInterpolator(2.2f)).start()
            }.start()
    }
    private fun pressFx(v: View) {
        v.setOnTouchListener { view, e ->
            when (e.action) {
                android.view.MotionEvent.ACTION_DOWN ->
                    view.animate().scaleX(0.97f).scaleY(0.97f).setDuration(90).start()
                android.view.MotionEvent.ACTION_UP, android.view.MotionEvent.ACTION_CANCEL ->
                    view.animate().scaleX(1f).scaleY(1f).setDuration(160)
                        .setInterpolator(DecelerateInterpolator()).start()
            }
            false
        }
    }

    /** اکولایزر زنده سه‌میله‌ای کنار آهنگ در حال پخش */
    inner class EqView : View(this@MainActivity) {
        private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = accent }
        private var t = 0f
        var active = false
            set(v) { field = v; if (v) postInvalidateOnAnimation() }
        override fun onDraw(canvas: Canvas) {
            super.onDraw(canvas)
            if (!active) return
            t += 0.16f
            val bw = width / 5f
            for (i in 0 until 3) {
                val h = height * (0.35f + 0.55f * abs(sin(t + i * 1.1f)))
                val x = bw * (0.5f + i * 1.5f)
                canvas.drawRoundRect(x, height - h, x + bw, height.toFloat(), bw / 2, bw / 2, paint)
            }
            postInvalidateDelayed(50)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        signals = Signals(this); PlayerService.signals = signals
        buildUi()
        PlayerService.listener = { handler.post { refreshPlayerUi() } }
        handler.post(object : Runnable {
            override fun run() { refreshProgress(); handler.postDelayed(this, 250) }
        })
        requestAudioPermission()
        Updater.check(this)
    }

    // ---------- permission + scan ----------
    private fun audioPerm() = if (Build.VERSION.SDK_INT >= 33)
        Manifest.permission.READ_MEDIA_AUDIO else Manifest.permission.READ_EXTERNAL_STORAGE

    private fun requestAudioPermission() {
        val perms = mutableListOf(audioPerm())
        if (Build.VERSION.SDK_INT >= 33) perms.add(Manifest.permission.POST_NOTIFICATIONS)
        if (checkSelfPermission(audioPerm()) == PackageManager.PERMISSION_GRANTED) { scan(); return }
        AlertDialog.Builder(this)
            .setTitle("دسترسی به آهنگ‌ها")
            .setMessage("نوا برای پیدا کردن آهنگ‌های گوشی و شناخت سلیقه‌ات به دسترسی فایل‌های صوتی نیاز دارد. آهنگ‌ها فقط روی گوشی خودت خوانده می‌شوند.")
            .setPositiveButton("اجازه می‌دم") { _, _ -> requestPermissions(perms.toTypedArray(), 1) }
            .setNegativeButton("الان نه") { _, _ -> tasteText.text = "بدون دسترسی به آهنگ‌ها نمی‌تونم سلیقه‌ت رو بشناسم" }
            .setCancelable(false).show()
    }

    override fun onRequestPermissionsResult(code: Int, perms: Array<out String>, res: IntArray) {
        super.onRequestPermissionsResult(code, perms, res)
        if (checkSelfPermission(audioPerm()) == PackageManager.PERMISSION_GRANTED) scan()
        else tasteText.text = "دسترسی داده نشد؛ از تنظیمات گوشی به نوا دسترسی آهنگ‌ها را بده"
    }

    private fun scan() {
        tasteText.text = "در حال پیدا کردن آهنگ‌های گوشی…"
        io.execute {
            val found = mutableListOf<Track>()
            val uri = MediaStore.Audio.Media.EXTERNAL_CONTENT_URI
            val cols = arrayOf(MediaStore.Audio.Media._ID, MediaStore.Audio.Media.TITLE,
                MediaStore.Audio.Media.ARTIST, MediaStore.Audio.Media.ALBUM,
                MediaStore.Audio.Media.DURATION, MediaStore.Audio.Media.DATE_ADDED,
                MediaStore.Audio.Media.DATE_MODIFIED, MediaStore.Audio.Media.ALBUM_ID)
            try {
                contentResolver.query(uri, cols,
                    "${MediaStore.Audio.Media.IS_MUSIC}!=0 AND ${MediaStore.Audio.Media.DURATION}>20000",
                    null, "${MediaStore.Audio.Media.DATE_ADDED} DESC")?.use { c ->
                    while (c.moveToNext()) {
                        val id = c.getLong(0)
                        found.add(Track(id, c.getString(1) ?: "نامشخص",
                            KB.cleanArtist(c.getString(2) ?: "نامشخص"), c.getString(3) ?: "",
                            c.getLong(4), c.getLong(5), c.getLong(6), c.getLong(7),
                            ContentUris.withAppendedId(uri, id).toString()))
                    }
                }
            } catch (e: Exception) {}
            tracks = found.sortedByDescending { signals.weight(it) }
            handler.post {
                dataVersion++; animatedRows.clear()
                updateTasteText(); (list.adapter as? BaseAdapter)?.notifyDataSetChanged()
                if (tracks.isEmpty()) tasteText.text = "آهنگی روی گوشی پیدا نشد"
            }
        }
    }

    private fun profile() = buildProfile(tracks, signals)
    private fun updateTasteText() {
        if (tracks.isEmpty()) return
        val p = profile()
        tasteText.text = "${tracks.size} آهنگ روی گوشی"
        chipsRow.removeAllViews()
        val chips = mutableListOf<String>()
        p.genres.firstOrNull()?.let { chips.add(it.first) }
        chips.addAll(p.moods.take(2).map { it.first })
        p.styles.firstOrNull()?.let { chips.add(it.first) }
        chips.distinct().forEachIndexed { i, label ->
            val chip = tv(label, 12.5f, if (i == 0) Color.BLACK else accent, true).apply {
                background = round(if (i == 0) accent else Color.parseColor("#14281B"), 50,
                    if (i == 0) null else Color.parseColor("#1E4630"))
                setPadding(dp(14), dp(7), dp(14), dp(7))
                alpha = 0f; translationY = dp(10).toFloat()
                animate().alpha(1f).translationY(0f).setStartDelay(i * 70L)
                    .setDuration(320).setInterpolator(DecelerateInterpolator()).start()
            }
            chipsRow.addView(chip, LinearLayout.LayoutParams(-2, -2).apply {
                if (i > 0) marginStart = dp(8)
            })
        }
    }

    // ---------- UI ----------
    private fun buildUi() {
        val root = FrameLayout(this).apply {
            background = GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM,
                intArrayOf(Color.parseColor("#10131A"), bg))
        }
        val main = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        val header = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL; setPadding(dp(22), dp(40), dp(22), dp(6))
            addView(tv("نوا ♪", 32f, Color.WHITE, true))
            tasteText = tv("…", 13.5f, muted).apply { setPadding(0, dp(6), 0, 0) }
            addView(tasteText)
            chipsRow = LinearLayout(this@MainActivity).apply {
                orientation = LinearLayout.HORIZONTAL; setPadding(0, dp(12), 0, dp(4))
            }
            addView(HorizontalScrollView(this@MainActivity).apply {
                isHorizontalScrollBarEnabled = false; addView(chipsRow)
            })
        }
        main.addView(header)
        list = ListView(this).apply {
            divider = ColorDrawable(Color.TRANSPARENT); dividerHeight = dp(12)
            setPadding(dp(16), dp(8), dp(16), dp(16)); clipToPadding = false
            isVerticalScrollBarEnabled = false
            adapter = TrackAdapter()
            setOnItemClickListener { _, view, pos, _ -> pop(view, 1.015f); onRowClick(pos) }
        }
        main.addView(list, LinearLayout.LayoutParams(-1, 0, 1f))

        miniBar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL
            background = round(Color.parseColor("#1C1C26"), 20, cardStroke)
            setPadding(dp(12), dp(10), dp(16), dp(10)); elevation = dp(8).toFloat()
            visibility = View.GONE
            miniArt = ImageView(this@MainActivity).apply {
                scaleType = ImageView.ScaleType.CENTER_CROP; roundedClip(this, 12)
            }
            addView(miniArt, LinearLayout.LayoutParams(dp(48), dp(48)))
            val texts = LinearLayout(this@MainActivity).apply {
                orientation = LinearLayout.VERTICAL; setPadding(dp(12), 0, dp(8), 0)
            }
            miniTitle = tv("", 14.5f, Color.WHITE, true).apply { maxLines = 1 }
            miniArtist = tv("", 12f, muted).apply { maxLines = 1; setPadding(0, dp(3), 0, 0) }
            texts.addView(miniTitle); texts.addView(miniArtist)
            addView(texts, LinearLayout.LayoutParams(0, -2, 1f))
            miniPlay = tv("▶", 24f, accent, true).apply {
                gravity = Gravity.CENTER; setPadding(dp(10), dp(6), dp(6), dp(6))
                setOnClickListener { pop(this, 1.3f); sendService("toggle") }
            }
            addView(miniPlay)
            setOnClickListener { showNowPlaying(true) }
            pressFx(this)
        }
        main.addView(FrameLayout(this).apply {
            setPadding(dp(16), dp(6), dp(16), dp(8)); addView(miniBar)
        })

        val nav = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            background = round(Color.parseColor("#14141C"), 24, cardStroke)
            setPadding(dp(6), dp(6), dp(6), dp(6)); elevation = dp(10).toFloat()
            fun navItem(label: String, t: Int) = tv(label, 15.5f, muted, true).apply {
                gravity = Gravity.CENTER; setPadding(0, dp(12), 0, dp(12))
                setOnClickListener { switchTab(t) }
            }
            navPlayer = navItem("♪  پلیر", 0)
            navExplore = navItem("✦  اکسپلور", 1)
            addView(navPlayer, LinearLayout.LayoutParams(0, -2, 1f))
            addView(navExplore, LinearLayout.LayoutParams(0, -2, 1f))
        }
        main.addView(FrameLayout(this).apply {
            setPadding(dp(22), dp(4), dp(22), dp(22)); addView(nav)
        })
        root.addView(main)
        nowPlaying = buildNowPlaying()
        root.addView(nowPlaying)
        setContentView(root)
        paintNav()
    }

    private fun paintNav() {
        fun paint(v: TextView, selected: Boolean) {
            v.setTextColor(if (selected) Color.BLACK else muted)
            v.background = if (selected) round(accent, 18) else null
            if (selected) pop(v, 1.04f)
        }
        paint(navPlayer, tab == 0); paint(navExplore, tab == 1)
    }

    private fun buildNowPlaying(): LinearLayout {
        val np = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL; setBackgroundColor(bg)
            setPadding(dp(28), dp(44), dp(28), dp(30)); visibility = View.GONE
            layoutParams = FrameLayout.LayoutParams(-1, -1)
        }
        np.addView(tv("⌄", 30f, muted).apply {
            setPadding(dp(6), 0, dp(6), 0)
            setOnClickListener { showNowPlaying(false) }
        })
        npArt = ImageView(this).apply {
            scaleType = ImageView.ScaleType.CENTER_CROP; roundedClip(this, 28)
            elevation = dp(24).toFloat()
        }
        val artSize = (resources.displayMetrics.widthPixels * 0.80).toInt()
        np.addView(npArt, LinearLayout.LayoutParams(artSize, artSize).apply {
            gravity = Gravity.CENTER_HORIZONTAL; topMargin = dp(20); bottomMargin = dp(30)
        })
        npTitle = tv("", 25f, Color.WHITE, true).apply { gravity = Gravity.CENTER; maxLines = 2 }
        npArtist = tv("", 16.5f, muted).apply { gravity = Gravity.CENTER; setPadding(0, dp(8), 0, 0) }
        npTags = tv("", 13f, accent).apply { gravity = Gravity.CENTER; setPadding(0, dp(10), 0, 0) }
        np.addView(npTitle); np.addView(npArtist); np.addView(npTags)
        npSeek = SeekBar(this).apply {
            max = 1000
            progressTintList = android.content.res.ColorStateList.valueOf(accent)
            thumbTintList = android.content.res.ColorStateList.valueOf(Color.WHITE)
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(sb: SeekBar?, p: Int, fromUser: Boolean) {}
                override fun onStartTrackingTouch(sb: SeekBar?) { seeking = true }
                override fun onStopTrackingTouch(sb: SeekBar?) {
                    seeking = false
                    val d = PlayerService.durationMs()
                    if (d > 0) PlayerService.seekTo(d * (sb?.progress ?: 0) / 1000)
                }
            })
        }
        np.addView(npSeek, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(26) })
        npTime = tv("0:00 / 0:00", 12.5f, muted).apply { gravity = Gravity.CENTER }
        np.addView(npTime)

        val controls = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL
            setPadding(0, dp(22), 0, 0)
        }
        fun ctl(text: String, size: Float, action: () -> Unit) = tv(text, size, Color.WHITE, true).apply {
            gravity = Gravity.CENTER; setPadding(0, dp(10), 0, dp(10))
            setOnClickListener { pop(this, 1.25f); action() }
        }
        val shuffleBtn = ctl("⇄", 21f) {
            PlayerService.shuffle = !PlayerService.shuffle
            Toast.makeText(this, if (PlayerService.shuffle) "شافل روشن" else "شافل خاموش", Toast.LENGTH_SHORT).show()
        }
        val repeatBtn = ctl("↻", 21f) {
            PlayerService.repeatOne = !PlayerService.repeatOne
            Toast.makeText(this, if (PlayerService.repeatOne) "تکرار همین آهنگ" else "تکرار خاموش", Toast.LENGTH_SHORT).show()
        }
        npPlay = tv("▶", 40f, Color.BLACK, true).apply {
            gravity = Gravity.CENTER; background = round(accent, 50)
            setPadding(0, dp(16), 0, dp(16)); elevation = dp(10).toFloat()
            setOnClickListener { pop(this, 1.12f); sendService("toggle") }
        }
        controls.addView(shuffleBtn, LinearLayout.LayoutParams(0, -2, 1f))
        controls.addView(ctl("⏮", 30f) { sendService("prev") }, LinearLayout.LayoutParams(0, -2, 1f))
        controls.addView(npPlay, LinearLayout.LayoutParams(dp(84), dp(84)).apply {
            marginStart = dp(8); marginEnd = dp(8)
        })
        controls.addView(ctl("⏭", 30f) { sendService("next") }, LinearLayout.LayoutParams(0, -2, 1f))
        controls.addView(repeatBtn, LinearLayout.LayoutParams(0, -2, 1f))
        np.addView(controls)

        npLike = tv("♡", 32f, muted).apply {
            gravity = Gravity.CENTER; setPadding(dp(16), dp(20), dp(16), dp(8))
            setOnClickListener {
                val t = PlayerService.current ?: return@setOnClickListener
                val liked = !signals.isLiked(t.key); signals.setLiked(t.key, liked)
                pop(this, 1.45f); refreshPlayerUi(); updateTasteText()
            }
        }
        np.addView(npLike)
        return np
    }

    private fun switchTab(t: Int) {
        if (t == tab && suggestions.isNotEmpty()) return
        tab = t; paintNav()
        list.animate().cancel()
        list.animate().alpha(0f).translationX(if (t == 1) -dp(28).toFloat() else dp(28).toFloat())
            .setDuration(140).withEndAction {
                dataVersion++; animatedRows.clear()
                (list.adapter as? BaseAdapter)?.notifyDataSetChanged()
                list.translationX = if (t == 1) dp(28).toFloat() else -dp(28).toFloat()
                list.animate().alpha(1f).translationX(0f).setDuration(280)
                    .setInterpolator(DecelerateInterpolator()).start()
            }.start()
        if (t == 1 && suggestions.isEmpty()) loadExplore()
    }

    private fun loadExplore() {
        tasteText.text = "در حال پیدا کردن آهنگ‌های هم‌فاز سلیقه‌ت…"
        io.execute {
            val s = try { Explore.fetch(profile(), tracks, signals) } catch (e: Exception) { emptyList() }
            suggestions = s
            handler.post {
                updateTasteText(); dataVersion++; animatedRows.clear()
                if (tab == 1) (list.adapter as? BaseAdapter)?.notifyDataSetChanged()
                if (s.isEmpty()) Toast.makeText(this, "پیشنهادی پیدا نشد؛ اینترنت را چک کن", Toast.LENGTH_SHORT).show()
            }
        }
    }

    private fun onRowClick(pos: Int) {
        if (tab == 0) {
            tracks.getOrNull(pos) ?: return
            PlayerService.queue = tracks
        } else {
            suggestions.getOrNull(pos) ?: return
            PlayerService.queue = suggestions.map { it.track }
        }
        startService(Intent(this, PlayerService::class.java).setAction("play_at").putExtra("i", pos))
        handler.postDelayed({ showNowPlaying(true) }, 90)
    }

    private fun sendService(action: String) =
        startService(Intent(this, PlayerService::class.java).setAction(action))

    private fun showNowPlaying(show: Boolean) {
        if (show) {
            if (nowPlaying.visibility == View.VISIBLE) { refreshPlayerUi(); return }
            nowPlaying.visibility = View.VISIBLE
            nowPlaying.alpha = 0f; nowPlaying.translationY = dp(70).toFloat()
            nowPlaying.scaleX = 0.97f; nowPlaying.scaleY = 0.97f
            nowPlaying.animate().alpha(1f).translationY(0f).scaleX(1f).scaleY(1f)
                .setDuration(360).setInterpolator(DecelerateInterpolator()).start()
            npArt.scaleX = 0.9f; npArt.scaleY = 0.9f
            npArt.animate().scaleX(1f).scaleY(1f).setDuration(480)
                .setInterpolator(OvershootInterpolator(1.1f)).start()
            refreshPlayerUi()
        } else {
            nowPlaying.animate().alpha(0f).translationY(dp(70).toFloat()).setDuration(240)
                .setInterpolator(DecelerateInterpolator())
                .withEndAction { nowPlaying.visibility = View.GONE; nowPlaying.alpha = 1f; nowPlaying.translationY = 0f }
                .start()
        }
    }

    override fun onBackPressed() {
        if (nowPlaying.visibility == View.VISIBLE) showNowPlaying(false) else super.onBackPressed()
    }

    private fun fmt(ms: Int): String {
        val s = ms / 1000; return "%d:%02d".format(s / 60, s % 60)
    }

    private fun refreshProgress() {
        if (nowPlaying.visibility != View.VISIBLE || seeking) return
        val d = PlayerService.durationMs(); val p = PlayerService.positionMs()
        if (d > 0) {
            val target = p * 1000 / d
            if (abs(npSeek.progress - target) > 1) {
                ValueAnimator.ofInt(npSeek.progress, target).apply {
                    duration = 240; addUpdateListener { npSeek.progress = it.animatedValue as Int }
                }.start()
            }
        }
        npTime.text = "${fmt(p)} / ${fmt(d)}"
    }

    private fun refreshPlayerUi() {
        val t = PlayerService.current
        if (t != null && !miniShown) {
            miniShown = true; miniBar.visibility = View.VISIBLE
            miniBar.alpha = 0f; miniBar.translationY = dp(46).toFloat()
            miniBar.animate().alpha(1f).translationY(0f).setDuration(380)
                .setInterpolator(OvershootInterpolator(1.2f)).start()
        }
        if (t == null) { miniShown = false; miniBar.visibility = View.GONE }
        if (t != null) {
            miniTitle.text = t.title; miniArtist.text = t.artist
            miniPlay.text = if (PlayerService.playing) "⏸" else "▶"
            loadArt(t, miniArt, animate = false)
            npTitle.text = t.title; npArtist.text = t.artist
            val tags = KB.tagsFor(t.artist, t.title, t.catalogGenre)
            npTags.text = (listOf(tags.genre) + tags.moods + tags.styles).joinToString("  •  ")
            npPlay.text = if (PlayerService.playing) "⏸" else "▶"
            val liked = signals.isLiked(t.key)
            npLike.text = if (liked) "♥" else "♡"
            npLike.setTextColor(if (liked) accent else muted)
            if (lastNpKey != t.key) {
                lastNpKey = t.key
                npArt.animate().cancel()
                npArt.alpha = 0.35f; npArt.scaleX = 0.94f; npArt.scaleY = 0.94f
                npArt.animate().alpha(1f).scaleX(1f).scaleY(1f).setDuration(420)
                    .setInterpolator(DecelerateInterpolator()).start()
                paintNpBackground(t, artCache[t.key])
            }
            loadArt(t, npArt, animate = false)
            (list.adapter as? BaseAdapter)?.notifyDataSetChanged()
        }
        refreshProgress()
    }

    private fun paintNpBackground(t: Track, bmp: Bitmap?) {
        val base = Cover.dominant(bmp) ?: Cover.paletteFor("${t.artist}|${t.title}")[0]
        nowPlaying.background = GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM,
            intArrayOf(Cover.darken(base, 0.55f), Cover.darken(base, 0.22f), bg))
    }

    private fun loadArt(t: Track, iv: ImageView, animate: Boolean = true) {
        iv.tag = t.key
        val cached = artCache[t.key]
        if (cached != null) { iv.setImageBitmap(cached); return }
        // کاور پیش‌فرض فوری، هیچ‌وقت جای خالی خاکستری نیست
        iv.setImageBitmap(Cover.placeholder(t.title, t.artist))
        if (artCache.containsKey(t.key)) return // قبلاً تلاش شده و کاور واقعی ندارد
        io.execute {
            var bmp: Bitmap? = null
            try {
                bmp = if (!t.isPreview && t.albumId > 0) {
                    val uri = Uri.parse("content://media/external/audio/albumart/${t.albumId}")
                    contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it) }
                } else if (t.artworkUrl != null) {
                    URL(t.artworkUrl).openStream().use { BitmapFactory.decodeStream(it) }
                } else null
            } catch (e: Exception) {}
            artCache[t.key] = bmp
            if (bmp != null) handler.post {
                if (iv.tag == t.key) {
                    if (animate) {
                        iv.alpha = 0.4f
                        iv.animate().alpha(1f).setDuration(300).start()
                    }
                    iv.setImageBitmap(bmp)
                }
                if (PlayerService.current?.key == t.key) paintNpBackground(t, bmp)
            }
        }
    }

    private inner class Holder(val row: LinearLayout) {
        val art: ImageView = row.getChildAt(0) as ImageView
        val texts = row.getChildAt(1) as LinearLayout
        val title: TextView = texts.getChildAt(0) as TextView
        val subtitle: TextView = texts.getChildAt(1) as TextView
        val reason: TextView = texts.getChildAt(2) as TextView
        val eq: EqView = row.getChildAt(2) as EqView
        val like: TextView = row.getChildAt(3) as TextView
        val download = row.getChildAt(5)
        val dismiss: TextView = row.getChildAt(4) as TextView
    }

    private inner class TrackAdapter : BaseAdapter() {
        override fun getCount() = if (tab == 0) tracks.size else suggestions.size
        override fun getItem(pos: Int): Any = if (tab == 0) tracks[pos] else suggestions[pos]
        override fun getItemId(pos: Int) = pos.toLong()

        private fun newRow(): LinearLayout {
            val row = LinearLayout(this@MainActivity).apply {
                orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL
                background = round(card, 22, cardStroke)
                setPadding(dp(14), dp(14), dp(10), dp(14)); elevation = dp(3).toFloat()
                layoutParams = ViewGroup.MarginLayoutParams(-1, -2)
            }
            val art = ImageView(this@MainActivity).apply {
                scaleType = ImageView.ScaleType.CENTER_CROP; roundedClip(this, 16)
            }
            row.addView(art, LinearLayout.LayoutParams(dp(62), dp(62)))
            val texts = LinearLayout(this@MainActivity).apply {
                orientation = LinearLayout.VERTICAL; setPadding(dp(14), 0, dp(8), 0)
            }
            texts.addView(tv("", 15.5f, Color.WHITE, true).apply {
                maxLines = 1; ellipsize = android.text.TextUtils.TruncateAt.END
            })
            texts.addView(tv("", 13f, muted).apply {
                maxLines = 1; setPadding(0, dp(4), 0, 0)
                ellipsize = android.text.TextUtils.TruncateAt.END
            })
            texts.addView(tv("", 12f, accent).apply {
                maxLines = 1; setPadding(0, dp(4), 0, 0)
                ellipsize = android.text.TextUtils.TruncateAt.END
            })
            row.addView(texts, LinearLayout.LayoutParams(0, -2, 1f))
            row.addView(EqView(), LinearLayout.LayoutParams(dp(22), dp(20)).apply { marginEnd = dp(4) })
            row.addView(tv("♡", 24f, muted).apply {
                gravity = Gravity.CENTER; setPadding(dp(10), dp(10), dp(6), dp(10))
            })
            row.addView(tv("✕", 17f, muted).apply {
                gravity = Gravity.CENTER; setPadding(dp(8), dp(10), dp(8), dp(10))
            })
            row.addView(object : View(this@MainActivity) {
                private val pen = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
                    color = accent
                    strokeWidth = resources.displayMetrics.density * 1.8f
                    strokeCap = android.graphics.Paint.Cap.ROUND
                }
                override fun onDraw(canvas: android.graphics.Canvas) {
                    val u = width / 48f
                    canvas.drawLine(24*u, 14*u, 24*u, 26*u, pen)
                    canvas.drawLine(19*u, 21*u, 24*u, 26*u, pen)
                    canvas.drawLine(29*u, 21*u, 24*u, 26*u, pen)
                    canvas.drawLine(16*u, 31*u, 32*u, 31*u, pen)
                }
            }.apply {
                background = android.graphics.drawable.RippleDrawable(
                    android.content.res.ColorStateList.valueOf(0x3346DE90), null, round(Color.WHITE, 24))
            }, LinearLayout.LayoutParams(dp(48), dp(48)))
            return row
        }

        override fun getView(pos: Int, convertView: View?, parent: ViewGroup?): View {
            val row = (convertView as? LinearLayout) ?: newRow()
            val h = (row.tag as? Holder) ?: Holder(row).also { row.tag = it }
            val track: Track
            if (tab == 0) {
                track = tracks[pos]
                val tags = KB.tagsFor(track.artist, track.title)
                h.subtitle.text = track.artist
                h.reason.text = (listOf(tags.genre) + tags.moods.take(1) + tags.styles.take(1))
                    .joinToString(" • ")
            } else {
                val s = suggestions[pos]; track = s.track
                h.subtitle.text = track.artist
                h.reason.text = "✦ ${s.reason}"
            }
            h.title.text = track.title
            val isCurrent = PlayerService.current?.key == track.key
            h.title.setTextColor(if (isCurrent) accent else Color.WHITE)
            h.eq.active = isCurrent && PlayerService.playing
            h.eq.visibility = if (isCurrent) View.VISIBLE else View.GONE
            loadArt(track, h.art)

            val liked = signals.isLiked(track.key)
            h.like.text = if (liked) "♥" else "♡"
            h.like.setTextColor(if (liked) accent else muted)
            h.like.visibility = View.VISIBLE
            h.dismiss.visibility = if (tab == 1) View.VISIBLE else View.GONE
            h.download.visibility = h.dismiss.visibility
            h.download.contentDescription = "دانلود ${track.title} از ${track.artist}"
            h.download.setOnClickListener {
                if (tab == 1) SongSearch.show(this@MainActivity, io, track)
            }
            h.like.setOnClickListener {
                signals.setLiked(track.key, !signals.isLiked(track.key))
                pop(h.like, 1.5f)
                handler.postDelayed({ notifyDataSetChanged() }, 160)
            }
            h.dismiss.setOnClickListener {
                signals.bump(track.key, "dismiss")
                val key = track.key
                row.animate().cancel()
                row.animate().translationX(-row.width * 0.55f).alpha(0f).setDuration(260)
                    .setInterpolator(DecelerateInterpolator())
                    .withEndAction {
                        suggestions = suggestions.filter { it.track.key != key }
                        row.translationX = 0f; row.alpha = 1f
                        notifyDataSetChanged()
                    }.start()
            }
            // ورود پلکانی ردیف‌ها، فقط بار اول برای هر داده
            val animKey = "$dataVersion:$tab:$pos"
            if (animKey !in animatedRows && pos < 14) {
                animatedRows.add(animKey)
                row.alpha = 0f; row.translationY = dp(26).toFloat()
                row.animate().alpha(1f).translationY(0f)
                    .setStartDelay(pos * 45L).setDuration(380)
                    .setInterpolator(DecelerateInterpolator()).start()
            } else {
                row.alpha = 1f; row.translationY = 0f
            }
            return row
        }
    }
}
