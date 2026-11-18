#!/usr/bin/env python3
"""LIMB-4 walker leg damage (docs/ai/tasks/2026-11-17-limb4-walker-art-damage.md §3.1; user 11-17 「先做受伤损毁」「沿用 TR-4」).

The real LimbDamageCore (pure) through javac: points per round kind (TR-4 numbers), a part at 0 breaks the leg there and
everything after it is gone, a break nearer the base moves the break down, a part already gone takes nothing, wrench repair
time and the pause that starts it over, the saved form round trip and its clamps, an old save (no key) = whole. Mutants of
the rules must be caught. Source checks of the game wiring: the CBC hook (by class name, registered, no swallowed errors),
the HEAT jet hook, the shared files' LIMB-4 hooks (state synced before LimbWalk.legLost, no foot for a broken leg, parts back
before the leg is taken apart, the saved parts kept off the client packet), the wrench, the debris entity (not saved, no
drops), registry, lang, top-level types; only joints take hits (user 11-17 「命中关节才会扣血 打在臂上基本上是没伤害的」).
Run: python tools/ai/test_limb_damage.py [--jdk <JDK>]
"""
import json
import os
import re
import shutil
import subprocess
import sys
import tempfile
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
J = ROOT / "src/main/java/com/yourname/radaraddon"
RES = ROOT / "src/main/resources"
CORE = "limb/damage/LimbDamageCore.java"
PASS = FAIL = 0


def check(cond, msg):
    global PASS, FAIL
    if cond:
        PASS += 1
    else:
        FAIL += 1
        print("FAIL", msg)


HARNESS = r'''
package com.yourname.radaraddon.limb.damage;

public final class LimbDamageHarness {
 static void p(String k, Object... v) {
  StringBuilder b = new StringBuilder("V ").append(k);
  for (Object o : v) b.append(' ').append(o);
  System.out.println(b);
 }
 static String hp(LimbDamageCore c) {
  StringBuilder b = new StringBuilder();
  for (double v : c.hpArray()) b.append(b.length() == 0 ? "" : ",").append(v);
  return b.length() == 0 ? "-" : b.toString();
 }
 static void state(String k, LimbDamageCore c) {
  p(k, c.size(), c.broken(), c.usable(), c.damaged(), hp(c));
 }
 public static void main(String[] a) {
  p("dmg", LimbDamageCore.damage(LimbDamageCore.BIG_AP, false), LimbDamageCore.damage(LimbDamageCore.HEAT, false),
    LimbDamageCore.damage(LimbDamageCore.AUTO_AP, false), LimbDamageCore.damage(LimbDamageCore.AUTO_AP, true), LimbDamageCore.damage(7, false),
    LimbDamageCore.damage(-1, true));
  LimbDamageCore c = new LimbDamageCore();
  state("empty", c);
  c.size(4);
  state("fresh", c);
  p("auto1", c.hit(2, LimbDamageCore.AUTO_AP, false)); state("auto1s", c);
  p("auto2", c.hit(2, LimbDamageCore.AUTO_AP, false)); state("auto2s", c);
  p("auto3", c.hit(2, LimbDamageCore.AUTO_AP, false)); state("auto3s", c);
  p("present", c.present(0), c.present(1), c.present(2), c.present(3), c.present(-1), c.present(4));
  p("gone", c.hit(3, LimbDamageCore.BIG_AP, false)); state("gones", c);
  p("unknown", c.hit(1, 9, false)); state("unknowns", c);
  p("big0", c.hit(0, LimbDamageCore.BIG_AP, false)); state("big0s", c);
  p("present0", c.present(0), c.present(1));
  p("after", c.hit(1, LimbDamageCore.HEAT, false)); state("afters", c);
  // repair: the game repeats a held use every 4 ticks
  LimbDamageCore r = new LimbDamageCore();
  r.size(3);
  r.hit(1, LimbDamageCore.BIG_AP, false);
  long t = 1000;
  int steps = 0;
  while (!r.repairDone() && steps < 1000) { r.repairStep(t, 4); t += 4; steps++; }
  p("repairSteps", steps, r.repairDone());
  r.repairAll(); state("repaired", r);
  LimbDamageCore g = new LimbDamageCore();
  g.size(2);
  g.hit(0, LimbDamageCore.AUTO_AP, true);
  p("gap", g.repairStep(0, 4), g.repairStep(4, 4), g.repairStep(4 + LimbDamageCore.REPAIR_GAP, 4), g.repairStep(5 + 2 * LimbDamageCore.REPAIR_GAP, 4),
    g.repairStep(10_000, -5));
  // the saved form
  LimbDamageCore s = new LimbDamageCore();
  s.size(4);
  s.hit(1, LimbDamageCore.AUTO_AP, false);
  s.hit(3, LimbDamageCore.BIG_AP, false);
  LimbDamageCore s2 = new LimbDamageCore();
  s2.load(s.hpArray(), s.broken());
  state("saved", s); state("loaded", s2);
  s2.load(new double[] {150, -5, Double.NaN, 50, Double.POSITIVE_INFINITY}, 7); state("clamped", s2);
  s2.load(new double[] {10, 0}, 1); state("brokenLoad", s2);
  s2.load(null, 0); state("nullLoad", s2);
  s2.clear(); state("cleared", s2);
  // a leg rebuilt shorter / longer
  LimbDamageCore z = new LimbDamageCore();
  z.size(4); z.hit(3, LimbDamageCore.BIG_AP, false); z.hit(1, LimbDamageCore.AUTO_AP, false);
  z.size(2); state("shorter", z);
  z.size(5); state("longer", z);
  // hpArray is a copy
  double[] h = z.hpArray(); h[0] = 1; state("copy", z);
 }
}
'''


