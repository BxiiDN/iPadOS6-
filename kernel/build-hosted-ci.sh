#!/bin/bash
# Builds OneiOS's hosted XNU kernel (xnu-12377.121.6 + UniXNU/Droid-VM arm64e series + OneiOS hosted series) on a
# GitHub Linux runner, for an OS profile of build 24A446, with ONEIOS_CRYPTO=original: no source corecrypto is linked
# (Apple's corecrypto comes from the device's own kernelcache at the prelink), so the result holds only Apple's open
# source (APSL 2.0) and MIT code and may be kept as a build artifact. It never touches an IPSW.
# usage: kernel/build-hosted-ci.sh ONEIOS_CHECKOUT OUT [OS_PROFILE]
set -euo pipefail
SRC=$(cd "$1" && pwd)
OUT=$(mkdir -p "$2" && cd "$2" && pwd)
PROFILE=${3:-ios-27.0.1-24A446}
cd "$SRC"
# The references the hosted board's archives compile (kernel/patches/oneios-hosted: hid, display, gpu, audio, codec).
sh scripts/setup/get-references.sh NativeHidInput NativeMobileDisplay NativeAdreno NativeMetal AdrenoPM4 ArmSmmu4K XnuPrelink \
  IOHIDFamily ownervisor applebox droidvm-meta-repo OneiOS-A56 Jesvi-iOS
env HOSTED_OUT=ci ONEIOS_OS_PROFILE="$PROFILE" ONEIOS_CRYPTO=original bash kernel/build-hosted.sh
K=out/kernel/current-hosted-ci
ls -l "$K"
cp -r "$K"/. "$OUT"/
sha256sum "$OUT"/xnu.macho | tee "$OUT/SHA256SUMS.txt"
