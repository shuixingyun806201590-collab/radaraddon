"""Compile AiRwrSense against stubs and check the RWR picture, dwell, and guard."""
import os
import shutil
import subprocess
import sys
import tempfile
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
def tool(name: str) -> str:
    """--jdk, then JAVA_HOME, then PATH; with or without .exe (W1/EW-10 convention)."""
    jdk = None
    if '--jdk' in sys.argv:
        jdk = sys.argv[sys.argv.index('--jdk') + 1]
    jdk = jdk or os.environ.get('JAVA_HOME')
    if jdk:
        for cand in (name, name + '.exe'):
            path = Path(jdk) / 'bin' / cand
            if path.exists():
                return str(path)
    found = shutil.which(name)
    if found:
        return found
    raise SystemExit('No ' + name + ' found; pass --jdk <JDK 17> or set JAVA_HOME')
AI = ROOT / 'src/main/java/com/yourname/radaraddon/ai'
EW = ROOT / 'src/main/java/com/yourname/radaraddon/ew'
SENSOR = ROOT / 'src/main/java/com/yourname/radaraddon/sensor'
GUIDE = ROOT / 'src/main/java/com/yourname/radaraddon/guidance'
REAL = [
    AI / 'AiRwrKind.java',
    AI / 'AiRwrBand.java',
    AI / 'AiRwrPicture.java',
    AI / 'AiArmCue.java',
    AI / 'AiOwnLock.java',
    AI / 'AiRwrDwell.java',
    AI / 'AiRwrSense.java',
    EW / 'EwRwrOut.java',
    EW / 'EwJamSpot.java',
    EW / 'EwDfStep.java',
    EW / 'EwDfModel.java',
    SENSOR / 'IlluminateKind.java',
    SENSOR / 'IlluminatePulse.java',
    GUIDE / 'RadiatingEmitterKind.java',
    GUIDE / 'RadiatingEmitterEntry.java',
]

