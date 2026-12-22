# The bookmark is the only whole-title control on AniList titles

The whole-title watched button and the bookmark both wrote the same AniList entry, and one press on the button could delete it. So the button is hidden on the details screen and in the Home menu wherever the bookmark is offered, and stays on other titles (#223). The picker's Completed takes over what only the button did: it adds 1 to the rewatch count when the entry is Rewatching, and clears the title's saved playback positions.

Picked statuses still write no dates, because Completed is often picked for shows seen long ago, and still send addons no watched messages.

Rejected: keep the button as a one-press shortcut: two controls for one entry can disagree, and it is the easier one to press by accident.

Rejected: a Caught up action in the picker for airing shows: it is not an AniList status, and the season and episode menus already do it.
