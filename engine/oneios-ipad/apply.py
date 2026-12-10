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

# 4. A live input channel for an app with no access to /dev/input (hosted, no root): input_script's `follow` step
#    reads more script lines (ev, syn, pen-ev, pen-syn, key, tap ...) from <script>.live, a FIFO the app writes as
#    the user touches its view. The axes come from the script's abs lines, as for a scripted device.
LIVE_FN = r'''
/// iPadOS6: where `follow` reads from (the script's path + ".live").
static LIVE: Mutex<Option<String>> = Mutex::new(None);

/// iPadOS6: the `follow` step: script lines from a FIFO, run as they arrive until xnuhost stops. Opened non-blocking,
/// so a stop never waits on a reader and no writer is needed yet; read every 2 ms while lines come, 8 ms when idle.
fn follow_live(
    source: &mut input::Source<InputDev>,
    pen: &mut Option<pen::Source<InputDev>>,
    running: &AtomicBool,
    hz: u64,
) {
    use std::io::Read;
    use std::os::unix::fs::OpenOptionsExt;
    let Some(path) = LIVE.lock().unwrap_or_else(|e| e.into_inner()).clone() else { return };
    let mut f = match std::fs::OpenOptions::new().read(true).custom_flags(0o4000).open(&path) {
        Ok(f) => f,
        Err(e) => {
            loge!("input live {}: {}", path, xh_core::sys::error_text(&e));
            return;
        }
    };
    logi!("input live: following {}", path);
    let (mut buf, mut chunk, mut idle, mut tracking, mut lines) = (Vec::<u8>::new(), [0u8; 4096], 0u32, 0i64, 0u64);
    while running.load(Ordering::Acquire) {
        match f.read(&mut chunk) {
            Ok(n) if n > 0 => {
                buf.extend_from_slice(&chunk[..n]);
                idle = 0;
            }
            Ok(_) => {
                idle = idle.saturating_add(1);
                std::thread::sleep(Duration::from_millis(if idle > 500 { 8 } else { 2 }));
                continue;
            }
            Err(e) if e.kind() == std::io::ErrorKind::WouldBlock || e.kind() == std::io::ErrorKind::Interrupted => {
                idle = idle.saturating_add(1);
                std::thread::sleep(Duration::from_millis(if idle > 500 { 8 } else { 2 }));
                continue;
            }
            Err(e) => {
                loge!("input live {}: {}", path, xh_core::sys::error_text(&e));
                return;
            }
        }
        while let Some(nl) = buf.iter().position(|&b| b == b'\n') {
            let line: Vec<u8> = buf.drain(..=nl).collect();
            let text = String::from_utf8_lossy(&line);
            let row = text.trim();
            if row.is_empty() || row.starts_with('#') {
                continue;
            }
            let (directive, args) = row.split_once([' ', '\t']).unwrap_or((row, ""));
            let mut out = Steps(Vec::new());
            if !numbers(args, 9).is_some_and(|v| parse_line(directive, &v, &mut tracking, &mut out)) {
                continue;
            }
            lines += 1;
            if lines == 1 {
                logi!("input live: first line from the app");
            }
            for s in out.0 {
                match s {
                    Step::Event { pen: is_pen, kind, code, value } => {
                        let now_ns = monotonic_ns();
                        let ev = [Event::new(now_ns, kind, code, value)];
                        if is_pen {
                            if let Some(p) = pen.as_mut() {
                                p.feed(&ev, now_ns);
                            }
                        } else {
                            source.feed(&ev, now_ns, crate::cpu::guest_counter(), hz);
                        }
                    }
                    Step::Wait(ms) => sleep_ms(ms as i64, running),
                    _ => {}
                }
            }
        }
    }
}
'''
patch("runtime/xnuhost/src/input_script.rs", [
    (
        "    /// The steps after `ready` again: forever (None) or N more times.\n    Repeat(Option<i32>),\n}",
        "    /// The steps after `ready` again: forever (None) or N more times.\n    Repeat(Option<i32>),\n"
        "    /// iPadOS6: from here on, lines from <script>.live as they come (follow_live).\n    Follow,\n}",
    ),
    (
        '        "ready" if c == 0 => out.0.push(Step::Ready),\n',
        '        "ready" if c == 0 => out.0.push(Step::Ready),\n        "follow" if c == 0 => out.0.push(Step::Follow),\n',
    ),
    (
        "    *LOADED.lock().unwrap_or_else(|e| e.into_inner()) = Some(Loaded { path: path.to_owned(), steps: Arc::new(steps) });\n",
        "    *LIVE.lock().unwrap_or_else(|e| e.into_inner()) = Some(format!(\"{path}.live\")); // iPadOS6\n"
        "    *LOADED.lock().unwrap_or_else(|e| e.into_inner()) = Some(Loaded { path: path.to_owned(), steps: Arc::new(steps) });\n",
    ),
    (
        "            Step::Wait(ms) => sleep_ms(ms as i64, &running),\n",
        "            Step::Wait(ms) => sleep_ms(ms as i64, &running),\n"
        "            Step::Follow => follow_live(&mut source, &mut pen, &running, hz), // iPadOS6\n",
    ),
    (
        "fn sleep_ms(mut ms: i64, running: &AtomicBool) {\n",
        LIVE_FN.lstrip("\n") + "\nfn sleep_ms(mut ms: i64, running: &AtomicBool) {\n",
    ),
])
print("iPadOS6 live input applied")

