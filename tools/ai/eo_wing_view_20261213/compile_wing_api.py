"""Compile the wing/seeker changes against real Minecraft 1.20.1, Forge and JOML APIs.

Seven complete production classes and the exact RackSeekerTile.onWorldRender method
are compiled. Sibling project services and the unchanged VS raycast entry are declaration
boundaries. No Minecraft, Forge, JOML or RenderSystem classes are stubbed. Full
RackSeekerTile is deliberately excluded: the local vanilla Mojmap KeyMapping lacks
Forge's getKey patch. This is neither a full mod/VS compile nor a GL/gameplay test.
"""
from pathlib import Path
import argparse
import hashlib
import os
import subprocess
import tempfile

ROOT = Path(__file__).resolve().parents[3]
SRC = ROOT / "src/main/java"
PACKAGE = "com.yourname.radaraddon"
BASE = SRC / "com/yourname/radaraddon"
ACTUAL = ["testflight/craft/client/FlightPhotoView.java",
          "testflight/craft/client/FlightPhotoMotion.java",
          "testflight/craft/client/CraftFlightHud.java",
          "client/eo/RackSeekerProjection.java", "client/eo/RackFlightFollowState.java",
          "client/eo/EoCameraMath.java", "client/eo/EoAngles.java"]


def extract_method(source, declaration):
    start = source.index(declaration)
    body = source.index("{", start)
    depth = 1
    end = body + 1
    while depth:
        if source[end] == "{":
            depth += 1
        elif source[end] == "}":
            depth -= 1
        end += 1
    return source[start:end]


def main():
    parser = argparse.ArgumentParser()
    parser.add_argument("--minecraft-runtime", type=Path, required=True)
    parser.add_argument("--forge-runtime", type=Path, required=True)
    parser.add_argument("--javac", type=Path, required=True)
    args = parser.parse_args()
    client = args.minecraft_runtime / "client-mojmap-1.20.1.jar"
    if not client.is_file():
        raise SystemExit(f"Missing real Minecraft jar: {client}")
    forge = args.forge_runtime / "forge-universal.jar"
    if not forge.is_file():
        raise SystemExit(f"Missing real Forge jar: {forge}")
    jars = [client, *args.minecraft_runtime.glob("libraries/**/*.jar"),
            *args.forge_runtime.rglob("*.jar")]
    classpath = os.pathsep.join(map(str, jars))

    with tempfile.TemporaryDirectory(prefix="eo-wing-api-") as directory:
        temp = Path(directory)
        fixtures = []

        def add(name, body):
            package, simple = name.rsplit(".", 1)
            path = temp / "fixtures" / (name.replace(".", "/") + ".java")
            path.parent.mkdir(parents=True, exist_ok=True)
            path.write_text("package " + package + ";\n" + body, encoding="utf-8")
            fixtures.append(str(path))

        add(PACKAGE + ".client.KeyBindings", """public final class KeyBindings {
    public static net.minecraft.client.KeyMapping HUD_EO;
}""")
        add(PACKAGE + ".client.eo.EoKeys", """public final class EoKeys {
    public static boolean down(net.minecraft.client.KeyMapping key) { return false; }
}""")
        add(PACKAGE + ".client.eo.RackSeekerTile", """public final class RackSeekerTile {
    public static boolean startFlightFollow() { return false; }
    public static boolean flightFollowing() { return false; }
    public static void stopFlightFollow() {}
}""")
        add(PACKAGE + ".client.eo.FlightPhotoFrame", """public final class FlightPhotoFrame {
    public static void draw(net.minecraft.client.gui.GuiGraphics g, net.minecraft.client.gui.Font f,
            int x, int y, int side, double zoom, int ink, int accent) {}
}""")
        add(PACKAGE + ".client.ShaderPipelineCompat", """public final class ShaderPipelineCompat {
    public static boolean shadowPass() { return false; }
}""")
        add(PACKAGE + ".testflight.craft.client.CraftClient", """public final class CraftClient {
    public static boolean ownsView() { return false; }
}""")
        add(PACKAGE + ".vs2.VsPhysics", """public final class VsPhysics {
    public static Object seatedShip(net.minecraft.world.entity.Entity player) { return null; }
    public static net.minecraft.world.phys.AABB localBounds(Object ship) { return null; }
    public static net.minecraft.world.phys.Vec3 pointToWorld(Object ship, net.minecraft.world.phys.Vec3 p, boolean render) { return p; }
    public static net.minecraft.world.phys.Vec3 directionToWorld(Object ship, net.minecraft.world.phys.Vec3 p, boolean render) { return p; }
    public static long shipId(Object ship) { return 0; }
}""")
        # The existing VS entry point is unchanged by this task; no real VS jar is available here.
        add("org.valkyrienskies.mod.common.world.RaycastUtilsKt", """public final class RaycastUtilsKt {
    public static net.minecraft.world.phys.BlockHitResult clipIncludeShips(net.minecraft.world.level.Level level,
            net.minecraft.world.level.ClipContext context, boolean transformHitPositionToWorld, long skipShip) { return null; }
}""")

        rack = (BASE / "client/eo/RackSeekerTile.java").read_text(encoding="utf-8")
        method = extract_method(rack, "public static void onWorldRender(RenderLevelStageEvent event)")
        add(PACKAGE + ".client.eo.RackWorldStageApiProbe", """
import net.minecraft.client.Minecraft;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import com.yourname.radaraddon.testflight.craft.client.CraftClient;
public final class RackWorldStageApiProbe {
    private static Object level;
    private static Vec3 eye, look;
    private static final org.joml.Matrix4f flightView = new org.joml.Matrix4f();
    private static final RackSeekerProjection flightProjection = new RackSeekerProjection();
    private static long projectedAt;
    private static boolean flightFollowing() { return false; }
    private static boolean refreshPose(Minecraft mc) { return false; }
    private static double trackedDepth() { return 0; }
""" + method + "\n}")

        sources = [str(BASE / name) for name in ACTUAL]
        result = subprocess.run([str(args.javac), "--release", "17", "-proc:none", "-encoding", "UTF-8",
                                 "-cp", classpath, "-sourcepath", str(temp / "fixtures"),
                                 "-d", str(temp / "classes"), *fixtures, *sources],
                                capture_output=True, text=True)
        if result.stdout or result.stderr:
            print(result.stdout + result.stderr, end="")
        if result.returncode:
            raise SystemExit(result.returncode)
        print("PASS 7 complete production classes + exact RackSeekerTile.onWorldRender method")
        print("Real Minecraft 1.20.1 / Forge / JOML / RenderSystem APIs; Java 17; no engine API fixtures")
        print("Declaration boundaries: sibling project services and the unchanged external VS raycast entry")
        print("Excluded: complete RackSeekerTile (vanilla KeyMapping lacks Forge getKey patch), full mod/VS compile, GL/gameplay")
        for name in ACTUAL:
            print("SHA256", hashlib.sha256((BASE / name).read_bytes()).hexdigest(), name)
        print("SHA256", hashlib.sha256(method.encode()).hexdigest(), "RackSeekerTile.onWorldRender exact method")


if __name__ == "__main__":
    main()
