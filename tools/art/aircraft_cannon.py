"""Original aircraft cannon mesh and supply item models. Run with Python + Pillow."""
from math import pi, sin, cos
from pathlib import Path
import json
from PIL import Image, ImageDraw

ROOT = Path(__file__).resolve().parents[2] / "src/main/resources/assets/radaraddon"
GUN = "aircraft_cannon_20mm"
ROTARY = "aircraft_cannon_rotary_20mm"
SINGLE = "aircraft_cannon_30mm"
HEAVY = "heavy_rotary_cannon_30mm"
TWIN = "twin_autocannon_30mm"
FORTY = "aircraft_cannon_40mm"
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


def heavy_atlas():
    img, tiles = atlas()
    draw = ImageDraw.Draw(img)
    # Stamped steel, cast end panels, motor ribs and a narrow ammunition window.
    tiles.update(stamp=(34,89,92,115), end=(97,89,123,115),
                 motor=(54,76,99,83), belt=(4,104,27,120), latch=(105,71,117,83))
    for start,stop,count in ((34,92,5),(97,123,2)):
        draw.rectangle((start,89,stop-1,114),COLORS[2])
        for i in range(count):
            x = start+4+i*10
            draw.rectangle((x,93,x+4,110),COLORS[1])
            draw.rectangle((x+1,94,x+4,108),COLORS[2])
            draw.line((x+5,93,x+5,110),COLORS[3])
        for x in (start+1,stop-3):
            for y in (90,111):
                draw.rectangle((x,y,x+1,y+1),COLORS[1])
                draw.point((x,y+1),COLORS[4])
    for x in (55,60,64,68,72,76,80,84,88,92,97):
        draw.line((x,74,x,85),COLORS[1])
        draw.line((x+1,74,x+1,85),COLORS[3])
    draw.rectangle((3,103,28,121),COLORS[0])
    for i in range(5):
        x=6+i*4
        draw.rectangle((x,106,x+1,117),COLORS[6])
        draw.line((x,107,x,116),COLORS[7])
        draw.line((x,106,x+1,106),COLORS[8 if i%2 else 4])
    draw.rectangle((104,70,118,84),COLORS[1])
    draw.rectangle((106,72,115,81),COLORS[3])
    draw.rectangle((107,73,114,76),COLORS[0])
    draw.line((107,78,114,78),COLORS[4])
    return img,tiles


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

    def save(self, key, texture=GUN):
        tex, tiles = heavy_atlas() if texture == SINGLE else atlas()
        verts, uvs, faces = {}, {}, []
        for points, material in self.faces:
            # Only the rotary magazine window uses this quarter-turn UV mapping.
            window = material == "belt_window"
            x,y,X,Y = tiles["belt" if window else material]
            refs = []
            uv = ((x,y),(x,Y),(X,Y),(X,y))
            if window:
                uv = (uv[3],uv[0],uv[1],uv[2])
            for p,(u,v) in zip(points,uv):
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
            f"newmtl steel\nKd 1 1 1\nd 1\nmap_Kd radaraddon:block/{texture}\n",encoding="ascii")
        if key == texture:
            tex.save(ROOT/"textures/block"/(texture+".png"))
        print(key, len(verts), "vertices,", len(faces), "faces")


def ring(z,r,n=N,x=8,y=8):
    return [(x+r*cos(i*2*pi/n),y+r*sin(i*2*pi/n),z) for i in range(n)]


def brake(m, radius=1.15, bore=.70, start=-10, end=-5, port_count=3, neck=.925):
    # Open lateral slots, lip chamfers and a recessed black bore.
    m.turn([(start,bore,None),(start,radius-.13,3),(start+.2,radius,4)])
    m.span(ring(start+.2,bore),ring(start,bore),0)
    if port_count==3:
        cuts=(-9.8,-9.39,-8.62,-8.18,-7.41,-6.97,-6.20,-5.32)
    else:
        pitch=(end-start-.52)/port_count
        cuts=[start+.2]
        for i in range(port_count):
            cuts.extend((start+.2+pitch*(i+.20),start+.2+pitch*(i+.80)))
        cuts.append(end-.32)
    for k,(a,b) in enumerate(zip(cuts,cuts[1:])):
        lo,hi,inside,back = ring(a,radius),ring(b,radius),ring(a,bore),ring(b,bore)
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
    m.turn([(end-.32,radius,None),(end-.12,radius,3),(end,neck,2)])
    m.disc(ring(end-.32,bore),0,False)


