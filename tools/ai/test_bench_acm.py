"""PL-008 A0：空战测量 -acm.csv（BenchAcmGate / BenchAcmTally / BenchAcmCsv / BenchAcmWeapon / BenchAcmHooks）。

用法：python3 tools/ai/test_bench_acm.py
      python3 tools/ai/test_bench_acm.py --no-demo
JDK 从 RADAR_JAVAC / JAVA_HOME / PATH 找（不写死 javac.exe / Windows 路径）。
1. 编译真实的 bench 纯类 + 新增 ACM 纯类，跑 Harness（表头逐字、FIGHT 才收、只认基准船、来袭/生还、按武器分击落、汇总行）。
2. 用最小桩（net.minecraft / Forge / ActiveMissileIndex / FleetCruisemissileEntity）编译真实的
   BenchAcmHooks 与真实 AamKind，跑 HookHarness（没 arm 不收、非空空弹不收、非基准船不收、读盘实体不收）。
3. 用桩只编译（不运行）真实 BenchRunner，确认接线能过 javac。
4. 变异演示（默认跑）：对真实源码做四处变异（临时目录），各自对应的用例必须失败。
主 CSV 29 列由 tools/ai/test_bench.py 原样负责；这里也断言一次主表头与 W3 表头未变。
"""
from __future__ import annotations

import argparse
import os
import re
import shutil
import subprocess
import tempfile
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
SRC = ROOT / 'src/main/java/com/yourname/radaraddon'
BENCH = SRC / 'bench'
RES = ROOT / 'src/main/resources/radaraddon/bench'
PURE = [
    'BenchUnitSpec.java', 'BenchEndReason.java', 'BenchCraftPose.java', 'BenchSideSpec.java',
    'BenchScenario.java', 'BenchSpawnPlan.java', 'BenchCsv.java', 'BenchCsvRow.java',
    'BenchTally.java', 'BenchStats.java', 'BenchMspt.java', 'BenchBuild.java',
    'BenchWriter.java', 'BenchPhase.java', 'BenchPendingSpawn.java',
    'BenchShipSpec.java', 'BenchW3Csv.java', 'BenchRadiatingWindow.java',
    'BenchShotCounter.java', 'BenchShotKind.java',
]
ACM_PURE = ['BenchAcmLaunch.java', 'BenchAcmGate.java', 'BenchAcmWeapon.java', 'BenchAcmMissile.java',
            'BenchAcmEvent.java', 'BenchAcmTally.java', 'BenchAcmCsv.java']

# (名字, 文件, 原文, 替换, 必须失败的用例名)
MUTATIONS = [
    ('hit counted as survived', 'BenchAcmTally.java',
     'if (!hitSide && !targetGoneFirst) survived[idx(m.inboundSide)]++;',
     'if (!targetGoneFirst) survived[idx(m.inboundSide)]++;',
     'inbound that hit is not survived'),
    ('gate takes any launcher', 'BenchAcmGate.java',
     'if (launch.launcherShip() != 0L && !SHIPS.contains(launch.launcherShip())) return false;',
     '',
     'gate rejects non-bench launcher'),
    ('launch counted outside FIGHT', 'BenchAcmTally.java',
     'if (!fighting || l == null || l.missileId() == null) return false;',
     'if (l == null || l.missileId() == null) return false;',
     'launch before FIGHT ignored'),
    ('gun kill booked as other', 'BenchAcmTally.java',
     '            killedGun[ts]++;',
     '            killedOther[ts]++;',
     'that loss is a gun kill'),
    ('AAM kill credited to victim side', 'BenchAcmTally.java',
     'if (cs >= 0 && cs != ts) kills[cs]++;',
     'if (cs >= 0) kills[ts]++;',
     'AAM kill attributed to launcher side'),
]

ACM_HEADER = ('scenario,round,seed,blueAamLaunched,redAamLaunched,blueAamHits,redAamHits,blueAamKills,redAamKills,'
              'blueAamFratricide,redAamFratricide,blueInboundEvents,redInboundEvents,blueInboundSurvived,'
              'redInboundSurvived,blueKilledByAam,redKilledByAam,blueKilledByGun,redKilledByGun,blueKilledByOther,'
              'redKilledByOther,blueFirstShotTick,redFirstShotTick,blueEngagementTicks,redEngagementTicks,'
              'blueMeanLaunchRange,redMeanLaunchRange')


def tool(name):
    env = os.environ.get('RADAR_JAVAC')
    suffix = '.exe' if os.name == 'nt' else ''
    if env:
        p = Path(env)
        return str(p if name == 'javac' else p.with_name('java' + suffix))
    home = os.environ.get('JAVA_HOME')
    if home and (Path(home) / 'bin' / (name + suffix)).is_file():
        return str(Path(home) / 'bin' / (name + suffix))
    found = shutil.which(name)
    if not found:
        raise SystemExit('no ' + name + ' on PATH; set JAVA_HOME or RADAR_JAVAC')
    return found