# 5. Names on the tablet. oneios-tool is a static Android binary: bionic's static libc has no netd client, so
#    getaddrinfo finds no address for any name there (the tablet's image fetch: "Dns Failed: ... No address associated
#    with hostname" for 30 minutes, while the app itself downloaded the same IPSW). When getaddrinfo fails, the
#    tool's resolver takes the addresses the app looked up through Android (ONEIOS_HOSTS "host=ip,ip;host=ip"), then
#    asks the network's own DNS servers, which the app reads from Android (ONEIOS_DNS "ip,ip"), with a plain A query.
DNS_FN = r'''
/// iPadOS6: getaddrinfo, then the app's addresses (ONEIOS_HOSTS), then the network's DNS servers (ONEIOS_DNS).
fn ipados6_lookup(netloc: &str) -> std::io::Result<Vec<SocketAddr>> {
    let first = netloc.to_socket_addrs().map(|a| a.collect::<Vec<_>>());
    if let Ok(v) = &first {
        if !v.is_empty() {
            return first;
        }
    }
    match ipados6_fallback(netloc) {
        Some(v) if !v.is_empty() => Ok(v),
        _ => first.and_then(|_| Err(std::io::Error::other(format!("no address for {netloc}")))),
    }
}

fn ipados6_fallback(netloc: &str) -> Option<Vec<SocketAddr>> {
    let (host, port) = netloc.rsplit_once(':')?;
    let port: u16 = port.parse().ok()?;
    let host = host.trim_start_matches('[').trim_end_matches(']');
    if let Ok(table) = std::env::var("ONEIOS_HOSTS") {
        for entry in table.split(';') {
            if let Some((name, ips)) = entry.split_once('=') {
                if name.trim().eq_ignore_ascii_case(host) {
                    let v: Vec<SocketAddr> = ips
                        .split(',')
                        .filter_map(|ip| ip.trim().parse::<std::net::IpAddr>().ok())
                        .map(|ip| SocketAddr::new(ip, port))
                        .collect();
                    if !v.is_empty() {
                        return Some(v);
                    }
                }
            }
        }
    }
    let servers = std::env::var("ONEIOS_DNS").ok()?;
    for s in servers.split(',') {
        let Ok(ip) = s.trim().parse::<std::net::IpAddr>() else { continue };
        if let Some(v) = ipados6_dns_a(host, SocketAddr::new(ip, 53)) {
            if !v.is_empty() {
                return Some(v.into_iter().map(|ip| SocketAddr::new(ip, port)).collect());
            }
        }
    }
    None
}

/// One A query over UDP (RFC 1035), two tries of 3 s; the A records of the answer section (CNAMEs are passed over).
fn ipados6_dns_a(host: &str, server: SocketAddr) -> Option<Vec<std::net::IpAddr>> {
    let sock = std::net::UdpSocket::bind(if server.is_ipv6() { "[::]:0" } else { "0.0.0.0:0" }).ok()?;
    sock.set_read_timeout(Some(Duration::from_secs(3))).ok()?;
    let id: u16 = (std::process::id() as u16) ^ (Instant::now().elapsed().subsec_nanos() as u16) ^ 0x5a5a;
    let mut q = Vec::with_capacity(64);
    q.extend_from_slice(&id.to_be_bytes());
    q.extend_from_slice(&[0x01, 0x00, 0, 1, 0, 0, 0, 0, 0, 0]);
    for label in host.trim_end_matches('.').split('.') {
        if label.is_empty() || label.len() > 63 {
            return None;
        }
        q.push(label.len() as u8);
        q.extend_from_slice(label.as_bytes());
    }
    q.extend_from_slice(&[0, 0, 1, 0, 1]);
    let mut buf = [0u8; 1500];
    for _ in 0..2 {
        if sock.send_to(&q, server).is_err() {
            return None;
        }
        let Ok((n, _)) = sock.recv_from(&mut buf) else { continue };
        let r = &buf[..n];
        if n < 12 || r[0..2] != id.to_be_bytes() {
            continue;
        }
        return ipados6_dns_answers(r);
    }
    None
}

fn ipados6_dns_answers(r: &[u8]) -> Option<Vec<std::net::IpAddr>> {
    fn skip_name(r: &[u8], mut i: usize) -> Option<usize> {
        loop {
            let l = *r.get(i)? as usize;
            if l == 0 {
                return Some(i + 1);
            }
            if l & 0xc0 == 0xc0 {
                return Some(i + 2);
            }
            i += 1 + l;
        }
    }
    let qd = u16::from_be_bytes([*r.get(4)?, *r.get(5)?]);
    let an = u16::from_be_bytes([*r.get(6)?, *r.get(7)?]);
    let mut i = 12;
    for _ in 0..qd {
        i = skip_name(r, i)? + 4;
    }
    let mut out = Vec::new();
    for _ in 0..an {
        i = skip_name(r, i)?;
        let kind = u16::from_be_bytes([*r.get(i)?, *r.get(i + 1)?]);
        let len = u16::from_be_bytes([*r.get(i + 8)?, *r.get(i + 9)?]) as usize;
        let d = r.get(i + 10..i + 10 + len)?;
        if kind == 1 && len == 4 {
            out.push(std::net::IpAddr::from([d[0], d[1], d[2], d[3]]));
        }
        i += 10 + len;
    }
    Some(out)
}

#[cfg(test)]
mod ipados6_dns_tests {
    #[test]
    fn answers_after_a_cname() {
        // updates.example. CNAME cdn.example. ; cdn.example. A 17.253.1.2
        let mut r = vec![0x12, 0x34, 0x81, 0x80, 0, 1, 0, 2, 0, 0, 0, 0];
        r.extend_from_slice(b"\x07updates\x07example\x00\x00\x01\x00\x01");
        r.extend_from_slice(&[0xc0, 12, 0, 5, 0, 1, 0, 0, 0, 60, 0, 6]);
        r.extend_from_slice(b"\x03cdn\xc0\x14");
        r.extend_from_slice(&[0xc0, 0x2d, 0, 1, 0, 1, 0, 0, 0, 60, 0, 4, 17, 253, 1, 2]);
        assert_eq!(super::ipados6_dns_answers(&r), Some(vec![std::net::IpAddr::from([17, 253, 1, 2])]));
    }

    #[test]
    fn hosts_table() {
        // SAFETY (edition 2021: safe): a test's own variable
        std::env::set_var("ONEIOS_HOSTS", "a.example=10.0.0.1;updates.cdn-apple.com=17.253.1.2,17.253.1.3");
        let v = super::ipados6_fallback("updates.cdn-apple.com:443").unwrap();
        assert_eq!(v.len(), 2);
        assert_eq!(v[0].port(), 443);
    }
}
'''
patch("tools/oneios-tool/crates/oneios-image/src/transfer.rs", [
    (
        "        let mut addrs: Vec<SocketAddr> = netloc.to_socket_addrs()?.collect();\n",
        "        let mut addrs: Vec<SocketAddr> = ipados6_lookup(netloc)?; // iPadOS6: names without netd\n",
    ),
    (
        "const CONNECT_FAILED: &str = \"connect to\";\n",
        "const CONNECT_FAILED: &str = \"connect to\";\n" + DNS_FN,
    ),
])
print("iPadOS6 DNS fallback applied")

