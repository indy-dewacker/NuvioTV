# Context

- **AniList-owned item**: an item whose watched state is tracked on AniList instead of locally. It has a `mal:` or `anilist:` ID and AniList is not disconnected. See ADR-0001.
- **Bookmark**: the button that opens the status picker for an AniList-owned item's list entry. It is the only whole-title control on such an item and does not save anything locally. Avoid: library, save. See ADR-20261222-0910 and ADR-20261222-1729.
- **Tracker**: an external watch-tracking service behind the tracking ports. Only AniList remains; Trakt, Simkl and MDBList were removed in #21 (ADR-0008).
- **Smoke journey**: the fixed end-to-end check every roadmap sub-project must keep working: browse an AIOMetadata catalog, play an AIOStreams stream, finish the episode, see AniList update. See roadmap #19.