HARNESS = r'''
package benchtest;
import com.yourname.radaraddon.bench.*;
import java.util.*;

public class Harness {
  static int pass = 0;
  static void ok(String n) { pass++; System.out.println("PASS " + n); }
  static void check(boolean c, String n) { if (!c) throw new AssertionError(n); ok(n); }

  static final String EW11_HEADER = "scenario,scenarioVersion,build,round,seed,dim,startGameTime,fightTicks,endReason,"
      + "bluePiloted,redPiloted,blueAlive,redAlive,blueKills,redKills,blueLosses,redLosses,unattributedKills,removedOther,"
      + "blueDmgMass,redDmgMass,blueDmgBlocks,redDmgBlocks,friendlyDmgMass,unattributedDmgMass,msptP50,msptP95,msptMax,avgTickMs";
  static final String W3_HEADER =
      "scenario,round,seed,shotsAgmGate,shotsLittleBombGate,targetRadiatingSamples,targetSilentWindows,targetLostTick,firstHitTick";
  static final String ACM_HEADER = "@ACM_HEADER@";
  static final String FAR = "radaraddon:farmissile_1tanshe";
  static final String CLOSE = "radaraddon:closemissile_1tanshe";
  static final String GUN = "createbigcannons:ap_autocannon";

  public static void main(String[] a) {
    headers();
    weaponClasses();
    gateArmed();
    launchFightOnly();
    inboundSurvived();
    inboundHit();
    inboundTargetLostFirst();
    inboundStillFlying();
    killAttribution();
    gunHits();
    censusAfterAamHit();
    censusNoDamage();
    fratricide();
    eventsOutsideFight();
    engagement();
    launchRange();
    csvAndStats();
    summaryLines();
    System.out.println("ALL PASS " + pass);
  }

  /** blue 1,3；red 2,4；FIGHT 从 tick 0 开始。 */
  static BenchAcmTally fight() {
    BenchAcmTally t = new BenchAcmTally();
    t.bind(1, "blue"); t.bind(3, "blue"); t.bind(2, "red"); t.bind(4, "red");
    t.setFightTick(0);
    t.setFighting(true);
    return t;
  }
  static BenchAcmLaunch launch(String id, long from, long to, String type) {
    return new BenchAcmLaunch(id, from, to, type, 0, 200, 0);
  }
  static double[] at(double x, double y, double z) { return new double[]{x, y, z}; }

  static void headers() {
    check(BenchCsv.HEADER.equals(EW11_HEADER) && BenchCsv.COLUMNS.length == 29, "ew11 main header unchanged (29 cols)");
    check(BenchW3Csv.HEADER.equals(W3_HEADER), "w3 header unchanged");
    check(BenchAcmCsv.HEADER.equals(ACM_HEADER), "acm header locked byte-for-byte");
    check(BenchAcmCsv.COLUMNS.length == 27 && BenchAcmCsv.METRICS.length == 24, "acm 27 cols / 24 metrics");
    boolean tail = true;
    for (int i = 0; i < BenchAcmCsv.METRICS.length; i++) tail &= BenchAcmCsv.METRICS[i].equals(BenchAcmCsv.COLUMNS[i + 3]);
    check(tail, "acm metrics == columns after scenario,round,seed");
  }

  static void weaponClasses() {
    Set<String> none = Set.of();
    check(BenchAcmWeapon.AAM.equals(BenchAcmWeapon.classify(FAR, none)), "farmissile is AAM");
    check(BenchAcmWeapon.AAM.equals(BenchAcmWeapon.classify(CLOSE, none)), "closemissile is AAM");
    check(BenchAcmWeapon.AAM.equals(BenchAcmWeapon.classify("radaraddon:missile_2tanshe", none)), "medium missile is AAM");
    check(BenchAcmWeapon.OTHER.equals(BenchAcmWeapon.classify("radaraddon:groundmissile_2tanshe", none)), "VLS ground missile is OTHER");
    check(BenchAcmWeapon.GUN.equals(BenchAcmWeapon.classify(GUN, none)), "autocannon is GUN");
    check(BenchAcmWeapon.OTHER.equals(BenchAcmWeapon.classify("", none)), "empty source (CIWS/RCWS hitscan, sink) is OTHER");
    check(BenchAcmWeapon.AAM.equals(BenchAcmWeapon.classify("mod:odd_thing", Set.of("mod:odd_thing"))), "type seen at launch is AAM");
  }

  static void gateArmed() {
    BenchAcmGate.clear();
    check(!BenchAcmGate.armed() && !BenchAcmGate.offer(launch("u0", 1, 2, FAR)), "gate closed before FIGHT");
    BenchAcmGate.arm(List.of(1L, 2L));
    check(BenchAcmGate.armed() && BenchAcmGate.offer(launch("u1", 1, 2, FAR)), "gate takes bench launcher");
    check(!BenchAcmGate.offer(launch("u2", 99, 2, FAR)), "gate rejects non-bench launcher");
    check(BenchAcmGate.offer(launch("u3", 0, 0, FAR)), "gate keeps unknown launcher for drain-time check");
    check(BenchAcmGate.watches(2) && !BenchAcmGate.watches(99) && !BenchAcmGate.watches(0), "gate watches bench ids only");
    BenchAcmGate.disarm();
    check(!BenchAcmGate.offer(launch("u4", 1, 2, FAR)), "gate closed after FIGHT");
    List<BenchAcmLaunch> got = BenchAcmGate.drain();
    check(got.size() == 2 && "u1".equals(got.get(0).missileId()) && "u3".equals(got.get(1).missileId()), "drain keeps accepted in order");
    check(BenchAcmGate.drain().isEmpty(), "drain empties");
    BenchAcmGate.arm(List.of(1L));
    BenchAcmGate.offer(launch("u5", 1, 2, FAR));
    BenchAcmGate.clear();
    check(BenchAcmGate.drain().isEmpty() && !BenchAcmGate.armed(), "clear empties and disarms");
  }

  static void launchFightOnly() {
    BenchAcmTally t = new BenchAcmTally();
    t.bind(1, "blue"); t.bind(2, "red");
    t.addAmmoStart("red", 4); t.addAmmoStart("red", 2); t.addAmmoStart("blue", 0);
    check(t.ammoStart("red") == 6 && t.ammoStart("blue") == 0, "ammo start is the team rack sum");
    check(!t.noteLaunch(launch("m0", 1, 2, FAR)) && t.aamLaunched("blue") == 0, "launch before FIGHT ignored");
    t.setFighting(true);
    t.setFightTick(37);
    check(t.noteLaunch(launch("m1", 1, 2, FAR)) && t.aamLaunched("blue") == 1 && t.firstShotTick("blue") == 37, "blue launch counted with first shot tick");
    check(!t.noteLaunch(launch("m1", 1, 2, FAR)) && t.aamLaunched("blue") == 1, "same missile counted once");
    check(!t.noteLaunch(launch("m2", 77, 2, FAR)) && t.aamLaunched("blue") + t.aamLaunched("red") == 1, "non-bench launcher ignored");
    t.setFightTick(50);
    t.noteLaunch(launch("m3", 1, 2, CLOSE));
    check(t.aamLaunched("blue") == 2 && t.firstShotTick("blue") == 37 && t.firstShotTick("red") == -1, "first shot tick keeps earliest");
    t.endRound();
    check(!t.noteLaunch(launch("m4", 2, 1, FAR)) && t.aamLaunched("red") == 0, "launch after round end ignored");
  }

  static void inboundSurvived() {
    BenchAcmTally t = fight();
    double[] blue1 = at(0, 200, 0);
    t.noteLaunch(launch("r1", 2, 1, FAR));
    t.sampleMissile("r1", 1, 0, 200, 2000, blue1);
    check(t.inboundEvents("blue") == 0, "missile at 2000 is not inbound");
    t.sampleMissile("r1", 1, 0, 200, 1400, blue1);
    t.sampleMissile("r1", 1, 0, 200, 900, blue1);
    check(t.inboundEvents("blue") == 1 && t.inboundEvents("red") == 0, "inbound at <=1500 counted once for the target side");
    t.setFightTick(100);
    t.missileGone("r1");
    t.setFightTick(110);
    t.step();
    check(t.inboundSurvived("blue") == 0, "survival waits for grace ticks");
    t.setFightTick(120);
    t.step();
    check(t.inboundSurvived("blue") == 1, "inbound that vanished without hitting is survived");
    t.setFightTick(200);
    t.step();
    check(t.inboundSurvived("blue") == 1, "survived counted once");
  }

  static void inboundHit() {
    BenchAcmTally t = fight();
    t.noteLaunch(launch("r2", 2, 1, FAR));
    t.sampleMissile("r2", 1, 0, 200, 1000, at(0, 200, 0));
    t.setFightTick(200);
    t.noteDamage(1, 0, FAR, "MASS_FRACTION", 0.2);   // 爆炸当拍；攻击船未知（弹无 owner/host_ship）
    t.setFightTick(205);
    t.missileGone("r2");                              // 下一次采样才看到弹消失
    t.step();
    check(t.aamHits("red") == 1 && t.aamHits("blue") == 0, "missile damage on enemy credited as red hit");
    t.setFightTick(260);
    t.step();
    check(t.inboundEvents("blue") == 1 && t.inboundSurvived("blue") == 0, "inbound that hit is not survived");
    t.endRound();
    check(t.unmatchedAamDamage() == 0, "hit matched to the tracked missile");
  }

  static void inboundTargetLostFirst() {
    BenchAcmTally t = fight();
    t.noteLaunch(launch("r3", 2, 1, FAR));
    t.sampleMissile("r3", 1, 0, 200, 1000, at(0, 200, 0));
    t.setFightTick(50);
    t.noteDamage(1, 4, GUN, "MASS_FRACTION", 0.5);
    t.noteLost(1, 4, "SUNK");
    t.step();
    t.setFightTick(60);
    t.missileGone("r3");
    t.endRound();
    check(t.inboundEvents("blue") == 1 && t.inboundSurvived("blue") == 0, "target lost before missile ended is not survived");
    check(t.killedByGun("blue") == 1, "that loss is a gun kill");
  }

  static void inboundStillFlying() {
    BenchAcmTally t = fight();
    t.noteLaunch(launch("r4", 2, 1, FAR));
    t.sampleMissile("r4", 1, 0, 200, 1000, at(0, 200, 0));
    t.endRound();
    check(t.inboundEvents("blue") == 1 && t.inboundSurvived("blue") == 0, "missile still flying at round end is not survived");
  }

  static void killAttribution() {
    BenchAcmTally t = fight();
    // red AAM 打掉 blue 3
    t.noteLaunch(launch("k1", 2, 3, CLOSE));
    t.setFightTick(100);
    t.noteDamage(3, 0, CLOSE, "MASS_FRACTION", 0.9);
    t.noteDamage(3, 0, "", "SINK", 1.0);
    t.noteLost(3, 0, "SUNK");
    t.setFightTick(105);
    t.missileGone("k1");
    t.step();
    t.noteLost(3, 0, "DISCARDED");
    t.step();
    check(t.killedByAam("blue") == 1 && t.aamKills("red") == 1, "AAM kill attributed to launcher side");
    check(t.killedByAam("blue") + t.killedByGun("blue") + t.killedByOther("blue") == 1, "same ship lost twice counts once");
    // blue 机炮打掉 red 2
    t.setFightTick(300);
    t.noteDamage(2, 1, GUN, "MASS_FRACTION", 0.3);
    t.noteLost(2, 1, "SUNK");
    t.step();
    check(t.killedByGun("red") == 1 && t.aamKills("blue") == 0, "gun kill attributed to gun");
    // red 4：最后一次受伤是 CIWS hitscan（空来源）
    t.noteDamage(4, 0, "", "MASS_FRACTION", 0.2);
    t.noteLost(4, 0, "SUNK");
    t.step();
    check(t.killedByOther("red") == 1, "unknown source kill is other");
    // blue 1：伤得太早（> KILL_WINDOW）后又沉
    BenchAcmTally u = fight();
    u.setFightTick(10);
    u.noteDamage(1, 2, GUN, "MASS_FRACTION", 0.2);
    u.setFightTick(10 + BenchAcmTally.KILL_WINDOW + 1);
    u.noteLost(1, 0, "SUNK");
    u.noteLost(2, 0, "DELETED_BY_SHIPYARD");
    u.endRound();
    check(u.killedByOther("blue") == 1 && u.killedByGun("blue") == 0, "stale damage outside kill window is other");
    check(u.killedByOther("red") + u.killedByGun("red") + u.killedByAam("red") == 0, "shipyard removal is not a kill");
  }

  static void gunHits() {
    BenchAcmTally t = fight();
    t.setFightTick(20);
    t.noteDamage(2, 1, GUN, "MASS_FRACTION", 0.1);
    t.noteDamage(2, 1, GUN, "BLOCKS", 2.0);
    t.noteDamage(4, 3, GUN, "MASS_FRACTION", 0.05);
    t.noteDamage(3, 1, GUN, "MASS_FRACTION", 0.2);
    t.noteDamage(2, 1, FAR, "MASS_FRACTION", 0.3);
    t.noteDamage(4, 1, "", "MASS_FRACTION", 0.2);
    t.noteDamage(2, 1, GUN, "SINK", 1.0);
    t.step();
    check(t.gunHits("blue") == 3 && t.gunHits("red") == 0, "enemy gun damage counts, friend/AAM/empty/sink do not");
    t.setFightTick(40);
    t.noteDamage(1, 2, GUN, "MASS_FRACTION", 0.1);
    t.step();
    check(t.gunHits("red") == 1 && t.gunHits("blue") == 3, "red gun on blue is a red hit");
    BenchAcmTally u = new BenchAcmTally();
    u.bind(1, "blue"); u.bind(2, "red");
    u.noteDamage(2, 1, GUN, "MASS_FRACTION", 0.5);
    u.setFighting(true);
    u.step();
    u.endRound();
    check(u.gunHits("blue") + u.gunHits("red") == 0, "gun hits before FIGHT ignored");
  }

  static void censusAfterAamHit() {
    BenchAcmTally t = fight();
    t.noteLaunch(launch("c1", 1, 2, FAR));
    t.setFightTick(40);
    t.noteDamage(2, 1, FAR, "MASS_FRACTION", 0.2);
    t.setFightTick(45);
    t.missileGone("c1");
    t.step();
    t.setFightTick(340);
    t.noteLost(2, 1, "CENSUS");
    t.endRound();
    check(t.aamHits("blue") == 1 && t.aamKills("blue") == 1, "census after AAM hit is an AAM kill");
    check(t.killedByAam("red") == 1, "census victim credited as killed by AAM");
  }

  static void censusNoDamage() {
    BenchAcmTally t = fight();
    t.setFightTick(340);
    t.noteLost(2, 1, "CENSUS");
    t.endRound();
    check(t.killedByOther("red") == 1 && t.aamKills("blue") == 0, "census without damage is other");
  }

  static void fratricide() {
    BenchAcmTally t = fight();
    t.noteLaunch(launch("f1", 1, 2, FAR));
    t.setFightTick(80);
    t.noteDamage(3, 0, FAR, "MASS_FRACTION", 0.1);
    t.missileGone("f1");
    t.step();
    check(t.aamFratricide("blue") == 1 && t.aamHits("blue") == 0, "own missile on own ship is fratricide, not a hit");
  }

  static void eventsOutsideFight() {
    BenchAcmTally t = new BenchAcmTally();
    t.bind(1, "blue"); t.bind(2, "red");
    t.noteDamage(1, 2, GUN, "MASS_FRACTION", 0.5);
    t.noteLost(1, 2, "SUNK");
    t.setFighting(true);
    t.step();
    t.endRound();
    check(t.killedByGun("blue") + t.killedByOther("blue") == 0, "events before FIGHT ignored");
    BenchAcmTally u = fight();
    u.noteDamage(99, 2, GUN, "MASS_FRACTION", 0.5);
    u.noteLost(99, 2, "SUNK");
    u.endRound();
    check(u.killedByGun("blue") + u.killedByGun("red") + u.killedByOther("blue") + u.killedByOther("red") == 0, "non-bench target ignored");
  }

  static void engagement() {
    BenchAcmTally t = fight();
    Map<Long, double[]> pos = new HashMap<>();
    pos.put(1L, at(0, 200, 0));
    pos.put(2L, at(0, 200, 3500));
    t.sampleEngagement(pos, 5);
    check(t.engagementTicks("blue") == 0 && t.engagementTicks("red") == 0, "3500 apart is not engaged");
    pos.put(4L, at(0, 200, 2500));
    t.sampleEngagement(pos, 5);
    t.sampleEngagement(pos, 5);
    check(t.engagementTicks("blue") == 10 && t.engagementTicks("red") == 10, "within 3000 adds sample ticks");
    pos.remove(2L); pos.remove(4L);
    pos.put(3L, at(0, 200, 10));
    t.sampleEngagement(pos, 5);
    check(t.engagementTicks("blue") == 10, "friendly only is not engaged");
  }

  static void launchRange() {
    BenchAcmTally t = fight();
    t.noteLaunch(new BenchAcmLaunch("l1", 1, 2, FAR, 0, 200, 0));
    t.sampleMissile("l1", 2, 0, 200, 10, at(0, 200, 1000));
    t.sampleMissile("l1", 2, 0, 200, 20, at(0, 200, 400));
    t.noteLaunch(new BenchAcmLaunch("l2", 1, 2, FAR, 0, 200, 0));
    t.sampleMissile("l2", 2, 0, 200, 10, at(0, 200, 2000));
    t.noteLaunch(new BenchAcmLaunch("l3", 1, 0, FAR, 0, 200, 0));
    t.sampleMissile("l3", 0, 0, 200, 10, null);
    check(Math.abs(t.meanLaunchRange("blue") - 1500.0) < 1e-9, "mean launch range uses first sample per missile");
    check(t.meanLaunchRange("red") == -1.0, "no launches: range -1");
  }

  static void csvAndStats() {
    BenchAcmTally t = fight();
    t.setFightTick(12);
    t.noteLaunch(new BenchAcmLaunch("c1", 1, 2, FAR, 0, 200, 0));
    t.sampleMissile("c1", 2, 0, 200, 10, at(0, 200, 1234));
    t.endRound();
    String row = BenchAcmCsv.row("s1_2v2_fighter", 3, 1003L, t);
    check(row.split(",", -1).length == BenchAcmCsv.COLUMNS.length, "acm row cols == header cols");
    check(row.equals("s1_2v2_fighter,3,1003,1,0,0,0,0,0,0,0,0,1,0,0,0,0,0,0,0,0,12,-1,0,0,1234.0,-1"), "acm row values (red inbound 1, still flying)");
    String[] cells = BenchAcmCsv.statsCells(t);
    check(cells.length == BenchAcmCsv.METRICS.length && "".equals(cells[19]) && "".equals(cells[23]) && "12".equals(cells[18]),
        "stats cells: -1 tick/range are blank");
    String empty = BenchAcmCsv.row("probe", 1, 1L, new BenchAcmTally());
    check(empty.split(",", -1).length == BenchAcmCsv.COLUMNS.length, "empty tally row cols == header cols");
  }

  static void summaryLines() {
    List<String[]> rows = new ArrayList<>();
    BenchAcmTally a = fight();
    a.noteLaunch(launch("s1", 1, 2, FAR));
    a.noteLaunch(launch("s2", 1, 2, FAR));
    a.setFightTick(40);
    a.noteDamage(2, 0, FAR, "MASS_FRACTION", 0.9);
    a.noteLost(2, 0, "SUNK");
    a.missileGone("s1");
    a.endRound();
    rows.add(BenchAcmCsv.statsCells(a));
    BenchAcmTally b = fight();
    b.noteLaunch(launch("s3", 1, 2, FAR));
    b.endRound();
    rows.add(BenchAcmCsv.statsCells(b));
    String s = BenchAcmCsv.summaryLines(rows, "x-acm.csv", "", 2);
    boolean prefixed = true;
    for (String line : s.split("\n")) prefixed &= line.startsWith("acm.");
    check(prefixed && s.endsWith("\n"), "summary lines all acm.* and newline-terminated");
    check(s.contains("acm.csv=x-acm.csv\n") && s.contains("acm.n=2\n") && !s.contains("acm.writeError"), "summary csv name, n, no error line");
    check(s.contains("acm.blueAamLaunched.mean=1.500000\n"), "summary launched mean");
    check(s.contains("acm.pooled.blueHitRate=0.333333\n") && s.contains("acm.pooled.blueAamPerKill=3.000000\n"), "summary pooled rates");
    check(s.contains("acm.redFirstShotTick") == false && s.contains("acm.blueFirstShotTick.n=2\n"), "first shot tick .n counts rounds with a shot");
    check(s.contains("acm.unmatchedAamDamage=2\n"), "summary unmatched count");
    check(BenchAcmCsv.summaryLines(rows, "y", "disk full", 0).contains("acm.writeError=disk full\n"), "summary write error line");
  }
}
'''.replace('@ACM_HEADER@', ACM_HEADER)