def shoulder(x,y,cut,z):
    return [(8+u,8+v,z) for u,v in ((x,-y+cut),(x,y-cut),(x-cut,y),
            (-x+cut,y),(-x,y-cut),(-x,-y+cut),(-x+cut,-y),(x-cut,-y))]


def body(m,shell):
    loops = [shoulder(x,y,c,z) for z,x,y,c,_ in shell]
    m.disc(loops[0],1,False)
    for i,nxt in enumerate(loops[1:]):
        m.span(loops[i],nxt,shell[i+1][-1])
    m.disc(loops[-1],1,True)


def receiver(m):
    # Continuous bevelled forebody, two stepped end plates, narrow return buffer.
    shell = [(26,2.06,2.06,.64,None), (26.55,2.5,2.42,.72,3),
             (27.35,2.5,2.42,.72,2), (27.55,2.30,2.28,.62,1),
             (37.55,2.30,2.28,.62,["slot",3,"lid",3,"slot",3,1,2]),
             (37.73,2.62,2.55,.79,3),(38.31,2.62,2.55,.79,2),
             (38.5,2.24,2.23,.73,1),(39,2.24,2.23,.73,3),
             (39.32,1.83,1.83,.61,2)]
    body(m,shell)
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
    rotary_20_housing(housing)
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
    for key,k in ((GUN,1),(ROTARY,1)):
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


def angled_beam(m,a,b):
    # Opposite rectangles at two depths form a sloping arm.
    def section(rect):
        x,y,X,Y,z = rect
        return [(x,y,z),(X,y,z),(X,Y,z),(x,Y,z)]
    m.span(section(a),section(b),[1,2,3,2])
    m.face(section(a)[::-1],2)
    m.face(section(b),2)


def tray(m,x,y,z,w,length):
    # Open belt tray with case rims, nested links and a retaining pawl.
    gap=w/3
    r=.405*gap
    m.box((x,y-.44,z),(x+w,y,z+length),2,up=1)
    for s in (z,z+length-.39):
        m.box((x+.04,y-.07,s),(x+w-.03,y+r*2.6,s+.39),2,up=3)
    for i in range(3):
        cx=x+gap*(i+.5)
        tip=8 if i%2==0 else 4
        m.disc(ring(z+length-.51,r,8,cx,y+r),6,True)
        m.turn([(z+length-.51,r,None),(z+length-.98,r,7),
                (z+length-1.14,r*.89,6),(z+length-1.30,r,7),
                (z+length*.36,r,"rim"),(z+length*.31,r*.72,6),
                (z+length*.20,r*.72,tip),(z+.49,.08,tip)],x=cx,y=y+r,n=8,cap=tip)
    lock=z+length*.59
    m.box((x-.06,y+r*1.85,lock),(x+w-.10,y+r*2.42,lock+.71),2,up=4)
    m.box((x+w-.31,y-.12,lock+.04),(x+w-.07,y+r*2.35,lock+.68),3)


