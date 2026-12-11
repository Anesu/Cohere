package com.cohere.flow.integration

import android.accessibilityservice.AccessibilityButtonController
import android.accessibilityservice.AccessibilityService
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.util.Log
import android.view.KeyEvent
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import com.cohere.flow.CohereFlowApp
import com.cohere.flow.data.FlowSettings
import com.cohere.flow.data.HardwareTriggerMode
import com.cohere.flow.service.FlowSessionState
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/**
 * Core system-wide Android Accessibility Service powering:
 * 1. Direct cursor-aware text injection into ANY app (works alongside Samsung Keyboard / Gboard!)
 * 2. Smart clipboard-paste fallback with automatic clipboard restoration for non-editable WebViews/terminals
 * 3. Active app package & label detection for Context-Aware Per-App Styles
 * 4. Selected/focused text retrieval & replacement for Voice Command Mode + Undo
 * 5. Hardware button triggers: Double-Press Vol Down, Hold Vol Down/Up PTT, Both Volume Keys, Headset/S Pen keys
 * 6. Native Samsung Accessibility Floating Button / 2-finger gesture trigger
 */
class FlowAccessibilityService : AccessibilityService() {

    companion object {
        private const val TAG = "FlowAccessibilitySvc"
        private const val DOUBLE_PRESS_WINDOW_MS = 380L
        private const val PTT_HOLD_DELAY_MS = 240L

        @Volatile
        var instance: FlowAccessibilityService? = null
            private set

        private val _isConnected = MutableStateFlow(false)
        val isConnected: StateFlow<Boolean> = _isConnected.asStateFlow()

        private val _isTextFieldFocused = MutableStateFlow(false)
        val isTextFieldFocused: StateFlow<Boolean> = _isTextFieldFocused.asStateFlow()

        private val _activeAppPackage = MutableStateFlow<String?>(null)
        val activeAppPackage: StateFlow<String?> = _activeAppPackage.asStateFlow()
    }

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val mainHandler = Handler(Looper.getMainLooper())

    @Volatile
    var currentPackageName: String? = null
        private set

    @Volatile
    var currentAppLabel: String? = null
        private set

    private var latestSettings: FlowSettings = FlowSettings()

    // Undo state snapshot
    private var previousFieldText: String? = null
    private var previousFieldSelectionStart: Int = -1

    // Hardware key state machines
    private var lastVolDownUpMs = 0L
    private var volUpPressed = false
    private var volDownPressed = false
    private var pttActive = false
    private var pttStartRunnable: Runnable? = null

    private var a11yButtonCallback: AccessibilityButtonController.AccessibilityButtonCallback? = null

    override fun onServiceConnected() {
        super.onServiceConnected()
        instance = this
        _isConnected.value = true
        Log.i(TAG, "Cohere Flow Accessibility Service connected")

        scope.launch {
            CohereFlowApp.instance.preferences.settingsFlow.collect { s ->
                latestSettings = s
            }
        }

        // Register Android Accessibility Button / 2-finger gesture shortcut
        runCatching {
            val cb = object : AccessibilityButtonController.AccessibilityButtonCallback() {
                override fun onClicked(controller: AccessibilityButtonController) {
                    CohereFlowApp.instance.coordinator.toggleDictation(commandMode = false)
                }
            }
            a11yButtonCallback = cb
            accessibilityButtonController.registerAccessibilityButtonCallback(cb)
        }
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        if (event == null) return

        val pkg = event.packageName?.toString()
        if (!pkg.isNullOrBlank() && pkg != packageName && !pkg.startsWith("com.android.systemui")) {
            if (pkg != currentPackageName) {
                currentPackageName = pkg
                currentAppLabel = resolveAppLabel(pkg)
                _activeAppPackage.value = pkg
            }
        }

        when (event.eventType) {
            AccessibilityEvent.TYPE_VIEW_FOCUSED,
            AccessibilityEvent.TYPE_VIEW_CLICKED,
            AccessibilityEvent.TYPE_VIEW_TEXT_SELECTION_CHANGED -> {
                val src = event.source
                val editable = src?.isEditable == true
                if (editable) {
                    _isTextFieldFocused.value = true
                } else if (event.eventType == AccessibilityEvent.TYPE_VIEW_FOCUSED) {
                    val focused = findFocusedEditableNode()
                    _isTextFieldFocused.value = focused != null
                }
            }
            AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED -> {
                val focused = findFocusedEditableNode()
                _isTextFieldFocused.value = focused != null
            }
        }
    }

