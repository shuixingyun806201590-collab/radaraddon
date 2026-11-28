"""Paint the three air-round exterior meshes for the block atlas."""
from collections import defaultdict
import math
from PIL import Image, ImageDraw

PALETTE = {
    "body": (171,179,181), "tail": (153,164,167), "frontfin": (135,149,153),
    "darkfin": (98,115,116), "nose": (83,97,102), "lightnose": (201,207,205),
    "glass": (63,79,85), "steel": (120,132,136), "ring": (94,107,111),
    "yellow": (203,164,74), "brown": (150,113,83), "green": (86,111,96),
    "orange": (176,102,74)
}
WIDTH, HEIGHT, TILE = 128, 256, 16


def shade(color,amount):
    return tuple(min(255,max(0,c+amount)) for c in color)


def section(name, group, mat, points):
    if group.startswith("decal") or group.startswith("panel_") or group.endswith("_inset"):
        return None
    radial = max(math.hypot(x-.5,y-.5) for x,y,z in points)
    fin = "fin" in group or "canard" in group
    if name == "medium_radar_a" and mat == "body" and radial > .078:
        fin = True
    if fin:
        if "canard" in group: return "frontfin"
        return "darkfin" if name=="light_ir_b" else "tail"
    if mat.startswith("ring_") or mat.startswith("band_"):
        return {"ring_black":"ring","ring_yellow":"yellow","band_yellow":"yellow",
                "band_brown":"brown","band_darkgreen":"green","ring_orange_red":"orange"}.get(mat,"steel")
    if "dome" in group or "window" in mat: return "glass"
    if mat=="nose_white": return "lightnose"
    if mat in ("metal_dark","nose","front_green"): return "nose"
    if mat in ("nozzle_cone_gray","iron_ring","gray","text_black") or "nozzle" in group: return "steel"
    if mat=="yellowgreen": return "yellow"
    return "body"


def atlas(name,sections):
    img=Image.new("RGB",(WIDTH,HEIGHT),PALETTE["body"])
    d=ImageDraw.Draw(img)
    for slot,key in enumerate(sections):
        top=slot*TILE
        base=PALETTE[key]
        for y in range(TILE):
            # Block out the broad surface first. Reserve the darkest shade for the underside / wing root.
            delta = 6 if y<4 else (1 if y<9 else (-4 if y<12 else -10))
            d.line((0,top+y,WIDTH-1,top+y),fill=shade(base,delta))
        if key=="body":
            for x in (31,76,108):
                d.line((x,top,x,top+15),fill=shade(base,-20))
                d.line((x+1,top+1,x+1,top+12),fill=shade(base,5))
            # A short painted stencil replaces tiny protruding letters in the supplied mesh.
            for x,w in ((51,7),(61,3)):
                d.rectangle((x,top+6,x+w,top+6),fill=shade(base,-36))
            d.line((52,top+8,56,top+8),fill=shade(base,-23))
        if key in ("tail","darkfin","frontfin"):
            d.rectangle((0,top,127,top+1),fill=shade(base,14))
            d.rectangle((0,top+12,127,top+15),fill=shade(base,-18))
            if key=="tail" and name=="light_ir_a":
                d.polygon([(52,top),(127,top),(127,top+5),(74,top+5)],fill=(101,126,115))
        if key=="glass":
            d.rectangle((38,top+3,86,top+4),fill=(136,149,151))
        if key in ("yellow","orange","green","brown"):
            d.line((0,top+4,127,top+4),fill=shade(base,8))
    return img


def paint_mesh(name, lines, output_texture):
    vertices=[]; normals=[]; faces=[]; bounds=defaultdict(list); used=set()
    group="body"; mat="body"; duplicate=set()
    for line in lines:
        t=line.split()
        if not t: continue
        if t[0]=="v": vertices.append(tuple(map(float,t[1:])))
        elif t[0]=="vn": normals.append(line)
        elif t[0] in ("o","g"): group=t[1]
        elif t[0]=="usemtl": mat=t[1]
        elif t[0]=="f":
            refs=[v.split("/") for v in t[1:]]
            pts=[vertices[int(v[0])-1] for v in refs]
            tile=section(name,group,mat,pts)
            if tile is None: continue
            # Discard identical faces of the same winding (including cyclic vertex offsets).
            cycle=min(tuple(pts[i:]+pts[:i]) for i in range(len(pts)))
            if cycle in duplicate: continue
            duplicate.add(cycle)
            bounds[(group,tile)].extend(p[2] for p in pts)
            used.add(tile);faces.append((group,tile,refs))
    sections=[key for key in PALETTE if key in used]
    atlas(name,sections).save(output_texture)
    out=[lines[0],"usemtl exterior"]+["v %.7f %.7f %.7f"%v for v in vertices]+normals
    slots={tile:i for i,tile in enumerate(sections)}
    low=min(p[2] for p in vertices);high=max(p[2] for p in vertices)
    limits={key:(min(v),max(v)) for key,v in bounds.items()}
    last=None;uvs={}
    for group,tile,refs in faces:
        if group!=last:out.append("g "+group);last=group
        ids=[]
        for ref in refs:
            x,y,z=vertices[int(ref[0])-1];radius=math.hypot(x-.5,y-.5)
            if tile in ("tail","darkfin","frontfin"):
                lo,hi=limits[(group,tile)]
                u=(z-lo)/max(.0001,hi-lo)
                v=1-min(1,max(0,(radius-.06)/(.23 if name=="medium_radar_a" else .18)))
            else:
                u=(z-low)/(high-low)
                v=(1-(y-.5)/max(.00001,radius))*.5
            # Half-pixel insets prevent edge sampling from the adjacent material.
            uv=(round((1.5+u*(WIDTH-3))/WIDTH,6),round((slots[tile]*TILE+1.5+v*(TILE-3))/HEIGHT,6))
            if uv not in uvs:
                uvs[uv]=len(uvs)+1
                out.append("vt %.6f %.6f"%uv)
            normal="/"+ref[2] if len(ref)>2 and ref[2] else ""
            ids.append(ref[0]+"/"+str(uvs[uv])+normal)
        out.append("f "+" ".join(ids))
    return out
