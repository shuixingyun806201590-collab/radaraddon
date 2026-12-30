"""Cannon material islands, 16 texels per block. Coordinates match the shipped meshes."""
from math import dist
from PIL import Image, ImageDraw

# Recess, joint, enamel, lip, guide rod, polished edge, case rim, case, identification band.
PAINT = ("#30353B", "#4A5058", "#6B727B", "#848D98", "#A8B1BC", "#C5CDD6",
         "#8E6A2E", "#C89B4B", "#C94A38")
GUIDE_SEAM = "#7A828C"
BRASS_EDGE = "#DFB86E"


def steel(heavy, legacy):
    sheet = Image.new("RGB", (256,256), PAINT[0])
    sheet.paste(legacy, (0,0))
    draw = ImageDraw.Draw(sheet)
    # These face UVs start at different offsets. Keep each island flat, including its
    # gutter, so adjacent facets read as one panel under the game's directional light.
    for mat in range(6):
        y = 128 + mat*21
        draw.rectangle((0,y,125,y+20), PAINT[mat])
        y = 26 + mat*17
        draw.rectangle((132,y,151,y+14), PAINT[mat])

    # The barrel is unwrapped along U. Each seat gets a single cut and a matching lip.
    draw.rectangle((132,4,251,19), PAINT[2])
    for seat in ((0,16,43,65) if heavy else (0,16)):
        x = 132 + seat
        draw.line((x,4,x,19), PAINT[1])
        draw.line((x+1,4,x+1,19), PAINT[3])

    # Cartridge UVs share the first texel at U=165. Use one continuous turned edge,
    # without changing colour between the individual facets around the cartridge.
    for mat, y in ((6,34),(7,47)):
        draw.rectangle((164,y,187,y+9), PAINT[mat])
        draw.line((165,y,165,y+9), PAINT[7] if mat == 6 else BRASS_EDGE)
    draw.line((15,86,15,96), BRASS_EDGE)
    return sheet


def uv(points, mat, original, front):
    # U runs along the bore on side walls. The original cut-window UVs are
    # pinned in the upper-left quadrant to keep the magazine sockets aligned.
    if isinstance(mat,tuple) or mat not in (0,1,2,3,4,5,6,7,"tube"):
        return original
    a,b,c = points[:3]
    u = dist(a,points[-1]) if len(points)==4 else dist(b,c)
    v = dist(a,b)
    u = min(112,max(.18,u))
    v = min(15,max(.18,v))
    seed = round(sum(7*p[0]+31*p[1]+13*p[2] for p in points)*10)
    # Reuse a small set of pixel-aligned islands for repeated ribs and fasteners.
    seed %= 11
    u = .72 if u < .95 else round(u) - .18
    v = .72 if v < .95 else round(v) - .18
    if mat == "tube":
        # Circumferential bands break up the shape without modifying any vertex.
        import math
        angle = math.atan2(a[1]+b[1]-16, a[0]+b[0]-16)
        row = round(angle*8/math.pi) % 16
        x,y = 132.12,4.12+row
        v = min(v,.74)
    elif mat in (6,7):
        x,y = 165.1,34.12+(mat-6)*13+(seed%8)
        v = min(v,.7)
        u = min(21,max(u,1))
    elif max(p[2] for p in points) < front+5.3 and u < 12 and v<12:
        x,y = 132.1+round(min(p[2] for p in points)-front), 26.1+17*mat+seed%3
    else:
        x = 2.08+(seed*19)%max(1,120-round(u))
        y = 130.08+mat*21+(seed*7)%max(1,16-round(v))
    return ((x,y),(x,y+v),(x+u,y+v),(x+u,y))
