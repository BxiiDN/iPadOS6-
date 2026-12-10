#!/bin/bash
# The iPad (iPad17,3 / j820ap) hosted kernel for iPadOS 27.0.1 (24A446), on a GitHub runner:
#  1. both kernelcaches of 24A446 from Apple's server (iPhone18,2 v54, which OneiOS's records are of, and iPad17,3's),
#     decoded with oneios-tool image im4p; the v54 one checked against the SHA-256 OneiOS's profile pins;
#  2. every address-keyed record of OneiOS (pairs, stubs, reviewed, class layouts, AES, GPU, HID, network, display)
#     carried from v54 to ipad17 with oneios-tool prelink port, checked against the iPad kernelcache's bytes; the ported
#     records replace the v54 ones in this checkout (their file names stay, their content is the iPad's);
#  3. the hosted kernel built against them (original corecrypto only);
#  4. the kernel collection prelinked with the iPad kernelcache, audited (known-good pairs, stubs).
# Kept: xnu.macho (APSL/MIT), the ported records (addresses and names only), the port and audit reports, and the
# kernel.kc's SHA-256. kernel.kc itself holds Apple's kexts: it stays on the runner.
# usage: kernel/ipad-kernel-ci.sh ONEIOS OUT
set -euo pipefail
SRC=$(cd "$1" && pwd)
OUT=$(mkdir -p "$2" && cd "$2" && pwd)
HERE=$(cd "$(dirname "$0")" && pwd)
W=${RUNNER_TEMP:-/tmp}/ipad-kernel
mkdir -p "$W" "$OUT/records" "$OUT/reports"
cd "$SRC"
sh scripts/setup/get-references.sh NativeHidInput NativeMobileDisplay NativeAdreno NativeMetal AdrenoPM4 ArmSmmu4K XnuPrelink \
  IOHIDFamily ownervisor applebox droidvm-meta-repo OneiOS-A56 Jesvi-iOS
python3 "$HERE/../engine/oneios-ipad/apply.py" "$SRC"
cargo build --release --manifest-path tools/oneios-tool/Cargo.toml --target-dir tools/oneios-tool/target
T=$SRC/tools/oneios-tool/target/release/oneios-tool
export ONEIOS_TOOL=$T

echo "== 1. kernelcaches"
python3 "$HERE/fetch_member.py" iPhone18,2 27.0.1 kernelcache.release.v54 "$W/v54.im4p"
python3 "$HERE/fetch_member.py" iPad17,3 27.0.1 kernelcache.release.ipad17 "$W/ipad17.im4p"
"$T" image im4p "$W/v54.im4p" "$W/v54.macho"
"$T" image im4p "$W/ipad17.im4p" "$W/ipad17.macho"
PROFILE=kernel/unixnu/profiles/os/ios-27.0.1-24A446/profile.toml
want=$("$T" prelink pin "$PROFILE")
got=$(sha256sum "$W/v54.macho" | cut -d' ' -f1)
[ "$want" = "$got" ] || { echo "v54 kernelcache $got is not the one OneiOS pins ($want)"; exit 1; }
IPAD_SHA=$(sha256sum "$W/ipad17.macho" | cut -d' ' -f1)
echo "v54 $got (pinned) / ipad17 $IPAD_SHA ($(stat -c %s "$W/ipad17.macho") bytes)" | tee "$OUT/reports/kernelcaches.txt"

echo "== 2. records for ipad17"
P=kernel/prelink
H=kernel/patches/oneios-hosted
mkdir -p "$W/ported/$P/lead" "$W/ported/$P/user" "$W/ported/$H/aes" "$W/ported/$H/gpu" "$W/ported/$H/hid" "$W/ported/$H/net" "$W/ported/$H/display"
# 2a. Address-keyed records (lists of records): carried over and checked against ipad17's bytes.
args=()
for r in "$P/pairs-24A446.json" "$P/stubs-24A446.json" "$P/reviewed-24A446-v54.json" \
         "$P/lead/reviewed-lead-24A446-v54.json" "$P/user/reviewed-user-24A446-v54.json"; do
  args+=(--record "$r=$W/ported/$r")
done
"$T" prelink port --from "$W/v54.macho" --to "$W/ipad17.macho" "${args[@]}" \
  --map "$W/port-map.json" --report "$OUT/reports/port-report.json" 2>&1 | tee "$OUT/reports/port.log"