# ---- 桩：只有 BenchAcmHooks / AamKind / BenchRunner 用到的签名 ----
STUBS = {
    'net/minecraft/nbt/CompoundTag.java': '''package net.minecraft.nbt;
public class CompoundTag { private final java.util.Map<String, Long> m = new java.util.HashMap<>();
  public long getLong(String k) { Long v = m.get(k); return v == null ? 0L : v; }
  public void putLong(String k, long v) { m.put(k, v); }
  public String getString(String k) { return ""; } public void putString(String k, String v) { }
  public void remove(String k) { m.remove(k); } }''',
    'net/minecraft/resources/ResourceLocation.java': '''package net.minecraft.resources;
public class ResourceLocation { private final String s; public ResourceLocation(String s) { this.s = s; }
  public static ResourceLocation tryParse(String s) { return new ResourceLocation(s); }
  @Override public String toString() { return s; } }''',
    'net/minecraft/resources/ResourceKey.java': '''package net.minecraft.resources;
public class ResourceKey<T> { public static <T> ResourceKey<T> create(ResourceKey<?> r, ResourceLocation l) { return new ResourceKey<>(); }
  public ResourceLocation location() { return new ResourceLocation("minecraft:overworld"); } }''',
    'net/minecraft/core/registries/Registries.java': '''package net.minecraft.core.registries;
public class Registries { public static final net.minecraft.resources.ResourceKey<Object> DIMENSION = null; }''',
    'net/minecraft/world/level/Level.java': '''package net.minecraft.world.level;
public class Level { }''',
    'net/minecraft/world/level/storage/LevelResource.java': '''package net.minecraft.world.level.storage;
public class LevelResource { public static final LevelResource ROOT = new LevelResource(); }''',
    'net/minecraft/server/level/ServerLevel.java': '''package net.minecraft.server.level;
public class ServerLevel extends net.minecraft.world.level.Level {
  public long getGameTime() { return 0L; }
  public java.util.List<ServerPlayer> players() { return java.util.List.of(); }
  public net.minecraft.resources.ResourceKey<?> dimension() { return new net.minecraft.resources.ResourceKey<>(); } }''',
    'net/minecraft/server/level/ServerPlayer.java': '''package net.minecraft.server.level;
public class ServerPlayer { public ServerLevel serverLevel() { return new ServerLevel(); }
  public double getX() { return 0; } public double getY() { return 64; } public double getZ() { return 0; } }''',
    'net/minecraft/server/MinecraftServer.java': '''package net.minecraft.server;
public class MinecraftServer { public long[] tickTimes = new long[100];
  public net.minecraft.server.level.ServerLevel getLevel(net.minecraft.resources.ResourceKey<?> k) { return null; }
  public java.nio.file.Path getWorldPath(net.minecraft.world.level.storage.LevelResource r) { return null; } }''',
    'net/minecraft/world/phys/Vec3.java': '''package net.minecraft.world.phys;
public class Vec3 { public final double x, y, z; public Vec3(double x, double y, double z) { this.x = x; this.y = y; this.z = z; }
  public double distanceTo(Vec3 o) { double dx = x - o.x, dy = y - o.y, dz = z - o.z; return Math.sqrt(dx * dx + dy * dy + dz * dz); } }''',
    'net/minecraft/world/entity/EntityType.java': '''package net.minecraft.world.entity;
public class EntityType<T> { public final String key; public EntityType(String key) { this.key = key; } }''',
    'net/minecraft/world/entity/Entity.java': '''package net.minecraft.world.entity;
public class Entity { public CompoundTagHolder h = new CompoundTagHolder(); public java.util.UUID uuid = java.util.UUID.randomUUID();
  public EntityType<?> type = new EntityType<>("test:thing"); public boolean alive = true; public boolean removed;
  public double x, y, z;
  public net.minecraft.nbt.CompoundTag getPersistentData() { h.reads++; return h.tag; }
  public java.util.UUID getUUID() { return uuid; } public EntityType<?> getType() { return type; }
  public boolean isAlive() { return alive; } public boolean isRemoved() { return removed; } public void discard() { removed = true; }
  public double getX() { return x; } public double getY() { return y; } public double getZ() { return z; }
  public net.minecraft.world.phys.Vec3 position() { return new net.minecraft.world.phys.Vec3(x, y, z); }
  public static class CompoundTagHolder { public final net.minecraft.nbt.CompoundTag tag = new net.minecraft.nbt.CompoundTag(); public int reads; } }''',
    'net/minecraftforge/event/entity/EntityJoinLevelEvent.java': '''package net.minecraftforge.event.entity;
public class EntityJoinLevelEvent { private final net.minecraft.world.entity.Entity e; private final net.minecraft.world.level.Level l; private final boolean disk;
  public EntityJoinLevelEvent(net.minecraft.world.entity.Entity e, net.minecraft.world.level.Level l, boolean disk) { this.e = e; this.l = l; this.disk = disk; }
  public net.minecraft.world.entity.Entity getEntity() { return e; } public net.minecraft.world.level.Level getLevel() { return l; }
  public boolean loadedFromDisk() { return disk; } }''',
    'net/minecraftforge/registries/ForgeRegistries.java': '''package net.minecraftforge.registries;
public class ForgeRegistries { public static final Types ENTITY_TYPES = new Types();
  public static class Types { public net.minecraft.resources.ResourceLocation getKey(net.minecraft.world.entity.EntityType<?> t) {
    return t == null ? null : new net.minecraft.resources.ResourceLocation(t.key); } } }''',
    'com/yourname/radaraddon/ActiveMissileIndex.java': '''package com.yourname.radaraddon;
public final class ActiveMissileIndex { public static final java.util.Map<java.util.UUID, net.minecraft.world.entity.Entity> WORLD = new java.util.HashMap<>();
  public static net.minecraft.world.entity.Entity resolve(net.minecraft.server.level.ServerLevel l, java.util.UUID id) { return WORLD.get(id); }
  public static java.util.List<ActiveMissileSnap> all(net.minecraft.server.level.ServerLevel l) { return java.util.List.of(); } }''',
    'com/yourname/radaraddon/ActiveMissileSnap.java': '''package com.yourname.radaraddon;
public final class ActiveMissileSnap { public final java.util.UUID id; public ActiveMissileSnap(java.util.UUID id) { this.id = id; }
  public java.util.UUID id() { return id; } }''',
    'com/yourname/radaraddon/fleet/FleetCruisemissileEntity.java': '''package com.yourname.radaraddon.fleet;
public class FleetCruisemissileEntity extends net.minecraft.world.entity.Entity { public Round round() { return new Round(); }
  public static class Round { public boolean airToAir() { return false; } public boolean sam() { return false; } } }''',
    # ---- 只为编译 BenchRunner ----
    'com/yourname/radaraddon/RadarAddonMod.java': '''package com.yourname.radaraddon;
public class RadarAddonMod { public static final Log LOGGER = new Log();
  public static class Log { public void warn(String f, Object... a) {} public void info(String f, Object... a) {} } }''',
    'com/yourname/radaraddon/IffRegistry.java': '''package com.yourname.radaraddon;
public class IffRegistry { public static void setTransient(net.minecraft.server.level.ServerLevel l, long id, int c) {} }''',
    'com/yourname/radaraddon/ai/BvrAirGhost.java': '''package com.yourname.radaraddon.ai;
public class BvrAirGhost { public static boolean isPiloted(long id) { return false; } }''',
    'com/yourname/radaraddon/arena/ArenaTeamRegistry.java': '''package com.yourname.radaraddon.arena;
public class ArenaTeamRegistry { public static boolean isActive() { return false; } }''',
    'com/yourname/radaraddon/arena/TaovAiBridge.java': '''package com.yourname.radaraddon.arena;
public class TaovAiBridge { public static void setShipStatic(long id, boolean s) {} public static void release(long id) {}
  public static void purge(net.minecraft.server.level.ServerLevel l, long id) {} }''',
    'com/yourname/radaraddon/ai/acm/AcmToggle.java': '''package com.yourname.radaraddon.ai.acm;
public class AcmToggle {
  public static boolean enabled(net.minecraft.server.level.ServerLevel l) { return false; }
  public static boolean enabled(net.minecraft.server.level.ServerLevel l, long id) { return false; }
  public static void refresh(net.minecraft.server.MinecraftServer s) {}
  public static void trainingAggression(double v) {} }''',
    'com/yourname/radaraddon/ai/acm/AcmSavedData.java': '''package com.yourname.radaraddon.ai.acm;
public class AcmSavedData {
  public static AcmSavedData get(net.minecraft.server.MinecraftServer s) { return new AcmSavedData(); }
  public void setEnabled(boolean on) {} }''',
    'com/yourname/radaraddon/deadlystrike/DsLoadoutScan.java': '''package com.yourname.radaraddon.deadlystrike;
public class DsLoadoutScan { public boolean hasAirBrain;
  public static DsLoadoutScan of(net.minecraft.server.level.ServerLevel l, long id) { return new DsLoadoutScan(); }
  public static int aamCount(net.minecraft.server.level.ServerLevel l, long id) { return 0; } }''',
    'com/yourname/radaraddon/deadlystrike/DsNoxesSpar.java': '''package com.yourname.radaraddon.deadlystrike;
public class DsNoxesSpar {
  public static String label(net.minecraft.server.level.ServerLevel l, long id) { return ""; }
  public static boolean rivals(net.minecraft.server.level.ServerLevel l, long a, long b) { return false; } }''',
    'com/yourname/radaraddon/deadlystrike/DsHooks.java': '''package com.yourname.radaraddon.deadlystrike;
public class DsHooks { public static Object programOf(long id) { return null; } }''',
    'com/yourname/radaraddon/deadlystrike/DsGraphProgram.java': '''package com.yourname.radaraddon.deadlystrike;
public class DsGraphProgram { public static boolean looksLikeBvr(DsGraphProgram p) { return false; } }''',
    'com/yourname/radaraddon/combat/ShipDamageKind.java': '''package com.yourname.radaraddon.combat;
public enum ShipDamageKind { BLOCKS, MASS_FRACTION, SINK }''',
    'com/yourname/radaraddon/combat/ShipLostReason.java': '''package com.yourname.radaraddon.combat;
public enum ShipLostReason { UNKNOWN, DISCARDED, DELETED_BY_SHIPYARD, SUNK }''',
    'com/yourname/radaraddon/combat/ShipDamageEvent.java': '''package com.yourname.radaraddon.combat;
public class ShipDamageEvent { public net.minecraft.server.level.ServerLevel level; public long targetShipId, attackerShipId;
  public String sourceEntityType = ""; public ShipDamageKind kind; public double amount; }''',
    'com/yourname/radaraddon/combat/ShipLostEvent.java': '''package com.yourname.radaraddon.combat;
public class ShipLostEvent { public net.minecraft.server.level.ServerLevel level; public long targetShipId, attackerShipId; public ShipLostReason reason; }''',
    'com/yourname/radaraddon/guidance/RadiatingEmitterKind.java': '''package com.yourname.radaraddon.guidance;
public enum RadiatingEmitterKind { RADAR, JAMMER }''',
    'com/yourname/radaraddon/guidance/RadiatingEmitterEntry.java': '''package com.yourname.radaraddon.guidance;
public record RadiatingEmitterEntry(long shipId, RadiatingEmitterKind kind) { }''',
    'com/yourname/radaraddon/guidance/RadiatingEmitterIndex.java': '''package com.yourname.radaraddon.guidance;
public class RadiatingEmitterIndex { public static java.util.Map<Object, RadiatingEmitterEntry> all(net.minecraft.server.level.ServerLevel l) { return java.util.Map.of(); } }''',
    'com/yourname/radaraddon/vs2/VS2ReflectionHelper.java': '''package com.yourname.radaraddon.vs2;
public class VS2ReflectionHelper { public static boolean isLiveMinecraftLevel(Object l) { return true; }
  public static Object getShipById(Object l, long id) { return null; }
  public static net.minecraft.world.phys.Vec3 getShipPos(Object ship) { return null; }
  public static java.util.List<Object> getAllShips(Object l) { return java.util.List.of(); } }''',
    'com/yourname/radaraddon/vs2/VsPhysics.java': '''package com.yourname.radaraddon.vs2;
public class VsPhysics { public static net.minecraft.world.phys.Vec3 worldPos(Object ship) { return null; } }''',
    'com/yourname/radaraddon/bench/BenchTaovSpawner.java': '''package com.yourname.radaraddon.bench;
final class BenchTaovSpawner { static boolean taovLoaded() { return true; } static String refuseReason(String u) { return null; }
  static String shipRefuseReason(String k) { return null; }
  static long spawnShip(net.minecraft.server.level.ServerLevel l, BenchCraftPose p, int iff) { return 0L; }
  static long spawnAircraft(net.minecraft.server.level.ServerLevel l, BenchCraftPose p, int iff) { return 0L; }
  static int countAircraftNear(net.minecraft.server.level.ServerLevel l, net.minecraft.world.phys.Vec3 p, double r) { return 0; } }''',
}

