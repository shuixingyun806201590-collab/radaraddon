"""Render the packaged OBJ meshes and the existing rail with an orthographic camera."""
from pathlib import Path
import json
import math
import numpy as np
from PIL import Image, ImageDraw, ImageFont

HERE = Path(__file__).resolve().parent
ASSETS = HERE.parents[1] / "src/main/resources/assets/radaraddon"
ATLAS = np.asarray(Image.open(ASSETS / "textures/block/agm154a.png"))
RAIL = json.loads((ASSETS / "models/custom/gua_jia_.json").read_text())["elements"]


def triangles(state):
    vertices, uvs = [], []
    for line in (ASSETS / f"models/custom/agm154a_{state}.obj").read_text().splitlines():
        key, *values = line.split()
        if key == "v":
            vertices.append(list(map(float,values)))
        elif key == "vt":
            uvs.append(list(map(float,values)))
        elif key == "f":
            face = [list(map(int,pair.split("/"))) for pair in values]
            yield np.array([vertices[i-1] for i,_ in face]), np.array([uvs[i-1] for _,i in face])
    if state == "folded":
        for e in RAIL:
            lo, hi = e["from"], e["to"]
            p = np.array([[x,y,z] for x in (lo[0],hi[0]) for y in (lo[1],hi[1])
                          for z in (lo[2],hi[2])], dtype=float)
            if "rotation" in e:
                rot = e["rotation"]
                i = "xyz".index(rot["axis"])
                j, k = (i+1)%3, (i+2)%3
                a = math.radians(rot["angle"])
                c, s = math.cos(a), math.sin(a)
                p -= rot["origin"]
                p[:,[j,k]] = p[:,[j,k]] @ [[c,s],[-s,c]]
                p += rot["origin"]
            for quad in [[0,1,3,2],[4,6,7,5],[0,4,5,1],[2,3,7,6],[0,2,6,4],[1,5,7,3]]:
                for indices in ((0,1,2),(0,2,3)):
                    yield p[[quad[i] for i in indices]]/16, None


def panel(state, width, height, camera):
    faces = list(triangles(state))
    camera = np.array(camera)
    camera /= np.linalg.norm(camera)
    right = np.cross([0,1,0],camera)
    right /= np.linalg.norm(right)
    up = np.cross(camera,right)
    projection = np.array([right,-up,camera]).T
    projected = np.concatenate([pts @ projection for pts,_ in faces])
    lo, hi = projected.min(axis=0), projected.max(axis=0)
    scale = min((width-70)/(hi[0]-lo[0]), (height-18)/(hi[1]-lo[1]))
    center = (lo+hi)/2
    pixels = np.full((height,width,3), [26,36,45],dtype=np.uint8)
    depth = np.full((height,width),-np.inf)
    for pts, uv in faces:
        normal = np.cross(pts[1]-pts[0],pts[2]-pts[0])
        normal /= np.linalg.norm(normal)
        if normal @ camera <= 0:
            continue
        x,y,z = ((pts @ projection-center)*scale+[width/2,height/2,0]).T
        i,j = int(x.min()), math.ceil(x.max())
        k,m = int(y.min()), math.ceil(y.max())
        gy,gx = np.mgrid[k:m+1,i:j+1] + .5
        det = (y[1]-y[2])*(x[0]-x[2])+(x[2]-x[1])*(y[0]-y[2])
        if abs(det) < 1e-8:
            continue
        w0 = ((y[1]-y[2])*(gx-x[2])+(x[2]-x[1])*(gy-y[2]))/det
        w1 = ((y[2]-y[0])*(gx-x[2])+(x[0]-x[2])*(gy-y[2]))/det
        w2 = 1-w0-w1
        weights = np.dstack((w0,w1,w2))
        local_depth = depth[k:m+1,i:j+1]
        zz = weights @ z
        mask = (weights.min(axis=2)>=0) & (zz>local_depth)
        local_depth[mask] = zz[mask]
        color = np.array([98,109,116])
        if uv is not None:
            tex = np.clip((weights[mask] @ uv*128).astype(int),0,127)
            color = ATLAS[tex[:,1],tex[:,0]]
        light = .69+.35*max(0, normal @ (camera*.55+np.array([0,.60,0])))
        pixels[k:m+1,i:j+1][mask] = np.clip(color*light,0,255)
    return Image.fromarray(pixels)


if __name__ == "__main__":
    page = Image.new("RGB",(960,674),(26,36,45))
    draw = ImageDraw.Draw(page)
    try:
        title = ImageFont.truetype("arialbd.ttf",32)
        caption = ImageFont.truetype("arial.ttf",16)
    except OSError:
        title = ImageFont.load_default(size=32)
        caption = ImageFont.load_default(size=16)
    draw.text((32,18),"AGM-154A   /   JSOW",font=title,fill="#e3ebef")
    for y, h, label, state, camera in [
        (72,207,"STOWED  /  SINGLE RACK","folded",[.94,.34,.35]),
        (322,304,"DEPLOYED  /  GLIDE","open",[-.94,1.6,-.35]),
    ]:
        draw.line((32,y,928,y),fill="#50606d")
        draw.text((32,y+10),label,font=caption,fill="#aec2ce")
        page.paste(panel(state,900,h,camera),(30,y+34))
    page.save(HERE/"preview.png")
