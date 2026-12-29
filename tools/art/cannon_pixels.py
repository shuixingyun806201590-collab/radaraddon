"""Sixteen texels per block for cannon skins. Shared axial strips, brushed facets and stamped details."""
from PIL import Image
from math import dist, floor
from random import Random

BASE = [(24,26,30),(42,46,51),(55,61,68),(70,77,86),(84,92,102),(110,118,129),
        (140,109,63),(176,141,87),(158,71,53)]
DARK = (27,30,35)
LIP = (110,118,129)


def tint(c, v):
    if c[0] > c[2]:
        return tuple(max(0,min(255,k + round(v*w))) for k,w in zip(c,(1,.85,.56)))
    return tuple(max(lo,min(hi,k+v)) for k,lo,hi in zip(c, BASE[0], (130,139,152)))


def stamp(img, seed):
    # A small number of connected pixels in a rolled streak. Keep identification paint crisp.
    rnd = Random(seed)
    px = img.load()
    for y in range(img.height):
        v = 0
        for x in range(img.width):
            c = px[x,y]
            if c[0] > c[1] + 35 or c[2]-c[0] > 25: continue
            if x % 4 == 0 or rnd.random() < .22: v = rnd.choice((-6,-4,0,1,3,6))
            n = v + rnd.choice((-6,-2,-1,0,1,2,5))
            if c == (42,46,51): n -= 6
            if c == (85,92,102): n += 9
            px[x,y] = tint(c, n)


def steel(heavy, legacy):
    stamp(legacy, 319 if heavy else 131)
    sheet = Image.new("RGB",(256,256),DARK)
    sheet.paste(legacy, (0,0))
    px = sheet.load()
    rnd = Random(580 if heavy else 270)
    for mat in range(6):
        top = 130 + mat * 21
        for y in range(-2,19):
            roll = rnd.choice((-5,-2,0,0,2,6))
            for x in range(126):
                if x%4 == 0 or rnd.random() < .28:
                    stroke = rnd.choice((-8,-5,-2,0,1,3,4,8))
                noise = rnd.choice((-5,-2,-1,0,1,2,5))
                v = roll+stroke+noise
                if mat == 0: v = v//3
                if mat == 1: v -= 3
                if mat == 5: v -= 5
                if mat in (2,3,4):
                    if x%29 == 1 and 1 < y < 8: v -= 14
                    if x%29 == 2 and 2 < y < 8: v += 10
                    if rnd.random() < .012: v += 20
                px[x,top+y] = tint(BASE[mat], v)
    # Barrel strips are cut to the actual length of each mesh. Burnt bluing, dry ring seats
    # and a broken axial reflection, pale only where an exposed facet can catch the light.
    for row in range(16):
        base = (2,3,2,2,4,3,2,2,2,1,1,2,3,2,1,2)[row]
        for x in range(120):
            if x%5 == 0 or rnd.random()<.25: v = rnd.choice((-7,-4,0,2,5,9))
            shine = 17 if row in (3,13) and x%17 in (3,4,5,6,9,10,11) else 0
            soot = max(0, 20 - x*3 + rnd.randint(-5,4))
            color = tint(BASE[base], v+shine-soot+rnd.randint(-4,4))
            if x in (0,1,16,43,65): color = tint(BASE[1],rnd.randint(-6,3))
            if x in (2,17,44,66): color = tint(BASE[3],rnd.randint(-7,14))
            px[132+x,4+row] = color
    # Muzzle and groove metal is dirtier than the centre of the barrel.
    for i in range(6):
        for x in range(20):
            for y in range(15):
                soot = max(0,18-x*2+rnd.randint(-4,6))
                px[132+x,26+i*17+y] = tint(BASE[i],rnd.randint(-7,6)-soot)
    for index in (6,7):
        for y in range(10):
            for x in range(24):
                v=(-21,-4,12,24,7,-3,-14,-10,-6,-20)[y]+rnd.randint(-5,5)
                if x in (1,22): v -= 23
                px[164+x,34+(index-6)*13+y] = tint(BASE[index],v)
    # The case stripe is an inset rather than a colour wash over the steel link.
    for y in range(87,96):
        for x in range(4,20):
            px[x,y]=tint(BASE[6 if x in (4,15,16,19) else 7],(2,18,14,2,-5,-13,3,-7,-15)[y-87])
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
