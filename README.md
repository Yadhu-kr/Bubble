# Bubble

A lightweight Android overlay utility that translates between **English** and **Manglish** (Malayalam written phonetically in Latin script) directly inside messaging apps — without replacing your keyboard.

## Overview

Bubble lives as a subtle edge-docked floating handle inside active chat conversations. It automatically detects the language direction, keeps all output strictly in **Latin script** (never outputting Malayalam Unicode characters), and blends offline phrase matching with optional **Gemini** or **Groq** AI translation using your own API keys.

## Key Features

- **One-tap in-place auto-edit** — Tap the bubble while typing to convert your draft directly inside the chat input field, with a 5-second **Undo** pill and a live **Smart Typing Pill** preview.
- **Conversation reader & screen overlay** — Tap the bubble with an empty input to open the docked **READ / WRITE** bottom sheet, long-press the handle to overlay translations directly over visible messages, or long-press an individual chat message for an instant translation card.
- **Floating-window, split-screen & landscape aware** — Anchors the handle, pills, badges, and bottom sheet to the active chat window's real screen bounds (including freeform/floating windows and display cutout safe insets).
- **Payment & security safe** — Completely detaches all `WindowManager` overlays whenever hidden, paused, or whenever any UPI, payment, banking, wallet, billing, permission, biometric, or password screen is active (including embedded WhatsApp Pay and NPCI UPI PIN screens).
- **Quick Settings tile** — Toggle or resume Bubble straight from Android's Quick Settings shade, with lock-screen unlock support and a transparent trampoline fallback for Android 12–15 background restrictions.
- **Multi-tier translation engine** — Checks a persistent translation cache and local offline dictionary (plus your custom Phrasebook) first, then falls back to **Gemini** or **Groq** with multi-API-key pool rotation and automatic provider failover.
- **Chat-only presence & per-chat mute** — Supports WhatsApp (and WhatsApp Business), Instagram DMs, Telegram, Messenger, Signal, and Messages while staying hidden on home screens, Reels/feeds, non-chat apps, and muted chats.
- **Privacy & security** — API keys are encrypted locally via Android Keystore (`KeyCipher`), stored in DataStore on-device only, backups are disabled (`allowBackup="false"`), and cleartext HTTP traffic is blocked.

## Download & Install

Pre-built APKs are published automatically via GitHub Actions on every push to `main`:

- **Latest release:** https://github.com/Yadhu-kr/Bubble/releases/tag/latest

### First-time setup
1. Download and install the APK from the release page above.
2. Open **Bubble** and grant **Display over other apps** (Overlay) permission.
3. Enable **Bubble** in **Settings → Accessibility**.
4. *(Optional)* Add your **Gemini** or **Groq** API key(s) under **Settings → AI Engine** for full-sentence translation, and add the **Bubble** tile from **Settings** to your Quick Settings shade.

> **Signing note for CI releases:** Without signing secrets configured, GitHub Actions publishes `Bubble-debug.apk` signed with CI's ephemeral debug key. To publish consistently signed `Bubble.apk` builds that update cleanly in-place without uninstalling, add these 4 repository secrets under **Settings → Secrets and variables → Actions**: `KEYSTORE_BASE64`, `KEYSTORE_PASSWORD`, `KEY_ALIAS`, and `KEY_PASSWORD`.

## App Structure

| Tab | Purpose |
| --- | --- |
| **Home** | Service status, live readiness meter, permission checks, and start/stop control |
| **Translate** | Quick translation workbench, recent history, and searchable **Phrasebook** |
| **Apps** | Per-app chat toggles, muted chats management, and chat-only mode |
| **Settings** | **Bubble Layout** (edge, position, size, opacity), **AI Engine** (Gemini / Groq / Offline + key pools), Quick Settings tile shortcut, and **Diagnostics** |

## Tech Stack

- **Language & UI:** Kotlin, Jetpack Compose (Material 3), Coroutines & Flow
- **Persistence & Security:** DataStore Preferences, Android Keystore (`KeyCipher`), local translation cache
- **Android System APIs:** `AccessibilityService`, `WindowManager` overlays, `ForegroundService` (`specialUse`), `TileService`, `ACTION_PROCESS_TEXT`
- **CI/CD:** GitHub Actions (`.github/workflows/build-apk.yml`) running unit tests, building the APK, and publishing GitHub Releases

## Project Structure

```text
app/src/main/java/com/manglish/app/
├── ai/       # Gemini and Groq conversion providers
├── data/     # DataStore repository, KeyCipher encryption, translation cache
├── domain/   # Models, language detection, API key pool, multi-tier engine
├── engine/   # Local bidirectional dictionary and chat text cleaner
├── system/   # Accessibility service, sensitive-window detector, overlay bubble,
│             # positioning math, Quick Settings tile, clipboard, network, boot receiver
└── ui/       # Jetpack Compose screens, components, and themes
```

## Building & Testing Locally

**Requirements:** JDK 17+, Android SDK (`compileSdk 35`, `minSdk 26`).

```bash
# Run unit tests
./gradlew testDebugUnitTest

# Build debug APK
./gradlew assembleDebug
```

The built APK is written to `app/build/outputs/apk/debug/app-debug.apk`.