STUBS = {
    'net/minecraft/world/phys/Vec3.java': '''
package net.minecraft.world.phys;
public class Vec3 {
  public final double x, y, z;
  public static final Vec3 ZERO = new Vec3(0, 0, 0);
  public Vec3(double x, double y, double z) { this.x = x; this.y = y; this.z = z; }
  public Vec3 add(double a, double b, double c) { return new Vec3(x + a, y + b, z + c); }
  public double distanceTo(Vec3 o) { double dx=x-o.x, dy=y-o.y, dz=z-o.z; return Math.sqrt(dx*dx+dy*dy+dz*dz); }
  public double distanceToSqr(Vec3 o) { double dx=x-o.x, dy=y-o.y, dz=z-o.z; return dx*dx+dy*dy+dz*dz; }
  public double lengthSqr() { return x*x+y*y+z*z; }
}
''',
    'net/minecraft/core/BlockPos.java': '''
package net.minecraft.core;
public class BlockPos { public BlockPos() {} }
''',
    'net/minecraft/world/level/Level.java': 'package net.minecraft.world.level; public class Level {}',
    'net/minecraft/resources/ResourceLocation.java': '''
package net.minecraft.resources;
public final class ResourceLocation {
  private final String id;
  public ResourceLocation(String id) { this.id = id; }
  public String toString() { return id; }
}
''',
    'net/minecraft/resources/ResourceKey.java': '''
package net.minecraft.resources;
public final class ResourceKey<T> {
  private final String id;
  private ResourceKey(String id) { this.id = id; }
  public static <T> ResourceKey<T> create(String id) { return new ResourceKey<>(id); }
  public ResourceLocation location() { return new ResourceLocation(id); }
  public boolean equals(Object o) { return o instanceof ResourceKey<?> k && id.equals(k.id); }
  public int hashCode() { return id.hashCode(); }
}
''',
    'net/minecraft/server/level/ServerLevel.java': '''
package net.minecraft.server.level;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.Level;
public class ServerLevel {
  public final ResourceKey<Level> dim = ResourceKey.create("minecraft:overworld");
  public long time = 100;
  public ResourceKey<Level> dimension() { return dim; }
  public long getGameTime() { return time; }
}
''',
    'org/apache/logging/log4j/Logger.java': '''
package org.apache.logging.log4j;
public class Logger { public void info(String message, Object... args) {} }
''',
    'org/apache/logging/log4j/LogManager.java': '''
package org.apache.logging.log4j;
public class LogManager { public static Logger getLogger(String name) { return new Logger(); } }
''',
    'com/yourname/radaraddon/ew/EwRwrSampler.java': '''
package com.yourname.radaraddon.ew;
import com.yourname.radaraddon.guidance.RadiatingEmitterEntry;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.phys.Vec3;
public final class EwRwrSampler {
  public static final int DF_SEARCH_TICKS = 100;
  public static final int DF_FCR_TICKS = 28;
  public static int samples;
  public static boolean locked = true;
  public static byte rwrKind = 2;
  public static int threat = 2;
  public static int dir = 3;
  public static int packed = 0;
  public static long emitter = 99;
  public static Vec3 radarWorld = new Vec3(1000, 0, 0);
  public static double bearing = 12.5;
  public static boolean empty;
  public static RadiatingEmitterEntry cue;
  public static void sample(ServerLevel sl, long ship, Vec3 pos, EwRwrOut out) {
    samples++;
    out.clear();
    if (empty) return;
    out.threatDir = dir; out.threatLevel = threat; out.locked = locked; out.rwrKind = rwrKind;
    out.packed = packed; out.radarShipId = emitter; out.radarWorld = radarWorld; out.bearingDeg = bearing;
  }
  public static RadiatingEmitterEntry nearestInCue(ServerLevel sl, long ship, Vec3 pos, float cueDeg, boolean prefer) { return cue; }
  public static int sectorKind(int packed, int sector) { return sector < 0 || sector > 7 ? 0 : (packed >>> (sector * 4)) & 0xF; }
}
''',
    'com/yourname/radaraddon/guidance/RadiatingEmitterIndex.java': '''
package com.yourname.radaraddon.guidance;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.phys.Vec3;
public final class RadiatingEmitterIndex {
  public static Vec3 world = new Vec3(100, 0, 0);
  public static Vec3 worldPos(ServerLevel sl, BlockPos pos) { return world; }
}
''',
    'com/yourname/radaraddon/JammingRegistry.java': '''
package com.yourname.radaraddon;
import com.yourname.radaraddon.ew.EwJamSpot;
import net.minecraft.server.level.ServerLevel;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
public final class JammingRegistry {
  public static final List<EwJamSpot> spots = new ArrayList<>();
  public static Collection<EwJamSpot> allVictimSpots(ServerLevel sl) { return spots; }
}
''',
    'com/yourname/radaraddon/IffRegistry.java': '''
package com.yourname.radaraddon;
import net.minecraft.server.level.ServerLevel;
public final class IffRegistry {
  public static long friend = -1L;
  public static boolean isFriend(ServerLevel sl, long own, long other) { return other == friend; }
}
''',
    'com/yourname/radaraddon/RadarRegistry.java': '''
package com.yourname.radaraddon;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import java.util.Collections;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
public final class RadarRegistry {
  public static boolean illuminated;
  public static final Set<BlockPos> illuminators = new HashSet<>();
  public static boolean isShipIlluminated(ServerLevel sl, long ship) { return illuminated; }
  public static Set<BlockPos> getIlluminators(ServerLevel sl, long ship) { return illuminators; }
  public static Map<BlockPos, Long> getTrackingRadars(ServerLevel sl) { return Collections.emptyMap(); }
}
''',
    'com/yourname/radaraddon/radar/SensorIlluminateIndex.java': '''
package com.yourname.radaraddon.radar;
import com.yourname.radaraddon.sensor.IlluminatePulse;
import net.minecraft.server.level.ServerLevel;
public final class SensorIlluminateIndex {
  public static IlluminatePulse pulse;
  public static IlluminatePulse highest(ServerLevel sl, long ship) { return pulse; }
}
''',
    'com/yourname/radaraddon/combat/IncomingMunitionFilter.java': '''
package com.yourname.radaraddon.combat;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
public final class IncomingMunitionFilter {
  public static boolean hostile = true;
  public static boolean isHostileRadarSource(ServerLevel sl, long ship, BlockPos pos) { return hostile; }
}
''',
    'com/yourname/radaraddon/vs2/VsShipCache.java': '''
package com.yourname.radaraddon.vs2;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.phys.Vec3;
public final class VsShipCache {
  public static Vec3 getBlockWorldPos(ServerLevel level, BlockPos pos) { return Vec3.ZERO; }
}
''',
    'com/yourname/radaraddon/vs2/VS2ReflectionHelper.java': '''
package com.yourname.radaraddon.vs2;
import net.minecraft.server.level.ServerLevel;
public final class VS2ReflectionHelper {
  public static boolean live = true;
  public static boolean isLiveMinecraftLevel(ServerLevel sl) { return live; }
}
''',
    'com/yourname/radaraddon/ai/TacticalBudget.java': '''
package com.yourname.radaraddon.ai;
public final class TacticalBudget {
  public static boolean open = true;
  public static int notes;
  public static boolean allow(String world, long tick) { return open; }
  public static void note(String world, long tick, long elapsed) { if (elapsed >= 0) notes++; }
}
''',
}

