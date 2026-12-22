Status: amended by ADR-20261222-0912

# Keep the tracking ports after removing Trakt, Simkl and MDBList

The tracking ports (`TrackingProvider`, `TrackingLibraryProvider`, `TrackingListManager`, and the progress, history and rating ports) and their Hilt set bindings stay when Trakt, Simkl and MDBList are removed (#21). AniList and local are the only implementations. Watch progress and the library are always local, with AniList-owned items routed to AniList per ADR-0001. `SimklIdResolver` stays as an unauthenticated ID and episode mapper for Skip Intro, keyed by `SIMKL_CLIENT_ID`.

Keeping the ports means a later MAL tracker plugs in without rework, and the removal stays a deletion that later roadmap items (R3, R4) do not conflict with.

Rejected: collapse the ports onto AniList. It is smaller, but it rewrites the Library repository and settings now, and a MAL tracker would bring the ports back. Deferred until a second tracker is ruled out.
