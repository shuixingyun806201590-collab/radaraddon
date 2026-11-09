#!/usr/bin/env python3
"""PL-016 11-09 (user: "我没看到任何直升机 AI 和飞机 AI 来帮忙"; the 11-08 log had five "director gun-heli x1" orders and not one line
after them). Part 1 - the real SiegeAirTrace (pure): one line per step (real, back to virtual, task, gone) and, while virtual, a wait
line every 20 s saying where it stands against the spawn window. Part 2 - the real CampaignCitySiege.fly / airTrace / siegeSlot
(method text from the source) against stubs: an order with every node down still flies (the nearest node of any is its home; before,
the order vanished silently), each order is logged, and a unit's life shows as lines (ordered, still virtual, is real, task change,
shot down) and its trace entry is dropped when it is gone. Mutants must fail. Needs only a JDK.
"""
import shutil
import subprocess
import sys
import tempfile
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
C = ROOT / 'src/main/java/com/yourname/radaraddon/campaign'
TRACE = C / 'siege/SiegeAirTrace.java'
STATE = C / 'siege/SiegeAirState.java'
SIEGE = C / 'CampaignCitySiege.java'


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


STUBS = {
    'net/minecraft/world/phys/Vec3.java': '''package net.minecraft.world.phys;
public class Vec3 { public final double x, y, z; public Vec3(double x, double y, double z) { this.x = x; this.y = y; this.z = z; }
  public double lengthSqr() { return x * x + y * y + z * z; } public Vec3 normalize() { double l = Math.sqrt(lengthSqr()); return new Vec3(x / l, y / l, z / l); } public Vec3 scale(double s) { return new Vec3(x * s, y * s, z * s); } }''',
    'net/minecraft/server/level/ServerLevel.java': 'package net.minecraft.server.level; public class ServerLevel { public final java.util.Random random = new java.util.Random(3); }',
    'net/minecraft/server/level/ServerPlayer.java': '''package net.minecraft.server.level;
public class ServerPlayer { final java.util.UUID id = java.util.UUID.randomUUID(); public java.util.UUID getUUID() { return id; }
  public com.mojang.authlib.GameProfile getGameProfile() { return new com.mojang.authlib.GameProfile(id, "Steve"); } }''',
    'com/mojang/authlib/GameProfile.java': 'package com.mojang.authlib; public class GameProfile { final String n; public GameProfile(java.util.UUID u, String n) { this.n = n; } public String getName() { return n; } }',
    'com/yourname/radaraddon/RadarAddonMod.java': '''package com.yourname.radaraddon;
public class RadarAddonMod { public static final Log LOGGER = new Log();
  public static class Log { public final java.util.List<String> lines = new java.util.ArrayList<>();
    void put(String f, Object... a) { StringBuilder b = new StringBuilder(); int i = 0, k; String r = f; while ((k = r.indexOf("{}")) >= 0) { b.append(r, 0, k).append(i < a.length ? a[i++] : "{}"); r = r.substring(k + 2); } lines.add(b.append(r).toString()); }
    public void info(String f, Object... a) { put(f, a); } public void warn(String f, Object... a) { put(f, a); } } }''',
    'com/yourname/radaraddon/campaign/CampaignKind.java': 'package com.yourname.radaraddon.campaign; public enum CampaignKind { FIGHTER(14), BOMBER(10), HELI(6); public final double speed; CampaignKind(double s) { speed = s; } public boolean mobile() { return true; } }',
    'com/yourname/radaraddon/campaign/CampaignNode.java': '''package com.yourname.radaraddon.campaign;
public class CampaignNode { public int id; public boolean disabled, nuked; public net.minecraft.world.phys.Vec3 pos; public CampaignNode(int id, double x, double z, boolean down) { this.id = id; pos = new net.minecraft.world.phys.Vec3(x, 64, z); disabled = down; } }''',
    'com/yourname/radaraddon/campaign/CampaignUnit.java': '''package com.yourname.radaraddon.campaign;
public class CampaignUnit { public final java.util.UUID id = java.util.UUID.randomUUID(); public int group, node, battleNode, contact = 77; public long shipId, lastSeen; public CampaignKind kind;
  public net.minecraft.world.phys.Vec3 pos, vel, lastKnown; public java.util.UUID hostile; public boolean reinforcement, destroyed, retired; public String blueprint = "", task = "PATROL", representation = "VIRTUAL", diagnostic = "";
  public boolean alive() { return !destroyed && !retired; } }''',
    'com/yourname/radaraddon/campaign/CampaignSavedData.java': '''package com.yourname.radaraddon.campaign;
public class CampaignSavedData { public long clock; public String spawnWhy = ""; public final java.util.Map<Integer, CampaignNode> nodes = new java.util.LinkedHashMap<>();
  public final java.util.Map<java.util.UUID, CampaignUnit> units = new java.util.LinkedHashMap<>(); public void setDirty() { } }''',
    'com/yourname/radaraddon/campaign/CampaignCityData.java': 'package com.yourname.radaraddon.campaign; public class CampaignCityData { public int[] x = new int[24], ey = new int[24], z = new int[24]; }',
    'com/yourname/radaraddon/campaign/CampaignFront.java': 'package com.yourname.radaraddon.campaign; public class CampaignFront { static final double ENTRY_R = 1500; static double flat(net.minecraft.world.phys.Vec3 a, net.minecraft.world.phys.Vec3 b) { return Math.hypot(a.x - b.x, a.z - b.z); } }',
    'com/yourname/radaraddon/campaign/CampaignSiege.java': '''package com.yourname.radaraddon.campaign;
public class CampaignSiege { static final CampaignKind[] KIND = {CampaignKind.FIGHTER, CampaignKind.FIGHTER, CampaignKind.HELI, CampaignKind.HELI, CampaignKind.BOMBER}; static String blueprint(int t, int c) { return "default:rseji-AGM"; } }''',
    'com/yourname/radaraddon/campaign/CampaignShell.java': 'package com.yourname.radaraddon.campaign; public class CampaignShell { static double spawnRange(CampaignSavedData d, CampaignKind k) { return 1800; } }',
    'com/yourname/radaraddon/campaign/CampaignRuntime.java': '''package com.yourname.radaraddon.campaign;
public class CampaignRuntime { static final double SPAWN_MIN_AIR = 500, HELI_ALT = 90; public static double NEAR = 3000;
  static CampaignUnit newUnit(CampaignSavedData d, CampaignNode n, CampaignKind k, net.minecraft.world.phys.Vec3 p) { CampaignUnit u = new CampaignUnit(); u.node = n.id; u.kind = k; u.pos = p; d.units.put(u.id, u); return u; }
  public static double near(net.minecraft.server.level.ServerLevel l, net.minecraft.world.phys.Vec3 p) { return NEAR; } }''',
    'com/yourname/radaraddon/campaign/siege/SiegeAirEntry.java': 'package com.yourname.radaraddon.campaign.siege; public class SiegeAirEntry { public static double[] order(double cx, double cz, double g, double a, double r) { return new double[]{cx + 2000, g + 220, cz}; } }',
}

