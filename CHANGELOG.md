# Changelog

All notable changes to the Manglish project are documented here.

## [v0.7.0-slang-and-abbreviations] - 2026-08-18

### Added
- **Chat Abbreviations & Shortforms Support:**
  - `hru` / `how r u` $\rightarrow$ `sughamaano`
  - `wyd` $\rightarrow$ `entha cheyyunne`
  - `wru` $\rightarrow$ `evideya`
  - `brb` $\rightarrow$ `ippo varam`
  - `gn` $\rightarrow$ `good night`
  - `gm` $\rightarrow$ `good morning`
  - `tc` $\rightarrow$ `nokkikko`
  - `np` $\rightarrow$ `oru kuzhapavum illa`
  - `idk` $\rightarrow$ `enikku ariyilla`
  - `tbh` $\rightarrow$ `sathyam paranjal`
  - `omg` $\rightarrow$ `ente ponno`
  - `wbu` $\rightarrow$ `ninakkenthokkeya`
- **Kerala Colloquial Slang Expressions:**
  - `scene polichu` $\rightarrow$ `It was amazing / awesome`
  - `set aano` / `set aakam` $\rightarrow$ `Is it all set?` / `We will make it happen`
  - `scene illa` $\rightarrow$ `No problem at all`
  - `scene aanu` $\rightarrow$ `It is troublesome / serious`
  - `shokam` $\rightarrow$ `Disappointing / Sad`
  - `kidu` / `kidilan` $\rightarrow$ `Epic / Superb`
  - `thallu` $\rightarrow$ `Showing off / Exaggerating`
  - `thepp` $\rightarrow$ `Betrayal / Ghosting`
  - `poyi pani nokk` $\rightarrow$ `Go mind your business`
  - `kore aayi kanditt` $\rightarrow$ `Long time no see`
  - `neram aayi` $\rightarrow$ `It's getting late`

---

## [v0.6.0-floating-bubble] - 2026-08-18

### Added
- **Grammarly-Style Floating Bubble Service (`FloatingBubbleService.kt`):**
  - Uses Android `WindowManager` with `SYSTEM_ALERT_WINDOW` (`TYPE_APPLICATION_OVERLAY`).
  - Draggable 56dp circular teal logo badge that snaps smoothly to screen edges over WhatsApp, Instagram, Telegram, or any chat app.
  - Expandable floating quick-translation popup card right above keyboard with 1-tap "Copy & Replace in WhatsApp" button.
- **3-Way Direction Override Bar:**
  - Added `[Auto-Detect | EN ➔ MG | MG ➔ EN]` 3-way toggle in both the floating popup overlay and the Main App sandbox.
  - `TranslationDirection` enum (`AUTO`, `FORCE_ENGLISH_TO_MANGLISH`, `FORCE_MANGLISH_TO_ENGLISH`).
