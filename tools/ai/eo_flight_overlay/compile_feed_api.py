"""Compile the changed feed against real Minecraft 1.20.1 / Forge APIs.

Only sibling mod classes are declaration fixtures. This checks Java/API compatibility;
it does not execute OpenGL, start Minecraft, or replace the complete reobf/seal build.
"""
from pathlib import Path
import argparse
import os
import subprocess
import tempfile

ROOT = Path(__file__).resolve().parents[3]
SRC = ROOT / "src/main/java"
PACKAGE = "com.yourname.radaraddon"


def main():
    parser = argparse.ArgumentParser()
    parser.add_argument("--minecraft-runtime", type=Path, required=True,
                        help="Directory containing client-mojmap-1.20.1.jar and libraries/")
    parser.add_argument("--forge-runtime", type=Path, required=True,
                        help="Directory containing the real Forge universal/FML/eventbus jars")
    parser.add_argument("--javac", required=True)
    args = parser.parse_args()
    client = args.minecraft_runtime / "client-mojmap-1.20.1.jar"
    assert client.is_file(), client
    jars = [client, *args.minecraft_runtime.glob("libraries/**/*.jar"), *args.forge_runtime.rglob("*.jar")]
    classpath = os.pathsep.join(map(str, jars))
    with tempfile.TemporaryDirectory(prefix="eo-feed-api-") as directory:
        temp = Path(directory)
        fixtures = []

        def add(name, body):
            package, simple = name.rsplit(".", 1)
            path = temp / "fixtures" / (name.replace(".", "/") + ".java")
            path.parent.mkdir(parents=True, exist_ok=True)
            path.write_text("package " + package + ";\n" + body, encoding="utf-8")
            fixtures.append(str(path))

        add("org.jetbrains.annotations.Nullable", "public @interface Nullable {}")
        add(PACKAGE + ".RadarAddonMod", "public class RadarAddonMod { public static final String MOD_ID=\"radaraddon\"; public static final org.slf4j.Logger LOGGER=org.slf4j.LoggerFactory.getLogger(\"fixture\"); }")
        add(PACKAGE + ".client.DesignatorRtsHudRenderer", "public class DesignatorRtsHudRenderer { public static boolean rtsModeActive; }")
        add(PACKAGE + ".client.MissileChaseCamController", "public class MissileChaseCamController { public static boolean isActive(){return false;} public static boolean isChaseable(net.minecraft.world.entity.Entity e){return false;} }")
        add(PACKAGE + ".client.MitlFlightSlot", "public class MitlFlightSlot { public java.util.UUID uuid; public int entityId; }")
        add(PACKAGE + ".entity.PeriscopeCameraEntity", """
public class PeriscopeCameraEntity extends net.minecraft.world.entity.Entity {
    public static final float LENS_EYE=1.62f;
    public PeriscopeCameraEntity(net.minecraft.world.level.Level world){super(null,world);}
    public void snapTo(net.minecraft.world.phys.Vec3 at,float yaw,float pitch){}
    protected void defineSynchedData(){}
    protected void readAdditionalSaveData(net.minecraft.nbt.CompoundTag data){}
    protected void addAdditionalSaveData(net.minecraft.nbt.CompoundTag data){}
}""")
        add(PACKAGE + ".ordnance.OrdinanceMissileEntity", "public abstract class OrdinanceMissileEntity extends net.minecraft.world.entity.Entity { public OrdinanceMissileEntity(net.minecraft.world.level.Level l){super(null,l);} public int segmentCount(){return 0;} }")
        add(PACKAGE + ".vs2.VsPhysics", "public class VsPhysics { public static Object shipAt(net.minecraft.world.level.Level l,net.minecraft.core.BlockPos p){return null;} public static net.minecraft.world.phys.Vec3 pointToWorld(Object s,net.minecraft.world.phys.Vec3 v,boolean r){return v;} }")
        add(PACKAGE + ".client.ShaderPipelineCompat", "public class ShaderPipelineCompat { public static boolean skipNestedLevelRender(){return false;} }")
        add(PACKAGE + ".client.SeekerViewHide", "public class SeekerViewHide { public static void beginCapture(net.minecraft.world.entity.Entity e){} public static void endCapture(){} }")
        for name in ["PeriscopeFeedCapture", "DesignatorFeedCapture", "FcrBarrelFeedCapture", "WingmanEoFeedCapture"]:
            add(PACKAGE + ".client.display." + name, "public class " + name + " { public static boolean isCapturing(){return false;} }")
        add(PACKAGE + ".client.display.SensorDisplayPainters", "public class SensorDisplayPainters { public static net.minecraft.core.BlockPos displayOverride; }")
        add(PACKAGE + ".client.display.OptClientSettings", "public class OptClientSettings { public enum Quality {OFF,HIGH} public static Quality quality(){return Quality.HIGH;} }")
        add(PACKAGE + ".client.display.NestedLevelProbe", "public class NestedLevelProbe { public static void skipped(String s){} public static long begin(){return 0;} public static void end(String s,long t,boolean d){} }")
        add(PACKAGE + ".client.display.FeedCaptureSnapshot", "public class FeedCaptureSnapshot { public int winW,winH; }")
        add(PACKAGE + ".client.display.FeedCaptureGlState", """
public class FeedCaptureGlState {
    public static FeedCaptureSnapshot push(net.minecraft.client.Minecraft m){return new FeedCaptureSnapshot();}
    public static void afterAuxTargetTouch(net.minecraft.client.Minecraft m){}
    public static void forceFullRestore(net.minecraft.client.Minecraft m){}
}""")
        add(PACKAGE + ".client.display.FeedCaptureEyeFix", """
public class FeedCaptureEyeFix {
    public static void beginCapture(net.minecraft.client.Minecraft m,String s){}
    public static void forceEyeHeight(net.minecraft.client.Minecraft m,float h){}
    public static void restoreAfterCapture(net.minecraft.client.Minecraft m,net.minecraft.world.entity.Entity e){}
}""")

        actual = ["client/display/MissileChaseFeedCapture.java", "client/CameraPositions.java",
                  "client/eo/EoSubviewBudget.java", "client/eo/EoSubviewSchedule.java",
                  "client/eo/EoSubviewRequest.java", "client/eo/EoSeekerEye.java"]
        sources = [str(SRC / "com/yourname/radaraddon" / name) for name in actual]
        result = subprocess.run([args.javac, "--release", "17", "-proc:none", "-encoding", "UTF-8", "-cp", classpath,
                        "-sourcepath", str(temp / "fixtures"), "-d", str(temp / "classes"),
                        *fixtures, *sources], capture_output=True, text=True)
        if result.returncode:
            print(result.stdout + result.stderr)
            raise SystemExit(result.returncode)
        print("PASS 6 production classes compile against real Minecraft 1.20.1 + Forge APIs")
        print("Sibling mod APIs used declaration fixtures; no GL/runtime/whole-jar result is claimed")


if __name__ == "__main__":
    main()
