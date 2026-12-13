# Own app identity and signing key

Nuvio Anime installs next to the official NuvioTV, which is kept for movies and series, so the two must share no data and no links. It uses applicationId `be.ondie.nuvioanime` (debug `be.ondie.nuvioanime.debug`), the name "Nuvio Anime" and the app scheme `nuvioanime://`, and it is signed with a dedicated keystore kept outside the repo and in GitHub Actions secrets. The Kotlin namespace stays `com.nuvio.tv` and `stremio://` stays registered for addon installs.

Rejected: keep the `com.nuviodebug.com` debug ID: it reads as a dev build and clashes with any other Nuvio debug install.
Rejected: rename the Kotlin package namespace: it touches every file for no user-visible gain.
Rejected: reuse the owner's existing personal keystore: a separate key keeps this app independent if it is ever shared.
