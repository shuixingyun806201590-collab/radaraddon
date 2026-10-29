"""SH-1 / SH-2 ship AI (user 10-27: "关于船的ai 目前taov的船ai很愚蠢基本什么都不会 需要你来做新的ai船控制系统"; "只做只接管战役里面的船";
"全部虚空弹"; "选目标+保持距离侧舷对敌, 舰队编队, 避陆地浅水+受损撤退"; "原版的taov是依靠一堆ai块来实现的 你能不能集成成一个方块").

- Pure core compiled alone with the SH-NAV core (ShipPlanner, ShipNavDrive, ShipFleet + data classes, ShipHelmModel, TacV, ai/ship/nav).
- Closed loop through the real navigation path (ShipNavDrive: A* routes, follower, guard) with ShipHelmModel.xgetl() (TAOV's helm law, 20 Hz, 3 physics steps a tick): close in pointing at the target, then beam-on
  inside the band (still, moving, crossing, head-on, too close), retreat home when hurt, patrol near home without a target, weapons only in
  their windows at their gaps, a fleet holds its wedge, never NaN.
- Wiring (source contracts): TaovHelmBridge writes before it mutes and leases as SHIP, expiry restores the navigator, the campaign hands
  every warship to ShipDriver and the old brains stand down, the rounds are virtual and tagged, the ship_ai_core block drives the same helm
  law (VsHelmInducer constants = ShipHelmModel), no lambdas on the tick path.
"""
import json
import math
import os
import re
import shutil
import subprocess
import sys
import tempfile
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
JAVA = ROOT / "src/main/java"
SRC = JAVA / "com/yourname/radaraddon"
RES = ROOT / "src/main/resources"
PASS = FAIL = 0


def check(ok, what):
    global PASS, FAIL
    if ok:
        PASS += 1
        print("PASS", what)
    else:
        FAIL += 1
        print("FAIL", what)


def javac():
    home = os.environ.get("JAVA_HOME")
    for cand in ([Path(home) / "bin"] if home else []) + [Path(p).parent for p in filter(None, [shutil.which("javac")])]:
        for exe in ("javac", "javac.exe"):
            if (cand / exe).exists():
                return cand / exe, cand / exe.replace("javac", "java")
    return None, None


def read(rel):
    return (SRC / rel).read_text(encoding="utf-8")


PURE = ["ai/tac/TacV.java", "ai/ship/ShipHelmModel.java", "ai/ship/ShipMode.java", "ai/ship/ShipOrder.java", "ai/ship/ShipRoe.java", "ai/ship/ShipLoadout.java", "ai/ship/ShipPicture.java",
        "ai/ship/ShipMemory.java", "ai/ship/ShipCommand.java", "ai/ship/ShipPlanner.java", "ai/ship/ShipNavDrive.java", "ai/ship/ShipFleet.java"]
NAV = sorted(str(p.relative_to(SRC)).replace("\\", "/") for p in (SRC / "ai/ship/nav").glob("*.java"))