HOOK_HARNESS = r'''
package benchtest;
import com.yourname.radaraddon.ActiveMissileIndex;
import com.yourname.radaraddon.bench.*;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraftforge.event.entity.EntityJoinLevelEvent;
import java.util.*;

public class HookHarness {
  static int pass = 0;
  static void check(boolean c, String n) { if (!c) throw new AssertionError(n); pass++; System.out.println("PASS " + n); }
  // 真实 bread 空空弹类名（AamKind.isAamClassName 用类名判）
  public static class Farmissile1tansheEntity extends Entity { }
  public static class Closemissile1tansheEntity extends Entity { }
  public static class Groundmissile2tansheEntity extends Entity { }
  static Entity far(long launcher, long target) {
    Entity e = new Farmissile1tansheEntity();
    e.type = new EntityType<>("radaraddon:farmissile_1tanshe");
    e.h.tag.putLong("launch_ship", launcher);
    e.h.tag.putLong("target_ship", target);
    e.x = 1; e.y = 200; e.z = 3;
    return e;
  }
  public static void main(String[] a) {
    ServerLevel sl = new ServerLevel();
    BenchAcmGate.clear();
    Entity plain = new Entity();
    BenchAcmHooks.onJoin(new EntityJoinLevelEvent(plain, sl, false));
    check(plain.h.reads == 0 && BenchAcmGate.drain().isEmpty(), "disarmed hook returns before touching the entity");
    BenchAcmGate.arm(List.of(11L, 22L));
    BenchAcmHooks.onJoin(new EntityJoinLevelEvent(plain, sl, false));
    check(plain.h.reads == 0 && BenchAcmGate.drain().isEmpty(), "non-AAM entity ignored without reading NBT");
    Entity vls = new Groundmissile2tansheEntity();
    BenchAcmHooks.onJoin(new EntityJoinLevelEvent(vls, sl, false));
    check(BenchAcmGate.drain().isEmpty(), "VLS ground missile ignored");
    Entity m = far(11L, 22L);
    BenchAcmHooks.onJoin(new EntityJoinLevelEvent(m, sl, false));
    List<BenchAcmLaunch> got = BenchAcmGate.drain();
    check(got.size() == 1 && got.get(0).launcherShip() == 11L && got.get(0).targetShip() == 22L
        && "radaraddon:farmissile_1tanshe".equals(got.get(0).entityType()) && got.get(0).missileId().equals(m.uuid.toString())
        && got.get(0).y() == 200.0, "bench AAM launch captured with launcher/target/type/pos");
    BenchAcmHooks.onJoin(new EntityJoinLevelEvent(far(99L, 22L), sl, false));
    check(BenchAcmGate.drain().isEmpty(), "AAM from non-bench ship ignored");
    BenchAcmHooks.onJoin(new EntityJoinLevelEvent(far(11L, 22L), sl, true));
    check(BenchAcmGate.drain().isEmpty(), "AAM loaded from disk ignored");
    Entity close = new Closemissile1tansheEntity();
    BenchAcmHooks.onJoin(new EntityJoinLevelEvent(close, sl, false));
    check(BenchAcmGate.drain().size() == 1, "AAM with no launch_ship yet kept for drain-time check");
    BenchAcmGate.disarm();
    BenchAcmHooks.onJoin(new EntityJoinLevelEvent(far(11L, 22L), sl, false));
    check(BenchAcmGate.drain().isEmpty(), "hook idle after FIGHT");
    // 消失判定走 ActiveMissileIndex.resolve（含逻辑弹）；hook 不改实体
    check(m.h.tag.getLong("launch_ship") == 11L && m.alive && !m.removed, "hook leaves the entity unchanged");
    System.out.println("HOOK ALL PASS " + pass);
  }
}
'''


