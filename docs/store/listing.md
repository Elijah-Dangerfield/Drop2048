# Doublestack store listing

Everything both stores show is in this folder. Edit it here, not in the consoles.

## Text

| File in `en-US/` | Store | Limit | Published by |
|---|---|---|---|
| `description-ios.txt` | App Store | 4,000 | Release workflow |
| `subtitle.txt` | App Store | 30 | Release workflow |
| `keywords.txt` | App Store | 100 | Release workflow |
| `promotional-text.txt` | App Store | 170 | Release workflow |
| `description-android.txt` | Google Play | 4,000 | Release workflow |
| `short-description.txt` | Google Play | 80 | Release workflow |
| `<version>-ios.txt` | App Store | 4,000 | Release workflow |
| `<version>-android.txt` | Google Play | 500 | Release workflow |

The two descriptions differ in one sentence. Leaderboards need Game Center, so the Android one leaves them out. Change both together.

Release notes use the version from the release PR. Without a file, the workflow uses the version number and logs a warning.

The app's name is set in the consoles. It is "Doublestack: Merge Block Drop" on the App Store.

## Images and video

These are in `assets/ios/`. A release never uploads them.

| Folder | What it is | How it gets there |
|---|---|---|
| `preview/` | App preview, 886 x 1920 | `python3 -I scripts/upload_store_media.py --upload` |
| `screenshots/` | iPhone 6.9-inch, 1320 x 2868, in store order | Same command |
| `header/` | Header image and loop, 3840 x 1646 | By hand, in App Store Connect |
| `search/` | Search image and loop, 3840 x 2560 | By hand, in App Store Connect |

The Google Play images go in `assets/android/` and are uploaded by hand, in Play Console.

Run the command without `--upload` first. It lists what it would replace and changes nothing. It needs a version that hasn't been submitted yet, and it also removes the old 6.5-inch and iPad screenshots.

There is no iPad set because the app is iPhone-only. [screenshots.md](screenshots.md) says how the images and the video are made.
