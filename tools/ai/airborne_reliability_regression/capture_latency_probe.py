#!/usr/bin/env python3
"""Measure real radar capture scheduling, with the f2c5e68 sources as a negative control.

Compiles production profile/track/cue/raster, the real radar kernel and unchanged
extracted BE query gating/raster/ingest/follow methods plus the server rack gate.
World/antenna/packet boundaries are fixtures. No Forge, VS flight or network-latency
claim is made. --baseline-root supplies the actual previous profile, track file
and BE; all other unchanged dependencies come from --root.
"""
from __future__ import annotations

import argparse
import csv
import io
import re
import tempfile
from pathlib import Path

from contact_adapter_probe import java_block
from kernel_probe import SEAL_STUB, SENSOR, SOURCES
from tier_probe import java_sources
from track_probe import CLASSES, compile_probe, run
from unified_kernel_probe import PROBE as KERNEL_FIXTURE


VEC = """package net.minecraft.world.phys;
public class Vec3 {
 public static final Vec3 ZERO=new Vec3(0,0,0); public final double x,y,z;
 public Vec3(double x,double y,double z){this.x=x;this.y=y;this.z=z;}
 public double lengthSqr(){return x*x+y*y+z*z;} public double length(){return Math.sqrt(lengthSqr());}
 public double horizontalDistanceSqr(){return x*x+z*z;} public double horizontalDistance(){return Math.sqrt(horizontalDistanceSqr());}
 public Vec3 scale(double n){return new Vec3(x*n,y*n,z*n);} public Vec3 normalize(){return scale(1/length());}
 public Vec3 add(Vec3 v){return new Vec3(x+v.x,y+v.y,z+v.z);} public Vec3 subtract(Vec3 v){return new Vec3(x-v.x,y-v.y,z-v.z);}
 public Vec3 cross(Vec3 v){return new Vec3(y*v.z-z*v.y,z*v.x-x*v.z,x*v.y-y*v.x);}
 public double distanceTo(Vec3 v){return subtract(v).length();}
}"""
MTH = """package net.minecraft.util; public class Mth {
 public static double clamp(double v,double lo,double hi){return Math.max(lo,Math.min(hi,v));}
 public static float clamp(float v,float lo,float hi){return Math.max(lo,Math.min(hi,v));}
}"""


def execute(root: Path, changed: Path, mode: str) -> str:
    here = Path(__file__).resolve().parent
    src = root / "src/main/java/com/yourname/radaraddon"
    old = changed / "src/main/java/com/yourname/radaraddon"
    be = (old / "block/entity/AirborneRadarBlockEntity.java").read_text(encoding="utf-8")
    context = (src / "radar/ScanContext.java").read_text(encoding="utf-8")
    ops = (src / "radar/SensorScanOps.java").read_text(encoding="utf-8")
    packet = (src / "network/AirborneRackFirePacket.java").read_text(encoding="utf-8")
    query_gate = be[be.index("        boolean scanned;"):be.index("        if (scanned) e.performScan")]
    methods = ["private boolean interleavedSearch(", "private int rasterStagger(",
               "private ScanContext rasterContext(", "private void acceptMeasuredFrame(",
               "private void tickLockFollow(", "private boolean inLockRange(",
               "public RadarObservation getRadarObservation(", "public long getPrimaryRadarLockId("]
    template = (here / "CaptureLatencyProbe.java.in").read_text(encoding="utf-8")
    replacements = {
        "BE_METHODS": "\n".join(java_block(be, declaration) for declaration in methods),
        "QUERY_GATE": query_gate,
        "MECH_INTERVAL": re.search(r"private static final int MECH_SCAN_INTERVAL\s*=\s*\d+;", be).group(0),
        "SCAN_METHODS": "\n".join(java_block(context, declaration) for declaration in (
            "public static Vec3 steer(", "public static Vec3 headingToDir(",
            "public static Vec3 dirFromHeadingPitch(", "public static double headingOf(",
            "public static double pitchOf(", "public static double normalizeAngle(")),
        "RACK_GATE": java_block(packet, "static boolean stableRadarShot("),
    }
    for name, code in replacements.items():
        template = template.replace("/*" + name + "*/", code)
    adapter = """package com.yourname.radaraddon.radar;
import java.util.*; import net.minecraft.world.phys.Vec3;
import com.yourname.radaraddon.sensor.*;
import com.yourname.radaraddon.block.entity.AirborneRadarTarget;
public class SensorScanOps {\n""" + java_block(ops, "public static List<AirborneRadarTarget> toAirborne(RadarFrame frame, Vec3 origin, RadarJamVerdict jam)")
    adapter += "\n" + java_block(ops, "private static int observationState(") + "\n}"
    sources = java_sources(root, SENSOR, (*SOURCES, "RadarJamRules", "JamLockState"))
    sources += [src / "radar" / (name + ".java") for name in (*CLASSES, "AirborneScanRaster", "AirborneScanSchedule", "AirborneScanCue")
                if name not in ("AirborneRadarProfile", "AirborneTrackFile")]
    sources += [old / "radar/AirborneRadarProfile.java", old / "radar/AirborneTrackFile.java",
                src / "block/entity/AirborneRadarTarget.java"]
    with tempfile.TemporaryDirectory(prefix="radar-capture-latency-") as temporary:
        output = compile_probe(Path(temporary), sources, {
            "SealLoad": SEAL_STUB, "UnifiedKernelProbe": KERNEL_FIXTURE,
            "Vec3": VEC, "Mth": MTH, "SensorScanOps": adapter, "CaptureLatencyProbe": template,
        })
        return run(["java", "-cp", str(output), "CaptureLatencyProbe", mode]).stdout