    override fun onKeyEvent(event: KeyEvent): Boolean {
        val code = event.keyCode
        val action = event.action
        val mode = latestSettings.hardwareTriggerMode
        val coordinator = CohereFlowApp.instance.coordinator

        // 1. Bluetooth / USB-C headset hook or dedicated hardware shutter / F12 key (e.g. S Pen / BT clicker)
        if (latestSettings.headsetButtonTrigger &&
            (code == KeyEvent.KEYCODE_HEADSETHOOK || code == KeyEvent.KEYCODE_F12)
        ) {
            if (action == KeyEvent.ACTION_DOWN && event.repeatCount == 0) {
                coordinator.toggleDictation(commandMode = false)
                return true
            }
            if (action == KeyEvent.ACTION_UP) return true
        }

        if (mode == HardwareTriggerMode.DISABLED) return false

        // Track both volume keys state
        if (code == KeyEvent.KEYCODE_VOLUME_UP) {
            volUpPressed = (action == KeyEvent.ACTION_DOWN)
        } else if (code == KeyEvent.KEYCODE_VOLUME_DOWN) {
            volDownPressed = (action == KeyEvent.ACTION_DOWN)
        }

        // 2. Both Volume Keys pressed simultaneously
        if (mode == HardwareTriggerMode.BOTH_VOLUME_KEYS &&
            (code == KeyEvent.KEYCODE_VOLUME_UP || code == KeyEvent.KEYCODE_VOLUME_DOWN)
        ) {
            if (action == KeyEvent.ACTION_DOWN && volUpPressed && volDownPressed && event.repeatCount == 0) {
                coordinator.toggleDictation(commandMode = false)
                return true
            }
            return false
        }

        // 3. Double-Press Volume Down (only intercepts second tap within 380ms; normal volume still works!)
        if (mode == HardwareTriggerMode.DOUBLE_PRESS_VOL_DOWN && code == KeyEvent.KEYCODE_VOLUME_DOWN) {
            if (action == KeyEvent.ACTION_DOWN && event.repeatCount == 0) {
                val now = System.currentTimeMillis()
                if (now - lastVolDownUpMs <= DOUBLE_PRESS_WINDOW_MS) {
                    lastVolDownUpMs = 0L
                    coordinator.toggleDictation(commandMode = false)
                    return true
                }
            } else if (action == KeyEvent.ACTION_UP) {
                lastVolDownUpMs = System.currentTimeMillis()
            }
            return false
        }

        // 4. Push-to-Talk Hold Volume Down or Hold Volume Up
        val pttKey = when (mode) {
            HardwareTriggerMode.HOLD_VOL_DOWN_PTT -> KeyEvent.KEYCODE_VOLUME_DOWN
            HardwareTriggerMode.HOLD_VOL_UP_PTT -> KeyEvent.KEYCODE_VOLUME_UP
            else -> -1
        }
        if (code == pttKey) {
            when (action) {
                KeyEvent.ACTION_DOWN -> {
                    if (event.repeatCount == 0) {
                        pttActive = false
                        val r = Runnable {
                            pttActive = true
                            coordinator.startDictation(commandMode = false)
                        }
                        pttStartRunnable = r
                        mainHandler.postDelayed(r, PTT_HOLD_DELAY_MS)
                    }
                    return pttActive
                }
                KeyEvent.ACTION_UP -> {
                    pttStartRunnable?.let { mainHandler.removeCallbacks(it) }
                    pttStartRunnable = null
                    if (pttActive) {
                        pttActive = false
                        if (coordinator.sessionState.value is FlowSessionState.Recording) {
                            coordinator.stopDictationAndProcess()
                        }
                        return true
                    }
                }
            }
        }

        return false
    }

