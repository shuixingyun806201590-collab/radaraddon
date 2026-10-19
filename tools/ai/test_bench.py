"""EW-11：CSV 29 列、生成计划、计数、统计、场景解析。
PL004-W3：舰船目标键（ships/requirePiloted/requireRadiating）、-w3.csv、辐射采样窗口、射击门计数。

用法：python tools/ai/test_bench.py
      python tools/ai/test_bench.py --no-demo
JDK 从 RADAR_JAVAC / JAVA_HOME / PATH 找。
只编译 bench 纯类（无 net.minecraft / Forge / verr1）。
演示（默认跑，--no-demo 跳过）：EW-11 的 SETTLE 演示；W3 对真实源码做两处变异
（JAMMER 也计入、静默窗口改数"无"的采样），各自对应的用例必须失败，变异只在临时目录。
"""
from __future__ import annotations

import argparse
import os
import re
import shutil
import subprocess
import sys
import tempfile
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
BENCH = ROOT / 'src/main/java/com/yourname/radaraddon/bench'
RES = ROOT / 'src/main/resources/radaraddon/bench'
GATE = ROOT / 'src/main/java/com/yourname/radaraddon/deadlystrike/DsFireGate.java'
EMITTER_KIND = ROOT / 'src/main/java/com/yourname/radaraddon/guidance/RadiatingEmitterKind.java'
PURE = [
    'BenchUnitSpec.java', 'BenchEndReason.java', 'BenchCraftPose.java', 'BenchSideSpec.java',
    'BenchScenario.java', 'BenchSpawnPlan.java', 'BenchCsv.java', 'BenchCsvRow.java',
    'BenchTally.java', 'BenchStats.java', 'BenchMspt.java', 'BenchBuild.java',
    'BenchWriter.java', 'BenchPhase.java', 'BenchPendingSpawn.java',
    # PL004-W3 纯类
    'BenchShipSpec.java', 'BenchW3Csv.java', 'BenchRadiatingWindow.java',
    'BenchShotCounter.java', 'BenchShotKind.java',
    # ACM 训练：内联单位 / duel 参数（纯类）
    'BenchInline.java', 'BenchInlineUnits.java', 'BenchDuelArgs.java',
]
W3_PURE = ['BenchShipSpec.java', 'BenchW3Csv.java', 'BenchRadiatingWindow.java',
           'BenchShotCounter.java', 'BenchShotKind.java']
C9_NAMES = re.compile(r'\b(?:Tactical\w*|TargetReservations|TeamContactTable|WingReassign|ShipBrainCursor)\b')

# 变异演示：(名字, 文件, 原文, 替换, 必须失败的用例名)
MUTATIONS = [
    ('jammer counted', 'BenchRadiatingWindow.java',
     'if (kindName == null || "JAMMER".equals(kindName)) return false;',
     'if (kindName == null) return false;',
     'jammer not counted'),
    ('silent windows count silent samples', 'BenchRadiatingWindow.java',
     '} else if (samples > 0 && last) {',
     '} else {',
     'window silent windows 2'),
    ('duel ignores 1v1/2v2', 'BenchScenario.java',
     'BenchScenario s = withUnits(List.of(new BenchUnitSpec(blueUnit, perSide)),',
     'BenchScenario s = withUnits(List.of(new BenchUnitSpec(blueUnit, 2)),',
     'duel 1v1: one per side, scenario rounds/seed'),
]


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
import java.io.*;
import java.nio.file.*;
import java.util.*;

public class Harness {
  static int pass = 0;
  static void ok(String n) { pass++; System.out.println("PASS " + n); }
  static void check(boolean c, String n) { if (!c) throw new AssertionError(n); ok(n); }

  public static void main(String[] a) throws Exception {
    csv29();
    parseMissing();
    unitsUnset();
    spawnPlan();
    tallySettle();
    tallyOnce();
    tallyShipyard();
    tallyUnattr();
    tallyCensus();
    statsSkipAbort();
    writerOk();
    // ---- PL004-W3 ----
    w3HeaderExact();
    w3ParseShips();
    w3ShipsCountZero();
    w3ShipsBadKey();
    w3BadBool();
    w3UnitsStillRequired();
    w3OldUnchanged();
    w3RepoFiles();
    w3FilledSead();
    w3WithRun();
    w3WindowSeq();
    w3WindowJammer();
    w3CsvRows();
    w3Stats();
    w3ShotCounter();
    w3TallyTicks();
    // ---- ACM 训练：内联单位 / duel ----
    inlineUnitsParse();
    inlineOverride();
    duelCounts();
    System.out.println("ALL PASS " + pass);
  }

  static final String EW11_HEADER = "scenario,scenarioVersion,build,round,seed,dim,startGameTime,fightTicks,endReason,"
      + "bluePiloted,redPiloted,blueAlive,redAlive,blueKills,redKills,blueLosses,redLosses,unattributedKills,removedOther,"
      + "blueDmgMass,redDmgMass,blueDmgBlocks,redDmgBlocks,friendlyDmgMass,unattributedDmgMass,msptP50,msptP95,msptMax,avgTickMs";
  static final String W3_HEADER =
      "scenario,round,seed,shotsAgmGate,shotsLittleBombGate,targetRadiatingSamples,targetSilentWindows,targetLostTick,firstHitTick";

  static void w3HeaderExact() {
    check(BenchCsv.HEADER.equals(EW11_HEADER), "ew11 main header unchanged");
    check(BenchW3Csv.HEADER.equals(W3_HEADER), "w3 header exact");
  }

