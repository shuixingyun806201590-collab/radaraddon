"""Pure IR launch-receipt rules and bomb-role checks. No Minecraft.

IR-R2 (2026-10-19): the ship-id capture rules (IrCaptureRules.decide / IrCaptureSession / IrLockEpoch /
IrCueClock) were replaced by the rack heat seeker; its behaviour is tested in tools/ai/test_ir_seeker_r2.py.
This probe keeps the parts that still exist: receipt/commit policy, code texts, fire gate, bomb roles.
(Before R2 this probe already failed to compile on the integration base.)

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
 public static void main(String[] args) {
  check("receipt commits only when added, present, alive and bound", new IrLaunchReceipt(true, true, false, true).committed()
    && !new IrLaunchReceipt(true, true, false, false).committed()
    && !new IrLaunchReceipt(true, true, true, true).committed()
    && !new IrLaunchReceipt(false, true, false, true).committed());
  check("captured launch keeps spawn only when committed", IrRackLaunchPolicy.keepSpawn(true, true) && !IrRackLaunchPolicy.keepSpawn(true, false));
  check("LOAL launch is never deleted", IrRackLaunchPolicy.keepSpawn(false, false));
  for (int code : new int[]{IrCaptureRules.CAPTURED, IrCaptureRules.NONE, IrCaptureRules.DENIED, IrCaptureRules.OWN, IrCaptureRules.FRIEND,
    IrCaptureRules.STALE, IrCaptureRules.LOST, IrCaptureRules.FOV, IrCaptureRules.COLD, IrCaptureRules.OCCLUDED, IrCaptureRules.WARMUP})
   check("code "+code+" has text and short name", !IrCaptureRules.message(code).isEmpty() && !IrCaptureDetail.shortCode(code).startsWith("?"));
  check("IR fire gate needs a fresh server CAPTURED, any heat source", AamFireGate.irCaptured(IrCaptureRules.CAPTURED, 0L, 0L, 10, 12, 5, 5, 2, 2)
    && !AamFireGate.irCaptured(IrCaptureRules.WARMUP, 9L, 9L, 10, 12, 5, 5, 2, 2)
    && !AamFireGate.irCaptured(IrCaptureRules.CAPTURED, 9L, 9L, 10, 30, 5, 5, 2, 2)
    && !AamFireGate.irCaptured(IrCaptureRules.CAPTURED, 9L, 9L, 10, 12, 5, 6, 2, 2));
  int[] dumb={23,24,25,26,27,36,37,38,44,45};
  for (int kind : dumb) check("dumb bomb "+kind+" does not chase", BombRoleCatalog.role(kind)==BombRoleCatalog.DUMB
    && !BombRoleCatalog.mayChaseAircraft(kind));
  int[] guided={3,4,6,22,30};
  for (int kind : guided) check("guided bomb "+kind+" keeps its own role", BombRoleCatalog.role(kind)==BombRoleCatalog.GUIDED
    && !BombRoleCatalog.mayChaseAircraft(kind));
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
        "guidance/aam/IrCaptureDetail.java",
        "guidance/aam/IrLaunchReceipt.java",
        "guidance/BombRoleCatalog.java",
        "guidance/aam/IrRackLaunchPolicy.java",
        "client/hmd/AamFireGate.java",
    ]
    files = [root / name for name in names]
    with tempfile.TemporaryDirectory(prefix="radar-ir-probe-") as folder:
        harness = Path(folder) / "IrRuleProbe.java"
        harness.write_text(SOURCE, encoding="utf-8")
        subprocess.run([javac, "-encoding", "UTF-8", "-d", folder, *map(str, files), str(harness)], check=True)
        subprocess.run([java, "-cp", folder, "com.yourname.radaraddon.guidance.aam.IrRuleProbe"], check=True)


if __name__ == "__main__":
    main()
