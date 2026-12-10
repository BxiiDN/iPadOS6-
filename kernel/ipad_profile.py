#!/usr/bin/env python3
"""Draft OneiOS image profile for an iPad IPSW, read from Apple's server with HTTP Range (no full download).

usage: ipad_profile.py DEVICE VERSION OUT.toml   (e.g. iPad17,3 27.0.1)

Finds the IPSW on ipsw.me (Apple's URL), reads its ZIP directory and BuildManifest.plist, picks the Erase identity of
the device's board, and writes the [os], [ipsw] and [[member]] tables in the format of OneiOS's
profiles/ios-27.0.1-iPhone18,2.toml. Small members (trust caches, root hashes, kernelcache, device tree, the plists) are
streamed once to hash them (SHA-384 / SHA-256) and are never written to disk. The two AEA disk images are only listed:
their sha256 and plain_sha256 need the whole member and its key, and stay TO PIN. Nothing of Apple's is kept.
"""
import hashlib
import json
import plistlib
import struct
import sys
import urllib.request
import zlib

UA = "iPadOS6-profile/0.2 (+https://github.com/BxiiDN/iPadOS6-)"
ROLES = [
    ("os", "OS"), ("systemos", "Cryptex1,SystemOS"), ("app", "Cryptex1,AppOS"),
    ("trust-static", "StaticTrustCache"), ("trust-system", "Cryptex1,SystemTrustCache"), ("trust-app", "Cryptex1,AppTrustCache"),
    ("roothash-os", "SystemVolume"), ("roothash-system", "Cryptex1,SystemVolume"), ("roothash-app", "Cryptex1,AppVolume"),
    ("kernelcache", "KernelCache"), ("devicetree", "DeviceTree"),
]


def get(url, rng=None):
    req = urllib.request.Request(url, headers={"User-Agent": UA, **({"Range": rng} if rng else {})})
    return urllib.request.urlopen(req, timeout=120)


class Remote:
    def __init__(self, url):
        self.url = url
        with get(url, "bytes=0-0") as r:
            self.size = int(r.headers["Content-Range"].rsplit("/", 1)[1])

    def read(self, pos, n):
        with get(self.url, f"bytes={pos}-{pos + n - 1}") as r:
            return r.read()

    def stream(self, pos, n):
        return get(self.url, f"bytes={pos}-{pos + n - 1}")


def directory(src):
    tail_len = min(src.size, 65557)
    tail = src.read(src.size - tail_len, tail_len)
    eocd = tail.rfind(b"PK\x05\x06")
    entries, cd_size, cd_off = struct.unpack_from("<HII", tail, eocd + 10)[0], *struct.unpack_from("<II", tail, eocd + 12)
    loc = eocd - 20
    if loc >= 0 and tail[loc:loc + 4] == b"PK\x06\x07":
        z64 = src.read(struct.unpack_from("<Q", tail, loc + 8)[0], 56)
        entries, cd_size, cd_off = struct.unpack_from("<QQQ", z64, 32)
    cd = src.read(cd_off, cd_size)
    out, p = {}, 0
    for _ in range(entries):
        method, _t, _d, crc, csize, usize, nlen, elen, clen = struct.unpack_from("<HHHIIIHHH", cd, p + 10)
        off = struct.unpack_from("<I", cd, p + 42)[0]
        name = cd[p + 46:p + 46 + nlen].decode()
        e, end = p + 46 + nlen, p + 46 + nlen + elen
        while e + 4 <= end:
            hid, hlen = struct.unpack_from("<HH", cd, e)
            if hid == 1:
                q = e + 4
                if usize == 0xFFFFFFFF: usize = struct.unpack_from("<Q", cd, q)[0]; q += 8
                if csize == 0xFFFFFFFF: csize = struct.unpack_from("<Q", cd, q)[0]; q += 8
                if off == 0xFFFFFFFF: off = struct.unpack_from("<Q", cd, q)[0]
            e += 4 + hlen
        out[name] = dict(method=method, crc=crc, csize=csize, size=usize, off=off)
        p += 46 + nlen + elen + clen
    return out


def member_bytes_iter(src, m):
    lh = src.read(m["off"], 30)
    nlen, elen = struct.unpack_from("<HH", lh, 26)
    start = m["off"] + 30 + nlen + elen
    inflate = zlib.decompressobj(-15) if m["method"] == 8 else None
    with src.stream(start, m["csize"]) as r:
        while True:
            b = r.read(1 << 20)
            if not b:
                break
            yield inflate.decompress(b) if inflate else b
    if inflate:
        yield inflate.flush()