def single_30():
    m=Mesh()
    brake(m, radius=1.72, bore=.94, start=-12, end=-5, port_count=4, neck=1.30)
    m.turn([(-5,1.30,None),(21.15,1.70,"tube"),(21.36,2.0,3),(22.14,2.0,2),
            (22.36,1.87,1),(26.96,1.87,"spring"),(27.10,2.0,3),(28,2.0,2)])
    # Bevelled breech and two stepped end plates.
    profile=[(28,2.82,2.86,.91,None),(28.66,3.46,3.35,.98,3),
             (29.57,3.46,3.35,.98,2),(29.83,3.04,2.97,.72,1),
             (42.14,3.04,2.97,.72,["slot",3,"lid",3,"slot",3,1,2]),
             (42.38,3.65,3.53,.96,3),(43.53,3.65,3.53,.96,2),
             (43.81,3.25,3.07,.89,1),(44.36,3.25,3.07,.89,3),
             (44.70,2.90,2.54,.64,2)]
    body(m, profile)
    for s in (-1,1):
        x=8+1.49*s
        m.turn([(44.60,1.43,None),(45.33,1.43,3),(45.66,1.11,2),
                (49.03,1.11,"buffer"),(49.18,1.28,1),(49.78,1.28,3),
                (50,1.01,4),(50,.69,2),(49.87,.60,1)],n=8,x=x,cap=1)
        x=8+3.35*s
        m.box((x-.4,5.65,29.02),(x+.4,10.35,29.92),2,up=4)
        m.box((x-.27,6.06,29.79),(x+.27,6.70,42.47),2,up=3)
        m.box((x-.31,9.35,29.83),(x+.31,9.89,42.60),2,up=3)
    m.box((4.64,7.57,30.65),(5.08,8.04,41.76),3,up=4)
    m.box((4.33,7.22,39.85),(5.25,8.37,41.61),2,up=3)
    # Feed cover and upper cam track.
    m.box((5.73,10.78,29.95),(10.29,11.59,42.57),2,up="lid")
    for x in (5.84,9.44):
        m.box((x,11.48,31.04),(x+.68,11.95,41.61),2,up=3)
    angled_beam(m,(7.74,11.39,9.25,12.02,31.37),(8.80,11.55,10.31,12.25,36.37))
    m.box((8.72,11.47,36.12),(11.96,12.14,37.11),3,up=4)
    m.box((10.81,6.18,30.87),(12.05,11.67,41.10),2,east="slot")
    tray(m,11.66,8.17,30.49,5.34,10.81)
    # A recessed opening below, framed by the two guide lips.
    m.box((6.23,4.91,32.09),(9.48,5.42,39.30),1,down=0)
    for x in (6.04,9.17):
        m.box((x,3.75,31.98),(x+.51,5.35,39.42),2,down=3)
    for z in (32.01,38.80):
        m.box((6.45,3.98,z),(9.22,5.36,z+.59),2)
    return m


def rotary_bay(m, start, end, radius, cx=8):
    # Chamfered shell, flanged frames, front drive socket and recessed rear cover.
    large = radius > 4
    a, b = start, end
    r = radius
    def frame(z, scale):
        return [(x+cx-8, y, z) for x,y,_ in shoulder(scale*r, scale*r, scale*r*.39, z)]
    steps = [(a,.71,None),(a+.11*r,.87,3),(a+.24*r,1,2),(a+.33*r,1,3),
             (a+.39*r,.90,1),(b-.39*r,.90,[2,3,2,3,2,1,2,1]),
             (b-.34*r,1,3),(b-.24*r,1,2),(b-.16*r,.88,3),
             (b-.13*r,.73,1),(b-.10*r,.69,3),(b,.69,2),(b,.54,3),
             (b-.052*r,.50,1)]
    p = frame(a,steps[0][1])
    m.disc(p,1,False)
    for z,s,c in steps[1:]:
        q=frame(z,s)
        m.span(p,q,c)
        p=q
    m.disc(p,2,True)
    # Long rails sit on the flats. The corner flange continues under the clips.
    for sign in (-1,1):
        y=8+sign*.47*r
        x=cx+sign*.47*r
        for side in (-1,1):
            xs=cx+side*.92*r
            ys=8+side*.92*r
            m.box((xs-.041*r,y-.049*r,a+.36*r),(xs+.041*r,y+.049*r,b-.365*r),2,up=4)
            m.box((x-.047*r,ys-.041*r,a+.37*r),(x+.047*r,ys+.041*r,b-.365*r),2,up=3)
    # Two-service-panel top with a hinge and a dark keyhole at the end.
    m.box((cx-.38*r,8+.87*r,a+.59*r),(cx+.38*r,8+.942*r,b-.62*r),2,
          up="stamp" if large else "lid")
    for z in (a+.60*r,b-.81*r):
        m.box((cx-.27*r,8+.935*r,z),(cx+.27*r,8+.977*r,z+.18*r),3)
    for sign in (-1,1):
        y=8+sign*.235*r
        m.box((cx-.305*r,y-.057*r,b-.071*r),(cx+.305*r,y+.057*r,b-.017*r),1,up=4)
        x=cx+sign*.915*r
        m.box((x-.029*r,8-.382*r,a+.62*r),(x+.029*r,8+.382*r,b-.58*r),1,
              east="stamp" if large else "slot",west="stamp" if large else "slot")
    for z in (a+(b-a)*.41,a+(b-a)*.66):
        for sign in (-1,1):
            x=cx+sign*.942*r
            m.box((x-.039*r,8-.485*r,z),(x+.039*r,8+.485*r,z+.10*r),3,up=4)
    if large:
        m.box((cx+.931*r,8-.31*r,b-1.015*r),(cx+.982*r,8+.31*r,b-.57*r),1,east="belt_window")
        for x in (cx-.324*r,cx+.324*r):
            for y in (8-.325*r,8+.325*r):
                m.box((x-.054*r,y-.05*r,b-.11*r),(x+.054*r,y+.05*r,b-.014*r),2,south="latch")


