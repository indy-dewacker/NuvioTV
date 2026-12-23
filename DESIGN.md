---
name: Nuvio Anime
description: Dark-only Android TV media app where focus is the interaction and artwork leads.
colors:
  background: "#0d0d0d"
  background-elevated: "#1a1a1a"
  background-card: "#242424"
  accent: "#f5f5f5"
  accent-variant: "#e0e0e0"
  on-accent: "#111111"
  focus-ring: "#ffffff"
  focus-bg: "#303030"
  text-primary: "#ffffff"
  text-secondary: "#b3b3b3"
  text-tertiary: "#808080"
  text-disabled: "#4d4d4d"
  rating: "#ffd700"
  success: "#4caf50"
  error: "#cf6679"
  warning: "#ffb74d"
  info: "#29b6f6"
typography:
  display:
    fontFamily: "Inter, system-ui, sans-serif"
    fontSize: "48px"
    fontWeight: 700
    lineHeight: "56px"
    letterSpacing: "-0.5px"
  display-compact:
    fontFamily: "Inter, system-ui, sans-serif"
    fontSize: "36px"
    fontWeight: 700
    lineHeight: "44px"
    letterSpacing: "0px"
  headline:
    fontFamily: "Inter, system-ui, sans-serif"
    fontSize: "28px"
    fontWeight: 600
    lineHeight: "36px"
  section-title:
    fontFamily: "Inter, system-ui, sans-serif"
    fontSize: "24px"
    fontWeight: 600
    lineHeight: "32px"
  card-title:
    fontFamily: "Inter, system-ui, sans-serif"
    fontSize: "16px"
    fontWeight: 500
    lineHeight: "24px"
    letterSpacing: "0.15px"
  body:
    fontFamily: "Inter, system-ui, sans-serif"
    fontSize: "16px"
    fontWeight: 400
    lineHeight: "24px"
    letterSpacing: "0.5px"
  metadata:
    fontFamily: "Inter, system-ui, sans-serif"
    fontSize: "12px"
    fontWeight: 500
    lineHeight: "16px"
    letterSpacing: "0.5px"
  badge:
    fontFamily: "Inter, system-ui, sans-serif"
    fontSize: "10px"
    fontWeight: 600
    lineHeight: "14px"
    letterSpacing: "0.8px"
rounded:
  xs: "4px"
  sm: "8px"
  md: "12px"
  xl: "16px"
  full: "999px"
spacing:
  sm: "8px"
  md: "12px"
  lg: "16px"
  xl: "24px"
  xxl: "32px"
  xxxl: "48px"
components:
  card-poster:
    backgroundColor: "{colors.background-card}"
    rounded: "{rounded.md}"
    padding: "12px"
  card-poster-focused:
    backgroundColor: "{colors.focus-bg}"
  button-primary:
    backgroundColor: "{colors.accent}"
    textColor: "{colors.on-accent}"
    rounded: "{rounded.md}"
  dialog:
    backgroundColor: "{colors.background-elevated}"
    rounded: "{rounded.xl}"
    padding: "32px"
  chip:
    backgroundColor: "{colors.background-card}"
    textColor: "{colors.text-secondary}"
    rounded: "{rounded.full}"
---

# Design System: Nuvio Anime

Product truth lives in `PRODUCT.md`. Values above are the White (default) theme; the other six accent themes are in the token tables at the end. Source: `app/src/main/java/com/nuvio/tv/ui/theme/*.kt`.

## Overview
**Creative North Star: "The Dark Theater"**

The room is dim and the artwork is lit. Chrome recedes into near-black surfaces so posters and backdrops carry every screen, and the only bright thing the interface adds is the focus ring, the spotlight that shows where the remote is. Seven accent themes tint that spotlight and the card surfaces without ever leaving the dark.

Confirmed rejection: phone-style UI on TV. No hover, no small touch targets, no bottom tab bars; everything is reachable and legible by D-pad from about 3 m.

**Key Characteristics:**
- Dark only; AMOLED mode swaps backgrounds to pure black.
- Focus is the interaction: scale, ring and tinted fill.
- Flat and tonal; depth comes from surface steps, scrims and glass, not decoration.
- Seven accent themes (white default, crimson, ocean, violet, emerald, amber, rose) with shared neutrals.

## Colors
Near-black neutrals with one themed accent; semantic colors are reserved for status.

