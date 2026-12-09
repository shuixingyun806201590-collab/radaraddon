#!/usr/bin/env python3
"""Verify production runtime installation/serialization/fingerprinting with real Minecraft APIs."""
import argparse
from pathlib import Path
import subprocess
import tempfile
import struct
import zipfile

ROOT = Path(__file__).resolve().parents[3]
SOURCE = ROOT / "src/main/java/com/yourname/radaraddon"
GROUPS = {
    "worldgen/zone": ["ZoneDistanceTable", "ZoneTerrain", "ZoneFieldConstants", "TerrainWorldSnapshot", "TerrainWorldScope"],
    "worldgen/continent": ["ContinentGuide", "ContinentGuideBuilder", "ContinentTerrain", "ContinentShaping", "ContinentField",
                          "GuideMath", "GapFill", "ContinentRegion", "ContinentRegionDensity", "ContinentTransitionSampler",
                          "ContinentWorldOverlay", "TerrainBaseFingerprint"],
    "campaign": ["CampaignSingleZone"],
}


def allow_hook_fixture(runtime, folder):
    """Clear only the class ACC_FINAL flag so a getter/setter subclass can model the Mixin in this standalone harness."""
    name = "net/minecraft/world/level/levelgen/NoiseBasedChunkGenerator.class"
    with zipfile.ZipFile(runtime / "server-mojmap-1.20.1.jar") as jar:
        original = jar.read(name)
    data = bytearray(original)
    count = struct.unpack_from(">H", data, 8)[0]
    index, offset = 1, 10
    while index < count:
        tag = data[offset]
        offset += 1
        if tag == 1:
            size = struct.unpack_from(">H", data, offset)[0]
            offset += 2 + size
        elif tag in (3, 4, 9, 10, 11, 12, 17, 18):
            offset += 4
        elif tag in (5, 6):
            offset += 8
            index += 1
        elif tag in (7, 8, 16, 19, 20):
            offset += 2
        elif tag == 15:
            offset += 3
        else:
            raise ValueError("Unknown class-file constant tag " + str(tag))
        index += 1
    access = struct.unpack_from(">H", data, offset)[0]
    if not access & 0x10:
        raise ValueError("Fixture expected the official final generator class")
    struct.pack_into(">H", data, offset, access & ~0x10)
    target = Path(folder) / name
    target.parent.mkdir(parents=True)
    target.write_bytes(data)
    assert data[:offset] == original[:offset] and data[offset + 2:] == original[offset + 2:]
    print("HOOK_FIXTURE cleared_only_class_ACC_FINAL=true methods_fields_codec_unchanged=true", flush=True)


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--runtime", type=Path, required=True)
    parser.add_argument("--guide", type=Path)
    args = parser.parse_args()
    cp = (args.runtime / "classpath.txt").read_text().strip()
    guide = args.guide or args.runtime / "out12345/guide.bin"
    files = [SOURCE / group / (name + ".java") for group, names in GROUPS.items() for name in names]
    files += [ROOT / "tools/ai/terr2/ContinentBench.java", ROOT / "tools/ai/islands_runtime_review/RuntimeOverlayReview.java"]
    with tempfile.TemporaryDirectory(prefix="radaraddon-runtime-") as folder:
        allow_hook_fixture(args.runtime, folder)
        cp = folder + ":" + cp
        subprocess.run(["java", "-m", "jdk.compiler/com.sun.tools.javac.Main", "-source", "17", "-target", "17",
                        "-Xlint:-options", "-encoding", "UTF-8", "-proc:none", "-cp", cp, "-d", folder,
                        *map(str, files)], cwd=ROOT, check=True)
        subprocess.run(["java", "-ea", "-Xmx2g", "-XX:ActiveProcessorCount=8", "-cp", folder + ":" + cp,
                        "RuntimeOverlayReview", str(guide), folder + "/packs"], cwd=ROOT, check=True)


if __name__ == "__main__":
    main()
