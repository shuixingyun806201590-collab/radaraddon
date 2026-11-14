"""World marks drawn through the pack's lit entity program keep a world-up normal for any camera attitude.

Runs the production WorldColorBuffer and WorldUpNormal on the named Minecraft BufferBuilder and RenderSystem.
--mutate re-runs with the old constant normal and expects the harness to fail.
"""
import argparse
import os
from pathlib import Path
import re
import subprocess
import tempfile
from zipfile import ZipFile

from test_bsl_vapour_material import CLIENT, ROOT, classpath

STUB = ("package com.yourname.radaraddon.client; public class ShaderPipelineCompat { static boolean active; "
        "public static boolean packInUse(){return active;} public static boolean shadowPass(){return false;} "
        "public static boolean emissivePack(){return false;} }")


def check_pack(oculus, bsl):
    shader = subprocess.check_output(["javap", "-c", "-p", "-cp", str(oculus),
                                      "net.irisshaders.iris.pipeline.programs.ExtendedShader"],
                                     encoding="utf-8", errors="replace")
    apply = shader[shader.index("String NormalMat"):]
    assert "org/joml/Matrix3f.invert" in shader and "org/joml/Matrix3f.transpose" in shader and apply
    with ZipFile(bsl) as pack:
        entities = pack.read("shaders/program/gbuffers_entities.glsl").decode()
        assert "normal = normalize(gl_NormalMatrix * gl_Normal);" in entities
        assert "dot(newNormal, lightVec)" in entities and "dot(newNormal, upVec)" in entities
        assert re.search(r"GetLighting\(albedo\.rgb, shadow, viewPos, worldPos, normal, lightmap", entities)
    print("PASS installed Oculus normal matrix and BSL entity lighting read the vertex normal")


def run(cp, mutate):
    with tempfile.TemporaryDirectory() as tmp:
        tmp = Path(tmp)
        (tmp / "ShaderPipelineCompat.java").write_text(STUB)
        buffer = (CLIENT / "WorldColorBuffer.java").read_text(encoding="utf-8")
        if mutate:
            assert buffer.count("normal(up.x, up.y, up.z);") == 1
            buffer = buffer.replace("normal(up.x, up.y, up.z);", "normal(0, 1, 0);")
        (tmp / "WorldColorBuffer.java").write_text(buffer, encoding="utf-8")
        out = tmp / "classes"
        out.mkdir()
        subprocess.run(["javac", "-encoding", "UTF-8", "-cp", cp, "-d", str(out), str(tmp / "ShaderPipelineCompat.java"),
                        str(tmp / "WorldColorBuffer.java"), str(CLIENT / "WorldUpNormal.java"), str(CLIENT / "PackEmissive.java"),
                        str(ROOT / "tools/ai/fixtures/bsl/WorldUpNormalHarness.java")], check=True)
        return subprocess.run(["java", "-cp", str(out) + os.pathsep + cp,
                               "com.yourname.radaraddon.client.WorldUpNormalHarness"],
                              capture_output=True, text=True)


def main():
    p = argparse.ArgumentParser()
    p.add_argument("--oculus", type=Path, required=True)
    p.add_argument("--bsl", type=Path, required=True)
    p.add_argument("--minecraft", type=Path)
    p.add_argument("--classpath")
    args = p.parse_args()
    check_pack(args.oculus, args.bsl)
    cp = classpath(args)
    if not args.classpath:
        caches = Path(os.environ.get("GRADLE_USER_HOME", Path.home() / ".gradle")) / "caches/modules-2/files-2.1"
        for group, artifact in (("org.lwjgl", "lwjgl-opengl"), ("com.mojang", "authlib")):
            cp += os.pathsep + os.pathsep.join(str(a) for a in (caches / group / artifact).glob("**/*.jar")
                                               if not a.name.endswith(("-sources.jar", "-javadoc.jar")))
    result = run(cp, False)
    assert result.returncode == 0, result.stdout + result.stderr
    print(result.stdout.strip().splitlines()[-1])
    mutant = run(cp, True)
    assert mutant.returncode != 0 and "pack sees" in mutant.stderr, "constant-normal mutant survived"
    print("PASS mutant with the constant (0,1,0) normal fails:",
          next(line for line in mutant.stderr.splitlines() if "pack sees" in line).split("AssertionError: ")[-1])


if __name__ == "__main__":
    main()
