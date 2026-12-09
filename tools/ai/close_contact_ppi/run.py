#!/usr/bin/env python3
"""Run actual PPI contact projection/filter fragments and wall pick against Minecraft boundary fixtures."""
import argparse
from pathlib import Path
import sys
import tempfile

HERE = Path(__file__).resolve().parent
parser = argparse.ArgumentParser(description=__doc__)
parser.add_argument("--root", type=Path, default=HERE.parents[2], help="source checkout to test")
parser.add_argument("--expect-baseline", action="store_true", help="require reproduction in the original checkout")
args = parser.parse_args()
sys.path.insert(0, str(args.root / "tools/ai/airborne_reliability_regression"))
from contact_adapter_probe import STUBS, java_block
from track_probe import compile_probe, run

src = args.root / "src/main/java/com/yourname/radaraddon"
display = src / "client/display"
painter = (display/"AirbornePpiPainter.java").read_text(encoding="utf-8")
# Extract both actual painter loops up through their last geometry filter.
# Replace only what follows successful projection (texture drawing) with a recorded pixel.
fan_start = painter.index("private static void paintAesa(")
def projection_fragment(method, end):
    start = method.index("for (AirborneRadarTarget t : f.targets)")
    return method[start:method.index(end, start)] + "return new int[]{px,py}; } return null;"

harness = (HERE/"PpiCloseProbe.java.in").read_text(encoding="utf-8")
harness = harness.replace("/*DISK_PROJECTION*/", projection_fragment(painter[:fan_start], "contactN++;"))
harness = harness.replace("/*FAN_PROJECTION*/", projection_fragment(painter[fan_start:], "boolean selected ="))
fan = painter[fan_start:]
arcs = fan[fan.index("float a0 = nose - fovHalf;"):fan.index("fillFan(c, ox, oy, fanR, a0, a1,")]
harness = harness.replace("/*SCOPE_ARCS*/", arcs)
sweep = fan[fan.index("float sweep = AirbornePpiGeom.worldToDisplayAngle"):]
condition = sweep[sweep.index("if (")+4:sweep.index(") {")]
harness = harness.replace("/*SWEEP_GATE*/", condition)
fx = (display/"PpiFx.java").read_text(encoding="utf-8")
picker = (display/"SensorDisplayClientInteract.java").read_text(encoding="utf-8")
radius_line = next(line.strip() for line in picker.splitlines() if "final double BLIP_HIT_UV =" in line)
harness = harness.replace("/*HIT_RADIUS*/", radius_line)
harness = harness.replace("/*WALL_PICK*/", java_block(picker, "private static Long findAirborneTarget("))
station = (src/"client/screen/AirborneRadarScreen.java").read_text(encoding="utf-8")
station_pick = station[station.index("int plotSize = format == Format.ATTK"):]
start = "for (var t : plots)" if "for (var t : plots)" in station_pick else "for (var t : targets)"
harness = harness.replace("/*STATION_PICK*/", java_block(station_pick, start))
cache = (display/"SensorFeedCache.java").read_text(encoding="utf-8")
feed = java_block(cache, "public static final class AirborneFeed")
real_files = ["radar/AirborneTrackSlot", "radar/AirborneTrackFile", "radar/AirborneTrackQuality",
              "radar/AirborneRadarProfile", "radar/AirborneCaptureState", "radar/RadarObservation",
              "block/entity/AirborneRadarTarget", "client/display/AirborneContactStyle",
              "client/display/AirborneContactView", "client/display/AirborneDisplayRange", "client/display/AirbornePpiGeom"]
with tempfile.TemporaryDirectory(prefix="close-ppi-") as tmp:
    work = Path(tmp)
    java_files = [src/(name+".java") for name in real_files]
    for name, body in STUBS.items():
        if name.endswith("/SensorFeedCache.java"):
            body = body.replace("/*ACTUAL_FEED_DECLARATION*/", feed)
        elif name.endswith("/PpiFx.java"):
            start = body.index("public static float wrapDeg(")
            end = start + len(java_block(body, "public static float wrapDeg("))
            body = body[:start] + java_block(fx, "public static float wrapDeg(") + body[end:]
            body = body[:body.rindex("}")] + java_block(fx,"public static float angularDiffDeg(") + "\n}"
        elif name.endswith("/Minecraft.java"):
            body = body.replace("public LocalPlayer player;", "public LocalPlayer player; public net.minecraft.world.level.Level level;")
        path = work / "stubs" / name
        path.parent.mkdir(parents=True, exist_ok=True)
        path.write_text(body, encoding="utf-8")
        java_files.append(path)
    classes = compile_probe(work, java_files, {"PpiCloseProbe": harness})
    print(run(["java", "-cp", str(classes), "PpiCloseProbe", "baseline" if args.expect_baseline else "candidate"]).stdout.strip())