HARNESS = r'''
import com.yourname.radaraddon.ai.*;
import com.yourname.radaraddon.ew.*;
import com.yourname.radaraddon.guidance.*;
import com.yourname.radaraddon.radar.SensorIlluminateIndex;
import com.yourname.radaraddon.sensor.*;
import com.yourname.radaraddon.IffRegistry;
import com.yourname.radaraddon.JammingRegistry;
import com.yourname.radaraddon.RadarRegistry;
import com.yourname.radaraddon.vs2.VS2ReflectionHelper;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.phys.Vec3;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
public class AiRwrHarness {
  static int n;
  static ServerLevel level = new ServerLevel();
  static void check(boolean ok, String label) { if (!ok) throw new AssertionError(label); n++; }
  static void reset() {
    AiRwrSense.clearAll();
    EwRwrSampler.samples = 0;
    EwRwrSampler.locked = true;
    EwRwrSampler.rwrKind = 2;
    EwRwrSampler.threat = 2;
    EwRwrSampler.dir = 3;
    EwRwrSampler.packed = 0;
    EwRwrSampler.emitter = 99;
    EwRwrSampler.radarWorld = new Vec3(1000, 0, 0);
    EwRwrSampler.bearing = 12.5;
    EwRwrSampler.empty = false;
    TacticalBudget.open = true;
    TacticalBudget.notes = 0;
    JammingRegistry.spots.clear();
    IffRegistry.friend = -1L;
    RadarRegistry.illuminated = false;
    RadarRegistry.illuminators.clear();
    SensorIlluminateIndex.pulse = null;
    VS2ReflectionHelper.live = true;
  }
  static boolean near(Vec3 a, Vec3 b) {
    return Math.abs(a.x - b.x) < 1e-9 && Math.abs(a.y - b.y) < 1e-9 && Math.abs(a.z - b.z) < 1e-9;
  }
  static boolean legacy(long ship) {
    if (!VS2ReflectionHelper.live) return false;
    IlluminatePulse pulse = SensorIlluminateIndex.pulse;
    if (pulse != null && pulse.sourceId != ship && pulse.rank() >= 2) {
      if (pulse.sourceId == 0L || !IffRegistry.isFriend(null, ship, pulse.sourceId)) return true;
    }
    if (RadarRegistry.illuminated) {
      for (BlockPos pos : RadarRegistry.illuminators) {
        if (com.yourname.radaraddon.combat.IncomingMunitionFilter.hostile) return true;
      }
    }
    return false;
  }
  public static void main(String[] args) {
    for (Field field : AiRwrPicture.class.getDeclaredFields()) {
      String type = field.getType().getName();
      check(!type.contains("Vec3") && !type.contains("List") && !type.contains("Map")
          && !type.contains("Set") && !type.contains("Collection"), "picture has no vec or collection");
    }
    for (Method method : AiRwrSense.class.getDeclaredMethods()) {
      if (!Modifier.isPublic(method.getModifiers())) continue;
      String type = method.getReturnType().getName();
      check(!type.contains("Map") && !type.contains("Collection") && !type.contains("List") && !type.contains("Set"),
          "sense does not return a list");
    }
    Vec3 own = new Vec3(0, 0, 0);
    reset();
    AiRwrPicture fcr = AiRwrSense.sense(level, 1, own, Vec3.ZERO, level.time);
    check(fcr.kind() == AiRwrKind.FCR && fcr.sector8() == 3 && fcr.localized() && fcr.emitterShipId() != 0
        && fcr.rangeBand() != AiRwrBand.UNKNOWN, "fcr localizes");
    reset();
    EwRwrSampler.locked = false;
    AiRwrPicture open = AiRwrSense.sense(level, 1, own, Vec3.ZERO, level.time);
    check(!open.localized() && open.emitterShipId() == 0 && open.rangeBand() == AiRwrBand.UNKNOWN
        && open.sector8() == 3 && open.bearingDeg() == 12.5, "unlocked stays coarse");
    reset();
    JammingRegistry.spots.add(new EwJamSpot(8, 0, 0, 0, 50, 1f, Long.MAX_VALUE));
    AiRwrPicture jammed = AiRwrSense.sense(level, 1, own, Vec3.ZERO, level.time);
    check(!jammed.localized(), "enemy beam blinds");
    reset();
    JammingRegistry.spots.add(new EwJamSpot(1, 0, 0, 0, 50, 1f, Long.MAX_VALUE));
    check(AiRwrSense.sense(level, 1, own, Vec3.ZERO, level.time).localized(), "own beam does not blind");
    reset();
    IffRegistry.friend = 5;
    JammingRegistry.spots.add(new EwJamSpot(5, 0, 0, 0, 50, 1f, Long.MAX_VALUE));
    check(AiRwrSense.sense(level, 1, own, Vec3.ZERO, level.time).localized(), "friendly beam does not blind");
    reset();
    EwRwrSampler.rwrKind = 3;
    AiRwrPicture sarh = AiRwrSense.sense(level, 1, own, Vec3.ZERO, level.time);
    check(sarh.kind() == AiRwrKind.FCR && !sarh.inboundMissile(), "sarh is fcr not missile");
    reset();
    EwRwrSampler.rwrKind = 0; EwRwrSampler.threat = 0; EwRwrSampler.dir = -1; EwRwrSampler.packed = EwRwrOut.MSL; EwRwrSampler.locked = false;
    check(AiRwrSense.sense(level, 1, own, Vec3.ZERO, level.time).inboundMissile(), "packed missile flag");
    reset();
    EwRwrSampler.empty = true;
    AiRwrPicture none = AiRwrSense.sense(level, 1, own, Vec3.ZERO, level.time);
    check(none.threatLevel() == 0 && none.kind() == AiRwrKind.NONE && none.sector8() == -1, "empty sample");
    reset();
    level.time = 1000;
    AiRwrSense.sense(level, 8, own, Vec3.ZERO, level.time);
    int once = EwRwrSampler.samples;
    int noted = TacticalBudget.notes;
    level.time = 1005;
    AiRwrPicture again = AiRwrSense.sense(level, 8, own, Vec3.ZERO, level.time);
    check(EwRwrSampler.samples == once && again.ageTicks() > 0, "second call does not sample");
    TacticalBudget.open = false;
    level.time = 1030;
    AiRwrPicture stale = AiRwrSense.sense(level, 8, own, Vec3.ZERO, level.time);
    check(EwRwrSampler.samples == once && stale.ageTicks() >= 20, "budget returns older cache");
    check(TacticalBudget.notes == noted && noted == 1, "sample notes once");
    long ship = 4;
    IlluminateKind[] kinds = { IlluminateKind.SEARCH, IlluminateKind.TRACK, IlluminateKind.TRACK, IlluminateKind.TRACK };
    long[] sources = { 8, 8, 8, 0 };
    boolean[] friends = { false, false, true, false };
    boolean[] illuminated = { false, false, false, false };
    boolean[] hostile = { true, true, true, true };
    boolean[] live = { true, true, true, false };
    for (int i = 0; i < kinds.length; i++) {
      reset();
      VS2ReflectionHelper.live = live[i];
      IffRegistry.friend = friends[i] ? sources[i] : -1L;
      SensorIlluminateIndex.pulse = new IlluminatePulse(ship, sources[i], kinds[i], 0, 1f, 0);
      RadarRegistry.illuminated = illuminated[i];
      check(AiRwrSense.fcLockedNow(level, ship) == legacy(ship), "fc lock matches");
    }
    reset();
    RadarRegistry.illuminated = true;
    RadarRegistry.illuminators.add(new BlockPos());
    com.yourname.radaraddon.combat.IncomingMunitionFilter.hostile = true;
    check(AiRwrSense.fcLockedNow(level, ship) && legacy(ship), "fc lock matches");
    com.yourname.radaraddon.combat.IncomingMunitionFilter.hostile = false;
    check(!AiRwrSense.fcLockedNow(level, ship) && !legacy(ship), "fc lock matches");
    reset();
    Vec3 hit = new Vec3(100, 0, 0);
    int need = EwRwrSampler.DF_FCR_TICKS;
    int ticks = 1;
    long hash = 1L * 17L;
    double u = ((hash & 255) / 255.0) * 2.0 - 1.0;
    double v = (((hash >> 8) & 255) / 255.0) * 2.0 - 1.0;
    double shrink = ticks / (double) need;
    Vec3 expect = hit.add(u * 8.0 * (1.15 - shrink), v * 4.0 * (1.0 - shrink), v * 8.0 * (1.15 - shrink));
    EwDfStep step = EwDfModel.step(1, 0, 0, 0, 0, 0, false, false, true, 42, true, hit);
    check(step.dfTicks() == ticks && step.dfKind() == 2 && step.guess() != null && near(step.guess(), expect),
        "df model matches old formula");
    EwDfStep lost = EwDfModel.step(1, 0, 10, need, 42, 2, false, false, false, 0, false, null);
    check(lost.dfTicks() == 8, "df model matches old formula");
    EwDfStep swap = EwDfModel.step(1, 0, 10, need, 42, 2, false, false, true, 7, false, hit);
    check(swap.dfTicks() == Math.min(EwRwrSampler.DF_SEARCH_TICKS, 10 / 2 + 1) && swap.dfKind() == 1,
        "df model matches old formula");
    reset();
    level.time = 0;
    EwRwrSampler.cue = new RadiatingEmitterEntry(new BlockPos(), 77, RadiatingEmitterKind.TRACKING, new BlockPos());
    RadiatingEmitterIndex.world = new Vec3(100, 0, 0);
    AiArmCue partial = null;
    for (int i = 0; i < EwRwrSampler.DF_FCR_TICKS - 1; i++) partial = AiRwrSense.armCue(level, 16, own, 0f);
    check(partial != null && !partial.localized() && partial.guess() == null && Math.abs(partial.bearingDeg()) > 1e-4,
        "dwell not full");
    AiArmCue full = AiRwrSense.armCue(level, 16, own, 0f);
    check(full != null && full.localized() && full.emitterShipId() == 77 && full.guess() != null, "dwell full");
    EwRwrSampler.cue = null;
    AiArmCue gone = AiRwrSense.armCue(level, 16, own, 0f);
    check(gone != null && !gone.localized() && gone.guess() == null && gone.emitterShipId() == 0
        && Double.isNaN(gone.bearingDeg()), "lost source drops the fix like the player pod");
    EwRwrSampler.cue = new RadiatingEmitterEntry(new BlockPos(), 77, RadiatingEmitterKind.TRACKING, new BlockPos());
    JammingRegistry.spots.add(new EwJamSpot(99, 0, 0, 0, 40, 1f, Long.MAX_VALUE));
    check(AiRwrSense.armCue(level, 16, own, 0f) == null, "jammed cue is empty");
    System.out.println("PASS " + n);
  }
}
'''


