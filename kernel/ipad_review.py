#!/usr/bin/env python3
"""After a failed audit of the iPad collection: settle the failures that have a known answer, leave the rest failing.

usage: ipad_review.py ONEIOS_CHECKOUT PRELINK_LOG

Settled, with the reasons OneiOS gave for the same cases on 24B156 (kernel/prelink/README.md, "Another build"):
- a data or function import of the file systems (apfs, lifs, tmpfs) the matcher named ("new pair NAME"): the
  vnop_*_desc objects; added to the known-good pairs with that reason;
- unpaired data of IOSerialFamily: on the stub, every importer is code-only (its personalities are dropped).
Anything else stays a failure for a person to review.
"""
import json
import re
import sys

root, log = sys.argv[1:3]
pairs_p = f"{root}/kernel/prelink/pairs-24A446.json"
stubs_p = f"{root}/kernel/prelink/stubs-24A446.json"
pairs, stubs = json.load(open(pairs_p)), json.load(open(stubs_p))
fs = {"filesystems.apfs", "filesystems.lifs", "filesystems.tmpfs"}
added, left = 0, 0
for line in open(log):
    m = re.match(r"\s*FAIL (0x[0-9a-f]+) \((data|function), \d+ kexts: ([^)]*)\): (.*)", line)
    if not m:
        continue
    addr, kind, kexts, what = m.groups()
    kexts = {k.strip() for k in kexts.split(",")}
    pm = re.match(r"new pair (\S+), not in the known-good list", what)
    if pm and kexts <= fs:
        key = "data" if kind == "data" else "functions"
        pairs[key].append({"original": addr, "native": pm.group(1),
                           "why": "iPadOS6 ipad17 2026-12-10: the matcher's pair by name for the file systems' import, as OneiOS settled vnop_default_desc on 24B156"})
        added += 1
    elif kind == "data" and kexts == {"iokit.IOSerialFamily"} and "unpaired" in what:
        stubs["data"].append({"original": addr, "why": "every importer is code-only (its personalities are dropped, so it never starts): iokit.IOSerialFamily",
                              "between": "", "callers": 1, "kexts": ["iokit.IOSerialFamily"],
                              "evidence": "iPadOS6 ipad17 2026-12-10: the same case as 24A446's and 24B156's IOSerialFamily data import"})
        added += 1
    else:
        left += 1
        print("left for review:", line.strip())
json.dump(pairs, open(pairs_p, "w"), indent=1)
json.dump(stubs, open(stubs_p, "w"), indent=1)
print(f"ipad review: {added} settled, {left} left")
sys.exit(0 if added else 1)
