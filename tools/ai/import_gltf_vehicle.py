"""Convert an art-branch vehicle glTF (art/tor, art/gepard, art/t72, art/wrecks) into a runtime vehicle mesh.

Output: assets/radaraddon/vehicle_models/<id>.json = {"nodes":[{name, p:[x,y,z], t:"<base64>", children:[...]}]}
- t = packed triangles, 3 vertices each, 13 bytes per vertex, little-endian:
  int16 x,y,z (blocks * 1024), uint16 u,v (* 65535), int8 nx,ny,nz (* 127). Decoded once by VehicleModels.
- Coordinates are model space in blocks: glTF +Y up, vehicle front +Z, origin on the ground at the hull centre.
  Node translations are baked into the vertices; p is the node origin in model space (the runtime rotation pivot).
- Nodes scaled to 0 in the rest pose (launch plumes, spent cases) are dropped. The art uses no node rotations.
- UVs are used as-is (glTF and Minecraft both have the origin top-left).
Texture: copy the model's palette PNG to textures/vehicle/<id>.png.

Usage: python tools/ai/import_gltf_vehicle.py <model.gltf> <out_id>
"""
from pathlib import Path
import base64
import json
import struct
import sys

ROOT = Path(__file__).resolve().parents[2]
OUT = ROOT / "src/main/resources/assets/radaraddon/vehicle_models"
SIZES = {"SCALAR": 1, "VEC2": 2, "VEC3": 3, "VEC4": 4}


def load(path):
    path = Path(path)
    g = json.loads(path.read_text(encoding="utf-8"))
    bins = []
    for b in g["buffers"]:
        uri = b["uri"]
        bins.append(base64.b64decode(uri.split(",", 1)[1]) if uri.startswith("data:") else (path.parent / uri).read_bytes())
    return g, bins


def accessor(g, bins, i):
    a = g["accessors"][i]
    assert a["componentType"] == 5126, "float accessors only"
    v = g["bufferViews"][a["bufferView"]]
    n = SIZES[a["type"]]
    stride = v.get("byteStride", 4 * n)
    base = v.get("byteOffset", 0) + a.get("byteOffset", 0)
    data = bins[v["buffer"]]
    return [struct.unpack_from("<" + "f" * n, data, base + k * stride) for k in range(a["count"])]


SCALE = 1024


def pack(tris):
    out = bytearray()
    for tri in tris:
        for (x, y, z, u, v, nx, ny, nz) in tri:
            out += struct.pack("<hhhHHbbb", round(x * SCALE), round(y * SCALE), round(z * SCALE),
                               max(0, min(65535, round(u * 65535))), max(0, min(65535, round(v * 65535))),
                               round(nx * 127), round(ny * 127), round(nz * 127))
    return base64.b64encode(bytes(out)).decode("ascii")


def mesh_quads(g, bins, mesh, offset):
    out = []
    for prim in g["meshes"][mesh]["primitives"]:
        assert prim.get("mode", 4) == 4 and "indices" not in prim, "non-indexed triangles expected"
        pos = accessor(g, bins, prim["attributes"]["POSITION"])
        nor = accessor(g, bins, prim["attributes"]["NORMAL"])
        uv = accessor(g, bins, prim["attributes"]["TEXCOORD_0"])
        for t in range(0, len(pos), 3):
            out.append([(pos[k][0] + offset[0], pos[k][1] + offset[1], pos[k][2] + offset[2],
                         uv[k][0], uv[k][1], nor[k][0], nor[k][1], nor[k][2]) for k in (t, t + 1, t + 2)])
    return out


def convert(path):
    g, bins = load(path)

    def walk(i, parent):
        n = g["nodes"][i]
        assert "rotation" not in n and "matrix" not in n, "art rest pose has no rotations"
        if "scale" in n and min(n["scale"]) == 0:
            return None
        t = n.get("translation", [0, 0, 0])
        origin = [parent[0] + t[0], parent[1] + t[1], parent[2] + t[2]]
        q = mesh_quads(g, bins, n["mesh"], origin) if "mesh" in n else []
        kids = [c for c in (walk(c, origin) for c in n.get("children", [])) if c is not None]
        # Fold plain mesh leaves ("*_surface_N") into their parent so only meaningful pivots stay as nodes.
        merged, keep = list(q), []
        for k in kids:
            if k["name"].split("_surface_")[0] != k["name"] and not k["children"]:
                merged += k["q"]
            else:
                keep.append(k)
        return {"name": n.get("name", f"node{i}"), "p": [round(x, 5) for x in origin], "q": merged, "children": keep}

    def finish(n):
        n["n"] = len(n["q"])
        n["t"] = pack(n.pop("q"))
        for c in n["children"]:
            finish(c)
        return n

    roots = [r for r in (walk(i, [0, 0, 0]) for i in g["scenes"][g.get("scene", 0)]["nodes"]) if r is not None]
    return {"nodes": [finish(r) for r in roots]}


def stats(nodes):
    count, names = 0, []
    for n in nodes:
        names.append(n["name"])
        c, sub = stats(n["children"])
        count += n["n"] + c
        names += sub
    return count, names


def main(argv):
    data = convert(argv[1])
    data["source"] = argv[1].replace("\\", "/").split("/art/")[-1]
    OUT.mkdir(parents=True, exist_ok=True)
    (OUT / f"{argv[2]}.json").write_text(json.dumps(data, separators=(",", ":")), encoding="utf-8")
    count, names = stats(data["nodes"])
    print(f"{argv[2]}: {count} triangles, nodes {names}")


if __name__ == "__main__":
    main(sys.argv)