def source_contracts():
    moved = (ROOT / 'src/main/java/com/yourname/radaraddon/deadlystrike/DsAirSense.java').read_text(encoding='utf-8')
    if 'SensorIlluminateIndex.highest' in moved or 'fcLockedNow' not in moved:
        raise SystemExit('DsAirSense did not become a forward')
    pod = (EW / 'EwPodIndex.java').read_text(encoding='utf-8')
    if 'EwDfModel.step' not in pod:
        raise SystemExit('EwPodIndex does not call EwDfModel')
    sampler = (EW / 'EwRwrSampler.java').read_text(encoding='utf-8')
    if 'DF_FCR_TICKS = 28' not in sampler or 'double max = fcr ? 2.4' not in sampler:
        raise SystemExit('sampler rules changed')
    diff = subprocess.check_output(
        ['git', 'diff', '-U0', '--', 'src/main/java'], cwd=ROOT, text=True, encoding='utf-8')
    current = ''
    for line in diff.splitlines():
        if line.startswith('+++ b/'):
            current = line[6:]
            continue
        if line.startswith(('---', '+++', 'diff ', '@@')):
            continue
        elif (line.startswith('+') or line.startswith('-')) and 'DsSituationSnapshot' in line:
            if 'FighterAirPilot.java' not in current and 'DsSituationSnapshot.java' not in current:
                raise SystemExit('snapshot call site changed in ' + current)
    pilot = (AI / 'FighterAirPilot.java').read_text(encoding='utf-8')
    if 'AiRwrSense.sense' not in pilot:
        raise SystemExit('pilot does not fill the snapshot from AiRwrSense')
    print('source contracts ok')


