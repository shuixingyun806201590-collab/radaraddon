"""Regenerate the four compact, local-coordinate wonder templates with Python 3."""
import gzip
from math import hypot, sin, cos
from pathlib import Path
from random import Random
from struct import pack
import sys

sys.dont_write_bytecode = True
import abbey
import castle
import hamlet

OUTPUT = Path(__file__).resolve().parents[4] / "src/main/resources/data/radaraddon/wonders58"
BEAM = "dark_oak_log"
OAK = "spruce_planks"
BRICK = "stone_bricks"
LAMP = "ochre_froglight"


def put(x, y, z, name):
    if name == 'air':
        blocks.pop((x,y,z),None)
    else:
        blocks[x,y,z] = name


def box(x0,x1,y0,y1,z0,z1,name='air'):
    for x in range(x0,x1+1):
        for z in range(z0,z1+1):
            for y in range(y0,y1+1):
                put(x,y,z,name)


def local(px,pz):
    return lambda x,y,z,m: put(x+px,y,z+pz,m)


def village():
    hamlet.church(local(-10,-22))
    for seed,(x,z,kind) in enumerate([
        (-35,-21,1), (15,-21,0), (35,-21,2),
        (-37,1,0), (-11,2,2), (13,1,1), (34,0,0),
        (-32,20,2), (-3,24,3)
    ], 11):
        hamlet.house(local(x,z),seed,kind)


    lanes()

def great_hall():
    # Open the portcullis, keep the door leaves in their jambs. The seven
    # existing risers start at the threshold and lead into the raised court.
    box(-1,1,2,6,12,12)
    box(-1,1,1,1,12,12,"andesite")
    box(-13,-2,8,19,-10,-2)
    box(-10,-8,8,12,-2,2)
    box(-10,-8,7,7,-10,3,"red_terracotta")
    for x in (-13,-2):
        box(x,x,8,10,-9,-3,"bookshelf")
        for z in (-9,-5):
            box(x,x,8,18,z,z,BEAM)
            put(x,12,z,LAMP)
    for z in (-9,-5,-2):
        box(-13,-2,19,19,z,z,BEAM)
        for x in (-11,-5):
            box(x,x,16,18,z,z,"spruce_wood")
            put(x,15,z,LAMP)
    box(-7,-6,8,8,-8,-3,OAK)
    box(-12,-11,8,8,-8,-3,OAK)
    for z in (-8,-6,-4):
        put(-4,8,z,"dark_oak_planks")
        put(-5,8,z,"crafting_table")
    box(-10,-8,8,9,-10,-10,"red_wool")
    box(-10,-8,10,10,-10,-10,"yellow_terracotta")
    # The east keep contains one complete flight wrapped around a central pier.
    # Adjacent risers rest against the wall, with an open well in the middle.
    box(7,13,8,37,-10,-4)
    box(9,11,8,11,-3,0)
    box(7,13,31,31,-10,-4,OAK)
    box(9,11,8,30,-8,-6,BRICK)
    for z in [-9,-5]:
        for y in range(10,36,5):
            put(6,y,z,LAMP)
            put(14,y,z,LAMP)
    walk = ([(x,-4) for x in range(11,14)]
            + [(13,z) for z in range(-5,-11,-1)]
            + [(x,-10) for x in range(12,6,-1)]
            + [(7,z) for z in range(-9,-3)]
            + [(x,-4) for x in range(8,11)])
    for y,(x,z) in enumerate(walk,8):
        put(x,y,z,OAK)
        if y<31:
            box(x,x,y+1,y+3,z,z)
    for x in (7,13):
        box(x,x,32,33,-9,-5,"bookshelf")
        put(x,34,-7,LAMP)
    box(10,10,32,32,-7,-7,"cartography_table")


def chapel():
    # The porch has a one-block rise above the nave floor.
    box(9,11,2,6,10,10)
    box(9,11,3,6,11,12)
    box(9,11,1,1,-11,10,"red_terracotta")
    box(6,14,2,2,-16,-12,"polished_diorite")
    box(8,12,3,3,-15,-14,"polished_andesite")
    box(10,10,4,10,-16,-16,"cut_copper")
    box(8,12,8,8,-16,-16,"cut_copper")
    for x in (6,14):
        box(x,x,3,5,-15,-15,BRICK)
        put(x,6,-15,LAMP)
    for z in range(-9,9,3):
        for x in (5,12):
            box(x,x+3,2,2,z,z,OAK)
            put(x,3,z,BEAM)
            put(x+3,3,z,BEAM)
    for z in (-12,-6,0,6):
        for sign in (-1,1):
            for i in range(7):
                x=10+sign*(7-i)
                box(x,x,2 if i==0 else 12+i,13+i,z,z,"polished_andesite")
            put(10+sign*7,6,z,LAMP)
        box(9,11,18,19,z,z,"polished_andesite")
        box(10,10,13,17,z,z,BEAM)
        box(8,12,13,13,z,z,BEAM)
        for x in (8,10,12):
            put(x,12,z,LAMP)
    # Walk through the side door via the cloister to the library.
    box(2,3,2,5,1,2)
    box(-19,-7,2,8,-13,-8)
    box(-14,-13,2,4,-7,-7)
    for x in (-17,-11):
        box(x,x+1,2,6,-13,-13,"bookshelf")
        box(x,x,2,2,-10,-9,OAK)
        put(x,7,-13,LAMP)
    box(-21,-20,2,5,1,2)
    for z in (-9,-4,6):
        box(-29,-29,2,6,z,z+2,"bookshelf")
        put(-29,7,z+1,LAMP)