  static Properties shipProps() {
    Properties p = baseProps();
    p.setProperty("blue.units", "ns:atk*4");
    p.remove("red.units");
    p.setProperty("red.ships", "taov_core-radar_ship*1");
    p.setProperty("red.stayStatic", "true");
    p.setProperty("red.requirePiloted", "false");
    p.setProperty("red.requireRadiating", "true");
    return p;
  }

  static void expectIae(Properties p, String key, String name) {
    try {
      BenchScenario.fromProperties(p, "bad.properties");
      throw new AssertionError(name + ": should throw");
    } catch (IllegalArgumentException e) {
      check(e.getMessage() != null && e.getMessage().contains(key), name);
    }
  }

  static void w3ParseShips() {
    BenchScenario s = BenchScenario.fromProperties(shipProps(), "w3.properties");
    BenchSideSpec r = s.red();
    check(r.ships().equals(List.of(new BenchShipSpec("taov_core-radar_ship", 1))), "ships parsed");
    check(r.units().isEmpty() && !r.unitsUnset() && !r.shipsUnset(), "ships side needs no units");
    check(!r.requirePiloted() && r.requireRadiating() && r.stayStatic(), "requirePiloted/requireRadiating parsed");
    check(s.blue().requirePiloted() && !s.blue().requireRadiating() && s.blue().ships().isEmpty(), "new keys default on other side");
    check("red".equals(s.targetTeam()) && !s.unitsUnset() && !s.shipsUnset(), "target team is the ships side");
    Properties p = shipProps();
    p.setProperty("red.units", "ns:x*1");
    p.setProperty("red.ships", "a-b*2; c-d");
    BenchScenario both = BenchScenario.fromProperties(p, "both.properties");
    check(both.red().units().size() == 1
        && both.red().ships().equals(List.of(new BenchShipSpec("a-b", 2), new BenchShipSpec("c-d", 1))), "units and ships together");
    check(both.craftCount() == 4 + 1 + 3, "craftCount includes ships");
    Properties u = shipProps();
    u.setProperty("red.ships", "unset");
    BenchScenario un = BenchScenario.fromProperties(u, "unset.properties");
    check(un.shipsUnset() && un.red().ships().isEmpty() && "red".equals(un.targetTeam()), "ships unset placeholder");
  }

  static void w3ShipsCountZero() {
    Properties p = shipProps();
    p.setProperty("red.ships", "taov_core-radar_ship*0");
    expectIae(p, "red.ships", "ships count 0 throws with key name");
    p.setProperty("red.ships", "taov_core-radar_ship*-2");
    expectIae(p, "red.ships", "ships count negative throws with key name");
    p.setProperty("red.ships", "taov_core-radar_ship*x");
    expectIae(p, "red.ships", "ships count not int throws with key name");
  }

  static void w3ShipsBadKey() {
    for (String bad : new String[]{"nodash*1", "-lead*1", "trail-*1", "has space-x*1", "a-b,c*1"}) {
      Properties p = shipProps();
      p.setProperty("red.ships", bad);
      expectIae(p, "red.ships", "bad schematic key throws with key name: " + bad);
    }
    Properties p = shipProps();
    p.setProperty("blue.ships", "oops*1");
    expectIae(p, "blue.ships", "bad schematic key on blue names blue.ships");
  }

  static void w3BadBool() {
    Properties p = shipProps();
    p.setProperty("red.requireRadiating", "ture");
    expectIae(p, "red.requireRadiating", "bad requireRadiating throws with key name");
    p = shipProps();
    p.setProperty("red.requirePiloted", "no");
    expectIae(p, "red.requirePiloted", "bad requirePiloted throws with key name");
  }

  static void w3UnitsStillRequired() {
    Properties p = baseProps();
    p.remove("red.units");
    expectIae(p, "red.units", "no ships: units still required (EW-11)");
  }

  static void w3OldUnchanged() throws Exception {
    Properties p = baseProps();
    p.setProperty("blue.units", "ns:a*2");
    p.setProperty("red.units", "ns:b*2");
    BenchScenario s = BenchScenario.fromProperties(p, "old.properties");
    BenchSideSpec ew11Blue = new BenchSideSpec("blue", 1, 0, 200, -1000, 0, 80, 0, 0,
        List.of(new BenchUnitSpec("ns:a", 2)), false, false);
    BenchSideSpec ew11Red = new BenchSideSpec("red", 2, 0, 200, 1000, 180, 80, 0, 0,
        List.of(new BenchUnitSpec("ns:b", 2)), false, false);
    check(s.blue().equals(ew11Blue) && s.red().equals(ew11Red), "no new keys: side spec == EW-11 constructor");
    check(s.targetTeam() == null && !s.shipsUnset(), "no new keys: no target team, no -w3.csv");
    // 生成计划：按 EW-11 原算法重算（同一 Random 抽取顺序），逐项相等且全是飞机
    List<BenchCraftPose> got = BenchSpawnPlan.plan(s, 7);
    List<BenchCraftPose> want = new ArrayList<>();
    Random rng = new Random(7);
    for (BenchSideSpec side : List.of(s.blue(), s.red())) {
      int n = 0;
      for (BenchUnitSpec u : side.units()) {
        for (int i = 0; i < u.count(); i++) {
          double x = side.ox() + n * side.sx() + (rng.nextDouble() * 2.0 - 1.0) * 40;
          double y = side.oy() + n * side.sy();
          double z = side.oz() + n * side.sz() + (rng.nextDouble() * 2.0 - 1.0) * 40;
          double h = side.headingDeg() + (rng.nextDouble() * 2.0 - 1.0) * 5;
          want.add(new BenchCraftPose(side.team(), u.unit(), x, y, z, h));
          n++;
        }
      }
    }
    check(got.equals(want), "no new keys: spawn plan == EW-11 algorithm");
    boolean anyShip = false;
    for (BenchCraftPose c : got) anyShip |= c.ship();
    check(!anyShip, "no new keys: no ship poses");
  }