def run_java(sense_text: str) -> subprocess.CompletedProcess:
    with tempfile.TemporaryDirectory() as tmp:
        root = Path(tmp)
        sources = []
        for rel, text in STUBS.items():
            path = root / rel
            path.parent.mkdir(parents=True, exist_ok=True)
            path.write_text(text, encoding='utf-8')
            sources.append(path)
        for path in REAL:
            if path.name == 'AiRwrSense.java':
                copy = root / 'AiRwrSense.java'
                copy.write_text(sense_text, encoding='utf-8')
                sources.append(copy)
            else:
                sources.append(path)
        harness = root / 'AiRwrHarness.java'
        harness.write_text(HARNESS, encoding='utf-8')
        sources.append(harness)
        javac = [tool('javac'), '-encoding', 'UTF-8', '-d', tmp, *[str(p) for p in sources]]
        compiled = subprocess.run(javac, capture_output=True, text=True)
        if compiled.returncode != 0:
            return compiled
        return subprocess.run([tool('java'), '-cp', tmp, 'AiRwrHarness'], capture_output=True, text=True)


def expect_ok(result: subprocess.CompletedProcess):
    if result.returncode != 0 or 'PASS ' not in result.stdout:
        raise SystemExit(result.stdout + result.stderr)
    print(result.stdout.strip())


