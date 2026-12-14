# Hide addon streams that no engine can play

R5 (#24) removes the built-in torrent, Usenet and debrid engines. As a result, an addon stream whose only playable handle is an infoHash or magnet, an `nzbUrl`, or a debrid `clientResolve` can no longer play. `StreamRepositoryImpl` drops these streams, so they never reach the stream list, autoplay or Continue Watching. Streams with a URL are untouched, and a title whose streams are all hidden shows the existing "no streams" state. Why: a row that always fails is noise, and the owner's AIOStreams resolves through debrid and returns http URLs.

Rejected: showing them greyed out as "Not supported": a new UI state for no gain. Handing magnets to an external player: a new code path in a sub-project that only strips code.
