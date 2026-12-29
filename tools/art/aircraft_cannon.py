"""Original aircraft cannon mesh and supply item models. Run with Python + Pillow."""
from math import pi, sin, cos
from pathlib import Path
import json
from PIL import Image, ImageDraw

ROOT = Path(__file__).resolve().parents[2] / "src/main/resources/assets/radaraddon"
GUN = "aircraft_cannon_20mm"
ROTARY = "aircraft_cannon_rotary_20mm"
# Black oxide, blued steel, satin flats, very small wear marks, exposed belt.
COLORS = ("#181A1E", "#2A2E33", "#353A40", "#444A52", "#555C66", "#6E7681",
          "#8C6D3F", "#B08D57", "#9E4735")
N = 12


def write(name, data):
    (ROOT / (name + ".json")).write_text(json.dumps(data, indent=2) + "\n", encoding="utf8")


def pose(angles, s, translation=(0,0,0)):
    return {"rotation":angles, "scale":[s]*3, "translation":translation}


def atlas():
    img = Image.new("RGB", (128,128), COLORS[2])
    draw = ImageDraw.Draw(img)
    tiles = {}
    for i, c in enumerate(COLORS):
        x = i*12
        draw.rectangle((x,0,x+11,11), c)
        tiles[i] = x+3,3,x+9,9

    # Axial UV strips. The repeated bands continue through adjacent facets.
    for row, name, width, fill in ((16,"tube",100,2), (26,"spring",30,2),
                                    (36,"collar",18,2), (46,"buffer",22,3)):
        tiles[name] = 4,row+2,4+width,row+6
        draw.rectangle((2,row,6+width,row+7), COLORS[fill])
        for i in range(width):
            c = fill
            if name == "spring":
                c = (1,3,2)[i % 3]
            elif name == "tube":
                c = {0:1, 1:3, 5:3, 6:1, 91:3, 96:1, 97:3, 99:1}.get(i,fill)
            elif name == "buffer":
                c = {0:0,1:1,2:4,6:2,16:2,19:4,20:1,21:1}.get(i,fill)
            elif name == "collar":
                c = {0:4,2:1,3:3,8:1,13:1,15:3,17:1}.get(i,fill)
            draw.line((i+4,row,i+4,row+7), COLORS[c])

    # Recessed longitudinal rod slot with a glint on its lower lip.
    tiles["slot"] = (4,60,52,79)
    draw.rectangle((2,58,54,81), COLORS[2])
    draw.rectangle((6,64,50,70), COLORS[1])
    draw.rectangle((7,65,48,69), COLORS[0])
    draw.line((7,70,48,70), COLORS[3])
    draw.line((9,67,44,67), COLORS[2])
    for x in (7,47):
        for y in (61, 75):
            draw.rectangle((x,y,x+1,y+1), COLORS[0])
            draw.line((x,y+2,x+1,y+2), COLORS[4])
    for x in (38,41,44):
        draw.line((x,73,x,76), COLORS[1])
    tiles["lid"] = (60,60,106,71)
    draw.rectangle((58,58,108,73),COLORS[2])
    for y in (61,68):
        draw.line((63,y,102,y),COLORS[1])
        draw.line((64,y+1,101,y+1),COLORS[3])
    draw.line((95,60,95,70), COLORS[0])
    draw.line((96,60,96,70), COLORS[3])
    tiles["rim"] = (4,88,20,94)
    draw.rectangle((2,86,22,96),COLORS[7])
    draw.rectangle((16,86,17,96),COLORS[6])
    return img, tiles


