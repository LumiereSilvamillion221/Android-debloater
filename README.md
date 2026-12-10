# Lucid

Remove bloatware system apps on Android, **without root and without Shizuku**.

Lucid runs an ADB client on the phone itself and talks to the phone's own ADB service, so there is no computer in the loop once it's set up.

- **No computer at all (works on Android 10):** turn on Lucid's accessibility helper and it disables and re-enables
  apps by tapping Settings → App info for you. See [docs/ANDROID10.md](docs/ANDROID10.md).
- **Full removal:** needs the ADB link. Android 11 and newer: pair once through Wireless debugging. Android 10 and
  older: switch ADB to network mode once from a computer (`adb tcpip 5555`), then Lucid connects locally.

Removal uses `pm uninstall -k --user 0`, which hides an app for your user only. The system copy stays on the phone, so everything can be restored from the Restore tab, and a factory reset brings everything back.

## Build

Pushes to `main` build a signed APK on GitHub Actions and attach it to a release. To build locally you need JDK 17, the Android SDK and Gradle 8.10:

```
gradle :app:assembleRelease
```

The signing key in `app/lucid.jks` is a personal sideloading key committed on purpose so updates install over earlier builds.

## Credits

- [libadb-android](https://github.com/MuntashirAkon/libadb-android) by Muntashir Al-Islam (GPL-3.0-or-later or Apache-2.0)
- [Sora](https://github.com/sora-xor/sora-font) typeface, SIL Open Font License (see `branding/Sora-OFL.txt`)

Licensed under GPL-3.0.
