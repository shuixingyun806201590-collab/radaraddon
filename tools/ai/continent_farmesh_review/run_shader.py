#!/usr/bin/env python3
"""Compile and draw the production far_mesh program in a hidden local GLFW context.
Requires Java 17 and the Minecraft installation's LWJGL jars. Never launches the game.
"""
import argparse
import json
import os
from pathlib import Path
import subprocess

HERE = Path(__file__).resolve().parent
SHADERS = HERE.parents[2] / "src/main/resources/assets/radaraddon/shaders/core"


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--libraries", type=Path, required=True, help="Minecraft libraries directory")
    parser.add_argument("--output", type=Path, required=True)
    parser.add_argument("--natives", default="natives-windows", help="LWJGL native classifier")
    args = parser.parse_args()
    jars = []
    for lib in ("lwjgl", "lwjgl-glfw", "lwjgl-opengl"):
        for suffix in ("", "-" + args.natives):
            jar = args.libraries / "org/lwjgl" / lib / "3.3.1" / (lib + "-3.3.1" + suffix + ".jar")
            if not jar.is_file():
                parser.error("missing " + str(jar))
            jars.append(str(jar))
    args.output.mkdir(parents=True, exist_ok=True)
    bindings = args.output / "bindings.txt"
    data = json.loads((SHADERS / "far_mesh.json").read_text(encoding="utf-8"))
    lines = ["attribute " + a for a in data["attributes"]]
    lines += ["sampler " + s["name"] for s in data["samplers"]]
    for u in data["uniforms"]:
        if len(u["values"]) != u["count"]:
            raise ValueError("invalid uniform count for " + u["name"])
        lines.append(u["type"] + " " + u["name"] + " " + " ".join(map(str, u["values"])))
    bindings.write_text("\n".join(lines), encoding="utf-8")
    cp = os.pathsep.join(jars)
    subprocess.run(["javac", "-J-Xmx96m", "--release", "17", "-encoding", "UTF-8", "-d", str(args.output),
                    "-cp", cp, str(HERE / "FarMeshShaderReview.java")], check=True)
    result = subprocess.run(["java", "-Xmx96m", "-cp", str(args.output) + os.pathsep + cp,
                             "FarMeshShaderReview", str(SHADERS), str(bindings)],
                            stdout=subprocess.PIPE, stderr=subprocess.STDOUT)
    (args.output / "shader.log").write_bytes(result.stdout)
    print(result.stdout.decode(errors="replace").rstrip())
    return result.returncode


if __name__ == "__main__":
    raise SystemExit(main())
