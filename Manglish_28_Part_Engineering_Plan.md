# Manglish — Master Engineering Plan

> **Purpose:** Master implementation plan for the Manglish Android project.
>
> **Status:** Planning only. Do not begin implementation until the relevant planning and documentation steps are complete.
>
> **Primary rule:** This document defines the agreed engineering direction. AI coding agents must follow it, verify uncertain capabilities against official documentation, and must not invent APIs, permissions, platform behavior, or capabilities.

---

## 1. Product Definition

Manglish is an Android utility focused on converting Manglish-style Malayalam input into Malayalam while preserving the user's intended meaning and conversational personality.

The product should work with the user's existing keyboard and messaging apps rather than replacing the keyboard.

The initial product should prioritize:
- Fast conversion
- Minimal interaction
- Privacy
- Reliable Malayalam output
- Preservation of conversational style
- Compatibility with existing Android keyboards and apps

---

## 2. Ideal User Experience

The user should be able to type naturally using Manglish, select the text, invoke Manglish, and receive Malayalam text with minimal interruption.

The interaction should feel like a small utility layered around the user's existing workflow, not like a replacement keyboard or a separate writing application.

Target flow:

`Type Manglish → Select text → Invoke Manglish → Convert → Replace/paste result`

The experience should minimize taps, context switching, loading time, and unnecessary UI.

---

## 3. Interaction Hierarchy

The interaction model should have a clear priority order.

### Primary interaction

**Selected-text action**

The user selects text and invokes Manglish conversion through the most appropriate Android-supported mechanism.

### Secondary interaction

**Floating bubble**

A floating bubble may provide faster access where technically and safely appropriate.

The bubble is secondary and must not become an intrusive overlay.

### Explicitly excluded from the initial design

A custom keyboard is not the solution.

Gboard and the user's existing keyboard should remain untouched.

---

## 4. AI Architecture

The conversion system should use a layered architecture rather than depending entirely on a cloud model.

Conceptually:

`User text → Local processing → Local conversion capability → Gemini fallback when required → Result`

The architecture should support:
- Local-first processing
- Cloud fallback
- Clear failure handling
- Minimal data transmission
- No unnecessary persistence

The AI layer must be replaceable so that the product does not become permanently coupled to one provider.

---

## 5. Three Conversion Modes

The system should distinguish between different conversion needs rather than treating every input identically.

### Mode 1 — Direct/simple conversion

For predictable Manglish patterns where local processing can produce a reliable result.

### Mode 2 — Context-aware conversion

For ambiguous Manglish where surrounding words/context are required.

### Mode 3 — AI-assisted conversion

For difficult, ambiguous, mixed, or conversational text where an LLM can improve the result.

The exact routing logic should be determined during implementation and validated experimentally.

---

## 6. Manglish Is Messy

Manglish cannot be treated as a strict one-to-one transliteration system.

Real users may:
- Spell Malayalam words inconsistently
- Mix English and Malayalam
- Use abbreviations
- Repeat letters for emphasis
- Use slang
- Omit vowels
- Type phonetically
- Use punctuation and emojis
- Write differently depending on context

Therefore, the conversion engine must be tolerant rather than expecting perfectly standardized input.

---

## 7. Local Engine

A local conversion layer should handle cases that do not require an external AI model.

Potential responsibilities:
- Normalization
- Common pattern handling
- Frequently used mappings
- Fast deterministic transformations
- Basic language detection
- Input classification

The local engine should remain lightweight and should not attempt to reproduce a full LLM.

Its purpose is speed, privacy, and reducing unnecessary API calls.

---

## 8. Gemini Strategy

Gemini should be treated as an AI fallback rather than the only conversion mechanism.

The initial strategy should prioritize available free-tier usage where appropriate while keeping the architecture provider-independent.

The system must account for:
- API limits
- failures
- latency
- malformed responses
- unavailable network
- quota exhaustion
- model changes

No implementation should assume an API capability without verifying current official documentation.

---

## 9. API Security

API credentials must never be embedded directly in the Android application in a way that exposes a production secret.

The architecture must distinguish between:
- Public/client-side configuration
- Sensitive server-side credentials
- Temporary or restricted credentials

Any backend/API gateway must enforce least privilege and appropriate rate limiting.

The exact Gemini integration must be based on officially supported mechanisms.

---

## 10. Backend Decision

A backend should only exist where it provides a real security or architectural benefit.

