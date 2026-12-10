# Lucid on Android 10 without a computer

**Verdict.** On an unrooted Android 10 phone, no app can run privileged package commands without a one-time outside
step. That is a property of Android's security model, not of Lucid, and I verified it (below). What *is* possible,
and what this branch implements, is the strongest legitimate alternative: Lucid operates Android's own
**Settings → App info → Disable / Enable** buttons for you through an accessibility service. It works with no
computer, no second phone, no root, no Wireless Debugging and no ADB activation.

| | Android 10, nothing else | Android 10 + `adb tcpip` once from a computer | Android 11+ paired via Wireless debugging |
|---|---|---|---|
| Identify bloat (enumerate, rate, protect) | yes | yes | yes |
| **Disable** apps | **yes** (via Settings automation) | yes | yes |
| **Bring back** disabled apps | **yes** | yes | yes |
| **Remove** (`pm uninstall --user 0`) | **no** | yes | yes |
| Restore *removed* apps (`install-existing`) | **no** | yes | yes |
| Batch operations | yes | yes | yes |

Limits of the no-computer route: Android greys out Disable for some apps (it refuses them for everyone, e.g.
`com.android.egg` and `com.android.traceur` in the Android 10 image I tested), and Lucid reports those as
"Android doesn't let you disable this app" instead of forcing anything. ADB is strictly more capable: with shell
privileges `pm disable-user` succeeds on those same apps.

## What I investigated, and what I found

Everything marked *source* was checked in the AOSP `android-10.0.0_r1` tree; everything marked *measured* was run on
a real Android 10 system image (see Evidence).

| Mechanism | Finding |
|---|---|
| Wireless Debugging / TLS pairing | Absent in Android 10. *source:* `Settings.Global.ADB_WIFI_ENABLED` does not exist in 10 (present in 11); `adb/tls/*`, `adb_wifi.cpp` and the pairing code only exist from 11. *measured:* `adb_wifi_enabled` is `null`. |
| adbd on TCP (the localhost route) | adbd only listens on TCP when `service.adb.tcp.port` / `persist.adb.tcp.port` is set, which needs shell or root. *source:* `adb/daemon/main.cpp`. *measured:* no listener on 127.0.0.1:5555–5585; `setprop service.adb.tcp.port 5555` from an app has no effect. |
| PackageManager API | `setApplicationEnabledSetting` on another app → `SecurityException: Attempt to change component state`. `CHANGE_COMPONENT_ENABLED_STATE` and `DELETE_PACKAGES` are `signature\|privileged`, so an ordinary app cannot hold them. *measured.* |
| Binder / system services directly | Reaching `IPackageManager` via `ServiceManager` works through hidden-API reflection, but the call is denied by system_server with the same `SecurityException`. *measured.* |
| PackageInstaller uninstall | `SecurityException: Neither user … nor current process has android.permission.REQUEST_DELETE_PACKAGES`; even with that permission it only opens a user-confirmation dialog and cannot remove a non-updated system app. *measured, source.* |
| `pm` as the app's own uid | `Security exception: Attempt to change component state`. *measured.* |
| Device owner / profile owner | `setApplicationHidden` without ownership → `SecurityException: No active admin`. Provisioning a device owner needs ADB (`dpm set-device-owner`) or a factory reset plus a QR/NFC provisioning screen shown by *another device*. A work profile only manages its own copy of apps, not the main profile. |
| Shizuku | Its own documentation says the server must be started with root or ADB. On Android 10 that means a computer. No authorised no-computer activation exists, so I did not integrate it: it would add a dependency and code that cannot work for this use case. |
| OEM debug menus (Realme/ColorOS, MediaTek engineering mode) | I know of none that expose package management; I could not test a Realme phone here, so this is unverified. |
| Settings → App info → Disable | **Works.** *source:* AOSP Settings shows a Disable button for non-core system apps, with a "Disable app" confirmation. *measured:* automated successfully (below). |

## How the new mode works

- `automation/LucidAccessibilityService` is an accessibility service restricted to the Settings app and the system
  package installer (`android:packageNames`). It handles one job at a time: wait for the app's info page, tap
  Disable (or Enable), confirm the dialog, go back to Lucid.
- It never acts on a page it can't positively identify: the app's label must appear as whole words on the page
  (unit-tested; this check caught a real bug during development: "mail" matched inside "Email settings").
- Button and dialog words are read from the phone's own Settings string resources (so they match the phone's
  language), with English fallbacks.
- **Lucid never trusts the tapping.** After each job it asks PackageManager for the real state, and only that decides
  success or failure.
- `BackendPlanner` routes each batch: ADB if connected, else the helper for disable/enable, else it explains what is
  needed. Removing with only the helper on offers "Disable instead".
- The existing ADB backend, glass UI and ratings are unchanged. The Connect tab gained a "No computer needed" card;
  everything else looks the same.