def run(javac, java, core):
    with tempfile.TemporaryDirectory(prefix="radar-limb-dmg-") as d:
        files = []
        for rel, text in ((CORE, core), ("limb/damage/LimbDamageHarness.java", HARNESS)):
            p = Path(d, "src", rel)
            p.parent.mkdir(parents=True, exist_ok=True)
            p.write_text(text, encoding="utf-8")
            files.append(str(p))
        out = Path(d, "out")
        r = subprocess.run([javac, "-encoding", "UTF-8", "-nowarn", "-d", str(out), *files], capture_output=True, text=True)
        if r.returncode:
            return None, r.stdout + r.stderr
        r = subprocess.run([java, "-cp", str(out), "com.yourname.radaraddon.limb.damage.LimbDamageHarness"], capture_output=True, text=True)
        if r.returncode:
            return None, r.stdout + r.stderr
        return r.stdout, ""


def parse(out):
    V = {}
    for line in out.splitlines():
        if line.startswith("V "):
            f = line.split()
            V[f[1]] = f[2:]
    return V


def st(V, k):
    """(size, broken, usable, damaged, [hp])"""
    f = V[k]
    return int(f[0]), int(f[1]), f[2] == "true", f[3] == "true", [] if f[4] == "-" else [float(x) for x in f[4].split(",")]


