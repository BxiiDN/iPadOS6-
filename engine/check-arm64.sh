#!/bin/bash
# Integration test of the engine on a real arm64 Linux kernel (GitHub's arm64 runner), no emulation:
# xnuhost --selftest, then the test kernel's boot (the same boot the APK runs on the tablet), then ram=auto.
# usage: engine/check-arm64.sh ENGINE_OUT
set -u
E=$1
X=$E/debug/xnuhost
IMG=$E/assets/engine/testimage
W=$(mktemp -d)
chmod +x "$X"
fail=0
echo "== xnuhost --selftest"
timeout 60 "$X" --selftest 2>&1 | tee "$W/selftest.log"; echo "exit ${PIPESTATUS[0]}"
echo "== test kernel boot (3 CPUs, 256 MiB)"
mkdir -p "$W/data"
timeout 60 "$X" --mode bench --image "$IMG" --data "$W/data" --display none --no-input --width 64 --height 64 \
  --cpus 3 --ram 256M --set ram-giveback=1 > "$W/boot.log" 2>&1
code=$?
tail -40 "$W/boot.log"
echo "exit $code"
grep -q 'TESTKERNEL: all passed' "$W/boot.log" || { echo "FAIL: the test kernel did not pass"; fail=1; }
echo "== test kernel restart loop (in-place restarts, exit 3)"
rm -f "$W/data/data.img"
timeout 60 "$X" --mode bench --image "$IMG" --data "$W/data" --display none --no-input --width 64 --height 64 \
  --cpus 1 --ram 256M --boot-args testkernel-restart > "$W/restart.log" 2>&1
code=$?
starts=$(grep -c 'TESTKERNEL: restart' "$W/restart.log")
echo "exit $code, starts $starts"
[ "$code" = 3 ] && [ "$starts" = 9 ] || { echo "FAIL: restart loop"; fail=1; }
echo "== oneios-tool (Android build) runs on arm64"
OT=$E/jniLibs/arm64-v8a/liboneiostool.so
chmod +x "$OT"
"$OT" image aea-decrypt --help > "$W/ot.log" 2>&1 && grep -q "aea-decrypt" "$W/ot.log" && echo "oneios-tool: ok" || { cat "$W/ot.log"; echo "FAIL: oneios-tool"; fail=1; }
exit $fail