class Mesh:
    """Coordinates in sixteenths. Forward is -Z, bore centre (8,8)."""
    def __init__(self):
        self.faces = []

    def face(self, points, material):
        self.faces.append((points,material))

    def span(self, a, b, colour, *, skip=()):
        # CCW loops, looking from +Z. The U direction follows the barrel.
        for i in range(len(a)):
            j = (i+1) % len(a)
            if i not in skip:
                c = colour[i] if isinstance(colour,list) else colour
                self.face([a[i],a[j],b[j],b[i]], c)

    def disc(self, loop, colour, back):
        x,y,z = (sum(p[i] for p in loop)/len(loop) for i in range(3))
        for i,q in enumerate(loop):
            tri = [loop[i-1], q, (x,y,z)]
            self.face(tri if back else tri[::-1], colour)

    def turn(self, profile, *, n=N, x=8, y=8, cap=None):
        rings = [ring(z,r,n,x,y) for z,r,_ in profile]
        if profile[-1][0] < profile[0][0]:
            rings = [r[::-1] for r in rings]
        for i, (_,_,material) in enumerate(profile[1:]):
            self.span(rings[i],rings[i+1],material)
        if cap is not None:
            self.disc(rings[-1],cap,True)

    def box(self, a, b, mat, **paint):
        x,y,z = a
        X,Y,Z = b
        assert x<X and y<Y and z<Z
        front = [(x,y,z),(X,y,z),(X,Y,z),(x,Y,z)]
        rear = [(p,q,Z) for p,q,_ in front]
        self.span(front,rear,[paint.get(k,mat) for k in ("down","east","up","west")])
        self.face(front[::-1],paint.get("north",mat))
        self.face(rear,paint.get("south",mat))

    def save(self, key):
        tex, tiles = atlas()
        verts, uvs, faces = {}, {}, []
        for points, material in self.faces:
            x,y,X,Y = tiles[material]
            refs = []
            for p,(u,v) in zip(points,((x,y),(x,Y),(X,Y),(X,y))):
                xyz = tuple(round(q/16,7) for q in p)
                vi = verts.setdefault(xyz, len(verts)+1)
                ti = uvs.setdefault((u/128,v/128),len(uvs)+1)
                refs.append(f"{vi}/{ti}")
            assert len(set(refs)) == len(points)
            faces.append("f " + " ".join(refs))
        file = ROOT / "models/block" / key
        out = [f"mtllib radaraddon:models/block/{key}.mtl", "o cannon", "usemtl steel"]
        out.extend("v %.7f %.7f %.7f" % v for v in verts)
        out.extend("vt %.7f %.7f" % uv for uv in uvs)
        file.with_suffix(".obj").write_text("\n".join(out+faces)+"\n",encoding="ascii")
        file.with_suffix(".mtl").write_text(
            f"newmtl steel\nKd 1 1 1\nd 1\nmap_Kd radaraddon:block/{GUN}\n",encoding="ascii")
        tex.save(ROOT/"textures/block"/(GUN+".png"))
        print(key, len(verts), "vertices,", len(faces), "faces")


def ring(z,r,n=N,x=8,y=8):
    return [(x+r*cos(i*2*pi/n),y+r*sin(i*2*pi/n),z) for i in range(n)]


def brake(m):
    # Six open lateral slots, lip chamfers and a recessed black bore.
    m.turn([(-10,.70,None),(-10,1.02,3),(-9.8,1.15,4)])
    m.span(ring(-9.8,.70),ring(-10,.70),0)
    cuts = (-9.8,-9.39,-8.62,-8.18,-7.41,-6.97,-6.20,-5.32)
    for k,(a,b) in enumerate(zip(cuts,cuts[1:])):
        lo,hi,inside,back = ring(a,1.15),ring(b,1.15),ring(a,.70),ring(b,.70)
        holes = (11,0,5,6) if k%2 else ()
        m.span(lo,hi,2,skip=holes)
        m.span(back,inside,0,skip=holes)
        if holes:
            for j in holes:
                q = (j+1)%N
                m.face([lo[j],lo[q],inside[q],inside[j]],1)
                m.face([hi[q],hi[j],back[j],back[q]],1)
            for j in (11,5):
                m.face([lo[j],inside[j],back[j],hi[j]],1)
                q=(j+2)%N
                m.face([lo[q],hi[q],back[q],inside[q]],1)
    m.turn([(-5.32,1.15,None),(-5.12,1.15,3),(-5,.925,2)])
    m.disc(ring(-5.32,.70),0,False)


def shoulder(x,y,cut,z):
    return [(8+u,8+v,z) for u,v in ((x,-y+cut),(x,y-cut),(x-cut,y),
            (-x+cut,y),(-x,y-cut),(-x,-y+cut),(-x+cut,-y),(x-cut,-y))]