def belt_cartridge(m,x,y,front,back,r,tip_band):
    # Complete rounds are parallel to the bore. -Z carries the point, +Z the base.
    length=back-front
    def z(f):
        return front+length*f
    m.turn([(front,.065*r,None),(z(.055),.43*r,3),(z(.149),.69*r,4),
            (z(.164),.70*r,tip_band),(z(.243),.715*r,3),(z(.25),.765*r,6),
            (z(.29),.765*r,7),(z(.342),.974*r,6),(z(.922),r,"rim"),
            (z(.942),.85*r,6),(z(.96),.85*r,6),(z(.965),r,7),
            (back,r,6)],x=x,y=y,n=8,cap=6)
    m.disc(ring(front,.065*r,8,x,y),3,False)


def flush_feed(m,start,end,seat,edge,center,r,count,length):
    # Continuous backing fills the shoulder between the receiver and magazine.
    # The exposed part is a shallow horizontal guide, closed at both ends.
    middle=(start+end)/2
    pitch=2.24*r
    row=(count-1)*pitch/2
    top=center+row+1.16*r
    bottom=center-row-1.16*r
    left=middle-length/2-.33*r
    right=middle+length/2+.33*r
    axis=edge-1.79*r
    backing=axis-1.05*r
    m.box((seat,bottom-.65*r,start+.48*r),(backing,top+.65*r,end-.48*r),
          2,east=0,down=1)
    # Broad guide lips are seated directly on the backing. Their outside face
    # stands slightly proud of the rounds without obscuring the nose or rim.
    for sign in (-1,1):
        anchor=top if sign>0 else bottom
        y0,y1=sorted((anchor,anchor+sign*.74*r))
        m.box((seat+.08*r,y0,start+.66*r),(edge-.32*r,y1,end-.66*r),
              2,east=3,up="lid" if sign>0 else 3,down=1)
    # End flanges wrap over both lips. No cartridge is exposed from the muzzle.
    for a,b in ((start,left),(right,end)):
        # Cut only the outer flange corners, leaving a full bearing face inside.
        outer=edge-.095*r
        bevel=.34*r
        def section(y):
            return [(seat-.04*r,y,b),(outer-bevel,y,b),(outer,y,b-bevel),
                    (outer,y,a+bevel),(outer-bevel,y,a),(seat-.04*r,y,a)]
        low,high=section(bottom-.99*r),section(top+.99*r)
        m.span(low,high,[2,3,2,3,2,1])
        m.disc(low,1,False)
        m.disc(high,3,True)
        d=(a+b)/2
        # Short raised straps and four recessed pins on the closed forward cap.
        m.box((backing-1.24*r,top+.97*r,d-.23*r),(edge-.28*r,top+1.09*r,d+.23*r),3,up=4)
        if a==start:
            m.box((backing-1.01*r,bottom-.48*r,a-.06*r),
                  (edge-.46*r,top+.48*r,a+.15*r),1,north=3)
            for x in (backing-.49*r,edge-1.00*r):
                for y in (bottom+.04*r,top-.04*r):
                    m.box((x-.21*r,y-.21*r,a-.12*r),(x+.21*r,y+.21*r,a-.03*r),1,up=4)
        m.box((edge-.21*r,bottom-.51*r,d-.27*r),
              (edge,top+.51*r,d+.27*r),1,east=3)
    # Recessed links touch the brass and the mounting bed behind each round.
    for offset in (-.025,.256):
        z=middle+offset*length
        m.box((backing-.07*r,bottom-.13*r,z),(axis-.71*r,top+.13*r,z+.42*r),1,east=3)
    for i in range(count):
        belt_cartridge(m,axis,center+row-i*pitch,middle-length/2,middle+length/2,r,8 if i%2==0 else 7)