def rules_ok(V):
    """Every rule the core must keep; returns the failed ones (empty: all kept)."""
    bad = []

    def want(cond, msg):
        if not cond:
            bad.append(msg)

    want([float(x) for x in V["dmg"]] == [120.0, 120.0, 38.0, 45.0, 0.0, 0.0], "TR-4 points: big AP 120, HEAT 120, autocannon 38 / 45 fast, other 0")
    want(st(V, "empty") == (0, -1, True, False, []), "no key / no parts: whole")
    want(st(V, "fresh") == (4, -1, True, False, [100.0] * 4), "a new leg: every part full, usable, nothing to save")
    want(V["auto1"] == ["-1"] and st(V, "auto1s") == (4, -1, True, True, [100, 100, 62, 100]), "an autocannon round: 38 off, still on, damaged (saved)")
    want(V["auto2"] == ["-1"] and st(V, "auto2s")[4] == [100, 100, 24, 100], "a second one: 24 left")
    want(V["auto3"] == ["2"] and st(V, "auto3s") == (4, 2, False, True, [100, 100, 0, 100]), "the third: 0, broken there, not usable")
    want(V["present"] == ["true", "true", "false", "false", "false", "false"], "past the break: gone (the part and every part after it)")
    want(V["gone"] == ["-1"] and st(V, "gones")[4] == [100, 100, 0, 100], "a part already gone takes nothing")
    want(V["unknown"] == ["-1"] and st(V, "unknowns")[4] == [100, 100, 0, 100], "an unknown round (MG, explosion) takes nothing")
    want(V["big0"] == ["0"] and st(V, "big0s")[:3] == (4, 0, False) and V["present0"] == ["false", "false"],
         "a big AP round nearer the base breaks it there: the break moves down")
    want(V["after"] == ["-1"] and st(V, "afters")[4][1] == 100.0, "after that, the parts past the new break take nothing")
    want(V["repairSteps"] == ["40", "true"], "repair: 160 ticks of wrench use = 40 uses 4 ticks apart")
    want(st(V, "repaired") == (3, -1, True, False, [100.0] * 3), "repaired: all full, usable, nothing to save")
    want(V["gap"] == ["4", "8", "12", "4", "0"], "a pause longer than REPAIR_GAP starts over; a negative step adds nothing")
    want(st(V, "saved") == st(V, "loaded") and st(V, "loaded")[1] == 3, "the saved form round trip (points and break)")
    want(st(V, "clamped") == (5, -1, True, True, [100, 0, 100, 50, 100]), "load clamps 0..100, non-finite = full, a break past the parts dropped")
    want(st(V, "brokenLoad") == (2, 1, False, True, [10, 0]), "a saved break stays")
    want(st(V, "nullLoad") == (0, -1, True, False, []) and st(V, "cleared") == (0, -1, True, False, []), "null / cleared: whole")
    want(st(V, "shorter") == (2, -1, True, True, [100, 62]), "rebuilt shorter: the break past the end dropped, the rest kept")
    want(st(V, "longer") == (5, -1, True, True, [100, 62, 100, 100, 100]) and st(V, "copy")[4][0] == 100.0, "rebuilt longer: new parts full; hpArray a copy")
    return bad


MUTANTS = [
    ("if (!present(part)) return -1;", "", "a part past the break still hit"),
    ("if (repairLast == Long.MIN_VALUE || now - repairLast > REPAIR_GAP) repairTicks = 0;", "if (repairLast == Long.MIN_VALUE) repairTicks = 0;", "no restart after a pause"),
    ("public static final int REPAIR_TICKS = 160", "public static final int REPAIR_TICKS = 80", "repair twice as fast"),
    ("if (round == AUTO_AP) return fast ? DMG_AUTO_FAST : DMG_AUTO;", "if (round == AUTO_AP) return DMG_AUTO;", "fast autocannon = slow"),
    ("if (round == HEAT) return DMG_HEAT;", "", "HEAT does nothing"),
    ("hp[i] = Double.isFinite(v) ? Math.max(0.0, Math.min(FULL, v)) : FULL;", "hp[i] = v;", "load without clamps"),
    ("broken = part;\n\t\treturn part;", "if (broken < 0) broken = part;\n\t\treturn part;", "a break nearer the base kept further out"),
    ("if (broken >= n) broken = -1;", "", "a break past a shorter leg kept"),
]