  static void w3RepoFiles() throws Exception {
    BenchScenario s1 = BenchScenario.parse(Paths.get("src/radaraddon/bench/s1_2v2_fighter.properties"));
    check(s1.blue().ships().isEmpty() && s1.red().ships().isEmpty()
        && s1.blue().requirePiloted() && s1.red().requirePiloted()
        && !s1.blue().requireRadiating() && !s1.red().requireRadiating()
        && s1.targetTeam() == null && !s1.shipsUnset(), "repo s1 file: W3 defaults");
    BenchScenario sead = BenchScenario.parse(Paths.get("src/radaraddon/bench/w3_sead_4v1.properties"));
    check("w3_sead_4v1".equals(sead.id()) && sead.fightTicks() == 6000 && sead.rounds() == 20, "repo sead file basics");
    check(sead.unitsUnset() && sead.shipsUnset(), "repo sead file: units/ships unset until user picks");
    check(sead.red().stayStatic() && !sead.red().requirePiloted() && sead.red().requireRadiating()
        && "red".equals(sead.targetTeam()), "repo sead red side flags");
    check(Math.abs(sead.red().oz() - sead.blue().oz()) == 6000.0, "repo sead distance 6000");
    BenchScenario torp = BenchScenario.parse(Paths.get("src/radaraddon/bench/w3_torpedo_2v1.properties"));
    check("w3_torpedo_2v1".equals(torp.id()) && torp.rounds() == 20, "repo torpedo file basics");
    check(torp.unitsUnset() && torp.shipsUnset(), "repo torpedo file: units/ships unset until user picks");
    check(!torp.red().stayStatic() && !torp.red().requirePiloted() && !torp.red().requireRadiating()
        && "red".equals(torp.targetTeam()), "repo torpedo red side flags");
  }

  static void w3FilledSead() throws Exception {
    Properties p = new Properties();
    try (Reader r = Files.newBufferedReader(Paths.get("src/radaraddon/bench/w3_sead_4v1.properties"))) {
      p.load(r);
    }
    p.setProperty("blue.units", "ns:atk*4");
    p.setProperty("red.ships", "taov_core-radar_ship*1");
    BenchScenario s = BenchScenario.fromProperties(p, "filled.properties");
    check(!s.unitsUnset() && !s.shipsUnset() && s.craftCount() == 5, "filled sead parses, 5 craft");
    List<BenchCraftPose> poses = BenchSpawnPlan.plan(s, 1);
    int ships = 0;
    for (BenchCraftPose c : poses) {
      if (!c.ship()) continue;
      ships++;
      check("red".equals(c.team()) && "taov_core-radar_ship".equals(c.unit()), "ship pose team/key");
      check(Math.abs(c.x() - s.red().ox()) <= 40.0001 && Math.abs(c.z() - s.red().oz()) <= 40.0001
          && c.y() == s.red().oy(), "ship pose within jitter of red origin");
      check(Math.abs(c.headingDeg() - s.red().headingDeg()) <= 5.0001, "ship heading within jitter");
    }
    check(ships == 1 && poses.size() == 5, "one ship pose after 4 aircraft");
    check(poses.equals(BenchSpawnPlan.plan(s, 1)), "ship plan: same seed same poses");
  }

  static void w3WithRun() {
    BenchScenario s = BenchScenario.fromProperties(shipProps(), "w3.properties");
    BenchScenario r = s.withRun(3, 7L);
    check(r.rounds() == 3 && r.seedBase() == 7L && r.red().equals(s.red()) && r.blue().equals(s.blue())
        && r.fightTicks() == s.fightTicks(), "run <id> 3 7 overrides only rounds/seedBase");
  }

  static boolean throwsIae(Runnable r) {
    try { r.run(); return false; } catch (IllegalArgumentException e) { return true; }
  }

  static void inlineUnitsParse() {
    List<BenchUnitSpec> u = BenchInline.units("taov:foo*2");
    check(u.size() == 1 && u.get(0).unit().equals("taov:foo") && u.get(0).count() == 2, "inline taov:foo*2");
    List<BenchUnitSpec> m = BenchInline.units("taov:a*1;taov:b");
    check(m.size() == 2 && m.get(1).unit().equals("taov:b") && m.get(1).count() == 1, "inline a*1;b (count defaults 1)");
    check(throwsIae(() -> BenchInline.units("unset")), "inline unset rejected");
    check(throwsIae(() -> BenchInline.units("taov:foo*0")), "inline count 0 rejected");
    check(throwsIae(() -> BenchInline.units("taov:foo*x")), "inline bad count rejected");
    check(throwsIae(() -> BenchInline.units("*2")), "inline empty unit rejected");
    BenchInlineUnits none = BenchInline.sides("");
    check(none.blue() == null && none.red() == null, "no inline units -> scenario file units");
    BenchInlineUnits one = BenchInline.sides("taov:a*2");
    check(one.blue().get(0).count() == 2 && one.red() == null, "blue only inline; red from file");
    BenchInlineUnits two = BenchInline.sides("  taov:a*2   taov:b*1 ");
    check(two.red().get(0).unit().equals("taov:b"), "blue + red inline");
    check(throwsIae(() -> BenchInline.sides("a b c")), "three unit words rejected");
  }