def rotary_20_housing(m):
    m.turn([(26,2.15,None),(26,2.47,3),(26.27,2.69,2),(27.51,2.69,"collar"),
            (27.65,2.48,1),(31.96,2.48,2),(32.20,2.70,3),(32.78,2.70,2),
            (33.04,1.67,1),(35.81,1.67,"buffer"),(36.17,2.06,3)])
    m.disc(ring(26,2.15),1,False)
    for z in (29.10,31.03):
        m.turn([(z,2.43,None),(z,2.64,3),(z+.28,2.64,2),(z+.28,2.43,1)])
    # Low drive pod and its support saddle.
    m.box((7.90,5.15,27.36),(9.74,6.37,32.44),1)
    m.disc(ring(26.84,.63,8,8.82,5.10),2,False)
    m.turn([(26.84,.63,None),(26.84,.79,4),(27.19,1.10,3),(28.06,1.10,2),(28.19,.98,1),
            (33.01,.98,"buffer"),(33.21,1.10,3),(33.82,1.10,2),
            (34.11,.74,1)],x=8.82,y=5.10,n=8,cap=2)
    m.box((7.36,10.31,27.77),(8.64,10.83,32.78),2,up="lid")
    flush_feed(m,28.78,37.63,8.30,13.5,8.12,.395,3,6.20)
    rotary_bay(m,35.94,44,3.25,8.50)


def seven_30():
    drum,housing=Mesh(),Mesh()
    for i in range(7):
        x=8+2.50*cos(i*2*pi/7)
        y=8+2.50*sin(i*2*pi/7)
        drum.turn([(-14,.58,None),(-14,.94,3),(-13.83,1.0,4),(-12.28,1.0,2),
                   (-12.09,.91,1),(28.43,.91,"tube")],n=8,x=x,y=y)
        drum.span(ring(-12.34,.58,8,x,y),ring(-14,.58,8,x,y),0)
        drum.disc(ring(-12.34,.58,8,x,y),0,False)
    # A stepped muzzle clamp, relieved waist and separate cooling rings.
    drum.turn([(-12.10,1.27,None),(-12.10,3.52,3),(-11.89,3.75,4),
               (-10.91,3.75,2),(-10.75,3.51,1),(-8.96,3.51,"collar"),
               (-8.71,3.75,3),(-8.06,3.75,2),(-7.89,3.48,2),(-7.89,1.27,1)],n=16)
    for z,length in ((-7.31,.45),(-6.24,.45),(7.80,1.79),(25.62,4.38)):
        drum.turn([(z,1.27,None),(z,3.52,2),(z+.14,3.75,3),
                   (z+length-.14,3.75,"collar" if length>1 else 2),
                   (z+length,3.48,2),(z+length,1.27,1)],n=16)
    drum.turn([(-12.38,.68,None),(-12.38,1.02,2),(-12.07,1.27,3),(30,1.27,1)])
    drum.disc(ring(-12.38,.68),3,False)
    h=housing
    h.turn([(30,3.65,None),(30,4.56,2),(30.65,5.22,3),(31.85,5.22,2),
            (32.07,4.92,1),(34.81,4.92,"collar"),(35.20,5.50,3),
            (36.18,5.50,2),(36.46,5.16,1),(46.23,5.16,"motor"),
            (46.43,5.48,3),(47.68,5.48,2),(48.02,3.68,1),(52.48,3.68,"buffer"),
            (53.04,4.98,3),(54.26,4.98,2)],n=16)
    h.disc(ring(30,3.65,16),1,False)
    # A low drive motor with visible end bell, mount shoes and cooling fins.
    for z in (34.6,44.9):
        h.box((6.32,2.21,z),(9.68,4.42,z+1.34),2,west=3)
    h.disc(ring(33.38,.86,12,8,2.04),2,False)
    h.turn([(33.38,.86,None),(33.38,1.20,4),(33.90,1.20,2),
            (34.29,2.02,3),(35.20,2.02,2),(35.38,1.83,1),
            (46.82,1.83,"motor"),(47.07,2.02,3),(48.11,2.02,2),
            (48.46,1.40,3)],y=2.04,cap=1)
    h.box((2.15,6.5,34.92),(3.53,9.5,47.33),2,west="slot")
    h.box((1.92,7.47,35.87),(2.74,8.13,46.49),3)
    h.box((6.12,12.74,36.09),(9.88,13.91,46.92),2,up="lid")
    flush_feed(h,38.72,56.48,9.48,17.50,8.10,.657,3,11.95)
    rotary_bay(h,54,82,8)
    return housing,drum


