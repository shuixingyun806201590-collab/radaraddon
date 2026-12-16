"""Greyhaven. Gothic west front, arcaded garth and guest wing. Local south is +Z."""

from math import ceil, hypot


def build(put):
    stones = {}
    wall = "stone_bricks"
    light = "polished_diorite"
    trim = "polished_andesite"
    dark = "deepslate_bricks"
    slate = "deepslate_tiles"
    lantern = "ochre_froglight"
    blue = "lapis_block"
    ruby = "red_terracotta"
    wood = "spruce_planks"
    beam = "dark_oak_log"

    def p(x,y,z,b=wall):
        n = (x*58217 + y*39293 + z*90499) & 65535
        n = ((n*n*71) ^ (n >> 5)) % 157
        if b == wall:
            if n < 13 and y < 4: b = 'mossy_stone_bricks'
            elif n < 22: b = 'cracked_stone_bricks'
            elif n < 37: b = 'andesite'
            elif n < 49: b = 'stone'
        elif b == slate:
            if n < 14: b = 'polished_deepslate'
            elif n < 19: b = 'cyan_terracotta'
        stones[x,y,z] = b

    def rect(x1,x2,y1,y2,z1,z2,b=wall):
        for x in range(x1,x2+1):
            for z in range(z1,z2+1):
                for y in range(y1,y2+1):
                    p(x,y,z,b)

    def line(x,z,a,b,mat=wall):
        for y in range(a,b+1): p(x,y,z,mat)

    def hall(x,r,z1,z2,h,rise):
        """Nave with recessed wall, projecting coping and ridge."""
        rect(x-r,x+r,-3,1,z1,z2)
        for xx in [x-r,x+r]:
            rect(xx,xx,2,h,z1,z2)
        for z in [z1,z2]:
            rect(x-r,x+r,2,h,z,z)
        for y in [1,h-1,h]:
            rect(x-r-1,x+r+1,y,y,z1-1,z2+1,trim if y!=h-1 else wall)
        for i in range(1,rise+1):
            a = ceil((r+1)*(rise-i)/rise)
            for dx in set((-a,a,max(0,a-1),-max(0,a-1))):
                rect(x+dx,x+dx,h+i,h+i,z1-1,z2+1,slate if a else dark)
            for z,sg in ((z1,-1),(z2,1)):
                rect(x-a,x+a,h+i,h+i,z,z)
                p(x-a,h+i,z+sg,trim)
                p(x+a,h+i,z+sg,trim)
        for a in range(-r,r+1):
            p(x+a,h+1,z2+1,trim)

    def fleche(x,z,y,r,h,bronze=False):
        """Octagonal slate spire with three narrow string courses."""
        for j in range(h):
            f = (1-j/h)
            rr = ceil(r*f**1.24) if j<h-2 else 0
            for a in range(-rr,rr+1):
                for b in range(-rr,rr+1):
                    if abs(a)+abs(b) > rr*1.48+0.55: continue
                    mat = slate
                    if j==0 or (a==0 or b==0): mat=dark
                    if j in (h//3,2*h//3): mat='dark_prismarine'
                    p(x+a,y+j,z+b,mat)
        p(x,y+h,z,'cut_copper' if bronze else dark)

    def cross(x,y,z):
        line(x,z,y,y+3,dark)
        for dx in (-1,1): p(x+dx,y+2,z,dark)
        p(x,y+2,z,'cut_copper')

    def triplet(x,y,z,h,lit=False):
        for dx in (-1,0,1):
            line(x+dx,z,y,y+h-2,dark)
            for j in range(h-2):
                b = dark if not dx else (lantern if lit and j in (1,2) else blue)
                p(x+dx,y+j,z,b)
            p(x+dx,y+h-2+int(not dx),z+1,trim)
            p(x+dx,y-1,z+1,trim)
        p(x,y+h-2,z,ruby)
        for dx in (-2,2): line(x+dx,z+1,y,y+h-3,trim)

    # West front and the quire.
    hall(10,8,-17,10,22,11)
    for sign in [-1,1]:
        for z in (-15,-9,-3,3):
            for dz in (-1,0,1):
                line(10+sign*8,z+dz,9,19-abs(dz),dark)
                if dz: line(10+sign*8,z+dz,11,17,blue)
            p(10+sign*8,17,z,ruby)
        # Flying buttresses, stepped with a narrow slot below each arch.
        for z in (-12,-6,0,6):
            x = 10+sign*14
            rect(x-1,x+1,-3,10,z-1,z+1)
            rect(x-1,x+1,11,11,z-1,z+1,trim)
            for dx in range(6):
                xx = x-sign*dx
                line(xx,z,11+dx,14+dx)
                p(xx,15+dx,z,trim)
            fleche(x,z,15,1,4)
    for y in (3,11):
        rect(3,17,y,y,11,11,trim)

    # Lower door and archivolts, splayed at three different depths.
    for d in range(3):
        r = 2+d
        for i in range(-r,r+1):
            y = 9+d-abs(i)
            if d==0: line(10+i,10,2,y-1,beam if not i else wood)
            front=11+d
            if abs(i)==r: line(10+i,front,2,y,trim if d!=1 else wall)
            for j in (y,y+1): p(10+i,j,front,trim if d!=1 else wall)
    rect(7,13,2,2,11,14,trim)
    rect(6,14,1,1,11,15,wall)
    rect(6,14,0,0,15,19,'andesite')
    for x in (6,14):
        p(x,6,14,lantern)
        p(x,7,14,dark)

    # Rose window. Recessed cobalt and ruby fields with stone spokes.
    for u in range(-5,6):
        for v in range(-5,6):
            d = hypot(u,v)
            if d>5.55: continue
            a,b = abs(u),abs(v)
            if d>=4.56:
                p(10+u,17+v,11,light if a*b==0 else trim)
            elif d<=.5:
                p(10+u,17+v,11,lantern)
            elif (a==b or not a*b) and d>1.5:
                p(10+u,17+v,11,trim)
                p(10+u,17+v,10,dark)
            else:
                mat = lantern if (a,b) in ((2,1),(1,2)) else ruby if d<2 or d>4 else blue
                p(10+u,17+v,10,mat)
    triplet(10,24,10,6)
    cross(10,34,10)
    for k in (-1,1):
        for i in range(4):
            x = 10+k*(7-i)
            line(x,11,23,24+i,trim if i%2==0 else dark)

    def belfry(x,z,h,peak):
        rect(x-3,x+3,-3,h,z-3,z+3)
        for j in (2,10,18,h-9,h-1,h):
            for dx in range(-4,5):
                for dz in range(-4,5):
                    if abs(dx)+abs(dz)<8:
                        p(x+dx,j,z+dz,trim if j!=h-1 else wall)
        for side in (-1,1):
            # Paired angle buttresses with crocketed tips.
            for dz in (-3,3):
                for i in range(1,h+1):
                    b = trim if i in (2,10,18,h-9,h) else wall
                    p(x+4*side,i,z+dz,b)
                    p(x+3*side,i,z+(4 if dz>0 else -4),b)
                rect(x+4*side,x+4*side,-3,0,z+dz,z+dz)
                rect(x+3*side,x+3*side,-3,0,z+dz*4//3,z+dz*4//3)
                a = x+4*side
                line(a,z+dz,h+1,h+5,trim)
                fleche(a,z+dz,h+5,1,4)
            for i in (4,12):
                line(x+side,z+3,i,i+4,dark)
                line(x+side,z+3,i+1,i+2,lantern if i==12 else blue)
                p(x+side,i+5,z+4,trim)
            for dx in (-1,1):
                for i in range(h-7,h-2):
                    p(x+dx,i,z+3*side,dark)
                    p(x+3*side,i,z+dx,dark)
                    if i==h-6:
                        p(x+3*side,i,z+dx,'spruce_planks')
                        p(x+dx,i,z+3*side,'spruce_planks')
                p(x+2*dx,h-3,z+4*side,trim)
                p(x+dx,h-2,z+4*side,trim)
                p(x+4*side,h-3,z+2*dx,trim)
                p(x+4*side,h-2,z+dx,trim)
            line(x+2*side,z+4,h-8,h-4,wall)
        for i in range(19,h-10):
            p(x,i,z+3,dark)
        if h>30:
            for dx in (-1,1):
                p(x+dx,20,z+3,blue)
                p(x+dx,21,z+3,blue)
                p(x+dx,22,z+4,trim)
        fleche(x,z,h+1,4,peak-h-1,True)

    belfry(0,10,33,55)
    belfry(20,10,27,42)

    # Garth, cloister gallery and the monks' dormitory.
    rect(-28,-4,0,0,-15,13,'andesite')
    rect(-20,-6,0,0,-4,6,'moss_block')
    rect(-21,-5,-3,10,-15,-7)
    for dz in range(-5,6):
        y=17-abs(dz)
        rect(-21,-5,10,y,-11+dz,-11+dz,slate)
    # Bell lantern over the rear roof, placed clear of the cross.
    rect(-16,-12,15,22,-13,-9)
    for x in (-15,-13): line(x,-9,18,21,dark)
    fleche(-14,-11,23,3,9)
    for x in range(-20,-6,3):
        line(x,-7,4,7,dark if x%2 else lantern)
        p(x,8,-6,trim)
    hall(-25,5,-15,11,11,8)
    triplet(-25,5,11,6,True)
    line(-25,12,13,15,dark)
    for x in (-29,-21):
        rect(x-1,x+1,-3,4,12,13)
        rect(x,x,-3,12,12,12)
        fleche(x,12,13,1,3)
    for z in range(-12,11,5):
        for x in (-30,-20):
            line(x,z,4,8,dark)
            line(x,z,6,7,lantern if z==3 else wood)
    for x in (-29,-20):
        rect(x,x+1,7,17,-8,-7,wall)
        rect(x,x+1,18,18,-8,-7,trim)
    for z in (8,12):
        for x in range(-21,0,4):
            rect(x,x,-3,6,z,z)
            rect(x-1,x+1,1,1,z,z+1,trim)
            rect(x-1,x+1,5,5,z,z,trim)
            rect(x-2,x+2,6,6,z,z)
        rect(-21,0,7,7,z,z,trim)
    for z in range(7,14):
        y=11-abs(z-10)
        rect(-21,-2,y,y,z,z,slate if z!=10 else dark)
    for z in (14,15):
        rect(-28,-4,0,0,z,z,'andesite')
    for x in (-28,-23,-17,-12,-5):
        for j in range(0,4):
            rect(x-1,x+1,j,j,16,17,'moss_block')
        p(x,4,16,'moss_block')
    for (x,y,z),b in stones.items():
        put(x,y,z,b)
