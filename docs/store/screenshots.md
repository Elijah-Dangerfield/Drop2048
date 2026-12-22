# How the store images and video are made

## App preview

Apple only accepts footage of the app itself, so this is a recording of the game playing four scripted scenes with real inputs.

1. Install any build that isn't a store build. The store build doesn't have the recording screen. Use the Release configuration, because Debug drops frames.
2. Open `drop2048://reel`, or the "Record store preview" row in the debug menu.
3. Start recording the screen and tap once. The green screen with the instructions comes back about 40 seconds later.
4. Cut it: `python3 -I scripts/store_preview.py take.mov docs/store/assets/ios/preview/audio.flac docs/store/assets/ios/preview/doublestack-preview.mp4`. Add `--simulator` for a simulator recording, which has the camera cutout drawn into it.

On a simulator, step 3 is `xcrun simctl io <udid> recordVideo --codec h264 --mask ignored take.mov`.

The script cuts on the green cards, adds the 200 ms dissolves at 2, 8 and 14 seconds, and exports 886 x 1920 at 30 fps. It stops if a scene is missing or the wrong length. The poster frame is at 16.9 seconds, on the row burst.

The scenes and their timings are in `ReelScene.kt`. If a pacing change breaks one, `ReelSceneTest` fails.

The current preview was recorded on the iPhone 17 Pro Max simulator on December 21, 2026. Its sound is the game's own effects at the times they play, over a quiet music bed.

## Screenshots, header and search

These are designed images from Claude Design, in the same style for both stores. The game's board, blocks and rules in them are real, but some blocks are drawn larger for effect.

- Bombs arrive at random, so no headline may suggest that players choose when to use one.
- Leaderboards are only on iOS. Leave them out of Google Play images.

| Google Play image | Size |
|---|---|
| Phone screenshots | 1080 x 1920, 24-bit PNG or JPEG, no transparency, at most 8 MB |
| Feature graphic | 1024 x 500, 24-bit PNG or JPEG, no transparency |

Play turns down "best", "#1", "new", "free" and prices in image text. [Google's rules](https://support.google.com/googleplay/android-developer/answer/9866151) have the rest.
