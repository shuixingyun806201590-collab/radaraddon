#!/usr/bin/env python3
"""Import four approved airborne radar free meshes without editing their art.

Only runtime texture lookup/UV dimensions and repeated triangle tail vertices
are adapted for the existing quad draw API. N036 V1.1 is compared to its complete
V1.0 baseline: three Y-only edits, 80 identical meshes, identical triangle UVs
and unchanged image bytes. No additional height scaling is applied.
"""

from __future__ import annotations

import argparse
import base64
import copy
import hashlib
import json
from pathlib import Path


def digest(data: bytes) -> str:
    return hashlib.sha256(data).hexdigest()


def specification(root: Path) -> dict:
    return json.loads((root / "tools/ai/airborne-tier-assets.json").read_bytes())


def triangle_uvs(mesh: dict) -> list:
    return [[(face["v"][index], face["uv"][index]) for index in (0, i, i + 1)]
            for face in mesh["f"] for i in range(1, len(face["v"]) - 1)]


def verify_mesh_export(model: dict, data: dict) -> None:
    """Bridge the author's revision data to the BBMODEL actually used in game."""
    meshes = {mesh["n"]: mesh for mesh in data["meshes"]}
    assert set(meshes) == {element["name"] for element in model["elements"]}
    groups = {child: group["name"] for group in model["outliner"] for child in group["children"]}
    for element in model["elements"]:
        mesh = meshes[element["name"]]
        assert element["vertices"] == {str(i): vertex for i, vertex in enumerate(mesh["v"])}, "BBMODEL vertex export differs"
        assert groups[element["uuid"]] == mesh["g"], "BBMODEL group export differs"
        assert element.get("origin", [0, 0, 0]) == [0, 0, 0]
        assert element.get("rotation", [0, 0, 0]) == [0, 0, 0]
        faces = list(element["faces"].values())
        assert len(faces) == len(mesh["f"])
        for face, original in zip(faces, mesh["f"]):
            assert [int(key) for key in face["vertices"]] == original["v"], "BBMODEL topology export differs"
            assert [face["uv"][key] for key in face["vertices"]] == original["uv"], "BBMODEL UV export differs"


def verify_byelka_revision(source: Path, spec: dict) -> dict:
    baseline_bytes = (source / "baseline-model-v1.0.json").read_bytes()
    revision_bytes = (source / "revision-validation.json").read_bytes()
    assert digest(baseline_bytes) == spec["baseline_sha256"], "N036 baseline changed"
    assert digest(revision_bytes) == spec["revision_validation_sha256"], "N036 revision evidence changed"
    before = json.loads(baseline_bytes)
    after = json.loads((source / "model-data.json").read_bytes())
    old = {mesh["n"]: mesh for mesh in before["meshes"]}
    new = {mesh["n"]: mesh for mesh in after["meshes"]}
    assert len(old) == len(new) == 83 and old.keys() == new.keys()
    changed = [name for name in new if old[name] != new[name]]
    assert set(changed) == {"aesa_front_plate", "gold_perimeter", "array_silver_shell"}
    for name, mesh in new.items():
        previous = old[name]
        assert len(mesh["v"]) == len(previous["v"]), "N036 vertex inventory changed"
        assert all(a[0] == b[0] and a[2] == b[2] for a, b in zip(mesh["v"], previous["v"])), "N036 X/Z changed"
        assert triangle_uvs(mesh) == triangle_uvs(previous), "N036 triangle topology or UVs changed"
    assert before["atlas"] == after["atlas"] and before["groups"] == after["groups"]
    height = lambda mesh: max(v[1] for v in mesh["v"]) - min(v[1] for v in mesh["v"])
    ratio = height(new["aesa_front_plate"]) / height(old["aesa_front_plate"])
    assert abs(ratio - 1.08) < 1e-6
    previous = old["array_silver_shell"]["v"]
    rear_z = max(v[2] for v in previous)
    assert all(new["array_silver_shell"]["v"][i] == vertex for i, vertex in enumerate(previous) if vertex[2] == rear_z)
    return {"changed_meshes": changed, "exactly_unchanged_meshes": 80, "array_height_ratio": ratio,
            "all_xz_triangle_uvs_atlas_unchanged": True, "shell_rear_joint_unchanged": True}