def twin_bay(m):
    # The magazine lives inside the receiver's 7 px envelope. Long bevels carry the
    # breech profile through an inset joint and taper down to the service hatch.
    def octagon(z,rx,ry,cut):
        return shoulder(rx, ry, cut, z)
    flats = [2,3,2,3,2,1,2,1]
    body(m,[(45.52,3.22,2.08,.95,None),
            (46.35,3.19,2.11,1.05,1),
            (47.38,3.43,2.39,1.19,3),
            (48.05,3.43,2.39,1.19,2),
            (48.32,3.29,2.24,1.11,1),
            (57.48,3.29,2.24,1.11,flats),
            (58.66,3.22,2.17,1.07,flats),
            (60.77,2.84,1.88,.91,flats),
            (61.01,2.73,1.75,.82,3),
            (61.45,2.73,1.75,.82,1),
            (61.76,2.60,1.64,.79,3)])
    for z in (48.65,56.73):
        a = octagon(z,3.27,2.23,1.10)
        b = octagon(z+.13,3.47,2.42,1.21)
        c = octagon(z+.55,3.47,2.42,1.21)
        d = octagon(z+.68,3.27,2.23,1.10)
        m.span(a,b,3); m.span(b,c,2); m.span(c,d,1)
    # Flush upper/lower guide shoes with tapered ends. Keep unpainted steel between rails.
    for x in (6.19,9.35):
        for y in (5.43,10.16):
            angled_beam(m,(x,y+.11,x+.46,y+.28,46.79),(x,y,x+.46,y+.41,48.42))
            m.box((x,y,48.42),(x+.46,y+.41,57.39),2,up=3,down=3)
            lift = .29 if y<8 else -.29
            angled_beam(m,(x,y,x+.46,y+.41,57.39),(x,y+.12+lift,x+.46,y+.29+lift,59.43))
    m.box((6.94,10.22,49.84),(9.06,10.32,56.16),2,up="lid")
    for x in (4.53,11.26):
        # Horizontal flutes, recessed inspection slot and twin latches.
        for y in (7.04,8.69):
            m.box((x,y,49.33),(x+.21,y+.24,56.72),2,up=3)
        m.box((x+.04,7.48,49.65),(x+.17,8.50,52.32),1,east="belt",west="belt")
        for z in (53.15,55.18):
            m.box((x,7.54,z),(x+.21,8.46,z+.64),2,east="latch",west="latch")
    m.span(octagon(61.75,2.39,1.42,.67),octagon(61.93,2.22,1.26,.63),3)
    m.disc(octagon(61.93,2.22,1.26,.63),2,True)
    for x in (6.51,9.49):
        m.turn([(61.92,.39,None),(62,.31,3)],n=8,x=x,cap=1)


