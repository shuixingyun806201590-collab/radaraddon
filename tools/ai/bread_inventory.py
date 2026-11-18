#!/usr/bin/env python3
"""BREAD-FULL inventory: everything mianbao's ModernWarfare 2.7.0 registers, against what radaraddon already has.

  python -I tools/ai/bread_inventory.py <extracted jar dir>

The jar comes from the orphan branch origin/vendor/mianbao-2.7.0 (read only). Extract it into an empty directory of
its own first; this script only reads files and runs `javap` on the init classes (no jar code is executed).

Writes docs/ai/evidence/bread-full/inventory.csv (type,id,status,where) and inventory-summary.md.
Status per id:
  ported   - registered by radaraddon's bread/init class of the same type under the same id
  main     - registered elsewhere in radaraddon under the same id (register("id"...) / BreadDecoBlocks)
  alias    - old saves remap it to another radaraddon id (MianbaoMissingMappings.aliasPath)
  literal  - the id only appears as a string literal somewhere in radaraddon (check by hand)
  missing  - nothing in radaraddon
"""
import csv
import collections
import json
import os
import re
import subprocess
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
SRC = ROOT / "src/main/java/com/yourname/radaraddon"
OUT = ROOT / "docs/ai/evidence/bread-full"
NS = "mianbaos_modernwarfare"
INIT_CLASSES = {
    "block": "Blocks", "item": "Items", "entity": "Entities", "block_entity": "BlockEntities",
    "sound": "Sounds", "particle": "ParticleTypes", "menu": "Menus", "effect": "MobEffects",
}
REPO_INIT = {
    "block": "MianbaosModernwarfareModBlocks.java", "item": "MianbaosModernwarfareModItems.java",
    "entity": "MianbaosModernwarfareModEntities.java", "block_entity": "MianbaosModernwarfareModBlockEntities.java",
    "sound": "MianbaosModernwarfareModSounds.java", "particle": "MianbaosModernwarfareModParticleTypes.java",
    "menu": "MianbaosModernwarfareModMenus.java", "effect": "MianbaosModernwarfareModMobEffects.java",
}


def javap_strings(cls):
    env = dict(os.environ, JAVA_TOOL_OPTIONS="", _JAVA_OPTIONS="")
    out = subprocess.run(["javap", "-c", "-p", str(cls)], capture_output=True, text=True, env=env).stdout
    return re.findall(r"// String ([A-Za-z0-9_.:/-]+)$", out, flags=re.M), out


def jar_registry(jar):
    init = jar / "net/mcreator/myfirstmod/init"
    reg = {}
    for typ, name in INIT_CLASSES.items():
        strings, _ = javap_strings(init / f"MianbaosModernwarfareMod{name}.class")
        ids = [s for s in strings if s != NS and re.fullmatch(r"[a-z0-9_]+", s)]
        reg[typ] = sorted(set(ids))
    # every block also has a block item
    reg["item"] = sorted(set(reg["item"]) | set(reg["block"]))
    strings, _ = javap_strings(init / "MianbaosModernwarfareModKeyMappings.class")
    reg["key"] = sorted({s for s in strings if s.startswith("key." + NS + ".")})
    _, code = javap_strings(init / "MianbaosModernwarfareModTrades.class")
    reg["trade_item"] = sorted({m.lower() for m in re.findall(r"MianbaosModernwarfareModItems\.([A-Z0-9_]+)", code)})
    data = jar / "data"
    reg["tag"] = sorted(str(p.relative_to(data)) for p in data.rglob("tags/**/*.json"))
    reg["loot_table"] = sorted(p.stem for p in (data / NS / "loot_tables").rglob("*.json"))
    reg["recipe"] = sorted(p.stem for p in (data / NS / "recipes").rglob("*.json")) if (data / NS / "recipes").exists() else []
    return reg, len(_procedure_classes(jar))


def _procedure_classes(jar):
    return [p for p in (jar / "net/mcreator/myfirstmod/procedures").glob("*.class") if "$" not in p.name]


