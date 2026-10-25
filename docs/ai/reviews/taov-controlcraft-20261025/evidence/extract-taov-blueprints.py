"""Read only TAOV AI blueprints/pools from the supplied jar; requires nbtlib.

Usage: python extract-taov-blueprints.py INPUT.jar OUTPUT.json
No game saves or other jar contents are inspected or extracted.
"""
import collections
import hashlib
import io
import json
import pathlib
import sys
import gzip
import zipfile

import nbtlib


def plain(value):
    if isinstance(value, dict):
        return {str(key): plain(item) for key, item in value.items()}
    if isinstance(value, (list, tuple)):
        return [plain(item) for item in value]
    return value.unpack() if hasattr(value, "unpack") else value


jar = pathlib.Path(sys.argv[1])
blueprints = []
pools = []
with zipfile.ZipFile(jar) as archive:
    for name in sorted(archive.namelist()):
        if "/ai_schematics/" in name and name.endswith(".nbt"):
            raw = archive.read(name)
            data = gzip.decompress(raw) if raw[:2] == b"\x1f\x8b" else raw
            root = nbtlib.File.parse(io.BytesIO(data))
            content = root["schematicsContent"]
            tags = [v for v in content["saved_be_tags"].values() if isinstance(v, dict)]
            ids = collections.Counter(str(v.get("id", "")) for v in tags)
            controllers = [plain(v) for v in tags if any(
                marker in str(v.get("id", ""))
                for marker in ("taov_core:ai_", "taov_core:naval_", "vscontrolcraft:ai_", ":experimental_")
            )]
            palette = {str(v.get("Name", "")) for v in content["offset_palette"].values() if isinstance(v, dict)}
            blueprints.append({
                "entry": name, "sha256": hashlib.sha256(raw).hexdigest(),
                "key": plain(root["schematicsKey"]), "blockCount": int(content["block_data"]["size"]),
                "blockEntityCounts": dict(sorted(ids.items())), "controllers": controllers,
                "controlPaletteNames": sorted(s for s in palette if any(m in s for m in ("ai_", "naval_", "experimental_"))),
            })
        elif "/ai_vehicles/" in name and name.endswith(".json"):
            pools.append({"entry": name, "vehicles": json.loads(archive.read(name).decode("utf-8-sig"))})
known = {(b["key"]["namespace"], b["key"]["name"]) for b in blueprints}
missing = sorted({(v["namespace"], v["name"]) for p in pools for v in p["vehicles"]} - known)
report = {
    "scope": "Embedded ai_schematics NBT and ai_vehicles JSON only; excludes runtime data packs and folders",
    "sourceJar": jar.name, "sourceSha256": hashlib.sha256(jar.read_bytes()).hexdigest(),
    "blueprints": blueprints, "pools": pools, "poolReferencesMissingFromThisJar": [list(k) for k in missing],
}
output = pathlib.Path(sys.argv[2])
output.write_text(json.dumps(report, ensure_ascii=False, indent=2) + "\n", encoding="utf-8")
print(json.dumps({"blueprints": len(blueprints), "pools": len(pools), "missingEmbeddedKeys": missing, "output": str(output)}, ensure_ascii=False))