SIGS = ['private static void fly(ServerLevel l, CampaignSavedData d, CampaignCityData cd, int slot, int type, ServerPlayer target)',
        'private static void airTrace(ServerLevel l, CampaignSavedData d, int slot)', 'static int siegeSlot(CampaignUnit u)', 'static int group(int slot)',
        'private static Vec3 centre(CampaignCityData cd, int slot)']

HARNESS = r'''package com.yourname.radaraddon.campaign;
import com.yourname.radaraddon.campaign.siege.*;
import net.minecraft.server.level.*;
public class AirTraceHarness {
  static int checks; static void check(boolean ok, String w) { checks++; if (!ok) throw new AssertionError(w); }
  public static void main(String[] a) {
    // ---- part 1: SiegeAirTrace ----
    SiegeAirState s = new SiegeAirState();
    check(SiegeAirTrace.step(s, "VIRTUAL", "REINFORCE", true, 3000, 1800, 500, "") == null, "the first second: nothing new (the order line said it)");
    String w = null; for (int i = 0; i < SiegeAirTrace.WAIT_EVERY; i++) { String x = SiegeAirTrace.step(s, "VIRTUAL", "REINFORCE", true, 3000, 1800, 500, "spawns: 实体上限 6/6"); if (x != null) w = x; }
    check(w != null && w.startsWith("still virtual: 3000 m") && w.contains("within 1800") && w.endsWith("spawns: 实体上限 6/6"), "a wait line every 20 s, with distance and the spawn reason (" + w + ")");
    check(SiegeAirTrace.where(1200, 1800, 500).endsWith("inside the spawn window") && SiegeAirTrace.where(300, 1800, 500).contains("never made within 500")
        && SiegeAirTrace.where(Double.POSITIVE_INFINITY, 1800, 500).equals("no player in the world"), "where it stands against the window");
    check("hull being made".equals(SiegeAirTrace.step(s, "MATERIALIZING", "REINFORCE", true, 1200, 1800, 500, "")), "hull being made");
    check("is real".equals(SiegeAirTrace.step(s, "LIVE", "REINFORCE", true, 1200, 1800, 500, "")), "is real");
    check("task REINFORCE -> ENGAGE".equals(SiegeAirTrace.step(s, "LIVE", "ENGAGE", true, 900, 1800, 500, "")), "task change");
    for (int i = 0; i < 60; i++) check(SiegeAirTrace.step(s, "LIVE", "ENGAGE", true, 900, 1800, 500, "") == null, "a real unit is quiet while nothing changes");
    check(SiegeAirTrace.step(s, "VIRTUAL", "ENGAGE", true, 2600, 1800, 500, "far_wait").equals("back to virtual - far_wait"), "torn down, with why");
    check(SiegeAirTrace.step(s, "VIRTUAL", "ENGAGE", false, 2600, 1800, 500, "shot down").equals("gone (shot down)") && SiegeAirTrace.step(s, "VIRTUAL", "ENGAGE", false, 0, 0, 0, "") == null, "gone once");

    // ---- part 2: the real fly / airTrace ----
    var log = com.yourname.radaraddon.RadarAddonMod.LOGGER.lines;
    ServerLevel l = new ServerLevel(); CampaignSavedData d = new CampaignSavedData(); CampaignCityData cd = new CampaignCityData();
    cd.x[3] = 8640; cd.z[3] = 3276; cd.ey[3] = 80; ServerPlayer p = new ServerPlayer();
    d.nodes.put(5, new CampaignNode(5, 8000, 3000, true)); d.nodes.put(9, new CampaignNode(9, 20000, 3000, true));   // every node down (late campaign, the capital)
    CampaignCitySiege.flyForTest(l, d, cd, 3, 2, p);
    check(d.units.size() == 1, "with every node down the gun-heli still flies (before: dropped without a word)");
    CampaignUnit u = d.units.values().iterator().next();
    check(u.node == 5 && u.task.equals("REINFORCE") && CampaignCitySiege.siegeSlot(u) == 3, "home: the nearest node of any; reinforcing town 3");
    check(log.size() == 1 && log.get(0).contains("[Siege] town 3 air HELI 77") && log.get(0).contains("ordered: virtual at") && log.get(0).contains("home node 5 (down: none standing)") && log.get(0).contains("after player Steve"), "the order is logged (" + log + ")");
    d.nodes.put(6, new CampaignNode(6, 9000, 3000, false)); log.clear();
    CampaignCitySiege.flyForTest(l, d, cd, 3, 2, p);
    CampaignUnit u2 = null; for (CampaignUnit x : d.units.values()) if (x != u) u2 = x;
    check(u2.node == 6 && !log.get(0).contains("down"), "a standing node is preferred");
    d.nodes.clear(); log.clear(); int before = d.units.size(); CampaignCitySiege.flyForTest(l, d, cd, 3, 2, p);
    check(d.units.size() == before && log.size() == 1 && log.get(0).contains("dropped: the campaign has no node"), "no node at all: dropped, and said");
    // its life in the log
    d.units.remove(u2.id); log.clear(); d.spawnWhy = "实体上限 6/6";
    for (int t = 0; t < 21; t++) CampaignCitySiege.airTraceForTest(l, d, 3);
    check(log.size() == 2 && log.get(0).contains("gone (removed from the campaign)"), "a unit taken out of the campaign is said gone (" + log + ")");
    check(log.get(1).contains("HELI 77: still virtual: 3000 m") && log.get(1).contains("实体上限 6/6"), "while virtual: why, every 20 s (" + log + ")");
    log.clear(); u.representation = "LIVE"; u.shipId = 2701; CampaignCitySiege.airTraceForTest(l, d, 3);
    check(log.size() == 1 && log.get(0).contains("ship 2701: is real at"), "becomes real: said with its ship");
    log.clear(); u.task = "ENGAGE"; CampaignCitySiege.airTraceForTest(l, d, 3);
    check(log.size() == 1 && log.get(0).contains("task REINFORCE -> ENGAGE"), "task change said");
    log.clear(); u.destroyed = true; CampaignCitySiege.airTraceForTest(l, d, 3); CampaignCitySiege.airTraceForTest(l, d, 3);
    check(log.size() == 1 && log.get(0).contains("gone (shot down)"), "shot down: said once, then forgotten");
    System.out.println("siege air trace checks=" + checks + " PASS");
  }
}
'''

