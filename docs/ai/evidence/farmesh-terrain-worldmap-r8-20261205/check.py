"""Run the local comparisons against an unmodified 16d879e5 source tree."""
import argparse
import hashlib
import os
from pathlib import Path
import shutil
import subprocess
import sys
import tempfile

BUNDLE = Path(__file__).resolve().parent
WORLD_MAP = Path("src/main/java/com/yourname/radaraddon/client/worldmap")
SHADERS = Path("src/main/resources/assets/radaraddon/shaders/core")
HARNESS = Path("tools/ai/farmesh_cloud_regression/gl_harness.py")
INPUTS = {
    WORLD_MAP / "WorldMapSampler.java": "35f7a73fccb8b86a98660bd59cbf69d3d9d5cdc0",
    WORLD_MAP / "WorldMapCoords.java": "3915ea9ff1ae77b366ce2c18fb014a662825946d",
    SHADERS / "far_mesh.vsh": "b086dc867cab8fd8911fbfee35586b9bfdada6a7",
    SHADERS / "far_mesh.fsh": "0c9d6c8163bcd8b1604ae5b340e4cdbd0eea7c82",
    SHADERS / "far_mesh.json": "8c62862e347eab4d7e82eb773376dc4fd17c83a8",
    HARNESS: "4ea8f42710da089b905e448d6cd59344a63c197d",
}


def run(baseline, temporary):
    candidate = temporary / "candidate"
    original = temporary / "base"
    original.mkdir()
    for path, blob_id in INPUTS.items():
        # Git can check text files out with CRLF. The patch and blob IDs use LF.
        data = (baseline / path).read_bytes().replace(b"\r\n", b"\n")
        digest = hashlib.sha1(b"blob " + str(len(data)).encode() + b"\0" + data).hexdigest()
        if digest != blob_id:
            raise SystemExit(f"Baseline differs from 16d879e5: {path}")
        for tree in (original, candidate):
            dest = tree / path
            dest.parent.mkdir(parents=True, exist_ok=True)
            dest.write_bytes(data)
    for name in ("terrain.patch", "worldmap.patch"):
        subprocess.run(["git", "apply", str(BUNDLE / name)], cwd=candidate, check=True)

    for name in ("WorldMapSampler.java", "WorldMapCoords.java"):
        shutil.copy(original / WORLD_MAP / name, original / name)
    for name in ("verify.py", "WaterCheck.java"):
        shutil.copy(BUNDLE / "tests" / name, temporary / name)
    subprocess.run([sys.executable, str(temporary / "verify.py")], check=True)

    for driver in ("llvmpipe", "softpipe"):
        environment = dict(os.environ, GALLIUM_DRIVER=driver, LIBGL_ALWAYS_SOFTWARE="1")
        subprocess.run([
            sys.executable, str(BUNDLE / "tests/material_pass_probe.py"),
            "--harness", str((original / HARNESS).parent),
            "--base", str(original / SHADERS), "--candidate", str(candidate / SHADERS),
            "--report", str(temporary / (driver + ".json")),
        ], env=environment, check=True)


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("baseline", type=Path)
    args = parser.parse_args()
    with tempfile.TemporaryDirectory() as directory:
        run(args.baseline.resolve(), Path(directory))
