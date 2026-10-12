"""Read-only aerodynamic probes against the actual Java kernel; requires JDK 17+.

Run: python tools/ai/probe_flight_kernel.py [--jdk <JDK directory>]
These are diagnostic observations, not assertions that current behavior is correct.
All compilation output is placed in a temporary directory and removed on exit.
"""
import argparse
import hashlib
import os
from pathlib import Path
import shutil
import subprocess
import tempfile

SOURCE = r'''package com.yourname.radaraddon.flight;
public class AeroProbe {
 static FlightSample sample(double bodyDeg, double aimDeg) {
  FlightSample s=new FlightSample(); s.aero=true; s.py=63; s.vx=5;
  s.bodyX=Math.cos(Math.toRadians(bodyDeg)); s.bodyZ=Math.sin(Math.toRadians(bodyDeg));
  s.desiredX=Math.cos(Math.toRadians(aimDeg)); s.desiredZ=Math.sin(Math.toRadians(aimDeg));
  s.maxSpeed=100; s.minSpeed=0; s.poweredDrag=1; s.coastDrag=1; s.structG=200;
  s.minControlSpeed=1; s.maxTurnDegPerTick=8; s.turnScale=1;
  s.maxDiveAngleDeg=89; s.maxAoADeg=20; s.overshootRad=Math.PI;
  return s;
 }
 static void run(String name, FlightSample s) {
  FlightWrite w=FlightKernelWork.integrate(s,1);
  System.out.printf(java.util.Locale.ROOT,
   "%s: v=(%.9f,%.9f,%.9f) speed=%.9f yaw=%.6f body=(%.9f,%.9f,%.9f) gravity=%s%n",
   name,w.vx,w.vy,w.vz,Math.sqrt(w.vx*w.vx+w.vy*w.vy+w.vz*w.vz),
   Math.toDegrees(Math.atan2(w.vz,w.vx)),w.bodyX,w.bodyY,w.bodyZ,w.gravity);
 }
 public static void main(String[] args) {
  run("aligned gravity=false",sample(0,0));
  FlightSample g=sample(0,0); g.gravity=true; run("aligned gravity=true",g);
  run("body20 aim20 no thrust/drag/loss",sample(20,20));
  run("aim0.49",sample(0,.49)); run("aim0.51",sample(0,.51));
  run("aim180",sample(0,180));
  FlightSample p=sample(20,20); p.coastDrag=.993; p.inducedK=.05; p.coastCap=5.25;
  run("medium-like coast body20",p);
  System.out.printf(java.util.Locale.ROOT,"density63=%.3f density1029=%.3f density3000=%.3f%n",
   FlightKernelWork.density(63),FlightKernelWork.density(1029),FlightKernelWork.density(3000));
 }
}'''


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--jdk", help="JDK directory containing bin/javac and bin/java")
    args = parser.parse_args()
    jdk = args.jdk or os.environ.get("JAVA_HOME")
    suffix = ".exe" if os.name == "nt" else ""
    javac = str(Path(jdk) / "bin" / ("javac" + suffix)) if jdk else shutil.which("javac")
    if not javac or not Path(javac).is_file():
        parser.error("No javac found; supply --jdk pointing to JDK 17 or newer")
    java = str(Path(javac).with_name("java" + suffix))
    root = Path(__file__).resolve().parents[2] / "src/main/java/com/yourname/radaraddon/flight"
    files = [root / name for name in ("FlightSample.java", "FlightWrite.java", "FlightKernelWork.java",
             "MunitionProfile.java", "MunitionState.java", "FlightCommand.java", "EnvironmentSnapshot.java",
             "FlightStepResult.java", "FlightScratch.java")]
    for file in files:
        print(file.name, "SHA256", hashlib.sha256(file.read_bytes()).hexdigest(), flush=True)
    with tempfile.TemporaryDirectory(prefix="radar-aero-probe-") as folder:
        harness = Path(folder) / "AeroProbe.java"
        harness.write_text(SOURCE, encoding="utf-8")
        subprocess.run([javac, "-encoding", "UTF-8", "-d", folder,
                        *map(str, files), str(harness)], check=True)
        subprocess.run([java, "-cp", folder, "com.yourname.radaraddon.flight.AeroProbe"], check=True)


if __name__ == "__main__":
    main()