    override fun onInterrupt() = Unit

    override fun onDestroy() {
        instance = null
        _isConnected.value = false
        _isTextFieldFocused.value = false
        a11yButtonCallback?.let { cb ->
            runCatching { accessibilityButtonController.unregisterAccessibilityButtonCallback(cb) }
        }
        scope.cancel()
        super.onDestroy()
    }

    /**
     * Inserts dictated text cleanly at the exact cursor position in the focused field of ANY app.
     * Preserves surrounding text, smart-spaces naturally, saves Undo snapshot, and falls back
     * to clipboard paste + restore on non-standard editors (WebViews/Chromium/Termux).
     */
    fun insertTextAtCursor(textToInsert: String): Boolean {
        val node = findFocusedEditableNode() ?: return false
        val existingRaw = node.text?.toString()
        val hintText = node.hintText?.toString()
        val existing = if (existingRaw == null || existingRaw == hintText) "" else existingRaw

        val selStart = node.textSelectionStart.takeIf { it in 0..existing.length } ?: existing.length
        val selEnd = node.textSelectionEnd.takeIf { it in selStart..existing.length } ?: selStart

        previousFieldText = existing
        previousFieldSelectionStart = selStart

        val before = existing.substring(0, selStart)
        val after = existing.substring(selEnd)
        val needsLeadingSpace = before.isNotEmpty() && !before.last().isWhitespace() && !textToInsert.startsWith("\n") &&
            textToInsert.firstOrNull()?.let { it !in ".,!?;:)]}" } == true
        val needsTrailingSpace = after.isNotEmpty() && !after.first().isWhitespace() && !textToInsert.endsWith("\n")

        val insertChunk = buildString {
            if (needsLeadingSpace) append(' ')
            append(textToInsert)
            if (needsTrailingSpace) append(' ')
        }

        val combined = before + insertChunk + after
        val newCursor = before.length + insertChunk.length

        // Strategy A: Direct ACTION_SET_TEXT + cursor restoration (fastest & cleanest — never touches clipboard!)
        val setArgs = Bundle().apply {
            putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, combined)
        }
        if (node.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, setArgs)) {
            val selArgs = Bundle().apply {
                putInt(AccessibilityNodeInfo.ACTION_ARGUMENT_SELECTION_START_INT, newCursor)
                putInt(AccessibilityNodeInfo.ACTION_ARGUMENT_SELECTION_END_INT, newCursor)
            }
            node.performAction(AccessibilityNodeInfo.ACTION_SET_SELECTION, selArgs)
            return true
        }

        // Strategy B: Fallback ACTION_PASTE with automatic previous-clipboard restoration (works in WebViews/Discord/Termux)
        return pasteWithClipboardRestore(node, insertChunk)
    }

    /** Retrieves highlighted selection (or entire focused field) for Wispr Flow Command Mode. */
    fun getSelectedOrFocusedText(): String {
        val node = findFocusedEditableNode() ?: return ""
        val raw = node.text?.toString() ?: return ""
        if (raw == node.hintText?.toString()) return ""
        val start = node.textSelectionStart
        val end = node.textSelectionEnd
        return if (start in 0..raw.length && end in (start + 1)..raw.length) {
            raw.substring(start, end)
        } else {
            raw
        }
    }

    /** Replaces highlighted selection (or entire field if no range selected) for Command Mode. */
    fun replaceSelectedOrFocusedText(replacement: String): Boolean {
        val node = findFocusedEditableNode() ?: return false
        val existing = node.text?.toString().orEmpty()
        previousFieldText = existing
        previousFieldSelectionStart = node.textSelectionStart

        val start = node.textSelectionStart
        val end = node.textSelectionEnd
        val updated = if (start in 0..existing.length && end in (start + 1)..existing.length) {
            existing.substring(0, start) + replacement + existing.substring(end)
        } else {
            replacement
        }
        val args = Bundle().apply {
            putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, updated)
        }
        if (node.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, args)) {
            val cursorPos = if (start in 0..existing.length && end > start) start + replacement.length else updated.length
            val selArgs = Bundle().apply {
                putInt(AccessibilityNodeInfo.ACTION_ARGUMENT_SELECTION_START_INT, cursorPos)
                putInt(AccessibilityNodeInfo.ACTION_ARGUMENT_SELECTION_END_INT, cursorPos)
            }
            node.performAction(AccessibilityNodeInfo.ACTION_SET_SELECTION, selArgs)
            return true
        }
        return pasteWithClipboardRestore(node, replacement)
    }

    fun undoLastInsertion(): Boolean {
        val prev = previousFieldText ?: return false
        val node = findFocusedEditableNode() ?: return false
        val args = Bundle().apply {
            putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, prev)
        }
        val ok = node.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, args)
        if (ok) {
            if (previousFieldSelectionStart in 0..prev.length) {
                val selArgs = Bundle().apply {
                    putInt(AccessibilityNodeInfo.ACTION_ARGUMENT_SELECTION_START_INT, previousFieldSelectionStart)
                    putInt(AccessibilityNodeInfo.ACTION_ARGUMENT_SELECTION_END_INT, previousFieldSelectionStart)
                }
                node.performAction(AccessibilityNodeInfo.ACTION_SET_SELECTION, selArgs)
            }
            previousFieldText = null
        }
        return ok
    }

    fun performSelectAll(): Boolean {
        val node = findFocusedEditableNode() ?: return false
        val len = node.text?.length ?: 0
        val selArgs = Bundle().apply {
            putInt(AccessibilityNodeInfo.ACTION_ARGUMENT_SELECTION_START_INT, 0)
            putInt(AccessibilityNodeInfo.ACTION_ARGUMENT_SELECTION_END_INT, len)
        }
        return node.performAction(AccessibilityNodeInfo.ACTION_SET_SELECTION, selArgs)
    }

    private fun pasteWithClipboardRestore(node: AccessibilityNodeInfo, text: String): Boolean {
        val cm = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        val previousClip = cm.primaryClip
        cm.setPrimaryClip(ClipData.newPlainText("Cohere Flow", text))
        val pasted = node.performAction(AccessibilityNodeInfo.ACTION_PASTE)
        if (previousClip != null) {
            mainHandler.postDelayed({
                runCatching { cm.setPrimaryClip(previousClip) }
            }, 350L)
        }
        return pasted
    }

    private fun findFocusedEditableNode(): AccessibilityNodeInfo? {
        val direct = findFocus(AccessibilityNodeInfo.FOCUS_INPUT)
        if (direct != null && direct.isEditable) return direct
        val root = rootInActiveWindow ?: return direct
        return searchEditableFocused(root) ?: direct
    }

    private fun searchEditableFocused(node: AccessibilityNodeInfo): AccessibilityNodeInfo? {
        if (node.isEditable && node.isFocused) return node
        for (i in 0 until node.childCount) {
            val child = node.getChild(i) ?: continue
            val found = searchEditableFocused(child)
            if (found != null) return found
        }
        return null
    }

    private fun resolveAppLabel(pkg: String): String {
        return runCatching {
            val ai = packageManager.getApplicationInfo(pkg, 0)
            packageManager.getApplicationLabel(ai).toString()
        }.getOrElse { pkg.substringAfterLast('.') }
    }
}
