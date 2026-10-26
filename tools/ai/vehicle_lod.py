"""Distance LODs for the campaign vehicle meshes (user 10-21: "T72的模型很掉帧").

The art meshes are 11k-19k triangles each and VehicleModels submits every vertex on the CPU each frame; a node has
five T-72s. This writes <id>_lod1.json / <id>_lod2.json next to each mesh by vertex clustering per node: vertices
snap to a grid cell (mean position), triangles that collapse are dropped, duplicates removed. Each surviving corner
keeps its own UV and normal, so a triangle keeps the palette colour it had. Node names, pivots and the tree are
unchanged, so VehiclePose articulates the LODs the same way.

Usage: python tools/ai/vehicle_lod.py            (all meshes)
       python tools/ai/vehicle_lod.py --check    (report only)
"""
from pathlib import Path
import base64
import json
import sys

import numpy as np

ROOT = Path(__file__).resolve().parents[2]
DIR = ROOT / "src/main/resources/assets/radaraddon/vehicle_models"
IDS = ["tor", "gepard", "t72", "tor_wreck", "gepard_wreck", "t72_wreck", "smerch", "smerch_wreck"]
# grid cell in blocks: lod1 from 24 blocks, lod2 from 64 (CampaignVehicleRenderer.LOD1 / LOD2)
CELLS = {"lod1": 0.16, "lod2": 0.42}
VERT = np.dtype([("x", "<i2"), ("y", "<i2"), ("z", "<i2"), ("u", "<u2"), ("v", "<u2"),
                 ("nx", "i1"), ("ny", "i1"), ("nz", "i1")])
assert VERT.itemsize == 13


def simplify(t64, cell):
    v = np.frombuffer(base64.b64decode(t64), dtype=VERT)
    if len(v) == 0:
        return t64, 0, 0
    pos = np.stack([v["x"], v["y"], v["z"]], axis=1).astype(np.float64) / 1024.0
    key = np.floor(pos / cell).astype(np.int64)
    _, cid = np.unique(key, axis=0, return_inverse=True)
    cid = cid.reshape(-1)
    n = cid.max() + 1
    mean = np.zeros((n, 3))
    np.add.at(mean, cid, pos)
    mean /= np.bincount(cid, minlength=n)[:, None]
    tri = cid.reshape(-1, 3)
    keep = (tri[:, 0] != tri[:, 1]) & (tri[:, 1] != tri[:, 2]) & (tri[:, 0] != tri[:, 2])
    srt = np.sort(tri, axis=1)
    _, first = np.unique(srt, axis=0, return_index=True)
    uniq = np.zeros(len(tri), bool)
    uniq[first] = True
    keep &= uniq
    idx = np.nonzero(keep)[0]
    out = v.reshape(-1, 3)[idx].reshape(-1).copy()
    q = np.round(mean[cid.reshape(-1, 3)[idx].reshape(-1)] * 1024.0).clip(-32768, 32767).astype("<i2")
    out["x"], out["y"], out["z"] = q[:, 0], q[:, 1], q[:, 2]
    return base64.b64encode(out.tobytes()).decode("ascii"), len(tri), len(idx)


def node(n, cell, acc):
    t, before, after = simplify(n["t"], cell)
    acc[0] += before
    acc[1] += after
    return {"name": n["name"], "p": n["p"], "t": t, "children": [node(c, cell, acc) for c in n.get("children", [])]}


def main(check):
    for i in IDS:
        src = json.loads((DIR / f"{i}.json").read_text(encoding="utf-8"))
        for lod, cell in CELLS.items():
            acc = [0, 0]
            out = {"nodes": [node(n, cell, acc) for n in src["nodes"]], "source": f"{i}.json clustered {cell} (vehicle_lod.py)"}
            print(f"{i}_{lod}: {acc[0]} -> {acc[1]} triangles")
            if not check:
                (DIR / f"{i}_{lod}.json").write_text(json.dumps(out, separators=(",", ":")), encoding="utf-8")


if __name__ == "__main__":
    main("--check" in sys.argv)
