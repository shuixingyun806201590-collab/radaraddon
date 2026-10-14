"""Pure IR capture rules and bomb-role checks. No Minecraft.

Run: python tools/ai/probe_ir_rules.py [--jdk <JDK directory>]
"""
import argparse
import os
from pathlib import Path
import shutil
import subprocess
import tempfile

SOURCE = r'''
package com.yourname.radaraddon.guidance.aam;
import com.yourname.radaraddon.guidance.BombRoleCatalog;
public class IrRuleProbe {
 static int fails;
 static void check(String name, boolean ok) {
  if (!ok) { fails++; System.out.println("FAIL "+name); }
  else System.out.println("OK "+name);
 }
 static int call(long own, long cue, long request, boolean permitted, boolean rack, boolean dim, boolean present,
   long generation, long seen, int age, int warm, double angle, double cone, double range, double maxRange,
   double heat, boolean occluded, boolean friend) {
  return IrCaptureRules.decide(own, cue, request, permitted, rack, dim, present, generation, seen, age, warm,
    angle, cone, range, maxRange, heat, 15000, occluded, friend);
 }
 public static void main(String[] args) {
  int hot=call(1, 9, 0, true, true, true, true, 4, 4, 0, 2, 3, 45, 100, 800, 20000, false, false);
  check("radar cue inside the seeker captures", hot==IrCaptureRules.CAPTURED);
  int radarOnly=call(1, 9, 0, true, true, true, true, 4, 4, 0, 2, 80, 45, 100, 800, 20000, false, false);
  check("radar cue outside the seeker does not capture", radarOnly==IrCaptureRules.FOV);
  int cold=call(1, 9, 0, true, true, true, true, 4, 4, 0, 2, 3, 45, 100, 800, 10, false, false);
  check("cold cue does not capture", cold==IrCaptureRules.COLD);
  int blocked=call(1, 9, 0, true, true, true, true, 4, 4, 0, 2, 3, 45, 100, 800, 20000, true, false);
  check("occluded cue does not capture", blocked==IrCaptureRules.OCCLUDED);
  int stale=call(1, 9, 0, true, true, true, true, 4, 4, 41, 2, 3, 45, 100, 800, 20000, false, false);
  check("expired cue does not capture", stale==IrCaptureRules.STALE);
  int none=call(1, 0, 0, true, true, true, true, 4, 4, 0, 2, 3, 45, 100, 800, 20000, false, false);
  check("no cue and no request stays unlocked", none==IrCaptureRules.NONE);
  int mismatch=call(1, 9, 8, true, true, true, true, 4, 4, 0, 2, 3, 45, 100, 800, 20000, false, false);
  check("request must match the cue", mismatch==IrCaptureRules.MISMATCH);
  int own=call(9, 9, 0, true, true, true, true, 4, 4, 0, 2, 3, 45, 100, 800, 20000, false, false);
  check("own ship is rejected", own==IrCaptureRules.OWN);
  int friend=call(1, 9, 0, true, true, true, true, 4, 4, 0, 2, 3, 45, 100, 800, 20000, false, true);
  check("friend is rejected", friend==IrCaptureRules.FRIEND);
  int denied=call(1, 9, 0, false, true, true, true, 4, 4, 0, 2, 3, 45, 100, 800, 20000, false, false);
  check("missing permission is rejected", denied==IrCaptureRules.DENIED);
  int gen=call(1, 9, 9, true, true, true, true, 4, 9, 0, 2, 3, 45, 100, 800, 20000, false, false);
  check("generation mismatch is rejected", gen==IrCaptureRules.STALE);
  int warm=call(1, 9, 0, true, true, true, true, 4, 4, 0, 1, 3, 45, 100, 800, 20000, false, false);
  check("warmup is not a lock", warm==IrCaptureRules.WARMUP);
  int request=call(1, 0, 9, true, true, true, true, 4, 4, 0, 2, 3, 45, 100, 800, 20000, false, false);
  check("a verified request can capture without a radar cue", request==IrCaptureRules.CAPTURED);
  int[] dumb={23,24,25,26,27,36,37,38,44,45};
  for (int kind : dumb) check("dumb bomb "+kind+" does not chase", BombRoleCatalog.role(kind)==BombRoleCatalog.DUMB
    && !BombRoleCatalog.mayChaseAircraft(kind));
  int[] guided={3,4,6,22,30};
  for (int kind : guided) check("guided bomb "+kind+" keeps its own role", BombRoleCatalog.role(kind)==BombRoleCatalog.GUIDED
    && !BombRoleCatalog.mayChaseAircraft(kind));
  check("trace starts disabled", !IrShotTrace.enabled());
  IrShotTrace.setEnabled(true);
  IrShotTrace.note(7, "request", "cue");
  IrShotTrace.note(7, "capture", "ok");
  String dump=IrShotTrace.dump();
  check("trace keeps the shot", dump.contains("7 request") && dump.contains("7 capture"));
  IrShotTrace.clear();
  check("trace clear drops lines", IrShotTrace.dump().isEmpty());
  IrShotTrace.setEnabled(false);
  if (fails!=0) { System.out.println("FAILED "+fails); System.exit(1); }
  System.out.println("ALL PASSED");
 }
}
'''


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--jdk")
    args = parser.parse_args()
    jdk = args.jdk or os.environ.get("JAVA_HOME")
    suffix = ".exe" if os.name == "nt" else ""
    javac = str(Path(jdk) / "bin" / ("javac" + suffix)) if jdk else shutil.which("javac")
    if not javac or not Path(javac).is_file():
        parser.error("No javac found; supply --jdk pointing to JDK 17 or newer")
    java = str(Path(javac).with_name("java" + suffix))
    root = Path(__file__).resolve().parents[2] / "src/main/java/com/yourname/radaraddon"
    names = [
        "guidance/aam/IrCaptureRules.java",
        "guidance/aam/IrCueClock.java",
        "guidance/aam/IrCueKey.java",
        "guidance/aam/IrShotTraceLine.java",
        "guidance/BombRoleCatalog.java",
    ]
    # IrShotTrace pulls Forge. The harness checks the rules and catalog only,
    # then a tiny local trace double is not used: compile IrShotTrace only if forge is absent by skipping it.
    files = [root / name for name in names]
    source = SOURCE.replace(
        "check(\"trace starts disabled\", !IrShotTrace.enabled());\n"
        "  IrShotTrace.setEnabled(true);\n"
        "  IrShotTrace.note(7, \"request\", \"cue\");\n"
        "  IrShotTrace.note(7, \"capture\", \"ok\");\n"
        "  String dump=IrShotTrace.dump();\n"
        "  check(\"trace keeps the shot\", dump.contains(\"7 request\") && dump.contains(\"7 capture\"));\n"
        "  IrShotTrace.clear();\n"
        "  check(\"trace clear drops lines\", IrShotTrace.dump().isEmpty());\n"
        "  IrShotTrace.setEnabled(false);\n  ",
        "")
    with tempfile.TemporaryDirectory(prefix="radar-ir-probe-") as folder:
        harness = Path(folder) / "IrRuleProbe.java"
        harness.write_text(source, encoding="utf-8")
        subprocess.run([javac, "-encoding", "UTF-8", "-d", folder, *map(str, files), str(harness)], check=True)
        subprocess.run([java, "-cp", folder, "com.yourname.radaraddon.guidance.aam.IrRuleProbe"], check=True)


if __name__ == "__main__":
    main()
