#!/bin/bash
# The iPadOS 27.0.1 (24A446) iPad17,3 image set, made on a GitHub runner the way the tablet makes it:
#  1. oneios-tool (with engine/oneios-ipad/apply.py) compares profiles/ipados-27.0.1-iPad17,3.toml with Apple's IPSW
#     (directory and BuildManifest) and fetches its 13 members from Apple's server (HTTP ranges);
#  2. the kernel: the kit of the release named by KIT_TAG, the IPSW's kernelcache decoded, oneios-tool prelink build
#     exactly as the app's KernelPrep runs it; kernel.kc must be the kit's collectionSha256;
#  3. oneios-tool image build --no-fetch --kernel-kc: the AEA images decrypted (the key from Apple's key service), the
#     volumes placed, /private/var copied with the tool's APFS reader, the root tweaks with the iPad17,3 device profile,
#     the Data seed, the manifest and a full verify;
#  4. identity.adt: the IPSW's DeviceTree.j820ap decoded (xnuhost takes model, target-type, board and /product from it).
# Kept: the pins (sizes and SHA-256), manifest.json, inputs.json, the tweaks' record and the logs. Every Apple file
# stays on the runner (WORK) and is removed by the runner.
# usage: kernel/ipad-image-ci.sh ONEIOS OUT [WORK]     env: KIT_TAG (default v0.3.0-native), KEEP_SET=1 keeps WORK/set
set -euo pipefail
SRC=$(cd "$1" && pwd)
OUT=$(mkdir -p "$2" && cd "$2" && pwd)
W=${3:-${RUNNER_TEMP:-/tmp}/ipad-image}
REPO=$(cd "$(dirname "$0")/.." && pwd)
PROFILE=$REPO/profiles/ipados-27.0.1-iPad17,3.toml
KIT_TAG=${KIT_TAG:-v0.3.0-native}
mkdir -p "$W"
df -h "$W" | tee "$OUT/disk.txt"

T=${ONEIOS_TOOL:-}
if [ -z "$T" ]; then
  python3 "$REPO/engine/oneios-ipad/apply.py" "$SRC"
  cargo build --release --manifest-path "$SRC/tools/oneios-tool/Cargo.toml" --target-dir "$SRC/tools/oneios-tool/target"
  T=$SRC/tools/oneios-tool/target/release/oneios-tool
fi

echo "== 1. the IPSW's members"
"$T" image check-ipsw "$PROFILE" 2>&1 | tee "$OUT/check-ipsw.txt"
IN=$W/inputs
"$T" image fetch "$PROFILE" "$IN" -j 8 2>&1 | grep -v '% (' | tee "$OUT/fetch.txt"
cp "$IN/inputs.json" "$OUT/inputs-fetched.json"

echo "== 2. kernel.kc from the release kit ($KIT_TAG), as the tablet makes it"
K=$W/kit
mkdir -p "$K/d"
base=https://github.com/BxiiDN/iPadOS6-/releases/download/$KIT_TAG
curl -fsSL -o "$K/kit.zip" "$base/ipados6-kernel-kit-24A446-j820ap.zip"
curl -fsSL -o "$K/kit.sha256" "$base/kernel-kit.sha256"
[ "$(sha256sum "$K/kit.zip" | cut -d' ' -f1)" = "$(cut -d' ' -f1 "$K/kit.sha256")" ] || { echo "kit SHA-256 differs"; exit 1; }
(cd "$K/d" && unzip -q ../kit.zip)
kjson() { python3 -c "import json,sys;d=json.load(open('$K/d/kit.json'));print(eval(sys.argv[1]))" "$1"; }
"$T" image im4p "$IN/kernelcache.release.ipad17" "$K/kc.macho"
[ "$(sha256sum "$K/kc.macho" | cut -d' ' -f1)" = "$(kjson "d['kernelcache']['decodedSha256']")" ] || { echo "kernelcache is not the kit's"; exit 1; }
d=$K/d
"$T" prelink build --kernel "$d/xnu.macho" --kernelcache "$K/kc.macho" --profile "$d/profile.toml" \
  --reviewed "$d/reviewed.json" --more-reviewed "$d/lead.json" --more-reviewed "$d/user.json" \
  --pairs "$d/pairs.json" --stubs "$d/stubs.json" --xnuprelink "$d/match" --out "$K/out" --no-git \
  --oneios-commit "$(kjson "d['oneios']")" --xnuprelink-commit "$(kjson "d['xnuprelink']")" --remove-work 2>&1 | tail -40 | tee "$OUT/prelink.txt"
KC=$K/out/kernel.kc
got=$(sha256sum "$KC" | cut -d' ' -f1)
want=$(kjson "d['collectionSha256']")
echo "kernel.kc $got, kit $want" | tee "$OUT/kernel.txt"
[ "$got" = "$want" ] || { echo "the tablet's prelink path does not give the kit's kernel.kc"; exit 1; }

echo "== 3. the image set"
SET=$W/set
rm -rf "$SET" "$W/work"
set +e
ONEIOS_GUEST_DEVICE=iPad17,3 /usr/bin/time -v "$T" image build "$PROFILE" --indir "$IN" --out "$SET" --work "$W/work" \
  --no-fetch --kernel-kc "$KC" > "$OUT/image-build.txt" 2> "$OUT/image-build.err"
rc=$?
set -e
grep -v '% (' "$OUT/image-build.txt" | tail -80
tail -40 "$OUT/image-build.err"
[ $rc = 0 ] || { echo "image build: exit $rc"; exit 1; }
cp "$IN/inputs.json" "$OUT/inputs.json"
cp "$SET/manifest.json" "$OUT/manifest.json"

echo "== 4. identity.adt"
"$T" image im4p "$IN/DeviceTree.j820ap.im4p" "$SET/identity.adt"
sha256sum "$SET/identity.adt" | tee "$OUT/identity.txt"

echo "== pins"
python3 - "$IN/inputs.json" "$OUT/manifest.json" "$OUT/pins.json" <<'PY'
import json, sys
inp, man, out = sys.argv[1:4]
i = json.load(open(inp))["members"]
m = json.load(open(man))
pins = {r: {k: i[r].get(k) for k in ("member", "sha256", "plain_size", "plain_sha256")} for r in ("os", "systemos") if r in i}
files = {f["path"]: {"size": f["size"], "sha256": f["sha256"]} for f in m["files"]}
json.dump({"aea": pins, "set": files, "os": m.get("os"), "device": m.get("device"), "tweaks": m.get("tweaks", {}).get("info")},
          open(out, "w"), indent=1)
print(json.dumps(pins, indent=1))
print(len(files), "files in the set")
PY
du -sh "$SET" | tee -a "$OUT/disk.txt"
if [ "${KEEP_SET:-0}" != 1 ]; then rm -rf "${W:?}"/* "$W"/.[!.]* 2>/dev/null || true; fi
echo "ipad image: ok"
