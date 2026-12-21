# Upstream-sync exclusions

Areas where an upstream change is not worth a triage ticket. A PR is dropped as `excluded` when every file it touches that still exists here sits under one of these paths.

Rule: this file lists only code that is still present but unwanted. Code that is already deleted from HEAD needs no entry (the `files-gone` check drops it), so pending removals #21 to #25 need no entry here.

Format: one list item per area. Every backtick-quoted token is a path prefix (a token containing `*` is a glob, matched with fnmatch against the whole path). After the dash comes a short name, then the reason.

- Trakt: `app/src/main/java/com/nuvio/tv/data/trakt/`, `app/src/main/java/com/nuvio/tv/core/trakt/` - AniList is the only tracker (ADR-0008).
- Simkl: `app/src/main/java/com/nuvio/tv/data/simkl/` - AniList is the only tracker (ADR-0008).
- MDBList: `app/src/main/java/com/nuvio/tv/data/mdblist/`, `app/src/main/java/com/nuvio/tv/core/di/MdbListModule.kt` - AniList is the only tracker (ADR-0008).
- Supabase account: `app/src/main/java/com/nuvio/tv/core/auth/`, `app/src/main/java/com/nuvio/tv/core/di/SupabaseModule.kt` - the fork has no account backend of its own.
- Media servers (Jellyfin, Emby, Plex, Silo): `app/src/main/java/com/nuvio/tv/data/mediaserver/`, `app/src/main/java/com/nuvio/tv/core/di/MediaServerModule.kt`, `app/src/main/java/com/nuvio/tv/core/sync/MediaServerSyncService.kt`, `app/src/main/java/com/nuvio/tv/ui/screens/ServerCatalogViewModel.kt`, `app/src/main/java/com/nuvio/tv/ui/navigation/ServerCatalogDestination.kt`, `app/src/main/java/com/nuvio/tv/ui/screens/settings/*MediaServer*.kt` - sources are addons, not a media server integration (ADR-0008).
- Built-in sources: `app/src/main/java/com/nuvio/tv/core/usenet/`, `app/src/main/java/com/nuvio/tv/core/torrent/`, `app/src/main/java/com/nuvio/tv/core/debrid/`, `native/usenet/` - maintained on our own schedule, upstream changes would not fit.
- Updater: `app/src/main/java/com/nuvio/tv/core/updater/`, `app/src/main/java/com/nuvio/tv/ui/screens/update/` - deploy is by sideloading, there is no in-app updater (ADR-0007).
- Sentry: `app/src/main/java/com/nuvio/tv/core/sentry/`, `**/Sentry*.kt` - no crash-reporting service in the fork.
- Store flavor: `app/src/playstore/`, `app/src/store/`, `app/src/main/java/com/nuvio/tv/core/build/*Flavor*` - single flavor, no store release (ADR-0004, ADR-0007).
