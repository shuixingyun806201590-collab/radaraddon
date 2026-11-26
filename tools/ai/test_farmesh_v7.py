"""Repeatable standalone FarMesh V7 checks, not a Forge build or GPU test."""
import argparse
import json
import re
import shutil
import subprocess
import tempfile
import textwrap
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
JAVA = ROOT / "src/main/java/com/yourname/radaraddon/dhground"
SHADERS = ROOT / "src/main/resources/assets/radaraddon/shaders/core"
TESTS = ROOT / "tools/ai/farmesh"


def run(*args):
    subprocess.run([str(a) for a in args], check=True)


def tool(name):
    path = shutil.which(name)
    if not path:
        raise SystemExit("Required tool unavailable: " + name)
    return path


def java_checks(tmp):
    run(tool("javac"), "--release", "17", "-d", tmp,
        JAVA / "DhGroundMacroData.java", JAVA / "DhGroundMacroPlanner.java",
        TESTS / "MacroCheck.java", TESTS / "MacroPlannerCheck.java",
        JAVA / "client/DhGroundHighAir.java", TESTS / "HighAirDepthCheck.java")
    for name in ("MacroCheck", "MacroPlannerCheck",
                 "com.yourname.radaraddon.dhground.client.HighAirDepthCheck"):
        run(tool("java"), "-cp", tmp, name)


def pair(validator, tmp, name, vert, frag):
    v, f = tmp / (name + ".vert"), tmp / (name + ".frag")
    v.write_text(vert, encoding="utf-8")
    f.write_text(frag, encoding="utf-8")
    run(validator, "-l", v, f)


def embedded(source, name):
    text = re.search(r'String\s+' + name + r'\s*=\s*"""\n(.*?)"""\s*;', source, re.S)
    if text:
        return textwrap.dedent(text.group(1))
    literal = re.search(r'String\s+' + name + r'\s*=\s*("(?:[^"\\]|\\.)*")\s*;', source)
    if literal:
        return json.loads(literal.group(1))
    raise ValueError("Missing shader " + name)


def glsl_checks(tmp):
    validator = tool("glslangValidator")
    for name in ("far_high_sky", "far_mesh"):
        pair(validator, tmp, name,
             (SHADERS / (name + ".vsh")).read_text(encoding="utf-8"),
             (SHADERS / (name + ".fsh")).read_text(encoding="utf-8"))
    for name in ("DhGroundPackHdr", "DhGroundMeshAfterPack"):
        source = (JAVA / "client" / (name + ".java")).read_text(encoding="utf-8")
        pair(validator, tmp, name, embedded(source, "VSH"), embedded(source, "FSH"))
        if name == "DhGroundMeshAfterPack":
            pair(validator, tmp, "fog", embedded(source, "VSH"), embedded(source, "FOG_FSH"))


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--java-only", action="store_true",
                        help="Run data tests only; GLSL intentionally not validated.")
    args = parser.parse_args()
    with tempfile.TemporaryDirectory(prefix="farmesh-v7-") as folder:
        tmp = Path(folder)
        java_checks(tmp)
        if args.java_only:
            print("GLSL SKIPPED (--java-only); no full integration build performed.")
        else:
            glsl_checks(tmp)
            print("Standalone Java and GLSL checks passed; Forge and live GPU still untested.")


if __name__ == "__main__":
    main()
