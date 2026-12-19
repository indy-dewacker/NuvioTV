# Delete TMDB; metadata, posters and ratings come only from addons

R6 (#25) removes TMDB entirely: enrichment, id mapping, cast and person pages, more-like-this, collections, TMDB collection sources and the API key. It also removes all trailers, the custom poster overlay and IMDb episode ratings. AIOMetadata supplies this data for anime. Skip Intro stops resolving `tmdb:` ids; Continue Watching shows a placeholder poster when none is stored.

Rejected: keep a small tmdb-to-imdb mapping for Skip Intro: it would keep the API key and a network dependency for streams outside the anime path.
