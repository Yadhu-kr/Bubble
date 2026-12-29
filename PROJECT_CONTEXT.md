# Project Context — Manglish

## 1. Project Overview
**Manglish** is a lightweight, privacy-focused Android utility designed for **Bidirectional Translation between English and Manglish** (phonetic Latin-script Malayalam written in English letters).

Instead of outputting Malayalam Unicode script (`മലയാളം`), Manglish operates **strictly in English/Latin letters**:
- **English $\rightarrow$ Manglish:** Translates standard English (`"How are you bro? Where are you going?"`) into natural chat Manglish (`"Sughamaano bro? Evideya pokunne?"`).
- **Manglish $\rightarrow$ English:** Translates phonetic Manglish (`"Njan naale ravile varam machane 🔥"`) into natural English (`"I will come tomorrow morning bro 🔥"`).

It integrates seamlessly into Android's native text selection action toolbar via `ACTION_PROCESS_TEXT` without modifying default keyboards (e.g. Gboard remains untouched).

---

## 2. Core Rules & Constraints
- **Zero Malayalam Unicode Script:** All outputs use standard Latin / English alphabet.
- **Bidirectional Auto-Detection:** Automatically detects whether input is English or Manglish and translates to the other.
- **Preserve Chat Tone & Formatting:** Preserves casualness, slang, emojis, punctuation, and multi-line breaks.
- **Privacy by Design:** Zero message persistence, zero clipboard harvesting, transient memory-only processing.
- **3-Tier Layered Architecture:**
  1. *Local Engine:* Fast, offline deterministic phrase mapping & dictionary.
  2. *Gemini AI Fallback:* Cloud LLM (Gemini 2.0 Flash) invoked for complex, nuanced, or colloquial sentences.
  3. *Circuit Breaker:* Seamless fallback to local engine on network failure or timeout ($1200\text{ ms}$).

---

## 3. Technology Stack
- **Platform:** Android (Compile/Target SDK 35, Min SDK 26)
- **Language:** Kotlin 2.0+
- **UI Framework:** Jetpack Compose & Material 3
- **Local Engine:** Pure Kotlin bidirectional phrase engine
- **AI Model:** Google Gemini 2.0 Flash (via direct client / BYOK)
