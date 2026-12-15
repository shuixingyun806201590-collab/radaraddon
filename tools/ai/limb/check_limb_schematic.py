"""Read-only audit of VMod limb references. Requires nbtlib."""
import gzip
import io
import sys
from pathlib import Path

import nbtlib


def audit(path):
    raw = path.read_bytes()
    payload = gzip.decompress(raw[raw.index(bytes.fromhex("1f8b08")):])
    root = nbtlib.File.parse(io.BytesIO(payload))
    ids = {tuple(r["entity"]["UUID"]) for rows in root["entityData"].values()
           for r in rows if "CraneRigOwner" in r["entity"]}
    total = missing = uncovered = 0
    for base in root["extraBlockData"]:
        if not base.get("LimbAssembled"):
            continue
        rows = base["LimbParts"]
        absent = [r for r in rows if tuple(r["Id"]) not in ids]
        lost = sum(not r.get("LimbSegmentV1") for r in absent)
        total += len(rows)
        missing += len(absent)
        uncovered += lost
        print("claw" if base.get("Claw") else "limb", len(rows),
              "missing", len(absent), "without backup", lost)
    print("registered", total, "missing", missing, "without backup", uncovered)
    return int(uncovered > 0)


if __name__ == "__main__":
    sys.exit(audit(Path(sys.argv[1])))
