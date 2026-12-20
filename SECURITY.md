# Security

## Reporting a problem

Please report security issues privately through GitHub: **Security → Report a vulnerability** on
https://github.com/Atechsol/car-mode. If that option is not shown, open an issue that says you have a security
report, without the details, and a private channel will be arranged.

## What Car Mode can and cannot do

- **Network:** one HTTPS request to `api.open-meteo.com` for the weather. It sends your location rounded to about
  1 km, follows no redirects and accepts a reply of at most 32 KB. Plain-HTTP traffic is switched off in the manifest.
- **Permissions:** `INTERNET`, `ACCESS_COARSE_LOCATION` (weather only) and `KILL_BACKGROUND_PROCESSES` (closing Maps and
  YouTube Music when you leave the car, two fixed package names).
- **Notification access:** lets it read media sessions and Google Maps' navigation notification. Notifications from
  every other app are ignored. Nothing is stored or sent.
- **Accessibility service:** presses the system split-screen and Home buttons and watches the charger and tilt sensor.
  It does not request screen content and subscribes to no accessibility events.
- **Storage:** settings and the wallpaper stay in the app's private storage. Backups are off.
- **Exported components:** the launcher activity ignores any intent data or extras sent to it. The two services can
  only be bound by the system.
- **No analytics, no ads, no accounts, no third-party libraries.**

## Releases

Every release is signed with the same key and lists its SHA-256 on the release page. Check it before installing:
`shasum -a 256 CarMode.apk`. Only install the file from this repository's Releases page.
