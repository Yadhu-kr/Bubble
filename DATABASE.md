# Database & Data Persistence Policy — Manglish

## 1. Zero-Persistence Core Principle

> [!IMPORTANT]
> **Manglish does NOT persist, record, log, or cache user message texts, clipboard contents, or converted outputs to any database, file, SQLite/Room table, or analytics store.**

### 1.1 Scope of Data Handled in Memory Only
- **Input Text:** Loaded transiently into Kotlin memory via `Intent.EXTRA_PROCESS_TEXT` and immediately released once processed.
- **Transliterated Output:** Delivered directly back to Android OS via `Activity.setResult` or single-write to `ClipboardManager` in read-only contexts, then discarded.
- **Zero Logging:** Logs (Logcat / Crashlytics) must sanitize and never include raw user strings.

---

## 2. Local Preferences Storage (DataStore)

The only persistence mechanism utilized by the application is Jetpack DataStore Preferences for user-configurable settings.

### 2.1 Preferences Schema (`user_preferences.pb` / DataStore)

| Key | Type | Default Value | Description |
|---|---|---|---|
| `ai_fallback_enabled` | `Boolean` | `true` | Enables/disables calling Gemini for complex ambiguous sentences. |
| `tone_preference` | `String` (Enum) | `"NATURAL_CONVERSATIONAL"` | Output style preference (`NATURAL_CONVERSATIONAL`, `CASUAL`, `LITERAL`). |
| `preserve_emojis` | `Boolean` | `true` | Controls whether emojis are strictly maintained in-place. |
| `onboarding_completed` | `Boolean` | `false` | Tracks whether the user has viewed the setup guide. |
| `custom_api_key_configured` | `Boolean` | `false` | Flag indicating whether a custom user API key is provided (if enabled). |

---

## 3. Future Extension: Local Custom Dictionary (Optional Post-V1)
If custom user dictionary / phrase shortcuts are added in future phases:
- Storage: Encrypted local SQLite via Room (`EncryptedSharedPreferences` / SQLCipher).
- Purpose: User-defined word overrides (e.g. specific names or custom slang).
- Sync: Local on-device only; zero cloud upload without explicit user action.
