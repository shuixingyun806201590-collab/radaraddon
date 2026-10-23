#!/usr/bin/env python3
"""This mod's blocks on Create contraptions / super glue (user 10-23: "部分结构用强力胶粘成结构有时候会失效或者失败").

Create 0.5.1.j (branch mc1.20.1/0.5.1, Contraption.moveBlock / BlockMovementChecks.isMovementNecessaryFallback) skips
every block whose collision shape is empty, glued or not, and its glue selection rejects such faces. Source contracts:
- every block class here built with noCollission() (except the fire effect block) is declared movement-necessary;
- launcher collision cells and their root are declared attached to each other (one launcher moves whole);
- the rules are registered at common setup, in a top-level class.
"""
import pathlib
import re
import sys

ROOT = pathlib.Path(__file__).resolve().parents[2]
SRC = ROOT / "src/main/java/com/yourname/radaraddon"
FAILS = []


def check(ok, name):
    print(("PASS " if ok else "FAIL ") + name)
    if not ok:
        FAILS.append(name)


mv = (SRC / "compat/create/RadarCreateMovement.java").read_text(encoding="utf-8")
listed = set(re.findall(r"instanceof (\w+)", mv.split("emptyColliderPart(Block b)")[1].split("}")[0]))
EXEMPT = {"FireBlock"}  # burning-ground effect block: must not ride a contraption

classes = {}
for f in SRC.rglob("*.java"):
    s = f.read_text(encoding="utf-8", errors="ignore")
    m = re.search(r"\bclass (\w+)\s+extends (\w+)", s)
    if m:
        classes[m.group(1)] = (m.group(2), s)


def covered(name):
    seen = set()
    while name and name not in seen:
        if name in listed:
            return True
        seen.add(name)
        name = classes.get(name, (None, ""))[0]
    return False


nocoll = sorted(n for n, (_, s) in classes.items() if ".noCollission()" in s or "noCollission())" in s)
print("noCollission blocks:", ", ".join(nocoll))
check(len(nocoll) >= 20, "found the no-collision block classes (racks, pylons, seats, launchers, ghost decorations)")
for n in nocoll:
    if n in EXEMPT:
        continue
    check(covered(n), f"{n}: declared movement-necessary (Create would leave it behind and refuse glue on it)")
check("FleetPartBlock" in listed, "launcher collision cells (some have an empty shape) are movement-necessary")
check("registerMovementNecessaryCheck" in mv and "BlockMovementChecks.CheckResult.SUCCESS : BlockMovementChecks.CheckResult.PASS" in mv,
      "necessary check answers PASS for every other block (Create's own rules still apply to them)")
check("registerAttachedCheck" in mv and "a != null && a.equals(b)" in mv and "part.root()" in mv,
      "a launcher root and its cells are attached to each other, matched by the root they resolve to")
check("FireBlock" not in mv, "the fire effect block is not made movable")
mod = (SRC / "RadarAddonMod.java").read_text(encoding="utf-8")
check("com.yourname.radaraddon.compat.create.RadarCreateMovement.boot();" in mod and mod.index("RadarCreateMovement.boot()") > mod.index("FMLCommonSetupEvent"),
      "registered in common setup (enqueueWork), next to the naval breech rules")
check(re.search(r"^public final class RadarCreateMovement\b", mv, re.M) is not None and "->" in mv and "class " not in mv.split("public final class RadarCreateMovement")[1],
      "top-level class, no inner types")
print(("FAILED: " + "; ".join(FAILS)) if FAILS else "ALL PASS")
sys.exit(1 if FAILS else 0)
