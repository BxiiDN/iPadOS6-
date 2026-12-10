#!/bin/bash
# A boot of iPadOS 27.0.1 (24A446, iPad17,3) under the hosted XNU engine on an arm64 GitHub runner, before the tablet:
# the image set made by kernel/ipad-image-ci.sh (the tablet's own steps), then OneiOS's xnuhost (with iPadOS6's changes)
# in bench mode, no display, non-pac-emu=1: the 1:1 ARMv8.0 rewrite of PAC instructions that the Xiaomi Pad 6 (no PAC)
# needs is forced on here too, so the same path runs. The log is scanned for the boot's stages; nothing of Apple's is kept.
# usage: kernel/ipad-boot-ci.sh ONEIOS OUT        env: BOOT_SECONDS (default 1500)
set -uo pipefail
SRC=$(cd "$1" && pwd)
OUT=$(mkdir -p "$2" && cd "$2" && pwd)
REPO=$(cd "$(dirname "$0")/.." && pwd)
BOOT_SECONDS=${BOOT_SECONDS:-1500}
# the folder with the most room
W=$(df --output=avail,target -B1 / /mnt "${RUNNER_TEMP:-/tmp}" 2>/dev/null | tail -n +2 | sort -rn | head -1 | awk '{print $2}')/ipad-boot
sudo mkdir -p "$W" && sudo chown "$(id -u):$(id -g)" "$W"
df -h / /mnt "$W" 2>/dev/null | tee "$OUT/disk.txt"

KEEP_SET=1 bash "$REPO/kernel/ipad-image-ci.sh" "$SRC" "$OUT/image" "$W" || exit 1
SET=$W/set

echo "== xnuhost"
# XNUHOST: the APK's own engine (Build APK's unstripped static xnuhost for Android, which runs on this arm64 Linux too:
# engine/check-arm64.sh); else one built here for aarch64-linux-gnu.
if [ -n "${XNUHOST:-}" ] && [ -x "$XNUHOST" ]; then
  X=$XNUHOST
else
  if [ -z "${NDK:-}" ]; then
    command -v llvm-readelf >/dev/null || sudo apt-get install -y -qq llvm >/dev/null
    NDK=$W/ndk-tools; mkdir -p "$NDK/toolchains/llvm/prebuilt/linux-x86_64/bin"
    for t in llvm-readelf llvm-nm llvm-objcopy llvm-strip; do
      ln -sf "$(command -v $t || ls /usr/bin/$t-* | sort -V | tail -1)" "$NDK/toolchains/llvm/prebuilt/linux-x86_64/bin/$t"
    done
    export NDK
  fi
  (cd "$SRC/runtime" && cargo build --release -p xnuhost --bin xnuhost) || exit 1
  X=$SRC/runtime/target/release/xnuhost
fi
echo "xnuhost: $X ($(file -b "$X" | cut -c1-80))" | tee "$OUT/xnuhost.txt"
"$X" --selftest 2>&1 | tail -5 | tee "$OUT/selftest.txt"
sudo sysctl -w vm.max_map_count=1048576 >/dev/null || true
sudo sysctl -w kernel.apparmor_restrict_unprivileged_userns=0 >/dev/null 2>&1 || true

