"""Validate both shipped meshes, slot transforms and language keys. No game JVM."""
import json
import math
import re
from collections import Counter
from pathlib import Path

ROOT = Path(__file__).resolve().parents[3]
RES = ROOT / "src/main/resources"
ASSETS = RES / "assets/radaraddon"
MODELS = ASSETS / "models"
SLOTS = MODELS / "block/combined_payload"
JAVA = ROOT / "src/main/java/com/yourname/radaraddon"


def read(path):
    def unique(pairs):
        out = {}
        for k, v in pairs:
            if "medium_radar_" in k or "medium_missile" in k:
                assert k not in out, k
            out[k] = v
        return out
    return json.loads(path.read_text("utf8"), object_pairs_hook=unique)


def validate_faces(obj):
    vertices, uv, faces = [], [], []
    for line in obj.read_text("ascii").splitlines():
        kind, *parts = line.split()
        if kind == "v":
            vertices.append(tuple(float(p) - .5 for p in parts))
        if kind == "vt":
            uv.append(tuple(map(float, parts)))
        if kind == "f":
            faces.append([tuple(int(i) - 1 for i in p.split("/")) for p in parts])
    assert all(0 < t < 1 for pair in uv for t in pair)
    edges = Counter()
    for corners in faces:
        assert len(corners) in (3, 4)
        face = [p for p, t in corners]
        edges.update(zip(face, face[1:] + face[:1]))
        assert all(0 <= p < len(vertices) and 0 <= t < len(uv) for p, t in corners)
        # Test every triangle of the fan in both the face plane and the atlas.
        for i in range(1, len(corners) - 1):
            tri = [corners[k] for k in (0, i, i + 1)]
            for points in ([vertices[p] for p, t in tri], [uv[t] for p, t in tri]):
                a, b, c = points
                u = [x - y for x, y in zip(b, a)]
                v = [x - y for x, y in zip(c, a)]
                area = max(abs(u[i] * v[j] - u[j] * v[i]) for i in range(len(a)) for j in range(i))
                assert area > 1e-10, (obj, tri)
    assert all(edges[a, b] == edges[b, a] == 1 for a, b in edges)
    print(obj.name, len(faces), "faces paired and non-degenerate")
    return vertices


def measure(vertices, wing, tail):
    assert math.isclose(max(z for x, y, z in vertices) - min(z for x, y, z in vertices), 3.66)
    shell = [x for x, y, z in vertices if math.isclose(z, -1.38)]
    assert .18 < max(shell) - min(shell) < .20
    for sign, span in ((-1, wing), (1, tail)):
        radius = max(math.hypot(x, y) for x, y, z in vertices if sign * z > 0)
        assert math.isclose(2 * radius, span, abs_tol=.001)
    assert max(y for x, y, z in vertices) + .5 - .071 < 10 / 16
    lug = max(y for x, y, z in vertices if abs(x) < .03)
    assert 0 <= lug + .5 - .071 - 9 / 16 < .001


def validate(name, wing, tail):
    entity = name if name.endswith("_a") else name + "_missile"
    obj = MODELS / f"custom/air_rounds/{name}.obj"
    measure(validate_faces(obj), wing, tail)
    assert read(MODELS / f"item/{name}.json")["parent"] == f"radaraddon:custom/air_rounds/{name}"
    assert read(obj.with_suffix(".json"))["model"] == f"radaraddon:models/custom/air_rounds/{name}.obj"
    assert f"map_Kd radaraddon:block/air_rounds/{name}" in obj.with_suffix(".mtl").read_text()
    assert (ASSETS / f"textures/block/air_rounds/{name}.png").read_bytes().startswith(b"\x89PNG")
    rack = read(MODELS / f"block/{name}_rack.json")["children"]
    assert rack["round"]["transform"] == {"translation": [0, -.071, 0]}
    assert rack["pylon"] == {"parent": "radaraddon:block/rack"}
    for lang in ("zh_cn", "en_us"):
        rows = read(ASSETS / f"lang/{lang}.json")
        keys = [f"item.radaraddon.{name}", f"entity.radaraddon.{entity}"]
        keys.extend(f"item.radaraddon.{name}.description_{i}" for i in range(6))
        if name.endswith("_d"):
            keys.append("block.radaraddon.medium_radar_d_rack")
        for key in keys:
            assert rows[key] and not re.search(r"(?i)aim[- ]?\d|amraam|raytheon|hughes|雷神|休斯|洛克希德", rows[key]), key
    for tag in ("missile", "chunk_free_weapons"):
        values = read(RES / f"data/radaraddon/tags/entity_types/{tag}.json")["values"]
        assert sum(isinstance(v, dict) and v["id"] == "radaraddon:" + entity for v in values) == 1


def main():
    validate("medium_radar_a", .530, .530)
    validate("medium_radar_d", .450, .456)
    slots = list(SLOTS.glob("*_medium_radar_a.json"))
    assert len(slots) == 7
    for path in slots:
        alt = path.with_name(path.name.replace("medium_radar_a", "medium_radar_d"))
        assert path.read_text().replace("medium_radar_a", "medium_radar_d") == alt.read_text()
    for path in ("client/MunitionDisplay.java", "client/WeaponEchoDisplay.java",
                 "bread/client/renderer/SingleRailRoundRenderer.java"):
        assert "pose.scale(" not in (JAVA / path).read_text("utf8")
    assert "ItemDisplayContext.NONE" in (JAVA / "bread/client/renderer/SingleRailRoundRenderer.java").read_text("utf8")
    print("PASS 7 reserved slots, textures, registration tags, language, scales and mesh integrity")


if __name__ == "__main__":
    main()
