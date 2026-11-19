"""VSPEED-2 offline: the part of "terrain ahead of a fast ship" that needs no game (VsAheadMath).

Compiles src/main/java/com/yourname/radaraddon/vs2/VsAheadMath.java with tools/ai/vspeed2/VsAheadMathChecks.java and runs
the checks. The rest of VSPEED-2 (the generator's ground, VS's terrain, the chunk reads of what is carried fast) only
exists inside the game: tools/ai/vspeed2/realvs (TK-017).

Run: python tools/ai/test_vspeed2_ahead.py
"""
import pathlib
import shutil
import subprocess
import sys
import tempfile

ROOT = pathlib.Path(__file__).resolve().parents[2]
SRC = ROOT / "src/main/java/com/yourname/radaraddon/vs2/VsAheadMath.java"
CHECKS = ROOT / "tools/ai/vspeed2/VsAheadMathChecks.java"


def main():
    javac, java = shutil.which("javac"), shutil.which("java")
    if not javac or not java:
        print("FAIL no JDK on the path")
        return 1
    text = SRC.read_text(encoding="utf-8")
    bad = [t for t in ("net.minecraft", "org.valkyrienskies", "org.joml") if t in text]
    if bad:
        print("FAIL VsAheadMath must not use the game's types:", bad)
        return 1
    with tempfile.TemporaryDirectory() as tmp:
        r = subprocess.run([javac, "-nowarn", "-encoding", "UTF-8", "-d", tmp, str(SRC), str(CHECKS)], capture_output=True, text=True)
        if r.returncode != 0:
            print("FAIL compile\n" + r.stdout + r.stderr)
            return 1
        r = subprocess.run([java, "-cp", tmp, "VsAheadMathChecks"], capture_output=True, text=True, timeout=600)
        print(r.stdout.rstrip())
        if r.stderr.strip():
            print(r.stderr.rstrip())
        return r.returncode


if __name__ == "__main__":
    sys.exit(main())