- Extras: Restore now lists only apps a user disabled or removed (not apps the phone ships disabled); the screen
  refreshes when you return from Settings; the launch-time ADB attempt no longer shows an error; the status pill says
  "Helper on" when the helper is ready; unnecessary merged permissions (`READ_PHONE_STATE`, storage) were stripped.

## Install and try it on an Android 10 phone (no computer)

1. Download `Lucid-Debloater.apk` from the latest **pre-release** of this repo and install it (allow installs from
   your browser or file manager when asked). It is signed with the same key as v1.0.x, so it updates in place.
2. Open Lucid → **Connect** tab → **Turn it on**. In Accessibility settings, find **Lucid** (usually under
   *Downloaded services*; on some phones *Additional settings → Accessibility*), switch it on and accept the prompt.
3. Back in Lucid, the status pill reads **Helper on**. Go to **Apps**, leave *Known bloat* selected, pick **one safe
   app first**, tap **Disable**, and confirm.
4. Watch Settings open and Lucid tap Disable (about 3 seconds per app). Keep your hands off the screen until the
   result card appears; **Stop** cancels. Check the app is gone from your launcher.
5. **Restore** tab → select it → **Bring back** to undo.

If an app fails, the result card says why: "Android doesn't let you disable this app" (the phone refuses), "Couldn't
find a Disable button…" (this phone's App info page is laid out differently), or "Timed out". Please report which
phone/ROM and the message.

## Evidence

All of this ran in CI on GitHub Actions (workflow `build.yml`); raw files are in `docs/evidence/`.

- **Commit** `da5191c`, CI run 9: build ✔, unit tests ✔, Android 10 emulator tests ✔, release published ✔.
- **Unit tests (JVM): 15/15 pass** (`docs/evidence/build/unit-tests.txt`): rating lookup, backend planning, label matching.
- **Android 10 (API 29, google_apis x86_64) emulator**, `docs/evidence/emulator/`:
  - Release APK installs (`Success`), `minSdk=26 targetSdk=34`, launches, no crash; screenshots included.
  - **Phase 1, stock Android 10, nothing activated: 13/13 pass** — scanning/protection (3), privilege probes (8),
    accessibility disable/enable (1), batch through the ViewModel (1).
  - Accessibility disable: `com.android.bips` and `com.android.htmlviewer` disabled in ≈3 s each, confirmed by
    PackageManager **and** an independent `pm list packages -d`; both re-enabled; `egg`/`traceur` correctly refused.
  - Batch via the ViewModel, 4 apps: `succeeded=2 of 4`, the 2 refusals reported with reasons, list matched reality,
    then Bring back `succeeded=2 of 2`, nothing left disabled.
  - **Phase 2, ADB backend commands:** `pm disable-user`, `pm enable`, `pm uninstall -k --user 0`,
    `pm install-existing --user 0` all succeed on Android 10 and Lucid parses their replies correctly; a missing
    package (`Failure [not installed for 0]`) and a malformed name are rejected.
- **Release APK inspection** (`docs/evidence/build/apk-inspection.txt`): package `app.lucid.debloat`, v1.1.0 (code 2),
  minSdk 26, targetSdk 34, ARM (`arm64-v8a`, `armeabi-v7a`), v2-signed; the published asset's SHA-256 equals the inspected file.

## What could not be verified (be sceptical of these)

- **No physical phone, and no Realme UI.** Tests ran on stock-like AOSP Settings in an emulator. Realme UI 1.0's App
  info page and dialogs may differ; if they do, Lucid fails safely with a message instead of tapping blindly.
- **The production ARM APK was never executed.** The emulator CPU is x86_64, so CI runs a build of the *same code*
  with x86_64 native libraries added (`-PwithX86=true`). The ARM APK itself was inspected (identity, SDK levels,
  signature, libraries) but not run.
- **The ADB-over-TCP transport on Android 10 is untested.** Inside an emulator adbd uses a QEMU pipe, not TCP
  (`use_qemu_goldfish()` in `transport_local.cpp`; measured: connection refused), so no emulator can exercise it. Only
  the commands/parsing were tested (with shell privileges); the transport relies on libadb-android, which is
  also what App Manager uses.
- **Turning the helper on through the Settings UI** was done with `settings put` by the test harness, standing in for
  the toggle. The helper registration itself is confirmed by `dumpsys accessibility`.
- **Updated system apps** ("uninstall updates first") are implemented but no app in the test image exercised that path.
- Languages other than English are untested (labels come from the Settings resources, which should localise).
- Cosmetic: the Restore header reads "1 apps" for a single app.

## Reproduce

`.github/workflows/build.yml` builds, runs unit tests, builds the test APKs, starts an Android 10 emulator and runs
`ci/e2e-android10.sh`. A release is published only if everything passes. The baseline before this work is the tag
`baseline-v1.0.3`.
