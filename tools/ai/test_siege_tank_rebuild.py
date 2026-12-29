#!/usr/bin/env python3
"""PL-016 S5 11-08 (server log: the same two town-defender T-72s built and deleted every 0.5 s - 197 builds, 58 deletes from
stepOwnBuilds, TAOV pool churn, TPS 12). Root cause: stepOwnBuilds asked GroundCampLedger.buildDone whether the hull was still
wanted with enabled(d) (ground_ai on), which is false for every town defender under ground_ai 0, so each finished build was
deleted as unwanted - no failure counted, no back-off - and started again on the next step.

Runs the real CampaignGroundTanks.enabled / owns / stepOwnBuilds (method text taken from the source) with the real GroundCampLedger
and GroundCampRules against stubs (a build finishes 10 ticks after it starts; startBuild, deleteHull, createTac counted), for 60 s:
  a town defender under ground_ai 0 is built once and bound (LIVE), never deleted;
  a node T-72 under ground_ai 1 the same;
  a unit whose build is deleted as unwanted while its platoon stays real (here: a node tank, ground_ai 0) backs off: a handful of
  builds in 60 s, not one per step, each delete logged;
  a failed build backs off as before (DELETE_RETRY).
Mutants (the old enabled(d) argument, no back-off on DELETE) must fail. Needs only a JDK.
"""
import shutil
import subprocess
import sys
import tempfile
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
J = ROOT / 'src/main/java/com/yourname/radaraddon'
TANKS = J / 'campaign/CampaignGroundTanks.java'
LEDGER = J / 'ai/ground/camp/GroundCampLedger.java'
RULES = J / 'ai/ground/camp/GroundCampRules.java'

STUBS = {
    'com/yourname/radaraddon/RadarAddonMod.java': '''package com.yourname.radaraddon;
public class RadarAddonMod { public static final Log LOGGER = new Log();
  public static class Log { public final java.util.List<String> lines = new java.util.ArrayList<>();
    void put(String f, Object... a) { StringBuilder b = new StringBuilder(); int i = 0, k; String r = f; while ((k = r.indexOf("{}")) >= 0) { b.append(r, 0, k).append(i < a.length ? a[i++] : "{}"); r = r.substring(k + 2); } lines.add(b.append(r).toString()); }
    public void info(String f, Object... a) { put(f, a); } public void warn(String f, Object... a) { put(f, a); } } }''',
    'net/minecraft/server/level/ServerLevel.java': 'package net.minecraft.server.level; public class ServerLevel { }',
    'net/minecraft/core/BlockPos.java': 'package net.minecraft.core; public class BlockPos { public long asLong() { return 7; } }',
    'com/yourname/radaraddon/ai/ground/body/GroundBlueprint.java': 'package com.yourname.radaraddon.ai.ground.body; public class GroundBlueprint { }',
    'com/yourname/radaraddon/ai/ground/body/GroundTurretWhy.java': 'package com.yourname.radaraddon.ai.ground.body; public class GroundTurretWhy { public static String text(String w) { return w; } }',
    'com/yourname/radaraddon/ai/ground/body/GroundTankBuild.java': '''package com.yourname.radaraddon.ai.ground.body;
public class GroundTankBuild { public long ship, doneAt; public boolean ok = true; public static long now; }''',
    'com/yourname/radaraddon/ai/ground/body/GroundTankSpawner.java': '''package com.yourname.radaraddon.ai.ground.body;
public class GroundTankSpawner {
  public static boolean ok(GroundTankBuild b) { return b.ok; } public static String result(GroundTankBuild b) { return b.ok ? "ok" : "failed"; }
  public static boolean turretFailed(GroundTankBuild b) { return false; } public static String turretWhy(GroundTankBuild b) { return ""; }
  public static long shipId(GroundTankBuild b) { return b.ship; } public static net.minecraft.core.BlockPos telYard(GroundTankBuild b) { return null; }
  public static GroundBlueprint blueprintOf(GroundTankBuild b) { return null; } public static boolean done(GroundTankBuild b) { return GroundTankBuild.now >= b.doneAt; } }''',
    'com/yourname/radaraddon/campaign/CampaignKind.java': 'package com.yourname.radaraddon.campaign; public enum CampaignKind { ARMOR, FIGHTER }',
    'com/yourname/radaraddon/campaign/CampaignUnit.java': '''package com.yourname.radaraddon.campaign;
public class CampaignUnit { public java.util.UUID id = java.util.UUID.randomUUID(); public CampaignKind kind = CampaignKind.ARMOR; public long contact = 4846154674027376188L, shipId, gvBuild, gvTel; public int group, hullBlocks;
  public String representation = "VIRTUAL"; public boolean dead, defender;
  public boolean alive() { return !dead; } public boolean live() { return representation.equals("LIVE"); } }''',
    'com/yourname/radaraddon/campaign/CampaignSavedData.java': '''package com.yourname.radaraddon.campaign;
public class CampaignSavedData { public long clock; public final java.util.Map<java.util.UUID, CampaignUnit> units = new java.util.HashMap<>(); public final Cfg config = new Cfg();
  public void setDirty() { } public void shipsChanged() { }
  public static class Cfg { public final java.util.Map<String, Double> m = new java.util.HashMap<>(); public double get(String k) { return m.getOrDefault(k, 0.0); } } }''',
    'com/yourname/radaraddon/campaign/CampaignContestGround.java': 'package com.yourname.radaraddon.campaign; public class CampaignContestGround { public static boolean contest(CampaignUnit u) { return false; } }',
    'com/yourname/radaraddon/campaign/CampaignSiegeTanks.java': '''package com.yourname.radaraddon.campaign;
public class CampaignSiegeTanks { public static boolean siege(CampaignUnit u) { return u != null && u.kind == CampaignKind.ARMOR && u.defender; } }''',
    'com/yourname/radaraddon/campaign/CampaignGroundTank.java': '''package com.yourname.radaraddon.campaign;
public final class CampaignGroundTank { public final java.util.UUID unit; public final long contact; public com.yourname.radaraddon.ai.ground.body.GroundTankBuild build; public long buildAt, platoon; public String why = "";
  public CampaignGroundTank(java.util.UUID u, long c) { unit = u; contact = c; } }''',
    'com/yourname/radaraddon/campaign/CampaignGroundPlatoon.java': '''package com.yourname.radaraddon.campaign;
public final class CampaignGroundPlatoon { public final java.util.List<CampaignGroundTank> members = new java.util.ArrayList<>(); public boolean real = true; public long retryAt; public int fails; }''',
}


