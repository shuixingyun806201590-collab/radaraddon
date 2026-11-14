"""Full-bright smoke particles under a shader pack take world light; without a pack they stay full bright.

Checks the BSL premise (a full-bright light map is warm block light, not emission), the 26 production smoke
classes and that fire, sparks and tracers keep full bright, then runs the production PackSmokeLight.
A mutant which keeps full bright under a pack must fail.
"""
import argparse
import os
from pathlib import Path
import re
import subprocess
import tempfile
from zipfile import ZipFile

from test_bsl_vapour_material import CLIENT, ROOT, classpath

SRC = ROOT / "src/main/java/com/yourname/radaraddon"
STUB = ("package com.yourname.radaraddon.client; public class ShaderPipelineCompat { static boolean active; "
        "public static boolean packInUse(){return active;} }")
SMOKE = ("Newtrailsmokeblack Newtrailsmokeblue Newtrailsmokebluesmall Newtrailsmokebrown Newtrailsmokecyan "
         "Newtrailsmokedeepblue Newtrailsmokegray Newtrailsmokegreen Newtrailsmokelightblue Newtrailsmokelightgray "
         "Newtrailsmokeorange Newtrailsmokepink Newtrailsmokepurple Newtrailsmokered Newtrailsmokewhite Newtrailsmokeyellow "
         "Newtrailsmokeyellowgreen Newblacktrailsmoke Bluetrailsmokesmall Whitetrailsmoke1 Autocannontrailsmoke2 "
         "Fireballtanshetrailsmoke Firesurpportsmoke1 Nukesmoke3 Smoke WariumSmokeShrapnel").split()
LUMINOUS = "Spark Mortarfire Rocketmissiletrail Nukeexplosion1 Explosionlarge WariumFireExplosion IlluminationFlare Redlaser".split()
CALL = "return com.yourname.radaraddon.client.PackSmokeLight.of(super.getLightColor("


def setting(text, name):
    return float(re.search(r"^\s*#define " + name + r" ([-0-9.]+)", text, re.M).group(1))


def check_pack(oculus, bsl):
    keys = subprocess.check_output(["javap", "-c", "-p", "-cp", str(oculus), "net.irisshaders.iris.pipeline.programs.ShaderKey"],
                                   encoding="utf-8", errors="replace")
    particles = re.search(r"// String PARTICLES\s*\n(.*?)putstatic", keys, re.S).group(1)
    assert "ProgramId.Particles" in particles
    with ZipFile(bsl) as pack:
        names = pack.namelist()
        # No particle or lit-textured program in the pack: particles fall back to gbuffers_textured.
        assert not any(re.search(r"gbuffers_(particles|textured_lit)", n) for n in names)
        textured = pack.read("shaders/program/gbuffers_textured.glsl").decode()
        lighting = pack.read("shaders/lib/lighting/forwardLighting.glsl").decode()
        settings = pack.read("shaders/lib/settings.glsl").decode()
        assert "GetLighting(albedo.rgb, shadow, viewPos, worldPos, normal, lightmap" in textured
        assert "float newLightmap  = pow(lightmap.x, 10.0) * 1.6 + lightmap.x * 0.6;" in lighting
        assert "vec3 blockLighting = blocklightCol * newLightmap * newLightmap;" in lighting
        assert "lmCoord = clamp((lmCoord - 0.03125) * 1.06667, vec2(0.0), vec2(0.9333, 1.0));" in textured
        rgb = [setting(settings, "BLOCKLIGHT_" + c) for c in "RGB"]
        intensity = setting(settings, "BLOCKLIGHT_I")
    x = 0.9333
    level = (x ** 10 * 1.6 + x * 0.6) ** 2
    block = [(c * intensity / 255.0) ** 2 * level for c in rgb]
    # Full bright under BSL: more than unit red, under 60% of it in blue. That is a warm lamp, not "unlit".
    assert block[0] > 1.2 and block[2] / block[0] < 0.45, block
    print("PASS installed BSL lights particles; a full-bright light map multiplies colour by",
          [round(v, 2) for v in block], "(linear) before sun and sky light")


def check_classes():
    for name in SMOKE:
        hits = list(SRC.rglob(name + "Particle.java"))
        assert len(hits) == 1, name
        text = hits[0].read_text(encoding="utf-8")
        assert text.count(CALL) == 1 and "15728880" not in text and "0xF000F0" not in text, name
    for name in LUMINOUS:
        text = next(SRC.rglob(name + "Particle.java")).read_text(encoding="utf-8")
        assert "PackSmokeLight" not in text and re.search(r"15728880|0xF000F0", text), name
    print(f"PASS {len(SMOKE)} smoke classes ask PackSmokeLight; {len(LUMINOUS)} sampled fire/spark/tracer classes stay full bright")


def run(cp, pack, mutate):
    with tempfile.TemporaryDirectory() as tmp:
        tmp = Path(tmp)
        (tmp / "ShaderPipelineCompat.java").write_text(STUB)
        source = (CLIENT / "PackSmokeLight.java").read_text(encoding="utf-8")
        if mutate:
            old = "return pack ? worldLight : LightTexture.FULL_BRIGHT;"
            assert source.count(old) == 1
            source = source.replace(old, "return LightTexture.FULL_BRIGHT;")
        (tmp / "PackSmokeLight.java").write_text(source, encoding="utf-8")
        out = tmp / "classes"
        out.mkdir()
        subprocess.run(["javac", "-proc:none", "-encoding", "UTF-8", "-cp", cp, "-d", str(out), str(tmp / "ShaderPipelineCompat.java"),
                        str(tmp / "PackSmokeLight.java"), str(ROOT / "tools/ai/fixtures/bsl/SmokeLightHarness.java")], check=True)
        return subprocess.run(["java", "-cp", str(out) + os.pathsep + cp, "com.yourname.radaraddon.client.SmokeLightHarness",
                               str(pack).lower()], capture_output=True, text=True)


def main():
    p = argparse.ArgumentParser()
    p.add_argument("--oculus", type=Path, required=True)
    p.add_argument("--bsl", type=Path, required=True)
    p.add_argument("--minecraft", type=Path)
    p.add_argument("--classpath")
    args = p.parse_args()
    check_pack(args.oculus, args.bsl)
    check_classes()
    cp = classpath(args)
    for pack in (False, True):
        result = run(cp, pack, False)
        assert result.returncode == 0, result.stdout + result.stderr
        print(result.stdout.strip().splitlines()[-1])
    mutant = run(cp, True, True)
    assert mutant.returncode != 0 and "world light" in mutant.stderr, "full-bright-under-pack mutant survived"
    assert run(cp, False, True).returncode == 0  # the mutant is the native behaviour, so it only fails under a pack
    print("PASS mutant keeping full bright under a pack fails:",
          next(line for line in mutant.stderr.splitlines() if "world light" in line).split("AssertionError: ")[-1])


if __name__ == "__main__":
    main()
