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
    reg["tag"] = sorted((str(p.relative_to(data)), len(json.load(open(p)).get("values", [])))
                        for p in data.rglob("tags/**/*.json"))
    reg["loot_table"] = sorted(p.stem for p in (data / NS / "loot_tables").rglob("*.json"))
    reg["recipe"] = sorted(p.stem for p in (data / NS / "recipes").rglob("*.json")) if (data / NS / "recipes").exists() else []
    return reg, len(_procedure_classes(jar))


def _procedure_classes(jar):
    return [p for p in (jar / "net/mcreator/myfirstmod/procedures").glob("*.class") if "$" not in p.name]


# DeferredRegister.create(ForgeRegistries.X / Registries.X) -> inventory type (code review r1 H1: judge "main" per registry)
REG_TYPE = {
    "BLOCKS": "block", "BLOCK": "block", "ITEMS": "item", "ITEM": "item", "ENTITY_TYPES": "entity", "ENTITY_TYPE": "entity",
    "BLOCK_ENTITY_TYPES": "block_entity", "BLOCK_ENTITY_TYPE": "block_entity", "SOUND_EVENTS": "sound", "SOUND_EVENT": "sound",
    "PARTICLE_TYPES": "particle", "PARTICLE_TYPE": "particle", "MENU_TYPES": "menu", "MENU": "menu",
    "MOB_EFFECTS": "effect", "MOB_EFFECT": "effect",
}
# files whose string literals are not code references (code review r1 L1)
LITERAL_SKIP = ("ctab/CreativeSubTabRules.java",)


def repo_sets():
    """Per inventory type: ids radaraddon registers (bread/init by file, everything else by DeferredRegister variable)."""
    init = SRC / "bread/init"
    per_type = {}
    for typ, f in REPO_INIT.items():
        p = init / f
        txt = p.read_text(encoding="utf-8") if p.exists() else ""
        per_type[typ] = set(re.findall(r'register\(\s*"([a-z0-9_]+)"', txt))
    per_type["item"] |= per_type["block"]  # block items
    files = [p for p in SRC.rglob("*.java")]
    texts = {p: p.read_text(encoding="utf-8", errors="replace") for p in files}
    def file_vars(txt):
        out = {}
        for var, reg in re.findall(r'(\w+)\s*=\s*DeferredRegister\.create\(\s*(?:ForgeRegistries|Registries)\.(?:Keys\.)?(\w+)', txt):
            if reg in REG_TYPE:
                out.setdefault(var, set()).add(REG_TYPE[reg])
        return out
    global_vars = {}
    for txt in texts.values():
        for var, types in file_vars(txt).items():
            global_vars.setdefault(var, set()).update(types)
    main = {t: set() for t in REG_TYPE.values()}
    unknown = set()
    literals = set()
    for p, txt in texts.items():
        rel = str(p.relative_to(SRC))
        if not rel.endswith(LITERAL_SKIP):
            literals |= set(re.findall(r'"([a-z0-9_]+)"', txt))
        if rel.startswith("bread/init/"):
            continue  # judged per file in per_type
        local = file_vars(txt)
        only = {t for ts in local.values() for t in ts}
        for var, rid in re.findall(r'(\w+)\s*\.\s*register\(\s*"([a-z0-9_]+)"', txt):
            types = local.get(var) or global_vars.get(var)
            if types and len(types) == 1:
                main[next(iter(types))].add(rid)
            else:
                unknown.add(rid)
        if len(only) == 1:
            # helper calls without a variable, e.g. ModSounds: register("missile_explode")
            for rid in re.findall(r'(?<![\w.])register\(\s*"([a-z0-9_]+)"', txt):
                main[next(iter(only))].add(rid)
    deco = SRC / "bread/deco/BreadDecoBlocks.java"
    body = deco.read_text(encoding="utf-8")
    body = body[body.index("private static void boot()"):]
    for rid in re.findall(r'^\s+[a-z]+\("([a-z0-9_]+)"', body, flags=re.M):
        main["block"].add(rid)
        main["item"].add(rid)
    main["item"] |= main["block"] & set()  # block items are registered explicitly in this mod; no implicit add
    for t in main:
        main[t] -= per_type.get(t, set())
    return per_type, main, unknown, literals


_B1_CSV = OUT / "b1-blocks.csv"
B1_IDS = {r["id"] for r in csv.DictReader(open(_B1_CSV, encoding="utf-8"))} if _B1_CSV.exists() else set()
DROPPED_MENUS = {"radargui", "radioworkgui", "targetpointergui"}
LOGIC_WORDS = ("launcher", "missile", "rocket", "aps", "ap_s", "smoke", "turret", "mortar", "radar", "grenade", "drone",
               "portable", "pointer", "terminal", "changer", "bomb", "mine", "torpedo", "ammo", "medical", "rpg")


