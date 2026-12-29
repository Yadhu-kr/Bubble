# Bubble — Product Truth

## What It Is
Bubble is a lightweight Android utility that automatically translates between **English** and **Manglish** (Malayalam written phonetically in Latin script) directly inside messaging apps — without replacing the user's keyboard.

## Core Principles
- **Automatic direction only:** Users never choose English→Manglish, Manglish→English, or Auto. Direction is always detected automatically from the message text.
- **Strict Latin-script output:** Outputs never contain Malayalam Unicode characters (`\u0D00-\u0D7F`).
- **Chat-only presence:** The floating bubble appears only inside active individual or group chat conversations. It stays hidden on WhatsApp's home/chats list, Instagram Reels/feed/stories, and non-chat apps.
- **In-place speed:** Tapping the bubble while typing replaces the message directly inside the chat input. When the input is empty (or long-pressed), it opens a compact overlay to translate text or read visible chat messages.
- **Local-first privacy:** Frequent phrases resolve offline in milliseconds; Gemini or Groq AI handles nuanced sentences only when the user configures their own API key (stored locally in DataStore).

## App Structure (Proper Multi-Page Architecture)
1. **Home** — Service status, live dot-matrix emblem, readiness summary, and primary start/stop control.
2. **Translate** — Automatic workbench for quick test/paste translation, recent history, and link to the searchable **Phrasebook** sub-screen.
3. **Apps** — Per-app chat scope toggles (WhatsApp, Instagram DMs, Telegram, Messenger, Signal, Messages) and chat-only mode.
4. **Settings** — Organized preferences with focused sub-screens:
   - **Bubble Layout** (dock edge, vertical/horizontal position, handle size, opacity, edge snap, live preview)
   - **AI Engine** (Gemini / Groq / Offline provider, API key input & verification)
   - **Diagnostics** (live accessibility event telemetry & log export)
