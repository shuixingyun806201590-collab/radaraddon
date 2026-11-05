"""HELI-IRCM-INT: import the three pinned R4 appearances without changing the art.

Full SamModels keep authored +Y up / -Z front, world-space vertices and absolute
pivots. Empty ready/launch tracks freeze the authored rest pose. The head's yaw
and pitch hierarchy stays intact; split resources use their own pivot frames.
Wingtip OBJ meshes add only the agreed block placement offset. Forge flip_v=false
keeps the glTF top-left UVs. PNGs are copied byte-for-byte, including the right pod.

Run this script to regenerate owned resources; --check compares without writing.
Block/item model JSONs and registration are deliberately outside this importer.
"""
from __future__ import annotations

import argparse
import copy
import hashlib
import json
import math
from pathlib import Path
import sys

sys.path.insert(0, str(Path(__file__).resolve().parent))
from import_sea_sparrow import accessor, apply, glb, mat, mul  # noqa: E402

ROOT = Path(__file__).resolve().parents[2]
SOURCE = Path("docs/ai/assets/heli_ircm_20261105")
ASSETS = Path("src/main/resources/assets/radaraddon")
ART_COMMIT = "9f60861866fe1b8846483e49c34fb0a8262ce726"
PINNED_SHA256 = {
    "heli_ircm.glb": "8d4ca3c40bd4e6a4d9494585ca250fb6c4148683a15155ef676ac5971c4e2102",
    "heli_ircm.png": "95dd6cb940054bb2a07b4eefb80db3b225103a115abac9a7f32c4311edb56dbd",
    "heli_ircm_lateral.glb": "14c69fc2da713adfa786b7f22c80d9fa8e653631e23e2c2e2b807b687e82adb5",
    "heli_ircm_lateral.png": "3ca9c3154c0ba749b43662926cd9df4e6d967cc6ac940f7e2f8e8ed8d5eb0ce7",
    "heli_ircm_lateral_right.glb": "a34300fe2bff9b3e777e16fbb825fddf294ccd572b411dd0bb8e2d4cf24c3e96",
}
VARIANTS = (
    ("heli_ircm", "heli_ircm_pod", "heli_ircm.png", (0.5, 0.27, 0.5)),
    ("heli_ircm_lateral", "heli_ircm_wingtip_left", "heli_ircm_lateral.png", (0.5, 0.30, 0.5)),
    ("heli_ircm_lateral_right", "heli_ircm_wingtip_right", "heli_ircm_lateral.png", (0.5, 0.30, 0.5)),
)
YAW_ORIGIN = (0.0, 0.19, -0.52)
PITCH_ORIGIN = (0.0, -0.065, -0.52)
IDENTITY = [[int(i == j) for j in range(4)] for i in range(4)]


def rounded(values):
    return [round(float(v), 9) or 0.0 for v in values]


def json_bytes(value, *, pretty=False):
    return (json.dumps(value, ensure_ascii=False, allow_nan=False,
                       indent=2 if pretty else None,
                       separators=None if pretty else (",", ":")) + "\n").encode("utf-8")


def normal_matrix(m):
    # Inverse transpose of the linear world transform. Source has no negative scale.
    a, b, c = m[0][:3]
    d, e, f = m[1][:3]
    g, h, i = m[2][:3]
    cof = [[e*i-f*h, f*g-d*i, d*h-e*g],
           [c*h-b*i, a*i-c*g, b*g-a*h],
           [b*f-c*e, c*d-a*f, a*e-b*d]]
    det = a*cof[0][0] + b*cof[0][1] + c*cof[0][2]
    if det <= 1e-12:
        raise ValueError("Singular or mirrored authored transform")
    return [[v / det for v in row] for row in cof]


def mesh_quads(doc, blob, mesh, world):
    out = []
    normals = normal_matrix(world)
    for primitive in doc["meshes"][mesh]["primitives"]:
        if primitive.get("mode", 4) != 4 or primitive.get("material", 0) != 0:
            raise ValueError("Expected the R4 triangle mesh with its single material")
        attrs = primitive["attributes"]
        positions = accessor(doc, blob, attrs["POSITION"])
        uv = accessor(doc, blob, attrs["TEXCOORD_0"])
        authored_normals = accessor(doc, blob, attrs["NORMAL"])
        if not (len(positions) == len(uv) == len(authored_normals)):
            raise ValueError("Mismatched vertex attributes")
        indices = ([int(x[0]) for x in accessor(doc, blob, primitive["indices"])]
                   if "indices" in primitive else list(range(len(positions))))
        if len(indices) % 3:
            raise ValueError("Incomplete triangle")
        vertices = []
        for p, tex, n in zip(positions, uv, authored_normals):
            nn = [sum(normals[j][k] * n[k] for k in range(3)) for j in range(3)]
            length = math.sqrt(sum(v*v for v in nn))
            if length < 1e-12 or not all(0 <= v <= 1 for v in tex):
                raise ValueError("Invalid normal or UV outside the source atlas")
            vertices.append(rounded((*apply(world, p), *tex, *(v/length for v in nn))))
        for start in range(0, len(indices), 3):
            a, b, c = indices[start:start + 3]
            # SamNode emits quads; a duplicated final corner keeps the triangle.
            out.append(vertices[a] + vertices[b] + vertices[c] + vertices[c])
    return out