  static void inlineOverride() throws Exception {
    BenchScenario s1 = BenchScenario.parse(Paths.get("src/radaraddon/bench/s1_2v2_fighter.properties"));
    check(s1.unitsUnset(), "repo s1 units still unset (inline is how to fill them per run)");
    BenchInlineUnits u = BenchInline.sides("taov:f1*2 taov:f2*2");
    BenchScenario r = s1.withRun(3, 77L).withUnits(u.blue(), u.red());
    check(!r.unitsUnset() && r.rounds() == 3 && r.seedBase() == 77L && r.craftCount() == 4,
        "run s1 3 77 taov:f1*2 taov:f2*2 fills units for this run");
    check(r.blue().ox() == s1.blue().ox() && r.red().headingDeg() == s1.red().headingDeg()
        && r.blue().iff() == s1.blue().iff() && r.fightTicks() == s1.fightTicks(), "inline keeps geometry/iff/timing");
    BenchScenario half = s1.withUnits(BenchInline.units("taov:f1"), null);
    check(half.unitsUnset() && !half.blue().unitsUnset() && half.red().unitsUnset(), "blue-only inline leaves red as in file");
    BenchScenario again = BenchScenario.parse(Paths.get("src/radaraddon/bench/s1_2v2_fighter.properties"));
    check(again.unitsUnset(), "inline override does not touch the scenario file");
    check(s1.withUnits(null, null).equals(s1), "omitted inline args keep the scenario unchanged");
  }

  static void duelCounts() throws Exception {
    BenchScenario base = BenchScenario.parse(Paths.get("src/radaraddon/bench/" + BenchInline.DUEL_BASE + ".properties"));
    BenchDuelArgs a1 = BenchInline.duel("taov:f1 taov:f2 1v1");
    BenchScenario d1 = base.duel(a1.blueUnit(), a1.redUnit(), a1.perSide(), a1.rounds(), a1.seed());
    check(a1.perSide() == 1 && d1.craftCount() == 2 && d1.blue().units().get(0).count() == 1
        && d1.red().units().get(0).unit().equals("taov:f2") && d1.id().equals("duel_1v1")
        && d1.rounds() == base.rounds() && d1.seedBase() == base.seedBase(), "duel 1v1: one per side, scenario rounds/seed");
    BenchDuelArgs a2 = BenchInline.duel("taov:f1 taov:f2 2v2 5 42");
    BenchScenario d2 = base.duel(a2.blueUnit(), a2.redUnit(), a2.perSide(), a2.rounds(), a2.seed());
    check(a2.perSide() == 2 && d2.craftCount() == 4 && d2.rounds() == 5 && d2.seedBase() == 42L
        && d2.id().equals("duel_2v2"), "duel 2v2 5 42: two per side, rounds/seed from args");
    check(d2.blue().ox() == base.blue().ox() && d2.red().oz() == base.red().oz()
        && d2.blue().sx() == base.blue().sx() && d2.dimension().equals(base.dimension()), "duel uses s1_2v2_fighter geometry");
    List<BenchCraftPose> poses = BenchSpawnPlan.plan(d1, 1);
    check(poses.size() == 2, "duel 1v1 plans two spawns");
    check(BenchInline.duel("taov:f1 taov:f2 3v3").perSide() == 3, "duel 3v3: three per side");
    check(throwsIae(() -> BenchInline.duel("taov:f1 taov:f2 4v4")), "duel 4v4 rejected");
    check(throwsIae(() -> BenchInline.duel("taov:f1*2 taov:f2 1v1")), "duel unit with *count rejected");
    check(throwsIae(() -> BenchInline.duel("taov:f1 1v1")), "duel missing red unit rejected");
    check(throwsIae(() -> BenchInline.duel("taov:f1 taov:f2 1v1 0")), "duel rounds 0 rejected");
  }

  static void w3WindowSeq() {
    BenchRadiatingWindow w = new BenchRadiatingWindow();
    for (int v : new int[]{1, 1, 0, 0, 1, 0}) w.sample(v);
    check(w.radiatingSamples() == 3, "window radiating samples 3");
    check(w.silentWindows() == 2, "window silent windows 2");
    check(w.samples() == 6, "window samples 6");
    BenchRadiatingWindow lead = new BenchRadiatingWindow();
    for (int v : new int[]{0, 0, 1}) lead.sample(v);
    check(lead.silentWindows() == 0 && lead.radiatingSamples() == 1, "leading silence is not a window");
    check(!BenchRadiatingWindow.due(0) && BenchRadiatingWindow.due(20) && !BenchRadiatingWindow.due(21)
        && BenchRadiatingWindow.due(40), "sample every 20 ticks");
  }

  static int countEntries(long[] ids, String[] kinds, Set<Long> target) {
    int n = 0;
    for (int i = 0; i < ids.length; i++) if (BenchRadiatingWindow.counts(ids[i], kinds[i], target)) n++;
    return n;
  }

  static void w3WindowJammer() {
    Set<Long> target = Set.of(5L);
    check(!BenchRadiatingWindow.counts(5L, "JAMMER", target), "jammer not counted");
    check(BenchRadiatingWindow.counts(5L, "SEARCH", target) && BenchRadiatingWindow.counts(5L, "TRACKING", target)
        && BenchRadiatingWindow.counts(5L, "AIRBORNE", target), "search/tracking/airborne counted");
    check(!BenchRadiatingWindow.counts(6L, "SEARCH", target), "other ship not counted");
    BenchRadiatingWindow w = new BenchRadiatingWindow();
    w.sample(countEntries(new long[]{5, 5}, new String[]{"SEARCH", "JAMMER"}, target));
    w.sample(countEntries(new long[]{5}, new String[]{"JAMMER"}, target));
    check(w.radiatingSamples() == 1 && w.silentWindows() == 1, "jammer-only sample counts as silent");
  }

