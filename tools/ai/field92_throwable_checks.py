"""Read-only checks of field92 item proportions, textures, bilingual names and animation handoff.
Requires Python 3, NumPy, Pillow and JDK 17. Outputs are isolated in a temporary directory.
"""
import json
from pathlib import Path
import re
import subprocess
import sys
import tempfile
import numpy as np
from PIL import Image

HERE = Path(__file__).resolve().parent
ROOT = HERE.parents[1]
RES = ROOT / "src/main/resources"
ASSETS = RES / "assets/radaraddon"
JAVA = ROOT / "src/main/java/com/yourname/radaraddon/campaign/soldier"
ANIM = HERE / "infantry_grenades_20261213/animation"
TESTS = HERE / "infantry_grenade_20261213/verification"
sys.dont_write_bytecode = True
sys.path.insert(0, str(ANIM))
import build_animation as anim


def read(path):
    return json.loads(path.read_text(encoding="utf-8"))


def resources():
    atlas = Image.open(ASSETS / "textures/item/infantry_throwables.png")
    assert atlas.size == (128,128)
    atlas.verify()
    Image.open(ASSETS / "textures/entity/infantry_smoke.png").verify()
    faces = 0
    for item in ("mechanized_kit_prop","infantry_flash","infantry_smoke_grenade"):
        for name in ("zh_cn","en_us"):
            assert "item.radaraddon."+item in read(ASSETS / ("lang/"+name+".json"))
        assert read(RES / ("data/radaraddon/recipes/"+item+".json"))["result"]["item"] == "radaraddon:"+item
        model = read(ASSETS / ("models/item/"+item+".json"))
        assert model["textures"]["body"] == "radaraddon:item/infantry_throwables"
        for obj in model["elements"]:
            a,b=obj["from"],obj["to"]
            assert all(0 <= n <= 16 and int(n*2)==n*2 for n in a+b)
            for side,face in obj["faces"].items():
                x,y = (2,1) if side in ("east","west") else (0,2) if side in ("up","down") else (0,1)
                u,v,w,h = [k*8 for k in face["uv"]]
                assert 0 <= u < w <= 128 and 0 <= v < h <= 128
                assert w-u == (b[x]-a[x])*2 and h-v == (b[y]-a[y])*2, (item,side,a,b)
                faces += 1
    print("UV density and resources OK", faces, "faces")


def anchors():
    source = (JAVA / "SoldierGrenadePose.java").read_text(encoding="utf-8")
    release = np.array([float(re.search(r"RELEASE_HAND_"+axis+r"\s*=\s*(-?[\d.]+)",source)[1]) for axis in "XYZ"])
    def shape(obj):
        return [(n["name"],n["p"],n["r"]) for n in anim.flatten(obj["nodes"]).values()]
    for rig in (False, True):
        clip=read(anim.ASSETS / ("soldier_rifle_grenade"+("_rig" if rig else "")+".json"))
        assert clip == anim.build(rig)
        for kit in ("rifle","lmg","sniper","rpg","verba"):
            base=read(anim.ASSETS / ("soldier_"+kit+("_rigs" if rig else "")+"_hold.json"))
            assert list(anim.flatten(base["nodes"])) == list(anim.flatten(clip["nodes"]))
            track={n:p for n,p,r in shape(clip)}
            for n,p,r in shape(base):
                if n in ("left_forearm","left_arm","torso","body"):
                    assert p == track[n], (kit,n)
        previous=None
        maximum=0
        for step in range(257):
            frame=anim.worlds(clip["nodes"], step/160)
            hand=anim.point(frame["left_forearm"],anim.HAND)
            if step == anim.DRAW*8:
                assert np.linalg.norm(hand-anim.point(frame["body"],anim.BELT)) < 1e-6
            if step == anim.RELEASE*8:
                assert np.linalg.norm(hand-release) < 1e-4
            if previous is not None:
                for name,bone in frame.items():
                    rotation=previous[name][:3,:3].T @ bone[:3,:3]
                    angle=8*np.degrees(np.arccos(np.clip((np.trace(rotation)-1)/2,-1,1)))
                    maximum=max(maximum,angle)
            previous=frame
        assert maximum < 35
        print("Rig" if rig else "Legacy", "pickup and release OK", round(maximum,3), "degrees/tick")


def rules():
    with tempfile.TemporaryDirectory(prefix="field92-grenades-") as work:
        names=("SoldierGrenadeBallistics","SoldierGrenadeState","SoldierGrenadeGate","SoldierGrenadePose","SoldierBlend","SoldierPose")
        tests=["GrenadeBallisticsChecks","GrenadeStateChecks"]
        sources=[JAVA/(name+".java") for name in names] + [TESTS/(name+".java") for name in tests] + [ANIM/"AnimationRulesChecks.java"]
        subprocess.run(["javac","--release","17","-encoding","UTF-8","-d",work,*sources],check=True)
        for check in ["com.yourname.radaraddon.campaign.soldier."+name for name in tests]+["grenadechecks.AnimationRulesChecks"]:
            subprocess.run(["java","-cp",work,check],check=True)


if __name__=="__main__":
    resources()
    anchors()
    rules()
