"""EW-11：CSV 29 列、生成计划、计数、统计、场景解析。

用法：python tools/ai/test_bench.py
      python tools/ai/test_bench.py --no-demo
JDK 从 RADAR_JAVAC / JAVA_HOME / PATH 找。
只编译 bench 纯类（无 net.minecraft / Forge / verr1）。
"""
import argparse
import os
import shutil
import subprocess
import sys
import tempfile
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
BENCH = ROOT / 'src/main/java/com/yourname/radaraddon/bench'
RES = ROOT / 'src/main/resources/radaraddon/bench'
PURE = [
    'BenchUnitSpec.java', 'BenchEndReason.java', 'BenchCraftPose.java', 'BenchSideSpec.java',
    'BenchScenario.java', 'BenchSpawnPlan.java', 'BenchCsv.java', 'BenchCsvRow.java',
    'BenchTally.java', 'BenchStats.java', 'BenchMspt.java', 'BenchBuild.java',
    'BenchWriter.java', 'BenchPhase.java', 'BenchPendingSpawn.java',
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
    statsSkipAbort();
    writerOk();
    System.out.println("ALL PASS " + pass);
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


def compile_run(tmp: Path, extra_java: list[str], main: str) -> subprocess.CompletedProcess:
    src = tmp / 'src'
    out = tmp / 'out'
    src.mkdir(parents=True, exist_ok=True)
    out.mkdir(parents=True, exist_ok=True)
    pkg = src / 'com/yourname/radaraddon/bench'
    pkg.mkdir(parents=True, exist_ok=True)
    for name in PURE:
        shutil.copy2(BENCH / name, pkg / name)
    res = src / 'radaraddon/bench'
    res.mkdir(parents=True, exist_ok=True)
    if (RES / 's1_2v2_fighter.properties').is_file():
        shutil.copy2(RES / 's1_2v2_fighter.properties', res / 's1_2v2_fighter.properties')
    files = [str(p) for p in pkg.glob('*.java')]
    files.extend(extra_java)
    r = subprocess.run([tool('javac'), '-encoding', 'UTF-8', '-d', str(out), *files],
                       cwd=tmp, capture_output=True, text=True)
    if r.returncode != 0:
        print(r.stdout)
        print(r.stderr)
        raise SystemExit('javac failed')
    return subprocess.run([tool('java'), '-cp', str(out), main], cwd=tmp, capture_output=True, text=True)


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
        h = compile_run(tmp, [str(harness)], 'benchtest.Harness')
        print(h.stdout)
        if h.returncode != 0:
            print(h.stderr)
            raise SystemExit('harness failed')
        if 'ALL PASS' not in h.stdout:
            raise SystemExit('missing ALL PASS')
    finally:
        shutil.rmtree(tmp, ignore_errors=True)


if __name__ == '__main__':
    main()
