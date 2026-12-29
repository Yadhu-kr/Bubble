# AI Coding-Agent Rules — Manglish

## 1. Master Anti-Hallucination Rule

> [!CAUTION]
> **AI agents must NEVER assume or invent platform behavior, Android APIs, permissions, or capabilities.**
> If an API or platform behavior is uncertain:
> 1. Identify the uncertainty.
> 2. Verify against official Android / Gemini documentation.
> 3. Create a minimal test / spike where necessary.
> 4. Record verified findings in `TECHNICAL_SPEC.md`.
> 5. Only then implement the solution.

---

## 2. Hard Constraints & Forbidden Patterns
1. **NO Custom Keyboards:** Never attempt to implement an `InputMethodService` or replace Gboard.
2. **NO Accessibility Service Hacks:** Never implement `AccessibilityService` to read text on screen.
3. **NO Intrusive Overlays Without User Consent:** Never require `SYSTEM_ALERT_WINDOW` for the core conversion flow.
4. **NO Hardcoded Production Secrets:** Never embed sensitive private API keys directly into APK source code.
5. **NO Silent Data Persistence:** Never log or store raw user input or converted text into SQLite, Room, SharedPreferences, or cloud databases.

---

## 3. Mandatory Development Workflow
For every non-trivial task or feature implementation:

```text
Read Spec (PRD / TECH SPEC)
    ↓
Verify API / Capabilities
    ↓
Write Test / Transliteration Verification
    ↓
Implement Minimal Code
    ↓
Run Unit Tests
    ↓
Update CHANGELOG.md & TASKS.md
```

---

## 4. Code Quality & Conventions
- **Language:** Modern idiomatic Kotlin (clean coroutines, Flow, structured concurrency).
- **Architecture:** Clean Architecture with Uni-directional Data Flow (MVI/MVVM for UI, UseCases for Domain).
- **No Heavy External Dependencies:** Keep third-party dependencies minimal to maintain a small binary size.
- **Unit Testing:** All transliteration mapping rules, normalization routines, and tokenizers must have exhaustive unit tests covering edge cases (slang, emojis, chillu letters, elongations).
