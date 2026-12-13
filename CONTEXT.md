# Context

- **AniList-owned item**: an item tracked on AniList only, not on the other trackers. It has a `mal:` or `anilist:` ID, AniList is connected and "Use AniList for anime" is on. See ADR-0001.
- **Tracker**: an external watch-tracking service behind the tracking ports (Trakt, Simkl, MDBList, AniList). *Avoid*: "sync provider", which is Nuvio's own Supabase sync.
- **Smoke journey**: the fixed end-to-end check every roadmap sub-project must keep working: browse an AIOMetadata catalog, play an AIOStreams stream, finish the episode, see AniList update. See roadmap #19.