# 6. The Metal plug-in for the iPad17,3 guest. OneiOS builds it for "iPhone18,2 <build>" and maps the upstream
#    plug-in's QuartzCore addresses with userland/metal/hooks/<target>.json; upstream's addresses ARE the iPad17,3
#    24A446 cache's (the iPhone file's "source"), so the iPad file keeps every upstream value. The guest device comes
#    from ONEIOS_GUEST_DEVICE (iPad17,3), as for the root tweaks.
import json as _json
hooks_dir = os.path.join(root, "userland", "metal", "hooks")
iphone = _json.load(open(os.path.join(hooks_dir, "iPhone18,2-24A446.json")))
ipad = dict(iphone)
ipad["target"] = "iPad17,3 24A446"
ipad["cache_uuid"] = "not recorded (unused by the build): the iPad17,1-4 24A446 SystemOS cryptex's cache"
ipad["source"] = ("iPadOS6: external/NativeMetal b0d6a07 NativeAdrenoMetalPlugin.mm, whose constants are the iPad17,3 "
                  "24A446 cache's (OneiOS iPhone18,2-24A446.json 'source'): every value is upstream's")
ipad["anchor"] = dict(iphone["anchor"], value=iphone["anchor"]["upstream"])
ipad["replace"] = [dict(it, value=it["upstream"]) for it in iphone["replace"]]
ipad["options"] = dict(iphone["options"], bool=[dict(o, value=o["upstream"]) for o in iphone["options"]["bool"]])
# The scaler's two data words are OneiOS's (ScreenRecord.inc, only with oneios-screenrec=1): every other QuartzCore
# data address of the iPhone cache is the iPad's + 0x4000, so these are taken as the iPhone's - 0x4000 [inferred];
# the text words it checks before touching them are the same in both caches.
sc = dict(iphone["scaler"])
for k in ("token", "value"):
    sc[k] = hex(int(sc[k], 16) - 0x4000)