def import_model(path, texture_bytes):
    doc, blob = glb(path)
    if len(doc.get("materials", [])) != 1 or len(doc.get("images", [])) != 1:
        raise ValueError("Expected one original embedded atlas")
    material = doc["materials"][0]
    if material.get("alphaMode") != "MASK" or material.get("alphaCutoff", .5) != .5:
        raise ValueError("Unexpected authored alpha mode")
    view = doc["bufferViews"][doc["images"][0]["bufferView"]]
    start = view.get("byteOffset", 0)
    if blob[start:start + view["byteLength"]] != texture_bytes:
        raise ValueError("Embedded GLB image differs from the copied PNG")
    seen, names = set(), set()

    def walk(index, parent):
        if index in seen:
            raise ValueError("Repeated node or cycle in source hierarchy")
        seen.add(index)
        authored = doc["nodes"][index]
        name = authored["name"]
        if name in names:
            raise ValueError("Duplicate authored node name")
        names.add(name)
        if "skin" in authored or "weights" in authored:
            raise ValueError("Unexpected skinned or morphed source")
        local = ([[authored["matrix"][j*4+i] for j in range(4)] for i in range(4)]
                 if "matrix" in authored else mat(authored))
        world = mul(parent, local)
        normal_matrix(world)
        empty = {"p": [], "r": [], "s": []}
        return {"name": name, "cell": -1, "p": rounded(apply(world, (0, 0, 0))),
                "r": [0, 0, 0],
                "q": mesh_quads(doc, blob, authored["mesh"], world) if "mesh" in authored else [],
                "children": [walk(child, world) for child in authored.get("children", [])],
                "ready": empty, "launch": {"p": [], "r": [], "s": []}}

    roots = [walk(i, IDENTITY) for i in doc["scenes"][doc.get("scene", 0)]["nodes"]]
    if len(seen) != len(doc["nodes"]):
        raise ValueError("Source has nodes outside its active scene")
    return roots


def walk_nodes(nodes):
    for node in nodes:
        yield node
        yield from walk_nodes(node["children"])


def node_by_name(nodes, name):
    return next(n for n in walk_nodes(nodes) if n["name"] == name)


def shift(nodes, origin):
    for node in walk_nodes(nodes):
        node["p"] = rounded(node["p"][a] - origin[a] for a in range(3))
        for q in node["q"]:
            for k in range(0, 32, 8):
                q[k:k+3] = rounded(q[k+a] - origin[a] for a in range(3))
    return nodes


def summary(nodes):
    parts = list(walk_nodes(nodes))
    positions = [q[k:k+3] for n in parts for q in n["q"] for k in (0, 8, 16)]
    return {"triangles": sum(len(n["q"]) for n in parts), "nodes": len(parts),
            "bounds": [[min(p[a] for p in positions) for a in range(3)],
                       [max(p[a] for p in positions) for a in range(3)]],
            "pivots": {n["name"]: n["p"] for n in parts}}


def obj_bytes(model_id, nodes, offset):
    lines = ["# R4 static game appearance; source geometry, UVs and normals preserved.",
             "# UV origin top-left: Forge model must use flip_v=false.",
             f"mtllib radaraddon:models/block/{model_id}.mtl",
             f"usemtl {model_id}", "s off"]
    index = 1
    for node in walk_nodes(nodes):
        if not node["q"]:
            continue
        lines.append("o " + node["name"])
        for q in node["q"]:
            for k in (0, 8, 16):
                p = rounded(q[k+a] + offset[a] for a in range(3))
                lines.append("v " + " ".join(str(v) for v in p))
                lines.append("vt " + " ".join(str(v) for v in q[k+3:k+5]))
                lines.append("vn " + " ".join(str(v) for v in q[k+5:k+8]))
            lines.append("f " + " ".join(f"{i}/{i}/{i}" for i in range(index, index+3)))
            index += 3
    return ("\n".join(lines) + "\n").encode("utf-8")


