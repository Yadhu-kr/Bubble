# Design System: Manglish Mobile App

## 1. Visual Theme & Atmosphere
A modern, high-precision Android mobile utility with a balanced, dark-slate glassmorphic aesthetic. The atmosphere is sleek, fast, and tactile — combining rich deep teal accents (#0F766E / #14B8A6) on dark slate surfaces (#0F172A, #1E293B) with crisp typography, high-contrast badges, and micro-interactions.

- **Density:** Daily App Balanced (5/10)
- **Variance:** Offset Asymmetric (5/10)
- **Motion:** Fluid CSS with Spring Physics (6/10)

## 2. Color Palette & Roles
- **Canvas Dark** (#090D16) — Primary app background surface
- **Card Surface** (#111827) — Primary elevated container fill
- **Elevated Border** (rgba(51, 65, 85, 0.6)) — 1px structural borders and dividers
- **Teal Accent** (#14B8A6) — Primary accent for CTAs, active badges, and focus rings
- **Deep Teal** (#0F766E) — Primary button background and brand accents
- **Text High-Contrast** (#F8FAFC) — Primary headers and input text
- **Text Muted** (#94A3B8) — Secondary descriptions, hints, and helper labels
- **Green Success** (#22C55E) — Latency indicators and success pills

## 3. Typography Rules
- **Display / Headers:** Outfit / Cabinet Grotesk — Track-tight, bold, modern, weight-driven hierarchy
- **Body & Inputs:** Geist / Inter — Relaxed line height, high readability
- **Mono:** JetBrains Mono — For latency metrics, tier badges, and code tokens
- **Banned:** Generic serif fonts (Times, Georgia) and unstyled browser defaults

## 4. Component Stylings
- **Buttons:** Flat, tactile pill buttons with active translateY(-1px) push feedback. Deep teal fill (#0F766E) with crisp white text.
- **Cards:** Rounded corners (1.25rem / 20px). Subtle 1px border (#1E293B) with dark surface fill (#111827).
- **Direction Pills:** High-contrast pill badges (e.g. `EN ➔ MANGLISH`) in glowing teal container (#042F2E / #14B8A6).
- **Input Fields:** Generous touch targets, rounded (12px), background (#0B1120), border (#334155), active teal ring.
- **Quick Tap Chips:** Compact rounded pill suggestions (10px padding) for one-tap sample testing.
- **Switches & Toggles:** Sleek iOS/Material 3 style pill toggles with smooth spring transitions.

## 5. Layout Principles
- Mobile-first Android native viewport (390px - 412px standard).
- Clean vertical spacing rhythm (16px / 24px gaps).
- Clear hierarchy:
  1. Top App Header & Logo
  2. In-App Tutorial / Tip Card
  3. Interactive Translation Sandbox (Input, Dynamic Badge, Output, Latency, Quick Chips)
  4. Preferences & AI Settings Section

## 6. Motion & Interaction
- Spring physics on interactive chips and buttons (`stiffness: 120, damping: 18`).
- Smooth opacity and translateY transition when text translation renders.

## 7. Anti-Patterns (Banned)
- No pure black (#000000) backgrounds
- No neon purple glows
- No fake fabricated statistical charts (no invented SLA/uptime claims)
- No unstyled standard input boxes
- No broken image links
