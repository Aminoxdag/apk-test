package com.aminox.randomvideoclips

import android.app.Activity
import android.app.DownloadManager
import android.content.BroadcastReceiver
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.content.res.ColorStateList
import android.graphics.Typeface
import android.media.MediaCodec
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.text.InputType
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.RadioButton
import android.widget.RadioGroup
import android.widget.ScrollView
import android.widget.Switch
import android.widget.TextView
import android.widget.Toast
import java.util.concurrent.Executors

private enum class Engine { TERMUX, BUILTIN }

class MainActivity : Activity() {

    private val executor = Executors.newSingleThreadExecutor()
    private val ui = Handler(Looper.getMainLooper())
    private val prefs by lazy { getSharedPreferences("rvc", Context.MODE_PRIVATE) }

    private lateinit var urlInput: EditText
    private lateinit var startButton: TextView
    private lateinit var cancelButton: TextView
    private lateinit var openButton: TextView
    private lateinit var progress: ProgressBar
    private lateinit var statusView: TextView
    private lateinit var logView: TextView
    private lateinit var terminalSwitch: Switch
    private lateinit var engineTermux: RadioButton
    private lateinit var engineBuiltin: RadioButton

    private var engine = Engine.TERMUX
    private var busy = false
    private var waitingForTermux = false
    private var pendingInput: String? = null
    private var runId = 0
    @Volatile private var cancelled = false

    private val resultAction by lazy { "$packageName.TERMUX_RESULT" }

