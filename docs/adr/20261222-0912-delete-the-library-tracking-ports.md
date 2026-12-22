# Delete the library tracking ports

ADR-0011 kept every tracking port for a possible MAL tracker. The library ports (`TrackingLibraryProvider`, `TrackingListManager` and their membership helpers) have no implementation, and the Library they served is removed by ADR-20261222-0910. They are deleted; the progress, history and rating ports stay as ADR-0011 says.

Rejected: keep them for a later MAL tracker: they describe a Library that no longer exists, so that tracker would need a different port anyway.
