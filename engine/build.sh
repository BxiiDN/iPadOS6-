#!/bin/bash
# Builds the hosted XNU engine (OneiOS's Rust xnuhost, MIT) for Android arm64 with the NDK, plus its GPU check and the
# engine's test kernel image, into OUT:
#   OUT/jniLibs/arm64-v8a/libxnuhost.so   xnuhost, a static executable under a library's name (Android extracts
#   OUT/jniLibs/arm64-v8a/libgpuctl.so    gpuctl      native libraries to a directory an app may execute from)
#   OUT/assets/engine/testimage/kernel.kc + os.img   the test kernel as an image set (xnuhost's own boot test)
#   OUT/assets/engine/engine.json           what was built from which commits, with SHA-256 of every file
# usage: engine/build.sh SRC OUT     (SRC: OneiOS checkout with external/virglrenderer; NDK set)
set -euo pipefail
SRC=$(cd "$1" && pwd)
OUT=$(mkdir -p "$2" && cd "$2" && pwd)
: "${NDK:?set NDK}"
export NDK ANDROID_NDK_ROOT=$NDK ANDROID_NDK_HOME=$NDK
TOOLS=$NDK/toolchains/llvm/prebuilt/linux-x86_64/bin
R=$SRC/runtime
STATIC='target.aarch64-linux-android.rustflags=["-C","target-feature=+crt-static"]'

echo "engine: xnuhost and gpuctl (static, aarch64-linux-android)"
(cd "$R" && CARGO_TARGET_DIR=target/static cargo build --release --locked --target aarch64-linux-android \
   -p xnuhost --bin xnuhost --bin gpuctl --config "$STATIC")
BIN=$R/target/static/aarch64-linux-android/release

echo "engine: oneios-tool for Android (AEA decryption, image set, prelink on the tablet)"
(cd "$SRC/tools/oneios-tool" && \
  CARGO_TARGET_AARCH64_LINUX_ANDROID_LINKER="$R/ndk-cc" \
  CC_aarch64_linux_android="$TOOLS/aarch64-linux-android30-clang" AR_aarch64_linux_android="$TOOLS/llvm-ar" \
  CARGO_TARGET_DIR=target/android cargo build --release --locked --target aarch64-linux-android --config "$STATIC")
OTBIN=$SRC/tools/oneios-tool/target/android/aarch64-linux-android/release/oneios-tool

echo "engine: test kernel image"
sh "$R/xnuhost/testkernel/build.sh" "$OUT/work/testkernel.elf"
mkdir -p "$OUT/assets/engine/testimage"
(cd "$R" && CARGO_TARGET_DIR=target/host cargo run --release --locked -p xnuloader --bin mkkernel -- \
   "$OUT/work/testkernel.elf" "$OUT/assets/engine/testimage/kernel.kc" "$OUT/assets/engine/testimage/os.img")

# The image profiles the tablet builds image sets from (names, sizes and hashes of Apple's members; no Apple file).
mkdir -p "$OUT/assets/engine/profiles"
cp "$(dirname "$0")/../profiles/ipados-27.0.1-iPad17,3.toml" "$OUT/assets/engine/profiles/"

LIB=$OUT/jniLibs/arm64-v8a
mkdir -p "$LIB"
"$TOOLS/llvm-strip" -o "$LIB/libxnuhost.so" "$BIN/xnuhost"
"$TOOLS/llvm-strip" -o "$LIB/libgpuctl.so" "$BIN/gpuctl"
"$TOOLS/llvm-strip" -o "$LIB/liboneiostool.so" "$OTBIN"
# Keep unstripped copies for the arm64 runner's check (symbols in its backtraces).
mkdir -p "$OUT/debug"
cp "$BIN/xnuhost" "$BIN/gpuctl" "$OUT/debug/"

# drm2kgsl (the KGSL 3D renderer) is compiled in only when external/virglrenderer was there.
if [ -d "$SRC/external/virglrenderer/src/drm/drm2kgsl" ]; then drm=true; else drm=false; fi
sha() { sha256sum "$1" | cut -d' ' -f1; }
size() { stat -c %s "$1"; }
cat > "$OUT/assets/engine/engine.json" <<JSON
{
  "format": 1,
  "engine": "OneiOS xnuhost (Rust)",
  "license": "MIT, Copyright (c) 2026 akshaynexus and OneiOS contributors",
  "oneios": "$(git -C "$SRC" rev-parse HEAD)",
  "virglrenderer": "$(git -C "$SRC/external/virglrenderer" rev-parse HEAD 2>/dev/null || echo none)",
  "ndk": "$(basename "$NDK")",
  "rustc": "$(rustc --version)",
  "drm2kgsl": $drm,
  "builtAt": "$(date -u +%Y-%m-%dT%H:%M:%SZ)",
  "files": {
    "libxnuhost.so": {"bytes": $(size "$LIB/libxnuhost.so"), "sha256": "$(sha "$LIB/libxnuhost.so")"},
    "libgpuctl.so": {"bytes": $(size "$LIB/libgpuctl.so"), "sha256": "$(sha "$LIB/libgpuctl.so")"},
    "liboneiostool.so": {"bytes": $(size "$LIB/liboneiostool.so"), "sha256": "$(sha "$LIB/liboneiostool.so")"},
    "testimage/kernel.kc": {"bytes": $(size "$OUT/assets/engine/testimage/kernel.kc"), "sha256": "$(sha "$OUT/assets/engine/testimage/kernel.kc")"},
    "testimage/os.img": {"bytes": $(size "$OUT/assets/engine/testimage/os.img"), "sha256": "$(sha "$OUT/assets/engine/testimage/os.img")"}
  }
}
JSON
cat "$OUT/assets/engine/engine.json"
file "$LIB"/*.so || true
