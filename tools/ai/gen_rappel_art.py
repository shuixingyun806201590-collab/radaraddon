"""RP-1 rappel anchor art (user 11-10 "做一个直升机的绳降"): the block hung under a beam / a helicopter's belly that the
rope drops from. Olive-drab steel (military kit, not the crane's yellow): a mount plate on top, a winch housing, a rope
guide down to the bottom face where the rope leaves (RappelAnchorRenderer draws the rope from its centre). Stowed, the
rope's coil shows on both sides of the housing (the crane_cable texture); deployed, the drum is bare.
Every face's UV written out, no two elements share a face plane (test_model_zfight), hidden faces left out.
Run: python tools/ai/gen_rappel_art.py
"""
from pathlib import Path
import json

from PIL import Image

ROOT = Path(__file__).resolve().parents[2]
RES = ROOT / "src/main/resources/assets/radaraddon"
TEX = RES / "textures/block"
MOD = RES / "models"


def hx(s):
    return tuple(int(s[i:i + 2], 16) for i in (1, 3, 5)) + (255,)


OUT, O0, O1, O2, O3, RIV = map(hx, ("#22261b", "#363b29", "#454b34", "#535a3e", "#69714f", "#2b2f22"))


def anchor_tex():
    """Olive-drab painted steel: flat paint, light top / left lip, shadowed bottom / right, rivets in the corners and a
    darker band at mid height (the housing's seam)."""
    im = Image.new("RGBA", (16, 16), O2)
    px = im.load()
    for i in range(16):
        px[i, 0] = px[i, 15] = px[0, i] = px[15, i] = OUT
    for i in range(1, 15):
        px[i, 1] = px[1, i] = O3
        px[i, 14] = px[14, i] = O1
    for x in range(2, 14):
        px[x, 7] = O1
        px[x, 8] = O0
    for (x, y) in ((3, 3), (12, 3), (3, 12), (12, 12)):
        px[x, y] = RIV
    return im


def face(uv, tex="#body"):
    return {"uv": uv, "texture": tex}


def model(stowed):
    els = [
        # mount plate (bolted under the beam)
        {"from": [1, 13, 1], "to": [15, 16, 15], "faces": {
            "up": face([1, 1, 15, 15]), "down": face([1, 1, 15, 15]),
            "north": face([1, 0, 15, 3]), "south": face([1, 0, 15, 3]),
            "east": face([1, 0, 15, 3]), "west": face([1, 0, 15, 3])}},
        # winch housing (its top is under the plate: no up face)
        {"from": [3, 6, 4], "to": [13, 13, 12], "faces": {
            "down": face([3, 4, 13, 12]),
            "north": face([3, 3, 13, 10]), "south": face([3, 3, 13, 10]),
            "east": face([4, 3, 12, 10]), "west": face([4, 3, 12, 10])}},
        # rope guide down to the bottom face (its top is under the housing)
        {"from": [6, 0, 6], "to": [10, 6, 10], "faces": {
            "down": face([6, 6, 10, 10]),
            "north": face([6, 10, 10, 16]), "south": face([6, 10, 10, 16]),
            "east": face([6, 10, 10, 16]), "west": face([6, 10, 10, 16])}},
    ]
    if stowed:
        # the coiled rope, seen on the housing's two sides (its other faces are inside the housing)
        els.append({"from": [2.5, 7, 5], "to": [13.5, 12, 11], "faces": {
            "east": face([5, 4, 11, 9], "#rope"), "west": face([5, 4, 11, 9], "#rope")}})
    return {"parent": "block/block",
            "textures": {"particle": "radaraddon:block/rappel_anchor", "body": "radaraddon:block/rappel_anchor",
                         "rope": "radaraddon:block/crane_cable"},
            "elements": els}


def blockstate():
    return {"variants": {"deployed=false": {"model": "radaraddon:block/rappel_anchor_stowed"},
                         "deployed=true": {"model": "radaraddon:block/rappel_anchor"}}}


def main():
    anchor_tex().save(TEX / "rappel_anchor.png")
    for name, stowed in (("rappel_anchor", False), ("rappel_anchor_stowed", True)):
        (MOD / "block" / f"{name}.json").write_text(json.dumps(model(stowed), indent=2) + "\n", encoding="utf-8")
    (MOD / "item" / "rappel_anchor.json").write_text(
        json.dumps({"parent": "radaraddon:block/rappel_anchor_stowed"}, indent=2) + "\n", encoding="utf-8")
    (RES / "blockstates" / "rappel_anchor.json").write_text(json.dumps(blockstate(), indent=2) + "\n", encoding="utf-8")
    print("rappel art written")


if __name__ == "__main__":
    main()