  static void w3CsvRows() {
    int cols = BenchW3Csv.HEADER.split(",", -1).length;
    check(cols == 9 && BenchW3Csv.COLUMNS.length == cols, "w3 header 9 cols");
    String r = BenchW3Csv.row("w3_sead_4v1", 3, 9L, 2, 0, 140, 0, -1, 1234);
    check(r.split(",", -1).length == cols, "w3 row cols == header cols");
    check(r.equals("w3_sead_4v1,3,9,2,0,140,0,-1,1234"), "w3 row values");
    String none = BenchW3Csv.row("w3_torpedo_2v1", 1, 1L, 0, 0, 0, 0, -1, -1);
    check(none.split(",", -1).length == cols, "w3 zero row cols == header cols");
    boolean metricsTail = BenchW3Csv.METRICS.length == cols - 3;
    for (int i = 0; metricsTail && i < BenchW3Csv.METRICS.length; i++) {
      metricsTail = BenchW3Csv.METRICS[i].equals(BenchW3Csv.COLUMNS[i + 3]);
    }
    check(metricsTail, "w3 metrics == columns after scenario,round,seed");
  }

  static void w3Stats() {
    List<String[]> rows = new ArrayList<>();
    rows.add(BenchW3Csv.statsCells(2, 0, 100, 1, -1, 500));
    rows.add(BenchW3Csv.statsCells(4, 0, 200, 3, 1000, -1));
    check(rows.get(0).length == BenchW3Csv.METRICS.length && "".equals(rows.get(0)[4]), "stats cells: -1 tick is blank");
    Map<String, String> s = BenchStats.summarize(rows, BenchW3Csv.METRICS);
    check("2".equals(s.get("n")), "w3 stats n");
    check(Math.abs(Double.parseDouble(s.get("shotsAgmGate.mean")) - 3.0) < 1e-9, "w3 stats agm mean");
    check(Math.abs(Double.parseDouble(s.get("targetSilentWindows.stddev")) - Math.sqrt(2.0)) < 1e-6, "w3 stats stddev");
    check("1".equals(s.get("targetLostTick.n")) && Math.abs(Double.parseDouble(s.get("targetLostTick.mean")) - 1000) < 1e-9,
        "w3 stats lost tick ignores -1");
  }

  static void w3ShotCounter() {
    BenchShotCounter.clear();
    BenchShotCounter.inc(BenchShotKind.AGM_GATE, 11L);
    check(BenchShotCounter.agmGate() == 0, "shot counter: not armed does nothing");
    BenchShotCounter.arm(List.of(11L, 12L));
    BenchShotCounter.inc(BenchShotKind.AGM_GATE, 11L);
    BenchShotCounter.inc(BenchShotKind.AGM_GATE, 99L);
    BenchShotCounter.inc(BenchShotKind.AGM_GATE, 0L);
    BenchShotCounter.inc(BenchShotKind.LITTLE_BOMB_GATE, 12L);
    check(!BenchShotCounter.pass(BenchShotKind.LITTLE_BOMB_GATE, 12L, false), "pass returns false unchanged");
    check(BenchShotCounter.pass(BenchShotKind.LITTLE_BOMB_GATE, 12L, true), "pass returns true unchanged");
    check(BenchShotCounter.agmGate() == 1 && BenchShotCounter.littleBombGate() == 2, "shot counter: bench shooters only, success only");
    BenchShotCounter.disarm();
    BenchShotCounter.inc(BenchShotKind.AGM_GATE, 11L);
    check(BenchShotCounter.agmGate() == 1, "shot counter: disarmed keeps value, stops counting");
    BenchShotCounter.arm(List.of(11L));
    check(BenchShotCounter.agmGate() == 0 && BenchShotCounter.littleBombGate() == 0, "shot counter: arm resets");
    BenchShotCounter.clear();
    check(!BenchShotCounter.armed(), "shot counter: clear disarms");
  }

  static void w3TallyTicks() {
    BenchTally t = new BenchTally();
    t.bind(1, "blue");
    t.bind(2, "red");
    t.setFightTick(5);
    t.noteDamage(2, 1, "MASS_FRACTION", 1);
    check(t.firstDamageTick("red") == -1, "first hit: SETTLE damage ignored");
    t.setFighting(true);
    t.setFightTick(40);
    t.noteDamage(2, 1, "MASS_FRACTION", 0.1);
    t.setFightTick(60);
    t.noteDamage(2, 1, "BLOCKS", 3);
    t.setFightTick(80);
    t.noteLost(2, 1, "SUNK");
    t.setFightTick(90);
    t.noteLost(2, 1, "DISCARDED");
    check(t.firstDamageTick("red") == 40 && t.firstLossTick("red") == 80, "first hit / first loss ticks");
    check(t.firstDamageTick("blue") == -1 && t.firstLossTick("blue") == -1, "no event -> -1");
    check(t.redLosses() == 1 && t.blueKills() == 1 && Math.abs(t.blueDmgMass() - 0.1) < 1e-9, "EW-11 tally unchanged by ticks");
    BenchTally y = new BenchTally();
    y.bind(2, "red");
    y.setFighting(true);
    y.setFightTick(30);
    y.noteLost(2, 0, "DELETED_BY_SHIPYARD");
    check(y.firstLossTick("red") == -1, "shipyard removal is not a loss tick");
  }