# boot MODE: one boot with non-pac-emu=MODE (auto: this runner's own PAC; 1: the Pad 6's path, PAC rewritten to
# ARMv8.0), from a fresh Data store, logged to OUT/boot-MODE.log; the stages found go to OUT/stages-MODE.txt.
boot() {
  local mode=$1 limit=$2; shift 2
  echo "== boot non-pac-emu=$mode $* ($limit s at most)"
  rm -rf "$W/data" "$W/session"; mkdir -p "$W/data" "$W/session"
  local LOG=$OUT/boot-$mode.log
  # The app's paths (LiveInput, MotionFeed): the input script's axes then `follow`, and the motion FIFO
  local S=$W/session
  printf 'abs 47 0 9\nabs 57 0 65535\nabs 53 0 1799 12\nabs 54 0 2879 12\nabs 48 0 255\nabs 58 0 255\npen-abs 0 0 1799 12\npen-abs 1 0 2879 12\npen-abs 24 0 4095\npen-abs 25 0 255\nready\nfollow\n' > "$S/input.txt"
  mkfifo "$S/input.txt.live" "$S/motion.live"
  exec 7<>"$S/input.txt.live" 8<>"$S/motion.live"
  ( while sleep 0.05; do echo "m 0.1000 9.7000 0.4000 0.00100 -0.00200 0.00050" >&8 || break; done ) &
  local FEED=$!
  ONEIOS_APP_MOTION="$S/motion.live" "$X" --mode bench --image "$SET" --data "$W/data" --session "$W/session" --cpus 4 --ram 4G \
    --display none --no-input --set host-device=none --set non-pac-emu=$mode --set ram-giveback=1 --input-script "$S/input.txt" --set pen=auto \
    "$@" > "$LOG" 2>&1 &
  local PID=$! t=0 reached=""
  while kill -0 $PID 2>/dev/null && [ $t -lt "$limit" ]; do
    sleep 15; t=$((t + 15))
    if [ -z "$reached" ] && grep -qE "guest ready: first frame|display: first frame" "$LOG"; then reached="first frame at ${t}s"; [ "${RUN_ON:-0}" = 1 ] || { sleep 90; break; }; fi
    if grep -qE "guest +panic\(|xnuhost I guest panic|xnuhost I stopping" "$LOG"; then reached="${reached:+$reached, then }panic"; sleep 5; break; fi
  done
  # a tap in the middle of the panel, then a two-finger touch, through the live input FIFO
  printf 'ev 3 47 0\nev 3 57 1\nev 3 53 900\nev 3 54 1440\nev 3 58 80\nev 1 330 1\nsyn\nev 3 47 0\nev 3 57 4294967295\nev 1 330 0\nsyn\n' >&7
  sleep 2
  if kill -0 $PID 2>/dev/null; then
    kill -TERM "$(cat "$W/session/xnuhost.pid" 2>/dev/null || echo $PID)" 2>/dev/null; sleep 10; kill -KILL $PID 2>/dev/null
  fi
  wait $PID 2>/dev/null
  kill $FEED 2>/dev/null; exec 7>&- 8>&-
  echo "app paths: $(grep -cE 'input live: (following|first line)' "$LOG") live-input lines, $(grep -cE 'sensors: (motion from the app|app motion: first frame)' "$LOG") app-motion lines" | tee -a "$OUT/result.txt"
  grep -E "input live:|sensors: (motion from the app|app motion)|sensors: off|pen:" "$LOG" | head -8 | cut -c1-220
  echo "non-pac-emu=$mode: stopped after ${t}s (${reached:-time})" | tee -a "$OUT/result.txt"
  python3 - "$LOG" "$OUT/stages-$mode.txt" <<'PY'
import re, sys
log = open(sys.argv[1], errors="replace").read().splitlines()
stages = [
    ("kernel", r"guest .*Darwin Kernel Version"),
    ("non-pac-emu", r"non-pac-emu: on"),
    ("Data volume", r"OneiOS Data"),
    ("Data seed", r"(seed|\.oneios-seed)"),
    ("launchd", r"launchd\[1\]|launchd: |exec.*launchd"),
    ("backboardd", r"backboardd\[\d+\]"),
    ("SpringBoard", r"SpringBoard\[\d+\]"),
    ("Setup Assistant", r"(Setup|Purple)Buddy"),
    ("first frame", r"(guest ready|display): first frame"),
    ("panic", r"guest +panic\(|guest panic:"),
]
out = []
for name, rx in stages:
    hit = next(((i, l) for i, l in enumerate(log) if re.search(rx, l)), None)
    out.append(f"{name:16} {'line %d: %s' % (hit[0] + 1, hit[1][:220]) if hit else '-'}")
import collections
crashed = collections.Counter(m.group(1) for l in log for m in [re.search(r"(?:crashed: |\[)([A-Za-z0-9_.-]+)(?:\. Too many|: killed\]| exiting with signal)", l)] if m)
procs = collections.Counter(m for l in log for m in re.findall(r"([A-Za-z][A-Za-z0-9_.]{2,30})\[\d+\] \d+%", l))
out.append("crashes/kills: " + (", ".join(f"{k} {v}" for k, v in crashed.most_common(15)) or "none"))
out.append("busiest processes seen: " + ", ".join(f"{k}" for k, _ in procs.most_common(25)))
open(sys.argv[2], "w").write("\n".join(out) + "\n")
print("\n".join(out))
PY
  echo "-- the guest's last lines (non-pac-emu=$mode)"
  grep -E "guest|xnuhost E|tasks: pid" "$LOG" | grep -vE "oneios-(wired|mem|pressure)" | tail -150 | cut -c1-300
}
[ "${BOOT_AUTO:-1}" = 1 ] && boot auto 600
# The Pad 6's path: PAC instructions rewritten to ARMv8.0 (non-pac-emu=1) and iOS user space without pointer
# authentication (OneiOS hosted 0027: automatic on the Pad 6, whose user addresses are 39 bits and which has no PAC
# keys; asked for here with oneios-user-pac=0, as this runner's CPU would otherwise sign pointers in hardware).
RUN_ON=1 boot 1 "$BOOT_SECONDS" --set "boot-args-add=oneios-user-pac=0 sheng-exc-name=newfs_apfs,launchd,SpringBoard,backboardd"
rm -rf "${W:?}"/* 2>/dev/null || true
