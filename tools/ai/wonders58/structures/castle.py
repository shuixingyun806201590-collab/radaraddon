"""Greywater, a Rhine hill castle for the offline voxel landscape study.

build(put) uses local integer block centres. The path comes from +Z along x=0.
The moat-facing gate opens to a forecourt below a raised residential bailey.
"""
from math import atan2, cos, floor, hypot, pi
from random import Random


def build(put):
    rnd = Random(812902)
    def seq(a,b):
        return range(a,b+1)

    dark = 'deepslate_bricks'
    cap = 'polished_deepslate'
    slate = 'deepslate_tiles'
    stone = 'stone_bricks'
    light = 'polished_andesite'
    timber = 'dark_oak_log'
    oak = 'spruce_planks'
    offwhite = 'mushroom_stem'
    red = 'red_wool'
    shade = 'red_terracotta'
    gold = 'yellow_terracotta'
    unlit = 'black_concrete'
    lamp = 'ochre_froglight'
    def ashlar(y):
        v = rnd.randrange(100)
        if y <= 4:
            if v < 23: return 'tuff'
            if v < 36: return 'mossy_stone_bricks'
        if v < 65: return stone
        if v < 75: return 'cracked_stone_bricks'
        if v < 90: return 'andesite'
        return 'stone'
    def fill(x1,x2,y1,y2,z1,z2,b=None):
        for x in seq(x1,x2):
            for y in seq(y1,y2):
                for z in seq(z1,z2):
                    put(x,y,z,b or ashlar(y))
    def banner(x,y,z,h):
        for dx in (-1,0,1):
            put(x+dx,y+1,z,timber)
            for i in range(h-abs(dx)):
                b=gold if (i==2 or (dx==0 and i in (1,3,4))) else shade if dx==-1 else red
                put(x+dx,y-i,z,b)
    def pennant(x,y,z,n):
        h=5 if n>7 else 3
        fill(x,x,y,y+h+1,z,z,timber)
        put(x,y+h+2,z,gold)
        for i in seq(1,n):
            # Fold the trailing end, preserving a one-voxel seam at each turn.
            shift = int(i>=4) + int(i>=n-1)
            high = y+h+(1 if n>7 and 3<=i<=6 else 0)
            for d in range(max(1,h-(1+i//3))):
                b=shade if i in (4,7) else red
                if i==2 and d==1: b=gold
                put(x+i,high-d,z-shift,b)
                if i in (4,n-1): put(x+i,high-d,z-shift+1,b)
    def tower(a,c,r,h,spire=0,flag=0,base=-3):
        # Rounded batter, corbel table, projecting upper chamber.
        for x in seq(-r-2,r+2):
            for z in seq(-r-2,r+2):
                d=hypot(x,z)
                if d>r+1.55:continue
                t=atan2(z,x)
                for y in seq(base,h):
                    rr = r+.35
                    if y<=base+4: rr+=.9
                    if y==h-5 and int((t+pi)*r*1.5)%3!=1: rr+=.8
                    if y>=h-4: rr+=1
                    if d>rr:continue
                    b=ashlar(y)
                    if y==base+4 or y==h-4 or y==h-1: b=light
                    if y==h: b=dark if spire else light
                    if y==h-3 and d>rr-1 and (int((t+pi)*r*1.5)%3==1):
                        b=unlit
                    if y==h-5 and d>rr-.7:b=light
                    if h>22 and y==h-13: b=light
                    put(a+x,y,c+z,b)
                if not spire:
                    if r+.25<d<=r+1.4:
                        put(a+x,h+1,c+z,ashlar(h))
                        if cos((r+1)*2*t)>.02:
                            put(a+x,h+2,c+z,light)
                    continue
                for y in range(spire):
                    roofR=.18+(r+1.48)*(1-y/spire)**1.18
                    if d>roofR:break
                    b=slate
                    if y==0 or (y==spire-3 and spire>10): b=cap
                    elif abs(x*z)==0 or (abs(x)==abs(z) and abs(x)>1):b=dark
                    put(a+x,h+y+1,c+z,b)
        for ax,az in [(1,0),(-1,0),(0,1),(0,-1)]:
            def front(w,rain,y,b):
                put(a+ax*rain+az*w,y,c+az*rain-ax*w,b)
            # Deep lancet reveals. The window sits one voxel behind the rim.
            for floorNo,y0 in enumerate(range(h-10,base+5,-7)):
                for u in ((-1,1) if r>=5 and floorNo%2==0 else (0,)):
                    lit=rnd.random()<.43
                    for i in range(3 if floorNo==0 else 2):
                        front(u,r,y0+i,'air')
                        front(u,r-1,y0+i,lamp if lit and i<2 else unlit)
                    front(u,r+1,y0-1,light)
            if spire:
                for u in ((-1,1) if r>=4 else (0,)):
                    front(u,r+1,h-2,lamp if rnd.random() < .32 else unlit)
            if r>=5 and spire:
                for u in seq(-1,1):
                    for k in seq(1,4-abs(u)):
                        front(u,r,k+h,stone if k<4-abs(u) else dark)
                        front(u,r-1,k+h,dark)
                front(0,r,h+2,unlit)
        if flag:pennant(a,h+spire,c,flag)
        elif spire:put(a,h+spire+1,c,cap)

    def palas(x0,x1,z0,z1,h,rise):
        # East-west great hall, plastered half-timber attic and a steep slate roof.
        mid=(z0+z1)//2
        half=z1-mid
        fill(x0,x1,0,h,z0,z1)
        for y in (h-12,h-6,h):
            fill(x0-1,x1+1,y,y,z0-1,z1+1,light if y<h else timber)
        for x in seq(x0,x1):
            if x in (x0,x1) or (x-x0)%5==0:
                fill(x,x,4,h-6,z1+1,z1+1,light)
                fill(x,x,4,10,z1+2,z1+2)
            if x in (x0,x1) or (x-x0)%5==0 or (x-x0)%5==2:
                fill(x,x,h-5,h-1,z1,z1,timber)
            else:
                fill(x,x,h-5,h-1,z1,z1,offwhite)
                fill(x,x,h-4,h-2,z1,z1,lamp if rnd.random()<.5 else unlit)
        for x in range(x0+2,x1-1,5):
            for y in (h-16,h-10):
                fill(x-1,x+2,y-1,y-1,z1+1,z1+1,light)
                for u in (x,x+1):
                    fill(u,u,y,y+2,z1,z1,'air')
                    fill(u,u,y,y+2,z1-1,z1-1,lamp if rnd.random()<.55 else unlit)
                fill(x,x+1,y+3,y+3,z1,z1,light)
        for dy in seq(1,rise):
            width=round((half+1)*(rise-dy)/(rise-1))
            for z in seq(mid-width,mid+width):
                fill(x0-1,x1+1,h+dy,h+dy,z,z,slate if dy>1 else cap)
                for x in [x0-1,x1+1]:
                    put(x,h+dy,z,light if abs(z-mid)<width else cap)
        fill(x0-2,x1+2,h+rise+1,h+rise+1,mid,mid,cap)
        for x in range(x0+3,x1,5):
            fill(x-1,x+1,h+1,h+3,z1-2,z1,stone)
            fill(x,x,h+1,h+3,z1,z1,unlit)
            for i in range(3):
                fill(x+i-2,x+2-i,h+4+i,h+4+i,z1-3,z1+1,dark)
        for x in (x0+2,x1-2):
            fill(x,x+1,h+6,h+rise+2,mid-3,mid-2,'bricks')
            fill(x,x+1,h+rise+3,h+rise+3,mid-3,mid-2,light)

    # The two courts step down to the entrance, leaving a clear passage.
    fill(-24,24,-3,0,-16,12,'cobblestone')
    fill(-22,22,1,7,-16,5)
    fill(-22,22,7,7,-16,6,light)
    for i in range(7):
        fill(-2,2,1,7-i,6+i,6+i,'andesite')
    for side in [-1,1]:
        for x in range(3,24):
            z=15-max(0,(x-12)//3)
            xx=side*x
            h=8 if x<17 else 9
            fill(xx,xx,-3,h,z-2,z)
            fill(xx,xx,h,h,z-2,z+1,light)
            if x%4 in (0,1):fill(xx,xx,h+1,h+2,z,z)
            if x%5==0:
                fill(xx,xx,-3,h-1,z+1,z+1)
                fill(xx,xx,-3,2,z+2,z+2)
            if x%5==2:
                fill(xx,xx,4,5,z,z,unlit)
        xx=side*24
        fill(xx-1,xx+1,-3,9,-15,12)
        for z in range(-15,11,4):
            fill(xx+side,xx+side,10,11,z,z+1)
    fill(-24,24,-3,12,-17,-15)
    for x in range(-23,23,4):
        fill(x,x+1,13,14,-17,-17)
    # Keep and its satellite turrets.
    tower(-24,-14,4,23,10)
    tower(23,-14,4,24)
    palas(-15,0,-12,0,28,10)
    tower(10,-7,6,40,17,11)
    tower(-16,0,4,32,12,6)
    tower(17,2,3,23,10)
    tower(3,1,3,25)
    banner(10,32,0,9)
    # Outer flanking towers and the paired gate drums.
    tower(-24,11,4,14)
    tower(24,11,4,13,9)
    tower(-7,16,3,14,7)
    tower(7,16,3,14)
    fill(-4,4,0,12,12,18)
    fill(-4,4,12,12,12,19,light)
    # Recessed oak doors, shaped voussoirs and a heraldic crest.
    for x in seq(-3,3):
        top = [8,7,6,5][abs(x)]
        fill(x,x,1,top,13,19,'air')
        for y in seq(1,top):
            put(x,y,12,timber if (abs(x)==3 or x==0 or y in (2,5)) else oak)
        fill(x,x,top+1,top+1,18,19,light)
        if abs(x)==3:fill(x,x,1,top,18,19,light)
    for x in (-3,3):
        put(x,5,20,lamp)
        put(x,4,20,timber)
        banner(x,11,20,4)
    for x in (-1,0,1):
        fill(x,x,9+abs(x),11,19,19,shade if x else gold)
    for x in seq(-4,4):
        fill(x,x,13,15,13,19,offwhite if x%2 else timber)
        if x%2:put(x,14,19,lamp if x<0 else unlit)
    for d in range(6):
        w=round((5-d)*.8)
        fill(-5,5,16+d,16+d,16-w,16+w,slate if d else cap)
    # Drooping ivy at the damp foot of the curtain.
    for x,z in [(-16,16),(-17,15),(13,16),(18,14),(-24,16),(24,16)]:
        for j in (-1,0,1):
            for y in seq(0,rnd.randrange(2,6)):
                put(x+j,y,z,'moss_block')