  static void csv29() {
    String[] cols = BenchCsv.HEADER.split(",", -1);
    check(cols.length == 29, "csv 29");
    check(cols[0].equals("scenario") && cols[28].equals("avgTickMs"), "csv names");
    String row = BenchCsv.row(
      "s","1","abc","1","1","d","0","0","TIMEOUT",
      "1","1","1","1","0","0","0","0","0","0",
      "0","0","0","0","0","0","1","2","3","4");
    check(row.split(",", -1).length == 29, "row 29");
  }

  static void parseMissing() throws Exception {
    Properties p = new Properties();
    p.setProperty("id", "x");
    try {
      BenchScenario.fromProperties(p, "t.properties");
      throw new AssertionError("missing should throw");
    } catch (IllegalArgumentException e) {
      check(e.getMessage() != null && e.getMessage().contains("version"), "missing key name");
    }
  }

  static void unitsUnset() throws Exception {
    Properties p = baseProps();
    p.setProperty("blue.units", "unset");
    p.setProperty("red.units", "");
    BenchScenario s = BenchScenario.fromProperties(p, "u.properties");
    check(s.unitsUnset(), "units unset");
  }

  static void spawnPlan() {
    Properties p = baseProps();
    p.setProperty("blue.units", "ns:a*2");
    p.setProperty("red.units", "ns:b*2");
    p.setProperty("jitterPos", "40");
    p.setProperty("jitterHeadingDeg", "5");
    BenchScenario s = BenchScenario.fromProperties(p, "p.properties");
    List<BenchCraftPose> a = BenchSpawnPlan.plan(s, 7);
    List<BenchCraftPose> b = BenchSpawnPlan.plan(s, 7);
    check(a.size() == 4 && a.equals(b), "same seed same poses");
    List<BenchCraftPose> c = BenchSpawnPlan.plan(s, 8);
    check(!a.equals(c), "seed+i differs");
    for (int i = 0; i < 2; i++) {
      BenchCraftPose pose = a.get(i);
      double bx = 0 + i * 80;
      double bz = -1000;
      check(Math.abs(pose.x() - bx) <= 40.0001, "jitter x");
      check(Math.abs(pose.z() - bz) <= 40.0001, "jitter z");
      check(Math.abs(pose.headingDeg() - 0) <= 5.0001, "jitter heading");
    }
  }

  static void tallySettle() {
    BenchTally t = new BenchTally();
    t.bind(1, "blue");
    t.bind(2, "red");
    t.setFighting(false);
    t.noteDamage(2, 1, "MASS_FRACTION", 9);
    t.noteLost(2, 1, "SUNK");
    check(t.blueDmgMass() == 0 && t.blueKills() == 0, "settle ignored");
    t.setFighting(true);
    t.noteDamage(2, 1, "MASS_FRACTION", 3);
    check(t.blueDmgMass() == 3, "fight counted");
  }

  static void tallyOnce() {
    BenchTally t = new BenchTally();
    t.bind(1, "blue");
    t.bind(2, "red");
    t.setFighting(true);
    t.noteLost(2, 1, "SUNK");
    t.noteLost(2, 1, "SUNK");
    check(t.blueKills() == 1 && t.redLosses() == 1, "once loss");
  }

  static void tallyShipyard() {
    BenchTally t = new BenchTally();
    t.bind(1, "blue");
    t.bind(2, "red");
    t.setFighting(true);
    t.noteLost(2, 1, "DELETED_BY_SHIPYARD");
    check(t.blueKills() == 0 && t.removedOther() == 1 && t.redLosses() == 0, "shipyard not kill");
  }

  static void tallyUnattr() {
    BenchTally t = new BenchTally();
    t.bind(2, "red");
    t.setFighting(true);
    t.noteDamage(2, 99, "MASS_FRACTION", 4);
    t.noteLost(2, 99, "SUNK");
    check(t.unattributedDmgMass() == 4 && t.unattributedKills() == 1, "unattributed");
  }

  static void tallyCensus() {
    BenchTally t = new BenchTally();
    t.bind(1, "blue");
    t.bind(2, "red");
    t.setFighting(false);
    check(!t.noteCensusLost(2), "census settle ignored");
    t.setFighting(true);
    check(t.noteCensusLost(2), "census first");
    check(!t.noteCensusLost(2), "census once");
    check(t.blueKills() == 1 && t.redLosses() == 1 && t.unattributedKills() == 0, "census is a kill");
    t.noteLost(2, 1, "SUNK");
    check(t.blueKills() == 1 && t.redLosses() == 1, "census then sunk not double");
    BenchTally u = new BenchTally();
    u.bind(1, "blue");
    u.bind(2, "red");
    u.setFighting(true);
    u.noteLost(2, 1, "SUNK");
    check(!u.noteCensusLost(2) && u.blueKills() == 1 && u.redLosses() == 1, "sunk then census skipped");
  }

  static void statsSkipAbort() {
    String[] h = BenchCsv.COLUMNS;
    List<String[]> rows = new ArrayList<>();
    rows.add(row("TIMEOUT", "10"));
    rows.add(row("ABORT_SPAWN", "99"));
    rows.add(row("BLUE_WIN", "20"));
    Map<String,String> s = BenchStats.summarize(rows, h);
    check("2".equals(s.get("n")), "stats skip abort n");
    double mean = Double.parseDouble(s.get("fightTicks.mean"));
    check(Math.abs(mean - 15.0) < 1e-6, "stats mean");
  }

