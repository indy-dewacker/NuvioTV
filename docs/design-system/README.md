# NuvioTV

Android TV media app (Kotlin, Jetpack Compose, TV Material 3). Users bring their own sources; the app provides catalog, metadata and playback. This system is read from `ui/theme/*.kt` in the repository. Components are not bundled (they are Compose, not web); their guidance is below.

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
Inter (default), DM Sans or Open Sans, user-selectable, all variable fonts in `fonts/`. Scale: display 48/56 bold, headline 28/36, section title 24/32 semibold, card title 16/24 medium, body 16/24, metadata 12/16 medium, badge 10/14 semibold with .8 tracking. Viewing distance is ~3m: avoid text below 12.

## Motion
Durations (ms): quick 125, fast 180 (focus), medium 350, slow 450, overlay 400, hero 450, shimmer 1200. Easings: standard FastOutSlowIn; emphasized cubic-bezier(.2,0,0,1); decelerate LinearOutSlowIn; accelerate cubic-bezier(.4,0,1,1). Focus uses a no-bounce spring (medium-low stiffness). D-pad long-press: 360ms delay, 72ms repeat. Scroll keeps the focused row at 42% of the viewport.

## Components (Compose, `ui/components/`)
ContentCard (poster), GridContentCard, HeroCarousel, CatalogRowSection, ContinueWatchingSection, SidebarNavigation, NuvioTopBar, NuvioDialog, ConfirmDialog, InputField, RefreshFilterChip, SourceStatusFilterChip, StreamBadgeChips, WatchedMarker, LibraryMarker, Skeletons/PlaceholderShimmer, EmptyScreenState, ErrorState, TvReorderList. Use the shape and spacing tokens above; always provide a visible focus state.

## Not synced
No web components or previews. Wordmark colour variants and accent gradients (`accentGradient`, `focusRingGradient`) not captured. Contrast pairs checked in code: white on background, white on card, neutral-400 on background, on-accent on accent.
