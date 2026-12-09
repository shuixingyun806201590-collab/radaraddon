"""Compile the production launch-orientation writer and check the native arrow render axes.

No temporary orientation logger is compiled. The reader in the fixture is the arrow rendering
convention, independent of the production atan2 writer. This is not a Forge launch test.
"""
from pathlib import Path
import argparse
import subprocess
import tempfile

ROOT = Path(__file__).resolve().parents[3]
JAVA = ROOT / "src/main/java/com/yourname/radaraddon"
parser = argparse.ArgumentParser()
parser.add_argument("source", nargs="?", type=Path,
                    default=JAVA / "AamDropSafe.java")
args = parser.parse_args()


def method(source, signature):
    start = source.index(signature)
    brace = source.index("{", start)
    depth = 0
    for i in range(brace, len(source)):
        depth += (source[i] == "{") - (source[i] == "}")
        if depth == 0:
            return source[start:i + 1]
    raise AssertionError("unterminated method " + signature)


writer = method(args.source.read_text(encoding="utf-8"),
                "private static void applyLook(Entity missile, Vec3 dir, boolean snapOld)")
harness = Path(__file__).with_name("Probe.java.in").read_text(encoding="utf-8")
harness = harness.replace("// WRITER", writer)
with tempfile.TemporaryDirectory(prefix="aam-orientation-") as tmp:
    temp = Path(tmp)
    source = temp / "Probe.java"
    source.write_text(harness, encoding="utf-8")
    subprocess.run(["java", "-m", "jdk.compiler/com.sun.tools.javac.Main", "-source", "17", "-target", "17",
                    "-Xlint:-options", "-encoding", "UTF-8", "-d", str(temp), str(source)], check=True)
    subprocess.run(["java", "-cp", str(temp), "Probe"], check=True)
