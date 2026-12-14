Status: amended by ADR-0009

# Hard fork from upstream, with a single build flavor

This fork becomes an anime-only app that deletes whole subsystems (trackers, Supabase, media servers, built-in sources), so merges from NuvioMedia/NuvioTV would conflict on nearly every file. We stop merging upstream and only cherry-pick fixes by hand. The app is for personal sideloading, so the `playstore` flavor is deleted and `full` folded into `main`. The `FEATURE_*` flags stay pinned to full's values until the sub-project that removes each feature deletes its flag.

Rejected: keep merging upstream: removal would have to happen behind flags with shared files left alone, so the app stays heavy and slimming it down stalls.
Rejected: keep both flavors: every change would need checking twice, for a Play Store build that will never ship.