def write_tree(tmp: Path, mutate=None, stubs=False, hooks=False, runner=False):
    src = tmp / 'src'
    out = tmp / 'out'
    for d in (src, out):
        if d.exists():
            shutil.rmtree(d)
        d.mkdir(parents=True)
    pkg = src / 'com/yourname/radaraddon/bench'
    pkg.mkdir(parents=True)
    for name in PURE + ACM_PURE:
        shutil.copy2(BENCH / name, pkg / name)
    hosted = {
        'net/minecraft/resources/ResourceLocation.java':
            'package net.minecraft.resources;\npublic class ResourceLocation { private final String s;'
            ' public ResourceLocation() { this("minecraft:overworld"); } public ResourceLocation(String s) { this.s = s; }'
            ' public static ResourceLocation tryParse(String s) { return new ResourceLocation(s); }'
            ' @Override public String toString() { return s; } }\n',
        'net/minecraft/resources/ResourceKey.java':
            'package net.minecraft.resources;\npublic class ResourceKey<T> {'
            ' public static <T> ResourceKey<T> create(ResourceKey<?> r, ResourceLocation l) { return new ResourceKey<>(); }'
            ' public ResourceLocation location() { return new ResourceLocation(); } }\n',
        'net/minecraft/server/level/ServerLevel.java':
            'package net.minecraft.server.level;\npublic class ServerLevel extends net.minecraft.world.level.Level {'
            ' public long getGameTime() { return 0L; }'
            ' public java.util.List<ServerPlayer> players() { return java.util.List.of(); }'
            ' public net.minecraft.resources.ResourceKey<?> dimension() { return new net.minecraft.resources.ResourceKey<>(); } }\n',
        'net/minecraft/server/level/ServerPlayer.java':
            'package net.minecraft.server.level;\npublic class ServerPlayer {'
            ' public ServerLevel serverLevel() { return new ServerLevel(); }'
            ' public double getX() { return 0; } public double getY() { return 64; } public double getZ() { return 0; } }\n',
        'net/minecraft/world/level/Level.java':
            'package net.minecraft.world.level;\npublic class Level { }\n',
    }
    for rel, text in hosted.items():
        p = src / rel
        p.parent.mkdir(parents=True, exist_ok=True)
        p.write_text(text, encoding='utf-8')
    if stubs:
        for rel, text in STUBS.items():
            if rel.endswith('BenchTaovSpawner.java') and not runner:
                continue
            p = src / rel
            p.parent.mkdir(parents=True, exist_ok=True)
            p.write_text(text, encoding='utf-8')
        aam = src / 'com/yourname/radaraddon/guidance/aam'
        aam.mkdir(parents=True, exist_ok=True)
        shutil.copy2(SRC / 'guidance/aam/AamKind.java', aam / 'AamKind.java')
        shutil.copy2(SRC / 'guidance/aam/MediumAamSource.java', aam / 'MediumAamSource.java')
    if hooks:
        shutil.copy2(BENCH / 'BenchAcmHooks.java', pkg / 'BenchAcmHooks.java')
    if runner:
        shutil.copy2(BENCH / 'BenchRunner.java', pkg / 'BenchRunner.java')
        dbg = src / 'com/yourname/radaraddon/debug'
        dbg.mkdir(parents=True, exist_ok=True)
        shutil.copy2(SRC / 'debug/DebugProbe.java', dbg / 'DebugProbe.java')
        shutil.copy2(SRC / 'debug/SessionCrashProbe.java', dbg / 'SessionCrashProbe.java')
        # ACM 训练驱动（BenchRoundDriver/Plan）与它登记的纯 ACM 参数行类
        for name in ('BenchRoundDriver.java', 'BenchRoundPlan.java'):
            shutil.copy2(BENCH / name, pkg / name)
        acm = src / 'com/yourname/radaraddon/ai/acm'
        acm.mkdir(parents=True, exist_ok=True)
        for name in ('AcmGenome.java', 'AcmGenomes.java', 'AcmTierBook.java', 'AcmJson.java', 'AcmTier.java'):
            shutil.copy2(SRC / 'ai/acm' / name, acm / name)
    if mutate is not None:
        name, old, new = mutate
        text = (pkg / name).read_text(encoding='utf-8')
        if text.count(old) != 1:
            raise SystemExit('mutation anchor not found once in ' + name + ': ' + old)
        (pkg / name).write_text(text.replace(old, new), encoding='utf-8')
    return src, out