  static void writerOk() throws Exception {
    Path dir = Files.createTempDirectory("benchcsv");
    BenchWriter w = new BenchWriter(dir.resolve("t.csv"), dir.resolve("t_SUMMARY.txt"));
    w.enqueue(new BenchCsvRow("s","1","b",1,1L,"d",0L,1,"TIMEOUT",1,1,1,1,0,0,0,0,0,0,0,0,0,0,0,0,1,1,1,1).toCsv());
    w.enqueueSummary("ok=1\n");
    w.requestStop();
    ok("writer enqueue");
  }

  static String[] row(String reason, String fight) {
    String[] r = new String[29];
    Arrays.fill(r, "0");
    r[0] = "s"; r[1] = "1"; r[2] = "b"; r[3] = "1"; r[4] = "1"; r[5] = "d";
    r[6] = "0"; r[7] = fight; r[8] = reason;
    return r;
  }

  static Properties baseProps() {
    Properties p = new Properties();
    p.setProperty("id", "s1");
    p.setProperty("version", "1");
    p.setProperty("dimension", "radaraddon:arena_sea");
    p.setProperty("rounds", "10");
    p.setProperty("seedBase", "1");
    p.setProperty("settleTicks", "200");
    p.setProperty("fightTicks", "36000");
    p.setProperty("spawnPerTick", "2");
    p.setProperty("jitterPos", "40");
    p.setProperty("jitterHeadingDeg", "5");
    p.setProperty("blue.iff", "1");
    p.setProperty("blue.origin", "0,200,-1000");
    p.setProperty("blue.headingDeg", "0");
    p.setProperty("blue.spacing", "80,0,0");
    p.setProperty("blue.units", "unset");
    p.setProperty("blue.stayStatic", "false");
    p.setProperty("red.iff", "2");
    p.setProperty("red.origin", "0,200,1000");
    p.setProperty("red.headingDeg", "180");
    p.setProperty("red.spacing", "80,0,0");
    p.setProperty("red.units", "unset");
    p.setProperty("red.stayStatic", "false");
    return p;
  }
}
'''

DEMO = r'''
package benchtest;
import com.yourname.radaraddon.bench.BenchTally;
public class Demo {
  public static void main(String[] a) {
    // 回归：没有 fighting 门闩时 SETTLE 伤害会被算进去（与卡上「SETTLE 计入」相反的错误实现演示）
    Broken t = new Broken();
    t.bind(1, "blue");
    t.bind(2, "red");
    t.noteDamage(2, 1, "MASS_FRACTION", 9);
    if (t.blueDmgMass != 9) throw new AssertionError("demo expected leak");
    // 真实类必须忽略 SETTLE
    BenchTally real = new BenchTally();
    real.bind(1, "blue");
    real.bind(2, "red");
    real.setFighting(false);
    real.noteDamage(2, 1, "MASS_FRACTION", 9);
    if (real.blueDmgMass() != 0) throw new AssertionError("real leaked settle");
    System.out.println("DEMO ok then deleted broken path");
  }
  static final class Broken {
    double blueDmgMass;
    void bind(long id, String team) {}
    void noteDamage(long t, long a, String k, double amt) { blueDmgMass += amt; }
  }
}
'''


# BenchScenario.hostedBy 引用 ServerPlayer；纯类测试只编译、不调用。
HOSTED_STUBS = {
    'net/minecraft/resources/ResourceLocation.java': '''package net.minecraft.resources;
public class ResourceLocation { @Override public String toString() { return "minecraft:overworld"; } }''',
    'net/minecraft/resources/ResourceKey.java': '''package net.minecraft.resources;
public class ResourceKey<T> { public ResourceLocation location() { return new ResourceLocation(); } }''',
    'net/minecraft/server/level/ServerLevel.java': '''package net.minecraft.server.level;
public class ServerLevel {
  public net.minecraft.resources.ResourceKey<?> dimension() { return new net.minecraft.resources.ResourceKey<>(); } }''',
    'net/minecraft/server/level/ServerPlayer.java': '''package net.minecraft.server.level;
