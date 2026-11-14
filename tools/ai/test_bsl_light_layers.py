"""Tracers, halos and glow sprites stay out of a shader pack's shadow map.

Checks the installed Oculus/BSL contracts that make such geometry a solid occluder, the four production
call sites, and runs the production LightOnlyLayer on the named Minecraft BufferBuilder.
A mutant which always returns the real buffer must fail.
"""
import argparse
import os
from pathlib import Path
import re
import subprocess
import tempfile
from zipfile import ZipFile

from test_bsl_vapour_material import CLIENT, ROOT, classpath

STUB = ("package com.yourname.radaraddon.client; public class ShaderPipelineCompat { static boolean shadow; "
        "public static boolean shadowPass(){return shadow;} }")
ROUTES = {
    "CiwsRounds.java": "LightOnlyLayer.buffer(buffer, RenderType.lightning())",
    "LandingLensRenderer.java": "LightOnlyLayer.buffer(buffer, RenderType.lightning())",
    "ClusterSubRenderer.java": "LightOnlyLayer.buffer(buffer, RenderType.entityTranslucentEmissive(",
    "IlluminationShellRenderer.java": "LightOnlyLayer.buffer(buffer, RenderType.entityTranslucentEmissive(FLARE))",
}


def check_pack(oculus, bsl):
    keys = subprocess.check_output(["javap", "-c", "-p", "-cp", str(oculus),
                                    "net.irisshaders.iris.pipeline.programs.ShaderKey"],
                                   encoding="utf-8", errors="replace")

    def key(name):
        return re.search(r"// String " + name + r"\s*\n(.*?)putstatic", keys, re.S).group(1)
    assert "ProgramId.Shadow" in key("SHADOW_LIGHTNING") and "AlphaTests.OFF" in key("SHADOW_LIGHTNING")
    assert "ProgramId.Shadow" in key("SHADOW_ENTITIES_CUTOUT")
    mixin = subprocess.check_output(["javap", "-p", "-v", "-cp", str(oculus),
                                     "net.irisshaders.iris.mixin.MixinGameRenderer"],
                                    encoding="utf-8", errors="replace")
    emissive = mixin[mixin.index("private static void iris$overrideEntityTranslucentEmissiveShader"):]
    assert "ShaderKey.SHADOW_ENTITIES_CUTOUT" in emissive.split("private static void", 2)[1]
    with ZipFile(bsl) as pack:
        shadow = pack.read("shaders/program/shadow.glsl").decode()
        settings = pack.read("shaders/lib/settings.glsl").decode()
        # Fragment alpha comes from the texture alone; the vertex fade is dropped.
        assert "vec4 albedo = texture2D(tex, texCoord.xy);" in shadow and "albedo.rgb *= color.rgb;" in shadow
        assert "if (albedo.a < 0.01 || disable > 0.5) discard;" in shadow
        assert not re.search(r"albedo(\.a)?\s*\*=\s*color(\.a)?\s*;", shadow)
        assert re.search(r"^\s*#define SHADOW_ENTITY\b", settings, re.M)
        assert re.search(r"^\s*#define SHADOW_BLOCK_ENTITY\b", settings, re.M)
    print("PASS installed Oculus shadow keys and BSL shadow program: vertex alpha ignored, entities cast shadows")


def check_routes():
    for name, call in ROUTES.items():
        text = (CLIENT / name).read_text(encoding="utf-8")
        assert text.count(call) == 1, name
    lens = (CLIENT / "LandingLensRenderer.java").read_text(encoding="utf-8")
    # The lamp tiles are solid surfaces and keep their ordinary buffer.
    assert "buffer.getBuffer(RenderType.cutout())" in lens
    print(f"PASS {len(ROUTES)} light-only production routes; solid lamp tiles keep their buffer")


def run(cp, mutate):
    with tempfile.TemporaryDirectory() as tmp:
        tmp = Path(tmp)
        (tmp / "ShaderPipelineCompat.java").write_text(STUB)
        layer = (CLIENT / "LightOnlyLayer.java").read_text(encoding="utf-8")
        if mutate:
            old = "ShaderPipelineCompat.shadowPass() ? LightOnlySink.INSTANCE : source.getBuffer(type)"
            assert layer.count(old) == 1
            layer = layer.replace(old, "source.getBuffer(type)")
        (tmp / "LightOnlyLayer.java").write_text(layer, encoding="utf-8")
        out = tmp / "classes"
        out.mkdir()
        subprocess.run(["javac", "-encoding", "UTF-8", "-cp", cp, "-d", str(out), str(tmp / "ShaderPipelineCompat.java"),
                        str(tmp / "LightOnlyLayer.java"), str(CLIENT / "LightOnlySink.java"),
                        str(ROOT / "tools/ai/fixtures/bsl/LightOnlyLayerHarness.java")], check=True)
        return subprocess.run(["java", "-cp", str(out) + os.pathsep + cp,
                               "com.yourname.radaraddon.client.LightOnlyLayerHarness"], capture_output=True, text=True)


def main():
    p = argparse.ArgumentParser()
    p.add_argument("--oculus", type=Path, required=True)
    p.add_argument("--bsl", type=Path, required=True)
    p.add_argument("--minecraft", type=Path)
    p.add_argument("--classpath")
    args = p.parse_args()
    check_pack(args.oculus, args.bsl)
    check_routes()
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
    assert mutant.returncode != 0 and "shadow pass received" in mutant.stderr, "pass-through mutant survived"
    print("PASS mutant without the shadow-pass sink fails:",
          next(line for line in mutant.stderr.splitlines() if "shadow pass received" in line).split("AssertionError: ")[-1])


if __name__ == "__main__":
    main()
