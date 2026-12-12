"""Generate the two small uniform layers against the shipped skeletons, no duplicate animations."""
from pathlib import Path
import json
import sys

MODELS = Path(__file__).resolve().parents[2] / "src/main/resources/assets/radaraddon/sam_models"


def face(points,normal):
    return [v for xyz,uv in zip(points,[(0,0),(1,0),(1,1),(0,1)]) for v in (*xyz,*uv,*normal)]


def band(x0,x1,y0,y1,z0,z1):
    # Open top/bottom so no surfaces pass through the limb.
    out=[]
    for z,n in [(z0,-1),(z1,1)]:
        out.append(face([(x0,y1,z),(x1,y1,z),(x1,y0,z),(x0,y0,z)],(0,0,n)))
    for x,n in [(x0,-1),(x1,1)]:
        out.append(face([(x,y1,z0),(x,y1,z1),(x,y0,z1),(x,y0,z0)],(n,0,0)))
    return out


def marks(name):
    if name=="hat":
        return band(-.284,.284,2.035,2.085,-.284,.284)
    if name=="left_arm":
        return band(.246,.504,1.31,1.4,-.129,.129)
    if name=="body":
        # Twin chevrons on the back, matching the band on the left sleeve.
        return [face([(0,y,.397),(x,y+.068,.397),(x,y+.020,.397),(0,y-.048,.397)],(0,0,1))
                for y in [1.205,1.099] for x in [-.147,.147]]
    return []


def layer(node):
    result={k:node[k] for k in ("name","cell","p","r")}
    result.update(ready=dict(p=[],r=[],s=[]),launch=dict(p=[],r=[],s=[]),
                  q=marks(node["name"]),children=[layer(c) for c in node["children"]])
    return result


def bones(tree):
    for node in tree:
        yield node["name"],node["p"],node["r"]
        yield from bones(node["children"])


def read(name):
    return json.loads((MODELS/name).read_bytes())["nodes"]


for rig in [False,True]:
    prefix="soldier_rifle_" + ("rigs_" if rig else "")
    nodes=[layer(n) for n in read(prefix+"hold.json")]
    files=[prefix+"hold.json"] if rig else [prefix+x+".json" for x in ("hold","aim","reload","walk")]
    for filename in files:
        assert list(bones(nodes))==list(bones(read(filename))),filename
    target=MODELS/("soldier_grenadier_uniform"+("_rig" if rig else "")+".json")
    if "--check" in sys.argv:
        assert read(target.name)==nodes
    else:
        target.write_text(json.dumps({"nodes":nodes},separators=(",",":"))+"\n",encoding="utf8")
    print(target.name,len(list(bones(nodes))),"bones")
