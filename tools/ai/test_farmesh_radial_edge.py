"""Exercise the production pack fade radius against real outer ring tile faces (no game)."""
from pathlib import Path
import subprocess
import tempfile

BASE = Path(__file__).resolve().parents[2] / "src/main/java/com/yourname/radaraddon/dhground"
PROBE = """
package com.yourname.radaraddon.dhground;

// Terrain payloads are never constructed in this test.
class DhGroundFine {}
class DhGroundColours { static final int SIDE = 16, PALETTE = 256; }
public class Probe {
    static class Vec3 { double x, z; }
    static class Minecraft {
        static final Minecraft MC = new Minecraft();
        static Minecraft getInstance() { return MC; }
        Minecraft gameRenderer = this;
        Minecraft getMainCamera() { return this; }
        Vec3 getPosition() { return eye; }
    }
    static Vec3 eye = new Vec3();
    record Plan(double x, double z, int top) {}
    static Plan ringPlan;
    /* production */

    public static void main(String[] args) {
        if (radialReach(12) != 0) throw new AssertionError("no plan");
        int cases = 0, clippedBefore = 0;
        var random = new java.util.Random(7554);
        for (int top : new int[]{5, 7, 8}) for (int cells : new int[]{12, 16, 48, 128, 256}) {
            int size = DhGroundTile.size(top);
            double[] radii = DhGroundRings.radii(top + 1, top, cells);
            float nominal = (float) radii[top];
            for (int i = 0; i < 16; i++) {
                double x = i == 0 ? -7216 : random.nextDouble(-1e6, 1e6);
                double z = i == 0 ? -6721 : random.nextDouble(-1e6, 1e6);
                ringPlan = new Plan(x,z,top);
                double xmin = Double.POSITIVE_INFINITY, zmin = xmin, xmax = -xmin, zmax = -xmin;
                for (long key : DhGroundRings.tiers(x, z, radii)) {
                    double left = DhGroundTile.keyX(key) * (double)size;
                    double front = DhGroundTile.keyZ(key) * (double)size;
                    xmin = Math.min(xmin, left); xmax = Math.max(xmax, left+size);
                    zmin = Math.min(zmin, front); zmax = Math.max(zmax, front+size);
                }
                for (int move : new int[]{0, 128, 1024}) {
                    eye.x = x + move; eye.z = z - move*0.75;
                    float safe = radialReach(nominal);
                    double nearest = Math.min(Math.min(eye.x-xmin,xmax-eye.x), Math.min(eye.z-zmin,zmax-eye.z));
                    if (!(safe > 0 && safe <= nearest && safe <= nominal))
                        throw new AssertionError("edge " + safe + " nearest face " + nearest);
                    if (nominal * 0.98 > nearest) clippedBefore++;
                    if (move == 0 && safe != nominal - size*0.5)
                        throw new AssertionError("stationary half-tile allowance");
                    if (i == 0 && move == 0 && (top == 8 && cells == 48 || top == 7 && cells == 12))
                        System.out.println("(-7216,7554,-6721) cells="+cells+" nominal="+nominal+" closest="+nearest+" radial="+safe);
                    cases++;
                }
            }
        }
        if (clippedBefore == 0 || radialReach(Float.NaN) != 0) throw new AssertionError();
        System.out.println("Radial edge OK: "+cases+" ring/camera pairs, nominal 98% exceeded "+clippedBefore+" edges");
    }
}
"""


def main():
    mesh = (BASE / "client/DhGroundMesh.java").read_text("utf-8")
    start = mesh.index("static float radialReach(float nominal) {")
    end = mesh.index("\n\t}", start) + 3
    with tempfile.TemporaryDirectory(prefix="farmesh-radius-") as tmp:
        probe = Path(tmp) / "Probe.java"
        probe.write_text(PROBE.replace("/* production */", mesh[start:end]), encoding="utf-8")
        subprocess.run(["javac", "-J-Xmx96m", "-J-XX:ActiveProcessorCount=1", "-proc:none",
                        "-encoding", "UTF-8", "-d", tmp, str(BASE / "DhGroundRings.java"),
                        str(BASE / "DhGroundTile.java"), str(probe)], cwd=tmp, check=True)
        subprocess.run(["java", "-Xmx64m", "-XX:ActiveProcessorCount=1", "-cp", tmp,
                        "com.yourname.radaraddon.dhground.Probe"], cwd=tmp, check=True)


if __name__ == "__main__":
    main()