sc["what"] = sc["what"] + " [iPadOS6: iPhone's - 0x4000, inferred; used only with oneios-screenrec=1]"
ipad["scaler"] = sc
open(os.path.join(hooks_dir, "iPad17,3-24A446.json"), "w").write(_json.dumps(ipad, indent=2) + "\n")
print("userland/metal/hooks/iPad17,3-24A446.json written")

patch("tools/oneios-tool/crates/oneios-tool/src/build_guest.rs", [
    (
        '        format!("iPhone18,2 {}", self.id())\n',
        '        // iPadOS6: the guest device the image is for (ONEIOS_GUEST_DEVICE, as the root tweaks take it)\n'
        '        let device = std::env::var("ONEIOS_GUEST_DEVICE").unwrap_or_else(|_| "iPhone18,2".into());\n'
        '        format!("{device} {}", self.id())\n',
    ),
])
print("iPadOS6 Metal target applied")

# 7. Motion from the app. xnuhost reads the motion sensors from Qualcomm's sensor hub over QRTR sockets, which an
#    app cannot open; the Pad 6's accelerometer and gyroscope reach the app through Android's SensorManager. With
#    ONEIOS_APP_MOTION=<fifo> and no hub, xnuhost makes the same guest motion device (oneios-motion=7: accelerometer
#    and gyroscope, the device iOS's CoreMotion and its orientation read) and a thread feeds it lines
#    "m AX AY AZ GX GY GZ" (Android's frame and units: m/s^2, rad/s) at sensors-hz, through the hub path's own
#    conversion (onebridges::sensors::axes) and rate limiter.
APP_MOTION = r'''//! iPadOS6: the guest's motion device fed by the app (Android's SensorManager) through a FIFO, where xnuhost cannot
//! open the phone's sensor hub (no root). Lines "m AX AY AZ GX GY GZ": Android's frame and units (m/s^2 with the
//! reaction to gravity, rad/s); onebridges::sensors::axes turns them into the guest device's.
use std::io::Read;
use std::os::unix::fs::OpenOptionsExt;
use std::time::Duration;

use onebridges::sensors::Motion;
use xh_core::{loge, logi};

use crate::virtio_input::InputDev;

pub fn start(path: String, dev: InputDev, hz: u32) {
    let spawned = std::thread::Builder::new().name("app-motion".into()).spawn(move || {
        let limiter = crate::motion::RateLimiter::new(1_000_000_000 / u64::from(hz.clamp(5, 200)));
        let mut f = match std::fs::OpenOptions::new().read(true).custom_flags(0o4000).open(&path) {
            Ok(f) => f,
            Err(e) => {
                loge!("sensors: app motion {}: {}", path, xh_core::sys::error_text(&e));
                return;
            }
        };
        let (mut buf, mut chunk, mut frames) = (Vec::<u8>::new(), [0u8; 4096], 0u64);
        loop {
            match f.read(&mut chunk) {
                Ok(n) if n > 0 => buf.extend_from_slice(&chunk[..n]),
                Ok(_) => {
                    std::thread::sleep(Duration::from_millis(5));
                    continue;
                }
                Err(e) if e.kind() == std::io::ErrorKind::WouldBlock || e.kind() == std::io::ErrorKind::Interrupted => {
                    std::thread::sleep(Duration::from_millis(5));
                    continue;
                }
                Err(e) => {
                    loge!("sensors: app motion {}: {}", path, xh_core::sys::error_text(&e));
                    return;
                }
            }
            // only the newest complete line counts: an older rotation is never worth sending
            let Some(end) = buf.iter().rposition(|&b| b == b'\n') else { continue };
            let lines: Vec<u8> = buf.drain(..=end).collect();
            let text = String::from_utf8_lossy(&lines);
            let Some(last) = text.lines().rev().find(|l| l.starts_with("m ")) else { continue };
            let v: Vec<f32> = last[2..].split_ascii_whitespace().filter_map(|w| w.parse().ok()).collect();
            if v.len() != 6 {
                continue;
            }
            let m = Motion {
                accel: [v[0], v[1], v[2]],
                gyro: [v[3], v[4], v[5]],
                have_gyro: true,
                ..Motion::default()
            };
            if limiter.send(&dev, &m) {
                frames += 1;
                if frames == 1 {
                    logi!("sensors: app motion: first frame to the guest");
                }
            }
        }
    });
    if let Err(e) = spawned {
        loge!("sensors: app motion: no thread: {e}");
    }
}
'''
open(os.path.join(root, "runtime/xnuhost/src/app_motion.rs"), "w").write(APP_MOTION)
patch("runtime/xnuhost/src/lib.rs", [
    ("pub mod motion;\n", "pub mod motion;\npub mod app_motion; // iPadOS6\n"),
])
patch("runtime/xnuhost/src/session/board.rs", [
    (
        "        // The GPU: the 2D scanout always; with it the 3D half on the phone's Adreno (drm2kgsl on KGSL), when the host\n",
        "        // iPadOS6: no sensor hub (an app has no QRTR): the motion device fed by the app (app_motion.rs)\n"
        "        if motion_dev.is_none() {\n"
        "            if let Ok(path) = std::env::var(\"ONEIOS_APP_MOTION\") {\n"
        "                if motion_allowed(&kernel) && !slots.full() {\n"
        "                    let (base, spi) = slots.next();\n"
        "                    let dev = virtio_input::create(base, spi).ok_or(BootFailed)?;\n"
        "                    motion::guest_device(&dev, false);\n"
        "                    slots.add(DeviceKind::Input);\n"
        "                    if !config.boot_args.contains(\"oneios-motion=\")\n"
        "                        && add_boot_arg(&mut config.boot_args, \"oneios-motion=7\").is_err()\n"
        "                    {\n"
        "                        loge!(\"sensors: no room in the boot arguments for oneios-motion=7\");\n"
        "                        return Err(BootFailed);\n"
        "                    }\n"
        "                    logi!(\"sensors: motion from the app ({path}): accelerometer and gyroscope at {} Hz\", config.sensors_hz);\n"
        "                    crate::app_motion::start(path, dev, config.sensors_hz);\n"
        "                }\n"
        "            }\n"
        "        }\n"
        "        // The GPU: the 2D scanout always; with it the 3D half on the phone's Adreno (drm2kgsl on KGSL), when the host\n",
    ),
])
print("iPadOS6 app motion applied")
