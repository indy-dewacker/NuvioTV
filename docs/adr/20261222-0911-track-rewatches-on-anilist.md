Status: amended by ADR-20261222-1729

# Track rewatches on AniList

Watches on a `REPEATING` entry were ignored, which would make Rewatching in the status picker do nothing useful. Picking Rewatching, offered only on a Completed entry, now resets progress to 0. Watched episodes advance progress while the status stays `REPEATING`, and the last episode sets Completed and adds 1 to the rewatch count (#200). Apart from Completed, which fills progress, no other picked status changes progress.

Rejected: set the status only: episodes watched in the app would still not count.

Rejected: offer Rewatching on any entry: the reset would destroy partial progress.
