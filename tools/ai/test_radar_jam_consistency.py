"""K3 jam consistency. Compiles production sensor and EW classes. Does not print seal keys."""
import os
import shutil
import subprocess
import sys
import tempfile
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
SENSOR = ROOT / "src/main/java/com/yourname/radaraddon/sensor"
SEAL = ROOT / "src/main/java/com/yourname/radaraddon/seal/SealLoad.java"
ADDON = ROOT / "src/main/java/com/yourname/radaraddon"
HERE = Path(__file__).resolve().parent / "radar_k3"
OLD_REV = "b1008b4"


def jdk_tools(jdk):
    jdk = jdk or os.environ.get("JAVA_HOME")
    suffix = ".exe" if os.name == "nt" else ""
    javac = str(Path(jdk) / "bin" / ("javac" + suffix)) if jdk else shutil.which("javac")
    if not javac or not Path(javac).is_file():
        raise SystemExit("No javac found; supply --jdk pointing to JDK 17 or newer")
    return javac, str(Path(javac).with_name("java" + suffix))


def copy_new(dest):
    files = []

    def put(src, rel):
        target = dest / rel
        target.parent.mkdir(parents=True, exist_ok=True)
        shutil.copyfile(src, target)
        files.append(target)

    for src in sorted(SENSOR.glob("*.java")):
        put(src, "com/yourname/radaraddon/sensor/" + src.name)
    put(SEAL, "com/yourname/radaraddon/seal/SealLoad.java")
    for rel in (
        "ew/EwJamSpot.java",
        "ew/EwBurnThrough.java",
        "ew/GroundEwIndex.java",
        "ew/GroundEwSpot.java",
        "radar/SearchEchoQuality.java",
        "RadarBand.java",
        "vs2/ShipScanResult.java",
    ):
        put(ADDON / rel, "com/yourname/radaraddon/" + rel)
    return files


def write_stubs(dest):
    stubs = {
        "com/yourname/radaraddon/IffRegistry.java": """
package com.yourname.radaraddon;
import net.minecraft.server.level.ServerLevel;
public final class IffRegistry {
    public static int code;
    public static int get(ServerLevel level, long shipId) { return code; }
}
""",
        "com/yourname/radaraddon/vs2/VS2ReflectionHelper.java": """
package com.yourname.radaraddon.vs2;
import net.minecraft.world.level.Level;
public final class VS2ReflectionHelper {
    public static boolean isLiveMinecraftLevel(Level level) { return level != null; }
}
""",
        "com/yourname/radaraddon/ew/AiGroundEwIndex.java": """
package com.yourname.radaraddon.ew;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.phys.Vec3;
public final class AiGroundEwIndex {
    public static boolean isJammed(ServerLevel sl, long victimShipId, Vec3 radarWorld) { return false; }
}
""",
        "com/yourname/radaraddon/radar/SensorRf.java": """
package com.yourname.radaraddon.radar;
import com.yourname.radaraddon.RadarBand;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.phys.Vec3;
public final class SensorRf {
    public static double lambdaOf(RadarBand band) { return 0.03; }
    public static float clarity(ServerLevel sl, Vec3 from, Vec3 to, double lambda) { return 1f; }
}
""",
        "com/yourname/radaraddon/radar/RadarTerrainLos.java": """
package com.yourname.radaraddon.radar;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
public final class RadarTerrainLos {
    public static final String TAG_MASK = "MASK";
    public static float clarity(Level level, Vec3 from, Vec3 to) { return 1f; }
}
""",
        "com/yourname/radaraddon/RadarSeaMask.java": """
package com.yourname.radaraddon;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
public final class RadarSeaMask {
    public static final int FALLBACK_SEA_LEVEL = -64;
    public static int seaLevel(Level level, Vec3 near) { return FALLBACK_SEA_LEVEL; }
}
""",
        "net/minecraft/world/phys/Vec3.java": """
package net.minecraft.world.phys;
public class Vec3 {
    public static final Vec3 ZERO = new Vec3(0, 0, 0);
    public final double x, y, z;
    public Vec3(double x, double y, double z) { this.x = x; this.y = y; this.z = z; }
    public Vec3 subtract(Vec3 o) { return new Vec3(x - o.x, y - o.y, z - o.z); }
    public Vec3 scale(double s) { return new Vec3(x * s, y * s, z * s); }
    public double length() { return Math.sqrt(x * x + y * y + z * z); }
    public double lengthSqr() { return x * x + y * y + z * z; }
    public double dot(Vec3 o) { return x * o.x + y * o.y + z * o.z; }
    public double distanceTo(Vec3 o) {
        double dx = x - o.x, dy = y - o.y, dz = z - o.z;
        return Math.sqrt(dx * dx + dy * dy + dz * dz);
    }
    public Vec3 normalize() {
        double len = length();
        return len < 1.0e-8 ? this : scale(1.0 / len);
    }
}
""",
        "net/minecraft/util/Mth.java": """
package net.minecraft.util;
public final class Mth {
    public static float clamp(float v, float min, float max) { return v < min ? min : (v > max ? max : v); }
    public static double clamp(double v, double min, double max) { return v < min ? min : (v > max ? max : v); }
    public static int clamp(int v, int min, int max) { return v < min ? min : (v > max ? max : v); }
}
""",
        "net/minecraft/core/BlockPos.java": """
package net.minecraft.core;
public class BlockPos {
    public static final BlockPos ZERO = new BlockPos(0, 0, 0);
    public final int x, y, z;
    public BlockPos(int x, int y, int z) { this.x = x; this.y = y; this.z = z; }
    public BlockPos immutable() { return this; }
    public long asLong() {
        return (((long) x & 0x3FFFFFFL) << 38) | (((long) y & 0xFFFL) << 26) | ((long) z & 0x3FFFFFFL);
    }
}
""",
        "net/minecraft/resources/ResourceKey.java": """
package net.minecraft.resources;
public final class ResourceKey<T> {}
""",
        "net/minecraft/world/level/Level.java": """
package net.minecraft.world.level;
public class Level {}
""",
        "net/minecraft/server/level/ServerLevel.java": """
package net.minecraft.server.level;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.Level;
public class ServerLevel extends Level {
    private static final ResourceKey<Level> DIM = new ResourceKey<>();
    public ResourceKey<Level> dimension() { return DIM; }
}
""",
        "org/jetbrains/annotations/Nullable.java": """
package org.jetbrains.annotations;
import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;
@Retention(RetentionPolicy.CLASS)
@Target({ElementType.METHOD, ElementType.PARAMETER, ElementType.FIELD, ElementType.TYPE_USE})
public @interface Nullable {}
""",
    }
    files = []
    for rel, text in stubs.items():
        path = dest / rel
        path.parent.mkdir(parents=True, exist_ok=True)
        path.write_text(text.strip() + "\n", encoding="utf-8")
        files.append(path)
    return files


