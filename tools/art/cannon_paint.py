"""Validate the three shared cannon sheets and the two fixed item poses.

Run with --write to update just those five assets. No mesh or UV regeneration.
"""
import argparse
import itertools
import json

import numpy as np
from PIL import Image, ImageColor

if __package__:
    from . import aircraft_cannon as art, belly_turret, cannon_pixels
else:
    import aircraft_cannon as art, belly_turret, cannon_pixels


def paint(write):
    colors = {ImageColor.getrgb(c) for c in (*art.COLORS, cannon_pixels.BRASS_EDGE,
                                             cannon_pixels.GUIDE_SEAM)}
    for name, image in ((art.GUN, cannon_pixels.steel(False, art.atlas()[0])),
                        (art.SINGLE, cannon_pixels.steel(True, art.heavy_atlas()[0])),
                        (belly_turret.NAME, belly_turret.sheet()[0])):
        path = art.ROOT / "textures/block" / (name + ".png")
        if write:
            image.save(path)
        with Image.open(path) as actual:
            assert actual.size == (256,256) and actual.tobytes() == image.tobytes(), path
            assert {rgb for _,rgb in actual.getcolors()} == colors, name
            for i in range(6):
                y = 128 + 21*i
                assert actual.crop((0,y,126,y+21)).getcolors() == [(126*21, ImageColor.getrgb(art.COLORS[i]))]
            assert actual.crop((134,4,148,20)).getcolors() == [(14*16, (107,114,123))]
        assert json.loads(path.with_suffix(".png.mcmeta").read_text())["texture"]["blur"] is False
        print(f"{name}: flat islands=6 variation=0% barrel=6B727B nearest=true")


def rotation(axis, angle):
    # Right-handed rotation of column vectors, as used by model display transforms.
    i, j = (axis+1)%3, (axis+2)%3
    c, s = np.cos(np.deg2rad(angle)), np.sin(np.deg2rad(angle))
    m = np.eye(3)
    m[i,i], m[i,j], m[j,i], m[j,j] = c, -s, s, c
    return m


def fixed(name, tilt, yaw, write):
    folder = art.ROOT / "models"
    path = folder / "item" / (name + ".json")
    item = model = json.loads(path.read_text())
    while "elements" not in model:
        model = json.loads((folder / (model["parent"].split(":")[1]+".json")).read_text(encoding="utf8"))
    parts = []
    for e in model["elements"]:
        corners = np.array(list(itertools.product(*zip(e["from"], e["to"]))))
        if r := e.get("rotation"):
            assert not r.get("rescale")
            m = rotation("xyz".index(r["axis"]), r["angle"])
            corners = (corners - r["origin"]) @ m.T + r["origin"]
        parts.append(corners)
    view = rotation(0,tilt) @ rotation(1,yaw)
    projected = (np.concatenate(parts)-8) @ view.T
    lo, hi = projected.min(axis=0), projected.max(axis=0)
    # Frame rendering already halves the item. Leave a border around the 20 px inset.
    scale = round(18 / max((hi-lo)[:2]), 5)
    offset = -(lo+hi)*scale/2
    offset[2] = .25-lo[2]*scale
    pose = dict(rotation=[tilt,yaw,0], scale=[scale]*3, translation=offset.round(5).tolist())
    if write:
        item.setdefault("display", {})["fixed"] = pose
        path.write_text(json.dumps(item, indent=2)+"\n", encoding="utf8")
    assert json.loads(path.read_text())["display"]["fixed"] == pose
    bounds = np.array([lo,hi])*pose["scale"] + pose["translation"]
    span = bounds[1]-bounds[0]
    assert np.abs(bounds.mean(axis=0)[:2]).max() < .001 and bounds[0,2] > 0
    assert abs(max(span[:2])-18) < .001
    print(f"{name}: fixed={span[0]:.2f}x{span[1]:.2f} px centered=true minZ={bounds[0,2]:.2f}")


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--write", action="store_true")
    write = parser.parse_args().write
    paint(write)
    fixed("heavycannonweaponstation", 10, -60, write)
    fixed("heavycannonweaponstationbarrel", 12, -90, write)
