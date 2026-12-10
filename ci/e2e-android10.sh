#!/usr/bin/env bash
# Runs inside the Android 10 (API 29, google_apis, x86_64) emulator job.
# Everything it learns is written to ./evidence (published to the ci-e2e branch).
set -u
OUT=evidence; mkdir -p "$OUT"
APKS=${APKS:-apks}
PKG=app.lucid.debloat
FAIL=0
note() { echo "$*" | tee -a "$OUT/SUMMARY.txt"; }
sh_() { adb shell "$@" | tr -d '\r'; }

adb wait-for-device
until [ "$(sh_ getprop sys.boot_completed)" = "1" ]; do sleep 2; done
adb shell input keyevent 82 >/dev/null 2>&1 || true

{
  echo "release=$(sh_ getprop ro.build.version.release)  sdk=$(sh_ getprop ro.build.version.sdk)"
  echo "model=$(sh_ getprop ro.product.model)  type=$(sh_ getprop ro.build.type)  tags=$(sh_ getprop ro.build.tags)"
  for p in ro.debuggable ro.secure ro.adb.secure service.adb.tcp.port persist.adb.tcp.port init.svc.adbd; do echo "$p='$(sh_ getprop $p)'"; done
  sh_ wm size; sh_ wm density
} > "$OUT/00-device.txt"
note "# Lucid on Android $(sh_ getprop ro.build.version.release) (API $(sh_ getprop ro.build.version.sdk)) emulator"
cat "$OUT/00-device.txt"
sh_ pm list packages -d | sort > "$OUT/pm-disabled-before.txt"

# ---------------------------------------------------------------- 1. release APK installs and launches
note ""; note "## 1. Install and launch the RELEASE APK"
adb install -r "$APKS/app-release-x86.apk" > "$OUT/01-install-release.txt" 2>&1
cat "$OUT/01-install-release.txt"
grep -q "Success" "$OUT/01-install-release.txt" && note "install: Success" || { note "install: FAILED"; FAIL=1; }
sh_ dumpsys package $PKG | grep -E "versionCode|versionName|minSdk|targetSdk|codePath|installerPackageName|pkgFlags" | head -12 > "$OUT/01-dumpsys-package.txt"
cat "$OUT/01-dumpsys-package.txt"

adb logcat -c
adb shell am start -W -n $PKG/.MainActivity > "$OUT/02-start.txt" 2>&1
cat "$OUT/02-start.txt" | grep -E "Status|Activity|TotalTime|WaitTime"
sleep 10
adb exec-out screencap -p > "$OUT/screen-1-apps.png"

W=$(sh_ wm size | grep -oE '[0-9]+x[0-9]+' | tail -1 | cut -dx -f1)
H=$(sh_ wm size | grep -oE '[0-9]+x[0-9]+' | tail -1 | cut -dx -f2)
D=$(sh_ wm density | grep -oE '[0-9]+' | tail -1)
dp() { echo $(( $1 * D / 160 )); }
Y=$(( H - $(dp 94) ))
X3=$(( W - $(dp 28) - (W - 2 * $(dp 28)) / 6 )); X2=$(( W / 2 ))
adb shell input tap $X3 $Y; sleep 3; adb exec-out screencap -p > "$OUT/screen-2-connect.png"
adb shell input tap $X2 $Y; sleep 3; adb exec-out screencap -p > "$OUT/screen-3-restore.png"

if [ -n "$(sh_ pidof $PKG)" ]; then note "release APK launched and is running (pid $(sh_ pidof $PKG))"; else note "release APK is NOT running after launch"; FAIL=1; fi
adb logcat -d -b crash > "$OUT/02-crash-buffer.txt" 2>&1
if grep -q "FATAL EXCEPTION" "$OUT/02-crash-buffer.txt"; then note "crash detected on launch"; FAIL=1; else note "no crash in the crash buffer"; fi
adb uninstall $PKG >/dev/null 2>&1

# ---------------------------------------------------------------- 2. phase 1: stock Android 10, no ADB activation
adb install -r -t "$APKS/app-debug.apk" > "$OUT/03-install-debug.txt" 2>&1
adb install -r -t "$APKS/app-debug-androidTest.apk" >> "$OUT/03-install-debug.txt" 2>&1
cat "$OUT/03-install-debug.txt"

