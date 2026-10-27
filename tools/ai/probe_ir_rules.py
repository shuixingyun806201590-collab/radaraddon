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
import com.yourname.radaraddon.client.hmd.AamFireGate;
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
  check("radar lock A does not veto infrared B", mismatch==IrCaptureRules.CAPTURED);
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
  IrCaptureSession.clear();
  IrLockEpoch.clear();
  long epoch=IrLockEpoch.observe(9, true);
  IrCaptureSession session=IrCaptureSession.get(3, 5);
  session.touch(3, 5, 9, epoch, 10, true);
  int one=IrCaptureSession.judge(session, 10, epoch, 1, 8, 9, true, true, true, 3, 45, 100, 800, 20000, 15000, false, false);
  check("one observation is still warming", one==IrCaptureRules.WARMUP && session.goodTicks==1);
  session.touch(3, 5, 9, epoch, 10, true);
  check("the same tick does not count twice", session.goodTicks==1);
  session.touch(3, 5, 9, epoch, 11, true);
  int two=IrCaptureSession.judge(session, 11, epoch, 1, 8, 9, true, true, true, 3, 45, 100, 800, 20000, 15000, false, false);
  check("two observations capture B while the cue is A", two==IrCaptureRules.CAPTURED);
  int bare=IrCaptureSession.judge(null, 11, epoch, 1, 8, 9, true, true, true, 3, 45, 100, 800, 20000, 15000, false, false);
  check("a request without a session is not warmed", bare==IrCaptureRules.WARMUP);
  session.touch(3, 5, 9, epoch, 11, false);
  int lostGeo=IrCaptureSession.judge(session, 11, epoch, 1, 8, 9, true, true, true, 80, 45, 100, 800, 20000, 15000, false, false);
  check("a failed observation clears warmup", session.goodTicks==0 && lostGeo==IrCaptureRules.FOV);
  IrLockEpoch.observe(9, false);
  long returned=IrLockEpoch.observe(9, true);
  check("a ship that leaves and returns changes epoch", returned!=epoch);
  int staleEpoch=IrCaptureSession.judge(session, 12, returned, 1, 8, 9, true, true, true, 3, 45, 100, 800, 20000, 15000, false, false);
  check("the old session does not survive the new epoch", staleEpoch==IrCaptureRules.STALE);
  check("insert without a world add is not a receipt", !new IrLaunchReceipt(false, true, false, true).committed());
  check("a removed entity is not a receipt", !new IrLaunchReceipt(true, true, true, true).committed());
  check("an unbound insert is not a receipt", !new IrLaunchReceipt(true, true, false, false).committed());
  check("an inserted bound entity is a receipt", new IrLaunchReceipt(true, true, false, true).committed());
  check("radar AAM locks without IR ack", AamFireGate.isLocked(true, false, 9, -1, 0L, Long.MIN_VALUE, 10, 0, 0, 0, 0));
  check("radar AAM space fires without IR ack", AamFireGate.spaceAction(true,
    AamFireGate.isLocked(true, false, 9, -1, 0L, Long.MIN_VALUE, 10, 0, 0, 0, 0))==2);
  check("IR without ack cannot fire", !AamFireGate.isLocked(true, true, 9, -1, 0L, Long.MIN_VALUE, 10, 1, 1, 0, 1));
  check("IR captured matching rack and session can fire", AamFireGate.isLocked(true, true, 9, IrCaptureRules.CAPTURED, 9, 12, 15, 5, 5, 3, 3));
  check("IR wrong rack cannot fire", !AamFireGate.isLocked(true, true, 9, IrCaptureRules.CAPTURED, 9, 12, 15, 4, 5, 3, 3));
  check("2-tick delay ack is acceptable", AamFireGate.ackAcceptable(1, 1, 5, 5, 1, 3, 0));
  check("2-tick delay still locks", AamFireGate.isLocked(true, true, 9, IrCaptureRules.CAPTURED, 9, 12, 15, 5, 5, 1, 1));
  check("4-tick delay ack is acceptable", AamFireGate.ackAcceptable(1, 1, 5, 5, 1, 5, 0));
  check("4-tick delay still locks", AamFireGate.isLocked(true, true, 9, IrCaptureRules.CAPTURED, 9, 12, 16, 5, 5, 1, 1));
  check("reopen session rejects old seq1", !AamFireGate.ackAcceptable(1, 2, 5, 5, 1, 1, 0));
  check("rack A-B-A rejects old A session", !AamFireGate.ackAcceptable(1, 3, 5, 5, 1, 1, 0));
  check("older than accepted seq ignored", !AamFireGate.ackAcceptable(1, 1, 5, 5, 1, 4, 3));
  check("wrong rack ack is ignored", !AamFireGate.ackAcceptable(1, 1, 4, 5, 3, 3, 0));
  check("stale ack older than hold is ignored", !AamFireGate.irCaptured(IrCaptureRules.CAPTURED, 9, 9, 1, 20, 5, 5, 3, 3));
  check("redstone LOAL keeps the round", IrRackLaunchPolicy.keepSpawn(false, false));
  check("redstone capture without bind discards", !IrRackLaunchPolicy.keepSpawn(true, false));
  check("redstone capture with bind keeps", IrRackLaunchPolicy.keepSpawn(true, true));
  IrCaptureSession auto=IrCaptureSession.get(0, 13);
  long autoEp=IrLockEpoch.observe(11, true);
  auto.touch(0, 13, 11, autoEp, 20, true);
  int pulse=IrCaptureSession.judge(auto, 20, autoEp, 1, 0, 11, true, true, true, 3, 45, 100, 800, 20000, 15000, false, false);
  check("redstone single pulse is warmup", pulse==IrCaptureRules.WARMUP && auto.goodTicks==1);
  auto.touch(0, 13, 11, autoEp, 21, true);
  int second=IrCaptureSession.judge(auto, 21, autoEp, 1, 0, 11, true, true, true, 3, 45, 100, 800, 20000, 15000, false, false);
  check("redstone second pulse captures", second==IrCaptureRules.CAPTURED);
  IrCaptureSession held=IrCaptureSession.get(4, 6);
  long heldEpoch=IrLockEpoch.observe(4, true);
  for (int t=1; t<=50; t++) held.touch(4, 6, 4, heldEpoch, t, true);
  int heldCode=IrCaptureSession.judge(held, 50, heldEpoch, 1, 8, 4, true, true, true, 3, 45, 100, 800, 20000, 15000, false, false);
  check("a continuous hold does not expire", heldCode==IrCaptureRules.CAPTURED);
  int gapCode=IrCaptureSession.judge(held, 53, heldEpoch, 1, 8, 4, true, true, true, 3, 45, 100, 800, 20000, 15000, false, false);
  check("a two-tick gap is stale", gapCode==IrCaptureRules.STALE);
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
        "guidance/aam/IrCaptureSession.java",
        "guidance/aam/IrCaptureKey.java",
        "guidance/aam/IrLockEpoch.java",
        "guidance/aam/IrLaunchReceipt.java",
        "guidance/aam/IrCueClock.java",
        "guidance/aam/IrCueKey.java",
        "guidance/aam/IrShotTraceLine.java",
        "guidance/BombRoleCatalog.java",
        "guidance/aam/IrRackLaunchPolicy.java",
        "client/hmd/AamFireGate.java",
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