def copy_old(dest, work_text):
    files = []
    sensor = dest / "com/yourname/radaraddon/sensor"
    seal = dest / "com/yourname/radaraddon/seal"
    sensor.mkdir(parents=True)
    seal.mkdir(parents=True)
    for src in sorted(SENSOR.glob("*.java")):
        target = sensor / src.name
        if src.name == "RadarKernelWork.java":
            target.write_text(work_text, encoding="utf-8")
        else:
            shutil.copyfile(src, target)
        files.append(target)
    seal_target = seal / "SealLoad.java"
    shutil.copyfile(SEAL, seal_target)
    files.append(seal_target)
    return files


def show(title, proc):
    print("--- " + title + " exit " + str(proc.returncode))
    sys.stdout.buffer.write(proc.stdout)
    if proc.stderr:
        sys.stdout.buffer.write(proc.stderr)
    if not proc.stdout.endswith(b"\n"):
        print()


def main():
    jdk = None
    args = sys.argv[1:]
    if args[:1] == ["--jdk"] and len(args) >= 2:
        jdk = args[1]
    javac, java = jdk_tools(jdk)
    old_work = subprocess.check_output(
        ["git", "show", OLD_REV + ":src/main/java/com/yourname/radaraddon/sensor/RadarKernelWork.java"],
        cwd=ROOT,
    ).decode("utf-8")
    idx = old_work.rfind("}")
    old_work = old_work[:idx] + (
        "\n    public static RadarJamVerdict jamVerdict(SensorJamSource[] jams, RadarQuery q) {\n"
        "        return RadarJamVerdict.NONE;\n"
        "    }\n"
    ) + old_work[idx:]
    new_dir = Path(tempfile.mkdtemp(prefix="radar-k3-"))
    old_dir = Path(tempfile.mkdtemp(prefix="radar-k3-old-"))
    try:
        sources = copy_new(new_dir)
        sources.extend(write_stubs(new_dir))
        subprocess.run(
            [javac, "--release", "17", "-encoding", "UTF-8", "-d", str(new_dir),
             *map(str, sources), str(HERE / "RadarK3Jam.java")],
            check=True,
        )
        old_sources = copy_old(old_dir, old_work)
        subprocess.run(
            [javac, "--release", "17", "-encoding", "UTF-8", "-d", str(old_dir),
             *map(str, old_sources), str(HERE / "RadarK3Old.java")],
            check=True,
        )
        new_proc = subprocess.run([java, "-cp", str(new_dir), "com.yourname.radaraddon.sensor.RadarK3Jam"],
                                  check=False, capture_output=True)
        old_proc = subprocess.run([java, "-cp", str(old_dir), "com.yourname.radaraddon.sensor.RadarK3Old"],
                                  check=False, capture_output=True)
        show("k3", new_proc)
        show("b1008b4", old_proc)
        return 0 if new_proc.returncode == 0 and old_proc.returncode == 0 else 1
    finally:
        shutil.rmtree(new_dir, ignore_errors=True)
        shutil.rmtree(old_dir, ignore_errors=True)


if __name__ == "__main__":
    sys.exit(main())
