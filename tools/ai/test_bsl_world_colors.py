"""Check the production world color routes and real named Minecraft BufferBuilder layout."""
import argparse
import os
from pathlib import Path
import re
import subprocess
import tempfile
from zipfile import ZipFile

from test_bsl_vapour_material import CLIENT, ROOT, classpath

RENDERERS = (
    "AesaBeamRenderer AiLockWarnRenderer AirbornePgWorldRenderer AircraftBayOutlineClient "
    "AntennaBindWorldRenderer BlueprintReviewWorldRenderer LaserGuideWireRenderer LaserPodBeamRenderer "
    "LaserPodLockOutlineRenderer RadarFeedFxRenderer RadarSightRenderer StrafeImpactFx WingmanWorldMarks "
    "EventVehWorldRenderer RcwsTracerRenderer SonarEchoWashRenderer BackfaceFx BeamColumnRenderer "
    "MissileFarTrail NukeSpectacleRenderer NavalLandingPodCabinMesh ConventionalShockwave"
).split()


def inventory():
    for name in RENDERERS:
        text = next(CLIENT.rglob(name+".java")).read_text(encoding="utf-8")
        # SHD-2: self-lit marks opt in with worldGlow (same buffer, unlit under BSL); either way exactly one route.
        assert text.count("ImmediateMeshGuard.worldColor(") + text.count("ImmediateMeshGuard.worldGlow(") == 1, name
    trail = (CLIENT/"MissileFarTrail.java").read_text(encoding="utf-8")
    assert trail.count("MESH.beginWorldTexture(")==1
    nuclear = (CLIENT/"NukeSpectacleRenderer.java").read_text(encoding="utf-8")
    assert nuclear.count("FAR_MESH.beginWorldTexture(")==2
    assert "if (!ShaderPipelineCompat.packInUse()) mc.getMainRenderTarget().bindWrite(false);" in nuclear
    cabin = (CLIENT/"NavalLandingPodCabinMesh.java").read_text(encoding="utf-8")
    assert "beginWorldTexture" not in cabin
    assert "ImmediateMeshGuard.worldColor" not in (CLIENT/"EoRenderMesh.java").read_text(encoding="utf-8")
    print(f"PASS {len(RENDERERS)} opt-in production routes; textured missile smoke, untouched cabin steel and shared EO HUD")


def check_runtime(oculus,bsl):
    text=subprocess.check_output(["javap","-c","-p","-cp",str(oculus),"net.irisshaders.iris.pipeline.programs.ShaderKey"],
                                 encoding="utf-8",errors="replace")
    def key(name):
        return re.search(r'// String '+name+r'\s*\n(.*?)putstatic',text,re.S).group(1)
    assert "ProgramId.Basic" in key("BASIC_COLOR")
    assert "AlphaTests.OFF" in key("ENTITIES_SOLID_DIFFUSE")
    with ZipFile(bsl) as pack:
        basic=pack.read("shaders/program/gbuffers_basic.glsl").decode()
        entities=pack.read("shaders/program/gbuffers_entities.glsl").decode()
        assert "albedo.a = albedo.a * 0.5 + 0.5;" in basic
        assert "texture2D(texture, texCoord) * color" in entities
    print("PASS installed BSL BASIC alpha floor, Oculus entity program, and BSL entity tint/alpha")


def main():
    p=argparse.ArgumentParser()
    p.add_argument("--oculus",type=Path,required=True)
    p.add_argument("--bsl",type=Path,required=True)
    p.add_argument("--minecraft",type=Path)
    p.add_argument("--classpath")
    args=p.parse_args()
    inventory()
    check_runtime(args.oculus,args.bsl)
    cp=classpath(args)
    if not args.classpath:
        caches=Path(os.environ.get("GRADLE_USER_HOME",Path.home()/".gradle"))/"caches/modules-2/files-2.1"
        for group,artifact in (("org.lwjgl","lwjgl-opengl"),("com.mojang","authlib")):
            cp+=os.pathsep+os.pathsep.join(str(a) for a in (caches/group/artifact).glob("**/*.jar") if not a.name.endswith(("-sources.jar","-javadoc.jar")))
    with tempfile.TemporaryDirectory() as tmp:
        stub=Path(tmp)/"ShaderPipelineCompat.java"
        stub.write_text("package com.yourname.radaraddon.client; public class ShaderPipelineCompat { static boolean active; "
                        "public static boolean packInUse(){return active;} public static boolean shadowPass(){return false;} "
                        "public static boolean emissivePack(){return false;} }")
        subprocess.run(["javac","-encoding","UTF-8","-cp",cp,"-d",tmp,str(stub),str(CLIENT/"WorldColorBuffer.java"),str(CLIENT/"WorldUpNormal.java"),str(CLIENT/"PackEmissive.java"),
                        str(CLIENT/"ImmediateMeshGuard.java"),str(ROOT/"tools/ai/fixtures/bsl/WorldColorVertexHarness.java")],check=True)
        subprocess.run(["java","-cp",tmp+os.pathsep+cp,"com.yourname.radaraddon.client.WorldColorVertexHarness"],check=True)


if __name__=="__main__":
    main()
