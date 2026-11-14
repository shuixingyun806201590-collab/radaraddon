"""Self-lit marks and screens under BSL: program choice, colour inversion, vertex layout, native path untouched.

Reads the emissive gain, exposure and tonemap constants out of the supplied BSL pack and hands them to the
harness, which rebuilds the pack's response independently of the production PackEmissive class.
Two mutants (no colour inversion for marks, no tint for screens) must fail.
"""
import argparse
import os
from pathlib import Path
import re
import subprocess
import tempfile
from zipfile import ZipFile

from test_bsl_vapour_material import CLIENT, ROOT, classpath

STUB = ("package com.yourname.radaraddon.client; public class ShaderPipelineCompat { "
        "static boolean active, emissive, shadow; "
        "public static boolean packInUse(){return active;} public static boolean shadowPass(){return shadow;} "
        "public static boolean emissivePack(){return active && emissive;} }")
GLOW = ("AesaBeamRenderer AiLockWarnRenderer AirbornePgWorldRenderer AircraftBayOutlineClient AntennaBindWorldRenderer "
        "BlueprintReviewWorldRenderer LaserGuideWireRenderer LaserPodBeamRenderer LaserPodLockOutlineRenderer "
        "RadarFeedFxRenderer RadarSightRenderer WingmanWorldMarks EventVehWorldRenderer RcwsTracerRenderer "
        "SonarEchoWashRenderer BeamColumnRenderer").split()
LIT = "StrafeImpactFx BackfaceFx MissileFarTrail NukeSpectacleRenderer NavalLandingPodCabinMesh ConventionalShockwave".split()
SCREENS = {"display/SensorDisplayRenderer.java": 8, "console/ConsoleCrtRenderer.java": 1,
           "AirborneRadarBlockEntityRenderer.java": 1}


def setting(text, name):
    return float(re.search(r"^\s*#define " + name + r" ([-0-9.]+)", text, re.M).group(1))


def check_pack(oculus, bsl):
    keys = subprocess.check_output(["javap", "-c", "-p", "-cp", str(oculus), "net.irisshaders.iris.pipeline.programs.ShaderKey"],
                                   encoding="utf-8", errors="replace")

    def key(name):
        return re.search(r"// String " + name + r"\s*\n(.*?)putstatic", keys, re.S).group(1)
    eyes, beacon = key("ENTITIES_EYES"), key("BEACON")
    assert "ProgramId.SpiderEyes" in eyes and "NON_ZERO_ALPHA" in eyes and "IrisVertexFormats.ENTITY" in eyes
    assert "ProgramId.BeaconBeam" in beacon and "AlphaTests.OFF" in beacon and "f_85811_" in beacon  # BLOCK
    mixin = subprocess.check_output(["javap", "-p", "-v", "-cp", str(oculus), "net.irisshaders.iris.mixin.MixinGameRenderer"],
                                    encoding="utf-8", errors="replace")

    def method(name):
        return mixin[mixin.index("private static void " + name):].split("private static void", 2)[1]
    beam = method("iris$overrideBeaconBeamShader")
    # The beacon program does not depend on the block entity phase; the eyes and text programs do.
    assert "ShaderKey.BEACON" in beam and "isBlockEntities" not in beam
    assert "isBlockEntities" in method("iris$overrideEntityEyesShader") and "ShaderKey.ENTITIES_EYES" in method("iris$overrideEntityEyesShader")
    text = method("iris$overrideTextShader")
    assert "ShaderKey.TEXT_BE" in text and "isBlockEntities" in text
    assert "ProgramId.BlockTrans" in key("TEXT_BE")
    iris = subprocess.check_output(["javap", "-p", "-cp", str(oculus), "net.irisshaders.iris.Iris"], encoding="utf-8", errors="replace")
    assert "public static java.lang.String getCurrentPackName();" in iris
    with ZipFile(bsl) as pack:
        read = lambda name: pack.read("shaders/" + name).decode()
        settings, eyes_src, beam_src, tone = (read("lib/settings.glsl"), read("program/gbuffers_spidereyes.glsl"),
                                              read("program/gbuffers_beaconbeam.glsl"), read("program/composite5.glsl"))
        assert "albedo.rgb = pow(albedo.rgb,vec3(2.2)) * EMISSIVE_INTENSITY;" in eyes_src
        assert "GetLighting" not in eyes_src and "GetLighting" not in beam_src and "Fog(" not in eyes_src + beam_src
        assert "albedo.rgb = pow(albedo.rgb,vec3(2.2)) * 4.0;" in beam_src and "albedo.a = sqrt(albedo.a);" in beam_src
        assert "GetLighting(" in read("program/gbuffers_block.glsl")
        assert "color *= exp2(2.0 + EXPOSURE);" in tone
        assert "color = color / pow(pow(color, vec3(TONEMAP_WHITE_CURVE)) + 1.0, vec3(1.0 / TONEMAP_WHITE_CURVE));" in tone
        assert "color = pow(color, vec3(1.0 / 2.2));" in tone
        assert setting(settings, "TONEMAP_LOWER_CURVE") == 1.0 and setting(settings, "TONEMAP_UPPER_CURVE") == 1.0
        assert not re.search(r"^\s*#define AUTO_EXPOSURE\b", settings, re.M)
        gain = setting(settings, "EMISSIVE_INTENSITY")
        assert gain == 4.0
        values = [gain, 2.0 ** (2.0 + setting(settings, "EXPOSURE")), setting(settings, "TONEMAP_WHITE_CURVE"),
                  setting(settings, "TONEMAP_WHITE_PATH")]
    print("PASS installed Oculus eyes/beacon/text keys and BSL unlit programs, gain and tonemap:", values)
    return values


