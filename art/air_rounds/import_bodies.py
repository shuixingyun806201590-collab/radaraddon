"""Import the donor's exterior meshes. Embedded JARs are opened as ZIP archives for PNGs only."""
from pathlib import Path
import argparse
import base64
import io
import json
import zipfile
from PIL import Image

BASE = Path(__file__).resolve().parents[2] / "src/main/resources/assets/radaraddon"
MODELS = BASE / "models/custom/air_rounds"
TEXTURES = BASE / "textures/block/air_rounds"


def texture(name, png):
    img = Image.open(io.BytesIO(png)).convert("RGBA")
    # Many supplied 512px maps represent one colour; a 16px sprite samples identically.
    if all(low == high for low, high in img.getextrema()):
        img = img.resize((16,16))
    path = TEXTURES/(name+".png")
    if path.exists() and Image.open(path).convert("RGBA").tobytes() != img.tobytes():
        raise ValueError(f"Conflicting source materials for {name}")
    img.save(path)
    return "radaraddon:block/air_rounds/"+name


def finish(name, lines, materials):
    (MODELS/(name+".obj")).write_text("\n".join(lines)+"\n",encoding="ascii")
    (MODELS/(name+".mtl")).write_text("\n".join(
        f"newmtl {key}\nKd 1 1 1\nd 1\nmap_Kd {value}\n" for key,value in materials.items()),encoding="ascii")
    model = {"loader":"forge:obj","model":f"radaraddon:models/custom/air_rounds/{name}.obj",
             "automatic_culling":False,"flip_v":True,"shade_quads":True,
             "textures":{"particle":next(iter(materials.values()))}}
    (MODELS/(name+".json")).write_text(json.dumps(model,indent=2)+"\n")


def header(name):
    return [f"mtllib radaraddon:models/custom/air_rounds/{name}.mtl"]


def obj_round(package, family, name):
    member = next(n for n in package.namelist() if f"/{family}/" in n and n.endswith(".obj"))
    source = package.read(member).decode().splitlines()
    coords = [tuple(map(float,l.split()[1:4])) for l in source if l.startswith("v ")]
    center = [(min(a)+max(a))/2 for a in zip(*coords)]
    lines = header(name)
    for line in source:
        if line.startswith("v "):
            x,y,z = map(float,line.split()[1:4])
            lines.append("v %.7f %.7f %.7f" % (.5+z-center[2],.5+y-center[1],.5-x+center[0]))
        elif line.startswith("vn "):
            x,y,z = map(float,line.split()[1:4])
            lines.append("vn %.7f %.7f %.7f" % (z,y,-x))
        elif line.startswith(("o ","f ","vt ","usemtl ")):
            lines.append(line)
    mtl = package.read(member[:-4]+".mtl").decode().splitlines()
    jar = next(n for n in package.namelist() if n.startswith("mods/"+family+"-") and n.endswith(".jar"))
    materials = {}
    with zipfile.ZipFile(io.BytesIO(package.read(jar))) as textures:
        for line in mtl:
            if line.startswith("newmtl "):
                material = line.split()[1]
            if line.startswith("map_Kd "):
                filename = Path(line.split()[1]).name
                data = textures.read(f"assets/{family.lower()}/textures/block/{filename}")
                materials[material] = texture(f"{name}_{Path(filename).stem}",data)
    finish(name,lines,materials)


def bb_round(package,name):
    data = json.loads(package.read("AIM120.bbmodel"))
    mesh, = data["elements"]
    vertices = mesh["vertices"]
    center = [(min(a)+max(a))/2 for a in zip(*vertices.values())]
    lines = header(name)
    lines.append("o body")
    for x,y,z in vertices.values():
        lines.append("v %.7f %.7f %.7f" % (.5+(z-center[2])/16,.5+(y-center[1])/16,.5-(x-center[0])/16))
    indices = {v:i for i,v in enumerate(vertices,1)}
    width,height = (data["resolution"][k] for k in ("width","height"))
    materials = {}
    for i,t in enumerate(data["textures"]):
        key = Path(t["name"]).stem
        materials[key] = texture(name+"_"+key,base64.b64decode(t["source"].split(",",1)[1]))
    uv_ids = {}
    last = None
    for face in mesh["faces"].values():
        material = list(materials)[face["texture"]]
        if last != material:
            lines.append("usemtl "+material)
            last = material
        refs = []
        for vertex in face["vertices"]:
            u,v = face["uv"][vertex]
            uv = (u/width,1-v/height)
            if uv not in uv_ids:
                uv_ids[uv] = len(uv_ids)+1
                lines.append("vt %.6f %.6f" % uv)
            refs.append(f"{indices[vertex]}/{uv_ids[uv]}")
        # Forge bakes triangles and quads. The supplied tail cap is a convex 128-gon.
        if len(refs) <= 4:
            lines.append("f "+" ".join(refs))
        else:
            for i in range(1,len(refs)-1):
                lines.append("f "+" ".join([refs[0],refs[i],refs[i+1]]))
    finish(name,lines,materials)


if __name__ == "__main__":
    parser = argparse.ArgumentParser()
    parser.add_argument("aim9",type=Path)
    parser.add_argument("aim120",type=Path)
    args = parser.parse_args()
    MODELS.mkdir(parents=True,exist_ok=True)
    TEXTURES.mkdir(parents=True,exist_ok=True)
    with zipfile.ZipFile(args.aim9) as pack:
        obj_round(pack,"AIM9L","light_ir_a")
        obj_round(pack,"AIM9X","light_ir_b")
    with zipfile.ZipFile(args.aim120) as pack:
        bb_round(pack,"medium_radar_a")
