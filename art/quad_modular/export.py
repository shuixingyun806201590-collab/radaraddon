"""Export the signed-off V11 mesh and atlas with Blockbench's original per-face UVs."""
import base64
import io
import json
from pathlib import Path

from PIL import Image

HERE = Path(__file__).resolve().parent
ASSETS = HERE.parents[1] / "src/main/resources/assets/radaraddon"
MODELS = ASSETS / "models/block/quad_modular"
ATLAS = ASSETS / "textures/block/quad_modular"
MODEL = json.loads((HERE / "quad_v11.bbmodel").read_text(encoding="utf-8"))
MESHES = {entry["uuid"]: entry for entry in MODEL["elements"]}


def save_json(path, value):
    path.parent.mkdir(parents=True, exist_ok=True)
    path.write_text(json.dumps(value, indent=2) + "\n", encoding="utf-8")


def export(name, group, origin, folded=False):
    vertices, texcoords, faces = {}, {}, []

    def index(table, value):
        if value not in table:
            table[value] = len(table) + 1
        return table[value]

    def append(children):
        for child in children:
            if isinstance(child, dict):
                if folded:
                    append(child["children"])
                continue
            mesh = MESHES[child]
            for face in mesh["faces"].values():
                points = []
                for key in face["vertices"]:
                    vertex = tuple((v - o) / 16 for v, o in zip(mesh["vertices"][key], origin))
                    uv = tuple(v / 256 for v in face["uv"][key])
                    points.append(f"{index(vertices, vertex)}/{index(texcoords, uv)}")
                faces.append("f " + " ".join(points))

    append(group["children"])
    lines = ["mtllib radaraddon:models/block/quad_modular/shell.mtl", "usemtl shell"]
    lines += ["v " + " ".join(f"{v:.7f}" for v in xyz) for xyz in vertices]
    lines += ["vt " + " ".join(f"{v:.7f}" for v in uv) for uv in texcoords]
    (MODELS / f"{name}.obj").write_text("\n".join(lines + faces) + "\n", encoding="ascii")
    descriptor(name, name)


def descriptor(name, geometry, cluster=False):
    model = {"parent": "minecraft:block/block", "loader": "forge:obj",
             "model": f"radaraddon:models/block/quad_modular/{geometry}.obj",
             "automatic_culling": False, "flip_v": False, "shade_quads": True,
             "textures": {"particle": "radaraddon:block/quad_modular/shell"}}
    if cluster:
        model["mtl_override"] = "radaraddon:models/block/quad_modular/cluster.mtl"
    save_json(MODELS / f"{name}.json", model)


def main():
    MODELS.mkdir(parents=True, exist_ok=True)
    ATLAS.mkdir(parents=True, exist_ok=True)
    original = base64.b64decode(MODEL["textures"][0]["source"].split(",", 1)[1])
    (ATLAS / "shell.png").write_bytes(original)
    image = Image.open(io.BytesIO(original)).convert("RGBA")
    # Exchange just the existing nose-band paint. Keep its square shading and the UV layout.
    for y in range(image.height):
        for x in range(image.width):
            r, g, b, a = image.getpixel((x, y))
            if r > 1.5 * g and r > 1.5 * b:
                image.putpixel((x, y), (min(255, r + 28), min(220, r), b, a))
    image.save(ATLAS / "cluster.png")
    for name in ("shell", "cluster"):
        (MODELS / f"{name}.mtl").write_text(
            f"newmtl shell\nKd 1 1 1\nd 1\nmap_Kd radaraddon:block/quad_modular/{name}\n", encoding="ascii")
    rack = MODEL["outliner"][0]["children"]
    export("frame", rack[0], (0, 0, -48))
    export("tip_frame", rack[5], (0, 0, 32))
    sections = MODEL["outliner"][1]["children"]
    for name, section in [("engine", 0), ("fuel", 1), ("charge", 2), ("gps", 4), ("he", 5)]:
        # Centre the one-lane mesh on (8,8) in each model. Z is local to this section.
        origin = (4.24 - 8, 11.76 - 8, -48 + 16 * section)
        export(name, sections[section], origin)
    export("folded", sections[0], (-3.76, 3.76, -48), folded=True)
    for i, wing in enumerate(ch for ch in sections[0]["children"] if isinstance(ch, dict)):
        export(f"wing_{i}", wing, (-3.76, 3.76, -48))
    descriptor("cluster", "he", cluster=True)
    for name in ("frame", "engine", "fuel", "charge", "gps", "he", "cluster"):
        shape = "folded" if name == "engine" else name
        save_json(ASSETS / f"models/item/quad_modular_{name}.json",
                  {"parent": f"radaraddon:block/quad_modular/{shape}"})
    rotations = {"south": {}, "north": {"y": 180}, "west": {"y": 90},
                 "east": {"y": 270}, "up": {"x": 90}, "down": {"x": 270}}
    variants = {f"facing={side},tip={str(tip).lower()}":
                {"model": "radaraddon:block/quad_modular/" + ("tip_frame" if tip else "frame"), **rot}
                for side, rot in rotations.items() for tip in (False, True)}
    save_json(ASSETS / "blockstates/quad_modular_frame.json", {"variants": variants})


if __name__ == "__main__":
    main()
