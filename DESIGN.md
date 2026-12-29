# Bubble — Espresso Matrix Design System

Inspired directly by precision dot-matrix instrument displays: open negative space, a subtle warm-espresso coordinate grid, open corner reticles, dotted-leader rows, and segmented block meters — with **zero nested boxy cards** and **zero decorative bracket/ASCII gibberish**.

## Color Palettes

### Espresso Matrix (Default Dark)
| Token | Hex | Role |
|---|---|---|
| `bg` | `#140E0E` | Primary warm espresso-black canvas |
| `gridLine` | `#211818` | Faint 24 dp background hairline grid |
| `surface` | `#1C1515` | Subtle elevated layer (bottom bar, inputs) |
| `surfaceAlt` | `#261D1C` | Active highlight / secondary fill |
| `border` | `#362A29` | Hairline rules and dividers |
| `borderStrong` | `#524341` | Open corner reticles and control edges |
| `ink` | `#E6DDD3` | Primary bone-parchment text & bright matrix dots |
| `inkMuted` | `#8C7E77` | Secondary captions & dotted leaders |
| `inkSubtle` | `#4F4440` | Inactive dots & unfilled meter cells |
| `accent` | `#E6DDD3` | Primary action fill & active indicator |
| `onAccent` | `#140E0E` | Text on filled primary buttons |
| `ok` | `#8AC492` | Active / granted / live status |
| `warn` | `#D9A760` | Pending / re-enable status |
| `err` | `#D96B5E` | Offline / error / destructive status |

### Parchment Matrix (Optional Light)
| Token | Hex | Role |
|---|---|---|
| `bg` | `#F2EDE6` | Warm paper canvas |
| `gridLine` | `#E4DDD3` | Faint hairline grid |
| `surface` | `#E8E1D7` | Bottom bar & inputs |
| `surfaceAlt` | `#DDD4C7` | Secondary fill |
| `border` | `#C4B9AC` | Hairline rules |
| `borderStrong` | `#8A7F74` | Corner reticles & outlines |
| `ink` | `#1A1414` | Primary espresso ink |
| `inkMuted` | `#6B605A` | Secondary text & leaders |
| `inkSubtle` | `#B5ABA0` | Unfilled cells & dim dots |
| `accent` | `#1A1414` | Primary action fill |
| `onAccent` | `#F2EDE6` | Text on primary button |
| `ok` | `#2E7D44` | Active / granted status |
| `warn` | `#A16614` | Pending status |
| `err` | `#B8392E` | Error / offline status |

## Typography
- Single crisp `FontFamily.Monospace` family throughout with tabular numerals (`fontFeatureSettings = "tnum"`).
- All sizes in `sp` so system font scaling works cleanly.
- Hierarchy:
  - Screen title: `18.sp` bold, `-0.3.sp` tracking
  - Section label: `11.sp` bold, `1.2.sp` tracking, `inkMuted`
  - Dotted-leader row label & value: `13.sp` medium/bold
  - Body / translation text: `13.5.sp` normal, `20.sp` line height
  - Metadata / subtitle: `11.sp` normal, `inkMuted`

## Signature Components (Unboxed)
1. **Hairline Coordinate Grid (`matrixGridBackground`)**: Drawn directly on canvas behind the scaffold at 24 dp spacing.
2. **Open Corner Reticles (`ReticleViewport`)**: Four subtle L-shaped corner brackets (`14 dp`) framing only the hero emblem or translation canvas — never closed heavy card outlines.
3. **Dot-Matrix Emblem (`DotMatrixBubbleCanvas`)**: Procedural 15×15 circular dot-matrix swirling Bubble graphic on Compose `Canvas`.
4. **Dotted-Leader Rows (`DottedLeaderRow` / `DottedLeaderToggleRow`)**: Full-width `>= 48 dp` unboxed rows connecting left labels and right values with crisp canvas-drawn dot leaders that adapt to any font scale without wrapping.
5. **Segmented Meter Bars (`SegmentedMeterBar` / `SegmentedSliderControl`)**: Vertical pill-free rectangular cells representing readiness, app count, and draggable slider controls.

## Strict Exclusions
- No boxy nested cards or `+-[` / `//` / `[M]` / `1:HOME` decorative gibberish.
- No fake phone wireframe / placement demo in Settings.
- No `AUTO` / `EN->MG` / `MG->EN` direction toggles anywhere in the app or overlay.
- Minimum touch target `48×48 dp` across all interactive controls.
- Full edge-to-edge inset handling (`statusBarsPadding`, `navigationBarsPadding`, `imePadding`).
