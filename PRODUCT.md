# Product

<!-- impeccable:product-schema 1 -->

## Platform

android

Android TV only: D-pad and remote, ~3 m viewing distance, no touch, no phone or tablet target. The impeccable Android reference assumes phones; for this product the TV rules in `DESIGN.md` (focus as the interaction, overscan-safe margins, text no smaller than 12) take precedence.

## Users
Anime fans watching on a TV from the couch with a remote. They run their own Stremio-style addons (AIOMetadata for catalogs, AIOStreams for streams) and track progress on AniList. Job: find an episode, start playback fast, finish it, have AniList update without touching a phone. (Confirmed by the owner; household breadth beyond this is not established.)

## Product Purpose
Nuvio Anime is a hard fork of NuvioTV. Users bring their own sources; the app provides catalog, metadata, playback and sync. Success is the smoke journey working end to end: browse an AIOMetadata catalog, play an AIOStreams stream, finish the episode, see AniList update.

## Positioning
Anime-first fork of a bring-your-own-sources TV player with AniList as the sole tracker (ADR-0003, ADR-0008). It ships no content and has no store release or account.

## Operating Context
Sideloaded APK on Android TV (ADR-0007). Local profiles, state scoped per profile. Essential vs Advanced experience modes change which settings and screens are exposed (`docs/essential-mode.md`); UI must work in both.

## Capabilities and Constraints
- No app account; all data is local (ADR-0006).
- AniList is the only tracker; Trakt, Simkl and MDBList were removed (ADR-0008, ADR-0011).
- Playback: Media3, Dolby Vision, HDR10+, external players.
- Single build flavor, ids `be.ondie.nuvioanime`; deep-link scheme `nuvioanime://`.
- Stack: Kotlin, Jetpack Compose, TV Material 3, Hilt. Strings live in `values*/strings.xml`.

## Brand Commitments
Name "Nuvio Anime". Existing logo mark, wordmark and TV banner in `docs/design-system/assets/Logos/`. Neutral by design: bring-your-own-sources, no content branding. Dark-only theme with seven accent themes (see `DESIGN.md`).

## Evidence on Hand
Logos, fonts and a cover preview under `docs/design-system/`. No usage data, testimonials or benchmarks; do not fabricate any.

## Product Principles
- The smoke journey never breaks; design serves it first.
- Focus is the interaction: every control has a clear D-pad focus state.
- Neutral frame, content leads: artwork and titles carry the screen, not chrome.
- Local and private: no account prompts, no cloud dependence.
- Same quality in Essential and Advanced mode.

## Accessibility & Inclusion
Read from 3 m; no text below 12. Reduced motion honored (focus scale to 1). Contrast pairs for text on background, card and accent are checked in code. No formal standard stated by the owner.
