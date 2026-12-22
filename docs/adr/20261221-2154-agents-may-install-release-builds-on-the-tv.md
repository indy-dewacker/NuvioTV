# Agents may install release builds on the TV

The owner can only get the app onto the TV through an agent, so agents may build it and install it over adb when asked. They install the release build, never a debuggable one (it ran very slowly), and update in place with `install -r`, never uninstall, so local watch state survives. Deploy stays sideloading; CI only builds and tests.

Rejected: only the owner installs (ADR-0007): the app then does not reach the TV.