If a backend is required for protecting AI credentials, rate limiting, request validation, or provider abstraction, it should be deliberately designed rather than added unnecessarily.

The backend must not become a place where user messages are permanently stored.

The final backend architecture should be decided during the corresponding engineering phase after verifying the actual requirements.

---

## 11. Privacy Architecture

Privacy is a core architectural requirement.

Default principles:

- Do not permanently store converted text.
- Do not permanently store user messages.
- Do not maintain unnecessary conversation history.
- Do not collect unnecessary personal data.
- Transmit only the minimum text required for conversion.
- Delete temporary server-side data as soon as practical.
- Use least-privileged Android APIs.

Privacy requirements must be reflected in implementation, logging, analytics, backend design, and debugging.

---

## 12. Clipboard Handling

Clipboard access must be treated as sensitive.

The application should not continuously monitor or persist clipboard contents.

Clipboard interaction should occur only when required by an explicitly defined user action and within Android's supported behavior.

No clipboard history should be created by Manglish.

Any temporary clipboard use must have a clearly defined lifecycle.

---

## 13. Direction Detection

The system must determine the direction and nature of the selected text before attempting conversion.

Examples include:
- Manglish → Malayalam
- Malayalam → Manglish, if later supported
- Already Malayalam
- English
- Mixed-language text
- Unsupported/ambiguous text

The first version should avoid blindly converting text that does not need conversion.

---

## 14. Preserve Chat Personality

Conversion must preserve more than literal meaning.

The system should attempt to preserve:
- Casualness
- Formality
- Slang
- Repetition
- Emphasis
- Emojis
- Punctuation
- Intent
- Message length/style

Example principle:

A casual Manglish message should not become an unnecessarily formal Malayalam sentence.

The conversion prompt/specification must explicitly encode this requirement.

---

## 15. User-Controlled Style

Where appropriate, users should eventually be able to influence output style.

Possible dimensions include:
- Casual
- Formal
- Short
- Natural
- Chat-style

However, style controls should not complicate the initial experience.

V1 should prioritize natural default behavior before exposing extensive customization.

---

## 16. UI Architecture

The UI should be lightweight and focused on utility.

The application may contain:
- Main settings/configuration screen
- Conversion preferences
- Permissions/status information
- Help/onboarding
- Optional test/conversion screen

The main conversion workflow should happen in the user's existing application rather than forcing the user into Manglish's own UI.

Recommended Android stack:

- Kotlin
- Jetpack Compose
- Modern Android APIs
- Minimal permissions

---

## 17. Bubble Design

If a floating bubble is implemented, it should be:
- Small
- Non-intrusive
- Easy to dismiss
- Context-aware
- Fast
- Clearly associated with Manglish

It must not obstruct typing or cover important UI elements.

The bubble should never become the only interaction method.

---

## 18. Avoid Overlay Abuse

The application should not use overlays merely because they are convenient to implement.

Overlay-related behavior must be justified by a real user need and verified against Android's current platform restrictions.

Do not assume that an overlay, accessibility service, or background behavior is permitted simply because similar applications appear to use it.

Every permission must have a documented reason.

---

## 19. WhatsApp / Instagram Strategy

The application should be designed to work across common messaging/social applications without building separate implementations for every individual app.

WhatsApp and Instagram are important compatibility targets, but the architecture should depend on supported Android interaction mechanisms rather than app-specific hacks.

Do not assume that an app exposes a particular API or allows arbitrary text replacement.

Compatibility must be tested against real applications.

---

## 20. Development Phases

Development should happen sequentially.

A phase should be completed and verified before dependent work begins.

Broad phase order:

1. Product and requirements definition
2. Technical feasibility validation
3. Android interaction prototype
4. Local conversion engine
5. AI integration
6. Backend/security layer if required
7. Core UI/settings
8. Selected-text workflow
9. Optional floating bubble
10. Cross-app testing
11. Privacy/security review
12. Performance/reliability work
13. V1 stabilization

The exact task breakdown belongs in `TASKS.md`.

---

## 21. Project Architecture

The project should use a maintainable separation of concerns.

A likely high-level structure:

```text
Android App
├── UI
├── Domain / Conversion Logic
├── Local Engine
├── AI / Provider Layer
├── Android Interaction Layer
├── Settings / Preferences
└── Security / Privacy Controls

Optional Backend
├── API Gateway
├── Request Validation
├── AI Provider Integration
├── Rate Limiting
└── No Persistent User Message Storage
```