HARNESS = r"""
import com.yourname.radaraddon.ai.ship.*;
import com.yourname.radaraddon.ai.ship.nav.*;
import com.yourname.radaraddon.ai.tac.TacV;
import java.util.*;

/** Open sea 40 m deep everywhere (sea level 63). */
class Deep implements ShipDepthSource {
  public double floorY(int x, int z) { return 23; }
}

public class ShipAiSim {
  static String num(double v) { return Double.isFinite(v) ? String.format(Locale.ROOT, "%.4f", v) : "null"; }
  static double wrap(double a) { return Math.atan2(Math.sin(a), Math.cos(a)); }

  /** One hull against one target through the real navigation path (ShipNavDrive: routes, follower, guard). */
  static void duel(String name, double tx, double tz, double tvx, double tvz, double hp, boolean target, boolean ship, boolean air,
                   double ax, double az, double seconds, boolean recallAt) {
    ShipHelmModel s = ShipHelmModel.xgetl();
    ShipMemory m = new ShipMemory();
    ShipLoadout l = ShipLoadout.of("xgetl");
    ShipNavBudget budget = new ShipNavBudget(512, 4000);
    ShipNavMap map = new ShipNavMap(new Deep(), 63);
    ShipNavDrive nav = new ShipNavDrive(ShipNavDrive.hull(l, 20));
    ShipNavState st = new ShipNavState();
    TacV home = new TacV(0, 0, -3000);
    if (!target) { s.x = 200; s.z = -2900; }
    double TX = tx, TZ = tz;
    int asm = l.asmRounds, sam = l.samRounds;
    boolean nan = false;
    double minGap = 1e9;
    StringBuilder ticks = new StringBuilder(), gun = new StringBuilder(), asmE = new StringBuilder(), samE = new StringBuilder();
    int n = (int) (seconds * 20);
    for (int k = 0; k <= n; k++) {
      double t = k / 20.0;
      budget.beginTick();
      TX += tvx / 20; TZ += tvz / 20;
      ShipPicture p = new ShipPicture();
      p.t = t; p.pos = new TacV(s.x, 0, s.z); p.heading = s.heading; p.speed = s.vFwd; p.yawRate = s.wy; p.hp = hp; p.home = home;
      p.recall = recallAt; p.hasTarget = target; p.tpos = new TacV(TX, 0, TZ); p.tvel = new TacV(tvx, 0, tvz); p.targetShip = ship;
      p.hasAir = air; p.apos = new TacV(ax, 300, az); p.asm = asm; p.sam = sam; p.radius = 20;
      ShipCommand c = ShipPlanner.plan(p, m, l);
      double r = Math.hypot(TX - s.x, TZ - s.z), b = Math.atan2(TX - s.x, TZ - s.z), rel = Math.toDegrees(wrap(b - s.heading));
      if (target && ship) minGap = Math.min(minGap, r);
      if (c.fireGun) gun.append(gun.length() > 0 ? "," : "").append("[").append(num(t)).append(",").append(num(r)).append(",").append(num(rel)).append("]");
      if (c.asm > 0) { asmE.append(asmE.length() > 0 ? "," : "").append("[").append(num(t)).append(",").append(num(r)).append(",").append(c.asm).append("]"); asm -= c.asm; }
      if (c.fireSam) { samE.append(samE.length() > 0 ? "," : "").append("[").append(num(t)).append(",").append(num(Math.hypot(ax - s.x, az - s.z))).append("]"); sam--; }
      List<ShipNavContact> contacts = new ArrayList<>();
      if (target && ship) contacts.add(new ShipNavContact().set(99, TX, TZ, tvx, tvz, 20, false, false));
      st.set(s.x, s.z, s.heading, s.vFwd, s.wy);
      ShipNavCommand nc = nav.drive(c, st, contacts, map, budget, null, Double.POSITIVE_INFINITY);
      s.tick(nc.thrust, nc.pivot);
      if (!Double.isFinite(s.x + s.z + s.heading + s.vFwd + nc.thrust + nc.pivot)) nan = true;
      if (k % 10 == 0) ticks.append(ticks.length() > 0 ? "," : "").append("[").append(num(t)).append(",\"").append(c.mode.name()).append("\",")
          .append(num(r)).append(",").append(num(rel)).append(",").append(num(Math.hypot(s.x - home.x, s.z - home.z))).append(",")
          .append(num(s.vFwd)).append("]");
    }
    System.out.println("{\"name\":\"" + name + "\",\"nan\":" + nan + ",\"minGap\":" + num(minGap) + ",\"ticks\":[" + ticks + "],\"gun\":[" + gun + "],\"asm\":[" + asmE
        + "],\"sam\":[" + samE + "]}");
  }

  /**
   * A flagship patrolling home with two wingmen, as ShipPilot does it: the flagship's ShipNavFormation along its route (ShipNavDrive.lead),
   * the wingmen station-keeping on its slots (or the ShipFleet wedge when it has none), each other as fleet-member contacts.
   */
  static void fleet(double seconds) {
    ShipLoadout l = ShipLoadout.of("xgetl");
    TacV home = new TacV(0, 0, 0);
    ShipNavBudget budget = new ShipNavBudget(512, 4000);
    ShipNavMap map = new ShipNavMap(new Deep(), 63);
    ShipHelmModel[] h = {ShipHelmModel.xgetl(), ShipHelmModel.xgetl(), ShipHelmModel.xgetl()};
    ShipMemory[] mem = {new ShipMemory(), new ShipMemory(), new ShipMemory()};
    ShipNavDrive[] nav = {new ShipNavDrive(ShipNavDrive.hull(l, 20)), new ShipNavDrive(ShipNavDrive.hull(l, 20)), new ShipNavDrive(ShipNavDrive.hull(l, 20))};
    ShipNavState st = new ShipNavState();
    ShipNavSlot free = new ShipNavSlot();
    h[1].x = -300; h[1].z = -400; h[2].x = 300; h[2].z = -500;
    StringBuilder out = new StringBuilder();
    double minSep = 1e9;
    int formed = 0, steps = 0;
    for (int k = 0; k <= seconds * 20; k++) {
      double t = k / 20.0;
      budget.beginTick();
      double[][] cmd = new double[3][];
      for (int i = 0; i < 3; i++) {
        ShipNavSlot slot = null;
        if (i > 0) {
          ShipNavFormation f = nav[0].formation;
          if (f != null) { slot = f.slot(i); formed++; }
          else {
            TacV s = ShipFleet.slot(new TacV(h[0].x, 0, h[0].z), h[0].heading, i);
            free.x = s.x; free.z = s.z; free.heading = h[0].heading; free.speed = Math.max(0, h[0].vFwd); slot = free;
          }
          steps++;
        }
        ShipPicture p = new ShipPicture();
        p.t = t; p.pos = new TacV(h[i].x, 0, h[i].z); p.heading = h[i].heading; p.speed = h[i].vFwd; p.home = home;
        p.wing = slot != null; p.followers = i == 0 ? 2 : 0;
        p.slot = slot == null ? TacV.ZERO : new TacV(slot.x, 0, slot.z);
        ShipCommand c = ShipPlanner.plan(p, mem[i], l);
        List<ShipNavContact> contacts = new ArrayList<>();
        for (int j = 0; j < 3; j++) if (j != i) contacts.add(new ShipNavContact().set(j + 1, h[j].x, h[j].z,
            Math.sin(h[j].heading) * h[j].vFwd, Math.cos(h[j].heading) * h[j].vFwd, 20, true, true));
        st.set(h[i].x, h[i].z, h[i].heading, h[i].vFwd, h[i].wy);
        double cap = i == 0 && nav[0].formation != null ? nav[0].formation.suggestedSpeed : Double.POSITIVE_INFINITY;
        ShipNavCommand nc = nav[i].drive(c, st, contacts, map, budget, slot, cap);
        cmd[i] = new double[]{nc.thrust, nc.pivot};
        if (i == 0) nav[0].lead(2, 20, h[0].vFwd, new double[]{h[1].x, h[2].x}, new double[]{h[1].z, h[2].z}, map, budget);
        if (i > 0 && k % 20 == 0) out.append(out.length() > 0 ? "," : "").append("[").append(num(t)).append(",").append(i).append(",")
            .append(num(Math.hypot(slot.x - h[i].x, slot.z - h[i].z))).append(",").append(num(Math.hypot(h[0].x - home.x, h[0].z - home.z))).append("]");
      }
      for (int i = 0; i < 3; i++) h[i].tick(cmd[i][0], cmd[i][1]);
      if (t > 60) for (int i = 0; i < 3; i++) for (int j = i + 1; j < 3; j++) minSep = Math.min(minSep, Math.hypot(h[i].x - h[j].x, h[i].z - h[j].z));
    }
    System.out.println("{\"name\":\"fleet\",\"minSep\":" + num(minSep) + ",\"formed\":" + num(formed / (double) Math.max(1, steps)) + ",\"err\":[" + out + "]}");
  }

  public static void main(String[] a) {
    duel("still", 0, 6000, 0, 0, 1, true, true, false, 0, 0, 600, false);
    duel("moving", 2500, 5000, 5, 2, 1, true, true, false, 0, 0, 1200, false);
    duel("crossing", 4000, 4000, -6, 0, 1, true, true, false, 0, 0, 700, false);
    duel("headon", 0, 7000, 0, -6, 1, true, true, false, 0, 0, 700, false);
    duel("close", 150, 400, 0, 0, 1, true, true, false, 0, 0, 400, false);
    duel("foot", 0, 3000, 0, 0, 1, true, false, false, 0, 0, 400, false);
    duel("hurt", 0, 1500, 0, 0, 0.3, true, true, false, 0, 0, 400, false);
    duel("recall", 0, 1500, 0, 0, 1, true, true, false, 0, 0, 400, true);
    duel("patrol", 0, 0, 0, 0, 1, false, false, false, 0, 0, 900, false);
    duel("air", 0, 0, 0, 0, 1, false, false, true, 1500, -1000, 120, false);
    fleet(600);
  }
}
"""