def receiver(m):
    # Continuous bevelled forebody, two stepped end plates, narrow return buffer.
    shell = [(26,2.06,2.06,.64,None), (26.55,2.5,2.42,.72,3),
             (27.35,2.5,2.42,.72,2), (27.55,2.30,2.28,.62,1),
             (37.55,2.30,2.28,.62,["slot",3,"lid",3,"slot",3,1,2]),
             (37.73,2.62,2.55,.79,3),(38.31,2.62,2.55,.79,2),
             (38.5,2.24,2.23,.73,1),(39,2.24,2.23,.73,3),
             (39.32,1.83,1.83,.61,2)]
    loops = [shoulder(x,y,c,z) for z,x,y,c,_ in shell]
    m.disc(loops[0],1,False)
    for i,nxt in enumerate(loops[1:]):
        m.span(loops[i],nxt,shell[i+1][-1])
    m.disc(loops[-1],1,True)
    m.turn([(39.30,1.54,None),(39.78,1.54,3),(39.98,1.1,2),
            (43.21,1.1,"buffer"),(43.36,1.27,1),(43.83,1.27,3),
            (44,1.04,4)],n=8,cap=2)
    # Longitudinal side ribs, exposed pushrod and top breech cover.
    for s in (-1,1):
        x=8+2.4*s
        m.box((x-.22,6.28,27.48),(x+.22,6.69,37.63),2,up=4)
        m.box((x-.18,9.32,27.46),(x+.18,9.64,37.66),2,up=3)
        x=8+2.50*s
        m.box((x-.25,6.25,26.84),(x+.25,9.72,27.24),3)
    m.box((5.45,7.78,28.38),(5.83,8.15,36.68),2,up=4)
    m.box((5.32,7.62,35.44),(5.84,8.41,36.86),3)
    m.box((6.53,10.14,27.8),(9.47,10.74,37.56),2,up="lid")
    m.box((6.92,10.71,29.18),(7.34,10.98,36.62),3)
    m.box((8.66,10.71,29.18),(9.08,10.98,36.62),3)
    m.box((6.39,10.65,36.48),(9.61,11.25,37.24),2,up=3)
    # The underside chute is open, with a recessed inner surface and four walls.
    m.box((6.31,5.50,30.18),(8.82,5.83,34.85),1,down=0)
    for x in (6.22,8.51):
        m.box((x,4.75,30.04),(x+.40,5.85,35.01),2)
    for z in (30.12,34.55):
        m.box((6.57,4.86,z),(8.56,5.81,z+.36),2)
    # Integrated feed lips, three linked rounds and two thin retaining guides.
    m.box((10.19,7.31,28.43),(13.5,7.78,34.51),2,up=1)
    for z in (28.43,34.1):
        m.box((10.24,7.75,z),(13.49,8.94,z+.41),3)
    for i,x in enumerate((10.91,11.95,12.99)):
        tip = 8 if i%2==0 else 4
        m.disc(ring(33.88,.40,8,x,8.25),6,True)
        m.turn([(33.88,.40,None),(33.59,.40,6),(33.48,.36,6),
                (33.39,.44,7),(30.66,.44,"rim"),(30.34,.315,6),
                (29.64,.315,tip),(28.94,.07,tip)],n=8,x=x,y=8.25,cap=tip)
    m.box((10.21,8.59,31.48),(13.45,8.88,32.13),2,up=3)
    m.box((13.27,7.72,31.54),(13.47,8.72,32.06),2)
    m.box((10.13,8.76,28.5),(10.60,9.55,34.42),2)


def cannon():
    m = Mesh()
    brake(m)
    m.turn([(-5,.925,None),(20,1.2,"tube"),(20.24,1.5,3),(20.85,1.5,2),
            (20.97,1.44,1),(25.06,1.44,"spring"),(25.15,1.50,3),(25.9,1.50,2),
            (26,1.35,3)])
    receiver(m)
    m.save(GUN)
    # Rotary version. The world renderer spins only the drum, while hands and
    # inventory use the same two meshes combined, without a custom item renderer.
    drum, housing = Mesh(), Mesh()
    receiver(housing)
    for i in range(6):
        x, y = 8+1.36*cos(i*pi/3), 8+1.36*sin(i*pi/3)
        drum.turn([(-10,.32,None),(-10,.54,4),(-9.1,.54,3),
                   (-8.94,.49,1),(25.16,.49,"tube")],n=8,x=x,y=y)
        drum.span(ring(-9.0,.32,8,x,y),ring(-10,.32,8,x,y),0)
        drum.disc(ring(-9.0,.32,8,x,y),0,False)
    for z, length in ((-7.85,1.65),(8.65,1.26),(22.1,3.9)):
        drum.turn([(z,.42,None),(z,2.03,2),(z+.19,2.25,4),
                   (z+length-.20,2.25,"collar"),(z+length,2.03,2),
                   (z+length,.42,1)])
    drum.turn([(-7.85,.42,None),(26,.42,1)],n=8)
    drum.disc(ring(-7.85,.42,8),0,False)
    housing.save(ROTARY)
    drum.save(ROTARY+"_drum")
    whole = Mesh()
    whole.faces = drum.faces + housing.faces
    whole.save(ROTARY+"_whole")
    model = {"loader":"forge:obj","model":f"radaraddon:models/block/{GUN}.obj",
             "automatic_culling":False,"flip_v":False,"shade_quads":True,"ambientocclusion":False,
             "textures":{"particle":"radaraddon:block/"+GUN}}
    for key in (GUN,ROTARY,ROTARY+"_drum"):
        write("models/block/"+key, {**model,"model":f"radaraddon:models/block/{key}.obj"})
    variants = {"facing="+d: ({"y":i*90} if i else {}) for i,d in enumerate(("north","east","south","west"))}
    variants.update({"facing=up":{"x":270}, "facing=down":{"x":90}})
    for key,k in ((GUN,1),("aircraft_cannon_30mm",1.20),(ROTARY,1)):
        block = ROTARY if key==ROTARY else GUN
        obj = ROTARY+"_whole" if key==ROTARY else GUN
        write("blockstates/"+key,{"variants":{f:{"model":"radaraddon:block/"+block,**v} for f,v in variants.items()}})
        # Shift the grip towards the geometric centre. Inventory framing is bounded.
        display = {"gui":pose([26,-121,0],.294,[2.25,-.6,0]),
                   "ground":pose([0,90,0],.215*k,[-1.935*k,3,0]),
                   "fixed":pose([0,90,0],.275,[-2.475,0,0])}
        for hand in ("lefthand","righthand"):
            display["thirdperson_"+hand] = pose([75,0,0],.35*k,[0,4.4*k,0])
            display["firstperson_"+hand] = pose([0,155,-6],.295*k,[-1*k,2,0])
        write("models/item/"+key,{**model,"model":f"radaraddon:models/block/{obj}.obj","display":display})