def repo_sets():
    init = SRC / "bread/init"
    per_type = {}
    for typ, f in REPO_INIT.items():
        p = init / f
        txt = p.read_text(encoding="utf-8") if p.exists() else ""
        per_type[typ] = set(re.findall(r'register\(\s*"([a-z0-9_]+)"', txt))
    per_type["item"] |= per_type["block"]  # block items
    all_reg, literals = set(), set()
    for p in SRC.rglob("*.java"):
        txt = p.read_text(encoding="utf-8", errors="replace")
        all_reg |= set(re.findall(r'register\(\s*"([a-z0-9_]+)"', txt))
        literals |= set(re.findall(r'"([a-z0-9_]+)"', txt))
    deco = SRC / "bread/deco/BreadDecoBlocks.java"
    body = deco.read_text(encoding="utf-8")
    body = body[body.index("private static void boot()"):]
    all_reg |= set(re.findall(r'^\s+[a-z]+\("([a-z0-9_]+)"', body, flags=re.M))
    return per_type, all_reg, literals


def alias(path, be=False):
    """Same rules as MianbaoMissingMappings.aliasPath."""
    if path == "radio":
        return "company_hall"
    if path == "seatblock_2":
        return "seatblock"
    if "smokelaunchersanxing" in path:
        return "smoke_launcher" if be else "smokelaunchersanxing"
    if "fuheshase" in path or ("multiplesmoke" in path and "shase" in path):
        return "smoke_launcher" if be else "multiplesmokelauncherfuheshase"
    if "multiplesmokelauncher" in path and "fuhe" in path:
        return "smoke_launcher" if be else "multiplesmokelauncherfuhe"
    return None


def main():
    jar = Path(sys.argv[1])
    reg, procedures = jar_registry(jar)
    per_type, all_reg, literals = repo_sets()
    rows = []
    for typ in ("block", "item", "entity", "block_entity", "sound", "particle", "menu", "effect"):
        for i in reg[typ]:
            if i in per_type.get(typ, set()):
                st, where = "ported", "bread/init"
            elif i in all_reg:
                st, where = "main", "register(\"%s\") elsewhere" % i
            elif alias(i, typ == "block_entity") and alias(i, typ == "block_entity") in all_reg | per_type.get(typ, set()):
                st, where = "alias", "-> " + alias(i, typ == "block_entity")
            elif i in literals:
                st, where = "literal", "string literal only"
            else:
                st, where = "missing", ""
            rows.append((typ, i, st, where))
    for k in reg["key"]:
        rows.append(("key", k, "review", "keep / merge / drop list"))
    for t in reg["trade_item"]:
        rows.append(("trade_item", t, "review", "keep / merge / drop list"))
    for t in reg["tag"]:
        rows.append(("tag", t, "data", ""))
    OUT.mkdir(parents=True, exist_ok=True)
    with open(OUT / "inventory.csv", "w", newline="", encoding="utf-8") as f:
        w = csv.writer(f)
        w.writerow(["type", "id", "status", "where"])
        w.writerows(rows)
    cnt = collections.defaultdict(collections.Counter)
    for typ, _, st, _ in rows:
        cnt[typ][st] += 1
    lines = ["# BREAD-FULL inventory (generated by tools/ai/bread_inventory.py, do not edit)", "",
             "| type | jar | ported | main | alias | literal | missing |", "|---|---|---|---|---|---|---|"]
    for typ in ("block", "item", "entity", "block_entity", "sound", "particle", "menu", "effect"):
        c = cnt[typ]
        lines.append("| %s | %d | %d | %d | %d | %d | %d |" % (typ, sum(c.values()), c["ported"], c["main"], c["alias"], c["literal"], c["missing"]))
    lines += ["", "Other jar contents: keys %d, trade listings over %d items, tags %d, loot tables %d, recipes %d, procedure classes %d."
              % (len(reg["key"]), len(reg["trade_item"]), len(reg["tag"]), len(reg["loot_table"]), len(reg["recipe"]), procedures)]
    (OUT / "inventory-summary.md").write_text("\n".join(lines) + "\n", encoding="utf-8")
    print("\n".join(lines))


if __name__ == "__main__":
    main()
