#!/usr/bin/env python3
"""BREAD-B1 acceptance 2: independent check of the generated table against the decompiled sources.

  python -I tools/ai/bread_port/check_b1.py <decompiled src dir> <extracted jar dir> [--expected OUT.tsv]

Written separately from gen_static_blocks.py on purpose: plain regexes over the decompiled text, its own small SRG
table (taken from the Forge 47.2.0 tsrg by hand, listed below), no code shared with the generator.
Per block it extracts ALL property calls with arguments, the return values of the whitelisted overrides, the shape
boxes per state, whether/how it faces, plus the jar's blockstate variant keys and the jar's block-item form, and
compares them with (a) bread/init/BreadStaticBlocks.java and (b) the repo resources (blockstate variant keys, loot
table, lang). Prints every difference and the total; exit 1 if any.
--expected writes the per-state expectations (collision boxes, light block, skylight) for the in-game test.
"""
import csv
import json
import re
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parents[3]
GEN = ROOT / "src/main/java/com/yourname/radaraddon/bread/init/BreadStaticBlocks.java"
RES = ROOT / "src/main/resources"
IDS = ROOT / "docs/ai/evidence/bread-full/b1-blocks.csv"

SRG_PROPS = {"m_284310_": "of", "m_60918_": "sound", "m_60913_": "strength", "m_60955_": "noOcclusion",
             "m_60924_": "isRedstoneConductor", "m_60999_": "requiresCorrectToolForDrops", "m_60910_": "noCollission"}
# (only the property methods the 225 classes use; any other one shows up as "?m_..." and is reported as a difference)
SRG_SOUND = {"f_56743_": "METAL", "f_56744_": "GLASS", "f_56745_": "WOOL", "f_56749_": "ANVIL", "f_56762_": "LANTERN"}
SRG_OVERRIDE = {"m_5940_": "getShape", "m_5909_": "getVisualShape", "m_7753_": "getLightBlock",
                "m_7420_": "propagatesSkylightDown", "canConnectRedstone": "canConnectRedstone"}
DIRS6 = ("north", "east", "south", "west", "up", "down")


