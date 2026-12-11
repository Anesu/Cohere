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

/**
 * Over-the-Top Floating Dictation Pill (`TYPE_APPLICATION_OVERLAY`).
 *
 * Designed for seamless Wispr Flow-style dictation over ANY Android app without stealing keyboard focus:
 * - Idle: sleek translucent magnetic pill docked to screen edge (tap to dictate, long-press for Command Mode, drag anywhere)
 * - Recording: expands into a live 16-bar animated waveform capsule with timer, mode badge, Cancel (X), and Stop/Insert button
 * - Transcribing: glowing emerald processing pulse
 * - Completed: mini floating action strip showing inserted snippet + Undo / Copy / Dismiss (auto-hides after 5.5s)
 */
class FloatingOverlayManager(
    private val context: Context,
    private val coordinator: FlowCoordinator
) {
    private val windowManager = context.getSystemService(Context.WINDOW_SERVICE) as WindowManager
    private val mainHandler = Handler(Looper.getMainLooper())

    private var rootContainer: LinearLayout? = null
    private var pillCanvas: FlowPillView? = null
    private var actionBar: LinearLayout? = null
    private var previewLabel: TextView? = null
    private var undoBtn: TextView? = null
    private var copyBtn: TextView? = null
    private var commandBtn: TextView? = null
    private var layoutParams: WindowManager.LayoutParams? = null

    private var autoDismissRunnable: Runnable? = null
    private var lastCompletedText: String = ""
    private var latestSettings: FlowSettings = FlowSettings()

    var isShowing: Boolean = false
        private set

    private fun dp(value: Float): Int =
        TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, value, context.resources.displayMetrics).toInt()

    @SuppressLint("ClickableViewAccessibility")
    fun show() {
        if (isShowing) return
        val dm = context.resources.displayMetrics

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
            x = dm.widthPixels - dp(80f)
            y = (dm.heightPixels * 0.58f).toInt()
        }
        layoutParams = params

        val container = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.END
        }

        // 1. Floating Pill Canvas (Idle orb -> Live Waveform Capsule)
        val pill = FlowPillView(context).apply {
            layoutParams = LinearLayout.LayoutParams(dp(60f), dp(60f))
        }
        setupTouchGestures(pill, params)
        pillCanvas = pill

        // 2. Mini Post-Dictation / Command Action Bar (hidden when idle)
        val bar = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(13f), dp(6f), dp(13f), dp(6f))
            background = GradientDrawable().apply {
                setColor(Color.parseColor("#F2191713"))
                cornerRadius = dp(21f).toFloat()
                setStroke(dp(1f), Color.parseColor("#88D9A756"))
            }
            visibility = View.GONE
        }

        val preview = TextView(context).apply {
            setTextColor(Color.parseColor("#F3EDE2"))
            textSize = 12f
            maxLines = 1
            maxWidth = dp(165f)
            ellipsize = android.text.TextUtils.TruncateAt.END
        }
        previewLabel = preview

        val undo = makeChipButton("Undo", "#D15B38") {
            coordinator.undoLastInsertion()
            hideActionBar()
        }
        val copy = makeChipButton("Copy", "#D9A756") {
            if (lastCompletedText.isNotBlank()) coordinator.copyToClipboard(lastCompletedText)
            hideActionBar()
        }
        val cmd = makeChipButton("✦", "#B38CD9") {
            hideActionBar()
            coordinator.startDictation(commandMode = true)
        }
        val close = makeChipButton("✕", "#A89F8F") {
            coordinator.dismissCompleted()
            hideActionBar()
        }

        undoBtn = undo
        copyBtn = copy
        commandBtn = cmd

        bar.addView(preview)
        bar.addView(undo)
        bar.addView(copy)
        bar.addView(cmd)
        bar.addView(close)
        actionBar = bar

        val barLp = LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.WRAP_CONTENT,
            LinearLayout.LayoutParams.WRAP_CONTENT
        ).apply { topMargin = dp(6f) }

        container.addView(pill)
        container.addView(bar, barLp)
        rootContainer = container

        runCatching {
            windowManager.addView(container, params)
            isShowing = true
        }
    }

    private fun makeChipButton(label: String, hexColor: String, onClick: () -> Unit): TextView {
        return TextView(context).apply {
            text = label
            setTextColor(Color.parseColor(hexColor))
            textSize = 12f
            setPadding(dp(8f), dp(4f), dp(8f), dp(4f))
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

                    // Long-press on idle pill starts Voice Command Mode (or cancels if already recording)
                    val lpRun = Runnable {
                        if (!dragging) {
                            longPressTriggered = true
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
                        coordinator.toggleDictation(commandMode = false)
                    } else if (dragging) {
                        // Swipe left > 90dp while recording cancels cleanly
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
        settings: FlowSettings
    ) {
        latestSettings = settings
        val pill = pillCanvas ?: return
        val params = layoutParams ?: return
        val container = rootContainer ?: return

        val desiredWidthDp = when (session) {
            is FlowSessionState.Recording -> 196f
            is FlowSessionState.Transcribing -> 156f
            else -> 58f
        }
        val desiredHeightDp = when (session) {
            is FlowSessionState.Recording -> 52f
            is FlowSessionState.Transcribing -> 48f
            else -> 58f
        }

        val targetW = dp(desiredWidthDp)
        val targetH = dp(desiredHeightDp)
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

        when (session) {
            is FlowSessionState.Completed -> {
                lastCompletedText = session.text
                previewLabel?.text = session.text
                undoBtn?.visibility = if (session.canUndo) View.VISIBLE else View.GONE
                copyBtn?.visibility = View.VISIBLE
                commandBtn?.visibility = View.VISIBLE
                actionBar?.visibility = View.VISIBLE
                scheduleActionBarAutoDismiss()
            }
            is FlowSessionState.Error -> {
                previewLabel?.text = session.message
                undoBtn?.visibility = View.GONE
                copyBtn?.visibility = View.GONE
                commandBtn?.visibility = View.GONE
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
        runCatching {
            rootContainer?.let { windowManager.removeView(it) }
        }
        rootContainer = null
        pillCanvas = null
        actionBar = null
        isShowing = false
    }

    /**
     * Custom GPU-accelerated Canvas view rendering the Cohere Flow floating bubble & live waveform.
     */
    private class FlowPillView(context: Context) : View(context) {
        private var session: FlowSessionState = FlowSessionState.Idle
        private var bars: List<Float> = List(16) { 0.1f }
        private var elapsedMs: Long = 0L
        private var isWhisper: Boolean = false
        private var modelShortTag: String = "2.0"
        private var pulsePhase: Float = 0f

        private val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG)
        private val borderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = 3f
        }
        private val barPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            strokeCap = Paint.Cap.ROUND
        }
        private val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            textSize = 30f
            isFakeBoldText = true
        }
        private val badgePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            textSize = 22f
            isFakeBoldText = true
        }
        private val rect = RectF()

        fun updateState(
            s: FlowSessionState,
            telemetry: AudioCaptureEngine.LiveAudioTelemetry,
            settings: FlowSettings
        ) {
            session = s
            bars = telemetry.bars
            elapsedMs = telemetry.elapsedMs
            isWhisper = settings.whisperMode
            modelShortTag = if (settings.selectedModel.family.paramCount == "2B") "2B" else "Nano"
            pulsePhase = (pulsePhase + 0.18f) % 6.283f
            invalidate()
        }

        override fun onDraw(canvas: Canvas) {
            super.onDraw(canvas)
            val w = width.toFloat()
            val h = height.toFloat()
            val radius = h / 2f
            rect.set(3f, 3f, w - 3f, h - 3f)

            val isCommand = (session as? FlowSessionState.Recording)?.isCommandMode == true ||
                (session as? FlowSessionState.Transcribing)?.isCommandMode == true

            val accent = when {
                isCommand -> Color.parseColor("#B38CD9") // Sacred Mbira violet
                session is FlowSessionState.Recording -> Color.parseColor("#D9A756") // Soapstone Gold
                session is FlowSessionState.Transcribing -> Color.parseColor("#7CA7B8") // Zambezi mist
                else -> Color.parseColor("#D9A756")
            }

            bgPaint.shader = LinearGradient(
                0f, 0f, w, h,
                Color.parseColor("#F51B1814"),
                Color.parseColor("#F50E0D0B"),
                Shader.TileMode.CLAMP
            )
            canvas.drawRoundRect(rect, radius, radius, bgPaint)

            borderPaint.color = if (session is FlowSessionState.Idle) Color.parseColor("#88D9A756") else accent
            canvas.drawRoundRect(rect, radius, radius, borderPaint)

            when (session) {
                is FlowSessionState.Recording -> {
                    // Terracotta / Violet recording pulse dot
                    val dotPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                        color = if (isCommand) Color.parseColor("#B38CD9") else Color.parseColor("#D15B38")
                    }
                    canvas.drawCircle(h * 0.44f, h / 2f, h * 0.14f, dotPaint)

                    // Live 16-bar golden Mbira waveform
                    val waveStartX = h * 0.78f
                    val waveEndX = w - h * 1.15f
                    val barCount = bars.size
                    val step = max(6f, (waveEndX - waveStartX) / barCount)
                    barPaint.color = accent
                    barPaint.strokeWidth = max(4f, step * 0.52f)
                    for (i in 0 until barCount) {
                        val amp = bars[i].coerceIn(0.12f, 1.0f)
                        val barHalfH = (h * 0.34f) * amp
                        val x = waveStartX + i * step + step * 0.3f
                        canvas.drawLine(x, h / 2f - barHalfH, x, h / 2f + barHalfH, barPaint)
                    }

                    // Elapsed timer on right
                    val secs = elapsedMs / 1000
                    val timerText = String.format("%d:%02d", secs / 60, secs % 60)
                    badgePaint.color = Color.parseColor("#F3EDE2")
                    canvas.drawText(timerText, w - h * 1.02f, h * 0.58f, badgePaint)
                }
                is FlowSessionState.Transcribing -> {
                    textPaint.textSize = h * 0.29f
                    textPaint.color = Color.parseColor("#F3EDE2")
                    val label = if (isCommand) "Editing..." else "Cohere $modelShortTag"
                    val tw = textPaint.measureText(label)
                    canvas.drawText(label, (w - tw) / 2f, h * 0.60f, textPaint)
                }
                else -> {
                    // Idle iconic Golden Ratio 5-tine Mbira wave emblem
                    val barHeights = floatArrayOf(0.24f, 0.42f, 0.66f, 0.42f, 0.24f)
                    val cx = w / 2f
                    val cy = h / 2f
                    val spacing = w * 0.115f
                    barPaint.strokeWidth = w * 0.064f
                    barPaint.color = if (isWhisper) Color.parseColor("#7CA7B8") else accent
                    for (i in barHeights.indices) {
                        val x = cx + (i - 2) * spacing
                        val half = h * barHeights[i] * 0.40f
                        canvas.drawLine(x, cy - half, x, cy + half, barPaint)
                    }
                }
            }
        }
    }
}