def method(src, sig):
    i = src.find(sig)
    if i < 0:
        sys.exit('method not found: ' + sig)
    k = src.find('{', i)
    depth = 0
    for n in range(k, len(src)):
        if src[n] == '{':
            depth += 1
        elif src[n] == '}':
            depth -= 1
            if depth == 0:
                return src[i:n + 1]
    sys.exit('unbalanced ' + sig)


SIGS = ['public static boolean enabled(CampaignSavedData d)', 'public static boolean owns(CampaignSavedData d, CampaignUnit u)',
        'private static void stepOwnBuilds(ServerLevel l, CampaignSavedData d, int active)']

HEADER = '''package com.yourname.radaraddon.campaign;
import com.yourname.radaraddon.RadarAddonMod;
import com.yourname.radaraddon.ai.ground.body.*;
import com.yourname.radaraddon.ai.ground.camp.GroundCampLedger;
import com.yourname.radaraddon.ai.ground.camp.GroundCampRules;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import java.util.*;
public final class CampaignGroundTanks {
  static final GroundCampRules RULES = new GroundCampRules();
  static final Map<UUID, CampaignGroundTank> TANKS = new HashMap<>();
  static final Map<Long, CampaignGroundPlatoon> PLATOONS = new HashMap<>();
  static int turretFailsInRow, turretTrips; static long pauseUntil = Long.MIN_VALUE;
  public static int builds, deletes, binds; static long nextShip = 2495; public static boolean failBuilds;
  static String hullModel(CampaignUnit u) { return "n90m"; }
  static boolean pendingMigration(CampaignSavedData d, CampaignUnit u) { return false; }
  private static void turretFailed(CampaignSavedData d, CampaignGroundTank rt, String why) { }
  private static void deleteHull(ServerLevel l, long sid, long tel) { deletes++; }
  private static void createTac(ServerLevel l, CampaignUnit u, CampaignGroundTank rt, long sid, BlockPos tel, GroundBlueprint bp) { binds++; }
  private static boolean startBuild(ServerLevel l, CampaignSavedData d, CampaignUnit u, CampaignGroundTank rt, CampaignGroundPlatoon p) {
    GroundTankBuild b = new GroundTankBuild(); b.ship = nextShip++; b.doneAt = d.clock + 10; b.ok = !failBuilds; rt.build = b; rt.buildAt = d.clock; builds++; return true; }
  public static void step(ServerLevel l, CampaignSavedData d) { stepOwnBuilds(l, d, 0); }
  public static void reset() { TANKS.clear(); PLATOONS.clear(); builds = deletes = binds = 0; failBuilds = false; }
  public static void add(CampaignUnit u, long platoon) { CampaignGroundTank rt = new CampaignGroundTank(u.id, u.contact); rt.platoon = platoon; TANKS.put(u.id, rt);
    PLATOONS.computeIfAbsent(platoon, k -> new CampaignGroundPlatoon()).members.add(rt); }
'''