MUTANTS = {
    'old-node-rule': (SIEGE, '        if (from == null) from = any;\n', ''),
    'order-not-logged': (SIEGE, 'RadarAddonMod.LOGGER.info("[Siege] town {} air {} {} ({}) ordered:', 'if (false) RadarAddonMod.LOGGER.info("[Siege] town {} air {} {} ({}) ordered:'),
    'trace-not-tracked': (SIEGE, '        AIR.put(u.id, new SiegeAirState());\n', ''),
    'no-wait-lines': (TRACE, '} else if (rep.equals("VIRTUAL") && ++s.waited >= WAIT_EVERY) {', '} else if (false) {'),
    'gone-every-second': (TRACE, '            if (s.alive) line = "gone', '            line = "gone'),
    'no-spawn-reason': (SIEGE, 'why = (why.isEmpty() ? "" : why + "; ") + "spawns: " + d.spawnWhy;', 'why = why;'),
}


def run(tmp, files):
    src = Path(tmp) / 'src'
    if src.exists():
        shutil.rmtree(src)
    for rel, body in STUBS.items():
        p = src / rel
        p.parent.mkdir(parents=True, exist_ok=True)
        p.write_text(body, encoding='utf-8')
    sd = src / 'com/yourname/radaraddon/campaign/siege'
    (sd / 'SiegeAirTrace.java').write_text(files[TRACE], encoding='utf-8')
    (sd / 'SiegeAirState.java').write_text(files[STATE], encoding='utf-8')
    body = '\n'.join(method(files[SIEGE], s) for s in SIGS)
    body = body.replace('private static void fly(', 'static void fly(')
    i = files[SIEGE].find('private static final Map<UUID, SiegeAirState> AIR')
    air_decl = files[SIEGE][i:files[SIEGE].find(';', i) + 1]
    (src / 'com/yourname/radaraddon/campaign/CampaignCitySiege.java').write_text(
        'package com.yourname.radaraddon.campaign;\nimport com.yourname.radaraddon.RadarAddonMod;\nimport com.yourname.radaraddon.campaign.siege.*;\n'
        'import net.minecraft.server.level.*;\nimport net.minecraft.world.phys.Vec3;\nimport java.util.*;\n'
        'public final class CampaignCitySiege {\n  static final int GROUP_BASE = 900000;\n  ' + air_decl + '\n' + body +
        '\n  static void flyForTest(ServerLevel l, CampaignSavedData d, CampaignCityData cd, int slot, int type, ServerPlayer p) { fly(l, d, cd, slot, type, p); }'
        '\n  static void airTraceForTest(ServerLevel l, CampaignSavedData d, int slot) { airTrace(l, d, slot); }\n}\n', encoding='utf-8')
    (src / 'com/yourname/radaraddon/campaign/AirTraceHarness.java').write_text(HARNESS, encoding='utf-8')
    out = Path(tmp) / 'out'
    if out.exists():
        shutil.rmtree(out)
    r = subprocess.run(['javac', '-Xmaxerrs', '100000', '-encoding', 'UTF-8', '-d', str(out)] + [str(f) for f in src.rglob('*.java')], capture_output=True, text=True)
    if r.returncode:
        return 'COMPILE ' + '\n'.join(x for x in (r.stdout + r.stderr).splitlines() if not x.startswith('Picked up'))[:3000]
    r = subprocess.run(['java', '-cp', str(out), 'com.yourname.radaraddon.campaign.AirTraceHarness'], capture_output=True, text=True, timeout=60)
    return None if r.returncode == 0 else 'FAIL ' + ' | '.join(x for x in (r.stdout + r.stderr).splitlines() if x.strip() and not x.startswith('Picked up'))[:600]


def main():
    files = {f: f.read_text(encoding='utf-8') for f in (TRACE, STATE, SIEGE)}
    hook = 'steer(l, d, slot, c, inTown);\n        airTrace(l, d, slot);'
    if hook not in files[SIEGE]:
        print('FAIL airTrace is not run once a second after steer')
        sys.exit(1)
    with tempfile.TemporaryDirectory() as tmp:
        res = run(tmp, files)
        if res:
            print(res)
            sys.exit(1)
        print('real sources: PASS')
        survived = []
        for name, (f, old, new) in MUTANTS.items():
            if old not in files[f]:
                survived.append(name + ' (anchor missing)')
                continue
            m = dict(files)
            m[f] = files[f].replace(old, new, 1)
            res = run(tmp, m)
            if res is None or res.startswith('COMPILE'):
                survived.append(name + ('' if res is None else ' (does not compile)'))
            else:
                print('mutant', name, 'killed')
        if survived:
            print('SURVIVED', survived)
            sys.exit(1)
        print('all mutants killed')


if __name__ == '__main__':
    main()
