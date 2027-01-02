# Shadow Flow

**Shadow Flow** is a native Kotlin Android app for AI voice dictation that works inside any app (WhatsApp, Gmail, Chrome, Slack, Notes, etc.), with a floating mic bubble, cloud Whisper speech-to-text, AI cleanup, Hinglish Roman/Devanagari switching, personal dictionary, voice snippets, and encrypted on-device API key storage.

## Direct APK Download (`v1.3.0` — Hands-Free, `"Hey Shadow"`, Bubble & API Fixes)

| Edition | Purpose | Direct Download |
| --- | --- | --- |
| **`ShadowFlow-direct-release.apk`** | **Recommended** (Voice Keyboard IME, **NO** `BIND_ACCESSIBILITY_SERVICE`, Play Protect fraud-block safe) | [Download v1.3.0 APK](https://github.com/iamobitouchiha9108-crypto/shadow-flow/releases/download/v1.3.0/ShadowFlow-direct-release.apk) |
| **`ShadowFlow-accessibility-release.apk`** | Optional (Accessibility Service edition — auto-types & opens keyboard across WhatsApp/Gboard/any app) | [Download v1.3.0 APK](https://github.com/iamobitouchiha9108-crypto/shadow-flow/releases/download/v1.3.0/ShadowFlow-accessibility-release.apk) |

*(Upgrading from `v1.1.x` / `v1.2.0`? Those earlier CI builds used ephemeral signing keys, so uninstall the older build once before installing `v1.3.0`; `v1.3.0+` uses a persistent release key so future updates install in-place.)*

---

## Install on Android (Fix for Google Play Protect Block in India)

If you saw **"App blocked to protect your device — This app can request access to sensitive data. This can increase the risk of identity theft or financial fraud."**, that is **Google Play Protect's Enhanced Fraud Protection** (enabled in India). It automatically hard-blocks *any* sideloaded APK downloaded from a browser that declares `BIND_ACCESSIBILITY_SERVICE`.

Shadow Flow now ships **two editions** under **Releases (`v1.1.0+`)**:

### Option 1 (Recommended — Installs directly, NO Play Protect fraud block)
Download **`ShadowFlow-direct-release.apk`** from [Releases](https://github.com/iamobitouchiha9108-crypto/shadow-flow/releases):
- Removes `BIND_ACCESSIBILITY_SERVICE` completely (verified automatically in CI via `aapt2`).
- Uses Android's official **Voice Keyboard (`InputMethodService`)** — **`Shadow Flow Voice`** — to insert English, Hindi, and Hinglish text directly at the cursor in WhatsApp, Gmail, Chrome, and any app (plus the floating bubble!).
- **Setup:**
  1. Download and install **`ShadowFlow-direct-release.apk`**. *(If Play Protect shows a generic "Unknown developer" warning with "More details", tap **More details → Install anyway**.)*
  2. Open **Shadow Flow**, grant **Microphone** & **Overlay**, then tap **Enable Voice Keyboard** and turn on **Shadow Flow Voice**.
  3. Enter your **Groq** (`gsk_...`) or **OpenAI** (`sk-...`) API key in Onboarding or **Settings → Test Key**.
  4. In WhatsApp / Gmail / Chrome, tap any text field, tap the **🌐 Keyboard** icon to pick **Shadow Flow Voice** (or use the floating bubble), and tap/hold the mic to dictate! Tap **Keyboard** inside the voice bar anytime to jump back to Gboard / Samsung Keyboard.

### Option 2 (Optional — Accessibility Edition, keeps Gboard/Samsung active)
Download **`ShadowFlow-accessibility-release.apk`** only if you want background text insertion without switching keyboards:
- **Via PC (ADB — bypasses browser Play Protect block cleanly):**
  ```bash
  adb install ShadowFlow-accessibility-release.apk
  ```
- **Or on phone (Samsung / Android 13–15+):**
  1. Temporarily turn off **Play Store → Profile → Play Protect → ⚙ → Scan apps with Play Protect** *(and on Samsung One UI 6+, **Settings → Security and privacy → Auto Blocker**)*.
  2. Install `ShadowFlow-accessibility-release.apk`.
  3. Turn **Play Protect** (and Auto Blocker) back **ON**.
  4. If Accessibility toggle says *Restricted setting*, go to **Settings → Apps → Shadow Flow → ⋮ → Allow restricted settings**, then enable **Shadow Flow Text Inserter**.

---

## Features

- **Whisper Cloud STT (Groq / OpenAI):** Auto-detects English, Hindi, Hinglish (code-switched mixed speech), and other languages.
- **5 AI Modes:** Raw, Clean, Formal, Casual, Translate to English — faithfulness-constrained so it never invents words you didn't say.
- **Hinglish Script Toggle:** Roman (`Kal 5 baje milte hain`) or Devanagari (`कल 5 बजे मिलते हैं`).
- **Floating Mic Bubble:** Tap to start/stop, press & hold to talk, draggable, live waveform, mode/script chip, Undo, Retry.
- **Password Field Shield:** Never dictates or inserts into password / PIN fields.
- **Clipboard Fallback:** If direct insertion isn't available, copies text to clipboard and notifies you.
- **Productivity & Resilience:** Personal dictionary, voice snippets, searchable history, Undo last insert, automatic retry without losing saved audio, word count/WPM stats.
- **Privacy & Security:** API keys are encrypted on-device with **Android Keystore AES-256-GCM** (excluded from backups, never in code/APK/GitHub). Mic records only when you activate it.

---

## Build Locally

```bash
./gradlew testDirectDebugUnitTest testAccessibilityDebugUnitTest
./gradlew lintDirectDebug lintAccessibilityDebug
./gradlew assembleDirectDebug assembleAccessibilityDebug
```
