"""Small riverside buildings.  put(x,y,z,material); +z faces the road."""
from random import Random

OAK = "spruce_planks"
BEAM = "dark_oak_wood"
FRAME = "spruce_wood"
WINDOW = "gray_terracotta"
LAMP = "ochre_froglight"
DARK = "polished_blackstone"
LIGHT = "polished_andesite"
STONE = "stone_bricks"
TILES = "deepslate_tiles"
SLATE = "deepslate_bricks"
ROOFS = [
    ('bricks','terracotta','granite','red_terracotta'),
    ('spruce_planks','stripped_spruce_wood','dark_oak_planks','spruce_planks'),
    ('deepslate_tiles','deepslate_bricks','polished_deepslate','deepslate_tiles'),
    ('packed_mud','stripped_oak_wood','stripped_spruce_wood','packed_mud'),
    ('red_terracotta','bricks','mud_bricks','terracotta'),
]
def span(a,b):
    return range(a,b+1)

def rock(r):
    return r.choice((STONE,STONE,STONE,'andesite','cobblestone','cracked_stone_bricks'))

def house(put,seed=0,kind=0):
    r=Random(seed*911+kind*73)
    # Half widths of the outer timber frame, jetty and the number of stories.
    w,d,levels=[(r.choice((5,6)),5,2),(7,6,3),(5,4,1),(7,4,2)][kind]
    jet=int(levels>1)
    base=levels*4+1
    ridgex=(kind in (1,3) or r.random()<.4)
    wall=r.choice(['smooth_sandstone','calcite','white_terracotta','birch_planks','white_terracotta'])
    roof=r.choice(ROOFS if kind!=2 else ROOFS[1:4])
    ridge='dark_oak_planks' if roof[0]!=TILES else DARK
    slope=r.choice([1.1,1.25,1.42])
    def tile():
        return roof[0] if r.random()<.77 else r.choice(roof)
    def box(x1,y1,z1,x2,y2,z2,m):
        for y in span(y1,y2):
            for z in span(z1,z2):
                for x in span(x1,x2):
                    put(x,y,z,m)
    def frame(n):
        return {7:[-7,-2,2,7],6:[-6,-2,2,6],5:[-5,0,5],4:[-4,0,4],3:[-3,0,3]}[n]
    for x in span(-w+jet,w-jet):
        for z in span(-d+jet,d-jet):
            for y in span(-2,1):
                put(x,y,z,rock(r))
    for k in range(levels):
        a,b=(w-jet,d-jet) if k==0 else (w,d)
        h=1+4*k
        if k==1: box(-a,h,-b,a,h,b,FRAME)
        box(-a,h+4,-b,a,h+4,b,FRAME)
        for axis,n,offset in [(0,a,b),(1,b,a)]:
            for s in (-1,1):
                def p(u,v,material,pop=0):
                    j=(offset+pop)*s
                    put(*((u,v,j) if axis==0 else (j,v,u)),material)
                for i,(lo,hi) in enumerate(zip(frame(n),frame(n)[1:])):
                    mid=(lo+hi)//2
                    light=LAMP if r.random()<.51 else WINDOW
                    for u in span(lo,hi):
                        p(u,h+4,BEAM)
                        for v in span(1,3):
                            m=rock(r) if k==0 and levels>1 else wall
                            if u in (lo,hi): m=BEAM
                            elif v<=2 and u==mid: m=light
                            elif k and v==1 and abs(u-mid)==1: m=FRAME
                            p(u,h+v,m)
                    p(mid,h,OAK,1)
                    if k==0 and jet:
                        p(lo,h+3,FRAME,1)
                        p(hi,h+3,FRAME,1)
    # Stout lintel, steps and storefront.
    door=-3 if kind==3 else r.choice((-2,0,2))
    z=d-jet
    box(door-1,1,z,door+1,4,z,BEAM)
    box(door,1,z,door,3,z,'stripped_spruce_wood')
    box(door-1,0,z+1,door+1,0,z+2,STONE)
    put(door-1,3,z+1,LAMP)
    if kind!=3:
        for x in span(door-2,door+2):
            box(x,4,z+1,x,4,z+2,FRAME)
            if abs(x-door)==2:
                box(x,0,z+2,x,3,z+2,OAK)
        if kind==1:
            box(3,4,z+1,3,4,z+3,BEAM)
            box(3,2,z+3,3,3,z+3,'red_wool')
            put(3,1,z+3,'yellow_terracotta')
        # Coops, crates and stacked cordwood under the eaves.
        cx=4 if door<=0 else -4
        box(cx-1,1,z+1,cx+1,1,z+1,OAK)
        put(cx,2,z+1,'stripped_oak_log')
        put(cx+1,2,z+1,'hay_block')
    # Opposing gables with exposed rafters, varying pitch, slate or clay shingles.
    short,long=(d,w) if ridgex else (w,d)
    def g(u,y,t,m):
        put(*((t,y,u) if ridgex else (u,y,t)),m)
    def ht(u):
        return base+round((short+1-abs(u))*slope)
    for u in span(-short-1,short+1):
        top=ht(u)
        for t in span(-long-1,long+1):
            rim=abs(t)==long+1
            if abs(t)==long:
                for y in range(base+1,top):
                    m=BEAM if u==0 or (y-base)%4==0 else wall
                    if abs(u)==2 and y in (base+1,base+2): m=WINDOW
                    g(u,y,t,m)
            for y in span(max(base,ht(abs(u)+1)),top):
                m=ridge if rim or u==0 or abs(u)==short+1 else tile()
                g(u,y,t,m)
        if u==0:
            for t in (-long-1,long+1):
                g(u,top+1,t,FRAME)
    # Roof dormer over the entrance.
    if ridgex:
        dx=-2 if kind==3 else (3 if kind==1 else 0)
        for i in span(-2,2):
            for zz in span(d-3,d):
                top=base+5-abs(i)
                for yy in span(max(base+1,ht(zz)-1),top):
                    m=wall if i==0 else FRAME
                    if yy>=top-1: m=ridge if zz==d else tile()
                    elif i==0 and zz==d: m=LAMP
                    put(dx+i,yy,zz,m)
    # Fireplace and chimney.
    x0,z0=(w-2,-2) if ridgex else (-2,-d+2)
    y0=ht(0)+r.choice((0,1,2))
    box(x0,base,z0,x0+1,y0,z0+1,r.choice(['bricks',STONE,'andesite']))
    box(x0,y0+1,z0,x0+1,y0+1,z0+1,'cobblestone')
    put(x0,y0+2,z0,DARK)
    if kind==3:
        # Iron-banded overshot wheel on an axle on the river side.
        box(3,3,4,3,3,8,BEAM)
        for x in span(-5,5):
            for y in span(-5,5):
                rad=x*x+y*y
                if 16<=rad<=26:
                    for z in (6,7):
                        put(3+x,3+y,z,FRAME if z==7 else OAK)
                    if (x+2*y)%3==0: put(3+x,3+y,5,OAK)
                elif rad<16 and (x==0 or y==0 or abs(x)==abs(y) or (abs(x)==2 and abs(y)==1)):
                    put(3+x,3+y,7,OAK)
        box(2,2,8,4,4,8,'dark_oak_planks')
        put(3,3,8,'iron_block')

    # Ground-floor doorway, benches, shelves and open flights under the rafters.
    for j in (2,3):
        put(door,j,d-jet,'air')
    aw=w-jet-1
    for side in (-1,1):
        put(side*aw,2,-d+jet+1,'bookshelf')
        put(side*aw,3,-d+jet+1,LAMP)
    for j in range(-1,2):
        put(aw,2,j,'crafting_table' if j==0 else OAK)
    for floor in range(levels-1):
        stair_x=-aw if floor==0 else aw
        level=1+4*floor
        for step in range(1,5):
            zz=step-2 if floor==0 else 2-step
            for y in span(level+1,level+step): put(stair_x,y,zz,OAK)
            if step<4:
                put(stair_x,level+4,zz,'air')

        put(0,level+4,0,LAMP)
        for xx in range(-2,2):
            put(xx,level+5,1,'bookshelf' if xx==-2 else OAK)



