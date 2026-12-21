Status: superseded by ADR-20261221-2154

# Deploy by sideloading, and agents never touch the TV

The app has one user and one device. The owner builds the release APK locally and installs it with `adb install`. CI on the fork builds and runs tests only. Agents never act on the TV (`env-authority: no`), because an install or uninstall can wipe local watch state. A CI release to GitHub Releases is planned for later, outside v1.

Rejected: CI release to GitHub Releases now: it needs a release pipeline before there is anything worth releasing.
Rejected: agents install over adb on the LAN: faster feedback, but an agent could overwrite or uninstall the app and its data.
