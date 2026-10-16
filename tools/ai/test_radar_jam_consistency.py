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
        "radar/SensorScanOps.java",
        "radar/SensorPlatform.java",
        "JammingEntry.java",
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
    public static boolean isFriend(ServerLevel level, long a, long b) { return false; }
}
""",
        "com/yourname/radaraddon/vs2/VS2ReflectionHelper.java": """
package com.yourname.radaraddon.vs2;
import net.minecraft.world.level.Level;
public final class VS2ReflectionHelper {
    public static boolean isLiveMinecraftLevel(Level level) { return level != null; }
    public static boolean isVS2Present() { return false; }
    public static Object getShipById(net.minecraft.server.level.ServerLevel level, long shipId) { return null; }
    public static net.minecraft.world.phys.Vec3 getShipForward(Object ship) { return null; }
    public static net.minecraft.world.phys.Vec3 transformDirectionToWorld(Object ship, double x, double y, double z) { return null; }
}
""",
        "com/yourname/radaraddon/ew/EwPodIndex.java": """
package com.yourname.radaraddon.ew;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.phys.Vec3;
public final class EwPodIndex {
    public static Vec3 decoyAim(ServerLevel level, long shipId, Vec3 radarPos, Vec3 fallback, Vec3 vel) {
        return null;
    }
}
""",
        "com/yourname/radaraddon/ew/AiGroundEwIndex.java": """
package com.yourname.radaraddon.ew;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.phys.Vec3;
public final class AiGroundEwIndex {
    public static boolean jammed;
    public static boolean isJammed(ServerLevel sl, long victimShipId, Vec3 radarWorld) { return jammed; }
}
""",
        "com/yourname/radaraddon/radar/SensorRf.java": """
package com.yourname.radaraddon.radar;
import com.yourname.radaraddon.RadarBand;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.phys.Vec3;
public final class SensorRf {
    public static double lambdaOf(RadarBand band) { return 0.03; }
    public static double lambdaGhz(float ghz) { return 0.10; }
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
    public static int sampleLoadedHeight(net.minecraft.server.level.ServerLevel sl, int x, int z, int sea) {
        return Integer.MIN_VALUE;
    }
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
    public double distanceToSqr(Vec3 o) {
        double dx = x - o.x, dy = y - o.y, dz = z - o.z;
        return dx * dx + dy * dy + dz * dz;
    }
    public Vec3 add(double dx, double dy, double dz) { return new Vec3(x + dx, y + dy, z + dz); }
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
public final class ResourceKey<T> {
    public String location() { return "minecraft:overworld"; }
}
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
    public long time = 100;
    public long seed = 1;
    public ResourceKey<Level> dimension() { return DIM; }
    public long getGameTime() { return time; }
    public long getSeed() { return seed; }
}
""",
        "com/yourname/radaraddon/JammingRegistry.java": """
package com.yourname.radaraddon;
import com.yourname.radaraddon.ew.EwJamSpot;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.phys.Vec3;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
public final class JammingRegistry {
    public static final List<EwJamSpot> victims = new ArrayList<>();
    public static Collection<EwJamSpot> allVictimSpots(ServerLevel level) { return victims; }
    public static Collection<JammingEntry> allActive(ServerLevel level) { return List.of(); }
    public static boolean isJamming(ServerLevel level, long shipId, Vec3 pos, double range) { return false; }
}
""",
        "com/yourname/radaraddon/DeceptionRegistry.java": """
package com.yourname.radaraddon;
import net.minecraft.server.level.ServerLevel;
import java.util.List;
public final class DeceptionRegistry {
    public static List<Long> getDecoyIds(ServerLevel level, long shipId) { return List.of(); }
}
""",
        "com/yourname/radaraddon/ScanExposureRegistry.java": """
package com.yourname.radaraddon;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
public final class ScanExposureRegistry {
    public static void register(ServerLevel level, long shipId, BlockPos pos) {}
}
""",
        "com/yourname/radaraddon/VirtualTargetRegistry.java": """
package com.yourname.radaraddon;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.phys.Vec3;
import java.util.Optional;
public final class VirtualTargetRegistry {
    public static Optional<VirtualTarget> get(ServerLevel level, long id) { return Optional.empty(); }
    public static final class VirtualTarget {
        public Vec3 worldPos() { return Vec3.ZERO; }
        public Vec3 vel() { return Vec3.ZERO; }
    }
}
""",
        "com/yourname/radaraddon/combat/CombatRangeConfig.java": """
