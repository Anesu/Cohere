package com.cohere.flow.integration

import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.inputmethodservice.InputMethodService
import android.os.Build
import android.util.TypedValue
import android.view.Gravity
import android.view.KeyEvent
import android.view.View
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.ExtractedTextRequest
import android.view.inputmethod.InputMethodManager
import android.widget.LinearLayout
import android.widget.TextView
import com.cohere.flow.CohereFlowApp
import com.cohere.flow.asr.TranscriptMode
import com.cohere.flow.service.FlowSessionState
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch

/**
 * Companion Cohere Flow Voice Keyboard IME.
 *
 * Works alongside the over-the-top Floating Bubble:
 * Switch to Cohere Flow Voice Keyboard anytime via Android's keyboard switcher button for
 * 100% direct `InputConnection.commitText()` injection (even in password-adjacent or WebView fields),
 * with one-tap bounce back to Samsung Keyboard / Gboard.
 */
class FlowInputMethodService : InputMethodService() {

    companion object {
        @Volatile
        var instance: FlowInputMethodService? = null
            private set
    }

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    @Volatile
    var isInputActive: Boolean = false
        private set

    private var lastCommittedLength: Int = 0
    private var statusTextView: TextView? = null
    private var micButtonView: TextView? = null
    private var modeChipView: TextView? = null
    private var whisperChipView: TextView? = null

