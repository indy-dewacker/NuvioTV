Status: amended by ADR-0008 and ADR-20261220-2052

# Route tracker writes per content kind

Scrobbles and history writes used to go to every connected tracker. Simkl only matches anime when it gets IMDb/TVDB IDs, and that breaks anime season numbering. So an AniList-owned item (it has a `mal:` or `anilist:` ID, AniList is connected and "Use AniList for anime" is on) is written to AniList only, and its watched state is read from AniList. Every other item keeps the old path.

Rejected: send anime to both AniList and Simkl. That gives double writes and brings back Simkl's anime ID mismatches.
Rejected: let the user pick a tracker for each title. It needs extra UI and a decision on every title.
