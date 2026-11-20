#!/usr/bin/env python3
"""Split bread heavy-machine-gun models into gun and ammo-box groups, and copy their assets.

  python tools/ai/bread_hmg_models.py [--check]
"""
import csv
import hashlib
import json
import zipfile
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
JAR = Path(r"C:\Users\3k9s\AppData\Local\Temp\mianbao\mianbao-2.7.0.jar")
RES = ROOT / "src/main/resources"
OLD, NEW = "mianbaos_modernwarfare", "radaraddon"
GUNS = {
    "heavymachinegun": "zhong_ji_qiang_",
    "heavymachinegun_2": "zhong_ji_qiang_er_xing_",
    "heavymachinegun_3": "zhong_ji_qiang_san_xing_",
}
STANDS = [
    "heavymachinegunstandhigh", "heavymachinegunstandlow",
    "heavymachinegun_2standhigh", "heavymachinegun_2standlow",
    "heavymachinegun_3standhigh", "heavymachinegun_3standlow",
]


def rewrite(text):
    return text.replace(OLD + ":", NEW + ":")


def write(path, data):
    path.parent.mkdir(parents=True, exist_ok=True)
    if isinstance(data, str):
        data = data.encode("utf-8")
    path.write_bytes(data)


def split(z, custom_name, out_gun, out_box, textures=None):
    raw = z.read("assets/mianbaos_modernwarfare/models/custom/" + custom_name + ".json")
    doc = json.loads(raw)
    groups = {g["name"]: g["children"] for g in doc["groups"]}
    gun_i, box_i = set(groups["机枪"]), set(groups["弹药箱"])
    assert gun_i.isdisjoint(box_i)
    assert gun_i | box_i == set(range(len(doc["elements"])))

    def part(indexes):
        d = {k: doc[k] for k in doc if k != "groups"}
        d["elements"] = [doc["elements"][i] for i in sorted(indexes)]
        # The custom/*.json part files carry no texture map (the block model supplies it as a child);
        # the split parts are loaded on their own, so copy the block model's map (else every #0 face is missing).
        if textures: d["textures"] = dict(textures)
        text = rewrite(json.dumps(d, ensure_ascii=False, indent=2))
        return text

    write(out_gun, part(gun_i))
    write(out_box, part(box_i))
    els = doc["elements"]
    xs, ys, zs = [], [], []
    for i in gun_i:
        for p in (els[i]["from"], els[i]["to"]):
            xs.append(p[0]); ys.append(p[1]); zs.append(p[2])
    pivot = ((min(xs) + max(xs)) / 2, (min(ys) + max(ys)) / 2, 8.0)
    return len(gun_i), len(box_i), len(doc["elements"]), pivot


def copy_tree(z, prefixes):
    copied = []
    for info in z.infolist():
        n = info.filename
        if not any(n.startswith(p) or n == p for p in prefixes):
            continue
        if n.endswith("/"):
            continue
        data = z.read(n)
        if n.endswith((".json", ".mcmeta", ".lang")) or n.endswith("sounds.json"):
            data = rewrite(data.decode("utf-8")).encode("utf-8")
        dest = RES / n.replace("assets/" + OLD + "/", "assets/" + NEW + "/").replace(
            "data/" + OLD + "/", "data/" + NEW + "/")
        write(dest, data)
        copied.append(dest.relative_to(ROOT).as_posix())
    return copied