def twin_30():
    m=Mesh()
    for x in (6.3,9.7):
        # Per-bore four-port flash hiders with a dark inner sleeve and open side windows.
        port = Mesh()
        brake(port,1.2,.67,-12,-7.18,4,.91)
        for face, surface in port.faces:
            m.face([(a+x-8,b,c) for a,b,c in face],surface)
        m.turn([(-7.18,.91,None),(-6.83,.91,1),(-6.67,1.01,3),
                (-6.20,1.01,2),(-6.04,.94,1),(19.46,1.07,"tube"),
                (19.62,1.19,3),(26.85,1.19,"spring"),(28,1.2,2)],x=x)
    # Central return group, visible above and below the gaps between the three bridges.
    for y in (7.41,8.59):
        m.turn([(-2.3,.19,None),(-2.00,.30,3),(-1.38,.30,2),(-1.18,.22,1),
                (10.84,.22,3),(11.1,.33,2),(20.6,.33,"spring"),
                (21.08,.39,3),(28,.39,2)],n=8,y=y,cap=2)
        m.disc(ring(-2.3,.19,8,8,y),1,False)
    for z in (-2.48,10.29,24.49):
        # Contoured cross-clamps, with paired sleeves and a relieved centre web.
        for x in (6.3,9.7):
            m.turn([(z,1.00,None),(z+.10,1.20,3),(z+1.29,1.20,2),
                    (z+1.43,1.02,1)],x=x)
        body(m,[(z+.09,1.72,.91,.40,None),(z+.24,1.90,1.10,.42,3),
                (z+1.18,1.90,1.10,.42,2),(z+1.33,1.72,.91,.40,1)])
        for x in (6.48,8.57):
            m.box((x,9.02,z+.31),(x+.95,9.20,z+1.10),2,up="latch")
    body(m,[(28,3.12,1.86,.88,None),(28.55,3.49,2.35,1.07,3),
            (29.46,3.49,2.35,1.07,2),(29.68,3.19,2.07,.96,1),
            (43.82,3.19,2.07,.96,["slot",3,"lid",3,"slot",3,1,2]),
            (44.32,3.44,2.32,1.14,3),(45.29,3.44,2.32,1.14,2),
            (45.61,3.21,2.08,.95,1)])
    for x in (6.02,9.24):
        m.box((x,9.92,30.08),(x+.73,10.47,45.09),2,up=3,north=3)
        m.box((x,5.61,30.06),(x+.73,6.03,44.71),2,down=3)
    m.box((4.5,7.35,30.30),(4.99,8.04,43.98),3)
    tray(m,11.04,7.12,33.66,3.96,8.05)
    angled_beam(m,(10.89,6.75,14.22,8.51,41.40),(10.63,6.83,12.88,8.74,44.11))
    angled_beam(m,(10.63,6.83,12.88,8.74,44.11),(10.42,7.20,11.29,8.80,47.68))
    twin_bay(m)
    return m


def aircraft_40():
    fixed,slide=Mesh(),Mesh()
    # The compensator and the underbarrel piston move as a single unit.
    brake(slide,radius=1.53,bore=.94,start=-15,end=-8.14,port_count=5,neck=1.20)
    slide.turn([(-8.14,1.2,None),(-7.77,1.2,1),(-7.57,1.35,3),(-6.96,1.35,2),
                (-6.73,1.2,1),(24.68,1.54,"tube"),(24.97,1.6,3),
                (29.14,1.6,"spring"),(30.06,1.54,1),(30.23,1.6,3),(31,1.6,2)])
    for z in (-.14,13.71):
        slide.turn([(z,1.25,None),(z+.13,1.59,3),(z+1.02,1.59,2),(z+1.17,1.27,1)])
    slide.disc(ring(13,.65,N,8,5.2),0,False)
    slide.turn([(13,.65,None),(13,.91,4),(13.36,1.2,3),(14.63,1.2,2),(14.90,.84,1),
                (17.36,.84,4),(17.57,1.16,2),(18.16,1.16,3),(18.31,1.06,1),
                (28.86,1.06,"buffer"),(29.05,1.20,3),(31,1.20,2)],y=5.2)
    for z in (13.89,23.72,29.67):
        slide.box((7.43,5.88,z),(8.57,6.86,z+.76),2,east=3,west=3)

    # The front socket, octagonal breech, long slide rails and rear buffer stay fixed.
    flats=["slot",3,"lid",3,"slot",2,1,2]
    body(fixed,[(31,2.93,3.68,1.09,None),(31.57,3.5,4,1.34,3),
                (32.85,3.5,4,1.34,2),(33.17,3.08,3.58,1.1,1),
                (42.92,3.08,3.58,1.1,flats),(43.17,3.42,3.87,1.26,3),
                (44.16,3.42,3.87,1.26,2),(44.38,3.20,3.70,1.28,1),
                (55.31,3.2,3.70,1.28,flats),(55.62,3.5,4,1.3,3),
                (56.78,3.5,4,1.3,2),(57,3.16,3.54,1.17,1),
                (58.57,3.16,3.54,1.17,2),(59,2.59,2.89,.98,3)])
    for s in (-1,1):
        x=8+s*3.12
        for y in (5.81,9.65):
            fixed.box((x-.31,y,32.63),(x+.31,y+.54,55.80),2,up=4)
        fixed.box((x-.24,7.57,33.61),(x+.24,8.04,42.33),3)
    fixed.box((4.51,7.24,40.92),(5.26,8.54,42.35),2,up=4)
    fixed.box((6.73,11.35,33.68),(9.28,11.91,42.66),2,up="lid")
    fixed.box((6.38,4.14,46.81),(9.62,4.61,53.46),1,down=0)
    for x in (5.93,9.48):
        fixed.box((x,4.06,46.61),(x+.59,5.26,53.71),2)
    fixed.turn([(58.89,2.26,None),(59.25,2.40,3),(59.66,2.4,2),(59.81,1.95,1),
                (62.14,1.95,"spring"),(62.33,2.11,3),(62.68,2.11,2),
                (63,1.72,4),(63,1.21,2),(62.92,1.08,1)],cap=2)
    # Shoulder-mounted chamfered magazine and a short, enclosed guide to the feed port.
    fixed.box((7.64,11.49,45.41),(11.27,12.77,55.37),1)
    fixed.box((10.39,8.92,45.07),(12.42,11.97,54.79),2,east="lid")
    upper=Mesh()
    rotary_bay(upper,44.64,56.17,3,10.23)
    for face,mat in upper.faces:
        fixed.face([(x,y+5,z) for x,y,z in face],mat)
    flush_feed(fixed,35.35,47.84,9.57,14.50,9.53,.75,2,9.40)
    return fixed,slide