# 2b. Class layouts read again from ipad17 (the same commands that wrote 24A446's v54 files). The "linked" addresses
# need the collection slide; it is fixed by the link addresses (kernel 0xfffffff007004000, kernelcache
# 0xfffffe0007004000): 0x1f000000000, as in v54 and 24B156. Step 4 checks it against the real prelink report.
SLIDE=0x1f000000000
echo "{\"collection_slide\": \"$SLIDE\"}" > "$W/slide-report.json"
"$T" prelink classes --xnuprelink external/XnuPrelink --kernelcache "$W/ipad17.macho" --prelink-report "$W/slide-report.json" --out "$W/ported/$P/classes-24A446-v54.json" \
  IOAESAccelerator IOCryptoAccelerator IOMobileFramebufferLegacy IOHIDDevice IOSurface IOGPUDevice IOGPU AGXAccelerator \
  IOAcceleratorES IOGPUDeviceUserClient AGXDeviceUserClient 2>&1 | tee -a "$OUT/reports/port.log"
"$T" prelink classes --xnuprelink external/XnuPrelink --kernelcache "$W/ipad17.macho" --prelink-report "$W/slide-report.json" \
  --out "$W/ported/$H/aes/IOAESAccelerator-24A446-v54.json" IOAESAccelerator 2>&1 | tee -a "$OUT/reports/port.log"
"$T" prelink classes --xnuprelink external/XnuPrelink --kernelcache "$W/ipad17.macho" --prelink-report "$W/slide-report.json" \
  --out "$W/ported/$H/gpu/IOAcceleratorES-24A446-v54.json" IOAcceleratorES 2>&1 | tee -a "$OUT/reports/port.log"
# 2c. HID and network layouts read again from ipad17; the display from Droid-VM's own iPad fixture.
bash kernel/fetch.sh UniXNU-droidvm 2>&1 | tail -2 || true
"$T" kernel layout hid --kernelcache "$W/ipad17.macho" --prelink-report "$W/slide-report.json" --xnuprelink external/XnuPrelink \
  --out "$W/ported/$H/hid/IOHIDDevice-24A446-v54.json" 2>&1 | tee -a "$OUT/reports/port.log"
"$T" kernel layout net --kernelcache "$W/ipad17.macho" --prelink-report "$W/slide-report.json" --xnuprelink external/XnuPrelink \
  --out "$W/ported/$H/net/IONetworking-24A446-v54.json" 2>&1 | tee -a "$OUT/reports/port.log"