The exact package/module structure must be finalized in `ARCHITECTURE.md` before implementation.

---

## 22. Most Important Anti-Hallucination Rule

AI agents must never fill gaps with assumptions.

If something is uncertain:
1. Identify the uncertainty.
2. Check the official documentation/source.
3. Test the behavior where necessary.
4. Record the verified result.
5. Only then implement it.

Never invent:
- Android APIs
- Permissions
- Manifest capabilities
- Accessibility behavior
- Clipboard behavior
- App integration capabilities
- Gemini API behavior
- SDK methods
- Platform restrictions

If official documentation contradicts an earlier plan, the verified platform behavior wins.

---

## 23. AI Coding-Agent Rule

Antigravity and other coding agents must operate from the project documentation.

Before making substantial changes, the agent should read the relevant:
- `PRD.md`
- `PRODUCT_SPEC.md`
- `TECHNICAL_SPEC.md`
- `ARCHITECTURE.md`
- `API_SPEC.md`
- `DATABASE.md`
- `SECURITY.md`
- `AI_RULES.md`
- `TASKS.md`

The agent must:
- Understand the current task before editing.
- Avoid unrelated changes.
- Follow existing architecture.
- Verify uncertain capabilities.
- Test changes.
- Report what changed.
- Update the appropriate documentation when implementation reality changes.

---

## 24. What NOT to Build Initially

V1 should remain deliberately small.

Do not initially build:
- A custom keyboard
- A full messaging application
- Unnecessary social features
- Complex user accounts
- Persistent message history
- A large analytics system
- Excessive customization
- App-specific hacks
- Unnecessary accessibility functionality
- Features that exist only because they are technically interesting

The purpose of V1 is to prove the core conversion workflow.

---

## 25. V1 Definition of “Done”

V1 is complete when the core workflow is reliable:

`Manglish text → select → invoke Manglish → convert → usable Malayalam result`

And when:
- The existing keyboard remains usable.
- The conversion is sufficiently natural.
- Basic conversational personality is preserved.
- Privacy requirements are respected.
- API credentials are appropriately protected.
- Failures are handled gracefully.
- Core functionality works across the intended Android environment.
- No critical platform assumptions remain unverified.

“Done” means the workflow is usable and reliable, not that every planned feature exists.

---

## 26. Development Philosophy

The project should follow:

**Plan → Verify → Build → Test → Document → Continue**

Prefer:
- Small changes
- Measurable progress
- Real-device testing
- Official documentation
- Simple architecture
- Least privilege
- Privacy by design

Avoid:
- Premature complexity
- Large speculative implementations
- Blind AI-generated code
- Building features before proving feasibility
- Changing architecture without documenting the reason

---

## 27. Documents Before Coding

Before substantial implementation begins, create and review the project documentation.

### Product Truth

- `PRD.md`
- `PRODUCT_SPEC.md`

### Engineering Truth

- `TECHNICAL_SPEC.md`
- `ARCHITECTURE.md`
- `API_SPEC.md`
- `DATABASE.md`
- `SECURITY.md`

### AI Operating Rules

- `AI_RULES.md`
- `TASKS.md`
- `CHANGELOG.md`

These documents form the project's working source of truth.

`PROJECT_CONTEXT.md` may be used as a stable context layer for AI agents, containing project overview, repository structure, terminology, conventions, and current architectural context without duplicating the actual specifications.

---

## 28. Selected-Text Action Primary, Floating Bubble Secondary

The final interaction priority is:

### Primary

**Selected-text action**

This should be the main conversion mechanism because it minimizes persistent UI intrusion and works with the user's existing keyboard/workflow.

### Secondary

**Floating bubble**

The bubble may be added as an optional convenience mechanism after the selected-text workflow is proven.

### Explicit constraint

Do not start by building a custom keyboard.

Gboard remains untouched.

Do not introduce an Accessibility Service unless official platform documentation and a tested prototype prove that it is genuinely necessary for the required workflow.

---

# Master Engineering Rule

The project must never move from an assumption directly to implementation.

The required chain is:

```text
Requirement
    ↓
Specification
    ↓
Technical design
    ↓
Platform/API verification
    ↓
Implementation
    ↓
Testing
    ↓
Documentation update
```

When an AI agent encounters uncertainty, **verification is mandatory; hallucination is not an acceptable substitute.**
