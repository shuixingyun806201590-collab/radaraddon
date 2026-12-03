#!/usr/bin/env python3
"""Bind the approved N001 V1.0 free meshes to the bundled BB renderer.

The original model, author approval and atlas must match their recorded hashes.
Coordinates, pivots, rotations, UVs and image bytes stay unchanged. A source
triangle becomes [a,b,c,c] for the renderer's quad draw API; its second half has
zero area. Texture lookup and 256-pixel UV dimensions are runtime metadata only.
"""

from __future__ import annotations

import argparse
import base64
import copy
import hashlib
import json
from pathlib import Path


SOURCE_REF = "58b3fdd762ad66119d04e55312feb39722cf6785"
APPROVED_MODEL_SHA256 = "4fe9658fa4bed4a9530518287a6cf4b9945425afc3ebbb30359f76cc58986708"
APPROVED_ATLAS_SHA256 = "bbe7a37b646fbc7ca7ecbd6f83f1727c22a388bf42f2f192deff24e3cc835443"


def digest(data: bytes) -> str:
    return hashlib.sha256(data).hexdigest()


def expected(root: Path) -> dict[Path, bytes]:
    source = root / "art/n001/v1.0"
    manifest = json.loads((source / "asset-manifest.json").read_bytes())
    approval_bytes = (source / "approval.json").read_bytes()
    approval = json.loads(approval_bytes)
    hashes = manifest["files_sha256"]
    assert manifest["revision"] == "V1.0" and manifest["status"] == "user approved"
    assert approval["accepted_revision"] == "V1.0"
    assert digest(approval_bytes) == hashes["approval.json"], "author approval changed"
    for name, checksum in (("N001.bbmodel", APPROVED_MODEL_SHA256), ("n001-atlas.png", APPROVED_ATLAS_SHA256)):
        assert hashes[name] == checksum and approval["accepted_asset_hashes"][name] == checksum, "approved source hash changed: " + name
    original = (source / "N001.bbmodel").read_bytes()
    assert digest(original) == APPROVED_MODEL_SHA256, "source BBMODEL changed"
    model = json.loads(original)
    assert model["meta"]["model_format"] == "free"
    assert model["resolution"] == {"width": 256, "height": 256}
    assert len(model["elements"]) == 78
    atlas = base64.b64decode(model["textures"][0]["source"].split(",", 1)[1], validate=True)
    assert digest(atlas) == APPROVED_ATLAS_SHA256, "source atlas changed"
    if (source / "n001-atlas.png").is_file():
        assert (source / "n001-atlas.png").read_bytes() == atlas, "external and embedded atlases differ"

    runtime = copy.deepcopy(model)
    triangles = quads = 0
    points = []
    for element in runtime["elements"]:
        assert element["type"] == "mesh", "unexpected element type"
        points.extend(element["vertices"].values())
        for face in element["faces"].values():
            indices = face["vertices"]
            assert len(indices) in (3, 4), "unhandled polygon"
            assert all(index in element["vertices"] and index in face["uv"] for index in indices)
            if len(indices) == 3:
                indices.append(indices[-1])
                triangles += 1
            else:
                quads += 1
    assert (triangles, quads) == (80, 736), "approved face inventory changed"
    for texture in runtime["textures"]:
        texture["name"] = "radaraddon:textures/block/n001.png"
        texture["uv_width"] = 256
        texture["uv_height"] = 256
    encoded = (json.dumps(runtime, ensure_ascii=False, indent=2) + "\n").encode("utf-8")
    lo = [min(point[axis] for point in points) for axis in range(3)]
    hi = [max(point[axis] for point in points) for axis in range(3)]
    dimensions = [(hi[axis] - lo[axis]) / 16 for axis in range(3)]
    assert dimensions == [0.937875875, 0.9439379375, 1.5], "approved size changed"
    receipt = {
        "asset": "N001", "revision": "V1.0", "source_ref": SOURCE_REF,
        "source_path": "art/n001/v1.0/N001.bbmodel", "source_sha256": digest(original),
        "approval_sha256": digest(approval_bytes), "runtime_model_sha256": digest(encoded),
        "texture_sha256": digest(atlas), "mesh_count": 78,
        "source_triangles": triangles, "source_quads": quads,
        "visible_triangles": triangles + 2 * quads,
        "bounds_model_units": [lo, hi], "dimensions_blocks_xyz": dimensions,
        "position_uv_pivot_rotation_changes": False,
        "runtime_adaptation": [
            "80 triangle faces use an identical final vertex for the quad-only draw API",
            "texture path points to the byte-identical packaged atlas",
            "free-model uv_width and uv_height explicitly use the approved 256-pixel atlas"
        ]
    }
    assets = root / "src/main/resources/assets/radaraddon"
    return {
        assets / "models/meshes/n001.bbmodel": encoded,
        assets / "models/meshes/n001.import.json": (json.dumps(receipt, indent=2) + "\n").encode(),
        assets / "textures/block/n001.png": atlas,
    }


def main() -> int:
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--root", type=Path, default=Path(__file__).resolve().parents[2])
    parser.add_argument("--check", action="store_true", help="check exact derived bytes without writing")
    args = parser.parse_args()
    files = expected(args.root.resolve())
    for path, content in files.items():
        if args.check:
            assert path.is_file() and path.read_bytes() == content, "runtime asset differs: " + str(path)
        else:
            path.parent.mkdir(parents=True, exist_ok=True)
            path.write_bytes(content)
    print("PASS approved N001 V1.0: 78 meshes / 1552 visible triangles, all vertices/UVs/pivots preserved, atlas SHA unchanged")
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
