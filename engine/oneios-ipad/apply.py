#!/usr/bin/env python3
"""iPadOS6's changes to a OneiOS checkout, applied before oneios-tool (or xnuhost) is built.

usage: engine/oneios-ipad/apply.py ONEIOS_CHECKOUT

1. prelink roots: the iPad17,3 kexts that drive hardware xnuhost does not present join FORCE_OUT (kernel/ipad_overlay.py).
   The tablet's prelink and the CI's must use the same list, or the tablet's kernel.kc is not the kit's.
2. the root tweaks' device profile: userland/config/device-ipad17,3.toml beside OneiOS's device-iphone18,2.toml, and
   oneios-tweaks taking it when the image's device is iPad17,3 (the Hook's device, or ONEIOS_GUEST_DEVICE); device_class
   "iPad" accepted next to "iPhone".
Each change checks its anchor and stops when the checkout does not have it (a new OneiOS commit needs a review).
"""
import os
import shutil
import subprocess
import sys

root = sys.argv[1]
here = os.path.dirname(os.path.abspath(__file__))
repo = os.path.dirname(os.path.dirname(here))

subprocess.run([sys.executable, os.path.join(repo, "kernel", "ipad_overlay.py"), root], check=True)

shutil.copy(os.path.join(here, "device-ipad17,3.toml"), os.path.join(root, "userland", "config", "device-ipad17,3.toml"))


def patch(path, pairs):
    p = os.path.join(root, path)
    s = open(p).read()
    if "iPadOS6" in s:
        print(f"{path}: already applied")
        return
    for old, new in pairs:
        if s.count(old) != 1:
            sys.exit(f"{path}: anchor not found once: {old[:60]!r}")
        s = s.replace(old, new, 1)
    open(p, "w").write(s)
    print(f"{path}: patched")


patch("tools/oneios-tool/crates/oneios-tweaks/src/config.rs", [
    (
        'pub const DEVICE_NAME: &str = "device-iphone18,2.toml";\n',
        'pub const DEVICE_NAME: &str = "device-iphone18,2.toml";\n'
        '// iPadOS6: the iPad17,3 guest\'s profile, taken when the image is for iPad17,3.\n'
        'const DEVICE_IPAD: &str = include_str!("../../../../../userland/config/device-ipad17,3.toml");\n'
        'pub const DEVICE_NAME_IPAD: &str = "device-ipad17,3.toml";\n'
        '/// iPadOS6: the device the image is for (the Hook\'s device); else ONEIOS_GUEST_DEVICE.\n'
        'pub static GUEST: std::sync::Mutex<Option<String>> = std::sync::Mutex::new(None);\n'
        'fn device_file() -> (&\'static str, &\'static str) {\n'
        '    let guest = GUEST.lock().ok().and_then(|g| g.clone()).or_else(|| std::env::var("ONEIOS_GUEST_DEVICE").ok());\n'
        '    match guest.as_deref() {\n'
        '        Some("iPad17,3") => (DEVICE_NAME_IPAD, DEVICE_IPAD),\n'
        '        _ => (DEVICE_NAME, DEVICE),\n'
        '    }\n'
        '}\n',
    ),
    (
        '    let name = DEVICE_NAME;\n    let mut d = to_value(&toml::Value::Table(table(name, dir, DEVICE)?))?;\n',
        '    let (name, built_in) = device_file();\n    let mut d = to_value(&toml::Value::Table(table(name, dir, built_in)?))?;\n',
    ),
    (
        '    if class.as_str() != Some("iPhone") {\n',
        '    if !matches!(class.as_str(), Some("iPhone") | Some("iPad")) {\n',
    ),
])

patch("tools/oneios-tool/crates/oneios-tweaks/src/hook.rs", [
    (
        'pub fn run_hook(h: &Hook) -> Result<HookDone> {\n',
        'pub fn run_hook(h: &Hook) -> Result<HookDone> {\n'
        '    // iPadOS6: the device profile follows the image (config::device_file)\n'
        '    if let Ok(mut g) = crate::config::GUEST.lock() {\n'
        '        *g = h.device.clone();\n'
        '    }\n',
    ),
])
ROW = """    // iPadOS6: Xiaomi Pad 6 (pipa, SM8250 / Snapdragon 870 / kona). [F] measured by iPadOS6's diagnostics on the tablet
    // (2026-12-10): ro.product.model 23043RP34C, ro.product.device pipa, ro.board.platform kona, ro.soc.model SM8250,
    // soc0 soc_id 356; Kryo 585 (4x Cortex-A77 + 4x A55), ARMv8.2 without PAC (non-pac-emu=auto's SIGILL path, the
    // selftest passed), Linux 4.19.325, Android 17; Adreno 650 (chip 0x06050002, GMEM 1152 KiB): no /dev/udmabuf, no
    // dma_heap, no VBO, GPUOBJ_IMPORT refused, KGSL SVM alloc + CP_MEM_WRITE PASS, gpuctl 96 MiB buffer fence retired, 0
    // faults: the KGSL SVM 3D renderer (gpu3d_kgsl_svm.rs), so gpu=auto as on the Mi A3; panel 1800x2880 portrait
    // (2880x1800 landscape, 16:10) at 60/90/120/144 Hz, 7.6 GB RAM (MemTotal 7594 MiB, MemAvailable ~1.3 GiB beside
    // Android's apps), vm.max_map_count unreadable and not raisable without root. Hosted only (no root): takeover false.
    // RAM terms as the Mi A3's (the SVM renderer's buffers are host memory outside the guest: ram-gpu-reserve=1024M),
    // with room for 8 GB: ram-session-reserve=1024M; sensors-hz=25 (bmi3x0 accelerometer and gyroscope).
    HostDevice {
        name: "xiaomi-pad-6",
        label: "Xiaomi Pad 6 (pipa, SM8250)",
        models: &["23043RP34C", "23043RP34G", "23043RP34I"],
        devices: &["pipa"],
        socs: &["SM8250"],
        platforms: &["kona"],
        config: &[
            "gpu=auto",
            "panel-fallback=1800x2880@120",
            "width=1800",
            "height=2880",
            "scale=2",
            "hz=120",
            "return-graceful-ms=4000",
            "hw-backend=treble",
            "hw-backend-fallback=1",
            "ram-gpu-reserve=1024M",
            "ram-tasks=200",
            "ram-tasks-awake=100",
            "ram-task-cost=2M",
            "ram-session-reserve=1024M",
            "sensors-hz=25",
        ],
        env: NONE,
        takeover: false,
    },
"""
HD = os.path.join(root, "runtime/bridges/hw/host_device.rs")
s = open(HD).read()
if '"xiaomi-pad-6"' in s:
    print("host_device.rs: already applied")
else:
    import re
    m = re.search(r"static TABLE: \[HostDevice; (\d+)\] = \[", s)
    if not m:
        sys.exit("host_device.rs: TABLE not found")
    n = int(m.group(1))
    s = s.replace(m.group(0), f"static TABLE: [HostDevice; {n + 1}] = [", 1)
    anchor = "    // Galaxy Z Flip6, docs/flip6.md"
    if s.count(anchor) != 1:
        sys.exit("host_device.rs: the Flip6 row's comment not found once")
    s = s.replace(anchor, ROW + anchor, 1)
    open(HD, "w").write(s)
    print(f"host_device.rs: xiaomi-pad-6 added ({n + 1} rows)")
print("iPadOS6 overlay applied")