def main():
    jdk = None
    if "--jdk" in sys.argv:
        jdk = sys.argv[sys.argv.index("--jdk") + 1]
    jdk = jdk or os.environ.get("JAVA_HOME")
    javac = str(Path(jdk) / "bin" / "javac") if jdk else shutil.which("javac")
    if not javac or not Path(javac).exists():
        javac = shutil.which("javac")
    java = str(Path(javac).with_name("java"))
    core = (J / CORE).read_text(encoding="utf-8")
    out, err = run(javac, java, core)
    check(out is not None, "damage harness compiles and runs" + ("" if out else "\n" + err[-3000:]))
    if out is None:
        print(f"limb damage: {PASS}/{PASS + FAIL} checks passed")
        return 1
    V = parse(out)
    bad = rules_ok(V)
    for b in bad:
        check(False, "core: " + b)
    check(not bad, "LimbDamageCore keeps every rule (TR-4 points, break / gone / nearer break, repair time and pause, saved form)")
    for old, new, what in MUTANTS:
        if old not in core:
            check(False, f"mutant anchor not in the core ({what}): {old[:60]}")
            continue
        mo, me = run(javac, java, core.replace(old, new, 1))
        check(mo is None or rules_ok(parse(mo)), f"mutant caught: {what}")

    rd = lambda rel: (J / rel).read_text(encoding="utf-8")
    strip = lambda s: re.sub(r"//[^\n]*|/\*.*?\*/", "", s, flags=re.S)
    # the core is pure (the offline test runs exactly it)
    check(not re.search(r"^import\s", core, flags=re.M), "LimbDamageCore imports nothing (pure)")
    # CBC hook
    mx = rd("mixin/cbc/MixinAbstractCannonProjectileLimbArmor.java")
    mixins = json.loads((RES / "mixins.radaraddon.json").read_text(encoding="utf-8"))
    allm = [m for k in ("mixins", "client", "server") for m in mixins.get(k, [])]
    check("cbc.MixinAbstractCannonProjectileLimbArmor" in allm, "the CBC leg hook is registered")
    check('Class.forName("com.yourname.radaraddon.limb.damage.LimbArmor"' in mx and "import com.yourname" not in mx
          and '"tryHitClip", Entity.class, Vec3.class, Vec3.class' in mx and '@Inject(method = "onClip", at = @At("HEAD")' in mx,
          "CBC hook: onClip HEAD, the bridge by class name (no hard reference into radaraddon)")
    check(not re.search(r"catch\s*\(\s*Throwable\s+ignored", mx) and "radar$limbArmorWarn(" in mx,
          "CBC hook: a failure is logged (once), not swallowed")
    arm = rd("limb/damage/LimbArmor.java")
    check(re.search(r"public static boolean tryHitClip\(Entity projectile, Vec3 a, Vec3 b\)", arm) is not None
          and "TrackArmor.roundOf(" in arm and "if (round < 0)" in arm and "VsPhysics.pointToLocal(ship, a, false)" in arm
          and "part.toLocalVector(la, 1.0F)" in arm and "struck.contains(key(be, j))" in arm,
          "LimbArmor: TR-4 round kinds only, the line into the ship and each part's frame, one hit per part per round")
    check("if (!joint(cell.getValue().state()))" in arm and "return s != null && s.getBlock() instanceof LimbHingeBlock;" in arm,
          "only joint blocks (any hinge size) take hits; the player-built arm blocks take nothing (user 11-17)")
    body = strip(arm)
    m = re.search(r"public static boolean tryHitClip.*?\n\t}", body, flags=re.S)
    check(m is not None and "return true" not in m.group(0), "an armour-piercing round goes on through (never stops at a leg)")
    wds = rd("destruction/WeaponDestructionService.java")
    check("com.yourname.radaraddon.limb.damage.LimbArmor.heat(level,request.center(),request.direction()" in wds.replace(" ", "")
          .replace("level,request", "level,request") and "request.profile().penetration()>0" in wds.replace(" ", ""),
          "HEAT jets (penetration > 0 with a direction) reach the legs")
    # break / repair order
    ev = strip(rd("limb/damage/LimbDamageEvents.java"))
    hb = re.search(r"static void hit\(.*?\n\t}", ev, flags=re.S)
    h = hb.group(0) if hb else ""
    i_break, i_sync, i_lost = h.find("breakOff("), h.find("be.sendData();"), h.find("LimbWalk.legLost(sl, be.getBlockPos())")
    check(hb is not None and 0 <= i_break < i_sync < i_lost, "a break: parts off, the state synced, then LimbWalk.legLost (the card's order)")
    bo = re.search(r"static void breakOff\(.*?\n\t}", ev, flags=re.S)
    b = bo.group(0) if bo else ""
    check(b.find("saveAsPassenger(t)") >= 0 and b.find("saveAsPassenger(t)") < b.find("LimbDebrisEntity.spawn(") < b.find("part.discard();"),
          "a part breaking off: saved first, then its debris, then the entity goes")
    ru = re.search(r"public static void repairUse\(.*?\n\t}", ev, flags=re.S)
    r = ru.group(0) if ru else ""
    check(r.find("isPassenger()") >= 0 and r.find("be.walking()") >= 0 and r.find("restoreParts(be, d);") < r.find("c.repairAll();") < r.find("be.sendData();"),
          "repair: not while riding / walking; the parts back, all full, then synced")
    # shared files: the LIMB-4 hooks
    be = rd("limb/LimbBaseBlockEntity.java")
    rem = re.search(r"public void remove\(\).*?\n\t}", be, flags=re.S)
    rm = rem.group(0) if rem else ""
    check("damage.tick(this);" in be and 0 <= rm.find("damage.restore(this);") < rm.find("LimbAssembler.disassemble("),
          "base: the damage ticks; broken-off parts come back before the leg is taken apart")
    check("if (assembled && !damage.usable())" in be and "message.radaraddon.limb_base.broken" in be,
          "base: a broken leg is not put back before it is repaired")
    check("feet && l != null && damage.usable() ? VsPhysics.shipAt(sl, worldPosition) : null" in be,
          "base: a broken leg puts no foot on the physics")
    check("damage.write(dmg);" in be and "dmg.remove(LimbDamage.NBT_LOST);" in be,
          "base: the damage key only while damaged; the saved parts kept off the client packet")
    blk = rd("limb/LimbBaseBlock.java")
    check("SensorDisplayWrench.isWrench(player.getItemInHand(hand))" in blk and "LimbDamageEvents.repairUse(be, player)" in blk
          and blk.find("SensorDisplayWrench.isWrench(") < blk.find("if (!player.getItemInHand(hand).isEmpty())"),
          "base block: a Create wrench on a damaged leg repairs it (before the empty-hand rule)")
    ld = rd("limb/LimbDamage.java")
    check(all(x in ld for x in ('NBT = "LimbDamage"', 'NBT_HP = "Hp"', 'NBT_BROKEN = "Broken"', 'NBT_LOST = "Lost"')),
          "NBT keys (add-only): LimbDamage / Hp / Broken / Lost")
    # debris
    deb = strip(rd("limb/damage/LimbDebrisEntity.java"))
    check(re.search(r"shouldBeSaved\(\)\s*\{\s*return false;", deb) is not None and "ItemEntity" not in deb and "spawnAtLocation" not in deb
          and "LIFE = 600" in deb and "NetworkHooks.getEntitySpawningPacket(this)" in deb,
          "debris: not saved, no drops, gone after 30 s, spawned with its blocks to the client")
    reg = rd("limb/LimbRegistry.java")
    check('ENTITIES.register("limb_debris"' in reg and "ENTITIES.register(bus);" in reg, "registry: radaraddon:limb_debris (new id)")
    cl = rd("limb/damage/LimbDamageClient.java")
    check("Dist.CLIENT" in cl and "registerEntityRenderer(LimbRegistry.DEBRIS.get(), LimbDebrisRenderer::new)" in cl, "debris renderer registered (client)")
    # top-level types only
    for f in sorted((J / "limb/damage").glob("*.java")) + [J / "mixin/cbc/MixinAbstractCannonProjectileLimbArmor.java"]:
        body = re.sub(r"//[^\n]*|/\*.*?\*/|\"(?:\\.|[^\"\n])*\"", "", f.read_text(encoding="utf-8"), flags=re.S)
        types = re.findall(r"\b(class|interface|record|enum)\s+\w+", body)
        check(len(types) == 1 and not re.search(r"new\s+\w+(<[^>]*>)?\s*\([^;{()]*\)\s*\{", body), f"{f.name}: one top-level type, no nested / anonymous types")
    # lang
    en = json.loads((RES / "assets/radaraddon/lang/en_us.json").read_text(encoding="utf-8"))
    zh = json.loads((RES / "assets/radaraddon/lang/zh_cn.json").read_text(encoding="utf-8"))
    used = set(re.findall(r'"(message\.radaraddon\.limb_base\.\w+)"', rd("limb/damage/LimbDamageEvents.java") + be)) | {"entity.radaraddon.limb_debris"}
    miss = sorted(k for k in used if k not in en or k not in zh)
    check(not miss, "every damage message has en / zh text" + (f": {miss}" if miss else ""))
    check(all(en[k].count("%s") == zh[k].count("%s") and en[k].count("%%") == zh[k].count("%%") for k in used if k in en and k in zh),
          "en / zh placeholders match")
    print(f"limb damage: {PASS}/{PASS + FAIL} checks passed")
    return 1 if FAIL else 0


if __name__ == "__main__":
    sys.exit(main())