package com.yourname.radaraddon.combat;
public final class CombatRangeConfig {
    public static final double SEARCH_MIN_EFFECTIVE = 16.0;
}
""",
        "com/yourname/radaraddon/block/entity/SearchRadarBlockEntity.java": """
package com.yourname.radaraddon.block.entity;
import com.yourname.radaraddon.sensor.RadarFrame;
import com.yourname.radaraddon.sensor.RadarJamVerdict;
import com.yourname.radaraddon.sensor.RadarTrackBank;
import com.yourname.radaraddon.sensor.SensorDisplayField;
import java.util.List;
public class SearchRadarBlockEntity {
    public enum RadarMode { SCAN, TWS }
    public static final float TWS_HALF_ANGLE = 75.0f;
    private final SensorDisplayField field = new SensorDisplayField();
    private final RadarTrackBank tracks = new RadarTrackBank();
    private RadarJamVerdict lastJam = RadarJamVerdict.NONE;
    public RadarMode getRadarMode() { return RadarMode.SCAN; }
    public SensorDisplayField sensorField() { return field; }
    public void setLastSensorFrame(RadarFrame frame) {}
    public void replaceScanResults(List<?> hits) {}
    public RadarTrackBank sensorTracks() { return tracks; }
    public int peekTickCounter() { return 1; }
    public void setLastJam(RadarJamVerdict jam) { lastJam = jam != null ? jam : RadarJamVerdict.NONE; }
    public RadarJamVerdict getLastJam() { return lastJam; }
}
""",
        "com/yourname/radaraddon/block/entity/AirborneRadarBlockEntity.java": """
package com.yourname.radaraddon.block.entity;
import com.yourname.radaraddon.sensor.RadarFrame;
import com.yourname.radaraddon.sensor.SensorDisplayField;
import java.util.List;
public class AirborneRadarBlockEntity {
    public enum AirborneMode { RWS, TWS, STT }
    public AirborneMode getMode() { return AirborneMode.RWS; }
    public List<Long> getLockedShipIds() { return List.of(); }
    public SensorDisplayField sensorField() { return new SensorDisplayField(); }
    public void setLastSensorFrame(RadarFrame frame) {}
}
""",
        "com/yourname/radaraddon/block/entity/AirborneRadarTarget.java": """
package com.yourname.radaraddon.block.entity;
import net.minecraft.world.phys.Vec3;
public class AirborneRadarTarget {
    private final long shipId;
    private final double distance;
    private final boolean jammed;
    public AirborneRadarTarget(long shipId, Vec3 pos, Vec3 vel, double distance, boolean jammed, boolean iffFriend) {
        this.shipId = shipId;
        this.distance = distance;
        this.jammed = jammed;
    }
    public long shipId() { return shipId; }
    public double distance() { return distance; }
    public boolean jammed() { return jammed; }
}
""",
        "com/yourname/radaraddon/radar/ScanContext.java": """
package com.yourname.radaraddon.radar;
import com.yourname.radaraddon.RadarBand;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.phys.Vec3;
public final class ScanContext {
    public static final double STT_HALF = 8.0;
    public ServerLevel level;
    public Vec3 origin = Vec3.ZERO;
    public long ownShipId;
    public int seaLevel = 63;
    public RadarBand band = RadarBand.S;
    public double headingDeg;
    public double pitchDeg;
    public double halfAngleDeg = 180;
    public double halfElDeg = 80;
    public double elBelowDeg = 80;
    public byte elPattern;
    public double maxRange = 8000;
    public double prevHeadingDeg = Double.NaN;
    public boolean rotatingBeam;
    public float freqGhz;
    public double apertureEff = 9;
    public static double pitchOf(Vec3 dir) { return 0; }
}
""",
        "com/yourname/radaraddon/radar/SensorTickGate.java": """
package com.yourname.radaraddon.radar;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
public final class SensorTickGate {
    public static boolean shouldRun(ServerLevel level, BlockPos pos) { return true; }
}
""",
        "com/yourname/radaraddon/radar/SensorIlluminateIndex.java": """
package com.yourname.radaraddon.radar;
import com.yourname.radaraddon.sensor.IlluminateKind;
import com.yourname.radaraddon.sensor.IlluminatePulse;
import net.minecraft.server.level.ServerLevel;
public final class SensorIlluminateIndex {
    public static void publish(ServerLevel level, IlluminatePulse pulse) {}
    public static void publish(ServerLevel level, long shipId, long ownId, IlluminateKind kind, double heading, float snr) {}
}
""",
        "com/yourname/radaraddon/radar/RadarAperture.java": """