public class ServerPlayer {
  public ServerLevel serverLevel() { return new ServerLevel(); }
  public double getX() { return 0; } public double getY() { return 64; } public double getZ() { return 0; } }''',
}


def compile_run(tmp: Path, extra_java: list[str], main: str,
                mutate: tuple[str, str, str] | None = None) -> subprocess.CompletedProcess:
    src = tmp / 'src'
    out = tmp / 'out'
    if src.exists():
        shutil.rmtree(src)
    if out.exists():
        shutil.rmtree(out)
    src.mkdir(parents=True, exist_ok=True)
    out.mkdir(parents=True, exist_ok=True)
    pkg = src / 'com/yourname/radaraddon/bench'
    pkg.mkdir(parents=True, exist_ok=True)
    for name in PURE:
        shutil.copy2(BENCH / name, pkg / name)
    if mutate is not None:
        name, old, new = mutate
        text = (pkg / name).read_text(encoding='utf-8')
        if text.count(old) != 1:
            raise SystemExit('mutation anchor not found once in ' + name + ': ' + old)
        (pkg / name).write_text(text.replace(old, new), encoding='utf-8')
    res = src / 'radaraddon/bench'
    res.mkdir(parents=True, exist_ok=True)
    for prop in RES.glob('*.properties'):
        shutil.copy2(prop, res / prop.name)
    files = [str(p) for p in pkg.glob('*.java')]
    files.extend(extra_java)
    for rel, text in HOSTED_STUBS.items():
        stub = src / rel
        stub.parent.mkdir(parents=True, exist_ok=True)
        stub.write_text(text, encoding='utf-8')
        files.append(str(stub))
    r = subprocess.run([tool('javac'), '--release', '17', '-encoding', 'UTF-8', '-d', str(out), *files],
                       cwd=tmp, capture_output=True, text=True)
    if r.returncode != 0:
        print(r.stdout)
        print(r.stderr)
        raise SystemExit('javac failed')
    return subprocess.run([tool('java'), '-cp', str(out), main], cwd=tmp, capture_output=True, text=True)


def source_checks() -> int:
    """验收 2 的源码侧事实（git diff 由审查者另核）。"""
    n = 0

    def ok(cond, name):
        nonlocal n
        if not cond:
            raise SystemExit('SOURCE FAIL ' + name)
        n += 1
        print('PASS source ' + name)

    gate = GATE.read_text(encoding='utf-8')
    hook_lines = [l for l in gate.splitlines() if 'BenchShotCounter' in l]
    # 10-18 起只在真实挂架发射成功（if (fired)）后计一次：小航弹、AGM 各一行
    ok(len(hook_lines) == 2 and gate.count('if (fired) {') >= 2, 'DsFireGate counts each gate once, only after a real rack launch')
    ok(sum('AGM_GATE' in l for l in hook_lines) == 1 and sum('LITTLE_BOMB_GATE' in l for l in hook_lines) == 1,
       'DsFireGate hooks: 1 AGM_GATE + 1 LITTLE_BOMB_GATE')
    ok('import com.yourname.radaraddon.bench' not in gate, 'DsFireGate adds no import line')
    verr = sorted(p.name for p in BENCH.glob('*.java') if 'com.verr1' in p.read_text(encoding='utf-8'))
    ok(verr == ['BenchTaovSpawner.java'], 'only BenchTaovSpawner references com.verr1 (' + ','.join(verr) + ')')
    c9 = sorted(p.name for p in BENCH.glob('*.java') if C9_NAMES.search(p.read_text(encoding='utf-8')))
    ok(not c9, 'bench/ references no C9 class (' + ','.join(c9) + ')')
    for name in W3_PURE:
        text = (BENCH / name).read_text(encoding='utf-8')
        ok(not re.search(r'import\s+(net\.minecraft|net\.minecraftforge|com\.verr1)', text), name + ' is pure')
    cmds = (BENCH / 'BenchCommands.java').read_text(encoding='utf-8')
    ok('Commands.literal("duel")' in cmds and cmds.count('StringArgumentType.greedyString()') == 3,
       'BenchCommands: run/probe inline units + duel take a greedy tail')
    probe = cmds[cmds.index('private static int probe('):]
    ok(probe.index('base.withUnits(') < probe.index('base.unitsUnset()'),
       'probe applies inline units before the unset check')
    ok('.executes(c -> run(c.getSource(), "s1_2v2_fighter"))' in cmds and '.executes(c -> probe(c.getSource(), null))' in cmds,
       'run/probe without args keep the old behaviour')
    runner = (BENCH / 'BenchRunner.java').read_text(encoding='utf-8')
    ok('public static synchronized String startDriven(' in runner and 'return start(server, operator, scene, null);' in runner,
       'BenchRunner.start unchanged for plain runs; startDriven for training')
    ok(runner.count('releaseAssigned();') == 2 and 'AcmGenomes.release(id)' in runner,
       'per-ship genome assignments released at cleanup and session end')
    begin = runner[runner.index('private void beginRound()'):runner.index('private void tickInner()')]
    ok('ArenaTeamRegistry.isActive()' in begin, 'driven session stops before a new round when an arena match is active')
    kinds = EMITTER_KIND.read_text(encoding='utf-8')
    ok(re.search(r'\bJAMMER\b', kinds) is not None, 'RadiatingEmitterKind still has JAMMER (string match in BenchRadiatingWindow)')
    return n


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument('--no-demo', action='store_true')
    args = ap.parse_args()
    tmp = Path(tempfile.mkdtemp(prefix='ew11-bench-'))
    try:
        if not args.no_demo:
            demo = tmp / 'Demo.java'
            demo.write_text(DEMO, encoding='utf-8')
            d = compile_run(tmp, [str(demo)], 'benchtest.Demo')
            print(d.stdout.strip() or d.stderr)
            if d.returncode != 0:
                raise SystemExit('demo failed')
        harness = tmp / 'Harness.java'
        harness.write_text(HARNESS, encoding='utf-8')
        if not args.no_demo:
            for name, fname, old, new, must_fail in MUTATIONS:
                m = compile_run(tmp, [str(harness)], 'benchtest.Harness', (fname, old, new))
                err = m.stderr
                if m.returncode == 0 or ('AssertionError: ' + must_fail) not in err:
                    print(m.stdout)
                    print(err)
                    raise SystemExit('DEMO ' + name + ': mutated source did not fail on "' + must_fail + '"')
                line = next((l for l in err.splitlines() if 'AssertionError' in l), err.strip())
                print('DEMO ' + name + ': failed as expected -> ' + line.strip())
        h = compile_run(tmp, [str(harness)], 'benchtest.Harness')
        print(h.stdout)
        if h.returncode != 0:
            print(h.stderr)
            raise SystemExit('harness failed')
        if 'ALL PASS' not in h.stdout:
            raise SystemExit('missing ALL PASS')
        print('SOURCE PASS ' + str(source_checks()))
    finally:
        shutil.rmtree(tmp, ignore_errors=True)


if __name__ == '__main__':
    main()