    private fun dp(v: Float): Int =
        TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v, resources.displayMetrics).toInt()

    override fun onCreate() {
        super.onCreate()
        instance = this
    }

    override fun onDestroy() {
        instance = null
        isInputActive = false
        scope.cancel()
        super.onDestroy()
    }

    override fun onStartInputView(info: EditorInfo?, restarting: Boolean) {
        super.onStartInputView(info, restarting)
        isInputActive = true
    }

    override fun onFinishInputView(finishingInput: Boolean) {
        super.onFinishInputView(finishingInput)
        isInputActive = false
    }

    override fun onCreateInputView(): View {
        val app = CohereFlowApp.instance

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(Color.parseColor("#0B0F17"))
            setPadding(dp(16f), dp(14f), dp(16f), dp(18f))
        }

        // Top mode & utility strip
        val topRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }

        val modeChip = makePillButton("Clean", "#1E293B", "#34D399") {
            scope.launch {
                app.preferences.update { s ->
                    val next = if (s.transcriptMode == TranscriptMode.CLEAN) TranscriptMode.VERBATIM else TranscriptMode.CLEAN
                    s.copy(transcriptMode = next)
                }
            }
        }
        modeChipView = modeChip

        val whisperChip = makePillButton("Whisper", "#1E293B", "#94A3B8") {
            scope.launch {
                app.preferences.update { s -> s.copy(whisperMode = !s.whisperMode) }
            }
        }
        whisperChipView = whisperChip

        val commandChip = makePillButton("✦ Command", "#2E1065", "#C4B5FD") {
            app.coordinator.toggleDictation(commandMode = true)
        }

        val spacer = View(this).apply {
            layoutParams = LinearLayout.LayoutParams(0, 1, 1f)
        }

        val switchKbBtn = makePillButton("⌨ Switch", "#1E293B", "#E2E8F0") {
            switchBackToPreviousKeyboard()
        }

        topRow.addView(modeChip)
        topRow.addView(marginSpacer(8f))
        topRow.addView(whisperChip)
        topRow.addView(marginSpacer(8f))
        topRow.addView(commandChip)
        topRow.addView(spacer)
        topRow.addView(switchKbBtn)

        // Status subtitle
        val status = TextView(this).apply {
            text = "Tap to dictate • Cohere Transcribe 2"
            setTextColor(Color.parseColor("#94A3B8"))
            textSize = 13f
            gravity = Gravity.CENTER
            setPadding(0, dp(14f), 0, dp(10f))
        }
        statusTextView = status

        // Center controls: Undo | Big Mic Orb | Backspace & Enter
        val centerRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
        }

        val undoBtn = makeCircleButton("↶", "#1E293B", "#F59E0B", 52f) {
            undoLastCommit()
        }

        val micBtn = TextView(this).apply {
            text = "●  SPEAK"
            setTextColor(Color.parseColor("#042F2E"))
            textSize = 16f
            setTypeface(typeface, android.graphics.Typeface.BOLD)
            gravity = Gravity.CENTER
            background = GradientDrawable().apply {
                setColor(Color.parseColor("#34D399"))
                cornerRadius = dp(34f).toFloat()
            }
            layoutParams = LinearLayout.LayoutParams(dp(172f), dp(64f))
            setOnClickListener {
                app.coordinator.toggleDictation(commandMode = false)
            }
        }
        micButtonView = micBtn

        val backspaceBtn = makeCircleButton("⌫", "#1E293B", "#E2E8F0", 52f) {
            currentInputConnection?.deleteSurroundingText(1, 0)
        }

        val enterBtn = makeCircleButton("↵", "#1E293B", "#34D399", 52f) {
            sendDownUpKeyEvents(KeyEvent.KEYCODE_ENTER)
        }

        centerRow.addView(undoBtn)
        centerRow.addView(marginSpacer(14f))
        centerRow.addView(micBtn)
        centerRow.addView(marginSpacer(14f))
        centerRow.addView(backspaceBtn)
        centerRow.addView(marginSpacer(8f))
        centerRow.addView(enterBtn)

        root.addView(topRow)
        root.addView(status)
        root.addView(centerRow)

        observeState()
        return root
    }

    private fun observeState() {
        val app = CohereFlowApp.instance
        scope.launch {
            app.coordinator.sessionState.collect { st ->
                val bg = micButtonView?.background as? GradientDrawable
                when (st) {
                    is FlowSessionState.Recording -> {
                        statusTextView?.text = if (st.isCommandMode) "Listening for voice edit command..." else "Listening... tap again to insert"
                        micButtonView?.text = "■  STOP"
                        micButtonView?.setTextColor(Color.WHITE)
                        bg?.setColor(Color.parseColor(if (st.isCommandMode) "#8B5CF6" else "#EF4444"))
                    }
                    is FlowSessionState.Transcribing -> {
                        statusTextView?.text = st.statusText
                        micButtonView?.text = "TRANSCRIBING..."
                        micButtonView?.setTextColor(Color.WHITE)
                        bg?.setColor(Color.parseColor("#0284C7"))
                    }
                    is FlowSessionState.Completed -> {
                        statusTextView?.text = "Inserted (${st.latencyMs}ms • ${"%.1f".format(st.rtfx)}x)"
                        micButtonView?.text = "●  SPEAK"
                        micButtonView?.setTextColor(Color.parseColor("#042F2E"))
                        bg?.setColor(Color.parseColor("#34D399"))
                    }
                    is FlowSessionState.Error -> {
                        statusTextView?.text = st.message
                        micButtonView?.text = "●  SPEAK"
                        micButtonView?.setTextColor(Color.parseColor("#042F2E"))
                        bg?.setColor(Color.parseColor("#34D399"))
                    }
                    FlowSessionState.Idle -> {
                        statusTextView?.text = "Tap to dictate • Cohere Transcribe 2"
                        micButtonView?.text = "●  SPEAK"
                        micButtonView?.setTextColor(Color.parseColor("#042F2E"))
                        bg?.setColor(Color.parseColor("#34D399"))
                    }
                }
            }
        }
        scope.launch {
            app.preferences.settingsFlow.collect { s ->
                modeChipView?.text = if (s.transcriptMode == TranscriptMode.CLEAN) "Clean" else "Verbatim"
                whisperChipView?.setTextColor(
                    Color.parseColor(if (s.whisperMode) "#38BDF8" else "#94A3B8")
                )
            }
        }
    }

    fun commitDictatedText(text: String): Boolean {
        val ic = currentInputConnection ?: return false
        val before = ic.getTextBeforeCursor(2, 0)?.toString().orEmpty()
        val needsSpace = before.isNotEmpty() && !before.last().isWhitespace() && !text.startsWith("\n") &&
            text.firstOrNull()?.let { it !in ".,!?;:)]}" } == true
        val payload = if (needsSpace) " $text" else text
        val ok = ic.commitText(payload, 1)
        if (ok) lastCommittedLength = payload.length
        return ok
    }

    fun undoLastCommit(): Boolean {
        val ic = currentInputConnection ?: return false
        if (lastCommittedLength <= 0) return false
        val ok = ic.deleteSurroundingText(lastCommittedLength, 0)
        if (ok) lastCommittedLength = 0
        return ok
    }

    fun getSelectedOrFullText(): String {
        val ic = currentInputConnection ?: return ""
        val selected = ic.getSelectedText(0)?.toString()
        if (!selected.isNullOrBlank()) return selected
        val extracted = ic.getExtractedText(ExtractedTextRequest(), 0)
        return extracted?.text?.toString().orEmpty()
    }

    fun replaceText(newText: String): Boolean {
        val ic = currentInputConnection ?: return false
        val selected = ic.getSelectedText(0)
        if (!selected.isNullOrEmpty()) {
            return ic.commitText(newText, 1)
        }
        val extracted = ic.getExtractedText(ExtractedTextRequest(), 0)
        val totalLen = extracted?.text?.length ?: 0
        ic.setSelection(0, totalLen)
        return ic.commitText(newText, 1)
    }

    fun clearAll(): Boolean = replaceText("")

    private fun switchBackToPreviousKeyboard() {
        val switched = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            switchToPreviousInputMethod()
        } else {
            false
        }
        if (!switched) {
            val imm = getSystemService(INPUT_METHOD_SERVICE) as InputMethodManager
            imm.showInputMethodPicker()
        }
    }

    private fun makePillButton(label: String, bgHex: String, textHex: String, onClick: () -> Unit): TextView {
        return TextView(this).apply {
            text = label
            setTextColor(Color.parseColor(textHex))
            textSize = 12f
            setPadding(dp(12f), dp(7f), dp(12f), dp(7f))
            background = GradientDrawable().apply {
                setColor(Color.parseColor(bgHex))
                cornerRadius = dp(16f).toFloat()
            }
            setOnClickListener { onClick() }
        }
    }

    private fun makeCircleButton(label: String, bgHex: String, textHex: String, sizeDp: Float, onClick: () -> Unit): TextView {
        return TextView(this).apply {
            text = label
            setTextColor(Color.parseColor(textHex))
            textSize = 18f
            gravity = Gravity.CENTER
            background = GradientDrawable().apply {
                setColor(Color.parseColor(bgHex))
                cornerRadius = dp(sizeDp / 2f).toFloat()
            }
            layoutParams = LinearLayout.LayoutParams(dp(sizeDp), dp(sizeDp))
            setOnClickListener { onClick() }
        }
    }

    private fun marginSpacer(widthDp: Float): View =
        View(this).apply { layoutParams = LinearLayout.LayoutParams(dp(widthDp), 1) }
}