def check_routes():
    for name in GLOW + LIT:
        text = next(CLIENT.rglob(name + ".java")).read_text(encoding="utf-8")
        want, other = ("worldGlow(", "worldColor(") if name in GLOW else ("worldColor(", "worldGlow(")
        assert text.count("ImmediateMeshGuard." + want) == 1 and "ImmediateMeshGuard." + other not in text, name
    for name, count in SCREENS.items():
        text = (CLIENT / name).read_text(encoding="utf-8")
        assert text.count("ScreenGlow.buffer(") == count, (name, text.count("ScreenGlow.buffer("))
        assert not re.search(r"getBuffer\(\s*RenderType\.text", text) and "RenderType.textSeeThrough(" not in text, name
    buffer = (CLIENT / "WorldColorBuffer.java").read_text(encoding="utf-8")
    assert "if (emissive) RenderSystem.setShader(GameRenderer::getRendertypeEyesShader);" in buffer
    assert "else RenderSystem.setShader(GameRenderer::getRendertypeEntitySolidShader);" in buffer
    kind = (CLIENT / "ScreenGlowRenderType.java").read_text(encoding="utf-8")
    assert ".setShaderState(RENDERTYPE_BEACON_BEAM_SHADER)" in kind
    print(f"PASS routes: {len(GLOW)} self-lit marks, {len(LIT)} lit effects, {sum(SCREENS.values())} screen buffers")


def run(cp, values, mutate=None):
    with tempfile.TemporaryDirectory() as tmp:
        tmp = Path(tmp)
        (tmp / "ShaderPipelineCompat.java").write_text(STUB)
        sources = {}
        for name in ("PackEmissive", "WorldColorBuffer", "WorldUpNormal", "ScreenGlow", "ScreenGlowConsumer", "ScreenGlowRenderType"):
            sources[name] = (CLIENT / (name + ".java")).read_text(encoding="utf-8")
        if mutate:
            name, old, new = mutate
            assert sources[name].count(old) == 1, mutate
            sources[name] = sources[name].replace(old, new)
        files = [str(tmp / "ShaderPipelineCompat.java")]
        for name, text in sources.items():
            (tmp / (name + ".java")).write_text(text, encoding="utf-8")
            files.append(str(tmp / (name + ".java")))
        out = tmp / "classes"
        out.mkdir()
        subprocess.run(["javac", "-encoding", "UTF-8", "-cp", cp, "-d", str(out), *files,
                        str(ROOT / "tools/ai/fixtures/bsl/EmissiveHarness.java")], check=True)
        return subprocess.run(["java", "-cp", str(out) + os.pathsep + cp, "com.yourname.radaraddon.client.EmissiveHarness",
                               *[str(v) for v in values]], capture_output=True, text=True)


