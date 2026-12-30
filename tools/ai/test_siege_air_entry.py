#!/usr/bin/env python3
"""PL-016 (user 11-06 test: a siege IL-28 came in on the ground in the capital, among the houses of a street).

Part 1 - the real SiegeAirEntry (pure): an order is 1.5-3 km out at 220 over the town; the floor; a unit inside 1.5 km or low is put
out on its bearing and up, one already fine is left alone.
Part 2 - the real CampaignCitySiege.siegeSlot / fixedWing / groundUnder / cruiseFloor / beforeSpawn (method text taken from the
source) compiled against stubs and run: a bomber in a town street is moved out and up and logged with its AGL; helicopters and
non-siege units are untouched; the virtual cruise floor. Part 3 - the hooks: CampaignRuntime.move raises a virtual siege jet's
target to the floor, CampaignBodies.materialize calls beforeSpawn first, fly() orders fixed-wing through SiegeAirEntry.order.
Mutants must fail. Needs only a JDK.
"""
import re
import shutil
import subprocess
import sys
import tempfile
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
C = ROOT / 'src/main/java/com/yourname/radaraddon/campaign'
ENTRY = C / 'siege/SiegeAirEntry.java'
SIEGE = C / 'CampaignCitySiege.java'

STUBS = {
    'net/minecraft/world/phys/Vec3.java': '''package net.minecraft.world.phys;
public class Vec3 { public final double x, y, z; public Vec3(double x, double y, double z) { this.x = x; this.y = y; this.z = z; }
  public double lengthSqr() { return x * x + y * y + z * z; } public Vec3 normalize() { double l = Math.sqrt(lengthSqr()); return new Vec3(x / l, y / l, z / l); }
  public Vec3 scale(double s) { return new Vec3(x * s, y * s, z * s); } }''',
    'net/minecraft/world/level/levelgen/Heightmap.java': 'package net.minecraft.world.level.levelgen; public class Heightmap { public enum Types { MOTION_BLOCKING_NO_LEAVES } }',
    'net/minecraft/server/level/ServerLevel.java': '''package net.minecraft.server.level;
public class ServerLevel { public final Src src = new Src(); public final java.util.Random random = new java.util.Random(7);
  public Src getChunkSource() { return src; }
  public static class Src { public java.util.function.IntBinaryOperator height = (x, z) -> 64; public java.util.function.BiPredicate<Integer, Integer> loaded = (x, z) -> true;
    public Ch getChunkNow(int cx, int cz) { return loaded.test(cx, cz) ? new Ch(cx, cz, this) : null; } }
  public static class Ch { final int cx, cz; final Src s; Ch(int a, int b, Src s) { cx = a; cz = b; this.s = s; }
    public int getHeight(net.minecraft.world.level.levelgen.Heightmap.Types t, int x, int z) { return s.height.applyAsInt(cx * 16 + x, cz * 16 + z); } } }''',
    'com/yourname/radaraddon/RadarAddonMod.java': '''package com.yourname.radaraddon;
public class RadarAddonMod { public static final Log LOGGER = new Log();
  public static class Log { public final java.util.List<String> lines = new java.util.ArrayList<>();
    public void info(String f, Object... a) { StringBuilder b = new StringBuilder(); int i = 0, k; String r = f; while ((k = r.indexOf("{}")) >= 0) { b.append(r, 0, k).append(i < a.length ? a[i++] : "{}"); r = r.substring(k + 2); } lines.add(b.append(r).toString()); } } }''',
    'com/yourname/radaraddon/campaign/CampaignKind.java': '''package com.yourname.radaraddon.campaign;
public enum CampaignKind { FIGHTER(14), BOMBER(10), HELI(6), SHIP(4); public final double speed; CampaignKind(double s) { speed = s; } }''',
    'com/yourname/radaraddon/campaign/CampaignUnit.java': '''package com.yourname.radaraddon.campaign;
public class CampaignUnit { public int group; public CampaignKind kind; public net.minecraft.world.phys.Vec3 pos, vel = new net.minecraft.world.phys.Vec3(0, 0, 0);
  public int contact = 42, spawnFails; public long spawnHoldUntil = -1; public String blueprint = "default:il-28bomb"; }''',
    'com/yourname/radaraddon/campaign/CampaignCityData.java': '''package com.yourname.radaraddon.campaign;
public class CampaignCityData { public int[] state = new int[24], x = new int[24], ey = new int[24], z = new int[24];
  public static final CampaignCityData D = new CampaignCityData(); public static CampaignCityData get(net.minecraft.server.level.ServerLevel l) { return D; } }''',
}


