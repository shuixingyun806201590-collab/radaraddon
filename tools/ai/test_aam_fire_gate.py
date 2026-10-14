"""Stub fire-gate / redstone launch policy. No Minecraft.

Run: python tools/ai/test_aam_fire_gate.py [--jdk <JDK directory>]
"""
import argparse
import os
from pathlib import Path
import shutil
import subprocess
import tempfile

SOURCE = r'''
package com.yourname.radaraddon.client.hmd;
import com.yourname.radaraddon.guidance.aam.IrCaptureRules;
import com.yourname.radaraddon.guidance.aam.IrCaptureSession;
import com.yourname.radaraddon.guidance.aam.IrLockEpoch;
import com.yourname.radaraddon.guidance.aam.IrRackLaunchPolicy;
public class AamFireGateProbe {
 static int fails;
 static void check(String name, boolean ok) {
  if (!ok) { fails++; System.out.println("FAIL "+name); }
  else System.out.println("OK "+name);
 }
 public static void main(String[] args) {
  check("radar kind20/14 locks without IR ack", AamFireGate.isLocked(true, false, 20, -1, 0L, Long.MIN_VALUE, 10, 0, 0, 0, 0));
  check("radar kind20/14 space fires without IR ack", AamFireGate.spaceAction(true,
    AamFireGate.isLocked(true, false, 14, -1, 0L, Long.MIN_VALUE, 10, 0, 0, 0, 0))==2);
  check("radar with no lock cannot fire", !AamFireGate.isLocked(true, false, 0, IrCaptureRules.CAPTURED, 9, 12, 15, 5, 5, 3, 3));
  check("IR kind13 without ack cannot fire", !AamFireGate.isLocked(true, true, 9, -1, 0L, Long.MIN_VALUE, 10, 1, 1, 0, 1));
  check("IR matching CAPTURED can fire", AamFireGate.isLocked(true, true, 9, IrCaptureRules.CAPTURED, 9, 12, 15, 5, 5, 3, 3));
  check("IR wrong rack cannot fire", !AamFireGate.isLocked(true, true, 9, IrCaptureRules.CAPTURED, 9, 12, 15, 4, 5, 3, 3));
  check("2-tick delay ack accepted", AamFireGate.ackAcceptable(1, 1, 5, 5, 1, 3, 0));
  check("2-tick delay still locks", AamFireGate.isLocked(true, true, 9, IrCaptureRules.CAPTURED, 9, 12, 15, 5, 5, 1, 1));
  check("4-tick delay ack accepted", AamFireGate.ackAcceptable(1, 1, 5, 5, 1, 5, 0));
  check("4-tick delay still locks", AamFireGate.isLocked(true, true, 9, IrCaptureRules.CAPTURED, 9, 12, 16, 5, 5, 1, 1));
  check("reopen rejects old seq1", !AamFireGate.ackAcceptable(1, 2, 5, 5, 1, 1, 0));
  check("A-B-A rejects old A session", !AamFireGate.ackAcceptable(1, 3, 5, 5, 1, 1, 0));
  check("late ACK wrong rack ignored", !AamFireGate.ackAcceptable(1, 1, 4, 5, 3, 3, 0));
  check("older than accepted seq ignored", !AamFireGate.ackAcceptable(1, 1, 5, 5, 1, 4, 3));
  check("redstone captured bind keeps spawn", IrRackLaunchPolicy.keepSpawn(true, true));
  check("redstone captured unbound discards", !IrRackLaunchPolicy.keepSpawn(true, false));
  check("redstone LOAL spawn is kept", IrRackLaunchPolicy.keepSpawn(false, false));
  IrCaptureSession.clear();
  IrLockEpoch.clear();
  long ep=IrLockEpoch.observe(9, true);
  IrCaptureSession auto=IrCaptureSession.get(0, 13);
  auto.touch(0, 13, 9, ep, 20, true);
  int pulse=IrCaptureSession.judge(auto, 20, ep, 1, 0, 9, true, true, true, 3, 45, 100, 800, 20000, 15000, false, false);
  check("redstone single pulse is warmup", pulse==IrCaptureRules.WARMUP && auto.goodTicks==1);
  auto.touch(0, 13, 9, ep, 21, true);
  int second=IrCaptureSession.judge(auto, 21, ep, 1, 0, 9, true, true, true, 3, 45, 100, 800, 20000, 15000, false, false);
  check("redstone second pulse captures", second==IrCaptureRules.CAPTURED);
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
    files = [
        root / "guidance/aam/IrCaptureRules.java",
        root / "guidance/aam/IrCaptureKey.java",
        root / "guidance/aam/IrCaptureSession.java",
        root / "guidance/aam/IrLockEpoch.java",
        root / "guidance/aam/IrRackLaunchPolicy.java",
        root / "client/hmd/AamFireGate.java",
    ]
    with tempfile.TemporaryDirectory(prefix="radar-aam-gate-") as folder:
        harness = Path(folder) / "AamFireGateProbe.java"
        harness.write_text(SOURCE, encoding="utf-8")
        subprocess.run([javac, "-encoding", "UTF-8", "-d", folder, *map(str, files), str(harness)], check=True)
        subprocess.run([java, "-cp", folder, "com.yourname.radaraddon.client.hmd.AamFireGateProbe"], check=True)


if __name__ == "__main__":
    main()