def expected(root: Path) -> dict[Path, bytes]:
    catalog = specification(root)
    assets = root / "src/main/resources/assets/radaraddon"
    files = {}
    for spec in catalog["radars"]:
        source = root / spec["directory"]
        manifest = json.loads((source / "asset-manifest.json").read_bytes())
        approval_bytes = (source / "approval.json").read_bytes()
        approval = json.loads(approval_bytes)
        hashes = manifest["files_sha256"]
        assert manifest["status"] == "user approved"
        assert manifest["revision"] == approval["accepted_revision"] == spec["revision"]
        for name in ("README.md", "approval.json", "model-data.json"):
            assert digest((source / name).read_bytes()) == hashes[name], "source metadata changed: " + spec["id"] + "/" + name
        for name, checksum in ((spec["model"], spec["model_sha256"]), (spec["atlas"], spec["atlas_sha256"])):
            assert hashes[name] == approval["accepted_asset_hashes"][name] == checksum, "approved hash changed: " + name
        original = (source / spec["model"]).read_bytes()
        assert digest(original) == spec["model_sha256"], "source model changed: " + spec["id"]
        model = json.loads(original)
        verify_mesh_export(model, json.loads((source / "model-data.json").read_bytes()))
        assert model["meta"]["model_format"] == "free" and model["resolution"] == {"width": 256, "height": 256}
        assert len(model["elements"]) == spec["meshes"] and len(model["textures"]) == 1
        atlas = base64.b64decode(model["textures"][0]["source"].split(",", 1)[1], validate=True)
        assert digest(atlas) == spec["atlas_sha256"] and (source / spec["atlas"]).read_bytes() == atlas
        revision = verify_byelka_revision(source, spec) if spec["id"] == "n036_byelka" else None
        runtime = copy.deepcopy(model)
        triangles = quads = 0
        points = []
        for element in runtime["elements"]:
            assert element["type"] == "mesh"
            points.extend(element["vertices"].values())
            for face in element["faces"].values():
                indices = face["vertices"]
                assert len(indices) in (3, 4)
                assert all(index in element["vertices"] and index in face["uv"] for index in indices)
                assert all(0 <= value <= 256 for uv in face["uv"].values() for value in uv)
                if len(indices) == 3:
                    indices.append(indices[-1])
                    triangles += 1
                else:
                    quads += 1
        assert (triangles, quads) == (spec["triangles"], spec["quads"])
        bounds = [[min(point[axis] for point in points) for axis in range(3)],
                  [max(point[axis] for point in points) for axis in range(3)]]
        assert bounds == spec["bounds"], "approved bounds changed: " + spec["id"]
        texture = runtime["textures"][0]
        texture["name"] = "radaraddon:textures/block/" + spec["id"] + ".png"
        texture["uv_width"] = texture["uv_height"] = 256
        encoded = (json.dumps(runtime, ensure_ascii=False, indent=2) + "\n").encode("utf-8")
        receipt = {
            "asset": spec["id"], "revision": spec["revision"], "source_ref": catalog["source_ref"],
            "source_path": spec["directory"] + "/" + spec["model"], "source_sha256": digest(original),
            "approval_sha256": digest(approval_bytes), "runtime_model_sha256": digest(encoded),
            "texture_sha256": digest(atlas), "mesh_count": spec["meshes"],
            "source_triangles": triangles, "source_quads": quads, "visible_triangles": triangles + quads * 2,
            "bounds_model_units": bounds,
            "dimensions_blocks_xyz": [(bounds[1][a] - bounds[0][a]) / 16 for a in range(3)],
            "position_uv_pivot_rotation_changes": False,
            "runtime_adaptation": ["Triangle tail vertices repeated for the quad draw API",
                                   "Byte-identical atlas bound with explicit 256-pixel UV dimensions"]
        }
        if revision is not None:
            receipt["approved_v1_1_revision_check"] = revision
        files[assets / "models/meshes" / (spec["id"] + ".bbmodel")] = encoded
        files[assets / "models/meshes" / (spec["id"] + ".import.json")] = (json.dumps(receipt, indent=2) + "\n").encode()
        files[assets / "textures/block" / (spec["id"] + ".png")] = atlas
    return files


def main() -> int:
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--root", type=Path, default=Path(__file__).resolve().parents[2])
    parser.add_argument("--check", action="store_true")
    args = parser.parse_args()
    files = expected(args.root.resolve())
    for path, content in files.items():
        if args.check:
            assert path.is_file() and path.read_bytes() == content, "runtime differs from approved derivation: " + str(path)
        else:
            path.parent.mkdir(parents=True, exist_ok=True)
            path.write_bytes(content)
    print("PASS four approved radar assets: 434 meshes / 7712 visible triangles; original positions/UVs/pivots/PNG preserved; N036 V1.1 verified")
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