def method(src, sig):
    i = src.find(sig)
    if i < 0:
        sys.exit('method not found: ' + sig)
    j = src.rfind('\n    /**', 0, i)
    k = src.find('{', i)
    depth = 0
    for n in range(k, len(src)):
        if src[n] == '{':
            depth += 1
        elif src[n] == '}':
            depth -= 1
            if depth == 0:
                return src[j if j > 0 and i - j < 1500 else i:n + 1]
    sys.exit('unbalanced: ' + sig)


SIGS = ['static int siegeSlot(CampaignUnit u)', 'static boolean fixedWing(CampaignUnit u)', 'private static double groundUnder(ServerLevel l, double x, double z)',
        'static double cruiseFloor(ServerLevel l, CampaignUnit u)', 'static void beforeSpawn(ServerLevel l, CampaignUnit u)']

HARNESS = r'''package com.yourname.radaraddon.campaign;
import com.yourname.radaraddon.campaign.siege.SiegeAirEntry;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.phys.Vec3;
public class AirEntryTest {
  static int checks; static void check(boolean ok, String w) { checks++; if (!ok) throw new AssertionError(w); }
  public static void main(String[] a) {
    // ---- part 1: SiegeAirEntry ----
    check(SiegeAirEntry.OUT_MIN == 1500 && SiegeAirEntry.OUT_MAX == 3000 && SiegeAirEntry.AGL >= 200 && SiegeAirEntry.AGL_MIN == 200, "1.5-3 km out, 200+ up");
    for (double r : new double[]{0, .3, .999}) for (double ang = 0; ang < 6.3; ang += .7) {
      double[] o = SiegeAirEntry.order(500, -784, 70, ang, r); double h = Math.hypot(o[0] - 500, o[2] + 784);
      check(h >= 1500 - 1e-6 && h <= 3000 + 1e-6 && o[1] == 70 + SiegeAirEntry.AGL, "an order: 1.5-3 km out at AGL over the town (" + h + ")"); }
    check(SiegeAirEntry.floor(70, Double.NaN) == 290 && SiegeAirEntry.floor(70, 150) == 350 && SiegeAirEntry.floor(70, 60) == 290, "the floor: town + 220, and 200 over higher ground");
    double[] in = SiegeAirEntry.place(500, -784, 70, 520, 72, -780, 70, .5);
    double h = Math.hypot(in[0] - 500, in[2] + 784);
    check(h >= 1500 && h <= 3000 && in[1] >= 290, "a bomber in a town street goes out and up (" + h + ", " + in[1] + ")");
    check(in[0] > 500 && Math.abs((in[2] + 784) / (in[0] - 500) - 4.0 / 20) < 1e-6, "on its own bearing from the centre");
    double[] mid = SiegeAirEntry.place(0, 0, 70, 0, 400, 0, Double.NaN, 0);
    check(Math.hypot(mid[0], mid[2]) == 1500 && mid[1] == 400, "straight over the centre: out on bearing 0, height kept when already high");
    double[] fine = SiegeAirEntry.place(0, 0, 70, 2000, 300, 0, 80, .9);
    check(fine[0] == 2000 && fine[1] == 300 && fine[2] == 0 && !SiegeAirEntry.misplaced(0, 0, 70, 2000, 300, 0, 80), "out and high enough: left alone");
    double[] low = SiegeAirEntry.place(0, 0, 70, 2000, 120, 0, 90, .9);
    check(low[0] == 2000 && low[1] == 290 && SiegeAirEntry.misplaced(0, 0, 70, 2000, 120, 0, 90), "out but low: only raised");
    check(SiegeAirEntry.place(0, 0, 70, 2000, 300, 0, 150, 0)[1] == 350, "over a hill: 200 over the hill");
    check(SiegeAirEntry.misplaced(0, 0, 70, 1400, 900, 0, Double.NaN), "inside 1.5 km at any height: moved");

    // ---- part 2: the real CampaignCitySiege methods ----
    ServerLevel l = new ServerLevel(); CampaignCityData cd = CampaignCityData.D; cd.x[1] = 500; cd.z[1] = -784; cd.ey[1] = 70;
    l.src.height = (x, z) -> Math.abs(x - 500) < 300 && Math.abs(z + 784) < 300 ? 78 : 64;   // the town's houses
    CampaignUnit b = new CampaignUnit(); b.kind = CampaignKind.BOMBER; b.group = -(900000 + 1); b.pos = new Vec3(520, 72, -780);
    check(CampaignCitySiege.siegeSlot(b) == 1 && CampaignCitySiege.fixedWing(b), "a town's siege bomber");
    var log = com.yourname.radaraddon.RadarAddonMod.LOGGER.lines;
    CampaignCitySiege.beforeSpawn(l, b);
    double bh = Math.hypot(b.pos.x - 500.5, b.pos.z + 783.5);
    check(bh >= 1500 && bh <= 3000 && b.pos.y >= 70 + SiegeAirEntry.AGL && b.pos.y - 64 >= 200, "the bomber in the street is made out of town, 200+ up (" + bh + ", " + b.pos.y + ")");
    check(b.vel.x * (500.5 - b.pos.x) + b.vel.z * (-783.5 - b.pos.z) > 0 && Math.abs(Math.sqrt(b.vel.lengthSqr()) - CampaignKind.BOMBER.speed) < 1e-6, "flying in toward the town");
    check(log.size() == 2 && log.get(0).contains("moved out and up") && log.get(1).contains("hull at") && log.get(1).matches(".*AGL \\d+$"), "two lines: moved, and where with its AGL (" + log + ")");
    long agl = Long.parseLong(log.get(1).replaceAll(".*AGL ", ""));
    check(agl >= 200, "the logged AGL is 200+ (" + agl + ")");
    log.clear(); Vec3 was = b.pos; CampaignCitySiege.beforeSpawn(l, b);
    check(b.pos == was && log.size() == 1 && log.get(0).contains("hull at"), "already well placed: not moved, only logged");
    log.clear(); b.spawnHoldUntil = 100; CampaignCitySiege.beforeSpawn(l, b);
    check(log.isEmpty(), "not logged again on every retry while its chunks load");
    l.src.loaded = (x, z) -> false; b.spawnHoldUntil = -1; log.clear(); CampaignCitySiege.beforeSpawn(l, b);
    check(log.size() == 1 && log.get(0).contains("ground not loaded"), "ground not loaded: AGL unknown, height over the town said instead");
    l.src.loaded = (x, z) -> true;
    CampaignUnit j = new CampaignUnit(); j.kind = CampaignKind.FIGHTER; j.group = -(900000 + 1); j.pos = new Vec3(600, 90, -700);
    CampaignCitySiege.beforeSpawn(l, j);
    check(Math.hypot(j.pos.x - 500.5, j.pos.z + 783.5) >= 1500 && j.pos.y >= 290, "an attack jet the same");
    CampaignUnit hel = new CampaignUnit(); hel.kind = CampaignKind.HELI; hel.group = -(900000 + 1); hel.pos = new Vec3(520, 120, -780);
    log.clear(); CampaignCitySiege.beforeSpawn(l, hel);
    check(hel.pos.x == 520 && hel.pos.y == 120 && log.isEmpty() && !CampaignCitySiege.fixedWing(hel) && Double.isNaN(CampaignCitySiege.cruiseFloor(l, hel)), "helicopters untouched");
    CampaignUnit other = new CampaignUnit(); other.kind = CampaignKind.BOMBER; other.group = -5; other.pos = new Vec3(520, 72, -780);
    CampaignCitySiege.beforeSpawn(l, other);
    check(other.pos.y == 72 && CampaignCitySiege.siegeSlot(other) < 0 && Double.isNaN(CampaignCitySiege.cruiseFloor(l, other)), "a campaign bomber that is not a town's: untouched");
    CampaignUnit far = new CampaignUnit(); far.kind = CampaignKind.BOMBER; far.group = -(900000 + 1); far.pos = new Vec3(500, 200, 1500);
    check(CampaignCitySiege.cruiseFloor(l, far) == 290, "the virtual floor: town + 220");
    l.src.height = (x, z) -> 150; check(CampaignCitySiege.cruiseFloor(l, far) == 351, "over a hill: 200 over it");
    System.out.println("SiegeAirEntry + CampaignCitySiege air entry checks=" + checks + " PASS");
  }
}
'''

