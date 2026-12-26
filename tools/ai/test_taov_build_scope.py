#!/usr/bin/env python3
"""11-06 TAOV spawn cost (spark hbiwYQwol3): our spawn calls build inside TaovBuildScope; setBlock adds UPDATE_KNOWN_SHAPE (16)
only then, only on the server; TAOV DEBUG lines lowered to INFO. Source contracts only (no Forge/TAOV on this machine).
Usage: python tools/ai/test_taov_build_scope.py"""
import json, pathlib, re, sys

ROOT = pathlib.Path(__file__).resolve().parents[2]
J = ROOT / "src/main/java/com/yourname/radaraddon"
fails = 0


def check(ok, msg):
    global fails
    print(("PASS " if ok else "FAIL ") + msg)
    fails += 0 if ok else 1


def code(t):
    return re.sub(r"/\*.*?\*/|//[^\n]*", "", t, flags=re.S)


calls = []
for p in J.rglob("*.java"):
    t = code(p.read_text(encoding="utf-8"))
    for m in re.finditer(r"TaovAISpawningUtils\.spawnVehicleFromUnit\(", t):
        before = t[max(0, m.start() - 400):m.start()]
        after = t[m.end():m.end() + 400]
        if p.relative_to(J).as_posix() == "mixin/taov/MixinTaovAiSpawnBoost.java":
            # This redirect forwards TAOV's own ambient call, outside our blueprint construction scope.
            check("radaraddon$blocksNatural(level, at)" in before and "return TaovAISpawningUtils.spawnVehicleFromUnit(unit, at, level, board);" in t,
                  "TAOV ambient call checks the campaign border and preserves original arguments")
            continue
        calls.append((p.relative_to(J).as_posix(), "TaovBuildScope.enter(" in before and "TaovBuildScope.exit(" in after
                      and "finally" in after.split("TaovBuildScope.exit(")[0]))
ground = code((J / "ai/ground/body/GroundTaovSpawn.java").read_text(encoding="utf-8"))
calls.append(("ground explicit ID", re.search(r"TaovBuildScope\.enter\(level\);.*?try\s*\{\s*r = spawnHere\(.*?finally\s*\{\s*.*?TaovBuildScope\.exit\(level\);", ground, re.S)
              and "pool.spawn(id, key," in ground and "pool.getLevelOf(id).orElse(null) != level" in ground))
check(len(calls) >= 5, f"found our TAOV spawn calls: {len(calls)}")
for f, ok in calls:
    check(ok, f"{f}: spawn runs inside TaovBuildScope.enter ... finally exit")

scope = code((J / "compat/taov/TaovBuildScope.java").read_text(encoding="utf-8"))
check("com.verr1" not in re.sub(r'"[^"]*"', '""', scope), "scope class does not link TAOV types")
check("level.isClientSide" in scope and "depth++" in scope and "if (depth > 0) depth--" in scope, "server only, nesting safe")
check('Configurator.setLevel("com.verr1", org.apache.logging.log4j.Level.INFO)' in scope and 'contains("taov")' in scope
      and "catch (Throwable" in scope, "TAOV DEBUG lowered to INFO once, never throws")

mx = code((J / "mixin/MixinLevelTaovBuildShapes.java").read_text(encoding="utf-8"))
check("@Mixin(Level.class)" in mx and "argsOnly=true,ordinal=0" in mx and "m_6933_(" in mx and "require=0" in mx,
      "mixin: first int of Level.setBlock(pos,state,flags,depth)")
check(re.search(r"if\(!TaovBuildScope\.active\(\)\|\|\(\(Level\)\(Object\)this\)\.isClientSide\)return flags;\s*return flags\|16;", mx) is not None,
      "mixin: flags | 16 only while the scope is active on the server, flags untouched otherwise (flag 1 kept)")
mixins = json.loads((ROOT / "src/main/resources/mixins.radaraddon.json").read_text(encoding="utf-8"))
check("MixinLevelTaovBuildShapes" in mixins.get("mixins", []), "mixin registered (common side)")

print(f"taov_build_scope: {fails} failed")
sys.exit(1 if fails else 0)
