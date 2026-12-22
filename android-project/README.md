# CalmKeys — Native Android Keyboard (Kotlin)

CalmKeys is a native Android `InputMethodService` keyboard written in Kotlin with a calm dark theme and teal accent.

## Build & Run in Android Studio

1. Open the `android-project` folder in **Android Studio** (Koala / Ladybug or newer).
2. Let Gradle sync. It pulls `ai.moonshine:moonshine-voice:0.1.6` from Maven Central.
3. Run the `app` configuration on a physical Android device (`minSdk 26`).
4. On the main screen:
   - Tap **1. Enable keyboard** and toggle CalmKeys on in Android settings.
   - Tap **2. Switch to this keyboard** and choose CalmKeys.
   - Tap **Microphone permission** and allow audio recording.
   - Tap the voice model row to choose between **Fast** (Moonshine English tiny streaming, `~45 MB`) and **Accurate** (Moonshine English small streaming, `~170 MB`), then tap **Download** once. Downloaded models can be deleted anytime. After download finishes, voice dictation works completely offline.
   - Each finished setup step shows a tick. Use **Clear learned words** to reset on-device word frequencies and pairs.
5. Type or dictate in any app, or use the test box right on the main screen.

## Key Features

- Works in any Android app via `InputMethodService`.
- Reference layout: full number row with backtick and hold-to-repeat Backspace, Tab and backslash row, Caps Lock with wide pill Enter, both Shift keys with comma and period, and bottom row with `?123`, emoji, wide Space, left/right cursor arrows, and `?123`.
- Small long-press symbols on each key, key-press popup, auto-capitalise, autocorrect, and optional vibration.
- Slim top bar: menu icon (left), offline English & learned suggestions or **Copy transcript** (middle), mic icon (right).
- On-device learning: remembers word frequencies and bigram word pairs locally to predict the next word after a space and finish words as you type. Never learns in password fields.
- Editing tools panel (menu icon): Select all, Copy, Cut, Paste, Undo, Redo, Vibration toggle, and Clipboard history.
- Clipboard history: last 20 copied texts persisted on device; tap to paste, long-press to pin or delete; back button returns to keys.
- Reliable offline English-only Moonshine streaming dictation: locked to `en` (`tiny-streaming-en` for Fast, `small-streaming-en` for Accurate; files: `frontend.ort` or split `frontend.model.ort` + `frontend.weights.ort`, `encoder.ort`, `adapter.ort`, `cross_kv.ort`, `decoder_kv.ort`, `streaming_config.json`, `tokenizer.bin`). Warmed up with a readiness latch, 8× hardware ring buffer plus unbounded FIFO queue, per-sentence commit, flowing edge light ribbons reacting to voice volume, and a `"Finishing..."` spinner on stop that drains all queued audio before re-enabling Enter and **Copy transcript**.
- 8 glass keyboard styles (`Frost Glass`, `Crystal Edge`, `Pill`, `Bubble`, `One Pane`, `Floating`, `Split`, `One-Handed`) and 10 themes (`Rose Gold`, `Midnight Teal`, `Deep Ocean`, `Aurora`, `Lavender Mist`, `Emerald`, `Ruby`, `Pearl (light)`, `Graphite`, `Berry Dusk`) using frosted translucent keys, large thin letters, bold top-right symbols, fainter alt keys, and a wide solid pill Enter.
- **Keyboard height** full-screen preview with drag handle (25%–55%), live percentage, even key/font scaling, and separate saved heights for portrait and landscape (`Save`, `Cancel`, `Reset`).
- **App loading screen** with centered icon and soft flowing teal/blue/purple dark-glass glow (zero fake delay, fades immediately when loaded; keyboard itself opens instantly with no loading screen).
- **7-step first-time setup walkthrough** (Welcome, Enable keyboard, Switch to it, Microphone permission, Voice model download, Style/Theme/Height, Test box + Finish) with auto-detected ticks, Skip on steps 5 & 6, saved progress across restarts, and **Run setup again** in settings.
- **GitHub Actions CI** (`.github/workflows/build.yml`): builds a debug APK on every push and manual run using JDK 17, Android SDK API 35, Gradle 8.9, and the fixed debug-only signing keystore (`app/debug.keystore`) so new APKs install cleanly over old ones.


