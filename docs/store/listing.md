# Doublestack store copy

Both stores use the [English description](en-US/description.txt). Google Play also uses the [short description](en-US/short-description.txt). The release workflow reads these files from the tagged commit. It leaves screenshots, titles and other locales alone.

Write release notes in `en-US/` using the version from the release PR. For 0.3.3, see [Android](en-US/0.3.3-android.txt) and [iOS](en-US/0.3.3-ios.txt). If a version has no notes, the workflow uses the version number and logs a warning.

The description can use up to 4,000 characters, the short description up to 80. Release notes can use up to 500 characters on Play and 4,000 on the App Store.