MUTANTS = {
    'out-1000': (ENTRY, 'OUT_MIN = 1500, OUT_MAX', 'OUT_MIN = 1000, OUT_MAX'),
    'agl-50': (ENTRY, 'AGL = 220;', 'AGL = 50;'),
    'floor-ignores-hill': (ENTRY, 'return Double.isNaN(groundUnder) ? f : Math.max(f, groundUnder + AGL_MIN);', 'return f;'),
    'place-not-out': (ENTRY, 'if (h < OUT_MIN) {', 'if (false) {'),
    'place-not-up': (ENTRY, 'return new double[]{x, Math.max(py, floor(townGround, under)), z};', 'return new double[]{x, py, z};'),
    'misplaced-height-only': (ENTRY, 'return Math.hypot(px - cx, pz - cz) < OUT_MIN || py < floor(townGround, groundUnder);', 'return py < floor(townGround, groundUnder);'),
    'siege-helis-too': (SIEGE, 'return (u.kind == CampaignKind.FIGHTER || u.kind == CampaignKind.BOMBER) && siegeSlot(u) >= 0;', 'return siegeSlot(u) >= 0;'),
    'any-group': (SIEGE, 'return s >= 0 && s < 1000 ? (int) s : -1;', 'return (int) Math.floorMod(s, 24);'),
    'no-move': (SIEGE, '            u.pos = new Vec3(p[0], p[1], p[2]);\n', ''),
    'no-log': (SIEGE, 'if (u.spawnFails > 0 || u.spawnHoldUntil >= 0) return;', 'if (true) return;'),
    'log-every-retry': (SIEGE, 'if (u.spawnFails > 0 || u.spawnHoldUntil >= 0) return;', ''),
}


