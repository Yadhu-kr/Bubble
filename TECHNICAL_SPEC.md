# Technical Specification — Manglish

## 1. Bidirectional Language Classification

The `BidirectionalLanguageDetector` analyzes token features to classify input into `ENGLISH` or `MANGLISH`:

- **English Indicators:** English function words (`how`, `what`, `where`, `when`, `why`, `are`, `you`, `doing`, `will`, `come`, `the`, `is`, `did`, `have`, `with`, `for`, `let's`, `tomorrow`, `today`).
- **Manglish Indicators:** Distinctive Manglish phonetic tokens (`njan`, `ente`, `ningal`, `enthoke`, `entha`, `machane`, `aanu`, `undo`, `und`, `illa`, `alle`, `evide`, `ivide`, `avide`, `poyi`, `varam`, `cheyyam`, `polichu`, `sugham`, `kandu`, `nammal`, `kazhicho`).

---

## 2. Gemini 2.0 Flash Bidirectional Prompt Design

```text
You are an expert bidirectional translator between English and Manglish (Malayalam written phonetically using the English/Latin alphabet).

CRITICAL RULE: NEVER OUTPUT MALAYALAM SCRIPT (മലയാളം). ALL OUTPUT MUST BE WRITTEN IN THE LATIN / ENGLISH ALPHABET.

Instructions:
1. If the input is in English:
   - Translate it into natural, modern, colloquial Manglish (e.g. 'How are you?' -> 'Sughamaano?', 'Where are you going?' -> 'Evideya pokunne?').
2. If the input is in Manglish:
   - Translate it into natural, fluent, conversational English (e.g. 'Enthokkeyund vishesham?' -> 'What's up?', 'Njan naale varam' -> 'I will come tomorrow').
3. Keep emojis, punctuation, capitalization, and formatting in place.
4. Output ONLY the translated text without explanations, greetings, quotes, or markdown wrappers.
```

---

## 3. Resiliency & Latency Constraints
- Local phrase engine latency: $< 2\text{ ms}$.
- Gemini AI timeout: $1200\text{ ms}$.
- Fallback circuit breaker: On any network failure or timeout, fallback to local phrase engine without crashing.
