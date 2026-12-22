Status: amended by ADR-20261222-1729

# The bookmark is AniList-only and the Library is removed

The local library duplicated what an AniList list entry already says, and nothing connected the two. So the Library screen and its local storage are removed, and the bookmark becomes a status picker on the title's AniList entry (#200). It is hidden when AniList is disconnected or the ID is not `mal:` or `anilist:`. Browsing lists is left to an AIOMetadata catalog based on AniList.

Existing local bookmarks are deleted without migration, a loss the owner accepted.

Rejected: keep local saving as a fallback without AniList: it keeps a second list, its storage and its screen for titles this anime app does not focus on.

Rejected: a one-press add to Planning: the owner wants to choose the status.