def jar_records(src_dir):
    base = Path(src_dir) / "net/mcreator/myfirstmod"
    blocks = (base / "init/MianbaosModernwarfareModBlocks.java").read_text(encoding="utf-8")
    items = (base / "init/MianbaosModernwarfareModItems.java").read_text(encoding="utf-8")
    cls_of, const_of = {}, {}
    for const, bid, cls in re.findall(r"RegistryObject<Block> (\w+) = REGISTRY\.register\(\s*\"(\w+)\",\s*(?:\(\) -> new )?(\w+)", blocks):
        cls_of[bid], const_of[bid] = cls, const
    recs = {}
    for bid in [r["id"] for r in csv.DictReader(open(IDS, encoding="utf-8"))]:
        s = (base / "block" / (cls_of[bid] + ".java")).read_text(encoding="utf-8")
        r = {}
        # properties: every ".m_xxx_(args)" inside super(...) of the constructor, in order
        sup = re.search(r"super\(Properties\.(.*?)\);\n", s).group(1)
        props = []
        for srg, args in re.findall(r"(?:^|\.)(m_\d+_)\(((?:[^()]|\([^()]*\))*)\)", sup):
            name = SRG_PROPS.get(srg, "?" + srg)
            args = re.sub(r"SoundType\.(f_\d+_)", lambda m: "SoundType." + SRG_SOUND.get(m.group(1), "?"), args)
            if name != "of":
                props.append(f"{name}({args})")
        r["props"] = props
        if "DirectionalBlock.f_52588_" in s:
            r["facing"] = "DIRECTIONAL"
        elif "FaceAttachedHorizontalDirectionalBlock.f_53179_" in s:
            r["facing"] = "FACE_ATTACHED"
        elif "HorizontalDirectionalBlock.f_54117_" in s:
            r["facing"] = "HORIZONTAL"
        else:
            r["facing"] = "NONE"
        for srg, name in SRG_OVERRIDE.items():
            m = re.search(r"public \w+ %s\([^)]*\) \{\n\s*return (.*?);\n" % srg, s)
            if m:
                r[name] = m.group(1)
        boxes = {}
        if "m_152458_" in s:
            body = s[s.index("m_152458_"):s.index("public VoxelShape m_5940_")]
            if r["facing"] == "FACE_ATTACHED":
                for dirblock in re.split(r"\n            (?=case \w+ -> \{|default -> \{)", body)[1:]:
                    d = re.match(r"(?:case (\w+)|default)", dirblock).group(1)
                    for face, expr in re.findall(r"case (FLOOR|WALL|CEILING):\s*yield (.*?);", dirblock):
                        boxes[f"{(d or 'default').lower()}/{face.lower()}"] = re.findall(r"m_49796_\(([^)]*)\)", expr)
                if "default/floor" in boxes:
                    for f in ("floor", "wall", "ceiling"):
                        boxes[f"south/{f}"] = boxes.pop(f"default/{f}")
            else:
                for d, expr in re.findall(r"(?:case (\w+)|default) -> (.*?);\n", body):
                    boxes[(d or "default").lower()] = re.findall(r"m_49796_\(([^)]*)\)", expr)
                if "default" in boxes:
                    keys = DIRS6 if r["facing"] == "DIRECTIONAL" else DIRS6[:4]
                    dflt = boxes.pop("default")
                    for k in keys:
                        boxes.setdefault(k, dflt)
        r["boxes"] = {k: [", ".join(x.strip() for x in b.split(",")) for b in v] for k, v in boxes.items()}
        m = re.search(r"= block\(\s*MianbaosModernwarfareModBlocks\.%s\b(.*?)\);" % const_of[bid], items, re.S)
        extra = re.sub(r"\s+", "", m.group(1)) if m else "MISSING"
        r["item"] = {"": "default", ",newProperties().m_41487_(1)": "stacksTo(1)"}.get(extra, "?" + extra)
        recs[bid] = r
    return recs


def gen_records():
    text = GEN.read_text(encoding="utf-8")
    recs = {}
    for m in re.finditer(r'reg\("(\w+)", Properties\.of\(\)(.*?),\n\t\t\t\tBreadStaticSpec\.of\(BreadStaticFacing\.(\w+)\)(.*?), (\d+)\);', text, re.S):
        bid, props, facing, spec, stack = m.groups()
        r = {"facing": facing}
        r["props"] = [f"{n}({a})" for n, a in re.findall(r"\.(\w+)\(((?:[^()]|\([^()]*\))*)\)", props)]
        if ".visualEmpty()" in spec:
            r["getVisualShape"] = "Shapes.m_83040_()"
        for k, srgret in (("lightBlock", "getLightBlock"), ("skylight", "propagatesSkylightDown"), ("redstone", "canConnectRedstone")):
            mm = re.search(r"\.%s\((\w+)\)" % k, spec)
            if mm:
                r[srgret] = mm.group(1)
        boxes = {}
        for key, nums in re.findall(r'\.shape\("([\w/]+)", ([^)]*)\)', spec):
            n = [x.strip() for x in nums.split(",")]
            boxes[key] = [", ".join(n[i:i + 6]) for i in range(0, len(n), 6)]
        r["boxes"] = boxes
        if boxes:
            r["getShape"] = "(VoxelShape)this.shapes.get(state)"
        r["item"] = "default" if stack == "0" else f"stacksTo({stack})"
        recs[bid] = r
    return recs


def variant_keys(path):
    j = json.loads(path.read_text(encoding="utf-8"))
    return sorted(j.get("variants", {}).keys())


