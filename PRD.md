# Product Requirements Document (PRD) — Manglish

## 1. Executive Summary
**Manglish** is a lightweight Android utility designed to empower users to communicate effortlessly across language boundaries by providing instant **Bidirectional Translation between English and Manglish** (Malayalam written in English/Latin letters).

Users simply type in English (to get Manglish) or type in Manglish (to get English), select the text, tap **"Translate Manglish"**, and receive in-place replaced text in the host app (WhatsApp, Instagram, Messages, Notes).

---

## 2. Problem Statement
1. **Communication Gap in Chat Groups:** Non-Malayali speakers or people learning Malayalam struggle to understand Manglish chat in family/friends groups and cannot reply in natural Manglish.
2. **Malayalis Replying to English:** Users wanting to write in conversational Manglish or understand incoming Manglish messages need an instant in-place bridge without switching between translator apps.
3. **Pure Malayalam Script Friction:** Translators producing Malayalam script (`മലയാളം`) are awkward in modern youth chat culture, where people exclusively chat in Latin-character Manglish.
4. **Preservation of Casual Chat Tone:** Standard translators produce rigid, formal English or Malayalam, stripping away emojis, slang, and chat personality.

---

## 3. Core User Flows

### Flow 1: English $\rightarrow$ Manglish
```text
Type: "How are you bro? Are you free today?" 
Select Text -> Tap "Translate Manglish" 
Result: "Sughamaano bro? Innu free aano?" (Replaced in-place)
```

### Flow 2: Manglish $\rightarrow$ English
```text
Type: "Njan naale ravile varam machane 🔥" 
Select Text -> Tap "Translate Manglish" 
Result: "I will come tomorrow morning bro 🔥" (Replaced in-place)
```

---

## 4. Key Functional Requirements

| Feature ID | Feature Name | Description | Priority |
|---|---|---|---|
| **REQ-01** | `ACTION_PROCESS_TEXT` Integration | Register in Android's native text selection toolbar to replace highlighted text in-place. | **P0 (Critical)** |
| **REQ-02** | Bidirectional Auto-Detection | Automatically classify input as English vs Manglish to determine translation direction. | **P0 (Critical)** |
| **REQ-03** | English $\rightarrow$ Manglish Translation | Translate English into natural chat Manglish using Latin alphabet (zero Malayalam Unicode). | **P0 (Critical)** |
| **REQ-04** | Manglish $\rightarrow$ English Translation | Translate phonetic Manglish into fluent, natural English using Latin alphabet. | **P0 (Critical)** |
| **REQ-05** | Tone & Chat Personality Preservation | Preserve emojis, punctuation, repetitions, and slang in both directions. | **P0 (Critical)** |
| **REQ-06** | Local Bidirectional Phrase Engine | Offline lookup for frequent conversational phrases ($< 2\text{ ms}$ latency). | **P0 (Critical)** |
| **REQ-07** | Gemini AI Conversational Fallback | Gemini 2.0 Flash integration for complex/nuanced sentences with $1200\text{ ms}$ timeout and circuit breaker fallback. | **P1 (High)** |
| **REQ-08** | Read-Only Clipboard Fallback | If selection context is read-only, copy output to clipboard with Toast. | **P1 (High)** |
| **REQ-09** | Interactive Sandbox & Settings UI | Compose UI with testing sandbox, sample chips, and BYOK API key configuration. | **P1 (High)** |
