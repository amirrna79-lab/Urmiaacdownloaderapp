package ir.urmia.acdownloader

import android.animation.ObjectAnimator
import android.animation.ValueAnimator
import android.app.DownloadManager
import android.content.ClipData
import android.content.ClipboardManager
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.content.res.ColorStateList
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Environment
import android.provider.MediaStore
import android.provider.OpenableColumns
import android.graphics.Typeface
import android.view.View
import android.view.MotionEvent
import android.view.ViewGroup
import android.view.animation.DecelerateInterpolator
import android.widget.LinearLayout
import android.widget.MediaController
import android.widget.VideoView
import android.widget.ProgressBar
import android.widget.RadioGroup
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.appcompat.app.AppCompatDelegate
import androidx.core.content.ContextCompat
import com.arthenica.ffmpegkit.FFmpegKit
import com.arthenica.ffmpegkit.FFprobeKit
import com.arthenica.ffmpegkit.ReturnCode
import com.google.android.material.button.MaterialButton
import com.google.android.material.switchmaterial.SwitchMaterial
import com.google.android.material.textfield.TextInputEditText
import com.yausername.ffmpeg.FFmpeg
import com.yausername.youtubedl_android.YoutubeDL
import com.yausername.youtubedl_android.YoutubeDLRequest
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.withContext
import okhttp3.Cookie
import okhttp3.CookieJar
import okhttp3.HttpUrl
import okhttp3.ConnectionPool
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.util.concurrent.TimeUnit
import java.security.SecureRandom
import java.security.cert.X509Certificate
import java.util.zip.ZipFile
import java.util.zip.ZipInputStream
import javax.net.ssl.SSLContext
import javax.net.ssl.TrustManager
import javax.net.ssl.X509TrustManager
import kotlin.math.ceil
import kotlin.math.max

class MainActivity : AppCompatActivity() {

    private val scope = CoroutineScope(Dispatchers.Main + SupervisorJob())
    private val maxPartBytes = 10L * 1024L * 1024L
    private val safePartBytes = (9.2 * 1024 * 1024).toLong()

    private lateinit var tvBadge: TextView
    private lateinit var viewLiveDot: View
    private lateinit var btnThemeToggle: MaterialButton
    private lateinit var tvFooter: TextView
    private var waterRippleOverlay: WaterRippleOverlay? = null
    private var fireSplashView: FireSplashView? = null
    private var isClassTabSelected = true
    private var cardPlayer: LinearLayout? = null
    private var tvPlayerTitle: TextView? = null
    private var videoPreview: VideoView? = null
    private var tvAudioBadge: TextView? = null
    private var btnPlayPause: MaterialButton? = null
    private var btnClosePlayer: MaterialButton? = null
    private var lastDownloadedPath: String? = null
    private lateinit var btnTabClass: MaterialButton
    private lateinit var btnTabSocial: MaterialButton
    private lateinit var paneClass: LinearLayout
    private lateinit var paneSocial: LinearLayout

    // Class tab views
    private lateinit var etClassUrl: TextInputEditText
    private lateinit var btnPasteClass: MaterialButton
    private lateinit var btnPickLocal: MaterialButton
    private lateinit var tvSelectedLocal: TextView
    private lateinit var rgClassOutput: RadioGroup
    private lateinit var swClassCompress: SwitchMaterial
    private lateinit var swClassSplit10Mb: SwitchMaterial
    private lateinit var btnStartClass: MaterialButton

    // Social tab views
    private lateinit var etSocialUrl: TextInputEditText
    private lateinit var btnPasteSocial: MaterialButton
    private lateinit var btnUpdateYtdlp: MaterialButton
    private lateinit var btnPickCookies: MaterialButton
    private lateinit var btnClearCookies: MaterialButton
    private lateinit var tvCookiesStatus: TextView
    private lateinit var rgSocialOutput: RadioGroup
    private lateinit var swSocialSplit10Mb: SwitchMaterial
    private lateinit var btnStartSocial: MaterialButton

    // Status & log views
    private lateinit var tvStatus: TextView
    private lateinit var tvPercent: TextView
    private lateinit var progressBar: ProgressBar
    private var btnCancelTask: MaterialButton? = null
    private var activeJob: Job? = null
    @Volatile private var stopRequested = false
    @Volatile private var activeHttpCall: okhttp3.Call? = null
    private val ytdlProcessId = "rna_ytdl"
    private lateinit var btnOpenDownloads: MaterialButton
    private lateinit var btnCopyLog: MaterialButton
    private lateinit var btnClearLog: MaterialButton
    private lateinit var tvLog: TextView

    private var selectedLocalUri: Uri? = null
    private var selectedLocalName: String? = null
    private var ytdlInitialized = false
    private var pulseAnimator: ObjectAnimator? = null
    private val loopAnimators = mutableListOf<ObjectAnimator>()
    private var displayedPercent = 0
    private val logBuilder = StringBuilder()

    private val cookiesFile: File
        get() = File(filesDir, "cookies.txt")

