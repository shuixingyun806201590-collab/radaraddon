"""Replay close-range server detection and pre-launch lock eligibility for all cockpit fits."""
import argparse
import re
import tempfile
from pathlib import Path

from contact_adapter_probe import java_block
from kernel_probe import SEAL_STUB, SENSOR, SOURCES
from tier_probe import java_sources
from track_probe import CLASSES, compile_probe, run
from unified_kernel_probe import PROBE as UNIFIED_FIXTURE


def main():
    here = Path(__file__).resolve().parent
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--root", type=Path, default=here.parents[2])
    root = parser.parse_args().root
    src = root / "src/main/java/com/yourname/radaraddon"
    context = (src / "radar/ScanContext.java").read_text(encoding="utf-8")
    scan_ops = (src / "radar/SensorScanOps.java").read_text(encoding="utf-8")
    radar = (src / "block/entity/AirborneRadarBlockEntity.java").read_text(encoding="utf-8")
    packet = (src / "network/AirborneRackFirePacket.java").read_text(encoding="utf-8")
    template = (here / "ClosePictureControl.java.in").read_text(encoding="utf-8")
    context_fields = re.findall(r"public (?:boolean closeAirborneHulls|double minRange\s*=\s*[^;]+);", context)
    parts = {
        "CONTEXT_FIELDS": "\n".join(context_fields),
        "PROFILE": java_block(context, "private static ScanContext profileRf("),
        "BEAM": java_block(context, "public ScanContext withBeam("),
        "QUERY": java_block(scan_ops, "public static RadarQuery queryFrom("),
        "ALLOW_REQUEST": java_block(radar, "private boolean inLockRange("),
        "ALLOW_RACK": java_block(packet, "static boolean stableRadarShot("),
    }
    for key, method in parts.items():
        template = template.replace("/*" + key + "*/", method)
    sources = java_sources(root, SENSOR, (*SOURCES, "RadarJamRules", "JamLockState"))
    sources += java_sources(root, "com.yourname.radaraddon.radar", (*CLASSES, "AirborneScanRaster"))
    config = (src / "combat/CombatRangeConfig.java").read_text(encoding="utf-8")
    ground_min = re.search(r"public static final int SEARCH_MIN_EFFECTIVE\s*=\s*\d+;", config).group(0)
    config_boundary = "package com.yourname.radaraddon.combat; public class CombatRangeConfig { " + ground_min + " }"
    with tempfile.TemporaryDirectory() as temp:
        output = compile_probe(Path(temp), sources, {
            "CombatRangeConfig": config_boundary, "SealLoad": SEAL_STUB,
            "UnifiedKernelProbe": UNIFIED_FIXTURE, "ClosePictureControl": template,
        })
        print(run(["java", "-cp", str(output), "ClosePictureControl"]).stdout.strip())


if __name__ == "__main__":
    main()