run_phase() {  # name classes
  local name=$1 classes=$2
  adb logcat -c
  adb logcat -v time LucidEvidence:I LucidA11y:I LucidAdb:V System.err:W AndroidRuntime:E '*:S' > "$OUT/evidence-$name.log" &
  local lp=$!
  adb shell am instrument -w -r -e class "$classes" $PKG.test/androidx.test.runner.AndroidJUnitRunner > "$OUT/10-$name-instrument.txt" 2>&1
  sleep 2; kill $lp 2>/dev/null
  local ok bad
  ok=$(grep -c "^INSTRUMENTATION_STATUS_CODE: 0" "$OUT/10-$name-instrument.txt")
  bad=$(grep -cE "^INSTRUMENTATION_STATUS_CODE: -[12]" "$OUT/10-$name-instrument.txt")
  note "$name: passed=$ok failed=$bad"
  grep -E "^INSTRUMENTATION_STATUS: (class|test)=" "$OUT/10-$name-instrument.txt" | paste - - | sed 's/INSTRUMENTATION_STATUS: //g' >> "$OUT/SUMMARY.txt"
  if [ "$bad" != "0" ] || [ "$ok" = "0" ]; then FAIL=1; fi
  grep -E "stack=|shortMsg|Process crashed" "$OUT/10-$name-instrument.txt" | head -20 >> "$OUT/SUMMARY.txt"
}

note ""; note "## 2. Phase 1: stock Android 10, NOTHING activated (no PC, no ADB over TCP)"
run_phase phase1 app.lucid.debloat.ScannerTest,app.lucid.debloat.Android10ProbeTest,app.lucid.debloat.NoPcDisableTest,app.lucid.debloat.BatchViaViewModelTest
sh_ pm list packages -d | sort > "$OUT/pm-disabled-after-phase1.txt"
note "disabled-package diff after phase 1 (informational; the emulator itself disables hardware-less apps such as NFC):"
diff "$OUT/pm-disabled-before.txt" "$OUT/pm-disabled-after-phase1.txt" | sed 's/^/   /' | tee -a "$OUT/SUMMARY.txt" || true

# ---------------------------------------------------------------- 3. phase 2: the one-time computer step, then Lucid's ADB backend
note ""; note "## 3. Phase 2: Lucid's ADB backend (commands run with shell privileges; the TCP transport can't be tested in an emulator)"
adb tcpip 5555 > "$OUT/20-tcpip.txt" 2>&1; cat "$OUT/20-tcpip.txt"
for i in $(seq 1 40); do sleep 2; [ "$(sh_ echo ok 2>/dev/null)" = "ok" ] && break; done
echo "service.adb.tcp.port now: '$(sh_ getprop service.adb.tcp.port)'" | tee -a "$OUT/20-tcpip.txt"
{
  echo "ro.kernel.qemu='$(sh_ getprop ro.kernel.qemu)'  hardware='$(sh_ getprop ro.hardware)'"
  echo "LISTEN sockets on :15B3 (=5555) inside the guest:"
  sh_ "cat /proc/net/tcp /proc/net/tcp6" | awk '$4=="0A" {print}' | grep -i ":15B3" || echo "   (none: adbd in an emulator uses a QEMU pipe, not TCP; see AOSP transport_local.cpp use_qemu_goldfish)"
  echo "accessibility services Android sees for Lucid:"
  sh_ dumpsys accessibility | grep -i -A3 "lucid" | head -12
} | tee "$OUT/21-adbd-socket-check.txt"
run_phase phase2 app.lucid.debloat.AdbCommandsTest,app.lucid.debloat.AdbLoopbackProbeTest,app.lucid.debloat.AdbLoopbackTest
sh_ pm list packages -d | sort > "$OUT/pm-disabled-after-phase2.txt"
note "disabled-package diff after phase 2 (informational):"
diff "$OUT/pm-disabled-before.txt" "$OUT/pm-disabled-after-phase2.txt" | sed 's/^/   /' | tee -a "$OUT/SUMMARY.txt" || true

note ""; note "RESULT: $([ $FAIL = 0 ] && echo PASS || echo FAIL)"
exit $FAIL
