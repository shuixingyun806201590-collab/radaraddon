"""Generate the two JSOW game meshes and their shared pixel-art atlas."""
from pathlib import Path
import json
import numpy as np
from PIL import Image, ImageDraw

ROOT = Path(__file__).resolve().parents[2]
ASSETS = ROOT / "src/main/resources/assets/radaraddon"
MODELS = ASSETS / "models/custom"
SIZE = 128


def atlas():
    image = Image.new("RGB", (SIZE, SIZE), "#939fa4")
    d = ImageDraw.Draw(image)
    # Rows 0..31 wrap the facets continuously from the tail to the nose.
    d.rectangle((0, 0, 127, 3), fill="#a8b4b9")
    d.rectangle((0, 24, 127, 31), fill="#87949b")
    for x in (19, 60, 101):
        d.line((x, 0, x, 31), fill="#727e86")
        d.line((x+1, 1, x+1, 30), fill="#b0bbbf")
    for x in (7, 9, 31, 52, 64, 88):
        d.rectangle((x, 22, x+1, 22), fill="#667580")
    d.rectangle((104, 0, 106, 31), fill="#bfa05e")
    d.rectangle((107, 0, 109, 31), fill="#dfbd76")
    d.rectangle((124, 0, 127, 31), fill="#68747d")
    for y, end in ((12,46), (14,43), (16,48)):
        d.line((36,y,end,y), fill="#525f69")
    d.rectangle((0,32,127,69), fill="#a7b3b9")
    d.rectangle((0,63,127,66), fill="#88969f")
    d.rectangle((0,67,127,69), fill="#65747f")
    d.rectangle((0,70,127,98), fill="#788894")
    d.rectangle((0,99,127,127), fill="#505e69")
    image.save(ASSETS / "textures/block/agm154a.png")


def write_json(path, obj):
    path.write_text(json.dumps(obj, indent=2) + "\n", encoding="utf8")


class Mesh:
    def __init__(self, deployed):
        self.deployed = deployed
        self.lines = ["mtllib radaraddon:models/custom/agm154a.mtl", "usemtl paint"]
        self.count = 0

    def surface(self, group, vertices, faces, texture):
        self.lines.append("g " + group)
        vertices = np.asarray(vertices, dtype=float)
        center = np.mean(vertices, axis=0)
        for indices in faces:
            pts = vertices[indices]
            normal = np.cross(pts[1]-pts[0], pts[2]-pts[0])
            if np.dot(normal, pts.mean(axis=0)-center) < 0:
                pts = pts[::-1]
            assert np.linalg.norm(normal) > 1e-7
            # The entity renderer faces +Z; the north-facing rack faces -Z.
            # Rotate the rack mesh 180 degrees around Y without reflecting its winding.
            for x,y,z in pts:
                direction = 1 if self.deployed else -1
                position = (.5 + direction*x, (.5 if self.deployed else .30)+y, .5+direction*z)
                self.lines.append("v %.6f %.6f %.6f" % position)
            for x,y,z in pts:
                if texture == "hull":
                    u = 2 + (z+2.04)*30
                    v = 15 - y*64
                elif texture == "wing":
                    u = 8 + (z+2.04)*24
                    v = 35 + abs(x)*21
                else:
                    u = 16 + (z+2.04)*22
                    v = (82 if texture == "fin" else 111) - y*18
                assert 0 < u < SIZE and 0 < v < SIZE
                self.lines.append("vt %.6f %.6f" % (u/SIZE, v/SIZE))
            ids = list(range(self.count+1,self.count+len(pts)+1))
            for k in range(1,len(ids)-1):
                self.lines.append("f " + " ".join(f"{i}/{i}" for i in (ids[0],ids[k],ids[k+1])))
            self.count += len(pts)

    def plate(self, group, outline, offset, texture):
        bottom = np.asarray(outline)
        pts = list(bottom) + list(bottom + np.asarray(offset))
        n = len(outline)
        faces = [list(range(n)), list(range(n,2*n))]
        faces += [[i,(i+1)%n,(i+1)%n+n,i+n] for i in range(n)]
        self.surface(group,pts,faces,texture)


def model(deployed):
    mesh = Mesh(deployed)
    profile = [(-.66,1),(.66,1),(1,.52),(1,-.58),(.56,-1),(-.56,-1),(-1,-.58),(-1,.52)]
    rings = [(-1.98,.13,.12),(-1.68,.235,.195),(-1.26,.245,.20),
             (.99,.245,.20),(1.41,.204,.165),(1.77,.135,.10),(2.02,.036,.035)]
    points = [(x*w,y*h,z) for z,w,h in rings for x,y in profile]
    faces = [list(range(8)),list(range(len(points)-8,len(points)))]
    for ring in range(len(rings)-1):
        for i in range(8):
            a = ring*8+i
            b = ring*8+(i+1)%8
            faces.append([a,b,b+8,a+8])
    mesh.surface("faceted_body",points,faces,"hull")
    # Long, clipped main wings lie along the two shoulders when stowed.
    for side, name in [(-1,"port"),(1,"starboard")]:
        wing = ([(.12,.37),(1.34,-.12),(1.40,-.38),(1.17,-.40),(.12,-.09)]
                if deployed else [(.09,.43),(.24,.26),(.285,-1.33),(.20,-1.44),(.10,-.78)])
        mesh.plate(name+"_wing",[(side*x,.158,z) for x,z in wing],(0,.043,0),"wing")
        # Four canted trapezoids at the tail, with their own flat end caps.
        for vertical,label in [(1,"upper"),(-1,"lower")]:
            tail=[(.14,.09,-1.39),(.44,.30,-1.82),(.43,.29,-1.99),(.17,.11,-1.84)]
            mesh.plate(name+"_"+label+"_tail",[(side*x,y*vertical,z) for x,y,z in tail],
                       (0,.029,0),"fin")
    mesh.plate("dorsal_spine",[(-.095,.196,.77),(.095,.196,.77),(.075,.196,-1.04),(-.075,.196,-1.04)],
               (0,.036,0),"fin")
    for z,label in [(-.26,"aft"),(.28,"forward")]:
        mesh.plate(label+"_shoe",[(-.071,.227,z-.07),(.071,.227,z-.07),(.071,.227,z+.07),(-.071,.227,z+.07)],
                   (0,.043,0),"metal")
    name = "agm154a_" + ("open" if deployed else "folded")
    (MODELS/(name+".obj")).write_text("\n".join(mesh.lines)+"\n")
    write_json(MODELS/(name+".json"),{"loader":"forge:obj","model":"radaraddon:models/custom/"+name+".obj",
               "automatic_culling":False,"flip_v":False,"shade_quads":True,
               "textures":{"particle":"radaraddon:block/agm154a"}})


if __name__ == "__main__":
    atlas()
    (MODELS/"agm154a.mtl").write_text("newmtl paint\nKd 1 1 1\nd 1\nmap_Kd radaraddon:block/agm154a\n")
    for deployed in [False,True]:
        model(deployed)