package com.yourname.radaraddon.radar;
public final class RadarAperture {
    public static double peakPower(double aperture) { return 1.0; }
    public static double gainDb(double aperture) { return 28.0; }
}
""",
        "com/yourname/radaraddon/radar/RadarContactResolve.java": """
package com.yourname.radaraddon.radar;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.phys.Vec3;
public final class RadarContactResolve {
    public static Vec3 pos(ServerLevel level, long shipId) { return null; }
}
""",
        "com/yourname/radaraddon/guidance/SeekerBrain.java": """
package com.yourname.radaraddon.guidance;
import net.minecraft.world.entity.Entity;
public final class SeekerBrain {
    public static void noteRf(Entity missile, boolean seen) {}
    public static boolean lastRfSeen(Entity missile, boolean cone) { return cone; }
    public static int snapStaleTicks() { return 40; }
}
""",
        "com/yourname/radaraddon/carrier/GhostAircraftRegistry.java": """
package com.yourname.radaraddon.carrier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.phys.Vec3;
import java.util.List;
public final class GhostAircraftRegistry {
    public static List<Contact> inRange(ServerLevel level, Vec3 origin, double range) { return List.of(); }
    public static final class Contact {
        public long hostShipId() { return 0; }
        public long id() { return 0; }
        public Vec3 pos() { return Vec3.ZERO; }
        public Vec3 vel() { return Vec3.ZERO; }
        public double dx() { return 1; }
        public double dy() { return 1; }
        public double dz() { return 1; }
    }
}
""",
        "com/yourname/radaraddon/wingman/WingmanContactRegistry.java": """
package com.yourname.radaraddon.wingman;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.phys.Vec3;
import java.util.List;
public final class WingmanContactRegistry {
    public static List<Contact> inRange(ServerLevel level, Vec3 origin, double range) { return List.of(); }
    public static final class Contact {
        public Vec3 pos = Vec3.ZERO;
        public Vec3 vel = Vec3.ZERO;
        public double dx = 1, dy = 1, dz = 1;
        public long id, hostShipId;
    }
}
""",
        "com/yourname/radaraddon/vs2/VsShipCache.java": """
package com.yourname.radaraddon.vs2;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.phys.Vec3;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
public final class VsShipCache {
    public static Optional<CachedShip> ship = Optional.empty();
    public static Optional<CachedShip> get(ServerLevel level, long shipId) { return ship; }
    public static Collection<CachedShip> all(ServerLevel level) { return List.of(); }
    public static List<CachedShip> queryAround(ServerLevel level, Vec3 origin, double radius, double minY) { return List.of(); }
    public static List<ShipScanResult> scanCached(ServerLevel level, Vec3 origin, double radius) { return List.of(); }
    public static Vec3 getRadarWorldPos(ServerLevel level, BlockPos pos) { return Vec3.ZERO; }
    public record CachedShip(long id, Vec3 pos, Vec3 vel, double dx, double dy, double dz, long updateTick) {}
}
""",
        "com/yourname/radaraddon/vs2/ShipEchoProjector.java": """
package com.yourname.radaraddon.vs2;
public final class ShipEchoProjector {
    public static final int GRID_W = 16;
    public static final int GRID_H = 16;
    public static EchoMap get(long shipId) { return null; }
    public static final class EchoMap {
        public boolean complete() { return false; }
        public boolean hasBits() { return false; }
        public byte[] top() { return new byte[0]; }
    }
}
""",
        "com/yourname/radaraddon/radar/SeenTerrainAtlas.java": """
package com.yourname.radaraddon.radar;
import com.yourname.radaraddon.sensor.SeenTerrainSlice;
import net.minecraft.server.level.ServerLevel;
public final class SeenTerrainAtlas {
    public static void stampAround(ServerLevel level, double x, double z, int sea, long time) {}
    public static void stampOccupants(ServerLevel level) {}
    public static SeenTerrainSlice freeze(long dim) { return SeenTerrainSlice.EMPTY; }
}
""",
        "com/yourname/radaraddon/radar/EmClimateAtlas.java": """
package com.yourname.radaraddon.radar;
import com.yourname.radaraddon.sensor.EmClimateSlice;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.phys.Vec3;
public final class EmClimateAtlas {
    public static void sample(ServerLevel level, Vec3 at, int sea, long time) {}
    public static EmClimateSlice freeze(long dim) { return EmClimateSlice.EMPTY; }
}
""",
        "net/minecraft/world/entity/Entity.java": """
package net.minecraft.world.entity;
public class Entity {}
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
