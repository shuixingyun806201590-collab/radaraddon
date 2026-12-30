"""Validate cannon sheets, legacy steel palettes and two fixed item poses.

Run with --write to refresh the assets. No mesh or UV regeneration.
"""
import argparse
from bisect import bisect_right
import itertools
import json
from math import ceil, floor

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


def attachment(name, steps, write):
    # Keep the original transparent layout, painted markings and optics. Each older
    # component used a different value range for the four steel shades.
    models = art.ROOT / "models"
    block = json.loads((models / f"block/{name}.json").read_bytes())
    path = art.ROOT / "textures" / (block["textures"]["0"].split(":")[1] + ".png")
    image = Image.open(path).convert("RGBA")
    before = image.copy()
    shades = [ImageColor.getrgb(c) + (255,) for c in art.COLORS[:4]]
    pixels = before.get_flattened_data() if hasattr(before, "get_flattened_data") else before.getdata()
    image.putdata([shades[bisect_right(steps,g)]
                   if a == 255 and r <= g <= b <= r+8 and (r,g,b,a) not in shades
                   else (r,g,b,a) for r,g,b,a in pixels])
    if name == "heavycannonweaponstation":
        model = json.loads((models / (block["parent"].split(":")[1]+".json")).read_bytes())
        # Slots 34 onward are the pod, sensor assembly and end plates.
        for e in model["elements"][34:]:
            for face in e["faces"].values():
                x,y,u,v = [a*image.width/16 for a in face["uv"]]
                region = (floor(min(x,u)),floor(min(y,v)),ceil(max(x,u)),ceil(max(y,v)))
                image.paste(before.crop(region), region)
    assert image.getchannel("A").tobytes() == before.getchannel("A").tobytes()
    if write and image.tobytes() != before.tobytes():
        image.save(path)
    else:
        assert image.tobytes() == before.tobytes(), name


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
    # Apply local scale before the display rotation. Keep a readable section on the
    # loose barrel, whose unscaled side view is barely two texels thick.
    corners = np.concatenate(parts)-8
    local = np.ones(3)
    if name.endswith("barrel"):
        local[:2] = 1.7
    projected = (corners*local) @ view.T
    lo, hi = projected.min(axis=0), projected.max(axis=0)
    # Frame rendering already halves the item. Leave a border around the 20 px inset.
    scale = (local*18/max((hi-lo)[:2])).round(5)
    projected = (corners*scale) @ view.T
    lo, hi = projected.min(axis=0), projected.max(axis=0)
    offset = -(lo+hi)/2
    # FIXED faces the viewer along -Z. Put the back edge in front of the backing.
    offset[2] = -.5-hi[2]
    pose = dict(rotation=[tilt,yaw,0], scale=scale.tolist(), translation=offset.round(5).tolist())
    if write:
        item.setdefault("display", {})["fixed"] = pose
        path.write_text(json.dumps(item, indent=2)+"\n", encoding="utf8")
    assert json.loads(path.read_text())["display"]["fixed"] == pose
    bounds = np.array([lo,hi]) + pose["translation"]
    span = bounds[1]-bounds[0]
    assert np.abs(bounds.mean(axis=0)[:2]).max() < .001 and bounds[1,2] < 0
    assert abs(max(span[:2])-18) < .001
    print(f"{name}: fixed={span[0]:.2f}x{span[1]:.2f} px centered=true maxZ={bounds[1,2]:.2f}")


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--write", action="store_true")
    write = parser.parse_args().write
    paint(write)
    attachment("cannonturret", (25,37,53), write)
    attachment("heavycannonweaponstation", (43,66,88), write)
    attachment("heavycannonweaponstationbarrel", (30,49,66), write)
    fixed("heavycannonweaponstation", 10, -60, write)
    fixed("heavycannonweaponstationbarrel", 12, -90, write)