def javac():
    j = shutil.which('javac')
    if not j:
        sys.exit('needs a JDK')
    return j


def run(entry_src, siege_src, tmp):
    src = Path(tmp) / 'src'
    if src.exists():
        shutil.rmtree(src)
    for rel, body in STUBS.items():
        p = src / rel
        p.parent.mkdir(parents=True, exist_ok=True)
        p.write_text(body, encoding='utf-8')
    p = src / 'com/yourname/radaraddon/campaign/siege/SiegeAirEntry.java'
    p.parent.mkdir(parents=True, exist_ok=True)
    p.write_text(entry_src, encoding='utf-8')
    body = '\n'.join(method(siege_src, s) for s in SIGS)
    (src / 'com/yourname/radaraddon/campaign/CampaignCitySiege.java').write_text(
        'package com.yourname.radaraddon.campaign;\nimport com.yourname.radaraddon.RadarAddonMod;\nimport com.yourname.radaraddon.campaign.siege.SiegeAirEntry;\n'
        'import net.minecraft.server.level.ServerLevel;\nimport net.minecraft.world.level.levelgen.Heightmap;\nimport net.minecraft.world.phys.Vec3;\n'
        'public final class CampaignCitySiege {\n    static final int GROUP_BASE = 900000;\n' + body + '\n}\n', encoding='utf-8')
    (src / 'com/yourname/radaraddon/campaign/AirEntryTest.java').write_text(HARNESS, encoding='utf-8')
    out = Path(tmp) / 'out'
    if out.exists():
        shutil.rmtree(out)
    r = subprocess.run([javac(), '-Xmaxerrs', '100000', '-encoding', 'UTF-8', '-d', str(out)] + [str(f) for f in src.rglob('*.java')], capture_output=True, text=True)
    if r.returncode:
        return 'COMPILE ' + '\n'.join(x for x in (r.stdout + r.stderr).splitlines() if not x.startswith('Picked up'))
    r = subprocess.run([str(Path(javac()).with_name('java')), '-cp', str(out), 'com.yourname.radaraddon.campaign.AirEntryTest'], capture_output=True, text=True, timeout=60)
    if r.returncode:
        return 'FAIL ' + ' | '.join(x for x in (r.stdout + r.stderr).splitlines() if x.strip() and not x.startswith('Picked up'))[:500]
    return None