def sims(java_bin, run_bin, tmp):
    out = Path(tmp) / "classes"
    out.mkdir()
    (Path(tmp) / "ShipAiSim.java").write_text(HARNESS, encoding="utf-8")
    files = [str(SRC / f) for f in PURE + NAV] + [str(Path(tmp) / "ShipAiSim.java")]
    r = subprocess.run([str(java_bin), "-encoding", "UTF-8", "-d", str(out)] + files, capture_output=True, text=True)
    check(r.returncode == 0, "pure core + SH-NAV + harness compile alone (no Minecraft types)" + ("" if r.returncode == 0 else ": " + r.stderr[:1500]))
    if r.returncode != 0:
        return {}
    r = subprocess.run([str(run_bin), "-cp", str(out), "ShipAiSim"], capture_output=True, text=True, timeout=600)
    check(r.returncode == 0, "closed-loop harness runs" + ("" if r.returncode == 0 else ": " + r.stderr[:1500]))
    res = {}
    for line in r.stdout.splitlines():
        if line.startswith("{"):
            d = json.loads(line)
            res[d["name"]] = d
    return res


BAND_MIN, BAND_MAX = 900, 1500


def duel_checks(res):
    for name in ("still", "moving", "crossing", "headon", "close", "foot", "hurt", "recall", "patrol", "air"):
        check(name in res and not res[name]["nan"], "%s: no NaN" % name)
    for name in ("still", "moving", "crossing", "headon"):
        d = res.get(name)
        if not d:
            continue
        ticks = d["ticks"]
        close = [x for x in ticks if x[1] == "CLOSE" and x[0] >= 40]
        aim = sum(1 for x in close if abs(x[3]) <= 35) / max(1, len(close))
        check(not close or aim >= 0.8, "%s: closing in, the bow points at the target (%.0f%% of CLOSE ticks within 35 deg)" % (name, aim * 100))
        enter = next((x[0] for x in ticks if x[2] <= BAND_MAX), None)
        check(enter is not None, "%s: reaches the gun band (at %s s)" % (name, enter))
        if enter is None:
            continue
        late = [x for x in ticks if x[0] >= enter + 60]
        beam = sum(1 for x in late if 65 <= abs(x[3]) <= 115) / max(1, len(late))
        band = sum(1 for x in late if BAND_MIN <= x[2] <= BAND_MAX) / max(1, len(late))
        check(len(late) > 100 and beam >= 0.7, "%s: beam-on from 60 s after entering the band (%.0f%% within 90+-25 deg)" % (name, beam * 100))
        check(len(late) > 100 and band >= 0.7, "%s: range held in the band (%.0f%% in %d-%d m)" % (name, band * 100, BAND_MIN, BAND_MAX))
        check(d["minGap"] >= 60, "%s: never closer to the target hull than 60 m (%.0f m)" % (name, d["minGap"]))
    d = res.get("close")
    if d:
        ticks = d["ticks"]
        check(any(x[1] == "OPEN" for x in ticks[:20]), "close: too close at the start -> OPEN")
        late = [x for x in ticks if x[0] >= 200]
        check(late and sum(1 for x in late if BAND_MIN <= x[2] <= BAND_MAX) / len(late) >= 0.7, "close: opens out into the band")
    for name in ("hurt", "recall"):
        d = res.get(name)
        if not d:
            continue
        ticks = d["ticks"]
        check(all(x[1] == "RETREAT" for x in ticks), "%s: retreats at once" % name)
        h = [x[4] for x in ticks]
        check(h[-1] < h[0] - 2000 and h[len(h) // 2] < h[0], "%s: home gets closer (%.0f -> %.0f -> %.0f m)" % (name, h[0], h[len(h) // 2], h[-1]))
        check(len(d["gun"]) > 0, "%s: still shoots back on the way home" % name)
    d = res.get("patrol")
    if d:
        ticks = d["ticks"]
        check(all(x[1] == "PATROL" for x in ticks), "patrol: no target -> PATROL")
        check(max(x[4] for x in ticks) <= 600, "patrol: stays near home (max %.0f m)" % max(x[4] for x in ticks))
        check(not d["gun"] and not d["asm"] and not d["sam"], "patrol: holds fire without a target")
    # weapons
    for name, d in res.items():
        if name == "fleet":
            continue
        g = d["gun"]
        check(all(e[1] <= 1700 + 1e-6 for e in g), "%s: gun only within its range" % name)
        check(all(abs(e[2]) <= 150 + 1.5 or abs(e[2]) >= 30 - 1.5 for e in g), "%s: gun only when a turret bears" % name)
        check(all(b[0] - a[0] >= 4 - 1e-6 for a, b in zip(g, g[1:])), "%s: gun salvos 4 s apart" % name)
        s = d["asm"]
        check(all(1200 - 1e-6 <= e[1] <= 7000 + 1e-6 and e[2] <= 2 for e in s), "%s: anti-ship salvos of <= 2 inside 1.2-7 km" % name)
        check(all(b[0] - a[0] >= 40 - 1e-6 for a, b in zip(s, s[1:])) and sum(e[2] for e in s) <= 4, "%s: anti-ship 40 s apart, 4 rounds a sortie" % name)
        a_ = d["sam"]
        check(all(e[1] <= 4500 + 1e-6 for e in a_) and all(y[0] - x[0] >= 3 - 1e-6 for x, y in zip(a_, a_[1:])) and len(a_) <= 8,
              "%s: surface-to-air only in reach, 3 s apart, 8 a sortie" % name)
    check(res.get("foot") is not None and not res["foot"]["asm"] and res["foot"]["gun"], "foot: a player on the shore gets the gun, never an anti-ship missile")
    check(res.get("still") is not None and len(res["still"]["asm"]) >= 1, "still: anti-ship salvo on the way in")
    check(res.get("air") is not None and len(res["air"]["sam"]) == 8, "air: an aircraft in reach draws surface-to-air rounds until they run out")


def fleet_checks(res):
    d = res.get("fleet")
    if not d:
        check(False, "fleet: ran")
        return
    late = sorted(e[2] for e in d["err"] if e[0] >= 180)
    med = late[len(late) // 2] if late else 1e9
    check(med <= 100, "fleet: wingmen hold their wedge slots (median error %.0f m after 3 min)" % med)
    check(d["minSep"] >= 60, "fleet: no two hulls closer than 60 m (min %.0f m)" % d["minSep"])
    check(d["formed"] >= 0.7, "fleet: wingmen keep the flagship's ShipNavFormation stations most of the time (%.0f%%)" % (d["formed"] * 100))
    check(max(e[3] for e in d["err"]) <= 1600, "fleet: the flagship patrols near home (max %.0f m)" % max(e[3] for e in d["err"]))


def wiring_checks():
    bridge = read("compat/taov/TaovHelmBridge.java")
    drive = bridge[bridge.index("public static boolean drive("):bridge.index("public static double[] probe(")]
    check(drive.index("visit(net, helmClz, w)") < drive.index("written == 0") < drive.index("navalMute, Boolean.FALSE")
          < drive.index("TaovPilotAuthority.commit("), "TaovHelmBridge: writes the helm first, refuses (no mute) when nothing took it, then mutes and leases")
    check("snapshot(net)" in drive and "TaovPilotAuthority.held(" in drive, "TaovHelmBridge: the first takeover records whether the navigator ran")
    rest = bridge[bridge.index("private static boolean restore("):]
    check("snap.airTicking" in rest and "navalMute, tick" in rest and "0.0, 0.0" in rest, "TaovHelmBridge: release puts the navigator back as it was, zeroes an unowned helm")
    owner = read("compat/taov/TaovPilotOwner.java")
    check(re.search(r'SHIP\("舰船AI", true\);', owner) is not None and owner.index("PROGRAM(") < owner.index("SHIP("), "TaovPilotOwner.SHIP appended, expiring")
    tick = read("compat/taov/TaovPilotTick.java")
    check("lease.owner == TaovPilotOwner.SHIP) TaovHelmBridge.restoreExpired" in tick, "TaovPilotTick: an expired SHIP lease gives the helm back to the navigator")
    bodies = read("campaign/CampaignBodies.java")
    check("u.kind!=CampaignKind.SHIP)CampaignAiPilots.tick" not in bodies and "CampaignAiPilots.tick(l,d,u,ship);" in bodies, "CampaignBodies: every live unit goes through CampaignAiPilots (warships too)")
    pilots = read("campaign/CampaignAiPilots.java")
    check("if(u.kind==CampaignKind.SHIP){ship(l,d,u,ship);return;}" in pilots and "ShipDriver.adopt(" in pilots and "ShipDriver.disown(" in pilots,
          "CampaignAiPilots: campaign warships adopted by ShipDriver, handed back on release")
    check('u.task.equals("RETURN")' in pilots[pilots.index("static void ship("):] and "ShipDriver.hasTarget(sid)" in pilots, "CampaignAiPilots: RETURN recalls (not released), the no-target timer sees the ship AI's target")
    check("REACH.getOrDefault(sid,RANGE)" in pilots, "CampaignAiPilots: a warship's legal reach is its own (SHIP_RANGE)")
    events = read("campaign/CampaignEvents.java")
    check("if(CampaignAiPilots.flies(ship))return;" in events, "CampaignEvents.joined lets the flown hull's rounds through (no campaign ammunition)")
    check("ShipDriver.flies(id)) return;" in read("deadlystrike/DsShipBrain.java"), "DsShipBrain stands down (deadlystrike program, xgetl script, DsSurfaceDriver)")
    check("ShipDriver.flies(id)) return;" in read("ai/AiMissileShip.java"), "AiMissileShip stands down")
    w = read("ai/ship/ShipWeapons.java")
    check('putLong("CampaignSource", source)' in w and 'putLong("target_ship", target)' in w and 'putLong("radaraddon_host_ship", sid)' in w,
          "ShipWeapons: shells carry CampaignSource, missiles target_ship + the launching hull")
    check("FireControlSolver.solveCbc(" in w and "friendlyInLine(" in w and "createbigcannons\", \"he_shell\"" in w, "ShipWeapons: CBC HE on a ballistic solution, held for friendlies in line")
    # 10-29: solveCbc leads with targetVel * tof (seconds) -> target velocity stays m/s; only the gun velocity is per tick
    check("t.pos, t.vel, lo.gunSpeed" in w and "t.vel.scale(" not in w, "ShipWeapons: target velocity passed in m/s (lead not 20x short)")
    pilot = read("ai/ship/ShipPilot.java")
    check("ShipPlanner.plan(pic, mem, loadout)" in pilot and "nav.drive(cmd, state, contacts, map, ShipNav.BUDGET, slot, cap)" in pilot
          and "ShipHelm.drive(l, ship, sid, frontLocal, thrust, pivot, loadout)" in pilot and "leadFleet(map)" in pilot,
          "ShipPilot: tactics -> SH-NAV (routes / formation / guard) -> helm; a flagship keeps its escorts' formation")
    nav = read("ai/ship/ShipNav.java")
    check("BUDGET.beginTick()" in nav and "TickEvent.Phase.START" in nav and "new ShipNavMap(new ShipDepthChart(l), l.getSeaLevel())" in nav,
          "ShipNav: one budget started each server tick, one chart per world over the game's depth")
    check("free - 1" in read("ai/ship/ShipDepthChart.java"), "ShipDepthChart: top solid block = first free y - 1 (the ShipDepthSource contract)")
    drv = read("ai/ship/ShipDriver.java")
    check("new TreeMap<>()" in drv[drv.index("PILOTS"):drv.index("PILOTS") + 200] and "lead.wings.add(w)" in drv, "ShipDriver: flagship ticks before its wingmen (sorted ids), wingmen listed")
    for gone in ("ShipShoal.java", "ShipSteer.java", "ShipHelmControl.java"):
        check(not (SRC / "ai/ship" / gone).exists(), "stop-gap %s removed (SH-NAV replaces it)" % gone)
    helm = read("ai/ship/ShipHelm.java")
    check("if (core(l, sid) && !taovHelm(l, ship)) {" in helm and "VsPhysics.helmController(ship)" in helm,
          "ShipHelm: the ship_ai_core drives through VsPhysics unless a TAOV ai_helm is on the hull (SH-4: one force source)")
    ind = read("vs2/VsHelmInducer.java")
    model = read("ai/ship/ShipHelmModel.java")
    consts = dict(re.findall(r"(\w+) = (-?[\d.]+)", ind[ind.index("static final double ROT_DAMP"):ind.index("private transient")]))
    want = {"ROT_DAMP": "rotDamp", "ROT_PIVOT": "rotPivotDrive", "FWD_DRIVE": "fwdThrustDrive", "FWD_DAMP": "fwdDamp", "COUPLE": "fwdCoupleRatio"}
    same = all(re.search(r"\b%s = %s\b" % (m, re.escape(consts.get(k, "x"))), model) for k, m in want.items())
    check(same and "TS = 1.0 / 60.0" in ind, "VsHelmInducer: the same helm law and constants as ShipHelmModel (TAOV AIHelmForceInducer)")
    check("EXPIRE_NS" in ind and "setDoFluidDrag" in ind, "VsHelmInducer: a stale command stops the drive; fluid drag off while driven (as TAOV)")
    check('BLOCKS.register("ship_ai_core"' in read("ai/ship/core/ShipCoreRegistry.java") and "ShipCoreRegistry.register(bus)" in read("RadarAddonMod.java"),
          "radaraddon:ship_ai_core registered (new id)")
    for f in ("assets/radaraddon/blockstates/ship_ai_core.json", "assets/radaraddon/models/block/ship_ai_core.json", "assets/radaraddon/models/item/ship_ai_core.json",
              "data/radaraddon/loot_tables/blocks/ship_ai_core.json", "assets/radaraddon/textures/block/ship_ai_core_front.png"):
        check((RES / f).exists(), "resource " + f)
    for lang in ("en_us", "zh_cn"):
        d = json.loads((RES / ("assets/radaraddon/lang/%s.json" % lang)).read_text(encoding="utf-8"))
        check("block.radaraddon.ship_ai_core" in d, "lang %s: ship_ai_core" % lang)
    tickpath = ["ai/ship/" + n for n in ("ShipPilot.java", "ShipDriver.java", "ShipSense.java", "ShipWeapons.java", "ShipDepth.java", "ShipDepthChart.java",
                                         "ShipPlanner.java", "ShipNavDrive.java", "ShipNav.java", "ShipFleet.java", "ShipHelm.java", "ShipTarget.java",
                                         "ShipGuns.java", "ShipGunAccess.java", "ShipGunCollector.java", "ShipIff.java", "ShipOwnerPolicy.java",
                                         "ShipCampaignPolicy.java", "ShipAttackLog.java", "ShipIncomingFilter.java",
                                         "core/ShipCores.java", "core/ShipCoreSpot.java", "core/ShipCoreBlockEntity.java")] + \
               ["compat/taov/" + n for n in ("TaovHelmBridge.java", "TaovHelmWrite.java", "TaovTickSwitch.java", "TaovHelmProbe.java")] + ["vs2/VsHelmInducer.java"]
    bad = [f for f in tickpath if re.search(r"->|::|new [A-Z]\w*(<[^>]*>)?\(\)\s*\{|\bclass\s+\w+[^;{]*\{[^}]*\bclass\s", read(f))]
    check(not bad, "tick path: no lambdas / method refs / anonymous or nested classes" + (": " + str(bad) if bad else ""))
    for f in PURE[1:]:
        check(not re.search(r"import net\.minecraft|import net\.minecraftforge|org\.valkyrienskies", read(f)), "pure: %s has no Minecraft / VS types" % f)


def main():
    java_bin, run_bin = javac()
    if java_bin is None:
        print("FAIL javac not found")
        return 1
    with tempfile.TemporaryDirectory() as tmp:
        res = sims(java_bin, run_bin, tmp)
    duel_checks(res)
    fleet_checks(res)
    wiring_checks()
    print("%d passed, %d failed" % (PASS, FAIL))
    return 1 if FAIL else 0


if __name__ == "__main__":
    sys.exit(main())
