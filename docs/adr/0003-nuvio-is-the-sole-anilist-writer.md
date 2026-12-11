# Nuvio is the only writer to AniList

AIOMetadata can push watched episodes to AniList on its own. If two writers update one entry, they race on status (Completed vs Watching) and on timestamps, so Nuvio is the only app that writes to AniList and AIOMetadata's AniList push is turned off. AIOMetadata's MAL push stays on, because Nuvio does not write to MAL.

Rejected: keep both writing. Progress writes are absolute and mostly agree, but status and timestamps still clash.
Rejected: let AIOMetadata keep doing all the writing (Nuvio read-only). Watches marked in Nuvio, and full movie watches, would then never reach AniList.
