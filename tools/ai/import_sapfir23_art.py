#!/usr/bin/env python3
"""Bind approved V1.2 free meshes to the existing bundled Blockbench renderer.

The source model/atlas hashes must match the artist's manifest. Coordinates,
pivots, rotations, UVs and texture bytes are not edited. The renderer submits
quads, so a source triangle is represented as [a,b,c,c], with one zero-area half.
This preserves the original visible triangle rather than discarding it or
voxelising the model. Runtime-only texture binding/UV dimensions are explicit.
"""

from __future__ import annotations

import argparse
import base64
import copy
import hashlib
import json
from pathlib import Path


SOURCE_REF = "708275b1081f2e387ccfd6fca804fb55eab8f028"
APPROVED_MODEL_SHA256 = "7bb8ac954f9ef457c0a49871ac33eacb6bec5a5ffda10a4a05c7b756cb79797c"
APPROVED_ATLAS_SHA256 = "02e9a41b2c4560721db271b399720b4c3cd0be19734e8212df094193a4c937f8"


def digest(data: bytes) -> str:
    return hashlib.sha256(data).hexdigest()


def expected(root: Path) -> dict[Path, bytes]:
    source = root / "art/sapfir23/v1.2"
    manifest = json.loads((source / "asset-manifest.json").read_text(encoding="utf-8"))
    assert manifest["revision"] == "V1.2" and manifest["user_approved"] is True
    assert manifest["sha256"]["Sapfir-23.bbmodel"] == APPROVED_MODEL_SHA256, "approved model manifest changed"
    assert manifest["sha256"]["sapfir23-atlas.png"] == APPROVED_ATLAS_SHA256, "approved atlas manifest changed"
    original = (source / "Sapfir-23.bbmodel").read_bytes()
    assert digest(original) == manifest["sha256"]["Sapfir-23.bbmodel"], "source BBMODEL changed"
    model = json.loads(original)
    assert model["meta"]["model_format"] == "free"
    assert model["resolution"] == {"width": 256, "height": 256}
    assert len(model["elements"]) == 91
    atlas = base64.b64decode(model["textures"][0]["source"].split(",", 1)[1], validate=True)
    assert digest(atlas) == manifest["sha256"]["sapfir23-atlas.png"], "source atlas changed"
    if (source / "sapfir23-atlas.png").is_file():
        assert (source / "sapfir23-atlas.png").read_bytes() == atlas, "external and embedded atlases differ"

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
    assert (triangles, quads) == (64, 768), "approved face inventory changed"
    for texture in runtime["textures"]:
        texture["name"] = "radaraddon:textures/block/sapfir_23.png"
        texture["uv_width"] = model["resolution"]["width"]
        texture["uv_height"] = model["resolution"]["height"]
    encoded = (json.dumps(runtime, ensure_ascii=False, indent=2) + "\n").encode("utf-8")
    lo = [min(point[axis] for point in points) for axis in range(3)]
    hi = [max(point[axis] for point in points) for axis in range(3)]
    dimensions = [(hi[axis] - lo[axis]) / 16 for axis in range(3)]
    assert abs(dimensions[2] - 1.5) < 1e-12
    receipt = {
        "asset": "Sapfir-23", "revision": "V1.2", "source_ref": SOURCE_REF,
        "source_path": "art/sapfir23/v1.2/Sapfir-23.bbmodel",
        "source_sha256": digest(original), "runtime_model_sha256": digest(encoded),
        "texture_sha256": digest(atlas), "mesh_count": 91,
        "source_triangles": triangles, "source_quads": quads,
        "visible_triangles": triangles + 2 * quads,
        "bounds_model_units": [lo, hi], "dimensions_blocks_xyz": dimensions,
        "position_uv_pivot_rotation_changes": False,
        "runtime_adaptation": [
            "64 triangle faces use an identical final vertex for the quad-only draw API",
            "texture path points to the byte-identical packaged atlas",
            "free-model uv_width and uv_height explicitly use the approved 256-pixel atlas"
        ]
    }
    assets = root / "src/main/resources/assets/radaraddon"
    return {
        assets / "models/meshes/sapfir_23.bbmodel": encoded,
        assets / "models/meshes/sapfir_23.import.json": (json.dumps(receipt, indent=2) + "\n").encode(),
        assets / "textures/block/sapfir_23.png": atlas,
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
    print("PASS approved V1.2: 91 meshes / 1600 visible triangles, all vertices/UVs/pivots preserved, atlas SHA unchanged")
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