HARNESS = r'''package com.yourname.radaraddon.campaign;
import net.minecraft.server.level.ServerLevel;
public class RebuildHarness {
  static int checks; static void check(boolean ok, String w) { checks++; if (!ok) throw new AssertionError(w); }
  static CampaignSavedData run(boolean defender, double groundAi, boolean fail, int ticks) {
    CampaignGroundTanks.reset(); CampaignGroundTanks.failBuilds = fail; com.yourname.radaraddon.RadarAddonMod.LOGGER.lines.clear();
    CampaignSavedData d = new CampaignSavedData(); d.config.m.put("ground_ai", groundAi);
    CampaignUnit u = new CampaignUnit(); u.defender = defender; d.units.put(u.id, u); CampaignGroundTanks.add(u, defender ? -900003L : 12L);
    ServerLevel l = new ServerLevel();
    for (int t = 0; t < ticks; t++) { d.clock = t; com.yourname.radaraddon.ai.ground.body.GroundTankBuild.now = t; CampaignGroundTanks.step(l, d); }
    return d; }
  public static void main(String[] a) {
    var log = com.yourname.radaraddon.RadarAddonMod.LOGGER.lines;
    // 1. the 11-08 case: a town defender under ground_ai 0 (60 s of 0.05 s steps)
    CampaignSavedData d = run(true, 0, false, 1200);
    CampaignUnit u = d.units.values().iterator().next();
    check(CampaignGroundTanks.builds == 1 && CampaignGroundTanks.deletes == 0 && CampaignGroundTanks.binds == 1, "a town defender under ground_ai 0: built once, bound, never deleted (builds " + CampaignGroundTanks.builds + ", deletes " + CampaignGroundTanks.deletes + ")");
    check(u.live() && u.shipId == 2495, "it is LIVE on its first hull");
    // 2. a node tank under ground_ai 1: the same
    run(false, 1, false, 1200);
    check(CampaignGroundTanks.builds == 1 && CampaignGroundTanks.deletes == 0 && CampaignGroundTanks.binds == 1, "a node T-72 under ground_ai 1: built once");
    // 3. deleted as unwanted while its platoon stays real: backs off, never a build per step
    run(false, 0, false, 1200);
    check(CampaignGroundTanks.builds >= 1 && CampaignGroundTanks.builds <= 4 && CampaignGroundTanks.binds == 0 && CampaignGroundTanks.deletes == CampaignGroundTanks.builds,
        "unwanted builds back off: " + CampaignGroundTanks.builds + " in 60 s (was one per 0.5 s)");
    check(log.stream().filter(s -> s.contains("built but not wanted")).count() == CampaignGroundTanks.deletes && log.get(0).contains("ground_ai 0.0, town defender false"), "each one logged with why (" + log + ")");
    // 4. failed builds back off as before
    run(true, 0, true, 1200);
    check(CampaignGroundTanks.builds >= 1 && CampaignGroundTanks.builds <= 4 && CampaignGroundTanks.binds == 0 && log.stream().anyMatch(s -> s.contains("build failed")), "a failed build backs off (" + CampaignGroundTanks.builds + ")");
    // 5. Several defenders become eligible together. Never run all their street scans on one tick.
    CampaignGroundTanks.reset();
    d = new CampaignSavedData(); ServerLevel level = new ServerLevel();
    for (int i = 0; i < 3; i++) {
      CampaignUnit more = new CampaignUnit(); more.defender = true;
      d.units.put(more.id, more); CampaignGroundTanks.add(more, -80000L-i);
    }
    for (int tick=0; tick<60; tick++) {
      d.clock=tick; com.yourname.radaraddon.ai.ground.body.GroundTankBuild.now=tick;
      int prior=CampaignGroundTanks.builds;
      CampaignGroundTanks.step(level, d);
      check(CampaignGroundTanks.builds-prior<=1, "several street scans in one tick");
    }
    check(CampaignGroundTanks.binds==3 && CampaignGroundTanks.builds==3, "all defenders eventually bound");
    System.out.println("tank rebuild checks=" + checks + " PASS");
  }
}
'''

