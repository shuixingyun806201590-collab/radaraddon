"""Convert an art-branch glTF whose parts move by node TRS (rotations allowed) into a runtime vehicle mesh.

Same output as import_gltf_vehicle.py (vehicle_models/<id>.json, {"nodes":[{name, p, t, children}]}, 13-byte packed vertices),
for art that keeps its own axes and rigs parts with rotations in the rest pose - the boarding ladder (BL-1, GPT art on
art/boarding-ladder-20261026: X toward the aircraft, Y up, Z across; its rear stays rest rotated about Z).
- Every vertex is baked through its node's full rest world matrix (translation, rotation, scale), so the rest pose is
  exactly the art's; p is the node's world origin (its runtime pivot); normals go through the rotation.
- Plain mesh leaves ("*_surface_N") fold into their parent; named groups stay nodes with their children kept
  (a child moves inside its parent's transform at runtime, e.g. stay_mid_1 inside stay_1).
- Axes are kept as authored; the renderer turns the model (BoardingLadderRenderer).

Usage: python tools/ai/import_rigged_gltf.py <model.gltf> <out_id>
Texture: copy the model's palette PNG to textures/vehicle/<out_id>.png.
"""
from pathlib import Path
import json
import sys

import numpy as np

sys.path.insert(0, str(Path(__file__).resolve().parent))
from import_gltf_vehicle import load, accessor, pack, OUT  # noqa: E402


def trs(n):
    m = np.eye(4)
    if "matrix" in n:
        return np.array(n["matrix"], float).reshape(4, 4).T
    x, y, z, w = n.get("rotation", [0, 0, 0, 1])
    r = np.array([[1 - 2 * (y * y + z * z), 2 * (x * y - z * w), 2 * (x * z + y * w)],
                  [2 * (x * y + z * w), 1 - 2 * (x * x + z * z), 2 * (y * z - x * w)],
                  [2 * (x * z - y * w), 2 * (y * z + x * w), 1 - 2 * (x * x + y * y)]])
    m[:3, :3] = r @ np.diag(n.get("scale", [1, 1, 1]))
    m[:3, 3] = n.get("translation", [0, 0, 0])
    return m


def tris(g, bins, mesh, world):
    out = []
    rot = world[:3, :3]
    for prim in g["meshes"][mesh]["primitives"]:
        assert prim.get("mode", 4) == 4
        pos = accessor(g, bins, prim["attributes"]["POSITION"])
        nor = accessor(g, bins, prim["attributes"]["NORMAL"])
        uv = accessor(g, bins, prim["attributes"]["TEXCOORD_0"])
        idx = list(range(len(pos)))
        if "indices" in prim:
            a = g["accessors"][prim["indices"]]
            v = g["bufferViews"][a["bufferView"]]
            dt = {5121: np.uint8, 5123: np.uint16, 5125: np.uint32}[a["componentType"]]
            idx = np.frombuffer(bins[v["buffer"]], dt, a["count"], v.get("byteOffset", 0) + a.get("byteOffset", 0)).tolist()
        for t in range(0, len(idx), 3):
            tri = []
            for k in idx[t:t + 3]:
                p = world @ np.array([*pos[k], 1.0])
                n = rot @ np.array(nor[k])
                n = n / (np.linalg.norm(n) or 1)
                tri.append((p[0], p[1], p[2], uv[k][0], uv[k][1], n[0], n[1], n[2]))
            out.append(tri)
    return out


def convert(path):
    g, bins = load(path)

    def walk(i, parent):
        n = g["nodes"][i]
        world = parent @ trs(n)
        q = tris(g, bins, n["mesh"], world) if "mesh" in n else []
        kids = [walk(c, world) for c in n.get("children", [])]
        merged, keep = list(q), []
        for k in kids:
            if "_surface_" in k["name"] and not k["children"]:
                merged += k["q"]
            else:
                keep.append(k)
        return {"name": n.get("name", f"node{i}"), "p": [round(float(x), 5) for x in world[:3, 3]], "q": merged, "children": keep}

    def finish(n):
        n["n"] = len(n["q"])
        n["t"] = pack(n.pop("q"))
        for c in n["children"]:
            finish(c)
        return n

    roots = [walk(i, np.eye(4)) for i in g["scenes"][g.get("scene", 0)]["nodes"]]
    return {"nodes": [finish(r) for r in roots]}


def main(argv):
    data = convert(argv[1])
    data["source"] = argv[1].replace("\\", "/").split("/art/")[-1]
    OUT.mkdir(parents=True, exist_ok=True)
    (OUT / f"{argv[2]}.json").write_text(json.dumps(data, separators=(",", ":")), encoding="utf-8")

    def walk(ns, d=0):
        c = 0
        for n in ns:
            print("  " * d + f"{n['name']} p={n['p']} tris={n['n']}")
            c += n["n"] + walk(n["children"], d + 1)
        return c
    print(f"{argv[2]}: {walk(data['nodes'])} triangles")


if __name__ == "__main__":
    main(sys.argv)
