# Car Mode

A free, ad-free, offline-first **car launcher for an old Android phone**. Plug the phone in, and it becomes a
CarPlay-style dashboard: a big clock with weather, the charging state, now-playing controls, and one tap to put
**Google Maps and the music side by side**. Made for cars that only have an AUX jack.

Built for a Samsung Galaxy A50 (Android 11); needs Android 9 or newer. No account, no tracking, no ads. The only network request is a
small weather lookup from [Open-Meteo](https://open-meteo.com) using your rounded location.

<p align="center"><img src="docs/screenshot-full.png" width="720" alt="Car Mode full-screen layout"></p>

## Features

- **Driving scene backgrounds** that move so the car feels like it is driving, with light and dark looks:
  *Snow drive* (Porsche, snowy pines) and *Forest drive* (white E30 on a pixel-art forest road). The wheels spin.
- **Your own photo** as the background (landscape works best).
- **Auto light/dark** by sunrise and sunset, with a bottom-to-top sweep animation. The sun/moon toggle overrides it.
- **Glass, 3D-style UI**: clock with weather, charge ring, big round media buttons, **volume − / +** buttons
  that are easy to hit while driving (hold to repeat).
- **Now playing** from any media app (title, artist, cover, progress, play/pause/next/previous).
- **Where to?** on the Maps card: type a place, or tap Home / Work (set in settings), and navigation starts in Maps.
- **Turn-by-turn on the card**: while Google Maps navigates, the Maps card shows the next turn arrow and the distance
  (straight, left, right, slight, sharp, U-turn, roundabout). It reads Maps' own navigation notification
  and keeps nothing.
- **Split view**: tap the Maps card and Car Mode and Google Maps open side by side. In split view the left column
  becomes a CarPlay-style panel with shortcuts (Food, Coffee, Fuel, Parking) that search in Maps, and a
  now-playing card. Its background is the song's cover colours or a still image.
- **Low power**: 30 fps when idle, full speed only while you touch it, 15 fps on low battery.

## Install

**The easy way:** open the [project page](https://atechsol.github.io/car-mode/) on your phone, or download
[`CarMode.apk`](https://github.com/Atechsol/car-mode/releases/latest/download/CarMode.apk) from the
[latest release](https://github.com/Atechsol/car-mode/releases/latest), open it, allow installs from your browser
when asked, and tap **Install**. Play Protect may say the app is unrecognised, because it isn't from the Play
Store; the whole source is here. Each release lists the file's SHA-256 so you can check the download
(`shasum -a 256 CarMode.apk`).

**Build it yourself:** you need the Android SDK build tools (platform 30, build-tools 30.0.3) and JDK 17. Then:

```sh
./build.sh                 # builds and signs CarMode.apk with a local debug key
# release key: KEYSTORE=/path/key.jks KEYSTORE_PASS=... ./build.sh
adb install -r CarMode.apk
```

First run, on the phone:

1. **Now playing**: Settings → Notifications → Device & app notifications (or the shortcut in Car Mode's
   settings) → allow **Car Mode**. This is how it reads the song and controls playback.
2. **One-tap split view** (optional): Settings → Accessibility → Installed apps → **Car Mode split view** → On.
   It only presses the system split-screen button. It does not read your screen.
3. Allow location (coarse) for the weather.

To start it automatically when the phone is plugged in, use Samsung **Modes and Routines**:
*If power is connected → open app Car Mode*.

## Settings

Tap the settings tile (or the picture button) in Car Mode to choose the background, the split-view background,
pick a photo, and jump to the system pages Car Mode relies on.

## Project layout

| File | What it does |
|---|---|
| `Scene.java` | The moving driving scene (parallax hills and trees, road, car, snow or leaves) |
| `CarView.java` | The whole UI, drawn on one canvas: glass panels, clock, controls, split panel |
| `MainActivity.java` | Launcher activity: battery, volume, weather, media session, theme, backgrounds |
| `SettingsActivity.java` | Car Launcher settings |
| `SplitService.java` | Accessibility service that presses the split-screen action |
| `MediaListener.java` | Empty notification listener that grants access to media sessions |

There is no Gradle and no dependency: `build.sh` calls `aapt2`, `javac`, `d8`, `zipalign` and `apksigner` directly.

## Credits

Built by **@buildingaleem**.

## Licence

The code is [MIT](LICENSE). The pictures in `assets/` (the car cut-outs and the split-view image) were supplied
by the author for this project and are **not** covered by the MIT licence. Replace them with your own images
if you redistribute the app.
