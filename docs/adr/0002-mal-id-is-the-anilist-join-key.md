# MAL ID is the join key between addon anime and AniList

AniList returns `idMal` on every list entry and can look up media with `Media(idMal:)`. With the metadata addon (AIOMetadata) set to MAL ID mode, `mal:` items map 1:1 to AniList entries in both directions (one entry per season, episodes numbered from 1), and no mapping service is needed. `anilist:` IDs are accepted directly. Kitsu, AniDB and IMDb/TVDB-only anime are not AniList-owned.

Rejected: Fribb anime-lists offline mapping. It adds a new data dependency, and the file can go stale.
Rejected: map through Nuvio's Simkl ID resolver. AniList would then need Simkl to be connected, and reading back would cost one request per entry.
