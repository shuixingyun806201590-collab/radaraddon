"""Fit the original 128x64 jumper skin to both infantry skeletons, without duplicating motion clips."""
import json
import sys
from pathlib import Path

models = Path(__file__).resolve().parents[2] / "src/main/resources/assets/radaraddon/sam_models"


def box(x,y,z,w,h,d,u,v,a,b,c,pad=0.0):
    lo,hi=x-pad,x+w+pad
    bot,top=y-pad,y+h+pad
    front,back=z-pad,z+d+pad
    def side(points,normal,x0,y0,du,dv):
        uv=[(x0,y0),(x0+du,y0),(x0+du,y0+dv),(x0,y0+dv)]
        return [k for point,(i,j) in zip(points,uv) for k in (*point,i/128,j/64,*normal)]
    return [
        side([(lo,top,front),(hi,top,front),(hi,bot,front),(lo,bot,front)],(0,0,-1),u+c,v+c,a,b),
        side([(hi,top,back),(lo,top,back),(lo,bot,back),(hi,bot,back)],(0,0,1),u+2*c+a,v+c,a,b),
        side([(lo,top,back),(lo,top,front),(lo,bot,front),(lo,bot,back)],(-1,0,0),u,v+c,c,b),
        side([(hi,top,front),(hi,top,back),(hi,bot,back),(hi,bot,front)],(1,0,0),u+c+a,v+c,c,b),
        side([(lo,top,back),(hi,top,back),(hi,top,front),(lo,top,front)],(0,1,0),u+c,v,a,c),
        side([(lo,bot,front),(hi,bot,front),(hi,bot,back),(lo,bot,back)],(0,-1,0),u+c+a,v,a,c)]


def clothing(n):
    if n=="hat":
        return (box(-.295,1.48,-.31,.59,.715,.605,96,0,8,10,8)
                +box(-.32,1.90,-.32,.64,.063,.64,0,32,10,1,10)
                +box(-.229,2.185,-.229,.458,.062,.458,88,20,7,1,7))
    if n=="body":
        return (box(-.25,.75,-.125,.5,.75,.25,16,16,8,12,4,.004)
                +box(-.25,.78,-.125,.5,.125,.25,88,30,8,2,4,.022))
    for side,x,u,v in [("left",.25,32,48),("right",-.50,40,16)]:
        if n==side+"_arm":
            return box(x,1.125,-.125,.25,.375,.25,u,v,4,6,4,.004)
        if n==side+"_leg":
            return box(0 if side=="left" else -.25,.375,-.125,.25,.375,.25,0,16,4,6,4,.003)
    return []


def layer(node):
    return {**{k:node[k] for k in ("name","cell","p","r")},
            "ready":dict(p=[],r=[],s=[]),"launch":dict(p=[],r=[],s=[]),
            "q":clothing(node["name"]),"children":[layer(c) for c in node["children"]]}


for rig in (False,True):
    src=models/("soldier_rifle_"+("rigs_" if rig else "")+"hold.json")
    nodes=[layer(n) for n in json.loads(src.read_bytes())["nodes"]]
    dst=models/("soldier_para_uniform"+("_rig" if rig else "")+".json")
    if "--check" in sys.argv:
        assert json.loads(dst.read_bytes())["nodes"]==nodes
    else:
        dst.write_text(json.dumps({"nodes":nodes},separators=(",",":"))+"\n",encoding="utf8")
    print(dst.name,"OK")
