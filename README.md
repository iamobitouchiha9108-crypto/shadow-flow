# Shadow Flow

**Shadow Flow** is a native Kotlin Android app for AI voice dictation that works inside any app (WhatsApp, Gmail, Chrome, Slack, Notes, etc.), featuring a draggable floating microphone bubble, cloud Whisper speech-to-text, smart AI cleanup, Hinglish Roman/Devanagari script switching, personal dictionary, voice snippets, and encrypted on-device API key storage.

---

## Features

- **Floating Mic Bubble (`SYSTEM_ALERT_WINDOW`)**:
  - Automatically appears when your soft keyboard opens (or when a text field is focused / always on, configurable).
  - **Tap** to start/stop dictation, or **press & hold** to talk and release to insert.
  - **Draggable** anywhere on screen with persisted position.
  - Live **audio waveform**, elapsed timer, inline mode/script switcher, **Undo**, and **Retry** HUD controls.
- **Universal Text Insertion (`AccessibilityService`)**:
  - Inserts dictated text directly at the cursor without overwriting placeholder hint text (`Message`, `Compose email`, etc.).
  - Handles standard `EditText` (`ACTION_SET_TEXT`) and rich editors / WebViews (`ACTION_PASTE` fallback with clipboard restoration).
  - **Password Field Shield**: Detects Android and web password/PIN inputs (`isPassword`, `TYPE_TEXT_VARIATION_PASSWORD`, `WEB_PASSWORD`, `NUMBER_VARIATION_PASSWORD`) and never types into them.
  - **Automatic Clipboard Fallback**: If an app blocks direct insertion or Accessibility is turned off, copies the text to clipboard and notifies you immediately.
- **Whisper Cloud Speech-to-Text (Groq or OpenAI)**:
  - Auto-detects spoken language across **English, Hindi, Hinglish (code-switched mixed speech)**, and other languages.
  - Supports **Groq** (`whisper-large-v3-turbo`, `whisper-large-v3`) and **OpenAI** (`whisper-1`, `gpt-4o-mini-transcribe`).
- **AI Cleanup & 5 Modes**:
  - **Raw**: Direct transcript + personal snippets only.
  - **Clean**: Removes `"um"`, `"uh"`, hesitation fillers, fixes punctuation, and applies speaker self-corrections without adding unstated words.
  - **Formal**: Crisp professional phrasing for emails without inventing facts.
  - **Casual**: Warm, natural phrasing for messaging apps.
  - **Translate to English**: Translates spoken Hindi, Hinglish, or other languages into natural English.
  - **Hinglish Script Toggle**: Output mixed/Hindi speech in **Roman** (`Kal 5 baje milte hain`) or **Devanagari** (`कल 5 बजे मिलते हैं`).
- **Productivity & Resilience**:
  - **Personal Dictionary** (custom spellings + phonetic aliases passed to Whisper & cleanup).
  - **Voice Snippets** (spoken trigger shortcuts -> expanded text).
  - **Searchable History** with Copy, Delete, and **Undo Last Insert**.
  - **Network Retry Without Losing Audio**: Saves `.wav` locally before upload, retries transient failures automatically with exponential backoff, and preserves failed recordings in a one-tap Retry queue.
  - **Word Count & WPM Stats**: Tracks today's words, total words, average WPM, and time saved.
- **Security & Privacy**:
  - API keys are entered in Onboarding or Settings and encrypted using **Android Keystore AES-256-GCM** (excluded from backups, never hardcoded in code, APK, or GitHub).
  - Microphone opens **only** when you explicitly tap or hold the bubble.

---

## Install on Android (APK from Releases)

1. Open the **Releases** page of this repository and download **`ShadowFlow-release.apk`** (or `ShadowFlow-debug.apk`).
2. Tap the downloaded APK on your Android phone (Android 8.0 / API 26 or higher) and allow **"Install unknown apps"** for your browser/file manager if prompted.
3. Launch **Shadow Flow** and follow the guided onboarding:
   - **Microphone**: Required only while you tap or hold the bubble to speak.
   - **Display over other apps**: Allows the floating mic bubble to appear above WhatsApp, Gmail, Chrome, etc.
   - **Accessibility Service**: Allows keyboard detection, password protection, and inserting text into active fields.
     - **Important for Android 13, 14 & 15+ sideloaded APKs**: If *"Shadow Flow Text Inserter"* is grayed out in Accessibility Settings with *"Restricted setting"*:
       1. Open Android **Settings → Apps → Shadow Flow** (or tap **Open App Info** inside Shadow Flow onboarding).
       2. Tap the **⋮ (three dots)** in the top-right corner.
       3. Tap **"Allow restricted settings"** and confirm with fingerprint/PIN.
       4. Return to **Settings → Accessibility → Shadow Flow Text Inserter** and toggle it **On**.
4. Enter your **Groq** (`gsk_...`) or **OpenAI** (`sk-...`) API key in Onboarding or **Settings**, then tap **Test Key** to verify and encrypt it.
5. Open **WhatsApp**, **Gmail**, or **Chrome**, tap a text field to bring up the keyboard, and tap or hold the floating Shadow Flow bubble to dictate!

---

## Build Locally

Requirements: JDK 17+, Android SDK (API 35).

```bash
./gradlew testDebugUnitTest
./gradlew lintDebug
./gradlew assembleDebug
```

The built APK will be at `app/build/outputs/apk/debug/app-debug.apk`.
