# Design

Nuvio Anime design system for the Android TV app (Compose, TV Material 3). Source of truth is `app/src/main/java/com/nuvio/tv/ui/theme/*.kt`; the tokens below were hand-mapped from it. Product context: see `PRODUCT.md`.

# NuvioTV

Android TV media app (Kotlin, Jetpack Compose, TV Material 3). Users bring their own sources; the app provides catalog, metadata and playback. Components are not bundled (they are Compose, not web); their guidance is below.

## Visual foundations
- **Dark only.** Background `neutral-950` (`background`), cards `background-card`, panels `background-elevated`. AMOLED mode swaps backgrounds to `black`.
- **Seven accent themes**, switched via `data-theme`: white (default), crimson, ocean, violet, emerald, amber, rose. Each sets `accent`, `accent-variant`, `on-accent`, `focus-ring`, `focus-bg` and tints `background-card`. Neutrals are shared.
- **Text.** Primary `white`, secondary/metadata `neutral-400`, tertiary `neutral-600`, disabled `neutral-700`. Text on accent uses `on-accent` (dark on White theme).
- **Focus is the interaction.** TV has no hover. A focused item scales to 1.02, gains a `stroke-focus` (2px) `focus-ring` outline and `focus-bg` fill; pressed scales to 0.98; selected 1.01. Reduced motion sets scale 1.
- **Shape.** Poster cards, buttons, fields: `radius-md` (12). Backdrop/collection cards and dialogs: `radius-xl` (16). Chips, nav items, sliders: `radius-full`. Badges: `radius-xs`.
- **Layout.** Screen margin `space-xxxl` (48) horizontal; overscan safe 56 × 36. Rail row gap 24, item gap 12, header gap 14. Dialog padding 32/24.
- **Depth.** Mostly flat; 2dp card, 8dp focused/menu, 12dp dialog, 16dp overlay. Hero and images use scrims (`scrim` .62, `image-scrim` .58, `video-controls-scrim` .72) and glass panels (`glass-*`, blur 12/26/40dp).
- **Status colours.** `rating` gold, `success`/watched green, `error` rose-red, `warning` amber, `info` light blue, `cached` blue, `torrent` violet, `premium` yellow. Source labels: `tmdb`, `imdb`.

## Type
Inter (default), DM Sans or Open Sans, user-selectable, all variable fonts in `docs/design-system/fonts/`. Scale: display 48/56 bold, headline 28/36, section title 24/32 semibold, card title 16/24 medium, body 16/24, metadata 12/16 medium, badge 10/14 semibold with .8 tracking. Viewing distance is ~3m: avoid text below 12.

## Motion
Durations (ms): quick 125, fast 180 (focus), medium 350, slow 450, overlay 400, hero 450, shimmer 1200. Easings: standard FastOutSlowIn; emphasized cubic-bezier(.2,0,0,1); decelerate LinearOutSlowIn; accelerate cubic-bezier(.4,0,1,1). Focus uses a no-bounce spring (medium-low stiffness). D-pad long-press: 360ms delay, 72ms repeat. Scroll keeps the focused row at 42% of the viewport.

## Components (Compose, `ui/components/`)
ContentCard (poster), GridContentCard, HeroCarousel, CatalogRowSection, ContinueWatchingSection, SidebarNavigation, NuvioTopBar, NuvioDialog, ConfirmDialog, InputField, RefreshFilterChip, SourceStatusFilterChip, StreamBadgeChips, WatchedMarker, LibraryMarker, Skeletons/PlaceholderShimmer, EmptyScreenState, ErrorState, TvReorderList. Use the shape and spacing tokens above; always provide a visible focus state.

## Not synced
No web components or previews. Wordmark colour variants and accent gradients (`accentGradient`, `focusRingGradient`) not captured. Contrast pairs checked in code: white on background, white on card, neutral-400 on background, on-accent on accent.

## Assets
- Logos: `docs/design-system/assets/Logos/` (mark, wordmark, TV banner; see its README).
- Fonts: `docs/design-system/fonts/` (Inter, DM Sans, Open Sans variable fonts).
- Cover preview: `docs/design-system/components/Cover/preview.html`.

## Color tokens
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

## Type tokens
Families: sans: "Inter", system-ui, sans-serif; dm-sans: "DM Sans", system-ui, sans-serif; open-sans: "Open Sans", system-ui, sans-serif.

Text (family sans):

| style | size/line | weight | tracking | usage |
|---|---|---|---|---|
| display | 48px/56px | 700 | -0.5px | Display (displayLarge). Hero titles. |
| display-compact | 36px/44px | 700 | 0px | displayMedium. |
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

## Spacing tokens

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

## Radius tokens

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

## Shadow tokens

| token | value | usage |
|---|---|---|
| elevation-card | 0 2px 4px #00000066 | Card, 2dp. |
| elevation-menu | 0 8px 16px #00000080 | Focused card and menus, 8dp. |
| elevation-dialog | 0 12px 24px #00000099 | Dialogs, 12dp. |
| elevation-overlay | 0 16px 32px #000000b3 | Overlays, 16dp. |

## Stroke tokens

| token | value | usage |
|---|---|---|
| stroke-hairline | 1px | Dividers, borders. |
| stroke-thin | 1.5px | Thin outline. |
| stroke-focus | 2px | Focus ring width. |
| stroke-heavy | 3px | Heavy outline. |
| stroke-progress | 4px | Progress bar height. |
