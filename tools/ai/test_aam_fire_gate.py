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
import com.yourname.radaraddon.guidance.aam.IrCaptureDetail;
import com.yourname.radaraddon.guidance.aam.IrCaptureRules;
import com.yourname.radaraddon.guidance.aam.IrCaptureView;
import com.yourname.radaraddon.guidance.aam.IrCaptureSession;
import com.yourname.radaraddon.guidance.aam.IrLockEpoch;
import com.yourname.radaraddon.guidance.aam.IrMotionHeat;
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
  // HUD reason under the gate: no reply, rejected reply, or the server's own reason.
  check("reason: nothing received is NO ACK", AamFireGate.reason(-1, Long.MIN_VALUE, Long.MIN_VALUE, 50, "").equals("NO ACK"));
  check("reason: old ack is NO ACK", AamFireGate.reason(IrCaptureRules.FOV, 30, Long.MIN_VALUE, 50, "FOV 30.0>18.0").equals("NO ACK"));
  check("reason: dropped by session rules is ACK REJ", AamFireGate.reason(-1, Long.MIN_VALUE, 48, 50, "").equals("ACK REJ"));
  check("reason: fresh ack shows server detail", AamFireGate.reason(IrCaptureRules.COLD, 49, Long.MIN_VALUE, 50, "COLD H0<15000").equals("COLD H0<15000"));
  check("reason: fresh ack without detail shows code", AamFireGate.reason(IrCaptureRules.OCCLUDED, 49, Long.MIN_VALUE, 50, "").equals("OCCL"));
  IrCaptureView v=new IrCaptureView();
  v.angle=23.44; v.cone=18; v.range=640; v.maxRange=1200; v.heat=0;
  check("detail FOV angle", IrCaptureDetail.of(IrCaptureRules.FOV, v, 15000).equals("FOV 23.4>18.0"));
  v.angle=5; v.range=1500;
  check("detail FOV range", IrCaptureDetail.of(IrCaptureRules.FOV, v, 15000).equals("FOV R1500>1200"));
  check("detail COLD", IrCaptureDetail.of(IrCaptureRules.COLD, v, 15000).equals("COLD H0<15000"));
  check("detail DENY guard", IrCaptureDetail.guard("rack-far").equals("DENY rack-far"));
  check("detail fits ack message", IrCaptureDetail.guard("x".repeat(200)).length()<=IrCaptureDetail.MAX_LEN);
  check("every code has a short name", !IrCaptureDetail.shortCode(IrCaptureRules.WARMUP).startsWith("?")
    && !IrCaptureDetail.shortCode(IrCaptureRules.STALE).startsWith("?"));
  // TAOV AI aircraft have no readable thruster: motion stands in for engine heat.
  double jet=300000, gate=jet*0.05;
  check("parked hull stays cold", IrMotionHeat.of(0, 0, jet)==0);
  check("drift under 5 b/s stays cold", IrMotionHeat.of(3, 3, jet)==0);
  check("falling wreck (vertical only) stays cold", IrMotionHeat.of(0.5, 0.5, jet)==0);
  check("slow flyer 10 b/s is hot", IrMotionHeat.of(10, 0, jet)>=gate);
  check("cruise 60 b/s is one jet", Math.abs(IrMotionHeat.of(36, 48, jet)-jet)<1e-6);
  check("fast flyer capped below a flare", IrMotionHeat.of(400, 0, jet)<2.5*jet);
  check("NaN speed is cold", IrMotionHeat.of(Double.NaN, 0, jet)==0);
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
        root / "guidance/aam/IrCaptureDetail.java",
        root / "guidance/aam/IrCaptureView.java",
        root / "guidance/aam/IrCaptureKey.java",
        root / "guidance/aam/IrCaptureSession.java",
        root / "guidance/aam/IrLockEpoch.java",
        root / "guidance/aam/IrMotionHeat.java",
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