def hashes(src, m):
    crc, s256, s384, n = 0, hashlib.sha256(), hashlib.sha384(), 0
    for b in member_bytes_iter(src, m):
        crc = zlib.crc32(b, crc); s256.update(b); s384.update(b); n += len(b)
    assert n == m["size"] and crc == m["crc"], "member check failed"
    return s256.hexdigest(), s384.hexdigest()


def main():
    device, version, out = sys.argv[1:4]
    meta = json.load(get(f"https://api.ipsw.me/v4/device/{device}?type=ipsw"))
    fw = next(f for f in meta["firmwares"] if f["version"] == version)
    url = fw["url"]
    print(f"{device} {version} {fw['buildid']}: {url}", file=sys.stderr)
    src = Remote(url)
    zdir = directory(src)
    bm_raw = b"".join(member_bytes_iter(src, zdir["BuildManifest.plist"]))
    bm = plistlib.loads(bm_raw)
    ids = [i for i in bm["BuildIdentities"] if i["Info"].get("RestoreBehavior") == "Erase" and "Research" not in i["Info"].get("Variant", "")]
    # The identity whose product type matches, by the device's board in the restore plist, else the first.
    restore = plistlib.loads(b"".join(member_bytes_iter(src, zdir["Restore.plist"]))) if "Restore.plist" in zdir else {}
    board = None
    for dm in restore.get("DeviceMap", []):
        if dm.get("BoardConfig") and dm.get("BoardConfig", "").startswith("j") and device in str(restore.get("SupportedProductTypes", [device])):
            pass
    pt = bm.get("SupportedProductTypes", [])
    idx = pt.index(device) if device in pt else 0
    boards = [d.get("BoardConfig") for d in restore.get("DeviceMap", [])]
    board = boards[idx] if idx < len(boards) else None
    ident = next((i for i in ids if i["Info"].get("DeviceClass") == board), ids[0])
    board = ident["Info"]["DeviceClass"]
    chip = int(str(ident["ApChipID"]), 16) if str(ident["ApChipID"]).startswith("0x") else int(ident["ApChipID"])
    bid = int(str(ident["ApBoardID"]), 16) if str(ident["ApBoardID"]).startswith("0x") else int(ident["ApBoardID"])

    L = [
        "schema = 1", "# DRAFT made by iPadOS6 kernel/ipad_profile.py from Apple's IPSW (HTTP Range). The AEA images' sha256",
        "# and plain_sha256 are TO PIN (they need the whole member and its key). Not booted.", "",
        "[os]", f'name = "ipados-{version}-{fw["buildid"]}-{device}"', f'version = "{version}"', f'build = "{fw["buildid"]}"',
        f'device = "{device}"', f'board = "{board}"', f"chip_id = 0x{chip:04X}", f"board_id = 0x{bid:02X}", 'arch = "arm64e"',
        'identity = "pad"', "", "[ipsw]", f'url = "{url}"', f"size = {src.size}",
        f'sha256 = "{fw.get("sha256sum") or "TO PIN"}"', f'metadata = "https://api.ipsw.me/v4/device/{device}?type=ipsw"',
        f'variant = "{ident["Info"].get("Variant", "")}"', "need_gib = 30", "",
    ]
    for role, comp in ROLES:
        c = ident["Manifest"].get(comp)
        if not c:
            L += [f"# {role}: component {comp} not in this identity", ""]
            continue
        path = c["Info"]["Path"]
        m = zdir[path]
        digest = c.get("Digest", b"").hex()
        L += ["[[member]]", f'role = "{role}"', f'component = "{comp}"', f'path = "{path}"', f"size = {m['size']}", f'crc32 = "{m["crc"]:08x}"']
        if path.endswith(".aea"):
            L += ["aea = true", f'buildmanifest_digest = "{digest}"', 'sha256 = "TO PIN"', 'plain_sha256 = "TO PIN"', ""]
            continue
        s256, s384 = hashes(src, m)
        if digest and digest != s384:
            print(f"warning: {path}: BuildManifest digest differs from the file's SHA-384", file=sys.stderr)
        L += [f'sha384 = "{s384}"', ""]
        print(f"{role}: {path} {m['size']} bytes", file=sys.stderr)
    for role, path in (("buildmanifest", "BuildManifest.plist"), ("restore", "Restore.plist")):
        if path in zdir:
            s256, _ = hashes(src, zdir[path])
            L += ["[[member]]", f'role = "{role}"', f'path = "{path}"', f"size = {zdir[path]['size']}", f'crc32 = "{zdir[path]["crc"]:08x}"', f'sha256 = "{s256}"', ""]
    open(out, "w").write("\n".join(L) + "\n")
    print(f"wrote {out}: board {board}, chip 0x{chip:X}, board id {bid}", file=sys.stderr)


if __name__ == "__main__":
    main()