def full_classpath(args):
    """Screens need RenderType, whose static initialiser boots the vanilla registries: every runtime jar,
    the newest version of each artifact."""
    caches = Path(os.environ.get("GRADLE_USER_HOME", Path.home() / ".gradle")) / "caches"

    def version(path):
        return [int(n) if n.isdigit() else -1 for n in re.split(r"[.\-+_]", path.name)]
    named = [Path(p) for p in classpath(args).split(os.pathsep) if "minecraft_user_repo" in p or args.minecraft and p == str(args.minecraft)]
    jars = list(named)
    for artifact in sorted((caches / "modules-2/files-2.1").glob("*/*")):
        versions = [v for v in artifact.iterdir() if v.is_dir()]
        if not versions:
            continue
        for jar in sorted(max(versions, key=version).glob("*/*.jar")):
            if jar.name.endswith(("-sources.jar", "-javadoc.jar")):
                continue
            if "-natives-" in jar.name and not jar.name.endswith(("-natives-linux.jar", "-natives-windows.jar")):
                continue
            jars.append(jar)
    extra = sorted((caches / "forge_gradle/minecraft_repo").rglob("client-extra.jar"))
    return os.pathsep.join(str(j) for j in jars + extra[:1])


def main():
    p = argparse.ArgumentParser()
    p.add_argument("--oculus", type=Path, required=True)
    p.add_argument("--bsl", type=Path, required=True)
    p.add_argument("--minecraft", type=Path)
    p.add_argument("--classpath")
    args = p.parse_args()
    values = check_pack(args.oculus, args.bsl)
    check_routes()
    cp = args.classpath or full_classpath(args)
    result = run(cp, values)
    assert result.returncode == 0, result.stdout + result.stderr
    print("\n".join(line for line in result.stdout.splitlines() if line.startswith("PASS")))
    mutants = {
        "marks sent without inverting the pack gain": (
            ("PackEmissive", "MARK[i] = Math.round(mark(i / 255f) * 255f);", "MARK[i] = i;"), "marks drift"),
        "screens sent without the tint": (
            ("ScreenGlowConsumer", "out.color(PackEmissive.tint(red), PackEmissive.tint(green), PackEmissive.tint(blue),",
             "out.color(red, green, blue,"), "tinted colour"),
        "self-lit route used under an unknown pack": (
            ("WorldColorBuffer", "emissive = packed && glow && !textured && ShaderPipelineCompat.emissivePack();",
             "emissive = packed && glow && !textured;"), "another pack stays as authored"),
        "screens leave vanilla text in the shadow pass": (
            ("ScreenGlow", "ShaderPipelineCompat.emissivePack() && !ShaderPipelineCompat.shadowPass()",
             "ShaderPipelineCompat.emissivePack()"), "shadow pass: vanilla text"),
    }
    for label, (mutation, expected) in mutants.items():
        mutant = run(cp, values, mutation)
        assert mutant.returncode != 0 and expected in mutant.stderr, f"mutant survived: {label}\n{mutant.stdout}{mutant.stderr[-600:]}"
        print(f"PASS mutant fails ({label}):",
              next(line for line in mutant.stderr.splitlines() if expected in line).split("AssertionError: ")[-1][:110])


if __name__ == "__main__":
    main()
