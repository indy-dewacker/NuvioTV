Status: amended by ADR-20261222-0910

# No app account: data stays local, AniList is the only sign-in

The owner keeps their Nuvio account for movies and series in the official app, and wants no cross-contamination with anime. Watch progress, library and watched state already live in per-profile local DataStore, with Supabase only mirroring them. So the Nuvio account, Supabase sync and everything gated on membership are removed (roadmap R3), and AniList OAuth per local profile is the only sign-in. Local profiles stay.

Rejected: keep the Nuvio account for backup and sync: it would mix anime state into the movie/series account, and AniList already holds the watched state that matters.