    private val resultReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            if (!waitingForTermux) return
            waitingForTermux = false
            val b = intent.getBundleExtra("result")
            val stdout = b?.getString("stdout").orEmpty()
            val stderr = b?.getString("stderr").orEmpty()
            val errMsg = b?.getString("errmsg").orEmpty()
            handleTermuxResult(stdout, stderr, errMsg)
        }
    }

    // ---------------------------------------------------------------- lifecycle

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        buildUi()
        val filter = IntentFilter(resultAction)
        if (Build.VERSION.SDK_INT >= 33) {
            registerReceiver(resultReceiver, filter, Context.RECEIVER_NOT_EXPORTED)
        } else {
            registerReceiver(resultReceiver, filter)
        }
        urlInput.setText(prefs.getString("last_input", ""))
        val termuxOk = TermuxRunner.isInstalled(this)
        val saved = prefs.getString("engine", null)
        engine = when {
            saved == "BUILTIN" -> Engine.BUILTIN
            saved == "TERMUX" -> Engine.TERMUX
            termuxOk -> Engine.TERMUX
            else -> Engine.BUILTIN
        }
        terminalSwitch.isChecked = prefs.getBoolean("terminal", false)
        applyEngineUi()
        setBusy(false)
        if (!termuxOk) {
            setStatus("Termux غير مثبّت — اختر «مدمج» أو ثبّت Termux (راجع الإعداد بالأسفل).", Palette.warn)
        }
    }

    override fun onDestroy() {
        super.onDestroy()
        cancelled = true
        try { unregisterReceiver(resultReceiver) } catch (e: Exception) { }
        executor.shutdownNow()
    }

    // ---------------------------------------------------------------- UI

    @Suppress("DEPRECATION")
    private fun buildUi() {
        val scroll = ScrollView(this)
        scroll.setBackgroundColor(Palette.bg)
        scroll.isFillViewport = true
        scroll.overScrollMode = View.OVER_SCROLL_NEVER

        val root = LinearLayout(this)
        root.orientation = LinearLayout.VERTICAL
        root.layoutDirection = View.LAYOUT_DIRECTION_RTL
        root.setPadding(dp(16), dp(18), dp(16), dp(28))
        scroll.addView(root, ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))

        scroll.setOnApplyWindowInsetsListener { v, insets ->
            v.setPadding(
                insets.systemWindowInsetLeft,
                insets.systemWindowInsetTop,
                insets.systemWindowInsetRight,
                insets.systemWindowInsetBottom
            )
            insets
        }

        // ---- header
        val header = LinearLayout(this)
        header.orientation = LinearLayout.HORIZONTAL
        header.gravity = Gravity.CENTER_VERTICAL
        val logo = TextView(this)
        logo.text = "✂"
        logo.textSize = 22f
        logo.gravity = Gravity.CENTER
        logo.setTextColor(0xFFFFFFFF.toInt())
        logo.background = gradient(Palette.accent, Palette.accent2, 14)
        header.addView(logo, LinearLayout.LayoutParams(dp(48), dp(48)))
        val titles = LinearLayout(this)
        titles.orientation = LinearLayout.VERTICAL
        titles.addView(text("مقاطع عشوائية", 22f, Palette.text, true))
        titles.addView(text("5 مقاطع × 60 ثانية بدون إعادة ترميز", 13f, Palette.muted, false))
        val tp = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        tp.marginStart = dp(12)
        header.addView(titles, tp)
        root.addView(header, lp(0))

        // ---- input card
        val inputCard = card()
        inputCard.addView(text("رابط الفيديو أو اسم الملف", 13f, Palette.muted, true))
        urlInput = EditText(this)
        urlInput.hint = "https://…  أو  video.mp4"
        urlInput.setHintTextColor(Palette.muted)
        urlInput.setTextColor(Palette.text)
        urlInput.textSize = 14f
        urlInput.inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_MULTI_LINE or InputType.TYPE_TEXT_VARIATION_URI
        urlInput.minLines = 3
        urlInput.maxLines = 6
        urlInput.gravity = Gravity.TOP or Gravity.START
        urlInput.layoutDirection = View.LAYOUT_DIRECTION_LTR
        urlInput.setPadding(dp(14), dp(12), dp(14), dp(12))
        urlInput.background = rounded(Palette.field, 14, Palette.stroke)
        inputCard.addView(urlInput, lp(10))

        val tools = LinearLayout(this)
        tools.orientation = LinearLayout.HORIZONTAL
        val paste = smallButton("لصق") { pasteFromClipboard() }
        val clear = smallButton("مسح") { urlInput.setText("") }
        tools.addView(paste, weightLp(0, 6))
        tools.addView(clear, weightLp(6, 0))
        inputCard.addView(tools, lp(10))

        inputCard.addView(text("مواضع القص (نسبة من مدة الفيديو)", 13f, Palette.muted, true), lp(16))
        val chips = LinearLayout(this)
        chips.orientation = LinearLayout.HORIZONTAL
        val labels = listOf("0–20%", "30–45%", "45–60%", "60–80%", "80–95%")
        for ((i, l) in labels.withIndex()) {
            val chip = TextView(this)
            chip.text = l
            chip.textSize = 11f
            chip.gravity = Gravity.CENTER
            chip.setTextColor(Palette.accent)
            chip.setPadding(0, dp(7), 0, dp(7))
            chip.background = rounded(0x1F6C8CFF, 10)
            val p = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
            p.marginStart = if (i == 0) 0 else dp(4)
            chips.addView(chip, p)
        }
        inputCard.addView(chips, lp(8))
        inputCard.addView(text("📁  Download/MEGA Downloads", 12f, Palette.muted, false), lp(12))
        root.addView(inputCard, lp(16))

        // ---- engine card
        val engineCard = card()
        engineCard.addView(text("طريقة التنفيذ", 13f, Palette.muted, true))
        val group = RadioGroup(this)
        group.orientation = LinearLayout.VERTICAL
        engineTermux = radio("Termux — نفس سكربت ffmpeg بالضبط (موصى به)")
        engineBuiltin = radio("مدمج — بدون Termux (روابط http/https فقط)")
        engineTermux.id = View.generateViewId()
        engineBuiltin.id = View.generateViewId()
        group.addView(engineTermux)
        group.addView(engineBuiltin)
        group.setOnCheckedChangeListener { _, checkedId ->
            engine = if (checkedId == engineBuiltin.id) Engine.BUILTIN else Engine.TERMUX
            applyEngineUi()
        }
        engineTermux.setOnClickListener { prefs.edit().putString("engine", "TERMUX").apply() }
        engineBuiltin.setOnClickListener { prefs.edit().putString("engine", "BUILTIN").apply() }
        engineCard.addView(group, lp(6))
        terminalSwitch = Switch(this)
        terminalSwitch.text = "إظهار نافذة Termux أثناء التنفيذ"
        terminalSwitch.setTextColor(Palette.text)
        terminalSwitch.textSize = 13f
        terminalSwitch.setOnCheckedChangeListener { _, checked ->
            prefs.edit().putBoolean("terminal", checked).apply()
        }
        engineCard.addView(terminalSwitch, lp(10))
        root.addView(engineCard, lp(12))

        // ---- actions
        val actions = LinearLayout(this)
        actions.orientation = LinearLayout.HORIZONTAL
        startButton = bigButton("بدء القص", true) { onStartClicked() }
        cancelButton = bigButton("إيقاف", false) { onCancelClicked() }
        val sp = LinearLayout.LayoutParams(0, dp(52), 2f)
        sp.marginEnd = dp(10)
        actions.addView(startButton, sp)
        actions.addView(cancelButton, LinearLayout.LayoutParams(0, dp(52), 1f))
        root.addView(actions, lp(16))

        progress = ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal)
        progress.max = ClipPlan.COUNT
        progress.progressTintList = ColorStateList.valueOf(Palette.accent)
        progress.indeterminateTintList = ColorStateList.valueOf(Palette.accent)
        root.addView(progress, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(6)).apply { topMargin = dp(14) })

        // ---- status + log
        statusView = text("جاهز", 15f, Palette.text, true)
        root.addView(statusView, lp(12))
        logView = TextView(this)
        logView.typeface = Typeface.MONOSPACE
        logView.textSize = 12f
        logView.setTextColor(Palette.muted)
        logView.layoutDirection = View.LAYOUT_DIRECTION_LTR
        logView.textDirection = View.TEXT_DIRECTION_LTR
        logView.gravity = Gravity.START
        logView.setTextIsSelectable(true)
        logView.setPadding(dp(12), dp(10), dp(12), dp(10))
        logView.background = rounded(Palette.field, 12, Palette.stroke)
        logView.visibility = View.GONE
        root.addView(logView, lp(10))

        openButton = smallButton("فتح مجلد التنزيلات") { openDownloads() }
        openButton.visibility = View.GONE
        root.addView(openButton, lp(10))

        // ---- setup (collapsible)
        val setupCard = card()
        val setupHeader = text("إعداد Termux (مرة واحدة) ▾", 14f, Palette.text, true)
        setupCard.addView(setupHeader)
        val setupBody = LinearLayout(this)
        setupBody.orientation = LinearLayout.VERTICAL
        setupBody.visibility = View.GONE
        setupBody.addView(
            text(
                "١) ثبّت Termux من F-Droid أو GitHub (نسخة Play القديمة لا تعمل).\n" +
                    "٢) انسخ الأمر بالأسفل والصقه في Termux ثم Enter.\n" +
                    "٣) عند أول تشغيل اسمح للتطبيق بإذن «Run commands in Termux environment».",
                13f, Palette.muted, false
            ), lp(10)
        )
        val cmdBox = text(TermuxRunner.SETUP_COMMAND, 11f, Palette.text, false)
        cmdBox.typeface = Typeface.MONOSPACE
        cmdBox.layoutDirection = View.LAYOUT_DIRECTION_LTR
        cmdBox.textDirection = View.TEXT_DIRECTION_LTR
        cmdBox.gravity = Gravity.START
        cmdBox.setPadding(dp(10), dp(8), dp(10), dp(8))
        cmdBox.background = rounded(Palette.field, 10, Palette.stroke)
        setupBody.addView(cmdBox, lp(10))
        val setupTools = LinearLayout(this)
        setupTools.orientation = LinearLayout.HORIZONTAL
        setupTools.addView(smallButton("نسخ الأمر") { copyText(TermuxRunner.SETUP_COMMAND, "تم نسخ أمر الإعداد") }, weightLp(0, 4))
        setupTools.addView(smallButton("فتح Termux") { openTermux() }, weightLp(4, 4))
        setupTools.addView(smallButton("إعدادات التطبيق") { openAppSettings() }, weightLp(4, 0))
        setupBody.addView(setupTools, lp(10))
        setupCard.addView(setupBody)
        setupHeader.setOnClickListener {
            val open = setupBody.visibility == View.VISIBLE
            setupBody.visibility = if (open) View.GONE else View.VISIBLE
            setupHeader.text = if (open) "إعداد Termux (مرة واحدة) ▾" else "إعداد Termux (مرة واحدة) ▴"
        }
        root.addView(setupCard, lp(16))

        setContentView(scroll)
    }

    private fun card(): LinearLayout {
        val c = LinearLayout(this)
        c.orientation = LinearLayout.VERTICAL
        c.background = rounded(Palette.card, 20, Palette.stroke)
        c.setPadding(dp(16), dp(16), dp(16), dp(16))
        return c
    }

    private fun text(t: String, size: Float, color: Int, bold: Boolean): TextView {
        val v = TextView(this)
        v.text = t
        v.textSize = size
        v.setTextColor(color)
        v.gravity = Gravity.START
        if (bold) v.typeface = Typeface.DEFAULT_BOLD
        return v
    }

    private fun radio(t: String): RadioButton {
        val r = RadioButton(this)
        r.text = t
        r.textSize = 13f
        r.setTextColor(Palette.text)
        r.buttonTintList = ColorStateList.valueOf(Palette.accent)
        return r
    }

    private fun smallButton(t: String, onClick: () -> Unit): TextView {
        val b = TextView(this)
        b.text = t
        b.textSize = 13f
        b.gravity = Gravity.CENTER
        b.setTextColor(Palette.text)
        b.setPadding(dp(10), dp(11), dp(10), dp(11))
        b.background = ripple(rounded(Palette.field, 12, Palette.stroke))
        b.isClickable = true
        b.isFocusable = true
        b.setOnClickListener { onClick() }
        return b
    }

    private fun bigButton(t: String, primary: Boolean, onClick: () -> Unit): TextView {
        val b = TextView(this)
        b.text = t
        b.textSize = 16f
        b.typeface = Typeface.DEFAULT_BOLD
        b.gravity = Gravity.CENTER
        b.setTextColor(0xFFFFFFFF.toInt())
        b.background = if (primary) {
            ripple(gradient(Palette.accent, Palette.accent2, 16))
        } else {
            ripple(rounded(Palette.card, 16, Palette.stroke))
        }
        b.isClickable = true
        b.isFocusable = true
        b.setOnClickListener { onClick() }
        return b
    }

    private fun lp(top: Int): LinearLayout.LayoutParams {
        val p = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
        p.topMargin = dp(top)
        return p
    }

    private fun weightLp(startDp: Int, endDp: Int): LinearLayout.LayoutParams {
        val p = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        p.marginStart = dp(startDp)
        p.marginEnd = dp(endDp)
        return p
    }

    private fun applyEngineUi() {
        val isTermux = engine == Engine.TERMUX
        engineTermux.isChecked = isTermux
        engineBuiltin.isChecked = !isTermux
        terminalSwitch.visibility = if (isTermux) View.VISIBLE else View.GONE
    }

    private fun setBusy(b: Boolean) {
        busy = b
        startButton.isEnabled = !b
        startButton.alpha = if (b) 0.45f else 1f
        cancelButton.isEnabled = b
        cancelButton.alpha = if (b) 1f else 0.4f
        urlInput.isEnabled = !b
        progress.visibility = if (b) View.VISIBLE else View.INVISIBLE
        if (!b) {
            progress.isIndeterminate = false
            progress.progress = 0
        }
    }

    private fun setStatus(msg: String, color: Int = Palette.text) {
        statusView.text = msg
        statusView.setTextColor(color)
    }

    private fun showLog(msg: String) {
        if (msg.isBlank()) {
            logView.visibility = View.GONE
        } else {
            logView.text = msg
            logView.visibility = View.VISIBLE
        }
    }

    // ---------------------------------------------------------------- helpers

    private fun pasteFromClipboard() {
        val cm = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        val clip = cm.primaryClip
        val t = if (clip != null && clip.itemCount > 0) clip.getItemAt(0).coerceToText(this)?.toString() else null
        if (t.isNullOrBlank()) toast("الحافظة فارغة") else urlInput.setText(t.trim())
    }

    private fun copyText(t: String, done: String) {
        val cm = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        cm.setPrimaryClip(ClipData.newPlainText("cmd", t))
        toast(done)
    }

    private fun openTermux() {
        val i = packageManager.getLaunchIntentForPackage(TermuxRunner.PACKAGE)
        if (i == null) toast("Termux غير مثبّت") else startActivity(i)
    }

    private fun openAppSettings() {
        try {
            startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:$packageName")))
        } catch (e: Exception) {
            toast("تعذّر فتح الإعدادات")
        }
    }

    private fun openDownloads() {
        try {
            startActivity(Intent(DownloadManager.ACTION_VIEW_DOWNLOADS))
        } catch (e: Exception) {
            toast("تعذّر فتح التنزيلات")
        }
    }

    private fun toast(m: String) = Toast.makeText(this, m, Toast.LENGTH_LONG).show()

    // ---------------------------------------------------------------- run

    private fun onStartClicked() {
        if (busy) return
        val input = urlInput.text.toString().replace("\r", "").replace("\n", "").trim()
        if (input.isEmpty()) {
            toast("ألصق رابط الفيديو أو اسم الملف أولاً")
            return
        }
        prefs.edit().putString("last_input", input).apply()
        openButton.visibility = View.GONE
        showLog("")
        if (engine == Engine.TERMUX) startTermux(input) else startBuiltIn(input)
    }

    private fun onCancelClicked() {
        if (!busy) return
        cancelled = true
        if (engine == Engine.TERMUX) {
            waitingForTermux = false
            setBusy(false)
            setStatus("توقف الانتظار. قد يكمل Termux المقاطع الجارية في الخلفية.", Palette.warn)
        } else {
            setStatus("جارٍ الإيقاف…", Palette.warn)
        }
    }

    // ---- Termux engine

    private fun startTermux(input: String) {
        if (!TermuxRunner.isInstalled(this)) {
            setStatus("Termux غير مثبّت. ثبّته من F-Droid/GitHub أو اختر «مدمج».", Palette.err)
            return
        }
        if (checkSelfPermission(TermuxRunner.PERMISSION) != PackageManager.PERMISSION_GRANTED) {
            pendingInput = input
            setStatus("اسمح للتطبيق بتشغيل أوامر Termux…", Palette.warn)
            requestPermissions(arrayOf(TermuxRunner.PERMISSION), REQ_TERMUX)
            return
        }
        launchTermux(input)
    }

    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, grantResults: IntArray) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode != REQ_TERMUX) return
        val granted = grantResults.isNotEmpty() && grantResults[0] == PackageManager.PERMISSION_GRANTED
        val input = pendingInput
        pendingInput = null
        if (granted && input != null) {
            launchTermux(input)
        } else {
            setStatus(
                "الإذن مرفوض. افتح «إعدادات التطبيق ← الأذونات» وفعّل «Run commands in Termux environment»، " +
                    "وتأكد من تنفيذ أمر الإعداد داخل Termux.",
                Palette.err
            )
        }
    }

    private fun launchTermux(input: String) {
        val showTerminal = terminalSwitch.isChecked
        try {
            val script = TermuxRunner.buildScript(this, input)
            runId++
            val result = if (showTerminal) null else TermuxRunner.resultIntent(this, resultAction, runId)
            waitingForTermux = !showTerminal
            cancelled = false
            if (!showTerminal) {
                setBusy(true)
                progress.isIndeterminate = true
            }
            setStatus(
                if (showTerminal) "تم الإرسال إلى Termux — تابع التنفيذ في نافذته." else "جارٍ التنفيذ داخل Termux…",
                Palette.text
            )
            TermuxRunner.run(this, script, showTerminal, result)
            if (showTerminal) openButton.visibility = View.VISIBLE
        } catch (e: SecurityException) {
            waitingForTermux = false
            setBusy(false)
            setStatus(
                "Termux رفض الطلب. نفّذ أمر الإعداد (allow-external-apps) ثم اسمح بالإذن من إعدادات التطبيق.",
                Palette.err
            )
        } catch (e: Exception) {
            waitingForTermux = false
            setBusy(false)
            setStatus("تعذّر تشغيل Termux: ${e.message ?: "خطأ غير معروف"}", Palette.err)
        }
    }

    private fun handleTermuxResult(stdout: String, stderr: String, errMsg: String) {
        setBusy(false)
        val clips = Regex("(?m)^Clip \\d+").findAll(stdout).count()
        val hints = listOf(
            "No such file", "Invalid data", "Server returned", "Connection refused", "Could not",
            "Conversion failed", "Error opening", "Permission denied", "not found", "Failed"
        )
        val errLines = stderr.lines().filter { l -> hints.any { h -> l.contains(h, ignoreCase = true) } }
        val log = StringBuilder()
        log.append(stdout.lines().filter { it.startsWith("Video duration") || it.startsWith("Clip ") }.joinToString("\n"))
        if (errLines.isNotEmpty()) {
            if (log.isNotEmpty()) log.append("\n\n")
            log.append(errLines.takeLast(5).joinToString("\n"))
        }
        showLog(log.toString())

        when {
            errMsg.isNotBlank() -> {
                val extra = if (errMsg.contains("allow-external-apps")) {
                    "\nنفّذ أمر الإعداد داخل Termux ثم أعد المحاولة."
                } else {
                    ""
                }
                setStatus("خطأ من Termux: $errMsg$extra", Palette.err)
            }
            !stdout.contains("Video duration") -> {
                setStatus("تعذّر قراءة الفيديو (ffprobe). تأكد من الرابط/اسم الملف ومن تثبيت ffmpeg في Termux.", Palette.err)
            }
            clips == ClipPlan.COUNT && errLines.isEmpty() -> {
                progress.progress = ClipPlan.COUNT
                setStatus("اكتمل: تم إنشاء $clips مقاطع في Download/MEGA Downloads", Palette.ok)
                openButton.visibility = View.VISIBLE
            }
            else -> {
                setStatus("انتهى التنفيذ لكن ظهرت أخطاء — راجع السجل بالأسفل.", Palette.warn)
                openButton.visibility = View.VISIBLE
            }
        }
    }

    // ---- built-in engine

    private fun startBuiltIn(url: String) {
        if (!url.startsWith("http://") && !url.startsWith("https://")) {
            toast("المحرك المدمج يقبل روابط http/https فقط")
            return
        }
        cancelled = false
        setBusy(true)
        progress.isIndeterminate = false
        progress.max = ClipPlan.COUNT
        progress.progress = 0
        setStatus("جارٍ فحص الفيديو…", Palette.text)
        executor.execute {
            try {
                val durationUs = BuiltInCutter.readDurationUs(url)
                val durationSec = durationUs / 1_000_000.0
                if (durationSec <= ClipPlan.CLIP_SECONDS) {
                    throw IllegalStateException("مدة الفيديو يجب أن تكون أطول من 60 ثانية.")
                }
                val starts = ClipPlan.starts(durationSec)
                val lines = ArrayList<String>()
                lines.add("Video duration: ${"%.1f".format(durationSec)}s")
                var done = 0
                for ((index, startSec) in starts.withIndex()) {
                    if (cancelled) break
                    val n = index + 1
                    lines.add("Clip $n → ${startSec}s")
                    val snapshot = lines.joinToString("\n")
                    ui.post {
                        setStatus("المقطع $n من ${ClipPlan.COUNT} — جارٍ القص…", Palette.text)
                        showLog(snapshot)
                    }
                    val name = "Clip_${n}_60s_${System.currentTimeMillis()}.mp4"
                    BuiltInCutter.cut(
                        this, url, startSec * 1_000_000L, ClipPlan.CLIP_SECONDS * 1_000_000L, name
                    ) { cancelled }
                    if (cancelled) break
                    done++
                    val d = done
                    ui.post { progress.progress = d }
                }
                val finished = done
                val wasCancelled = cancelled
                ui.post {
                    setBusy(false)
                    if (wasCancelled) {
                        setStatus("تم الإيقاف. المقاطع المكتملة: $finished", Palette.warn)
                    } else {
                        progress.progress = finished
                        setStatus("اكتمل: تم إنشاء $finished مقاطع في Download/MEGA Downloads", Palette.ok)
                    }
                    if (finished > 0) openButton.visibility = View.VISIBLE
                }
            } catch (e: Exception) {
                ui.post {
                    setBusy(false)
                    setStatus("تعذّر إكمال العملية: ${e.message ?: "خطأ غير معروف"}", Palette.err)
                }
            }
        }
    }

    private companion object {
        const val REQ_TERMUX = 101
    }
}