def main():
    import sys
    z = zipfile.ZipFile(JAR)
    if "--check" in sys.argv:
        ok = True
        for gun, custom in GUNS.items():
            doc = json.loads(z.read("assets/mianbaos_modernwarfare/models/custom/" + custom + ".json"))
            groups = {g["name"]: set(g["children"]) for g in doc["groups"]}
            gun_e = json.loads((RES / f"assets/radaraddon/models/block/{gun}_gun.json").read_text(encoding="utf-8"))
            box_e = json.loads((RES / f"assets/radaraddon/models/block/{gun}_box.json").read_text(encoding="utf-8"))
            if len(gun_e["elements"]) + len(box_e["elements"]) != len(doc["elements"]):
                ok = False
                print("mismatch", gun)
            if groups["机枪"].isdisjoint(groups["弹药箱"]) is False:
                ok = False
        for g in GUNS:
            for part in ("_gun", "_box"):
                pj = json.loads((RES / f"assets/radaraddon/models/block/{g}{part}.json").read_text(encoding="utf-8"))
                if not pj.get("textures"):
                    ok = False
                    print("no texture map", g + part)
        print("check", "ok" if ok else "FAIL")
        return
    rows = []
    for gun, custom in GUNS.items():
        gun_n, box_n, total, pivot = split(
            z,
            custom,
            RES / f"assets/radaraddon/models/block/{gun}_gun.json",
            RES / f"assets/radaraddon/models/block/{gun}_box.json",
            json.loads((RES / f"assets/radaraddon/models/block/{gun}.json").read_text(encoding="utf-8")).get("textures"),
        )
        print(f"{gun} gun {gun_n} box {box_n} total {total} pivot {pivot}")
        assert gun_n + box_n == total
        rows.append((gun, gun_n, box_n, total, pivot))
    prefixes = []
    for gun in list(GUNS) + STANDS + ["lightblock"]:
        prefixes += [
            f"assets/{OLD}/blockstates/{gun}.json",
            f"assets/{OLD}/models/block/{gun}.json",
            f"assets/{OLD}/models/item/{gun}.json",
            f"data/{OLD}/loot_tables/blocks/{gun}.json",
        ]
    prefixes += [
        f"assets/{OLD}/models/custom/zhong_ji_qiang",
        f"assets/{OLD}/models/item/machinegun_normal_ammunition",
        f"assets/{OLD}/textures/",
        f"assets/{OLD}/sounds/zhong_ji_qiang_kai_huo",
        f"assets/{OLD}/particles/heavymachinegunfireparticle",
        f"assets/{OLD}/textures/particle/heavymachinegunfireparticle",
        f"assets/{OLD}/textures/screens/heavymachinegungui.png",
    ]
    # copy only matching files; textures/ is too broad so filter in copy
    copied = []
    wanted_prefix = (
        "assets/mianbaos_modernwarfare/models/custom/zhong_ji_qiang",
        "assets/mianbaos_modernwarfare/sounds/zhong_ji_qiang_kai_huo",
        "assets/mianbaos_modernwarfare/particles/heavymachinegunfireparticle",
        "assets/mianbaos_modernwarfare/textures/particle/heavymachinegunfireparticle",
        "assets/mianbaos_modernwarfare/textures/screens/heavymachinegungui.png",
        "assets/mianbaos_modernwarfare/textures/item/machinegun_normal",
        "assets/mianbaos_modernwarfare/textures/entities/zi_dan_shi_ti_",
        "assets/mianbaos_modernwarfare/models/item/machinegun_normal",
    )
    ids = list(GUNS) + STANDS + ["lightblock"]
    for info in z.infolist():
        n = info.filename
        take = False
        for i in ids:
            if n in (
                f"assets/{OLD}/blockstates/{i}.json",
                f"assets/{OLD}/models/block/{i}.json",
                f"assets/{OLD}/models/item/{i}.json",
                f"data/{OLD}/loot_tables/blocks/{i}.json",
            ):
                take = True
        if n.startswith(wanted_prefix):
            take = True
        if not take or n.endswith("/"):
            continue
        data = z.read(n)
        if n.endswith((".json", ".mcmeta")):
            data = rewrite(data.decode("utf-8")).encode("utf-8")
        dest = RES / n.replace(f"assets/{OLD}/", f"assets/{NEW}/").replace(f"data/{OLD}/", f"data/{NEW}/")
        write(dest, data)
        copied.append(dest.relative_to(ROOT).as_posix())
    empty = {
        "textures": {"particle": "radaraddon:block/heavymachinegun"},
    }
    # particle texture may not exist under block/; use the item texture parent later. Keep a known particle.
    empty = {"textures": {"particle": "minecraft:block/iron_block"}}
    write(RES / "assets/radaraddon/models/block/heavymachinegun_empty.json", json.dumps(empty, indent=2))
    for gun in GUNS:
        states = {
            "variants": {
                f"facing={d}": {"model": "radaraddon:block/heavymachinegun_empty", "y": y}
                for d, y in (("north", 0), ("east", 90), ("south", 180), ("west", 270))
            }
        }
        # drop y on north
        states["variants"]["facing=north"] = {"model": "radaraddon:block/heavymachinegun_empty"}
        write(RES / f"assets/radaraddon/blockstates/{gun}.json", json.dumps(states, indent=2))
    tag = {
        "replace": False,
        "values": [
            "radaraddon:machinegun_normal_ammunition",
            "radaraddon:machinegun_normal_ammunitioncreate",
        ],
    }
    write(RES / "data/radaraddon/tags/items/machinegun_ammo.json", json.dumps(tag, indent=2))
    live = json.loads((RES / "data/radaraddon/tags/blocks/turret_live.json").read_text(encoding="utf-8"))
    for gun in GUNS:
        v = "radaraddon:" + gun
        if v not in live["values"]:
            live["values"].append(v)
    write(RES / "data/radaraddon/tags/blocks/turret_live.json", json.dumps(live, indent=2) + "\n")
    sound_path = RES / "assets/radaraddon/sounds.json"
    sound_text = sound_path.read_text(encoding="utf-8")
    extra = []
    if '"heavy_machine_gun_fire_close"' not in sound_text:
        extra.append('  "heavy_machine_gun_fire_close": {"sounds": [{"name": "radaraddon:zhong_ji_qiang_kai_huo_jin_chu_", "stream": false}]}')
    if '"heavy_machine_gun_fire_far"' not in sound_text:
        extra.append('  "heavy_machine_gun_fire_far": {"sounds": [{"name": "radaraddon:zhong_ji_qiang_kai_huo_yuan_chu_", "stream": false, "attenuation_distance": 32}]}')
    if extra:
        trimmed = sound_text.rstrip()
        end = trimmed.rfind("}")
        head = trimmed[:end].rstrip()
        if not head.endswith(","):
            head += ","
        sound_path.write_text(head + "\n" + ",\n".join(extra) + "\n}\n", encoding="utf-8")
    man = ROOT / "docs/ai/evidence/bread-full/assets-manifest.csv"
    man.parent.mkdir(parents=True, exist_ok=True)
    with man.open("a", encoding="utf-8", newline="") as f:
        w = csv.writer(f)
        for row in rows:
            w.writerow(["hmg-split", row[0], row[1], row[2], row[3], row[4]])
    print("copied", len(copied))


if __name__ == "__main__":
    main()
