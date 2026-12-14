#!/usr/bin/env bash
set -euo pipefail
test -e /dev/kvm
sudo chmod 666 /dev/kvm
# Ignore unrelated vendor package repositories; these libraries are
# supplied by Ubuntu's official archive.
sudo apt-get update -o Dir::Etc::sourcelist=/etc/apt/sources.list.d/ubuntu.sources -o Dir::Etc::sourceparts=-
sudo apt-get install -y -o Dir::Etc::sourcelist=/etc/apt/sources.list.d/ubuntu.sources -o Dir::Etc::sourceparts=- libpulse0 libgl1 libegl1 libx11-6 libxkbcommon0 libnss3 libdbus-1-3 libxcb1 libxcomposite1 libxcursor1 libxi6 libxrandr2 libxtst6 libasound2t64
SDK="$ANDROID_HOME/cmdline-tools/latest/bin"
"$SDK/sdkmanager" "emulator" "platform-tools" "system-images;android-35;google_apis;x86_64"
export PATH="$ANDROID_HOME/platform-tools:$PATH"
test -x "$ANDROID_HOME/platform-tools/adb"
adb version
# Both avdmanager and emulator must resolve the same AVD location.
export ANDROID_SDK_ROOT="$ANDROID_HOME"
export ANDROID_USER_HOME="$RUNNER_TEMP/notes-android"
export ANDROID_EMULATOR_HOME="$ANDROID_USER_HOME"
export ANDROID_AVD_HOME="$ANDROID_USER_HOME/avd"
unset ANDROID_SDK_HOME || true
mkdir -p "$ANDROID_AVD_HOME"
printf 'no\n' | "$SDK/avdmanager" create avd --force -n notes-ci -k "system-images;android-35;google_apis;x86_64" -p "$ANDROID_AVD_HOME/notes-ci.avd"
test -s "$ANDROID_AVD_HOME/notes-ci.avd/config.ini"
if [[ ! -s "$ANDROID_AVD_HOME/notes-ci.ini" ]]; then
  # Explicit pointer to the verified configuration, not a fake AVD.
  printf 'avd.ini.encoding=UTF-8\npath=%s\npath.rel=avd/notes-ci.avd\ntarget=android-35\n' "$ANDROID_AVD_HOME/notes-ci.avd" > "$ANDROID_AVD_HOME/notes-ci.ini"
fi
"$SDK/avdmanager" list avd
"$ANDROID_HOME/emulator/emulator" -list-avds | grep -Fx notes-ci
export QT_QPA_PLATFORM=offscreen
ldd "$ANDROID_HOME/emulator/qemu/linux-x86_64/qemu-system-x86_64" > /tmp/emulator-libraries.log 2>&1 || true
# Bare qemu ldd cannot see the SDK-bundled libraries. The emulator
# launcher sets its own search paths; its version/accel checks are authoritative.
"$ANDROID_HOME/emulator/emulator" -version
"$ANDROID_HOME/emulator/emulator" -accel-check
adb start-server
"$ANDROID_HOME/emulator/emulator" -avd notes-ci -port 5554 -no-window -no-audio -no-snapshot -no-boot-anim -gpu swiftshader -accel on -memory 5120 -cores 2 -verbose > /tmp/notes-emulator.log 2>&1 &
EMULATOR_PID=$!
trap 'rc=$?; if [[ $rc != 0 ]]; then tail -n 150 /tmp/notes-emulator.log || true; adb devices -l || true; fi; adb -s emulator-5554 emu kill || true; kill "$EMULATOR_PID" 2>/dev/null || true' EXIT
export ANDROID_SERIAL=emulator-5554
for i in $(seq 1 180); do
  if ! kill -0 "$EMULATOR_PID" 2>/dev/null; then echo "Emulator exited before boot"; exit 1; fi
  if [[ "$(timeout 10 adb shell getprop sys.boot_completed 2>/dev/null | tr -d '\r' || true)" == "1" ]]; then break; fi
  sleep 3
done
test "$(adb shell getprop sys.boot_completed | tr -d '\r')" = "1"
adb install -t "$1"
adb install -t "$2"
# Test actual local model modules with Android networking disabled.
adb shell svc wifi disable
adb shell svc data disable
timeout 900 adb shell am instrument -w -e model "$3" hu.notesexport.pdf.fixed.debug.test/hu.notesexport.pdf.PackageSmokeRunner | tr -d '\r' | tee /tmp/device-smoke.log
grep -Fx "MODEL_WEBVIEW_SMOKE=PASS:$3" /tmp/device-smoke.log
if [[ "$3" == all-in-one ]]; then
  for check in APKG_DEVICE_SMOKE NATIVE_DEVICE_SMOKE MODEL_IMPORTS; do
    grep -Fx "$check=PASS" /tmp/device-smoke.log
  done
  for mode in semantic extractive texteller-direct; do
    grep -E "^MODEL_WEBVIEW_MS=$mode:[0-9]+$" /tmp/device-smoke.log
  done
  test "$(grep -c '^MODEL_WEBVIEW_MS=semantic:' /tmp/device-smoke.log)" = 2
fi
adb shell dumpsys meminfo hu.notesexport.pdf.fixed.debug > /tmp/model-device-memory.log || true
