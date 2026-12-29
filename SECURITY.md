# Security & Privacy Specification — Manglish

## 1. Threat Model & Privacy Principles

| Threat | Impact | Mitigation Strategy |
|---|---|---|
| **API Credential Exposure** | Malicious extraction of AI API keys from decompiled APK. | API keys must never be hardcoded into APK. Use secure backend proxy or restricted user-supplied keys with per-device rate limiting. |
| **Keystroke / Message Sniffing** | Compromise of private user communication. | No custom keyboard, no background Accessibility Service reading screens. Operates only on explicitly highlighted text via `ACTION_PROCESS_TEXT`. |
| **Clipboard Snooping** | Unintended leaking of sensitive clipboard data. | No background `OnPrimaryClipChangedListener`. Clipboard is written to only when host view is read-only. Never read silently. |
| **Network Eavesdropping** | Interception of in-flight conversion payloads. | TLS 1.3 enforced for all outbound AI API traffic with certificate pinning. Minimum payload transmission (text-only). |
| **Telemetry / Log Leaks** | User messages written to device logs or Crashlytics. | Strict prohibition of logging raw text strings in debug or release builds. |

---

## 2. Android Permission Matrix

Manglish adheres strictly to the **Principle of Least Privilege**.

| Permission | Status in V1 | Rationale |
|---|---|---|
| `android.permission.INTERNET` | **Required** (Conditional on AI Fallback) | Required solely for making TLS requests to Gemini API / backend proxy. Not needed for offline-only mode. |
| `android.permission.ACCESS_NETWORK_STATE` | **Required** | Check active connectivity before initiating AI fallback to fail fast to local engine. |
| `android.permission.SYSTEM_ALERT_WINDOW` | **NOT Used in V1** | Overlays/floating bubbles are deferred to post-V1 to avoid intrusive overlay permissions. |
| `android.permission.BIND_ACCESSIBILITY_SERVICE` | **EXPLICITLY FORBIDDEN** | Prohibited in accordance with Part 28 of Master Plan. |
| `android.permission.READ_CLIPBOARD` | **NOT Requested** | Manglish only writes to clipboard in explicit read-only selection fallback scenarios. |

---

## 3. Safe Clipboard Lifecycle
```kotlin
// Only called when EXTRA_PROCESS_TEXT_READONLY == true
fun safeCopyToClipboard(context: Context, text: String) {
    val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
    val clip = ClipData.newPlainText("Manglish Converted Text", text)
    // Mark as sensitive on Android 13+ to prevent preview overlay leaks if desired
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        val extras = PersistableBundle().apply {
            putBoolean(ClipDescription.EXTRA_IS_SENSITIVE, false)
        }
        clip.description.extras = extras
    }
    clipboard.setPrimaryClip(clip)
}
```