def rows(output: str) -> dict[tuple[str, ...], dict[str, int | str]]:
    lines = [line.removeprefix("ROW,") for line in output.splitlines() if line.startswith("ROW,")]
    fields = ("mode", "fit", "phase", "delay", "first", "request", "lock", "queries", "queryTicks", "rays", "postSearch", "postTrack")
    result = {}
    for row in csv.DictReader(io.StringIO("\n".join(lines)), fieldnames=fields):
        result[(row["mode"], row["fit"], row["phase"], row["delay"])] = {
            key: value if key == "queryTicks" else int(value) for key, value in row.items() if key != "mode"}
    return result


def main() -> None:
    here = Path(__file__).resolve().parent
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--root", type=Path, default=here.parents[2])
    parser.add_argument("--baseline-root", type=Path)
    parser.add_argument("--baseline-only", action="store_true", help="Apply the same fast-capture acceptance to old production code; expected failure")
    args = parser.parse_args()
    if args.baseline_only:
        if args.baseline_root is None:
            parser.error("--baseline-only requires --baseline-root")
        print(execute(args.root, args.baseline_root, "acceptance"), end="")
        return
    current_text = execute(args.root, args.root, "strict")
    current = rows(current_text)
    for line in current_text.splitlines():
        if not line.startswith("ROW,"):
            print(line)
    if args.baseline_root is None:
        print(f"CANDIDATE: {len(current)} production scheduling cases; no baseline comparison requested")
        return
    before = rows(execute(args.root, args.baseline_root, "measure"))
    if current.keys() != before.keys():
        raise AssertionError("baseline and candidate cases differ")
    for mode in ("TWS", "SCR"):
        for fit in range(1, 9):
            keys = [key for key in current if key[0] == mode and key[1] == str(fit)]
            old_times = [before[key]["lock"] - before[key]["first"] for key in keys]
            new_times = [current[key]["lock"] - current[key]["first"] for key in keys]
            old_request = [before[key]["lock"] - before[key]["request"] for key in keys]
            new_request = [current[key]["lock"] - current[key]["request"] for key in keys]
            improved = 0
            for key, prior, after in zip(keys, old_times, new_times):
                if after > prior:
                    raise AssertionError(f"capture became slower: {key}: {prior} -> {after}")
                if before[key]["queries"] != current[key]["queries"] or before[key]["queryTicks"] != current[key]["queryTicks"]:
                    raise AssertionError(f"query timing/count changed: {key}")
                improved += after < prior
            if mode == "TWS" and improved == 0:
                raise AssertionError(f"no actual TWS improvement for fit {fit}")
            print(f"COMPARE {mode:3} fit={fit} echo_to_lock={min(old_times)}..{max(old_times)}->{min(new_times)}..{max(new_times)} ticks "
                  f"request_to_lock={min(old_request)}..{max(old_request)}->{min(new_request)}..{max(new_request)} "
                  f"improved={improved}/{len(keys)} queries_per_361_ticks={min(current[key]['queries'] for key in keys)}..{max(current[key]['queries'] for key in keys)} "
                  f"query_ticks=identical")
    print(f"PASS same-state comparison: {len(current)} old/new cases; original query count and tick sequence preserved")


if __name__ == "__main__":
    main()