MUTANTS = {
    'old-enabled-argument': ('p != null && p.real, owns(d, u));', 'p != null && p.real, enabled(d));'),
    'no-backoff-on-delete': ('} else if (p != null && p.real && u != null && u.alive()) {', '} else if (false) {'),
    # the code as it was on 11-08 (both changes undone): the build-delete loop, one build per finished build
    'pre-fix-11-08': [('p != null && p.real, owns(d, u));', 'p != null && p.real, enabled(d));'),
                      ('} else if (p != null && p.real && u != null && u.alive()) {', '} else if (false) {')],
}


def run(tmp, tanks_src):
    src = Path(tmp) / 'src'
    if src.exists():
        shutil.rmtree(src)
    for rel, body in STUBS.items():
        p = src / rel
        p.parent.mkdir(parents=True, exist_ok=True)
        p.write_text(body, encoding='utf-8')
    camp = src / 'com/yourname/radaraddon/ai/ground/camp'
    camp.mkdir(parents=True, exist_ok=True)
    shutil.copy2(LEDGER, camp / 'GroundCampLedger.java')
    shutil.copy2(RULES, camp / 'GroundCampRules.java')
    body = '\n'.join('  ' + method(tanks_src, s) for s in SIGS)
    (src / 'com/yourname/radaraddon/campaign/CampaignGroundTanks.java').write_text(HEADER + body + '\n}\n', encoding='utf-8')
    (src / 'com/yourname/radaraddon/campaign/RebuildHarness.java').write_text(HARNESS, encoding='utf-8')
    out = Path(tmp) / 'out'
    if out.exists():
        shutil.rmtree(out)
    r = subprocess.run(['javac', '-Xmaxerrs', '100000', '-encoding', 'UTF-8', '-d', str(out)] + [str(f) for f in src.rglob('*.java')], capture_output=True, text=True)
    if r.returncode:
        return 'COMPILE ' + '\n'.join(x for x in (r.stdout + r.stderr).splitlines() if not x.startswith('Picked up'))[:3000]
    r = subprocess.run(['java', '-cp', str(out), 'com.yourname.radaraddon.campaign.RebuildHarness'], capture_output=True, text=True, timeout=120)
    if r.returncode:
        return 'FAIL ' + ' | '.join(x for x in (r.stdout + r.stderr).splitlines() if x.strip() and not x.startswith('Picked up'))[:700]
    return None


def main():
    if not shutil.which('javac'):
        sys.exit('needs a JDK')
    src = TANKS.read_text(encoding='utf-8')
    with tempfile.TemporaryDirectory() as tmp:
        res = run(tmp, src)
        if res:
            print(res)
            sys.exit(1)
        print('real source: PASS')
        survived = []
        for name, edits in MUTANTS.items():
            edits = edits if isinstance(edits, list) else [edits]
            m = src
            if any(old not in m for old, _ in edits):
                survived.append(name + ' (anchor missing)')
                continue
            for old, new in edits:
                m = m.replace(old, new, 1)
            res = run(tmp, m)
            if res is None or res.startswith('COMPILE'):
                survived.append(name + ('' if res is None else ' (does not compile: ' + res[:300] + ')'))
            else:
                print('mutant', name, 'killed:', res[:200])
        if survived:
            print('SURVIVED', survived)
            sys.exit(1)
        print('all mutants killed')


if __name__ == '__main__':
    main()
