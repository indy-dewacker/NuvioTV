# Context

- **AniList-owned item**: an item tracked on AniList only, not on the other trackers. It has a `mal:` or `anilist:` ID, AniList is connected and "Use AniList for anime" is on. See ADR-0001.
- **Tracker**: an external watch-tracking service behind the tracking ports (Trakt, Simkl, MDBList, AniList). *Avoid*: "sync provider", which is Nuvio's own Supabase sync.