FIX=$(ls external/UniXNU-droidvm/ipados27/scripts/legacy-display-24A446.json out/kernel-hosted*/unixnu/feeds/*/ipados27/scripts/legacy-display-24A446.json 2>/dev/null | head -1 || true)
if [ -n "$FIX" ]; then
  "$T" kernel port-legacy-display --kernelcache "$W/ipad17.macho" --fixture "$FIX" \
    --classes "$W/ported/$P/classes-24A446-v54.json" --out "$W/ported/$H/display/legacy-display-24A446-v54.json" 2>&1 | tee -a "$OUT/reports/port.log"
else
  echo "Droid-VM's iPad display fixture not found: display record not made" | tee -a "$OUT/reports/port.log"
fi
# The ported records take the v54 files' places; the kernel profile pins the iPad kernelcache.
(cd "$W/ported" && find . -name '*.json' -print) | while read -r f; do
  cp "$W/ported/$f" "$f"
  mkdir -p "$OUT/records/$(dirname "$f")"; cp "$W/ported/$f" "$OUT/records/$f"
done
sed -i "s/^kernelcache_sha256 *=.*/kernelcache_sha256 = \"$IPAD_SHA\"/" "$PROFILE"
grep -n kernelcache_sha256 "$PROFILE"

echo "== 3. hosted kernel against the iPad records"
env HOSTED_OUT=ipad ONEIOS_OS_PROFILE=ios-27.0.1-24A446 ONEIOS_CRYPTO=original bash kernel/build-hosted.sh
K=out/kernel/current-hosted-ipad
cp "$K/xnu.macho" "$K/xnu.macho.build.json" "$OUT/"

echo "== 4. prelink with the iPad kernelcache"
prelink() {
  env BUILD=24A446 KERNEL="$SRC/$K/xnu.macho" KERNELCACHE="$W/ipad17.macho" bash kernel/prelink/build.sh 2>&1 | tee "$OUT/reports/prelink$1.log"
  return "${PIPESTATUS[0]}"
}
set +e
prelink ""
rc=$?
if [ "$rc" != 0 ] && python3 "$HERE/ipad_review.py" "$SRC" "$OUT/reports/prelink.log" | tee "$OUT/reports/review.log"; then
  cp kernel/prelink/pairs-24A446.json kernel/prelink/stubs-24A446.json "$OUT/records/kernel/prelink/"
  prelink "-2"
  rc=$?
fi
set -e
KC=out/kernel/24A446
for f in kernel.kc.build.json kernel.kc.binds.json kernel.kc.prelink.json; do [ -f "$KC/$f" ] && cp "$KC/$f" "$OUT/reports/"; done
if [ -f "$KC/kernel.kc.prelink.json" ]; then
  real=$(python3 -c "import json,sys; print(json.load(open(sys.argv[1]))['collection_slide'])" "$KC/kernel.kc.prelink.json")
  echo "collection slide: assumed $SLIDE, prelink report $real" | tee -a "$OUT/reports/prelink.log"
  [ "$((real))" = "$((SLIDE))" ] || { echo "the slide differs: the class records' linked addresses are wrong"; exit 1; }
fi
[ -f "$KC/kernel.kc" ] && sha256sum "$KC/kernel.kc" | tee "$OUT/reports/kernel.kc.sha256"
echo "prelink exit $rc" | tee -a "$OUT/reports/prelink.log"
[ "$rc" = 0 ] || exit $rc

echo "== 5. the kernel kit for the tablet's own prelink (no Apple file in it)"
KIT=$W/kit
rm -rf "$KIT"; mkdir -p "$KIT/match"
cp "$SRC/$K/xnu.macho" "$KIT/xnu.macho"
cp "$PROFILE" "$KIT/profile.toml"
cp kernel/prelink/reviewed-24A446-v54.json "$KIT/reviewed.json"
cp kernel/prelink/lead/reviewed-lead-24A446-v54.json "$KIT/lead.json"
cp kernel/prelink/user/reviewed-user-24A446-v54.json "$KIT/user.json"
cp kernel/prelink/pairs-24A446.json "$KIT/pairs.json"
cp kernel/prelink/stubs-24A446.json "$KIT/stubs.json"
cp -r external/XnuPrelink/fixtures "$KIT/match/"
mkdir -p "$KIT/licenses"
cp LICENSE "$KIT/licenses/OneiOS-MIT.txt"; cp external/XnuPrelink/LICENSE "$KIT/licenses/XnuPrelink-BSD-2-Clause-Patent.txt"
cat > "$KIT/README.txt" <<TXT
iPadOS6 kernel kit: iPadOS 27.0.1 (24A446), iPad17,3 / j820ap, hosted XNU (OneiOS).
xnu.macho: Apple's open-source XNU (APSL 2.0) with UniXNU/Droid-VM and OneiOS patches, original corecrypto only.
The JSON files hold addresses and names of the iPad kernelcache, no Apple code (OneiOS commits files of this kind).
match/fixtures: XnuPrelink's reviewed fixtures (BSD-2-Clause-Patent).
The tablet fetches kernelcache.release.ipad17 from Apple itself and runs oneios-tool prelink build with these files.
TXT
KCSHA=$(sha256sum "$KC/kernel.kc" | cut -d' ' -f1)
python3 - "$KIT" "$IPAD_SHA" "$KCSHA" "$(git rev-parse HEAD)" "$(git -C external/XnuPrelink rev-parse HEAD)" <<'PY'
import hashlib, json, os, sys
kit, ipad, kc, oneios, xp = sys.argv[1:6]
files = {}
for d, _, fs in os.walk(kit):
    for f in fs:
        p = os.path.join(d, f); rel = os.path.relpath(p, kit)
        files[rel] = {"bytes": os.path.getsize(p), "sha256": hashlib.sha256(open(p, "rb").read()).hexdigest()}
json.dump({"format": 1, "build": "24A446", "version": "27.0.1", "device": "iPad17,3", "board": "j820ap",
           "kernelcache": {"member": "kernelcache.release.ipad17", "decodedSha256": ipad},
           "collectionSha256": kc, "oneios": oneios, "xnuprelink": xp, "files": files},
          open(os.path.join(kit, "kit.json"), "w"), indent=1)
PY
(cd "$KIT" && zip -qr -X "$OUT/ipados6-kernel-kit-24A446-j820ap.zip" .)
sha256sum "$OUT/ipados6-kernel-kit-24A446-j820ap.zip" | tee "$OUT/kernel-kit.sha256"
echo "kernel.kc made on the runner: $KCSHA (the tablet's prelink from this kit should give the same bytes)"
