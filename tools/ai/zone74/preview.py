"""Package the in-game meshes and the Java pose stream for local inspection."""
import base64
import json
import sys
from pathlib import Path

base = Path(__file__).resolve().parents[3]
assets = base / "src/main/resources/assets/radaraddon"
vendor = base / "art/boarding_ladder/preview/vendor/three.module.js"
template = Path(__file__).with_suffix(".html").read_text(encoding="utf8")
def mesh(name):
    return json.loads((assets / f"sam_models/{name}.json").read_text())["nodes"][0]
def texture(name,folder="sam"):
    return "data:image/png;base64," + base64.b64encode((assets / f"textures/{folder}/{name}.png").read_bytes()).decode()
def unpack(n, ref):
    assert n["name"] == ref["name"]
    face = n["name"] in ("head", "nose")
    return dict(name=n["name"], p=ref["p"], face=face, q=(ref if face else n)["q"],
                children=[unpack(a,b) for a,b in zip(n["children"],ref["children"],strict=True) if a["name"]!="weapon"])
data = unpack(mesh("dress_moss"),mesh("soldier_rifle_rigs_hold"))
def snapshot(n):
    tr=n["launch"]
    def sample(key):
        return min(tr[key],key=lambda r: abs(r[0]-1.65))[1:] if tr[key] else [0,0,0]
    return {n["name"]:[n["p"],sample("p"),[a+b for a,b in zip(n["r"],sample("r"))]],
            **{k:v for m in n["children"] for k,v in snapshot(m).items()}}
aim = snapshot(mesh("soldier_rifle_rigs_aim"))
def weapon(n):
    if n["name"]=="weapon":
        return n
    return next((r for m in n["children"] if (r:=weapon(m))),None)
def reference(kind):
    key = f"soldier_{kind}_rigs_hold"
    w = weapon(mesh(key))
    faces = w["q"]+[q for m in w["children"] for q in m["q"]]
    return [texture(key),faces]
parts = []
for suffix in ["gun","box","stand"]:
    source = assets / f"models/block/heavymachinegunstandhigh_{suffix}.json"
    model = json.loads(source.read_text())
    for e in model["elements"]:
        assert not e["rotation"].get("rescale")
        for face in e["faces"].values():
            assert model["textures"][face["texture"][1:]]=="radaraddon:block/zhong_ji_qiang_zhi_jia_"
            assert all(0<=u<=16 for u in face["uv"])
    parts.append(model["elements"])
assert list(map(len,parts))==[21,14,2]
kit = [texture("zhong_ji_qiang_zhi_jia_","block"),parts]
def collect(n):
    return n["q"]+[q for m in n["children"] for q in collect(m)]
def field(k):
    return [texture("field_"+k),collect(mesh("field_"+k))]
refs = [field(k) for k in ("s12","1897","fal")]
refs[0][1].extend(field("s12_mag")[1])
refs[1][1].extend(field("1897_slide")[1])
refs[2][1].extend(field("fal_mag")[1])
tow = [field("tow_"+k) for k in ("mount","leg","foot","tube")]
html = template.replace("AIM_JSON",json.dumps(aim)).replace("TOW_JSON",json.dumps(tow)).replace("BREAD_JSON",json.dumps(kit)).replace("REFS_JSON",json.dumps(refs)).replace("/*THREE*/",vendor.read_text(encoding="utf8")).replace(
    "ARMATURE_JSON",json.dumps(data,separators=(",",":"))).replace(
    "SKIN_JSON",json.dumps([texture("dress_moss_blue"),texture("soldier_rifle_rigs_hold")])).replace(
    "POSES_JSON",Path(sys.argv[1]).read_text())
Path(sys.argv[2]).write_text(html,encoding="utf8")
