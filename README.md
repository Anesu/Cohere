# Cohere Flow — On-Device Wispr Flow for Galaxy S26 Ultra

**Cohere Flow** is a native Android voice-to-text & AI dictation studio powered by **Cohere Transcribe 2.0 (2B)** and **Cohere Transcribe 2.0 Nano (450M)** (Apache 2.0), engineered for **100% feature parity with Wispr Flow** and maxed-out **Samsung Galaxy S26 Ultra (16 GB RAM / 1 TB storage)** system integrations.

---

## Highlights

### 1. Native Cohere Transcribe 2 On-Device Engine (ONNX Runtime 1.32)
- **Dual Model Support**: Download and switch instantaneously between all 6 official `onnx-community` builds of **Cohere Transcribe 2.0 Nano (450M)** (`q4f16`, `q4`, `fp32`) and **Cohere Transcribe 2.0 Full (2B)** (`q4f16`, `q4`, `fp32`).
- **Keep-Warm 16 GB RAM Residency**: Dedicated foreground engine keeps the FastConformer encoder & Transformer KV-cache decoder hot in RAM so pressing the Side Button or Floating Bubble starts recording in `<10 ms`.
- **Bit-Accurate Preprocessing & Zero-Copy KV Decoding**: Exact Kotlin port of `CohereAsrFeatureExtractor` (128-bin Slaney Mel spectrogram, preemphasis 0.97, 512 FFT, 400 Hann, 160 hop, energy-based 35 s quiet-point long-audio chunker) + unified zero-copy KV-cache decoding for 4-layer (Nano) and 8-layer (2B) FP32/FP16 ONNX graphs.
- **Full Model Feature Set**: Native `<|clean|>` vs `<|verbatim|>` transcript modes, all **14 languages + auto-detection** (with automatic short-clip explicit fallback), and **word-level timestamps** (from Cohere's 10 ms boundary head) for clickable audio replay & SRT/WebVTT export.
- **Optional Remote Backend**: Seamlessly switch to **Cohere Cloud API** (`transcribe-2.0`) or a **self-hosted vLLM** `/v1/audio/transcriptions` server anytime.

| Model Variant | Params | Disk Size | Est. RAM | Best Use Case on S26 Ultra |
|---|---:|---:|---:|---|
| `nano_q4f16` | 450M | ~375 MB | ~520 MB | Ultra-lightweight, fastest cold start |
| **`nano_q4` (Default)** | 450M | ~545 MB | ~720 MB | Instant everyday dictation, lowest latency |
| `nano_fp32` | 450M | ~1.9 GB | ~2.2 GB | Zero-quantization 450M reference |
| `full_2b_q4f16` | 2B | ~1.6 GB | ~2.1 GB | Compact flagship accuracy & code-switching |
| **`full_2b_q4` (Flagship)** | 2B | ~2.3 GB | ~2.9 GB | #1 open ASR accuracy, fits effortlessly in 16 GB RAM |
| `full_2b_fp32` | 2B | ~8.7 GB | ~9.6 GB | Unquantized 2B studio precision for 16 GB RAM / 1 TB |

### 2. Full Wispr Flow Feature Parity
- **Real-Time Auto-Edits**: Native `<|clean|>` + filler/stutter stripping, **backtracking self-corrections** (*"let's meet at 2, actually 3"* → *"let's meet at 3"*; *"scratch that"*), spoken bullet/numbered lists, and *"new line"* / *"new paragraph"* formatting.
- **Whisper Mode**: Adaptive soft-limited high-gain AGC so you can whisper quietly in meetings or public spaces.
- **Personal Dictionary & Auto-Learn**: Custom names, acronyms, and phonetic overrides (`cube control` → `kubectl`), plus automatic single-word edit detection that offers to save your corrections.
- **Voice Snippets**: Reusable spoken templates (*"my calendar link"*, *"email sign off"*, *"standup template"*) with `{date}`, `{time}`, `{datetime}`, and `{clipboard}` variables.
- **Context-Aware Per-App Styles**: Automatically detects the active app (WhatsApp/Messages → *Casual*, Slack/Teams → *Concise*, Gmail/LinkedIn → *Professional*, Termux/GitHub → *Code*, Obsidian/Samsung Notes → *Verbatim*), plus custom per-app overrides & optional AI Stylist LLM endpoint.
- **Command Mode ("Edit with Your Voice")**: Highlight text or focus a field, long-press the bubble (or trigger Command Mode), and speak edits — instant offline transforms (*"undo"*, *"delete last sentence"*, *"uppercase"*, *"turn into bullet points"*, *"numbered list"*, *"join lines"*, *"make concise"*) plus full semantic LLM rewrites when configured.
- **History, Word-Synced Audio Replay & Share Receiver**: Retain 16 kHz WAV recordings on your 1 TB storage, search transcripts, tap any word to jump audio playback, export SRT/WebVTT, and share WhatsApp/Samsung Voice Recorder audio directly into Cohere Flow.

### 3. Maxed-Out Galaxy S26 Ultra Integrations
1. **Over-the-Top Floating Dictation Pill (`TYPE_APPLICATION_OVERLAY`)**: Floats over every app without stealing keyboard focus; live 16-bar animated waveform; tap to dictate, long-press for Command Mode, swipe left to cancel, drag with magnetic edge docking, optional auto-show only when a text field is focused, and post-dictation Undo/Copy/Command bar.
2. **System-Wide Accessibility Text Injector (`FlowAccessibilityService`)**: Keep Samsung Keyboard or Gboard — Cohere Flow injects directly at your cursor in any app (`ACTION_SET_TEXT` + clipboard-restore fallback), detects active app style context, and reads/replaces selected text for Command Mode.
3. **Side Button Double-Press (Zero-UI `<16 ms` Trigger)**: Map **Settings → Advanced features → Side button → Double press → Open app → `Flow Trigger`** to toggle recording from anywhere without leaving your app.
4. **Side Button Press & Hold (Digital Assistant)**: Registered as a full Android `VoiceInteractionService` — select **Cohere Flow** under **Settings → Apps → Choose default apps → Digital assistant app**, then bind Side Button Press & Hold → Digital Assistant.
5. **Hardware Volume Keys & Push-to-Talk**: Global **Double-Press Volume Down**, **Hold Volume Down/Up (Push-to-Talk)**, **Both Volume Keys**, and **Bluetooth Headset / S Pen remote key** triggers via Accessibility key interception.
6. **Good Lock RegiStar (Back-Tap) & S Pen Air Actions**: Point Back-Tap or S Pen Air Action → Open App → **`Flow Trigger`**.
7. **Companion Voice Keyboard IME (`FlowInputMethodService`)**: Optional voice keyboard with instant 1-tap Globe switch-back to Samsung Keyboard / Gboard.
8. **Quick Settings Tile, Home/Lock Screen Widget, App Shortcuts & Modes & Routines API**:
   - Deep links: `cohereflow://toggle`, `cohereflow://start`, `cohereflow://stop`, `cohereflow://command`, `cohereflow://overlay`
   - Broadcasts (Tasker / Samsung Modes & Routines / ADB):
     - `com.cohere.flow.BROADCAST_TOGGLE`
     - `com.cohere.flow.BROADCAST_COMMAND`
     - `com.cohere.flow.BROADCAST_SWITCH_MODEL` (`--es model_id full_2b_q4`)

---

## Building & Installing on Galaxy S26 Ultra

```bash
# Build debug APK & run all unit tests
./gradlew testDebugUnitTest assembleDebug

# Install directly to your connected Galaxy S26 Ultra via ADB
adb install -r app/build/outputs/apk/debug/app-debug.apk
```

### Quick S26 Ultra First-Time Setup (2 Minutes)
1. Open **Cohere Flow** → **Models** tab → download **Transcribe 2.0 Nano (Q4)** (~545 MB) and/or **Transcribe 2.0 2B (Q4)** (~2.3 GB).
2. Open the **S26 Ultra** tab and tap through the live checklist:
   - Grant **Microphone** & **Display Over Other Apps** (Floating Bubble).
   - Enable **Cohere Flow Dictation Injector** in **Accessibility → Installed apps**.
   - Exempt from **Battery Optimization** so One UI never evicts your warm Cohere model from 16 GB RAM.
   - Bind **Side Button Double-Press → Open app → Flow Trigger** (or set **Cohere Flow** as Digital Assistant for Press & Hold).
   - Add the **Cohere Flow** Quick Settings Tile & Home/Lock Screen Widget!
