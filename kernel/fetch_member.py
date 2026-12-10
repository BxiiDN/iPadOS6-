#!/usr/bin/env python3
"""Stream one member of an IPSW on Apple's server to a file with HTTP Range (CRC-32 checked).
usage: fetch_member.py DEVICE VERSION MEMBER OUT     e.g. iPad17,3 27.0.1 kernelcache.release.ipad17 /tmp/kc.im4p
The file is for this CI runner only: callers never upload it (it is Apple's)."""
import json
import sys
import zlib

sys.path.insert(0, __file__.rsplit("/", 1)[0])
from ipad_profile import Remote, directory, get, member_bytes_iter  # noqa: E402

device, version, name, out = sys.argv[1:5]
meta = json.load(get(f"https://api.ipsw.me/v4/device/{device}?type=ipsw"))
fw = next(f for f in meta["firmwares"] if f["version"] == version)
src = Remote(fw["url"])
z = directory(src)
if name not in z:
    sys.exit(f"{name} not in {fw['url']}; kernelcaches: {[k for k in z if k.startswith('kernelcache')]}")
crc = 0
with open(out, "wb") as f:
    for b in member_bytes_iter(src, z[name]):
        crc = zlib.crc32(b, crc)
        f.write(b)
assert crc == z[name]["crc"], "CRC-32 mismatch"
print(f"{device} {version} {fw['buildid']}: {name} {z[name]['size']} bytes, CRC-32 ok", file=sys.stderr)