def generate():
    for filename, expected in PINNED_SHA256.items():
        actual = hashlib.sha256((ROOT / SOURCE / filename).read_bytes()).hexdigest()
        if actual != expected:
            raise ValueError(f"{filename} is not the pinned R4 source ({actual})")
    outputs = {}
    contract = {"schema_version": 1, "art_commit": ART_COMMIT, "art_revision": "R4",
                "source_sha256": PINNED_SHA256, "frame": "+Y up; -Z front; one GLB unit per block",
                "sam_coordinates": "authored world vertices and absolute pivots; no axis conversion",
                "uv": "source UV unchanged; top-left origin; Forge OBJ flip_v=false",
                "pose": "static authored rest pose; no imported animation tracks",
                "variants": {}, "segments": {}}

    def sam(model_id, source_name, texture, nodes, origin=(0, 0, 0)):
        source = f"{source_name}.glb @ art/heli-ircm-pod-20261105 {ART_COMMIT}; R4 static appearance"
        outputs[ASSETS / "sam_models" / f"{model_id}.json"] = json_bytes(
            {"nodes": nodes, "source": source, "source_sha256": PINNED_SHA256[source_name + ".glb"],
             "split_origin": list(origin)})
        outputs[ASSETS / "textures/sam" / f"{model_id}.png"] = texture

    for source_name, model_id, texture_name, offset in VARIANTS:
        texture = (ROOT / SOURCE / texture_name).read_bytes()
        nodes = import_model(ROOT / SOURCE / f"{source_name}.glb", texture)
        sam(model_id, source_name, texture, nodes)
        contract["variants"][model_id] = {
            "source": f"{source_name}.glb", "source_texture": texture_name,
            "sam_model": f"sam_models/{model_id}.json", "texture": f"textures/sam/{model_id}.png",
            "world_offset": list(offset), "geometry": summary(nodes)}
        if source_name == "heli_ircm":
            yaw = node_by_name(nodes, "head_yaw")
            pitch = node_by_name(nodes, "head_pitch")
            if tuple(yaw["p"]) != YAW_ORIGIN or tuple(pitch["p"]) != PITCH_ORIGIN:
                raise ValueError("R4 head pivots differ from the agreed contract")
            body = copy.deepcopy(nodes)
            for n in walk_nodes(body):
                n["children"] = [c for c in n["children"] if c["name"] != "head_yaw"]
            yaw_only = copy.deepcopy(yaw)
            yaw_only["children"] = []
            segments = (("body", body, (0, 0, 0)),
                        ("head_yaw", [yaw_only], YAW_ORIGIN),
                        ("head_pitch", [copy.deepcopy(pitch)], PITCH_ORIGIN))
            for suffix, part, origin in segments:
                segment_id = model_id + "_" + suffix
                shift(part, origin)
                sam(segment_id, source_name, texture, part, origin)
                contract["segments"][segment_id] = {
                    "split_origin": list(origin), "geometry": summary(part)}
            contract["head_hierarchy"] = {
                "parent": "head_yaw", "child": "head_pitch",
                "yaw_origin": list(YAW_ORIGIN), "pitch_origin": list(PITCH_ORIGIN),
                "pitch_from_yaw": rounded(PITCH_ORIGIN[a] - YAW_ORIGIN[a] for a in range(3))}
        else:
            outputs[ASSETS / "models/block" / f"{model_id}.obj"] = obj_bytes(model_id, nodes, offset)
            outputs[ASSETS / "models/block" / f"{model_id}.mtl"] = (
                f"newmtl {model_id}\nKd 1 1 1\nd 1\nmap_Kd radaraddon:sam/{model_id}\n").encode("utf-8")
            contract["variants"][model_id]["obj"] = {
                "path": f"models/block/{model_id}.obj", "vertex_offset": list(offset),
                "flip_v": False, "material_texture": f"radaraddon:sam/{model_id}"}
    contract["generated_files"] = [str(p) for p in sorted(outputs)]
    outputs[SOURCE / "runtime_contract.json"] = json_bytes(contract, pretty=True)
    return outputs, contract


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--check", action="store_true", help="compare generated content without writing")
    args = parser.parse_args()
    outputs, contract = generate()
    changed = []
    for relative, contents in outputs.items():
        path = ROOT / relative
        if args.check:
            if not path.is_file() or path.read_bytes() != contents:
                changed.append(str(relative))
        else:
            path.parent.mkdir(parents=True, exist_ok=True)
            path.write_bytes(contents)
    if changed:
        raise SystemExit("Generated resources differ:\n" + "\n".join(changed))
    for model_id, info in contract["variants"].items():
        print(f"{model_id}: {info['geometry']['triangles']} triangles, "
              f"{info['geometry']['nodes']} nodes; placement {info['world_offset']}")
    print(f"{'CHECK PASS' if args.check else 'Generated'}: {len(outputs)} resources; pinned R4 source and embedded PNGs match")


if __name__ == "__main__":
    main()
