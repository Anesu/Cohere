package com.cohere.flow.overlay

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.PixelFormat
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.drawable.GradientDrawable
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.text.TextUtils
import android.util.TypedValue
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.widget.LinearLayout
import android.widget.TextView
import com.cohere.flow.asr.AudioCaptureEngine
import com.cohere.flow.data.FlowSettings
import com.cohere.flow.service.FlowCoordinator
import com.cohere.flow.service.FlowSessionState
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.roundToInt

/**
 * Over-the-Top Floating Dictation Pill (`TYPE_APPLICATION_OVERLAY`) styled in the
 * **Dzimba Monolith** aesthetic (basalt stone capsule, double burnished soapstone-gold rim,
 * terracotta pulse dot, multi-cluster golden Mbira waveform, live VAD streaming preview caption,
 * floating Undo / Copy micro-pills, and triple-tap Duress/Quick-Lock gesture).
 */
class FloatingOverlayManager(
    private val context: Context,
    private val coordinator: FlowCoordinator
) {
    private val windowManager = context.getSystemService(Context.WINDOW_SERVICE) as WindowManager
    private val mainHandler = Handler(Looper.getMainLooper())

    private var rootContainer: LinearLayout? = null
    private var pillCanvas: MonolithPillView? = null
    private var livePreviewLabel: TextView? = null
    private var actionBar: LinearLayout? = null
    private var undoBtn: TextView? = null
    private var copyBtn: TextView? = null
    private var commandBtn: TextView? = null
    private var closeBtn: TextView? = null
    private var errorLabel: TextView? = null
    private var layoutParams: WindowManager.LayoutParams? = null

    private var autoDismissRunnable: Runnable? = null
    private var lastCompletedText: String = ""
    private var latestSettings: FlowSettings = FlowSettings()

    var isShowing: Boolean = false
        private set

    private fun dp(value: Float): Int =
        TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, value, context.resources.displayMetrics).roundToInt()

    @SuppressLint("ClickableViewAccessibility")
    fun show() {
        if (isShowing) return
        val dm = context.resources.displayMetrics
        val scale = latestSettings.overlayScale.coerceIn(0.65f, 1.50f)

        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
                WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            x = dm.widthPixels - dp(76f * scale)
            y = (dm.heightPixels * 0.56f).toInt()
        }
        layoutParams = params

        val container = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            alpha = latestSettings.overlayIdleOpacity.coerceIn(0.15f, 1.0f)
        }

        // 1. Dzimba Monolith Floating Pill Canvas
        val pill = MonolithPillView(context).apply {
            val s = dp(58f * scale)
            layoutParams = LinearLayout.LayoutParams(s, s)
        }
        setupTouchGestures(pill, params)
        pillCanvas = pill

        // 2. Live Incremental VAD Streaming Preview Caption Pill (appears beneath pill while speaking)
        val preview = TextView(context).apply {
            setTextColor(Color.parseColor("#F3EDE2"))
            textSize = 11.5f
            maxLines = 2
            ellipsize = TextUtils.TruncateAt.START
            maxWidth = dp(248f)
            setPadding(dp(12f), dp(6f), dp(12f), dp(6f))
            background = GradientDrawable().apply {
                setColor(Color.parseColor("#EC181612"))
                cornerRadius = dp(14f).toFloat()
                setStroke(dp(1f), Color.parseColor("#88DDA853"))
            }
            visibility = View.GONE
        }
        livePreviewLabel = preview

        // 3. Floating Carved-Stone Micro-Pills Bar (Undo | Copy | ✦ | ✕) matching the mockup
        val bar = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
            visibility = View.GONE
        }

        val undo = makeStonePill("↶ Undo", "#F3EDE2") {
            coordinator.undoLastInsertion()
            hideActionBar()
        }
        val copy = makeStonePill("⧉ Copy", "#DDA853") {
            if (lastCompletedText.isNotBlank()) {
                coordinator.copyToClipboard(
                    text = lastCompletedText,
                    markSensitive = latestSettings.sensitiveClipboard,
                    autoClearSec = latestSettings.clipboardAutoClearSec
                )
            }
            hideActionBar()
        }
        val cmd = makeStonePill("✦", "#B38CD9") {
            hideActionBar()
            coordinator.startDictation(commandMode = true)
        }
        val close = makeStonePill("✕", "#A69B8A") {
            coordinator.dismissCompleted()
            hideActionBar()
        }
        val err = TextView(context).apply {
            setTextColor(Color.parseColor("#F3EDE2"))
            textSize = 11.5f
            maxLines = 2
            maxWidth = dp(200f)
            setPadding(dp(12f), dp(6f), dp(12f), dp(6f))
            background = GradientDrawable().apply {
                setColor(Color.parseColor("#EE2B1611"))
                cornerRadius = dp(16f).toFloat()
                setStroke(dp(1f), Color.parseColor("#D45B38"))
            }
            visibility = View.GONE
        }

        undoBtn = undo
        copyBtn = copy
        commandBtn = cmd
        closeBtn = close
        errorLabel = err

        bar.addView(undo, chipMarginParams(0, 5))
        bar.addView(copy, chipMarginParams(0, 5))
        bar.addView(cmd, chipMarginParams(0, 5))
        bar.addView(close, chipMarginParams(0, 0))
        bar.addView(err)
        actionBar = bar

        val previewLp = LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.WRAP_CONTENT,
            LinearLayout.LayoutParams.WRAP_CONTENT
        ).apply { topMargin = dp(6f) }

        val barLp = LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.WRAP_CONTENT,
            LinearLayout.LayoutParams.WRAP_CONTENT
        ).apply { topMargin = dp(6f) }

        container.addView(pill)
        container.addView(preview, previewLp)
        container.addView(bar, barLp)
        rootContainer = container

        runCatching {
            windowManager.addView(container, params)
            isShowing = true
        }
    }

    private fun chipMarginParams(leftDp: Int, rightDp: Int): LinearLayout.LayoutParams {
        return LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.WRAP_CONTENT,
            LinearLayout.LayoutParams.WRAP_CONTENT
        ).apply {
            leftMargin = dp(leftDp.toFloat())
            rightMargin = dp(rightDp.toFloat())
        }
    }

    private fun makeStonePill(label: String, textHex: String, onClick: () -> Unit): TextView {
        return TextView(context).apply {
            text = label
            setTextColor(Color.parseColor(textHex))
            textSize = 11.5f
            setPadding(dp(11f), dp(5f), dp(11f), dp(5f))
            background = GradientDrawable().apply {
                setColor(Color.parseColor("#EE1B1915"))
                cornerRadius = dp(16f).toFloat()
                setStroke(dp(1f), Color.parseColor("#88DDA853"))
            }
            setOnClickListener { onClick() }
        }
    }

    @SuppressLint("ClickableViewAccessibility")
    private fun setupTouchGestures(view: View, params: WindowManager.LayoutParams) {
        var initialX = 0
        var initialY = 0
        var touchX = 0f
        var touchY = 0f
        var dragging = false
        var longPressTriggered = false
        var longPressRunnable: Runnable? = null
        val rapidTapTimestamps = ArrayDeque<Long>()

        view.setOnTouchListener { _, event ->
            val dm = context.resources.displayMetrics
            when (event.action) {
                MotionEvent.ACTION_DOWN -> {
                    initialX = params.x
                    initialY = params.y
                    touchX = event.rawX
                    touchY = event.rawY
                    dragging = false
                    longPressTriggered = false

                    // Brighten immediately on touch
                    rootContainer?.alpha = latestSettings.overlayOpacity.coerceIn(0.25f, 1.0f)

                    val lpRun = Runnable {
                        if (!dragging) {
                            longPressTriggered = true
                            rapidTapTimestamps.clear()
                            val state = coordinator.sessionState.value
                            if (state is FlowSessionState.Recording) {
                                coordinator.cancelDictation()
                            } else {
                                coordinator.startDictation(commandMode = true)
                            }
                        }
                    }
                    longPressRunnable = lpRun
                    mainHandler.postDelayed(lpRun, 480L)
                    true
                }
                MotionEvent.ACTION_MOVE -> {
                    val dx = (event.rawX - touchX).toInt()
                    val dy = (event.rawY - touchY).toInt()
                    if (abs(dx) > dp(8f) || abs(dy) > dp(8f)) {
                        dragging = true
                        rapidTapTimestamps.clear()
                        longPressRunnable?.let { mainHandler.removeCallbacks(it) }
                    }
                    if (dragging) {
                        params.x = (initialX + dx).coerceIn(0, max(0, dm.widthPixels - view.width))
                        params.y = (initialY + dy).coerceIn(dp(24f), dm.heightPixels - dp(96f))
                        runCatching { rootContainer?.let { windowManager.updateViewLayout(it, params) } }
                    }
                    true
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    longPressRunnable?.let { mainHandler.removeCallbacks(it) }
                    if (!dragging && !longPressTriggered) {
                        val now = SystemClock.uptimeMillis()
                        while (rapidTapTimestamps.isNotEmpty() && now - rapidTapTimestamps.first() > 650L) {
                            rapidTapTimestamps.removeFirst()
                        }
                        rapidTapTimestamps.addLast(now)

                        if (latestSettings.pillTripleTapQuickLock && rapidTapTimestamps.size >= 3) {
                            rapidTapTimestamps.clear()
                            coordinator.quickLockVault()
                        } else {
                            coordinator.toggleDictation(commandMode = false)
                        }
                    } else if (dragging) {
                        val totalDx = event.rawX - touchX
                        if (coordinator.sessionState.value is FlowSessionState.Recording && totalDx < -dp(90f)) {
                            coordinator.cancelDictation()
                        }
                        if (latestSettings.dockOverlayToEdge) {
                            val mid = dm.widthPixels / 2
                            params.x = if (params.x + view.width / 2 < mid) dp(8f) else max(dp(8f), dm.widthPixels - view.width - dp(8f))
                            runCatching { rootContainer?.let { windowManager.updateViewLayout(it, params) } }
                        }
                    }
                    true
                }
                else -> false
            }
        }
    }

    fun render(
        session: FlowSessionState,
        telemetry: AudioCaptureEngine.LiveAudioTelemetry,
        settings: FlowSettings,
        livePreview: String = ""
    ) {
        latestSettings = settings
        val pill = pillCanvas ?: return
        val params = layoutParams ?: return
        val container = rootContainer ?: return

        val scale = settings.overlayScale.coerceIn(0.65f, 1.50f)

        // Apply live dual transparency: idle ghost opacity vs active opacity
        val isActiveVisual = session !is FlowSessionState.Idle || actionBar?.visibility == View.VISIBLE
        val targetAlpha = if (isActiveVisual) {
            settings.overlayOpacity.coerceIn(0.25f, 1.0f)
        } else {
            settings.overlayIdleOpacity.coerceIn(0.15f, 1.0f)
        }
        if (abs(container.alpha - targetAlpha) > 0.01f) {
            container.alpha = targetAlpha
        }

        // Dynamic live resizing based on `overlayScale`
        val baseWidthDp = when (session) {
            is FlowSessionState.Recording -> 220f
            is FlowSessionState.Transcribing -> 162f
            else -> 58f
        }
        val baseHeightDp = when (session) {
            is FlowSessionState.Recording -> 54f
            is FlowSessionState.Transcribing -> 48f
            else -> 58f
        }

        val targetW = dp(baseWidthDp * scale)
        val targetH = dp(baseHeightDp * scale)
        if (pill.layoutParams.width != targetW || pill.layoutParams.height != targetH) {
            pill.layoutParams.width = targetW
            pill.layoutParams.height = targetH
            pill.requestLayout()

            val dm = context.resources.displayMetrics
            if (params.x + targetW > dm.widthPixels) {
                params.x = max(dp(8f), dm.widthPixels - targetW - dp(8f))
            }
            runCatching { windowManager.updateViewLayout(container, params) }
        }

        pill.updateState(session, telemetry, settings)

        // Live incremental VAD partial caption beneath Floating Pill
        val previewView = livePreviewLabel
        if (previewView != null) {
            if (session is FlowSessionState.Recording && livePreview.isNotBlank()) {
                val tailPreview = if (livePreview.length > 96) "…" + livePreview.takeLast(94) else livePreview
                if (previewView.text?.toString() != tailPreview) {
                    previewView.text = tailPreview
                }
                if (previewView.visibility != View.VISIBLE) {
                    previewView.visibility = View.VISIBLE
                }
            } else if (previewView.visibility != View.GONE) {
                previewView.visibility = View.GONE
            }
        }

        when (session) {
            is FlowSessionState.Completed -> {
                lastCompletedText = session.text
                errorLabel?.visibility = View.GONE
                undoBtn?.visibility = if (session.canUndo) View.VISIBLE else View.GONE
                copyBtn?.visibility = View.VISIBLE
                commandBtn?.visibility = View.VISIBLE
                closeBtn?.visibility = View.VISIBLE
                actionBar?.visibility = View.VISIBLE
                scheduleActionBarAutoDismiss()
            }
            is FlowSessionState.Error -> {
                errorLabel?.text = session.message
                errorLabel?.visibility = View.VISIBLE
                undoBtn?.visibility = View.GONE
                copyBtn?.visibility = View.GONE
                commandBtn?.visibility = View.GONE
                closeBtn?.visibility = View.VISIBLE
                actionBar?.visibility = View.VISIBLE
                scheduleActionBarAutoDismiss()
            }
            else -> {
                hideActionBar()
            }
        }
    }

    private fun scheduleActionBarAutoDismiss() {
        autoDismissRunnable?.let { mainHandler.removeCallbacks(it) }
        val r = Runnable {
            hideActionBar()
            coordinator.dismissCompleted()
        }
        autoDismissRunnable = r
        mainHandler.postDelayed(r, 5500L)
    }

    private fun hideActionBar() {
        autoDismissRunnable?.let { mainHandler.removeCallbacks(it) }
        actionBar?.visibility = View.GONE
    }

    fun hide() {
        if (!isShowing) return
        autoDismissRunnable?.let { mainHandler.removeCallbacks(it) }
        runCatching { rootContainer?.let { windowManager.removeView(it) } }
        rootContainer = null
        pillCanvas = null
        livePreviewLabel = null
        actionBar = null
        isShowing = false
    }

    /**
     * Zero-allocation 30 FPS Dzimba Monolith carved basalt-and-gold capsule canvas.
     * All shaders, paints, rects, colors, and 1 Hz timer text are cached outside `onDraw()`.
     */
    private class MonolithPillView(context: Context) : View(context) {
        private var session: FlowSessionState = FlowSessionState.Idle
        private var bars: FloatArray = FloatArray(16) { 0.1f }
        private var elapsedMs: Long = 0L
        private var lastFormattedSec: Long = -1L
        private var cachedTimerText: String = "0:00"
        private var isWhisper: Boolean = false
        private var isLightTheme: Boolean = false
        private var modelShortTag: String = "2B"

        // Dark (Dzimba Monolith) palette
        private val darkBgTop = Color.parseColor("#F5211E19")
        private val darkBgBottom = Color.parseColor("#F50E0D0B")
        private val darkGoldPrimary = Color.parseColor("#DDA853")
        private val darkGoldBright = Color.parseColor("#EDC984")
        private val darkGoldDeep = Color.parseColor("#8C6226")
        private val darkGoldMid = Color.parseColor("#A67532")
        private val darkInnerRim = Color.parseColor("#44EDC984")
        private val darkTextPrimary = Color.parseColor("#F3EDE2")

        // Light (Mabwe Daylight) palette
        private val lightBgTop = Color.parseColor("#F7F3EC")
        private val lightBgBottom = Color.parseColor("#EBE0CE")
        private val lightGoldPrimary = Color.parseColor("#A86F16")
        private val lightGoldBright = Color.parseColor("#C28728")
        private val lightGoldDeep = Color.parseColor("#6B440B")
        private val lightGoldMid = Color.parseColor("#8A5810")
        private val lightInnerRim = Color.parseColor("#44A86F16")
        private val lightTextPrimary = Color.parseColor("#1E1A14")

        private val colorTerracotta = Color.parseColor("#D45B38")
        private val colorViolet = Color.parseColor("#B38CD9")
        private val colorWhisper = Color.parseColor("#7CA7B8")
        private val idleBarHeights = floatArrayOf(0.24f, 0.44f, 0.66f, 0.44f, 0.24f)

        private val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG)
        private val outerGoldRim = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
        }
        private val innerRim = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            color = darkInnerRim
        }
        private val barPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            strokeCap = Paint.Cap.ROUND
        }
        private val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = darkTextPrimary
        }
        private val dotPaint = Paint(Paint.ANTI_ALIAS_FLAG)
        private val micPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeCap = Paint.Cap.ROUND
        }
        private val rect = RectF()
        private val innerRect = RectF()
        private val micBodyRect = RectF()
        private val micArcRect = RectF()

        private var cachedBgShader: LinearGradient? = null
        private var cachedRimShader: LinearGradient? = null
        private var cachedBarShader: LinearGradient? = null

        private fun rebuildShaders(w: Int, h: Int) {
            if (w <= 0 || h <= 0) return
            val wf = w.toFloat()
            val hf = h.toFloat()
            if (isLightTheme) {
                cachedBgShader = LinearGradient(0f, 0f, 0f, hf, lightBgTop, lightBgBottom, Shader.TileMode.CLAMP)
                cachedRimShader = LinearGradient(0f, 0f, wf, hf, lightGoldBright, lightGoldDeep, Shader.TileMode.CLAMP)
                cachedBarShader = LinearGradient(0f, hf * 0.18f, 0f, hf * 0.82f, lightGoldBright, lightGoldMid, Shader.TileMode.CLAMP)
                innerRim.color = lightInnerRim
            } else {
                cachedBgShader = LinearGradient(0f, 0f, 0f, hf, darkBgTop, darkBgBottom, Shader.TileMode.CLAMP)
                cachedRimShader = LinearGradient(0f, 0f, wf, hf, darkGoldBright, darkGoldDeep, Shader.TileMode.CLAMP)
                cachedBarShader = LinearGradient(0f, hf * 0.18f, 0f, hf * 0.82f, darkGoldBright, darkGoldMid, Shader.TileMode.CLAMP)
                innerRim.color = darkInnerRim
            }
            bgPaint.shader = cachedBgShader
            outerGoldRim.shader = cachedRimShader
        }

        override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
            super.onSizeChanged(w, h, oldw, oldh)
            rebuildShaders(w, h)
        }

        fun updateState(
            s: FlowSessionState,
            telemetry: AudioCaptureEngine.LiveAudioTelemetry,
            settings: FlowSettings
        ) {
            session = s
            bars = telemetry.bars
            elapsedMs = telemetry.elapsedMs
            val sec = elapsedMs / 1000L
            if (sec != lastFormattedSec) {
                lastFormattedSec = sec
                val mins = sec / 60L
                val rem = sec % 60L
                cachedTimerText = if (rem < 10L) "$mins:0$rem" else "$mins:$rem"
            }
            isWhisper = settings.whisperMode
            modelShortTag = settings.selectedModel.family.paramCount

            val sysNight = (context.resources.configuration.uiMode and android.content.res.Configuration.UI_MODE_NIGHT_MASK) ==
                android.content.res.Configuration.UI_MODE_NIGHT_YES
            val wantLight = when (settings.themeMode) {
                com.cohere.flow.ui.theme.AppThemeMode.LIGHT -> true
                com.cohere.flow.ui.theme.AppThemeMode.DARK -> false
                com.cohere.flow.ui.theme.AppThemeMode.SYSTEM -> !sysNight
            }
            if (wantLight != isLightTheme) {
                isLightTheme = wantLight
                rebuildShaders(width, height)
            }
            invalidate()
        }

        override fun onDraw(canvas: Canvas) {
            super.onDraw(canvas)
            val w = width.toFloat()
            val h = height.toFloat()
            if (w <= 0f || h <= 0f) return
            val radius = h / 2f

            val isCommand = (session as? FlowSessionState.Recording)?.isCommandMode == true ||
                (session as? FlowSessionState.Transcribing)?.isCommandMode == true

            val goldPrimary = if (isLightTheme) lightGoldPrimary else darkGoldPrimary
            val goldBright = if (isLightTheme) lightGoldPrimary else darkGoldBright
            val textColor = if (isLightTheme) lightTextPrimary else darkTextPrimary

            val accent = when {
                isCommand -> colorViolet
                isWhisper -> colorWhisper
                else -> goldPrimary
            }

            // Carved basalt / sandstone body (reuses cached LinearGradient shader)
            val rimStroke = (h * 0.048f).coerceIn(2.2f, 5f)
            rect.set(rimStroke, rimStroke, w - rimStroke, h - rimStroke)
            canvas.drawRoundRect(rect, radius, radius, bgPaint)

            // Double burnished gold bezel rim
            outerGoldRim.strokeWidth = rimStroke
            canvas.drawRoundRect(rect, radius, radius, outerGoldRim)

            innerRect.set(rimStroke * 2.1f, rimStroke * 2.1f, w - rimStroke * 2.1f, h - rimStroke * 2.1f)
            innerRim.strokeWidth = (rimStroke * 0.45f).coerceAtLeast(1f)
            canvas.drawRoundRect(innerRect, radius - rimStroke, radius - rimStroke, innerRim)

            when (session) {
                is FlowSessionState.Recording -> {
                    // Left Terracotta / Violet recording pulse dot
                    dotPaint.color = if (isCommand) colorViolet else colorTerracotta
                    canvas.drawCircle(h * 0.48f, h / 2f, h * 0.14f, dotPaint)

                    // Timer next to dot ("0:12", formatted at 1 Hz instead of 30 Hz)
                    val timerText = cachedTimerText
                    textPaint.textSize = h * 0.30f
                    textPaint.color = textColor
                    val timerX = h * 0.76f
                    canvas.drawText(timerText, timerX, h * 0.60f, textPaint)

                    // Multi-cluster golden Mbira waveform in center (primitive FloatArray, cached shader)
                    val waveStartX = timerX + textPaint.measureText(timerText) + h * 0.22f
                    val waveEndX = w - h * 0.72f
                    val barCount = bars.size
                    if (waveEndX > waveStartX + 20f && barCount > 0) {
                        val step = max(4f, (waveEndX - waveStartX) / barCount)
                        barPaint.strokeWidth = max(2.8f, step * 0.50f)
                        barPaint.shader = cachedBarShader
                        val mid = (barCount - 1) / 2f
                        for (i in 0 until barCount) {
                            val dist = abs(i - mid) / max(1f, mid)
                            val env = 1f - dist * 0.35f
                            val amp = bars[i].coerceIn(0.14f, 1.0f) * env
                            val barHalfH = (h * 0.31f) * amp
                            val x = waveStartX + i * step + step * 0.3f
                            canvas.drawLine(x, h / 2f - barHalfH, x, h / 2f + barHalfH, barPaint)
                        }
                        barPaint.shader = null
                    }

                    // Minimal golden mic glyph on right (zero-allocation pre-allocated Paint & RectFs)
                    drawMiniMicGlyph(canvas, w - h * 0.42f, h / 2f, h * 0.18f, accent)
                }
                is FlowSessionState.Transcribing -> {
                    textPaint.textSize = h * 0.30f
                    textPaint.color = goldBright
                    val label = if (isCommand) "✦ Editing" else "Cohere $modelShortTag"
                    val tw = textPaint.measureText(label)
                    canvas.drawText(label, (w - tw) / 2f, h * 0.60f, textPaint)
                }
                else -> {
                    // Idle carved-stone medallion with 5-tine Golden Ratio Mbira crest
                    val cx = w / 2f
                    val cy = h / 2f
                    val spacing = w * 0.115f
                    barPaint.shader = null
                    barPaint.strokeWidth = max(2.5f, w * 0.064f)
                    barPaint.color = accent
                    for (i in idleBarHeights.indices) {
                        val x = cx + (i - 2) * spacing
                        val half = h * idleBarHeights[i] * 0.38f
                        canvas.drawLine(x, cy - half, x, cy + half, barPaint)
                    }
                }
            }
        }

        private fun drawMiniMicGlyph(canvas: Canvas, cx: Float, cy: Float, r: Float, color: Int) {
            micPaint.color = color
            micPaint.strokeWidth = (r * 0.24f).coerceAtLeast(1.8f)
            micBodyRect.set(cx - r * 0.45f, cy - r * 0.85f, cx + r * 0.45f, cy + r * 0.25f)
            canvas.drawRoundRect(micBodyRect, r * 0.45f, r * 0.45f, micPaint)
            micArcRect.set(cx - r * 0.78f, cy - r * 0.45f, cx + r * 0.78f, cy + r * 0.58f)
            canvas.drawArc(micArcRect, 0f, 180f, false, micPaint)
            canvas.drawLine(cx, cy + r * 0.58f, cx, cy + r * 0.95f, micPaint)
        }
    }
}