    private val pickFileLauncher = registerForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri: Uri? ->
        if (uri != null) {
            selectedLocalUri = uri
            selectedLocalName = queryDisplayName(uri) ?: "selected_file.zip"
            tvSelectedLocal.visibility = View.VISIBLE
            tvSelectedLocal.text = "فایل انتخاب‌شده: $selectedLocalName"
            appendLog("Selected local file: $selectedLocalName")
        }
    }

    private val pickCookiesLauncher = registerForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri: Uri? ->
        if (uri != null) {
            try {
                contentResolver.openInputStream(uri)?.use { inp ->
                    FileOutputStream(cookiesFile).use { out -> inp.copyTo(out) }
                }
                refreshCookiesUi()
                appendLog("Saved cookies.txt (${cookiesFile.length()} bytes)")
                Toast.makeText(this, "فایل کوکی ذخیره شد", Toast.LENGTH_SHORT).show()
            } catch (e: Exception) {
                appendLog("Failed to save cookies.txt: ${e.message}")
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        // Must run BEFORE super.onCreate() and only when mode differs to prevent crash/recreate loop
        try {
            val prefs = getSharedPreferences("rna_dl_prefs", Context.MODE_PRIVATE)
            val isDark = prefs.getBoolean("dark_mode", true)
            val desiredMode = if (isDark) AppCompatDelegate.MODE_NIGHT_YES else AppCompatDelegate.MODE_NIGHT_NO
            if (AppCompatDelegate.getDefaultNightMode() != desiredMode) {
                AppCompatDelegate.setDefaultNightMode(desiredMode)
            }
        } catch (_: Throwable) {
        }
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)
        bindViews()
        applyOfflineVazirmatnSafely()
        setupListeners()
        refreshCookiesUi()
        showPreviousCrashIfAny()
        try {
            startFooterGlow()
        } catch (_: Throwable) {
        }
        if (savedInstanceState == null) {
            fireSplashView?.startSplash(2850L)
        }
        initYoutubeDlAsync()
    }

    override fun dispatchTouchEvent(ev: MotionEvent): Boolean {
        if (ev.action == MotionEvent.ACTION_DOWN) {
            waterRippleOverlay?.spawn(ev.rawX, ev.rawY)
        }
        return super.dispatchTouchEvent(ev)
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putString("log_text", logBuilder.toString())
        outState.putString("status_text", tvStatus.text?.toString().orEmpty())
        outState.putInt("percent", displayedPercent)
        outState.putBoolean("is_class_tab", isClassTabSelected)
        outState.putString("class_url", etClassUrl.text?.toString().orEmpty())
        outState.putString("social_url", etSocialUrl.text?.toString().orEmpty())
        outState.putString("badge_text", tvBadge.text?.toString().orEmpty())
        outState.putString("local_uri", selectedLocalUri?.toString())
        outState.putString("local_name", selectedLocalName)
        outState.putString("last_media_path", lastDownloadedPath)
    }

    override fun onRestoreInstanceState(savedInstanceState: Bundle) {
        super.onRestoreInstanceState(savedInstanceState)
        val savedLog = savedInstanceState.getString("log_text").orEmpty()
        if (savedLog.isNotEmpty()) {
            logBuilder.clear()
            logBuilder.append(savedLog)
            tvLog.text = savedLog
        }
        val savedStatus = savedInstanceState.getString("status_text").orEmpty()
        if (savedStatus.isNotEmpty()) tvStatus.text = savedStatus
        val savedPct = savedInstanceState.getInt("percent", 0)
        displayedPercent = savedPct
        progressBar.progress = savedPct
        tvPercent.text = "$savedPct%"
        val savedBadge = savedInstanceState.getString("badge_text").orEmpty()
        if (savedBadge.isNotEmpty()) tvBadge.text = savedBadge
        val savedTab = savedInstanceState.getBoolean("is_class_tab", true)
        switchTab(savedTab)
        val savedClassUrl = savedInstanceState.getString("class_url").orEmpty()
        if (savedClassUrl.isNotEmpty()) etClassUrl.setText(savedClassUrl)
        val savedSocialUrl = savedInstanceState.getString("social_url").orEmpty()
        if (savedSocialUrl.isNotEmpty()) etSocialUrl.setText(savedSocialUrl)
        val localUriStr = savedInstanceState.getString("local_uri")
        if (!localUriStr.isNullOrEmpty()) {
            selectedLocalUri = Uri.parse(localUriStr)
            selectedLocalName = savedInstanceState.getString("local_name")
            tvSelectedLocal.visibility = View.VISIBLE
            tvSelectedLocal.text = "فایل انتخاب‌شده: ${selectedLocalName ?: "local"}"
        }
        val savedMedia = savedInstanceState.getString("last_media_path")
        if (!savedMedia.isNullOrEmpty()) {
            val f = File(savedMedia)
            if (f.exists()) loadMediaInPlayer(f, autoPlay = false)
        }
    }

    override fun onDestroy() {
        pulseAnimator?.cancel()
        pulseAnimator = null
        loopAnimators.forEach { it.cancel() }
        loopAnimators.clear()
        try { videoPreview?.stopPlayback() } catch (_: Throwable) {}
        scope.cancel()
        super.onDestroy()
    }

    private fun showPreviousCrashIfAny() {
        try {
            val crashFile = File(filesDir, "last_crash.txt")
            if (crashFile.exists() && crashFile.length() > 0) {
                val trace = crashFile.readText()
                crashFile.delete()
                appendLog("PREVIOUS CRASH LOG:\n$trace")
            }
        } catch (_: Throwable) {
        }
    }

    private fun applyOfflineVazirmatnSafely() {
        try {
            val regular = Typeface.createFromAsset(assets, "fonts/Vazirmatn-Regular.ttf")
            val bold = try {
                Typeface.createFromAsset(assets, "fonts/Vazirmatn-Bold.ttf")
            } catch (_: Throwable) {
                Typeface.create(regular, Typeface.BOLD)
            }
            val root = findViewById<ViewGroup>(android.R.id.content) ?: return
            applyFontRecursive(root, regular, bold)
        } catch (_: Throwable) {
            // Optional font asset not present or unsupported; keep crisp system sans-serif
        }
    }

    private fun applyFontRecursive(view: View, regular: Typeface, bold: Typeface) {
        if (view.id == R.id.tvLog) return // Keep terminal log monospace
        if (view is TextView) {
            val isBold = view.typeface?.isBold == true
            view.typeface = if (isBold) bold else regular
        }
        if (view is ViewGroup) {
            for (i in 0 until view.childCount) {
                applyFontRecursive(view.getChildAt(i), regular, bold)
            }
        }
    }

    private fun bindViews() {
        tvBadge = findViewById(R.id.tvBadge)
        viewLiveDot = findViewById(R.id.viewLiveDot)
        btnThemeToggle = findViewById(R.id.btnThemeToggle)
        val prefs = getSharedPreferences("rna_dl_prefs", Context.MODE_PRIVATE)
        val darkNow = prefs.getBoolean("dark_mode", true)
        btnThemeToggle.text = if (darkNow) "☀ حالت روز" else "🌙 حالت شب"
        tvFooter = findViewById(R.id.tvFooter)
        waterRippleOverlay = findViewById(R.id.waterRippleOverlay)
        fireSplashView = findViewById(R.id.fireSplashView)
        cardPlayer = findViewById(R.id.cardPlayer)
        tvPlayerTitle = findViewById(R.id.tvPlayerTitle)
        videoPreview = findViewById(R.id.videoPreview)
        tvAudioBadge = findViewById(R.id.tvAudioBadge)
        btnPlayPause = findViewById(R.id.btnPlayPause)
        btnClosePlayer = findViewById(R.id.btnClosePlayer)
        try {
            val controller = MediaController(this)
            controller.setAnchorView(videoPreview)
            videoPreview?.setMediaController(controller)
        } catch (_: Throwable) {
        }
        btnTabClass = findViewById(R.id.btnTabClass)
        btnTabSocial = findViewById(R.id.btnTabSocial)
        paneClass = findViewById(R.id.paneClass)
        paneSocial = findViewById(R.id.paneSocial)

        etClassUrl = findViewById(R.id.etClassUrl)
        btnPasteClass = findViewById(R.id.btnPasteClass)
        btnPickLocal = findViewById(R.id.btnPickLocal)
        tvSelectedLocal = findViewById(R.id.tvSelectedLocal)
        rgClassOutput = findViewById(R.id.rgClassOutput)
        swClassCompress = findViewById(R.id.swClassCompress)
        swClassSplit10Mb = findViewById(R.id.swClassSplit10Mb)
        btnStartClass = findViewById(R.id.btnStartClass)

        etSocialUrl = findViewById(R.id.etSocialUrl)
        btnPasteSocial = findViewById(R.id.btnPasteSocial)
        btnUpdateYtdlp = findViewById(R.id.btnUpdateYtdlp)
        btnPickCookies = findViewById(R.id.btnPickCookies)
        btnClearCookies = findViewById(R.id.btnClearCookies)
        tvCookiesStatus = findViewById(R.id.tvCookiesStatus)
        rgSocialOutput = findViewById(R.id.rgSocialOutput)
        swSocialSplit10Mb = findViewById(R.id.swSocialSplit10Mb)
        btnStartSocial = findViewById(R.id.btnStartSocial)

        tvStatus = findViewById(R.id.tvStatus)
        tvPercent = findViewById(R.id.tvPercent)
        progressBar = findViewById(R.id.progressBar)
        btnCancelTask = findViewById(R.id.btnCancelTask)
        btnOpenDownloads = findViewById(R.id.btnOpenDownloads)
        btnCopyLog = findViewById(R.id.btnCopyLog)
        btnClearLog = findViewById(R.id.btnClearLog)
        tvLog = findViewById(R.id.tvLog)
    }

    private fun bounce(view: View) {
        view.animate().scaleX(0.95f).scaleY(0.95f).setDuration(80).withEndAction {
            view.animate().scaleX(1f).scaleY(1f).setDuration(120).start()
        }.start()
    }

    private fun startFooterGlow() {
        loopAnimators.forEach { it.cancel() }
        loopAnimators.clear()
        fun track(anim: ObjectAnimator) {
            loopAnimators.add(anim)
            anim.start()
        }
        track(ObjectAnimator.ofFloat(tvFooter, "alpha", 0.5f, 1f).apply {
            duration = 1800
            repeatMode = ValueAnimator.REVERSE
            repeatCount = ValueAnimator.INFINITE
        })
        track(ObjectAnimator.ofFloat(viewLiveDot, "alpha", 0.35f, 1f).apply {
            duration = 950
            repeatMode = ValueAnimator.REVERSE
            repeatCount = ValueAnimator.INFINITE
        })
        track(ObjectAnimator.ofFloat(viewLiveDot, "scaleX", 0.8f, 1.25f).apply {
            duration = 950
            repeatMode = ValueAnimator.REVERSE
            repeatCount = ValueAnimator.INFINITE
        })
        track(ObjectAnimator.ofFloat(viewLiveDot, "scaleY", 0.8f, 1.25f).apply {
            duration = 950
            repeatMode = ValueAnimator.REVERSE
            repeatCount = ValueAnimator.INFINITE
        })
    }

    private fun setPulseActive(active: Boolean, badgeLabel: String) {
        tvBadge.text = badgeLabel
        pulseAnimator?.cancel()
        if (active) {
            pulseAnimator = ObjectAnimator.ofFloat(tvBadge, "alpha", 0.45f, 1f).apply {
                duration = 650
                repeatMode = ValueAnimator.REVERSE
                repeatCount = ValueAnimator.INFINITE
                start()
            }
            ObjectAnimator.ofFloat(progressBar, "alpha", 0.78f, 1f).apply {
                duration = 700
                repeatMode = ValueAnimator.REVERSE
                repeatCount = 2
                start()
            }
        } else {
            tvBadge.alpha = 1f
            progressBar.alpha = 1f
        }
    }

    private fun animateProgressTo(target: Int) {
        val clamped = target.coerceIn(0, 100)
        ObjectAnimator.ofInt(progressBar, "progress", progressBar.progress, clamped).apply {
            duration = 280
            interpolator = DecelerateInterpolator()
            start()
        }
        ValueAnimator.ofInt(displayedPercent, clamped).apply {
            duration = 260
            addUpdateListener { anim ->
                val v = anim.animatedValue as Int
                displayedPercent = v
                tvPercent.text = "$v%"
            }
            start()
        }
    }

    private fun setupListeners() {
        btnThemeToggle.setOnClickListener {
            bounce(it)
            val prefs = getSharedPreferences("rna_dl_prefs", Context.MODE_PRIVATE)
            val nextDark = !prefs.getBoolean("dark_mode", true)
            prefs.edit().putBoolean("dark_mode", nextDark).commit()
            val desired = if (nextDark) AppCompatDelegate.MODE_NIGHT_YES else AppCompatDelegate.MODE_NIGHT_NO
            if (AppCompatDelegate.getDefaultNightMode() != desired) {
                AppCompatDelegate.setDefaultNightMode(desired)
            }
        }
        btnTabClass.setOnClickListener { bounce(it); switchTab(showClass = true) }
        btnTabSocial.setOnClickListener { bounce(it); switchTab(showClass = false) }

        btnPasteClass.setOnClickListener { bounce(it); pasteInto(etClassUrl) }
        btnPasteSocial.setOnClickListener { bounce(it); pasteInto(etSocialUrl) }

        btnPickLocal.setOnClickListener {
            bounce(it)
            pickFileLauncher.launch(arrayOf("application/zip", "video/mp4", "*/*"))
        }
        btnPickCookies.setOnClickListener {
            bounce(it)
            pickCookiesLauncher.launch(arrayOf("text/plain", "*/*"))
        }
        btnClearCookies.setOnClickListener {
            if (cookiesFile.exists()) cookiesFile.delete()
            refreshCookiesUi()
            appendLog("Cleared cookies.txt")
        }

        btnStartClass.setOnClickListener { bounce(it); startClassPipeline() }
        btnStartSocial.setOnClickListener { bounce(it); startSocialPipeline() }
        btnUpdateYtdlp.setOnClickListener { bounce(it); updateYoutubeDl(autoTrigger = false) }

        btnCancelTask?.setOnClickListener {
            bounce(it)
            stopRequested = true
            try { activeHttpCall?.cancel() } catch (_: Throwable) {}
            activeHttpCall = null
            try { FFmpegKit.cancel() } catch (_: Throwable) {}
            try { YoutubeDL.getInstance().destroyProcessById(ytdlProcessId) } catch (_: Throwable) {}
            activeJob?.cancel()
            activeJob = null
            appendLog("⏹ All downloads and conversions stopped by user.")
            tvStatus.text = "وضعیت: متوقف شد ⏹"
            setBusy(false, "STOPPED")
        }
        btnOpenDownloads.setOnClickListener {
            bounce(it)
            try {
                startActivity(Intent(DownloadManager.ACTION_VIEW_DOWNLOADS))
            } catch (_: Exception) {
                Toast.makeText(this, "پوشه Downloads را در مدیریت فایل باز کنید", Toast.LENGTH_SHORT).show()
            }
        }
        btnCopyLog.setOnClickListener {
            bounce(it)
            val cb = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
            cb.setPrimaryClip(ClipData.newPlainText("Rna dl_LOG", tvLog.text))
            Toast.makeText(this, "لاگ کپی شد", Toast.LENGTH_SHORT).show()
        }
        btnPlayPause?.setOnClickListener {
            bounce(it)
            val vv = videoPreview ?: return@setOnClickListener
            try {
                if (vv.isPlaying) {
                    vv.pause()
                    btnPlayPause?.text = "▶ ادامه پخش"
                } else {
                    vv.start()
                    btnPlayPause?.text = "⏸ توقف موقت"
                }
            } catch (_: Throwable) {
            }
        }
        btnClosePlayer?.setOnClickListener {
            bounce(it)
            try {
                videoPreview?.stopPlayback()
            } catch (_: Throwable) {
            }
            cardPlayer?.visibility = View.GONE
            lastDownloadedPath = null
        }
        btnClearLog.setOnClickListener {
            bounce(it)
            logBuilder.clear()
            tvLog.text = "Rna dl ready..."
            animateProgressTo(0)
        }
    }

    private fun refreshCookiesUi() {
        val hasCookies = cookiesFile.exists() && cookiesFile.length() > 10
        btnClearCookies.visibility = if (hasCookies) View.VISIBLE else View.GONE
        tvCookiesStatus.text = if (hasCookies) {
            "کوکی اینستاگرام: فعال ✅ (${cookiesFile.length() / 1024} KB)"
        } else {
            "کوکی اینستاگرام: تنظیم نشده (اختیاری)"
        }
    }

    private fun switchTab(showClass: Boolean) {
        isClassTabSelected = showClass
        val showing = if (showClass) paneClass else paneSocial
        val hiding = if (showClass) paneSocial else paneClass

        hiding.visibility = View.GONE
        showing.alpha = 0f
        showing.translationY = 18f
        showing.visibility = View.VISIBLE
        showing.animate().alpha(1f).translationY(0f).setDuration(220).start()

        val activeBg = ColorStateList.valueOf(ContextCompat.getColor(this, R.color.neon_cyan))
        val clearBg = ColorStateList.valueOf(ContextCompat.getColor(this, android.R.color.transparent))
        val activeText = ContextCompat.getColor(this, R.color.tab_active_text)
        val idleText = ContextCompat.getColor(this, R.color.text_secondary)

        btnTabClass.backgroundTintList = if (showClass) activeBg else clearBg
        btnTabClass.setTextColor(if (showClass) activeText else idleText)
        btnTabSocial.backgroundTintList = if (!showClass) activeBg else clearBg
        btnTabSocial.setTextColor(if (!showClass) activeText else idleText)
    }

    private fun loadMediaInPlayer(file: File, autoPlay: Boolean = true) {
        if (!file.exists() || file.length() < 1024) return
        lastDownloadedPath = file.absolutePath
        val isAudio = file.extension.equals("mp3", true) || file.extension.equals("m4a", true)
        tvPlayerTitle?.text = (if (isAudio) "🎵 " else "🎬 ") + file.name
        tvAudioBadge?.visibility = if (isAudio) View.VISIBLE else View.GONE
        cardPlayer?.visibility = View.VISIBLE
        btnPlayPause?.text = if (autoPlay) "⏸ توقف موقت" else "▶ پخش"
        try {
            val vv = videoPreview ?: return
            vv.setVideoURI(Uri.fromFile(file))
            vv.setOnPreparedListener { mp ->
                mp.isLooping = false
                if (autoPlay) {
                    vv.start()
                    btnPlayPause?.text = "⏸ توقف موقت"
                }
            }
            vv.setOnCompletionListener {
                btnPlayPause?.text = "▶ پخش دوباره"
            }
            vv.setOnErrorListener { _, _, _ ->
                appendLog("Player warning: could not preview ${file.name}")
                true
            }
        } catch (t: Throwable) {
            appendLog("Player error: ${t.message}")
        }
    }

    private fun pasteInto(target: TextInputEditText) {
        val cb = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        val text = cb.primaryClip?.getItemAt(0)?.coerceToText(this)?.toString()?.trim().orEmpty()
        if (text.isNotEmpty()) target.setText(text)
        else Toast.makeText(this, "کلیپ‌بورد خالی است", Toast.LENGTH_SHORT).show()
    }

    private fun initYoutubeDlAsync() {
        scope.launch {
            withContext(Dispatchers.IO) {
                try {
                    YoutubeDL.getInstance().init(applicationContext)
                    FFmpeg.getInstance().init(applicationContext)
                    ytdlInitialized = true
                    postLog("Engine ready: FFmpegKit 8.1.9 + yt-dlp.")
                } catch (t: Throwable) {
                    postLog("Init warning: ${t.javaClass.simpleName}: ${t.message}")
                }
            }
        }
    }

    private fun setBusy(busy: Boolean, badge: String = if (busy) "RUNNING" else "READY") {
        btnStartClass.isEnabled = !busy
        btnStartSocial.isEnabled = !busy
        btnPickLocal.isEnabled = !busy
        btnUpdateYtdlp.isEnabled = !busy
        btnPickCookies.isEnabled = !busy
        btnCancelTask?.visibility = if (busy) View.VISIBLE else View.GONE
        setPulseActive(busy, badge)
    }

    private fun queryDisplayName(uri: Uri): String? {
        contentResolver.query(uri, null, null, null, null)?.use { cursor ->
            val idx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
            if (idx >= 0 && cursor.moveToFirst()) return cursor.getString(idx)
        }
        return null
    }

    private fun appendLog(line: String) {
        logBuilder.append(line).append("\n")
        tvLog.text = logBuilder.toString()
    }

    private suspend fun postStatus(text: String) = withContext(Dispatchers.Main) {
        tvStatus.text = "وضعیت: $text"
    }

    private suspend fun postLog(text: String) = withContext(Dispatchers.Main) {
        appendLog(text)
    }

    private suspend fun postProgress(pct: Int) = withContext(Dispatchers.Main) {
        animateProgressTo(pct)
    }

    private fun sanitizeSlug(raw: String): String {
        return raw.trim().replace(Regex("[^A-Za-z0-9_-]+"), "_").ifEmpty { "recording" }
    }

    private fun isSafeHttpUrl(raw: String): Boolean {
        val u = Uri.parse(raw.trim())
        val scheme = u.scheme?.lowercase().orEmpty()
        return (scheme == "https" || scheme == "http") && !u.host.isNullOrBlank()
    }

    private fun formatMb(bytes: Long): String {
        return String.format("%.1f MB", bytes / (1024.0 * 1024.0))
    }

    private fun createClient(allowUrmiaIncompleteChain: Boolean = false): OkHttpClient {
        val cookieStore = mutableMapOf<String, MutableList<Cookie>>()
        val jar = object : CookieJar {
            override fun saveFromResponse(url: HttpUrl, cookies: List<Cookie>) {
                val list = cookieStore.getOrPut(url.host) { mutableListOf() }
                for (c in cookies) {
                    list.removeAll { it.name == c.name }
                    list.add(c)
                }
            }

            override fun loadForRequest(url: HttpUrl): List<Cookie> {
                return cookieStore[url.host].orEmpty()
            }
        }
        val builder = OkHttpClient.Builder()
            .cookieJar(jar)
            .followRedirects(true)
            .followSslRedirects(true)
            .connectionPool(ConnectionPool(5, 2, TimeUnit.MINUTES))
            .retryOnConnectionFailure(true)
            .connectTimeout(20, TimeUnit.SECONDS)
            .readTimeout(60, TimeUnit.SECONDS)

        if (allowUrmiaIncompleteChain) {
            val trustAll = arrayOf<TrustManager>(object : X509TrustManager {
                override fun checkClientTrusted(chain: Array<out X509Certificate>?, authType: String?) {}
                override fun checkServerTrusted(chain: Array<out X509Certificate>?, authType: String?) {}
                override fun getAcceptedIssuers(): Array<X509Certificate> = emptyArray()
            })
            val sslCtx = SSLContext.getInstance("TLS")
            sslCtx.init(null, trustAll, SecureRandom())
            builder.sslSocketFactory(sslCtx.socketFactory, trustAll[0] as X509TrustManager)
            builder.hostnameVerifier { host, _ ->
                host.equals("urmia.ac.ir", ignoreCase = true) || host.endsWith(".urmia.ac.ir", ignoreCase = true)
            }
        }
        return builder.build()
    }

    // =========================================================================
    // TAB 1: ADOBE CONNECT CLASS DOWNLOADER (NO LMS LOGIN)
    // =========================================================================
    private fun startClassPipeline() {
        val rawUrl = etClassUrl.text?.toString()?.trim().orEmpty()
        val localUri = selectedLocalUri
        if (rawUrl.isEmpty() && localUri == null) {
            tvStatus.text = "وضعیت: لینک کلاس یا فایل محلی را وارد کنید"
            return
        }

        val outputMode = when (rgClassOutput.checkedRadioButtonId) {
            R.id.rbClassAudioOnly -> "audio"
            R.id.rbClassVideoOnly -> "video"
            else -> "both"
        }
        val extraCompress = swClassCompress.isChecked
        val shouldSplit = swClassSplit10Mb.isChecked

        stopRequested = false
        setBusy(true, "ACTIVE")
        animateProgressTo(0)
        logBuilder.clear()
        appendLog("Starting Adobe Connect (mode=$outputMode, compress=$extraCompress, split10MB=$shouldSplit)...")

        activeJob = scope.launch {
            try {
                val folderLabel = withContext(Dispatchers.IO) {
                    val baseWorkDir = getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS) ?: filesDir
                    var slug = "recording"
                    val sourceFile: File

                    if (localUri != null && rawUrl.isEmpty()) {
                        val name = selectedLocalName ?: "local_class.zip"
                        slug = sanitizeSlug(name.substringBeforeLast('.').removePrefix("class_"))
                        val classDir = File(baseWorkDir, "Class_$slug").apply { mkdirs() }
                        val ext = name.substringAfterLast('.', "zip").lowercase()
                        val copied = File(classDir, "input_$slug.$ext")
                        postStatus("در حال کپی فایل محلی...")
                        contentResolver.openInputStream(localUri)?.use { inp ->
                            FileOutputStream(copied).use { out -> inp.copyTo(out) }
                        } ?: throw RuntimeException("Could not open local file.")
                        sourceFile = copied
                        postLog("Loaded local file: $name (${formatMb(copied.length())})")
                        postProgress(35)
                    } else {
                        val uri = Uri.parse(rawUrl)
                        if (!isSafeHttpUrl(rawUrl)) {
                            throw RuntimeException("Invalid URL. Enter full https://vc1.urmia.ac.ir/... link.")
                        }
                        val origin = "${uri.scheme}://${uri.host}"
                        slug = sanitizeSlug(uri.pathSegments.firstOrNull() ?: "recording")
                        val sessionToken = uri.getQueryParameter("session")

                        val classDir = File(baseWorkDir, "Class_$slug").apply { mkdirs() }
                        val zipFile = File(classDir, "class_$slug.zip")

                        if (zipFile.exists() && isZipComplete(zipFile) && zipFile.length() > 100 * 1024) {
                            postLog("Using verified ZIP: ${zipFile.name} (${formatMb(zipFile.length())})")
                            sourceFile = zipFile
                            postProgress(50)
                        } else {
                            postStatus("در حال دانلود فایل خام کلاس...")
                            val host = uri.host?.lowercase().orEmpty()
                            val isUrmiaHost = host == "urmia.ac.ir" || host.endsWith(".urmia.ac.ir")
                            try {
                                downloadWithResume(createClient(false), origin, slug, sessionToken, zipFile)
                            } catch (sslErr: Exception) {
                                val errMsg = sslErr.message.orEmpty()
                                if (isUrmiaHost && (errMsg.contains("Trust anchor", true) || errMsg.contains("CertPath", true) || errMsg.contains("SSL", true))) {
                                    postLog("Detected incomplete SSL cert chain on $host. Retrying with scoped Urmia TLS fallback...")
                                    downloadWithResume(createClient(true), origin, slug, sessionToken, zipFile)
                                } else {
                                    throw sslErr
                                }
                            }
                            sourceFile = zipFile
                        }
                    }

                    val classDir = File(baseWorkDir, "Class_$slug").apply { mkdirs() }
                    val outExt = if (outputMode == "audio") "mp3" else "mp4"
                    val outMime = if (outputMode == "audio") "audio/mpeg" else "video/mp4"
                    val suffix = when (outputMode) {
                        "audio" -> "_audio"
                        "video" -> "_video_only"
                        else -> ""
                    }
                    val finalOutput = File(classDir, "class_${slug}${suffix}.$outExt")

                    if (sourceFile.extension.equals("mp4", true) && outputMode == "both" && !extraCompress) {
                        sourceFile.copyTo(finalOutput, overwrite = true)
                    } else if (sourceFile.extension.equals("mp4", true)) {
                        postStatus("در حال پردازش با FFmpeg...")
                        postProgress(72)
                        convertMediaStreams(sourceFile, sourceFile, finalOutput, outputMode, extraCompress)
                    } else {
                        postStatus("در حال استخراج فایل‌های کلاس...")
                        postProgress(62)
                        val extractDir = File(classDir, "extracted").apply {
                            deleteRecursively()
                            mkdirs()
                        }
                        val count = extractZipSafe(sourceFile, extractDir)
                        if (count == 0) throw RuntimeException("No files extracted from ZIP.")
                        postLog("Extracted $count file(s).")

                        val (videoFile, audioFile) = pickMediaFiles(extractDir)
                            ?: throw RuntimeException("No .flv streams found in ZIP.")

                        postLog("Video: ${videoFile.name} (${formatMb(videoFile.length())})")
                        postLog("Audio: ${audioFile.name} (${formatMb(audioFile.length())})")
                        postStatus("در حال تبدیل با FFmpeg...")
                        postProgress(76)
                        convertMediaStreams(videoFile, audioFile, finalOutput, outputMode, extraCompress)
                        extractDir.deleteRecursively()
                    }

                    postLog("Created: ${finalOutput.name} (${formatMb(finalOutput.length())})")
                    postProgress(90)

                    val publicFolder = "${Environment.DIRECTORY_DOWNLOADS}/Class_$slug"
                    postStatus("در حال ذخیره در Downloads...")
                    saveToPublicDownloads(finalOutput, publicFolder, outMime)
                    withContext(Dispatchers.Main) {
                        loadMediaInPlayer(finalOutput, autoPlay = false)
                    }

                    if (shouldSplit) {
                        postStatus("در حال تقسیم به پارت‌های ۱۰ مگابایتی...")
                        val partsDir = File(classDir, "parts_10mb").apply { mkdirs() }
                        val parts = if (outputMode == "audio") {
                            splitMp3To10Mb(finalOutput, partsDir)
                        } else {
                            splitMp4To10Mb(finalOutput, partsDir)
                        }
                        for (p in parts) {
                            saveToPublicDownloads(p, "$publicFolder/parts_10mb", outMime)
                            postLog("Part: ${p.name} (${formatMb(p.length())})")
                        }
                        "Class_$slug (${parts.size} parts)"
                    } else {
                        "Class_$slug"
                    }
                }

                animateProgressTo(100)
                tvStatus.text = "وضعیت: انجام شد ✅ (Downloads/$folderLabel)"
                setBusy(false, "DONE")
            } catch (e: Exception) {
                appendLog("ERROR: ${e.message}")
                tvStatus.text = "وضعیت: خطا ❌"
                setBusy(false, "ERROR")
            }
        }
    }

    // =========================================================================
    // TAB 2: YOUTUBE / INSTAGRAM DOWNLOADER (yt-dlp + cookies + auto-update)
    // =========================================================================
    private fun startSocialPipeline() {
        val url = etSocialUrl.text?.toString()?.trim().orEmpty()
        if (url.isEmpty() || !isSafeHttpUrl(url)) {
            tvStatus.text = "وضعیت: یک لینک معتبر http/https وارد کنید"
            return
        }

        val mode = when (rgSocialOutput.checkedRadioButtonId) {
            R.id.rbSocial720 -> "720p"
            R.id.rbSocialAudio -> "audio"
            else -> "best"
        }
        val shouldSplit = swSocialSplit10Mb.isChecked

        stopRequested = false
        setBusy(true, "ACTIVE")
        animateProgressTo(0)
        logBuilder.clear()
        appendLog("Starting Social download (mode=$mode, split10MB=$shouldSplit)...")

        activeJob = scope.launch {
            try {
                val summary = withContext(Dispatchers.IO) {
                    if (!ytdlInitialized) {
                        postStatus("در حال راه‌اندازی yt-dlp...")
                        YoutubeDL.getInstance().init(applicationContext)
                        FFmpeg.getInstance().init(applicationContext)
                        ytdlInitialized = true
                    }

                    val baseWorkDir = getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS) ?: filesDir
                    val socialDir = File(baseWorkDir, "SocialDownloads_${System.currentTimeMillis()}").apply { mkdirs() }

                    val hasCookies = cookiesFile.exists() && cookiesFile.length() > 10
                    val isYoutube = url.contains("youtube.com", true) || url.contains("youtu.be", true)

                    fun buildRequest(targetUrl: String, clientProfile: String? = null): YoutubeDLRequest {
                        val req = YoutubeDLRequest(targetUrl)
                        req.addOption("--no-mtime")
                        req.addOption("--no-update")
                        req.addOption("--geo-bypass")
                        req.addOption("--concurrent-fragments", "4")
                        req.addOption("--restrict-filenames")
                        req.addOption("--extractor-retries", "3")
                        req.addOption("--socket-timeout", "25")
                        req.addOption(
                            "--user-agent",
                            "Mozilla/5.0 (Linux; Android 14; Pixel 8) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Mobile Safari/537.36"
                        )
                        if (clientProfile != null) {
                            req.addOption("--extractor-args", "youtube:player_client=$clientProfile")
                        }
                        if (hasCookies) {
                            req.addOption("--cookies", cookiesFile.absolutePath)
                        }
                        req.addOption("-o", "${socialDir.absolutePath}/%(title).60s.%(ext)s")

                        when (mode) {
                            "audio" -> {
                                req.addOption("-x")
                                req.addOption("--audio-format", "mp3")
                                req.addOption("--audio-quality", "128K")
                            }
                            "720p" -> {
                                req.addOption("-f", "bestvideo[height<=720][ext=mp4]+bestaudio[ext=m4a]/best[height<=720]/best")
                                req.addOption("--merge-output-format", "mp4")
                            }
                            else -> {
                                req.addOption("-f", "bestvideo[ext=mp4]+bestaudio[ext=m4a]/best[ext=mp4]/best")
                                req.addOption("--merge-output-format", "mp4")
                            }
                        }
                        return req
                    }

                    fun runYtdl(clientProfile: String?): com.yausername.youtubedl_android.YoutubeDLResponse {
                        return YoutubeDL.getInstance().execute(buildRequest(url, clientProfile), ytdlProcessId) { progress, _, line ->
                            scope.launch(Dispatchers.Main) {
                                if (progress >= 0f) animateProgressTo(progress.toInt())
                                if (line.isNotBlank()) appendLog(line)
                            }
                        }
                    }

                    if (hasCookies) {
                        postLog("Using saved cookies.txt.")
                    }

                    val profiles = if (isYoutube && !hasCookies) {
                        listOf<String?>(null, "ios,mweb", "android_vr,ios")
                    } else {
                        listOf<String?>(null)
                    }

                    var response: com.yausername.youtubedl_android.YoutubeDLResponse? = null
                    var lastError: Exception? = null

                    for ((idx, profile) in profiles.withIndex()) {
                        try {
                            val label = profile ?: "default"
                            postStatus("در حال دانلود (حالت $label)...")
                            if (idx > 0) postLog("Retrying with alternate YouTube client: $label")
                            response = runYtdl(profile)
                            if (response.exitCode == 0) break
                        } catch (e: Exception) {
                            lastError = e
                            postLog("Attempt ${idx + 1} failed: ${e.message?.take(180)}")
                        }
                    }

                    // Final automatic recovery: update yt-dlp NIGHTLY and retry once
                    if (response == null || response.exitCode != 0) {
                        val msg = lastError?.message.orEmpty()
                        if (msg.contains("bot", true) || msg.contains("login", true) || msg.contains("Instagram", true) || msg.contains("older than", true) || response == null) {
                            postLog("Auto-updating yt-dlp NIGHTLY and trying final fallback...")
                            postStatus("در حال آپدیت خودکار yt-dlp و تلاش نهایی...")
                            try {
                                val upd = YoutubeDL.getInstance().updateYoutubeDL(applicationContext, YoutubeDL.UpdateChannel.NIGHTLY)
                                postLog("Update: $upd")
                            } catch (ue: Exception) {
                                postLog("Update warning: ${ue.message}")
                            }
                            response = runYtdl(if (isYoutube && !hasCookies) "ios,mweb" else null)
                        } else if (lastError != null) {
                            throw lastError
                        }
                    }

                    if (response?.exitCode != 0) {
                        throw RuntimeException("Download failed. For locked Instagram reels, attach cookies.txt.")
                    }

                    val mainFile = socialDir.listFiles { f -> f.isFile && f.length() > 10 * 1024 }
                        ?.sortedByDescending { it.length() }?.firstOrNull()
                        ?: throw RuntimeException("No output file produced.")

                    val outMime = if (mainFile.extension.equals("mp3", true)) "audio/mpeg" else "video/mp4"
                    val publicSub = "${Environment.DIRECTORY_DOWNLOADS}/SocialDownloads"
                    saveToPublicDownloads(mainFile, publicSub, outMime)
                    postLog("Saved: ${mainFile.name} (${formatMb(mainFile.length())})")
                    withContext(Dispatchers.Main) {
                        loadMediaInPlayer(mainFile, autoPlay = false)
                    }

                    if (shouldSplit) {
                        postStatus("در حال تقسیم به پارت‌های ۱۰ مگابایتی...")
                        val partsDir = File(socialDir, "parts_10mb").apply { mkdirs() }
                        val parts = if (mainFile.extension.equals("mp3", true)) {
                            splitMp3To10Mb(mainFile, partsDir)
                        } else {
                            splitMp4To10Mb(mainFile, partsDir)
                        }
                        for (p in parts) {
                            saveToPublicDownloads(p, "$publicSub/parts_10mb", outMime)
                            postLog("Part: ${p.name} (${formatMb(p.length())})")
                        }
                        "SocialDownloads (${parts.size} parts)"
                    } else {
                        "SocialDownloads/${mainFile.name}"
                    }
                }

                animateProgressTo(100)
                tvStatus.text = "وضعیت: دانلود کامل شد ✅ (Downloads/$summary)"
                setBusy(false, "DONE")
            } catch (e: Exception) {
                val msg = e.message.orEmpty()
                appendLog("ERROR: $msg")
                if (msg.contains("login", true) || msg.contains("cookies", true) || msg.contains("rate-limit", true)) {
                    appendLog("TIP: Export cookies.txt from browser and load it with the button above.")
                    tvStatus.text = "وضعیت: اینستاگرام لاگین می‌خواهد — cookies.txt اضافه کنید"
                } else {
                    tvStatus.text = "وضعیت: خطا ❌"
                }
                setBusy(false, "ERROR")
            }
        }
    }

    private fun updateYoutubeDl(autoTrigger: Boolean) {
        setBusy(true, "UPDATING")
        tvStatus.text = "وضعیت: در حال به‌روزرسانی yt-dlp (Nightly)..."
        appendLog("Updating yt-dlp to latest NIGHTLY build...")
        scope.launch {
            try {
                val status = withContext(Dispatchers.IO) {
                    if (!ytdlInitialized) {
                        YoutubeDL.getInstance().init(applicationContext)
                        FFmpeg.getInstance().init(applicationContext)
                        ytdlInitialized = true
                    }
                    YoutubeDL.getInstance().updateYoutubeDL(applicationContext, YoutubeDL.UpdateChannel.NIGHTLY)
                }
                appendLog("Update status: $status")
                if (!autoTrigger) tvStatus.text = "وضعیت: yt-dlp به آخرین نسخه آپدیت شد ✅"
                setBusy(false, "READY")
            } catch (t: Throwable) {
                appendLog("Update failed: ${t.javaClass.simpleName}: ${t.message}")
                if (!autoTrigger) tvStatus.text = "وضعیت: خطا در به‌روزرسانی ❌"
                setBusy(false, "ERROR")
            }
        }
    }

    // =========================================================================
    // HELPERS
    // =========================================================================
    private fun isZipHeader(file: File): Boolean {
        if (!file.exists() || file.length() < 4) return false
        FileInputStream(file).use { input ->
            val h = ByteArray(2)
            return input.read(h) == 2 && h[0] == 'P'.code.toByte() && h[1] == 'K'.code.toByte()
        }
    }

    private fun isZipComplete(file: File): Boolean {
        if (!isZipHeader(file)) return false
        return try {
            ZipFile(file).use { zf ->
                zf.size() > 0
            }
        } catch (_: Throwable) {
            false
        }
    }

    private suspend fun downloadWithResume(
        client: OkHttpClient,
        origin: String,
        slug: String,
        sessionToken: String?,
        dest: File
    ) {
        val meetingUrl = "$origin/$slug/" + if (!sessionToken.isNullOrEmpty()) "?session=$sessionToken" else ""
        try {
            client.newCall(Request.Builder().url(meetingUrl).build()).execute().close()
        } catch (_: Exception) {}

        var zipUrl = "$origin/$slug/output/record.zip?download=zip"
        if (!sessionToken.isNullOrEmpty()) zipUrl += "&session=$sessionToken"
        postLog("Download URL: $zipUrl")

        if (dest.exists() && !isZipHeader(dest)) dest.delete()

        var totalBytes = -1L
        val maxAttempts = 10

        for (attempt in 1..maxAttempts) {
            var downloaded = if (dest.exists()) dest.length() else 0L
            val req = Request.Builder()
                .url(zipUrl)
                .header("User-Agent", "Mozilla/5.0 (Linux; Android 13) AppleWebKit/537.36 Chrome/120.0 Mobile Safari/537.36")
                .apply { if (downloaded > 0) header("Range", "bytes=$downloaded-") }
                .build()

            postLog(if (downloaded > 0) "Resume $attempt/$maxAttempts from ${formatMb(downloaded)}" else "Attempt $attempt/$maxAttempts")

            try {
                if (stopRequested) throw RuntimeException("Stopped by user.")
                val call = client.newCall(req)
                activeHttpCall = call
                call.execute().use { resp ->
                    if (resp.code == 416) return
                    if (!resp.isSuccessful) throw RuntimeException("HTTP ${resp.code}")

                    val ct = resp.header("Content-Type").orEmpty().lowercase()
                    if (ct.contains("html") || ct.contains("text")) {
                        throw RuntimeException("Server returned HTML instead of ZIP (session expired).")
                    }

                    val cr = resp.header("Content-Range")
                    if (!cr.isNullOrEmpty() && cr.contains("/")) {
                        totalBytes = cr.substringAfterLast("/").trim().toLongOrNull() ?: totalBytes
                    } else if (resp.code == 200) {
                        downloaded = 0L
                        totalBytes = resp.body?.contentLength() ?: -1L
                    }

                    val append = resp.code == 206 && downloaded > 0
                    val bodyStream = resp.body?.byteStream() ?: throw RuntimeException("Empty body")
                    FileOutputStream(dest, append).use { out ->
                        val buf = ByteArray(256 * 1024)
                        var lastPct = -1
                        while (true) {
                            if (stopRequested) throw RuntimeException("Stopped by user.")
                            val n = bodyStream.read(buf)
                            if (n == -1) break
                            out.write(buf, 0, n)
                            downloaded += n
                            if (totalBytes > 0) {
                                // Map download progress 0..60% so conversion fills 60..100%
                                val pct = ((downloaded * 60) / totalBytes).toInt().coerceIn(0, 60)
                                if (pct != lastPct) {
                                    lastPct = pct
                                    postProgress(pct)
                                }
                            }
                        }
                    }

                    if (totalBytes <= 0 || downloaded >= totalBytes) {
                        if (!isZipHeader(dest)) throw RuntimeException("File is not a valid ZIP.")
                        postLog("ZIP downloaded: ${formatMb(dest.length())}")
                        return
                    }
                    postLog("Partial (${formatMb(downloaded)} / ${formatMb(totalBytes)}). Retrying...")
                }
            } catch (e: Exception) {
                if (stopRequested) throw e
                val em = e.message.orEmpty()
                if (em.contains("Trust anchor", true) || em.contains("CertPathValidatorException", true)) {
                    throw e
                }
                postLog("Interrupted: $em")
                if (attempt == maxAttempts) throw e
                Thread.sleep(2500)
            }
        }
    }

    private suspend fun extractZipSafe(zipFile: File, outDir: File): Int {
        var count = 0
        try {
            ZipInputStream(FileInputStream(zipFile)).use { zis ->
                var entry = zis.nextEntry
                while (entry != null) {
                    val target = File(outDir, entry.name)
                    if (!target.canonicalPath.startsWith(outDir.canonicalPath + File.separator)) {
                        postLog("Blocked unsafe ZIP entry: ${entry.name}")
                        entry = zis.nextEntry
                        continue
                    }
                    if (entry.isDirectory) {
                        target.mkdirs()
                    } else {
                        target.parentFile?.mkdirs()
                        try {
                            FileOutputStream(target).use { out ->
                                val buf = ByteArray(256 * 1024)
                                while (true) {
                                    val n = zis.read(buf)
                                    if (n <= 0) break
                                    out.write(buf, 0, n)
                                }
                            }
                            if (target.length() > 0) count++
                        } catch (e: Exception) {
                            postLog("CRC/stream warning on ${entry.name} (partial kept): ${e.message}")
                        }
                    }
                    entry = zis.nextEntry
                }
            }
        } catch (e: Exception) {
            postLog("ZIP stream warning: ${e.message}")
        }
        return count
    }

    private fun pickMediaFiles(extractDir: File): Pair<File, File>? {
        val flvFiles = extractDir.walkTopDown()
            .filter { it.isFile && it.extension.equals("flv", true) && it.length() > 0 }
            .sortedByDescending { it.length() }
            .toList()
        if (flvFiles.isEmpty()) return null
        val screenshare = flvFiles.firstOrNull { it.name.contains("screenshare", true) }
        val camera = flvFiles.firstOrNull { it.name.contains("camera", true) || it.name.contains("voip", true) }
        return Pair(screenshare ?: flvFiles.first(), camera ?: flvFiles.first())
    }

    private fun q(path: String): String = "'${path.replace("'", "'\\''")}'"

    private suspend fun runFfmpegAsyncWithProgress(cmd: String, label: String, targetDurationSec: Double): com.arthenica.ffmpegkit.FFmpegSession {
        val done = CompletableDeferred<com.arthenica.ffmpegkit.FFmpegSession>()
        var lastPct = 70
        var lastUpdateMs = 0L

        FFmpegKit.executeAsync(
            cmd,
            { session -> done.complete(session) },
            { _ -> },
            { stats ->
                val now = System.currentTimeMillis()
                if (now - lastUpdateMs < 380L) return@executeAsync
                lastUpdateMs = now
                val speed = String.format("%.1fx", stats.speed)
                if (targetDurationSec > 1.0 && stats.time > 0) {
                    val ratio = (stats.time / (targetDurationSec * 1000.0)).coerceIn(0.0, 1.0)
                    val pct = (70 + (ratio * 24).toInt()).coerceIn(70, 94)
                    if (pct >= lastPct) {
                        lastPct = pct
                        scope.launch(Dispatchers.Main) {
                            animateProgressTo(pct)
                            tvStatus.text = "وضعیت: $label ($pct% • $speed)"
                        }
                    }
                } else {
                    scope.launch(Dispatchers.Main) {
                        val secDone = (stats.time / 1000.0).toInt()
                        tvStatus.text = "وضعیت: $label (${secDone}s • $speed)"
                    }
                }
            }
        )
        return done.await()
    }

    private fun getVideoCodec(file: File): String {
        return try {
            val info = FFprobeKit.getMediaInformation(file.absolutePath).mediaInformation
            info?.streams?.firstOrNull { it.type.equals("video", true) }?.codec?.lowercase().orEmpty()
        } catch (_: Throwable) {
            ""
        }
    }

    private suspend fun convertMediaStreams(
        videoFile: File,
        audioFile: File,
        output: File,
        mode: String,
        extraCompress: Boolean
    ) {
        val t0 = System.currentTimeMillis()
        val v = q(videoFile.absolutePath)
        val a = q(audioFile.absolutePath)
        val o = q(output.absolutePath)
        val flags = "-fflags +genpts+discardcorrupt -err_detect ignore_err -probesize 5M -analyzeduration 5M -max_error_rate 1.0"
        val targetDurationSec = max(getMediaDurationSeconds(videoFile), getMediaDurationSeconds(audioFile))
        val sameFile = videoFile.absolutePath == audioFile.absolutePath

        fun isValidOut(session: com.arthenica.ffmpegkit.FFmpegSession): Boolean {
            return ReturnCode.isSuccess(session.returnCode) && output.exists() && output.length() >= 20 * 1024
        }

        // Detect real video codec first (0.2s) instead of wasting time trying incompatible -c:v copy
        val vCodec = if (mode != "audio") getVideoCodec(videoFile) else ""
        if (vCodec.isNotEmpty()) {
            postLog("Detected video codec: $vCodec")
        }
        val canCopyVideo = vCodec in setOf("h264", "hevc", "h265")

        if (!extraCompress && canCopyVideo) {
            if (mode == "video") {
                val cmd = "-y $flags -i $v -an -c:v copy -movflags +faststart $o"
                val s = runFfmpegAsyncWithProgress(cmd, "کپی فوق‌سریع تصویر", targetDurationSec)
                if (isValidOut(s)) {
                    postLog("⚡ Instant copy finished in ${String.format("%.1f", (System.currentTimeMillis() - t0) / 1000.0)}s!")
                    return
                }
            } else if (mode == "both") {
                val copyBothCmd = if (sameFile) {
                    "-y $flags -i $v -c copy -movflags +faststart $o"
                } else {
                    "-y $flags -i $v $flags -i $a -map 0:v:0 -map 1:a:0 -c copy -shortest -movflags +faststart $o"
                }
                val s1 = runFfmpegAsyncWithProgress(copyBothCmd, "کپی فوق‌سریع", targetDurationSec)
                if (isValidOut(s1)) {
                    postLog("⚡ Instant full copy finished in ${String.format("%.1f", (System.currentTimeMillis() - t0) / 1000.0)}s!")
                    return
                }
                val copyVidCmd = if (sameFile) {
                    "-y $flags -i $v -c:v copy -c:a aac -ac 1 -ar 16000 -b:a 64k -movflags +faststart $o"
                } else {
                    "-y $flags -i $v $flags -i $a -map 0:v:0 -map 1:a:0 -c:v copy -c:a aac -ac 1 -ar 16000 -b:a 64k -shortest -movflags +faststart $o"
                }
                val s2 = runFfmpegAsyncWithProgress(copyVidCmd, "تبدیل سریع صوت", targetDurationSec)
                if (isValidOut(s2)) {
                    postLog("⚡ Video-copy remux finished in ${String.format("%.1f", (System.currentTimeMillis() - t0) / 1000.0)}s!")
                    return
                }
            }
        }

        // AUDIO-ONLY: mono 16kHz MP3 is ultra-fast and crystal clear for lectures
        if (mode == "audio") {
            val cmd = "-y $flags -i $a -vn -ac 1 -ar 16000 -c:a libmp3lame -q:a 7 -threads 0 $o"
            val s = runFfmpegAsyncWithProgress(cmd, "تبدیل سریع صوت MP3", targetDurationSec)
            if (!isValidOut(s)) {
                postLog("FFmpeg tail: ${s.output?.takeLast(400)}")
                throw RuntimeException("Audio conversion failed (code ${s.returnCode}).")
            }
            postLog("MP3 finished in ${String.format("%.1f", (System.currentTimeMillis() - t0) / 1000.0)}s!")
            return
        }

        // HYPER-FAST LECTURE ENCODE for Flash ScreenVideo (flashsv / flv1):
        // - r 5 (5 fps is crystal clear for slides/screen-share and 3x–6x fewer frames to encode!)
        // - scale min(1280,iw) + format=yuv420p (converts BGR24 to YUV420p for huge speedup + VideoView compatibility)
        // - mono 16kHz 64k AAC audio (4x faster than stereo 48kHz)
        // - Try native mpeg4 encoder first (significantly faster than libx264 on ARM64), then libx264 ultrafast
        val vf = "-r 5 -vf "scale='min(1280,iw)':-2,format=yuv420p""
        val aOpts = "-c:a aac -ac 1 -ar 16000 -b:a 64k"
        val qVal = if (extraCompress) "10" else "6"

        postLog("⚡ Lecture Hyper-Fast mode (5fps • 720p • yuv420p • mono AAC)...")
        val mpeg4Cmd = when (mode) {
            "video" -> "-y $flags -i $v -an $vf -c:v mpeg4 -q:v $qVal -threads 0 -movflags +faststart $o"
            else -> if (sameFile) {
                "-y $flags -i $v $vf -c:v mpeg4 -q:v $qVal $aOpts -threads 0 -movflags +faststart $o"
            } else {
                "-y $flags -i $v $flags -i $a -map 0:v:0 -map 1:a:0 $vf -c:v mpeg4 -q:v $qVal $aOpts -threads 0 -shortest -movflags +faststart $o"
            }
        }
        val mpeg4Session = runFfmpegAsyncWithProgress(mpeg4Cmd, "تبدیل توربو (MPEG4)", targetDurationSec)
        if (isValidOut(mpeg4Session)) {
            postLog("⚡ Hyper-fast MPEG4 finished in ${String.format("%.1f", (System.currentTimeMillis() - t0) / 1000.0)}s!")
            return
        }

        postLog("Fallback to libx264 ultrafast (5fps • 720p • yuv420p)...")
        val crf = if (extraCompress) "32" else "28"
        val x264Cmd = when (mode) {
            "video" -> "-y $flags -i $v -an $vf -c:v libx264 -preset ultrafast -tune stillimage -crf $crf -threads 0 -movflags +faststart $o"
            else -> if (sameFile) {
                "-y $flags -i $v $vf -c:v libx264 -preset ultrafast -tune stillimage -crf $crf $aOpts -threads 0 -movflags +faststart $o"
            } else {
                "-y $flags -i $v $flags -i $a -map 0:v:0 -map 1:a:0 $vf -c:v libx264 -preset ultrafast -tune stillimage -crf $crf $aOpts -threads 0 -shortest -movflags +faststart $o"
            }
        }
        val session = runFfmpegAsyncWithProgress(x264Cmd, "تبدیل سریع (H.264)", targetDurationSec)
        if (!isValidOut(session)) {
            postLog("FFmpeg tail: ${session.output?.takeLast(500)}")
            throw RuntimeException("FFmpeg failed (code ${session.returnCode}).")
        }
        postLog("H.264 ultrafast finished in ${String.format("%.1f", (System.currentTimeMillis() - t0) / 1000.0)}s!")
    }

    private fun getMediaDurationSeconds(file: File): Double {
        return FFprobeKit.getMediaInformation(file.absolutePath).mediaInformation?.duration?.toDoubleOrNull() ?: 0.0
    }

    private suspend fun splitMp4To10Mb(inputMp4: File, partsDir: File): List<File> {
        partsDir.listFiles { f -> f.extension.equals("mp4", true) }?.forEach { it.delete() }
        val fileSize = inputMp4.length()
        if (fileSize <= maxPartBytes) {
            val single = File(partsDir, "${inputMp4.nameWithoutExtension}_part01.mp4")
            inputMp4.copyTo(single, overwrite = true)
            return listOf(single)
        }

        val duration = getMediaDurationSeconds(inputMp4)
        var segSec = if (duration > 0) {
            val numParts = max(2, ceil(fileSize.toDouble() / safePartBytes.toDouble()).toInt())
            max(15, (duration / numParts).toInt())
        } else 300

        val inP = q(inputMp4.absolutePath)
        val pat = q(File(partsDir, "${inputMp4.nameWithoutExtension}_part%02d.mp4").absolutePath)
        FFmpegKit.execute("-y -i $inP -map 0 -c copy -f segment -segment_time $segSec -reset_timestamps 1 $pat")
        var parts = partsDir.listFiles { f -> f.name.startsWith("${inputMp4.nameWithoutExtension}_part") && f.extension.equals("mp4", true) }
            ?.sortedBy { it.name }.orEmpty()

        if (parts.isNotEmpty() && parts.maxOf { it.length() } > maxPartBytes && segSec > 20) {
            parts.forEach { it.delete() }
            segSec = max(15, (segSec * 0.7).toInt())
            FFmpegKit.execute("-y -i $inP -map 0 -c copy -f segment -segment_time $segSec -reset_timestamps 1 $pat")
            parts = partsDir.listFiles { f -> f.name.startsWith("${inputMp4.nameWithoutExtension}_part") && f.extension.equals("mp4", true) }
                ?.sortedBy { it.name }.orEmpty()
        }
        return parts
    }

    private suspend fun splitMp3To10Mb(inputFile: File, partsDir: File): List<File> {
        partsDir.listFiles { f -> f.extension.equals("mp3", true) }?.forEach { it.delete() }
        val inP = q(inputFile.absolutePath)
        val pat = q(File(partsDir, "${inputFile.nameWithoutExtension}_part%02d.mp3").absolutePath)
        FFmpegKit.execute("-y -i $inP -vn -ac 1 -ar 16000 -b:a 64k -f segment -segment_time 900 -reset_timestamps 1 $pat")
        return partsDir.listFiles { f -> f.name.startsWith("${inputFile.nameWithoutExtension}_part") && f.extension.equals("mp3", true) }
            ?.sortedBy { it.name }.orEmpty()
    }

    private fun saveToPublicDownloads(file: File, relativeFolder: String, mimeType: String) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) return
        val values = ContentValues().apply {
            put(MediaStore.Downloads.DISPLAY_NAME, file.name)
            put(MediaStore.Downloads.MIME_TYPE, mimeType)
            put(MediaStore.Downloads.RELATIVE_PATH, relativeFolder)
        }
        val uri = contentResolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values) ?: return
        contentResolver.openOutputStream(uri)?.use { out ->
            FileInputStream(file).use { it.copyTo(out) }
        }
    }
}
