#!/usr/bin/env python3
"""The iPad (j820ap) overlay on a OneiOS checkout, applied before oneios-tool is built.

usage: ipad_overlay.py ONEIOS_CHECKOUT

prelink roots: the kexts of iPad17,3's kernelcache that drive hardware xnuhost does not present join FORCE_OUT, with
their reasons, the way OneiOS left AppleSPU out (tools/oneios-tool/crates/oneios-prelink/src/roots.rs). Found by the
first audit of the iPad collection (2026-12-10: 27 failures, all in these kexts or in the two cases below).
"""
import sys

IPAD_OUT = [
    ("com.apple.iokit.IOAHCIFamily", "iPad17,3: the AHCI storage controller family (PCIe); xnuhost presents its disks as virtio block devices (iPadOS6 overlay)"),
    ("com.apple.iokit.IOAHCIBlockStorage", "iPad17,3: AHCI block storage, links IOAHCIFamily; no AHCI controller under xnuhost (iPadOS6 overlay)"),
    ("com.apple.driver.IOACIPCFamily", "iPad17,3: the cellular baseband's IPC family (PCIe); xnuhost's iPad has no baseband (iPadOS6 overlay)"),
    ("com.apple.driver.AppleConvergedIPCBBControl", "iPad17,3: baseband control over IOACIPCFamily; no baseband (iPadOS6 overlay)"),
    ("com.apple.driver.AWCSKext", "iPad17,3: a firmware endpoint xnuhost does not present (iPadOS6 overlay)"),
    ("com.apple.driver.driverkit.serial", "iPad17,3: DriverKit serial transport; no serial hardware under xnuhost (iPadOS6 overlay)"),
]

root = sys.argv[1]
p = f"{root}/tools/oneios-tool/crates/oneios-prelink/src/roots.rs"
s = open(p).read()
anchor = "const FORCE_OUT: &[(&str, &str)] = &[\n"
assert anchor in s, "FORCE_OUT not found: the overlay needs a review against this OneiOS commit"
lines = "".join(f'    ("{k}", "{v}"),\n' for k, v in IPAD_OUT if f'"{k}"' not in s)
s = s.replace(anchor, anchor + "    // iPadOS6: iPad17,3 / j820ap hardware xnuhost does not present.\n" + lines, 1)
open(p, "w").write(s)
print(f"ipad overlay: {len(IPAD_OUT)} kexts added to FORCE_OUT")