def supply(item,tip):
    # All three have the same unpainted, text-free case. Only the rounds differ.
    img = Image.new("RGB",(64,64),COLORS[2])
    d = ImageDraw.Draw(img)
    for i,c in enumerate(COLORS[:6]):
        d.rectangle((i*10,0,i*10+9,9),c)
    d.rectangle((2,14,29,31),COLORS[2])
    for x in (6,12,18,24):
        d.rectangle((x,16,x+1,29),COLORS[1])
        d.line((x+2,17,x+2,29),COLORS[3])
    d.rectangle((33,14,60,41),COLORS[2])
    for x in (36,54):
        d.rectangle((x,18,x+3,37),COLORS[1])
        d.line((x+3,18,x+3,37),COLORS[3])
    d.rectangle((2,36,12,56),COLORS[0])
    for j in range(4):
        y = 38+j*4
        d.rectangle((4,y,8,y+2),COLORS[6])
        d.line((4,y,8,y),COLORS[7])
        d.rectangle((9,y,10,y+2),COLORS[tip])
    d.rectangle((16,36,24,52),COLORS[1])
    d.rectangle((17,37,23,51),COLORS[3])
    d.rectangle((18,38,22,42),COLORS[0])
    d.rectangle((18,44,22,49),COLORS[4])
    d.line((18,50,22,50),COLORS[2])
    tiles = {i:[i*10+3,3,i*10+7,7] for i in range(6)}
    tiles.update(side=[2,14,30,32],lid=[33,14,61,42],window=[2,36,13,57],clasp=[16,36,25,53])
    elements=[]
    def box(a,b,colour,**override):
        faces={}
        for f in ("up","down","north","south","east","west"):
            faces[f]={"uv":[v/4 for v in tiles[override.get(f,colour)]],"texture":"#skin"}
        elements.append({"from":a,"to":b,"faces":faces})
    box([1.5,.5,1.5],[14.5,9.25,14.5],"side",up=1,down=1)
    box([1,0,1],[15,1,15],1,up=3)
    box([1.15,9,1.15],[14.85,10.2,14.85],2,up="lid",down=1)
    for x in (1.12,13.74):
        for z in (1.12,13.74):
            box([x,.7,z],[x+1.14,9.3,z+1.14],2,west=3)
    for x in (4.5,10.5):
        box([x,10.13,7],[x+1,11.75,9],3)
    box([4.6,11.15,7.2],[11.4,12,8.8],2,up=4)
    for x in (1,14.25):
        box([x,6.4,6.75],[x+.75,10.15,9.25],2,east="clasp",west="clasp")
    for z in (1.07,14.4):
        box([10.68,2.04,z],[13.18,7.84,z+.53],1,north="window",south="window")
    display={"gui":pose([30,225,0],.68,[0,1,0]),
             "ground":pose([0,0,0],.32,[0,3,0]),"fixed":pose([0,0,0],.65)}
    for hand in ("lefthand","righthand"):
        display["thirdperson_"+hand]=pose([75,40,0],.43,[0,2.5,0])
        display["firstperson_"+hand]=pose([0,45,0],.44)
    img.save(ROOT/"textures/block"/(item+".png"))
    write("models/item/"+item,{"textures":{"particle":"#skin","skin":"radaraddon:block/"+item},
                              "display":display,"elements":elements})


if __name__ == "__main__":
    cannon()
    for name,colour in (("ammo_hei",8),("ammo_api",7),("ammo_apds",5)):
        supply(name,colour)
