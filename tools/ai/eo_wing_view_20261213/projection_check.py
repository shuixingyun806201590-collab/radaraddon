"""Compile and execute the production axis projection against real MC Vec3/JOML.

No Minecraft/Forge or rendering fixtures are supplied. This verifies projection math,
not live camera hooks, OpenGL, gameplay, or a complete reobf/seal build.
"""
from pathlib import Path
import argparse
import os
import subprocess
import tempfile

ROOT = Path(__file__).resolve().parents[3]
SOURCE = ROOT / "src/main/java/com/yourname/radaraddon/client/eo/RackSeekerProjection.java"
CHECK = Path(__file__).with_suffix(".java")


def main():
    parser = argparse.ArgumentParser()
    parser.add_argument("--minecraft-runtime", type=Path, required=True)
    parser.add_argument("--javac", type=Path, required=True)
    args = parser.parse_args()
    client = args.minecraft_runtime / "client-mojmap-1.20.1.jar"
    if not client.is_file():
        raise SystemExit(f"Missing real Minecraft jar: {client}")
    jars = [client, *args.minecraft_runtime.glob("libraries/**/*.jar")]
    classpath = os.pathsep.join(map(str, jars))
    with tempfile.TemporaryDirectory(prefix="eo-wing-projection-") as directory:
        classes = Path(directory) / "classes"
        subprocess.run([str(args.javac), "--release", "17", "-proc:none", "-encoding", "UTF-8",
                        "-cp", classpath, "-d", str(classes), str(SOURCE), str(CHECK)], check=True)
        java = args.javac.with_name("java")
        subprocess.run([str(java), "-ea", "-cp", str(classes) + os.pathsep + classpath,
                        "RackSeekerProjectionCheck"], check=True)


if __name__ == "__main__":
    main()