### Primary
- **Theater White** (#f5f5f5): default-theme accent for selected state, primary fills and toggles. Other themes: crimson #e53935, ocean #1e88e5, violet #8e24aa, emerald #43a047, amber #fb8c00, rose #d81b60.
- **Spotlight** (#ffffff): default focus ring; each theme brightens its accent for the ring.

### Neutral
- **House Black** (#0d0d0d), **Raised Panel** (#1a1a1a), **Card Stock** (#242424): background, elevated panels and modals, cards (tinted by theme).
- **Screen Text** (#ffffff), **Metadata Grey** (#b3b3b3), **Quiet Grey** (#808080), **Disabled** (#4d4d4d): primary, secondary, tertiary and disabled text.

### Named Rules
**The Spotlight Rule.** The focus ring and focus fill are the brightest, most saturated element on screen; nothing else competes with them.
**The Status Only Rule.** Gold rating, green watched, rose-red error, amber warning, light-blue info are for status and never decoration.

## Typography
**Font:** Inter (default), DM Sans or Open Sans, user-selectable variable fonts in `docs/design-system/fonts/`. System sans fallback.

### Hierarchy
- **Display** (700, 48/56, -0.5px): hero titles.
- **Display compact** (700, 36/44): hero titles on Home and the details screen, which share the screen with other content.
- **Headline** (600, 28/36): screen titles.
- **Section title** (600, 24/32): catalog row headers.
- **Card title** (500, 16/24): cards and nav.
- **Body** (400, 16/24): descriptions.
- **Metadata** (500, 12/16): year, runtime, genres.
- **Badge** (600, 10/14, 0.8px tracking): badges only.

Viewing distance is ~3 m: nothing under 12 except badges. Exception: the Display size setting (Compact, Small) scales dp and sp together, so text can render under 12 by the user's choice (ADR 20261221-1200).

## Layout
Horizontal screen margin 48; overscan-safe 56 x 36. Rail row gap 24, item gap 12, header gap 14. Dialog padding 32/24. Scroll keeps the focused row at 42% of the viewport. D-pad long-press: 360 ms delay, 72 ms repeat.

## Elevation & Depth
Mostly flat. **Shadow vocabulary:** card 2dp, focused card and menus 8dp, dialogs 12dp, overlays 16dp. Hero and image text sit on scrims (.62, .58, .72) and glass panels (blur 12/26/40dp). On Continue Watching cards the shade follows the label block: it fades in over 28dp above the text, then runs from .66 to .95 of `background`.

### Named Rules
**The Flat Until Focused Rule.** Resting surfaces stay flat; focus is what lifts an item (scale 1.02, 8dp).

## Shapes
Poster cards, buttons and fields: 12. Backdrop and collection cards, dialogs: 16. Menus 14, side panels 20, sidebar 30. Chips, nav items and sliders: fully round. Badges: 4. Progress bar: 2.

## Components
Compose, in `ui/components/`: ContentCard, GridContentCard, HeroCarousel, CatalogRowSection, ContinueWatchingSection, SidebarNavigation, NuvioTopBar, NuvioDialog, ConfirmDialog, InputField, RefreshFilterChip, SourceStatusFilterChip, StreamBadgeChips, WatchedMarker, ListStatusMarker, Skeletons/PlaceholderShimmer, EmptyScreenState, ErrorState, TvReorderList.

- **Focus state (all controls):** scale 1.02, 2px `focus-ring` outline, `focus-bg` fill; pressed 0.98; selected 1.01. Reduced motion sets scale 1.
- **Cards:** 12 radius, 2dp resting.
- **Continue Watching labels:** the title wraps to two lines at 1.2 line height, then ends in an ellipsis; it does not scroll on focus.
- **List status marker:** 20 disc in `background` at .72 with a 12 tinted icon: watching `info`, rewatching `success`, paused `warning`, dropped `error`, planning and completed `text-primary`. Hidden when the row already names that status.
- **Dialogs:** 16 radius, 32/24 padding, 12dp.

## Motion
Durations (ms): quick 125, fast 180 (focus), medium 350, slow 450, overlay 400, hero 450, shimmer 1200. Easings: standard FastOutSlowIn; emphasized cubic-bezier(.2,0,0,1); decelerate LinearOutSlowIn; accelerate cubic-bezier(.4,0,1,1). Focus uses a no-bounce spring.

## Do's and Don'ts
### Do:
- **Do** give every interactive element a visible focus state.
- **Do** keep text at 12 or larger (badges excepted) and secondary text at `neutral-400` or brighter.
- **Do** use `on-accent` for text on accent fills (dark on the White theme).
- **Do** use radius 12 for posters, buttons and fields; 16 for dialogs.
### Don't:
- **Don't** design for touch or hover: no small targets, no bottom tab bars.
- **Don't** add a light theme or decorative gradients and glow.
- **Don't** use status colors for decoration.

## Assets
- Logos: `docs/design-system/assets/Logos/` (mark, wordmark, TV banner; see its README).
- Fonts: `docs/design-system/fonts/` (Inter, DM Sans, Open Sans).
- Cover preview: `docs/design-system/components/Cover/preview.html`.
- Not captured: wordmark colour variants, accent gradients (`accentGradient`, `focusRingGradient`).

## Token reference: Color tokens
Themed tokens (one value per accent theme: white, crimson, ocean, violet, emerald, amber, rose):

| token | white | crimson | ocean | violet | emerald | amber | rose | usage |
|---|---|---|---|---|---|---|---|---|
| accent | #f5f5f5 | #e53935 | #1e88e5 | #8e24aa | #43a047 | #fb8c00 | #d81b60 | Selected state, primary action fill and toggles (Secondary in code). Per app theme; default theme is White. |
| accent-variant | #e0e0e0 | #c62828 | #1565c0 | #6a1b9a | #2e7d32 | #ef6c00 | #c2185b | Selection border and pressed accent (SecondaryVariant). |
| on-accent | #111111 | #ffffff | #ffffff | #ffffff | #ffffff | #ffffff | #ffffff | Text and icons on accent fills (OnSecondary). Dark on the White theme, white elsewhere. |
| focus-ring | #ffffff | #ff5252 | #42a5f5 | #ab47bc | #66bb6a | #ffa726 | #ec407a | D-pad focus ring and glow base. The ring is the main focus affordance on TV. |
| focus-bg | #303030 | #3d1a1a | #1a2d3d | #2d1a3d | #1a3d1e | #3d2d1a | #3d1a2d | Container fill of a focused item (FocusBackground); text on it is white. |
| background | #0d0d0d | #0d0d0d | #0d0d0f | #0d0d0f | #0d0d0d | #0f0d0d | #0d0d0d | App background. Pure black when AMOLED mode is on. |
| background-elevated | #1a1a1a | #1a1a1a | #1a1a1e | #1a1a1e | #1a1a1a | #1e1a1a | #1a1a1a | Raised background, panels and modals (BackgroundElevated). |
| background-card | #242424 | #241a1a | #1a1f24 | #1f1a24 | #1a241a | #24201a | #241a1f | Card and poster-fallback surface, tinted toward the theme hue (BackgroundCard). |

Shared tokens:

| token | value | usage |
|---|---|---|
| red-500 | #e53935 | Crimson accent hue, brand palette swatch. |
| blue-500 | #1e88e5 | Ocean accent hue. |
| violet-500 | #8e24aa | Violet accent hue. |
| green-500 | #43a047 | Emerald accent hue. |
| amber-500 | #fb8c00 | Amber accent hue. |
| rose-500 | #d81b60 | Rose accent hue. |
| black | #000000 | AMOLED background, scrims. |
| white | #ffffff | Primary text (TextPrimary), icons on dark. |
| neutral-950 | #0d0d0d | Default background. |
| neutral-925 | #111111 | Inverse text (TextInverse) on light accents. |
| neutral-900 | #1a1a1a | Default elevated background, panels, modals. |
| neutral-875 | #1e1e1e | Default surface and menu. |
| neutral-850 | #222222 | Input field background. |
| neutral-825 | #242424 | Default card background. |
| neutral-800 | #2d2d2d | Surface variant. |
| neutral-750 | #333333 | Border and divider. |
| neutral-700 | #4d4d4d | Disabled text. |
| neutral-650 | #6f6f6f | PrimaryVariant. |
| neutral-600 | #808080 | Tertiary text, unwatched marker. |
| neutral-500 | #9e9e9e | Primary (muted neutral). |
| neutral-400 | #b3b3b3 | Secondary text and metadata. |
| neutral-200 | #e0e0e0 | White theme accent variant. |
| neutral-100 | #f5f5f5 | White theme accent. |
| rating | #ffd700 | Star rating. |
| error | #cf6679 | Errors. |
| warning | #ffb74d | Warnings. |
| success | #4caf50 | Success and watched marker. |
| info | #29b6f6 | Informational. |
| cached | #42a5f5 | Cached stream badge (blue300). |
| torrent | #7e57c2 | Torrent badge. |
| premium | #ffd54f | Premium badge. |
| tmdb | #01b4e4 | TMDB source label. |
| imdb | #f5c518 | IMDb source label. |
| scrim | #0000009e | Hero scrim, 0.62 alpha. |
| image-scrim | #00000094 | Image overlay, 0.58 alpha. |
| video-controls-scrim | #000000b8 | Player controls scrim, 0.72 alpha. |
| overlay | #000000d9 | Overlay surface (0xD9000000). |
| player-overlay | #000000cc | Player overlay surface (0xCC000000). |
| glass-top | #4a4f59d6 | Glass panel gradient top. |
| glass-middle | #3f454fcc | Glass panel gradient middle. |
| glass-bottom | #40474fc6 | Glass panel gradient bottom. |

## Token reference: Type tokens
Families: sans: "Inter", system-ui, sans-serif; dm-sans: "DM Sans", system-ui, sans-serif; open-sans: "Open Sans", system-ui, sans-serif.

Text (family sans):

| style | size/line | weight | tracking | usage |
|---|---|---|---|---|
| display | 48px/56px | 700 | -0.5px | Display (displayLarge). Hero titles. |
| display-compact | 36px/44px | 700 | 0px | displayMedium. Hero titles on Home and the details screen. |
| headline | 28px/36px | 600 | 0px | headlineLarge. |
| section-title | 24px/32px | 600 | 0px | headlineMedium. Catalog row headers. |
| title-lg | 20px/28px | 500 | 0px | titleLarge. Player controls use 600. |
| card-title | 16px/24px | 500 | 0.15px | titleMedium. Card titles and nav. |
| title-sm | 14px/20px | 500 | 0.1px | titleSmall. Tabs use 600. |
| body | 16px/24px | 400 | 0.5px | bodyLarge. |
| body-compact | 14px/20px | 400 | 0.25px | bodyMedium. |
| body-sm | 12px/16px | 400 | 0.4px | bodySmall. |
| label-lg | 14px/20px | 500 | 0.1px | labelLarge. Buttons use 600. |
| metadata | 12px/16px | 500 | 0.5px | labelMedium. Year, runtime, genres. |
| badge | 10px/14px | 600 | 0.8px | labelSmall semibold. Badges. |

## Token reference: Spacing tokens

| token | value | usage |
|---|---|---|
| space-hairline | 1px | Hairline gap. |
| space-xxs | 2px | Tightest gap. |
| space-xs | 4px | Icon to label. |
| space-sm | 8px | Compact gaps (card compactGap). |
| space-md | 12px | Card padding outer and item gap in rails. |
| space-lg | 16px | Card inner padding, dialog gap. |
| space-xl | 24px | Rail row gap, dialog inner padding, screen vertical. |
| space-xxl | 32px | Dialog outer, compact screen horizontal. |
| space-xxxl | 48px | Screen horizontal margin and rail padding. |
| space-huge | 56px | Overscan horizontal safe margin. |
| overscan-v | 36px | Overscan vertical safe margin. |
| player-outer | 52px | Player controls outer inset. |
| side-panel-outer | 36px | Side panel outer padding. |
| rail-tail | 200px | Trailing padding after the last rail item. |

## Token reference: Radius tokens

| token | value | usage |
|---|---|---|
| radius-xxs | 2px | Progress bar. |
| radius-xs | 4px | Badges. |
| radius-sm | 8px | Small controls. |
| radius-md | 12px | Poster cards, buttons, icon buttons, fields. |
| radius-lg | 14px | Menus. |
| radius-xl | 16px | Backdrop and collection cards, dialogs. |
| radius-xxl | 20px | Side panels. |
| radius-panel | 28px | Large panels. |
| radius-sidebar | 30px | Sidebar. |
| radius-full | 999px | Chips, nav items, sliders. |

## Token reference: Shadow tokens

| token | value | usage |
|---|---|---|
| elevation-card | 0 2px 4px #00000066 | Card, 2dp. |
| elevation-menu | 0 8px 16px #00000080 | Focused card and menus, 8dp. |
| elevation-dialog | 0 12px 24px #00000099 | Dialogs, 12dp. |
| elevation-overlay | 0 16px 32px #000000b3 | Overlays, 16dp. |

## Token reference: Stroke tokens

| token | value | usage |
|---|---|---|
| stroke-hairline | 1px | Dividers, borders. |
| stroke-thin | 1.5px | Thin outline. |
| stroke-focus | 2px | Focus ring width. |
| stroke-heavy | 3px | Heavy outline. |
| stroke-progress | 4px | Progress bar height. |