def batch(typ, i, st, reg):
    """Proposed batch for what is still to do (card 3.2); ported/main rows have none."""
    if st in ("ported", "main", "alias", "dropped"):
        return "-"
    if typ in ("entity", "block_entity"):
        return "B2"
    if typ == "menu":
        return "B3"
    if typ in ("sound", "particle"):
        return "B4"
    if typ in ("block", "item"):
        if B1_IDS:  # the B1 card's classified list wins (225 static blocks); the other heuristic B1 ids move to B2
            if i in B1_IDS:
                return "B1"
            if i in reg["block"] and not any(w in i for w in LOGIC_WORDS) and i not in reg["block_entity"]:
                return "B2"
        has_be = i in reg["block_entity"]
        if has_be or any(w in i for w in LOGIC_WORDS):
            return "B2"
        return "B1" if i in reg["block"] else "B4"
    return "B4"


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
    per_type, main, unknown, literals = repo_sets()
    every_reg = set().union(*main.values()) | set().union(*per_type.values())
    rows = []
    for typ in ("block", "item", "entity", "block_entity", "sound", "particle", "menu", "effect"):
        for i in reg[typ]:
            mine = per_type.get(typ, set()) | main.get(typ, set())
            a = alias(i, typ == "block_entity")
            if i in per_type.get(typ, set()):
                st, where = "ported", "bread/init"
            elif i in main.get(typ, set()):
                st, where = "main", "registered elsewhere as %s" % typ
            elif a and a in mine:
                # MianbaoMissingMappings resolves the same path first, so an alias only applies when no same-path entry
                st, where = "alias", "-> " + a
            elif i in unknown:
                st, where = "literal", "register(\"%s\") with unresolved registry - check by hand" % i
            elif i in literals:
                st, where = "literal", "string literal only"
            else:
                st, where = "missing", ""
            if typ == "menu" and i in DROPPED_MENUS and st != "ported":
                st, where = "dropped", "user 11-18: menu deleted / merged (card 3.3)"
            rows.append((typ, i, st, where, batch(typ, i, st, reg)))
    # card 3.3 (user 11-18): the four X keys merge into one hand-held action key; V / R unbound or merged
    key_plan = {
        "laserpointerworkbutton": "merged -> hand_action (X, hand-held context)",
        "targetpointerbutton": "merged -> hand_action (X, hand-held context)",
        "coordinatechangerbutton": "merged -> hand_action (X, hand-held context)",
        "uca_vdetonate": "merged -> hand_action (X, hand-held context)",
        "launcherammotype": "kept (Y, hand-held context)",
        "laserpointerchage": "kept, unbound (V conflicts)",
        "portable_rpg_item_reload_key": "unbound or merged into our reload key (R conflicts)",
    }
    for k in reg["key"]:
        rows.append(("key", k, "review", key_plan.get(k.split(".")[-1], "card 3.3"), "B3"))
    for t in reg["trade_item"]:
        rows.append(("trade_item", t, "dropped", "user 11-18: villager trades deleted", "-"))
    for t, n in reg["tag"]:
        if n == 0:
            rows.append(("tag", t, "dropped", "empty (values: [])", "-"))
        else:
            b = "B1+" if "/tags/blocks/" in t else "B2"
            rows.append(("tag", t, "data", "%d values; B1 takes the B1 blocks' entries, later batches the rest" % n if b == "B1+" else "%d values" % n, b))
    OUT.mkdir(parents=True, exist_ok=True)
    with open(OUT / "inventory.csv", "w", newline="", encoding="utf-8") as f:
        w = csv.writer(f)
        w.writerow(["type", "id", "status", "where", "batch"])
        w.writerows(rows)
    cnt = collections.defaultdict(collections.Counter)
    for typ, _, st, _, _ in rows:
        cnt[typ][st] += 1
    lines = ["# BREAD-FULL inventory (generated by tools/ai/bread_inventory.py, do not edit)", "",
             "| type | jar | ported | main | alias | literal | dropped | missing |", "|---|---|---|---|---|---|---|---|"]
    for typ in ("block", "item", "entity", "block_entity", "sound", "particle", "menu", "effect"):
        c = cnt[typ]
        lines.append("| %s | %d | %d | %d | %d | %d | %d | %d |" % (typ, sum(c.values()), c["ported"], c["main"], c["alias"], c["literal"], c["dropped"], c["missing"]))
    tc = cnt["tag"]
    lines.append("")
    lines.append("Tags: %d files, %d empty (dropped), %d with values." % (sum(tc.values()), tc["dropped"], tc["data"]))
    lines += ["", "Other jar contents: keys %d, trade listings over %d items, tags %d, loot tables %d, recipes %d, procedure classes %d."
              % (len(reg["key"]), len(reg["trade_item"]), len(reg["tag"]), len(reg["loot_table"]), len(reg["recipe"]), procedures)]
    (OUT / "inventory-summary.md").write_text("\n".join(lines) + "\n", encoding="utf-8")
    print("\n".join(lines))


if __name__ == "__main__":
    main()