def javac(tmp: Path, src: Path, out: Path, extra: list[Path]):
    files = [str(p) for p in src.rglob('*.java')] + [str(p) for p in extra]
    r = subprocess.run([tool('javac'), '--release', '17', '-encoding', 'UTF-8', '-d', str(out), *files],
                       cwd=tmp, capture_output=True, text=True)
    if r.returncode != 0:
        print(r.stdout)
        print(r.stderr)
        raise SystemExit('javac failed')


def run(tmp: Path, out: Path, main: str):
    return subprocess.run([tool('java'), '-ea', '-cp', str(out), main], cwd=tmp, capture_output=True, text=True)


def source_checks() -> int:
    n = 0

    def ok(cond, name):
        nonlocal n
        if not cond:
            raise SystemExit('SOURCE FAIL ' + name)
        n += 1
        print('PASS source ' + name)

    for name in ACM_PURE:
        text = (BENCH / name).read_text(encoding='utf-8')
        ok(not re.search(r'import\s+(net\.minecraft|net\.minecraftforge|com\.verr1)', text), name + ' is pure')
    pilot = (SRC / 'ai/FighterAirPilot.java').read_text(encoding='utf-8')
    # 只许只读查询 BenchAcmGate（台架本局才为真）；计数/写表仍须走中央钩子
    pilot_bench = re.sub(r'com\.yourname\.radaraddon\.bench\.BenchAcmGate\.(watches|armed|holdWeapons)\(', '', pilot)
    ok('BenchAcm' not in pilot_bench and 'radaraddon.bench' not in pilot_bench, 'FighterAirPilot has no ACM hook (central hooks only; read-only BenchAcmGate queries allowed)')
    hooks = (BENCH / 'BenchAcmHooks.java').read_text(encoding='utf-8')
    body = hooks[hooks.index('public static void onJoin'):]
    first = body.split('{', 1)[1].strip().splitlines()[0].strip()
    ok(first == 'if (!BenchAcmGate.armed()) return;', 'onJoin first line is the armed check')
    ok('setCanceled' not in hooks and 'put' not in re.sub(r'//.*', '', body.split('static String typeKey')[0]),
       'onJoin never cancels or writes NBT')
    events = (BENCH / 'BenchEvents.java').read_text(encoding='utf-8')
    ok(re.search(r'@SubscribeEvent\(priority = EventPriority\.LOWEST\)\s+public static void join\(EntityJoinLevelEvent', events)
       is not None, 'BenchEvents.join runs at LOWEST priority (sees only non-cancelled joins)')
    runner = (BENCH / 'BenchRunner.java').read_text(encoding='utf-8')
    ok('BenchAcmGate.arm(liveIds)' in runner and 'BenchAcmGate.disarm()' in runner, 'BenchRunner arms at FIGHT start, disarms in writeRow')
    ok('acm.addAmmoStart' in runner and 'DsLoadoutScan.aamCount' in runner, 'BenchRunner snapshots AAM racks at FIGHT start')
    ok('"-acm.csv"' in runner and 'BenchAcmCsv.HEADER' in runner, 'BenchRunner writes <run>-acm.csv with the locked header')
    return n


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument('--no-demo', action='store_true')
    args = ap.parse_args()
    tmp = Path(tempfile.mkdtemp(prefix='pl008-acm-'))
    try:
        harness = tmp / 'Harness.java'
        harness.write_text(HARNESS, encoding='utf-8')
        if not args.no_demo:
            for name, fname, old, new, must_fail in MUTATIONS:
                src, out = write_tree(tmp, (fname, old, new))
                javac(tmp, src, out, [harness])
                m = run(tmp, out, 'benchtest.Harness')
                if m.returncode == 0 or ('AssertionError: ' + must_fail) not in m.stderr:
                    print(m.stdout)
                    print(m.stderr)
                    raise SystemExit('DEMO ' + name + ': mutated source did not fail on "' + must_fail + '"')
                line = next((l for l in m.stderr.splitlines() if 'AssertionError' in l), m.stderr.strip())
                print('DEMO ' + name + ': failed as expected -> ' + line.strip())
        src, out = write_tree(tmp)
        javac(tmp, src, out, [harness])
        h = run(tmp, out, 'benchtest.Harness')
        print(h.stdout)
        if h.returncode != 0 or 'ALL PASS' not in h.stdout:
            print(h.stderr)
            raise SystemExit('harness failed')

        hook = tmp / 'HookHarness.java'
        hook.write_text(HOOK_HARNESS, encoding='utf-8')
        src, out = write_tree(tmp, stubs=True, hooks=True)
        javac(tmp, src, out, [hook])
        k = run(tmp, out, 'benchtest.HookHarness')
        print(k.stdout)
        if k.returncode != 0 or 'HOOK ALL PASS' not in k.stdout:
            print(k.stderr)
            raise SystemExit('hook harness failed')

        src, out = write_tree(tmp, stubs=True, hooks=True, runner=True)
        javac(tmp, src, out, [])
        print('PASS compile BenchRunner + BenchAcmHooks against stubs')
        print('SOURCE PASS ' + str(source_checks()))
    finally:
        shutil.rmtree(tmp, ignore_errors=True)


if __name__ == '__main__':
    main()