def church(put):
    r=Random(8152)
    def box(x1,y1,z1,x2,y2,z2,m=None):
        for y in span(y1,y2):
            for z in span(z1,z2):
                for x in span(x1,x2):
                    put(x,y,z,m or rock(r))
    # Long nave, the windows sit between ashlar buttresses.
    box(-10,-2,-5,10,11,5)
    box(-11,0,-6,11,1,6,STONE)
    for s in (-1,1):
        for xx in (-9,-4,1,6,10):
            box(xx,1,6*s,xx,10,6*s,STONE)
            box(xx,1,7*s,xx,4,7*s,LIGHT)
            put(xx,11,6*s,SLATE)
        for center in (-7,-2,3,8):
            for u in (-1,0,1):
                for y in span(3,10-2*abs(u)):
                    m=LIGHT if u==0 or y==3 or y==10-2*abs(u) else WINDOW
                    if abs(u) and y in (5,6): m=LAMP
                    put(center+u,y,s*5,m)
            put(center,9,s*5,LAMP)
    # Steep slate roof and stone coping.
    for z in span(-7,7):
        h=11+round((7-abs(z))*1.2)
        for x in span(-11,11):
            if abs(x)==10:
                for y in span(11,h):
                    put(x,y,z,rock(r))
            for y in span(h-1,h):
                m=DARK if z==0 else (SLATE if r.random()<.18 else TILES)
                put(x,y,z,LIGHT if abs(x)==11 else m)
    for s in (-1,1):
        for z in span(-2,2):
            box(s*10,4,z,s*10,12-abs(z),z,WINDOW if z%2 else LIGHT)
        put(s*10,14,0,LAMP)
    # Projecting belfry, small pinnacles around a steep faceted broach spire.
    cx,cz=-7,4
    box(cx-3,-2,cz-3,cx+3,22,cz+3)
    for y in (1,10,16,23):
        box(cx-4,y,cz-4,cx+4,y,cz+4,LIGHT if y!=23 else STONE)
    for s in (-1,1):
        for t in (-1,1):
            x,z=cx+4*s,cz+4*t
            box(x,0,z,x,9,z,STONE)
            box(x-s,1,z,x-s,22,z,LIGHT)
            box(x,1,z-t,x,22,z-t,LIGHT)
            box(x,24,z,x,26,z,SLATE)
        for i in (-1,1):
            for y in span(18,21):
                m=LAMP if y==19 else DARK
                put(cx+i,y,cz+3*s,m)
                put(cx+3*s,y,cz+i,m)
        put(cx,22,cz+3*s,DARK)
        put(cx+3*s,22,cz,DARK)
        box(cx+3*s,12,cz,cx+3*s,14,cz,WINDOW)
        box(cx,12,cz+3*s,cx,14,cz+3*s,LAMP)
    for x in span(-2,2):
        box(cx+x,1,7,cx+x,7-abs(x),7,FRAME if abs(x)<2 else DARK)
        put(cx+x,8-abs(x),8,STONE)
    box(-9,0,8,-5,0,10,LIGHT)
    for y in span(24,35):
        radius=max(0,(35-y)//3)
        for x in span(-radius,radius):
            for z in span(-radius,radius):
                if abs(x)+abs(z)<=radius*1.6+.5:
                    m=SLATE if x==0 or z==0 else TILES
                    put(cx+x,y,cz+z,m)
    box(cx,35,cz,cx,38,cz,'stripped_oak_wood')
    box(cx-1,37,cz,cx+1,37,cz,'stripped_oak_wood')
    # Enter under the tower. Keep the chancel aligned with the east window.
    box(-8,2,-2,-6,6,7,'air')
    box(-6,2,1,-3,5,2,'air')
    box(-4,2,-4,9,9,4,'air')
    box(-8,1,-2,8,1,2,LIGHT)
    for i in (-2,1,4):
        box(i,2,-4,i,2,-2,OAK)
        box(i,2,2,i,2,4,OAK)
        put(i,8,-4,LAMP)
        put(i,8,4,LAMP)
    box(7,2,-2,9,2,2,STONE)
    box(8,3,-1,8,3,1,LIGHT)
    box(9,3,0,9,8,0,FRAME)
    box(9,6,-2,9,6,2,FRAME)
    put(9,6,0,LAMP)