def expected_variants(facing):
    if facing == "NONE":
        return [""]
    if facing == "HORIZONTAL":
        return sorted(f"facing={d}" for d in DIRS6[:4])
    if facing == "DIRECTIONAL":
        return sorted(f"facing={d}" for d in DIRS6)
    return sorted(f"face={f},facing={d}" for d in DIRS6[:4] for f in ("ceiling", "floor", "wall"))


def full_cube(boxes):
    return not boxes


def main():
    if len(sys.argv) < 3:
        print(__doc__)
        return 2
    jar = Path(sys.argv[2])
    a, b = jar_records(sys.argv[1]), gen_records()
    diffs = []
    if sorted(a) != sorted(b):
        diffs.append(f"id sets differ: only jar {sorted(set(a) - set(b))[:5]} only gen {sorted(set(b) - set(a))[:5]}")
    lang = {lg: json.loads((RES / f"assets/radaraddon/lang/{lg}.json").read_text(encoding="utf-8")) for lg in ("en_us", "zh_cn")}
    checked = 0
    for bid in sorted(set(a) & set(b)):
        ra, rb = a[bid], b[bid]
        for k in sorted(set(ra) | set(rb)):
            va, vb = ra.get(k), rb.get(k)
            if k == "props":
                va = [p.replace("(bs, br, bp) -> false", "F") for p in va]
                vb = [p.replace("(bs, br, bp) -> false", "F") for p in vb]
            if va != vb:
                diffs.append(f"{bid}.{k}: jar={va} gen={vb}")
            checked += 1
        jv = variant_keys(jar / f"assets/mianbaos_modernwarfare/blockstates/{bid}.json")
        if jv != expected_variants(ra["facing"]):
            diffs.append(f"{bid}: jar blockstate variants {jv} vs facing {ra['facing']}")
        rp = RES / f"assets/radaraddon/blockstates/{bid}.json"
        if not rp.exists() or variant_keys(rp) != jv:
            diffs.append(f"{bid}: repo blockstate variants differ from the jar")
        if not (RES / f"assets/radaraddon/models/item/{bid}.json").exists():
            diffs.append(f"{bid}: no item model")
        jl = jar / f"data/mianbaos_modernwarfare/loot_tables/blocks/{bid}.json"
        if jl.exists() != (RES / f"data/radaraddon/loot_tables/blocks/{bid}.json").exists():
            diffs.append(f"{bid}: loot table presence differs")
        for lg in lang:
            if f"block.radaraddon.{bid}" not in lang[lg]:
                diffs.append(f"{bid}: no {lg} name")
        checked += 6
    print(f"check_b1: {len(a)} jar / {len(b)} generated blocks, {checked} comparisons, {len(diffs)} differences")
    for d in diffs[:60]:
        print("  ", d)
    if "--expected" in sys.argv:
        out = Path(sys.argv[sys.argv.index("--expected") + 1])
        rows = ["id\tfacing\tstate\tcollision\tlightBlock\tskylight"]
        for bid in sorted(a):
            r = a[bid]
            nocoll = any(p.startswith("noCollission") for p in r["props"])
            for key in (expected_variants(r["facing"]) if r["facing"] != "NONE" else [""]):
                if r["facing"] == "FACE_ATTACHED":
                    f, d = re.match(r"face=(\w+),facing=(\w+)", key).groups()
                    skey = f"{d}/{f}"
                else:
                    skey = key.split("=")[-1] if key else "none"
                boxes = r["boxes"].get(skey)
                coll = "empty" if nocoll else ("full" if not boxes else ";".join(boxes))
                rows.append(f"{bid}\t{r['facing']}\t{skey}\t{coll}\t{r.get('getLightBlock', '-')}\t{r.get('propagatesSkylightDown', '-')}")
        out.write_text("\n".join(rows) + "\n", encoding="utf-8")
        print("check_b1: expectations ->", out, len(rows) - 1, "states")
    return 1 if diffs else 0


if __name__ == "__main__":
    sys.exit(main())