def expect_fail(result: subprocess.CompletedProcess, label: str):
    text = result.stdout + result.stderr
    if result.returncode == 0 or label not in text:
        raise SystemExit(f'demo did not fail {label}\n{text}')
    print(f'demo fail {label}')


def guard_demos():
    guard = [os.environ.get('PYTHON', 'python'), str(ROOT / 'tools/ai/check_ai_sense_guard.py')]
    ok = subprocess.run(guard, capture_output=True, text=True)
    if ok.returncode != 0:
        raise SystemExit(ok.stdout + ok.stderr)
    print(ok.stdout.strip())
    with tempfile.TemporaryDirectory() as tmp:
        root = Path(tmp)
        bad_dir = root / 'src/main/java/com/yourname/radaraddon/ai'
        bad_dir.mkdir(parents=True)
        (bad_dir / 'BadSense.java').write_text(
            'class BadSense { void m(){ RadiatingEmitterIndex.all(null); SensorIlluminateIndex.highest(null, 0); } }\n',
            encoding='utf-8')
        bad = subprocess.run(guard + ['--root', tmp], capture_output=True, text=True)
        if bad.returncode == 0 or 'BadSense.java' not in bad.stdout:
            raise SystemExit('guard missed a planted read\n' + bad.stdout)
        print('demo fail planted read')
        base = root / 'src/main/java/com/yourname/radaraddon/deadlystrike'
        base.mkdir(parents=True)
        (base / 'DsAirSense.java').write_text(
            'class DsAirSense { void m(){ SensorIlluminateIndex.highest(sl, shipId); } }\n',
            encoding='utf-8')
        (bad_dir / 'BadSense.java').unlink()
        old = subprocess.run(guard + ['--root', tmp], capture_output=True, text=True)
        if old.returncode == 0 or 'DsAirSense' not in old.stdout:
            raise SystemExit('guard missed baseline DsAirSense\n' + old.stdout)
        print('demo fail baseline DsAirSense')


def main():
    source_contracts()
    sense = (AI / 'AiRwrSense.java').read_text(encoding='utf-8')
    expect_ok(run_java(sense))
    print('PASS harness')
    jam = sense.replace(
        'boolean localized = !enemyJam(sl, ownShipId, ownPos, now) && out.locked;',
        'boolean localized = out.locked;',
        1)
    throttle = sense.replace(
        'if (cached != null && now >= cached.tick() && now - cached.tick() < 10L) return cached.aged(now);\n',
        '',
        1)
    direct = sense.replace(
        'return finishArm(sl, ownShipId, ownPos, now, hit);',
        'return hit == null ? null : new AiArmCue(true, 0.0, hit.shipId(), '
        'com.yourname.radaraddon.guidance.RadiatingEmitterIndex.worldPos(sl, hit.pos()));',
        1)
    if jam == sense or throttle == sense or direct == sense:
        raise SystemExit('demo patch did not match')
    expect_fail(run_java(jam), 'enemy beam blinds')
    expect_fail(run_java(throttle), 'second call does not sample')
    expect_fail(run_java(direct), 'dwell not full')
    sticky = sense.replace('false, false, present, hitShip, fcr, world);',
                           'true, true, present, hitShip, fcr, world);', 1)
    if sticky == sense:
        raise SystemExit('demo patch did not match')
    expect_fail(run_java(sticky), 'lost source drops the fix')
    guard_demos()


if __name__ == '__main__':
    main()
