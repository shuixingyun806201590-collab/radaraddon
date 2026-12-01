"""Import only the exterior meshes from the supplied model archives."""
from pathlib import Path
import argparse
import json
import zipfile
from paint import paint_mesh

BASE = Path(__file__).resolve().parents[2] / "src/main/resources/assets/radaraddon"
MODELS = BASE / "models/custom/air_rounds"
TEXTURES = BASE / "textures/block/air_rounds"


def finish(name, source):
    texture = "radaraddon:block/air_rounds/"+name
    lines = paint_mesh(name,source,TEXTURES/(name+".png"))
    materials = {"exterior":texture}
    (MODELS/(name+".obj")).write_text("\n".join(lines)+"\n",encoding="ascii")
    (MODELS/(name+".mtl")).write_text("\n".join(
        f"newmtl {key}\nKd 1 1 1\nd 1\nmap_Kd {value}\n" for key,value in materials.items()),encoding="ascii")
    model = {"loader":"forge:obj","model":f"radaraddon:models/custom/air_rounds/{name}.obj",
             "automatic_culling":False,"flip_v":False,"shade_quads":True,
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
    finish(name,lines)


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
    materials = [Path(t["name"]).stem for t in data["textures"]]
    uv_ids = {}
    last = None
    for face in mesh["faces"].values():
        material = materials[face["texture"]]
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
    finish(name,lines)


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
