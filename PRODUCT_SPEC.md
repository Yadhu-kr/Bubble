# Product Specification — Manglish

## 1. Feature Specifications

### 1.1 Bidirectional Translation Matrix

| Input Direction | Example Input | Expected Output | Notes |
|---|---|---|---|
| **English $\rightarrow$ Manglish** | `"What are you doing?"` | `"Entha cheyyunne?"` | Natural conversational Manglish. |
| **English $\rightarrow$ Manglish** | `"Are you coming to the party tonight? 🎉"` | `"Innu raathri partykk varunno? 🎉"` | Preserves emojis & chat tone. |
| **English $\rightarrow$ Manglish** | `"Where are you right now?"` | `"Ippol evideya ഉള്ളത് / evideya?"` | Casual Latin-script output. |
| **Manglish $\rightarrow$ English** | `"Enthokkeyund vishesham machane?"` | `"What's up bro?"` | Conversational English. |
| **Manglish $\rightarrow$ English** | `"Njan naale ravile vannolam"` | `"I will come tomorrow morning"` | Accurate tense & intent. |
| **Manglish $\rightarrow$ English** | `"Scene polichu bro 🔥"` | `"It was awesome bro 🔥"` | Preserves slang and emotion. |

> [!CAUTION]
> **Strict Output Rule:** Outputs MUST NEVER contain Malayalam Unicode script (`\u0D00-\u0D7F`). All outputs are formatted in the Latin alphabet.

---

### 1.2 Multi-Tier Engine Flow

```mermaid
flowchart TD
    Start([Input Text Received via ACTION_PROCESS_TEXT]) --> Detector[Detect Direction: English vs Manglish]
    
    Detector --> SimpleCheck{Is exact match in Bidirectional Dictionary?}
    SimpleCheck -- Yes --> LocalEngine[Bidirectional Local Engine]
    SimpleCheck -- No --> AICheck{AI Enabled & Network Online & API Key?}
    
    AICheck -- Yes --> GeminiAI[Gemini 2.0 Flash Bidirectional Prompt]
    AICheck -- No --> LocalEngine
    
    GeminiAI --> ValidCheck{Valid AI Response?}
    ValidCheck -- Yes --> ReturnOutput([Deliver Translated Text in-place])
    ValidCheck -- No (Timeout/Error) --> LocalEngine
    LocalEngine --> ReturnOutput
```

---

### 1.3 `ACTION_PROCESS_TEXT` Action Name
- Label in text selection menu: `"Translate Manglish"` / `"Manglish"`