def hooks():
    rt = (C / 'CampaignRuntime.java').read_text(encoding='utf-8')
    bo = (C / 'CampaignBodies.java').read_text(encoding='utf-8')
    si = SIEGE.read_text(encoding='utf-8')
    bad = []
    mv = rt[rt.find('static void move(ServerLevel l,CampaignSavedData d,CampaignUnit u)'):]
    mv = mv[:mv.find('\n    }\n')]
    hook = '{double floor=CampaignCitySiege.cruiseFloor(l,u);if(!Double.isNaN(floor)&&target.y<floor)target=new Vec3(target.x,floor,target.z);}'
    if hook not in mv or mv.find(hook) > mv.find('Vec3 desired=target.subtract(u.pos)'):
        bad.append('CampaignRuntime.move: a virtual siege jet/bomber is not held at its cruise floor before it steers')
    ma = bo[bo.find('private static boolean materialize('):]
    if not re.match(r'private static boolean materialize\(ServerLevel l,CampaignSavedData d,CampaignUnit u,boolean mate\)\{\s*CampaignCitySiege\.beforeSpawn\(l,u\);', ma):
        bad.append('CampaignBodies.materialize: beforeSpawn is not its first step (before the chunk lease and the spawn)')
    if 'fly(l,d,cd,slot,type,c,false);' not in si or 'fly(l,d,cd,slot,JET,center,true);' not in si:
        bad.append('Both city air orders must delegate to the shared entry routine')
    fl = si[si.find('private static void fly(ServerLevel l, CampaignSavedData d, CampaignCityData cd, int slot, int type, Vec3 c,boolean cap)'):]
    fl = fl[:fl.find('\n    }\n')]
    if 'SiegeAirEntry.order(c.x, c.z, base, a, l.random.nextDouble())' not in fl or 'if (k == CampaignKind.HELI)' not in fl:
        bad.append('fly(): fixed-wing orders are not placed by SiegeAirEntry.order')
    return bad


def main():
    entry = ENTRY.read_text(encoding='utf-8')
    siege = SIEGE.read_text(encoding='utf-8')
    with tempfile.TemporaryDirectory() as tmp:
        res = run(entry, siege, tmp)
        if res:
            print(res)
            sys.exit(1)
        print('real sources: PASS')
        bad = hooks()
        for b in bad:
            print('FAIL', b)
        if bad:
            sys.exit(1)
        print('hooks: PASS')
        survived = []
        for name, (f, old, new) in MUTANTS.items():
            e, s = entry, siege
            text = e if f == ENTRY else s
            if old not in text:
                survived.append(name + ' (anchor missing)')
                continue
            if f == ENTRY:
                e = e.replace(old, new, 1)
            else:
                s = s.replace(old, new, 1)
            res = run(e, s, tmp)
            if res is None:
                survived.append(name)
            elif res.startswith('COMPILE'):
                survived.append(name + ' (does not compile)')
            else:
                print('mutant', name, 'killed')
        if survived:
            print('SURVIVED', survived)
            sys.exit(1)
        print('all mutants killed')


if __name__ == '__main__':
    main()
