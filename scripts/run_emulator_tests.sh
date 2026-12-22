#!/usr/bin/env bash
set -euo pipefail

mkdir -p reports

echo "=== Checking packaged x86_64 native binaries ==="
for p in \
  engine/amneziawg/src/main/jniLibs/x86_64/libawg-go.so \
  engine/xray/src/main/jniLibs/x86_64/libxray_bin.so \
  engine/arman/src/main/jniLibs/x86_64/libarman_bin.so \
  engine/openvpn/src/main/jniLibs/x86_64/libvega_openvpn3.so \
  engine/tunbridge/src/main/jniLibs/x86_64/libhev-socks5-tunnel.so \
  engine/singbox/libs/libbox.aar; do
  if [ -e "$p" ]; then
    echo "  [OK] $p ($(du -h "$p" | cut -f1))"
  else
    echo "  [MISSING] $p"
  fi
done

echo "=== Running :app:connectedDebugAndroidTest on KVM Emulator (API 34 x86_64) ==="
adb logcat -c || true

TEST_EXIT=0
chmod +x ./gradlew
./gradlew :app:connectedDebugAndroidTest --stacktrace 2>&1 | tee reports/ci_emulator_tests.log || TEST_EXIT=$?

echo "=== Capturing diagnostic dumps (non-fatal) ==="
adb shell dumpsys meminfo com.vegavpn.android.debug > reports/emulator_meminfo.txt 2>&1 || true
adb shell dumpsys gfxinfo com.vegavpn.android.debug > reports/emulator_gfxinfo.txt 2>&1 || true
adb logcat -d -t 500 > reports/emulator_logcat.txt 2>&1 || true

exit "$TEST_EXIT"