def ruin():
    castle.build(put)
    great_hall()
    random=Random(9811)
    # Two ruined towers, a breached wall and an open-roof hall. Chipped
    # masonry retreats to stone foundations; rubble stays below the steps.
    for (x,y,z),name in list(blocks.items()):
        wall=5.7+2.1*sin(x*.54+z*.41)+1.7*cos(z*.32)
        tower=32-1.6*hypot(x-10,z+7)
        breach=(hypot(x+17,z-13)<6 or hypot(x+5,z+12)<5)
        height=1 if breach else max(wall,tower,20-1.2*hypot(x+16,z),14-1.7*hypot(x-23,z-13))
        if y>height+random.uniform(-1.6,1.6):
            del blocks[x,y,z]
        elif name in (LAMP,"bookshelf","cartography_table","crafting_table","black_concrete"):
            put(x,y,z,'cracked_stone_bricks')
        elif 0<=y and random.random()<.24:
            put(x,y,z,'mossy_stone_bricks')
    for x in range(-29,30):
        for z in range(-19,20):
            if abs(x)<4 and z>=3: continue
            y=next((h for h in range(34,0,-1) if (x,h,z) in blocks),0)
            if random.random()<.13:
                put(x,y+1,z,random.choice(("moss_block","mossy_cobblestone","tuff","coarse_dirt")))
            if random.random()<.055 and y>5:
                for j in range(1,random.randint(2,6)):
                    if (x,y-j,z+1) in blocks: break
                    put(x,y-j,z+1,"oak_leaves[persistent=true]")
    # Discard dislodged fragments. All surviving masonry has a face path to grade.
    stack=[p for p in blocks if p[1]<=0]
    seen=set(stack)
    while stack:
        x,y,z=stack.pop()
        for p in [(x+1,y,z),(x-1,y,z),(x,y+1,z),(x,y-1,z),(x,y,z+1),(x,y,z-1)]:
            if p in blocks and p not in seen:
                stack.append(p)
                seen.add(p)
    for p in set(blocks)-seen:
        del blocks[p]


def lanes():
    random=Random(731)
    for x in range(-43,41):
        for z in range(-30,29):
            across=min(abs(z+8),abs(z-13))
            along=min(abs(x-25),abs(x+23),abs(x+1))
            if (x,0,z) in blocks or min(across,along)>1:continue
            if z>15 and abs(x)<9:continue
            put(x,0,z,random.choice(("coarse_dirt","rooted_dirt","andesite","coarse_dirt")))
    for x,z in ((-24,-10),(4,-8),(21,13),(-36,14),(32,-8)):
        box(x,x,0,3,z,z,BEAM)
        put(x,4,z,LAMP)
        put(x,5,z,"deepslate_tiles")




def encode(kind):
    rx,rz={1:(32,23),2:(32,19),3:(47,32),4:(32,23)}[kind]
    palette=sorted(set(blocks.values()))
    height=max(y for x,y,z in blocks)
    assert 0<height<128 and 0<len(palette)<256
    result=bytearray(pack('>4H',rx,rz,height,len(palette)))
    ids={m:i+1 for i,m in enumerate(palette)}
    for m in palette:
        result.extend(pack('>H',len(m))+m.encode('ascii'))
    volume=bytearray((1+rx*2)*(1+rz*2)*(height+4))
    for (x,y,z),m in blocks.items():
        assert abs(x)<=rx and abs(z)<=rz and -3<=y<=height, (kind,x,y,z)
        volume[((z+rz)*(rx*2+1)+x+rx)*(height+4)+y+3]=ids[m]
    result.extend(volume)
    print(kind,rx,rz,height,len(palette),len(blocks))
    path=OUTPUT/f'{kind}.bin.gz'
    path.write_bytes(gzip.compress(result,mtime=0))


if __name__ == "__main__":
    OUTPUT.mkdir(parents=True,exist_ok=True)
    for kind in (1,2,3,4):
        blocks={}
        if kind==1:
            castle.build(put)
            great_hall()
        if kind==2:
            abbey.build(put)
            chapel()
        if kind==3: village()
        if kind==4: ruin()
        encode(kind)
