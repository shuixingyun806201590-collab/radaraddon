"""Generate the three native item models. One half model unit = exactly one texel on every face.
Run from any directory with Python 3 and Pillow. No reference images are read or sampled.
"""
from pathlib import Path
from random import Random
from math import cos, sin, hypot
import json
from PIL import Image

ASSETS = Path(__file__).resolve().parents[2] / "src/main/resources/assets/radaraddon"
PALETTE = dict(
    olive=(76,85,67), rim=(48,57,47), cap=(63,70,59), edge=(87,94,80),
    black=(32,34,32), steel=(64,66,63), brass=(153,132,86), white=(216,217,189),
    red=(169,52,49), redlit=(199,74,68), core=(133,93,57), dark=(23,27,26),
    wood=(105,64,43), grip=(85,55,40), band=(50,55,48), head=(58,63,50)
)
TILE = 32
S = 4*TILE
atlas = Image.new("RGB",(S,S))
rng = Random(9239)
for k,(name,color) in enumerate(PALETTE.items()):
    for x in range(TILE):
        for y in range(TILE):
            grain = int(10*sin(2.8*x+.15*y)+4*cos(x*.75+y*.4)) if name in ("wood","grip") else 0
            tone = grain+rng.randrange(-5,6)+rng.choice((0,0,0,0,0,0,0,0,0,0,0,10))
            if name in ("brass","steel"): tone += int(8*sin(.7*x))
            atlas.putpixel(((k%4)*TILE+x, (k//4)*TILE+y),tuple(c+tone for c in color))
(ASSETS / "textures/item/infantry_throwables.png").parent.mkdir(parents=True, exist_ok=True)
atlas.save(ASSETS / "textures/item/infantry_throwables.png")

class Model:
    def __init__(self):
        self.boxes = []

    def box(self, material, x0,y0,z0, x1,y1,z1):
        # Relative x/z centered on the grip. y starts at the base of the model.
        a = [x0+16,y0,16-z1]
        b = [x1+16,y1,16-z0]
        assert all(0 <= lo < hi <= TILE and type(lo) is int and type(hi) is int for lo,hi in zip(a,b))
        self.boxes.append((material,a,b))

    def cylinder(self, material, radius, y0, y1):
        # Stepped octagon with planar faces and equal-density top and side surfaces.
        cut = max(1, round(radius*.45))
        if radius < 3:
            self.box(material,-radius,y0,-radius,radius,y1,radius)
            return
        self.box(material,-radius+cut,y0,-radius, radius-cut,y1,radius)
        for step in range(cut):
            focus = radius - cut + step
            depth = radius - step - 1
            for a,b in ((-focus-1,-focus),(focus,focus+1)):
                self.box(material,a,y0,-depth, b,y1,depth)

    def split_ring(self,x,y,z):
        for dx,dy,w,h in ((-2,2,4,1),(-2,-3,4,1),(-3,-2,1,4),(2,-2,1,4)):
            self.box("black", x+dx,y+dy,z, x+dx+w,y+dy+h,z+1)
        self.box("steel",x+1,y+2,z+1, x+2,y+3,-1)

    def fuse(self, bottom, lever):
        b = self.box
        self.cylinder("brass",2,bottom,bottom+1)
        b("steel",-2,bottom+1,-2, 2,30,2)
        b("cap",-3,30,-2, 3,31,2)
        b("edge",-3,31,-1, 3,32,1)
        b("black",2,29,-1, 3,30,1)
        b("edge",3,30,-2, 4,31,0)
        b("rim",-4,29,-1,-3,31,1)
        b("rim",-5,27,-1,-4,30,1)
        b("rim",-6,25,-1,-5,28,1)
        b("rim",-7,25 if bottom == 25 else 23,-1,-6,26,1)
        b("rim",-8,lever,-1,-7,26,1)
        self.split_ring(-5,28,-6)

    def save(self,name,yaw,roll,scale):
        elements = []
        for i,(_,a,b) in enumerate(self.boxes):
            for _,c,d in self.boxes[:i]:
                assert any(b[j] <= c[j] or d[j] <= a[j] for j in range(3)), (name,a,b,c,d)
        sides = (("west","east"),("down","up"),("north","south"))
        for material,a,b in self.boxes:
            obj = {"from":[v/2 for v in a],"to":[v/2 for v in b],"faces":{}}
            index = list(PALETTE).index(material)
            tile_x, tile_y = index%4*32,index//4*32
            for axis,(u,v) in enumerate(((2,1),(0,2),(0,1))):
                for sign,face in enumerate(sides[axis]):
                    # Prune fully hidden faces, retaining partial boundaries of the apertures.
                    if any((p if sign else q)[axis]==(b if sign else a)[axis]
                           and p[u]<=a[u] and p[v]<=a[v] and q[u]>=b[u] and q[v]>=b[v]
                           for _,p,q in self.boxes): continue
                    uv = [tile_x+a[u], tile_y+32-b[v], tile_x+b[u],tile_y+32-a[v]]
                    obj["faces"][face]={"uv":[j/8 for j in uv],"texture":"#body"}
            if obj["faces"]: elements.append(obj)
        def transform(rot,trans,s):
            return {"rotation":rot,"translation":trans,"scale":[s]*3}
        result = {"gui_light":"front","textures":{"body":"radaraddon:item/infantry_throwables",
                  "particle":"#body"},"elements":elements,
                  "display":{"gui":transform([13,yaw,roll],[0,0,0],scale),
                  "ground":transform([0,0,85],[0,2,0],.55),
                  "fixed":transform([0,180,0],[0,0,0],.85),
                  "firstperson_righthand":transform([0,-32,10],[1,1,0],.62),
                  "firstperson_lefthand":transform([0,32,-10],[1,1,0],.62),
                  "thirdperson_righthand":transform([10,-25,2],[0,2,1],.52),
                  "thirdperson_lefthand":transform([10,25,-2],[0,2,1],.52)}}
        dest = ASSETS / "models/item" / (name+".json")
        dest.write_text(json.dumps(result,separators=(",",":"))+"\n",encoding="utf-8")
        print(name, len(elements), "elements", sum(len(e["faces"]) for e in elements), "faces")

m = Model()
m.cylinder("rim", 7, 0,1)
m.cylinder("olive", 6, 1,6)
m.cylinder("white", 6, 6,7)
m.cylinder("olive", 6, 7,23)
m.cylinder("red", 7, 23,24)
m.cylinder("redlit", 7, 24,25)
m.fuse(25,13)
m.save("infantry_smoke_grenade", -26, -10, .9)

m = Model()
m.cylinder("rim", 5, 0,1)
m.cylinder("cap", 5, 1,4)
m.cylinder("edge", 4, 4,5)
# Open the shell on all four sides in three rows. Dark recessed sleeves surround a warm metallic core.
for y,mat in ((5,"cap"),(11,"white"),(17,"cap")):
    m.cylinder(mat,4,y,y+2)
    m.cylinder(mat,4,y+4,y+6)
    for lo,hi in ((-2,-1),(1,2)):
        for start,end in ((-4,-3),(3,4)):
            m.box(mat,lo,y+2,start,hi,y+4,end)
            m.box(mat,start,y+2,lo,end,y+4,hi)
    for a,b in ((-3,-1),(1,3)):
        for c,d in ((-3,-1),(1,3)):
            m.box(mat,a,y+2,c,b,y+4,d)
    for row,metal in ((y+2,"core"),(y+3,"brass")):
        m.box(metal,-2,row,-1,2,row+1,1)
        m.box(metal,-1,row,-2,1,row+1,-1)
        m.box(metal,-1,row,1,1,row+1,2)
m.cylinder("rim",5,23,24)
m.cylinder("cap",5,24,27)
m.cylinder("edge",4,27,28)
m.fuse(28,12)
m.save("infantry_flash", -28, -12, .92)

m = Model()
m.cylinder("rim",3,2,3)
m.cylinder("band",3,3,4)
m.box("black",-1,0,-1,1,1,0)
m.box("steel",-2,0,-1,-1,2,0)
m.box("steel",1,0,-1,2,2,0)
m.cylinder("grip",3,4,5)
m.cylinder("wood",2,5,6)
m.box("wood",-2,6,-1,2,18,1)
m.box("wood",-1,6,-2,1,18,-1)
m.box("wood",-1,6,1,1,18,2)
m.cylinder("wood",2,18,19)
m.cylinder("wood",3,19,21)
m.cylinder("band",3,21,22)
m.cylinder("rim",4,22,23)
m.cylinder("edge",4,23,24)
m.cylinder("head",3,24,31)
m.cylinder("cap",3,31,32)
m.save("mechanized_kit_prop", -19, -38, 1.04)

# Transparent world-space plume texture used for client billboards.
puff=Image.new("RGBA",(64,64))
for x in range(64):
    for y in range(64):
        distance = hypot(x-31.5,y-31.5)/31.5
        noise = .075*sin(.31*x+.15*y)+.07*cos(.36*y-.11*x)+.03*cos(.8*x-.5*y)
        alpha = max(0,min(1,1-distance+noise))**.72 * min(1,max(0,(1-distance)*7))
        puff.putpixel((x,y),(255,255,255,round(255*alpha)))
puff.save(ASSETS / "textures/entity/infantry_smoke.png")