def export_30(key,housing,hand_scale,half_length,centre,drum=None,suffix="_drum"):
    obj=key
    base={"loader":"forge:obj","automatic_culling":False,"flip_v":False,
          "shade_quads":True,"ambientocclusion":False,"textures":{"particle":"radaraddon:block/"+SINGLE}}
    parts={key:housing}
    if drum:
        parts[key+suffix]=drum
        whole=Mesh()
        whole.faces=drum.faces+housing.faces
        obj=key+"_whole"
        whole.save(obj,SINGLE)
    for name,mesh in parts.items():
        mesh.save(name,SINGLE)
        write("models/block/"+name,{**base,"model":f"radaraddon:models/block/{name}.obj"})
    variants={"facing="+d:({"y":i*90} if i else {}) for i,d in enumerate(("north","east","south","west"))}
    variants.update({"facing=up":{"x":270},"facing=down":{"x":90}})
    write("blockstates/"+key,{"variants":{f:{"model":"radaraddon:block/"+key,**v} for f,v in variants.items()}})
    scale=7.4/half_length
    shift=(centre-8)*scale
    display={"gui":pose([23,-116,0],scale,[shift*.90,-shift*.17,0]),
             "ground":pose([0,90,0],scale*.74,[-shift*.74,3,0]),
             "fixed":pose([0,90,0],scale,[-shift,0,0])}
    for hand in ("lefthand","righthand"):
        display["thirdperson_"+hand]=pose([75,0,0],hand_scale,[0,(centre-8)*hand_scale+1,0])
        display["firstperson_"+hand]=pose([0,155,-6],hand_scale*.84,[-(centre-8)*hand_scale*.36,2,0])
    write("models/item/"+key,{**base,"model":f"radaraddon:models/block/{obj}.obj","display":display})


def supply(item,tip):
    # The four supply cases share the same unpainted body. Only the rounds differ.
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
        d.rectangle((9,y,10,y+2),tip)
        if item=="ammo_aphe":
            d.line((9,y,10,y),"#57788F")
            d.line((11,y,11,y+2),tip)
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
    export_30(SINGLE,single_30(),.34,31,19)
    export_30(TWIN,twin_30(),.29,37,25)
    housing,drum=seven_30()
    export_30(HEAVY,housing,.24,48,34,drum)
    housing,barrel=aircraft_40()
    export_30(FORTY,housing,.28,39,24,barrel,"_barrel")
    for name,colour in (("ammo_hei",COLORS[8]),("ammo_api",COLORS[7]),
                        ("ammo_apds",COLORS[5]),("ammo_aphe","#3C6179")):
        supply(name,colour)
