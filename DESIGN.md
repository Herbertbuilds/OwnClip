# Design Plan: OwnClip

## Brief

**Who it is for:** one creator (the phone's owner) keeping personal copies of
videos they published on YouTube, TikTok, and Instagram.
**Primary job:** share a link into OwnClip, pick a quality, and get an MP4 in
`Movies/OwnClip` with as little ceremony as possible.
**Constraints:** Android 10+, Jetpack Compose + Material 3, phone-first portrait,
light and dark themes, no ads, no accounts, no remote images. Embedded
Bricolage Grotesque and Instrument Sans (OFL) so type is consistent offline.
**What "good" looks like:** the screen reads like a well-kept personal archive —
calm paper, confident ink, one working colour — not a downloader-blog or a
generic card dashboard. Progress, failure, and saved states are legible at a
glance. Every action is reachable with a thumb.

## References used

- **Material 3 in Compose** — developer.android.com/develop/ui/compose/designsystems/material3
  - Color roles: `primary` for high-emphasis actions, containers for selected
    and tinted states, `on-*` roles for contrast; custom colours only where M3
    roles do not cover a state (warning).
  - Type scale (display / headline / title / body / label) and the advice to
    reduce it to the styles the product actually needs.
  - Shape scale from small to extra-large, used to encode hierarchy; tonal
    elevation and hairlines preferred over heavy drop shadows.
  - Explicit contrast pairing warning: never put a container's text colour on a
    different container's background.
- **Material 3 Expressive** — m3.material.io/blog/building-with-m3-expressive
  - Expressive hierarchy through heavier display weights, a wider shape range,
    and spring-based motion used where it explains a change (sheet opening,
    progress advancing), not as ambient decoration.
- **ScreensDesign / Scrnshts.club** — scrnshts.club (sharing/export and
  settings teardown indexes; article bodies are JS-rendered, so used the index
  and gallery structure)
  - Sharing flows keep one file/card in focus and put the primary export
    action at the bottom of the sheet, within thumb reach.
  - Settings teardowns pair each preference with its current value on the same
    row; status (version, location) is visible without opening a picker.
- **Minimal Gallery** — minimal.gallery
  - Type-led hierarchy, one idea per screen, generous line spacing, one accent
    carrying all emphasis. Avoids decorative illustration where a clear
    headline and one action are stronger.

## Palette

OwnClip uses a **cool paper + ink + cobalt** base with an **amber warning**
reserve. It deliberately avoids cream-and-terracotta, near-black-and-acid-green,
and gradient washes.

### Light

| Token | Hex | Role |
|---|---|---|
| paper | `#F3F1E9` | Window background (slightly warm, green-grey, not cream) |
| surface | `#FBFAF5` | Sheets, active card, top bar |
| surfaceAlt | `#E8E5D9` | Source tags, selected helper fills, skeleton blocks |
| ink | `#1C1F1A` | Primary text and icons |
| inkMuted | `#5A5F55` | Secondary text, metadata, helper copy |
| outline | `#CFCBBD` | Hairline borders and dividers |
| primary | `#2447D8` | Cobalt: primary button, progress fill, selection |
| onPrimary | `#FFFFFF` | Text/icons on cobalt |
| primaryContainer | `#DCE2FF` | Selected/soft cobalt surfaces |
| onPrimaryContainer | `#0A1A5C` | Text on soft cobalt |
| secondary | `#555B50` | Low-emphasis filled controls |
| secondaryContainer | `#E2E1D4` | Neutral tinted containers |
| tertiary | `#1F6848` | Success text/icons ("Saved") |
| tertiaryContainer | `#D2EFDF` | Success tint |
| error | `#B3261E` | Failure text/icons |
| errorContainer | `#F9DEDC` | Failure tint |
| warningContainer | `#FBE7BE` | Needs-attention slip background |
| onWarningContainer | `#3A2A05` | Text on warning slip |
| warningMark | `#E09A1B` | Amber spine / accent mark (decorative) |

### Dark

| Token | Hex | Role |
|---|---|---|
| paper | `#121511` | Window background (green-tinged near-black) |
| surface | `#1B201A` | Sheets, active card, top bar |
| surfaceAlt | `#252C23` | Source tags, selected helper fills |
| ink | `#EFEEE4` | Primary text and icons |
| inkMuted | `#B3B8AC` | Secondary text, metadata |
| outline | `#3A4336` | Hairline borders and dividers |
| primary | `#AAB9FF` | Light cobalt |
| onPrimary | `#0D1C62` | Text/icons on light cobalt |
| primaryContainer | `#26399A` | Soft cobalt surface |
| onPrimaryContainer | `#DCE2FF` | Text on soft cobalt |
| secondary | `#C2C5B7` | Low-emphasis filled controls |
| secondaryContainer | `#3A4035` | Neutral tinted containers |
| tertiary | `#8AD6AF` | Success text/icons |
| tertiaryContainer | `#135038` | Success tint |
| error | `#FFB4AB` | Failure text/icons |
| errorContainer | `#93000A` | Failure tint |
| warningContainer | `#4A3812` | Needs-attention slip background |
| onWarningContainer | `#FFE2A6` | Text on warning slip |
| warningMark | `#E8A52A` | Amber spine / accent mark (decorative) |

### Source swatches (decorative 8dp square beside the source name)

| Source | Light | Dark |
|---|---|---|
| YouTube | `#C8322B` | `#FF6B62` |
| TikTok | `#1F8A8A` | `#5BCBCB` |
| Instagram | `#A33FA8` | `#D991E0` |
| Other | `#6C7466` | `#A8B2A2` |

Contrast verified for all text pairs (ink 14.7:1 on paper light, 15.8:1 dark;
inkMuted 5.8:1 light, 7.9:1 dark; onPrimary 7.1:1 light, 8.2:1 dark; warning
slip 11.4:1 light, 8.9:1 dark). No text is placed on source swatches.

## Typography

Two OFL variable families, bundled in `res/font/`:

- **Bricolage Grotesque** — display voice. Wordmark, empty-state headline,
  link-sheet title, section headings, the progress percentage. Slightly
  off-register curves and tight tracking give the archive a human, printed
  feel. Weights 600–800; widths normal.
- **Instrument Sans** — everything you read or tap. Body, metadata, buttons,
  quality chips, settings. Weights 400–600.

| Style | Family | Size / line | Weight | Use |
|---|---|---|---|---|
| displayLarge | Bricolage | 34 / 38 sp | 700 | Empty-state headline |
| displayMedium | Bricolage | 28 / 32 sp | 700 | Sheet titles, saved-count heading |
| titleLarge | Bricolage | 22 / 27 sp | 700 | Wordmark, preview video title |
| titleMedium | Instrument | 17 / 23 sp | 600 | Active/saved item titles |
| progressNumber | Bricolage | 40 / 40 sp | 700 | Percentage on the active card |
| bodyLarge | Instrument | 16 / 24 sp | 400 | Primary explanatory copy |
| bodyMedium | Instrument | 14 / 20 sp | 400 | Metadata, helper copy |
| labelLarge | Instrument | 15 / 20 sp | 600 | Buttons |
| labelMedium | Instrument | 13 / 18 sp | 500 | Source tags, quality chips |
| labelSmall | Instrument | 12 / 16 sp | 500 | Timestamps, version, fine print |

Rules: use sentence case everywhere except proper names. Do not use all-caps
eyebrows. Do not join metadata with middle dots: render `2:14`, `42 MB`, and
the save time as separate labels with 10–12dp gaps. Active-card metadata uses
separate labels too, never a dot-joined line. Any destination shown in the UI
or a notification comes from the current destination, not a hardcoded folder.

## Layout concept

One activity, two sheets. A single centered column (max 560dp on large
screens), 20dp side padding, 16dp grid gaps. Everything is left-aligned except
buttons that fill the column and sheet drag handles.

```
HOME (empty)
┌────────────────────────────────────┐
│ OwnClip                        [⚙] │
│                                    │
│ Keep your own clips.               │
│ Share a link from YouTube, TikTok, │
│ or Instagram. Pick a quality; the  │
│ MP4 saves to Movies/OwnClip.       │
│                                    │
│ [  Paste a link                    ]│
│ Or use the Share sheet in any app. │
│                                    │
│ 1  Share the video                 │
│ 2  Pick a quality                  │
│ 3  It lands in Movies/OwnClip      │
└────────────────────────────────────┘

HOME (with work)
┌────────────────────────────────────┐
│ OwnClip                        [⚙] │
│                                    │
│ Downloading                        │  section heading, Bricolage 20sp
│ ┌────────────────────────────────┐ │
│ │ ▮ YouTube    My video title    │ │
│ │ [▮▮▮▮▮▮▮▮▮▮▮▮▮▮░░░░░░░░]  64%  │ │  film-frame progress strip
│ │ Downloading video   0:38 left  │ │
│ │                         Cancel │ │
│ └────────────────────────────────┘ │
│                                    │
│ Needs attention                    │
│ ┌────────────────────────────────┐ │
│ │ ▌ TikTok   Clip title          │ │  amber spine + warning tint
│ │ The platform refused this link.│ │
│ │ [Retry]  [Update engine] Remove│ │
│ └────────────────────────────────┘ │
│                                    │
│ Saved  3              Movies/OwnClip│
│ ────────────────────────────────── │
│ ▮ YouTube                          │
│ My video title                     │
│ 1080p    2:14    42 MB   10:32     │
│ ────────────────────────────────── │
│ ▮ Instagram                        │
│ Reel title                         │
│ 1080p    0:28    9 MB    Yesterday │
└────────────────────────────────────┘

LINK SHEET (loaded)
┌────────────────────────────────────┐
│              ────                  │
│ Save this video                    │
│                                    │
│ ▮ YouTube                          │
│ My video title that may wrap to    │
│ two lines                          │
│ Creator name          2:14         │
│                                    │
│ Quality                            │
│ [ Best ] [ 1080p ] [ 720p ] [ 480p]│
│ Highest available, up to 2160p.    │
│                                    │
│ [        Download MP4          ]   │
│ Saves to Movies/OwnClip.           │
└────────────────────────────────────┘
```

**Home sections:** `Downloading` (active jobs), `Needs attention` (failed /
interrupted, hidden when empty), `Saved` (divider-separated archive rows).
Section headings are sentence-case Bricolage 20sp; counts and storage location
are Instrument labelSmall in inkMuted. The empty state uses only the wordmark,
headline, paragraph, primary button, and a three-step sequence (numbers are
legitimate here because order matters). Once there is history, the empty-state
hero steps are replaced by the job sections; the paste button moves into a
compact top-bar action or stays as a small button above sections. The top bar
always has the wordmark and a 48dp settings icon.

**Progress strip (the one memorable element):** 22 small rectangular "frames"
(6dp tall, 3dp gap, 2dp corner) that fill in sequence from left to right. It
reads as a film strip without needing film-strip decoration anywhere else.
Filled frames use `primary`, empty frames use `outline` at 45% alpha. For
indeterminate work (merging/saving), a single frame sweeps across slowly.
Percentage sits to the right in Bricolage. Stage, size and ETA sit underneath
as separate labelSmall labels with 12dp gaps. Cancel is a text button aligned
right. Saving shows `Saving to <destination>…`; done shows
`Saved to <destination>`, where the destination label is the current one.
Progress notification text mirrors these labels joined with commas, with no
middle dots.

**Saved rows:** no card boxes. A source tag, Bricolage title, then a row of
separate metadata labels (`1080p`, `2:14`, `42 MB`, time) in Instrument
labelSmall. A 48dp overflow icon opens a menu with "Remove from history". Rows
are separated by a 1dp outline divider. This keeps the archive feeling like a
list of entries, not a wall of identical cards. Cancelled jobs stay in the Saved
list as a plain `Canceled` row with Remove only, no Retry. The Saved heading
counts completed rows only, and completed plus cancelled history is capped at
200 rows keeping the newest.

**Needs-attention slip:** warningContainer fill, 1dp warningMark border, 4dp
amber spine on the left, 14dp corner radius. Title, reason, then actions:
filled tonal "Retry", outlined "Update engine" only when the reason is
extractor-related, and text "Remove".

**Sheets:** `ModalBottomSheet` with 24dp top corners, surface colour, 20dp
inner padding, drag handle in outline. Loading state: source tag + a compact
linear spinner + "Fetching details…" + "Usually takes a few seconds." Error
state: Bricolage title "Couldn't read this link", plain reason, expandable
"Details" block with raw yt-dlp tail in labelSmall, then Revert/primary action
(`Try again` or `Update engine`). Dismiss cancels the in-flight info fetch.
Settings sheet: "Settings" title; Engine block with version + "Update engine"
button and inline status; Storage block with `Movies/OwnClip`; About block with
the one-line personal-use/unofficial note; app version.

## Components (reuse these; do not invent per-section variants)

1. `OwnClipTopBar` — wordmark + settings icon button.
2. `PrimaryLabelButton` — cobalt, 10dp corners, 52dp min height, white label.
3. `SecondaryLabelButton` — outlined, 10dp corners, 48dp min height, ink label.
4. `TextAction` — text button in primary or inkMuted.
5. `SourceTag` — 8dp colour swatch + source name in labelMedium on surfaceAlt,
   6dp corners, 6dp horizontal/4dp vertical padding.
6. `QualityChip` — 8dp corners, 48dp touch target, selected = primary fill with
   onPrimary label; unselected = surface with 1dp outline and ink label.
7. `FrameProgressStrip` — determinate/indeterminate; takes progress 0..1 and
   contentDescription; used on active card and (small) in notifications is not
   applicable — notifications use system progress.
8. `ActiveJobCard` — surface container, 16dp corners, 1dp outline, no shadow.
9. `AttentionSlip` — warning-container slip as described.
10. `SavedRow` — divider list row with overflow menu.
11. `EmptyState` — headline, paragraph, Paste button, three-step list.
12. `SectionHeader` — sentence-case title + optional trailing meta.
13. `LinkSheet` — loading / loaded / error states.
14. `SettingsSheet` — engine, storage, about.
15. `InlineNotice` — small status strip for engine init/update/errors.

Shapes: buttons 10dp; chips/tags 8dp; active card 16dp; attention slip 14dp;
saved rows 0dp; sheets 24dp top. No fully rounded pill buttons. No gradient
backgrounds. No drop shadows beyond a 1dp border; sheets use tonal elevation.

## Motion

- Sheet: default Material spring slide; backdrop fade. No custom bounce.
- Progress strip: frames fill with `animateFloatAsState` (spring, medium
  damping); indeterminate sweep only while merging/saving.
- Saved row insertion: no entrance animation; the list simply updates. A new
  completion may show a one-line `InlineNotice` if it happened while the user
  was on another sheet.
- All custom animation respects the system animator scale; no looping
  decoration when idle.

## Interaction and accessibility

- Every tappable element has a ≥48dp touch target; icon-only buttons carry
  `contentDescription` ("Settings", "More actions for <title>", "Remove link").
- Frame strip exposes `stateDescription` "Downloading, 64 percent" via
  semantics; the percentage text is not the only carrier of progress.
- Source is never conveyed by colour alone: the name is always written.
- Error slips use text and warning tint, not colour alone.
- Text styles are sp-based; cards use minimum heights and wrap to two lines
  rather than clipping. Test at 1.3× font scale.
- Edge-to-edge with system bar insets; keyboard IME padding on the paste
  field/sheet.
- Theme follows system light/dark; dynamic colour is not used so cobalt and
  paper remain the app's identity.
- Back press closes an open sheet first; back on Home leaves the app as usual.
- No haptic gimmicks; a light confirmation only on job queued/completed is
  acceptable if the platform default handles it.

## Copy and voice

Plain, calm, specific. Sentence case. Buttons name the action.

- Empty headline: "Keep your own clips."
- Empty body: "Share a link from YouTube, TikTok, or Instagram. Pick a quality;
  the MP4 saves to Movies/OwnClip."
- Primary button: "Paste a link"; sheet primary: "Download MP4".
- Loading: "Fetching details…" / "Usually takes a few seconds."
- Error titles: "Couldn't read this link" (info fetch), "Download failed"
  (download), "This video isn't publicly accessible", "The platform refused
  this link", "Not enough free space", "Live streams aren't supported yet".
- Settings note: "For your own videos. Extraction is unofficial and depends on
  yt-dlp; update the engine if a link stops working."
- No "Oops", "magic", "effortless", "seamless", exclamation marks, or emoji.

## Anti-patterns avoided

- No cream-and-terracotta or near-black-and-acid-green palette.
- No gradient washes or decorative blobs.
- No identical rounded cards for every section: active = bordered card,
  attention = tinted slip, saved = hairline rows, empty = type-only hero.
- No all-caps eyebrow labels; section labels are sentence case.
- No middle-dot metadata chains; use separate labels.
- No pill buttons everywhere; corners are 8–16dp "label" shapes.
- No remote thumbnails or stock photography; the content is the user's titles
  and the archive typography.
- No dark pattern ads/upsells; nothing monetised.

## Self-critique of the first plan

The first pass was a neutral card feed with pill chips and a standard linear
progress bar; it could have belonged to any utility app. Changed: paper moves
from warm cream to a green-grey stock; cobalt replaces generic blue/purple;
Bricolage Grotesque gives the wordmark and numbers a printed-archive voice;
saved items become rows instead of cards; the segmented frame strip becomes
the single distinctive visual; amber is reserved for things needing attention
so colour always means something. Remaining default to watch: don't let
"frame strip" become decoration on cards that are not downloading.

## Open builder calls

- Exact font-axis settings for Bricolage Grotesque (opsz/wdth) after first
  device screenshot; keep widths normal unless the wordmark looks weak.
- Whether the empty-state steps stay as a compact three-row list at large font
  scale or collapse into the paragraph.
- Whether saved rows show a tiny success tick or rely on the "Saved" section
  heading alone (prefer the heading alone unless usability testing says no).
