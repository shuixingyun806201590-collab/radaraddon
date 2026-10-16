"""PL004-W5: compile the real AiArmThreat / AiRadarEvade against stubs and check the evade state machine.

Runs the acceptance-1 cases, then the four demos (each mutates a copy of the real source in a temp dir and
expects exactly the named case to fail). Nothing in the repository is modified.
"""
import os
import re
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


PKG = ROOT / 'src/main/java/com/yourname/radaraddon'
AI = PKG / 'ai'
NEW = ['ArmThreat.java', 'AiArmThreatMemo.java', 'AiArmThreat.java', 'AiRadarEvadePhase.java',
       'AiRadarEvadeState.java', 'AiRadarEvade.java', 'AiArmWarn.java']
REAL = [AI / name for name in NEW] + [PKG / 'ActiveMissileSnap.java']

STUBS = {
    'net/minecraft/world/phys/Vec3.java': '''
package net.minecraft.world.phys;
public class Vec3 {
  public final double x, y, z;
  public static final Vec3 ZERO = new Vec3(0, 0, 0);
  public Vec3(double x, double y, double z) { this.x = x; this.y = y; this.z = z; }
  public Vec3 add(double a, double b, double c) { return new Vec3(x + a, y + b, z + c); }
  public Vec3 subtract(Vec3 o) { return new Vec3(x - o.x, y - o.y, z - o.z); }
  public double distanceTo(Vec3 o) { return Math.sqrt(distanceToSqr(o)); }
  public double distanceToSqr(Vec3 o) { double dx=x-o.x, dy=y-o.y, dz=z-o.z; return dx*dx+dy*dy+dz*dz; }
  public double lengthSqr() { return x*x+y*y+z*z; }
}
''',
    'net/minecraft/world/phys/AABB.java': '''
package net.minecraft.world.phys;
public class AABB {
  public final double minX, minY, minZ, maxX, maxY, maxZ;
  public AABB(double a, double b, double c, double d, double e, double f) { minX=a; minY=b; minZ=c; maxX=d; maxY=e; maxZ=f; }
}
''',
    'net/minecraft/core/BlockPos.java': '''
package net.minecraft.core;
public class BlockPos {
  private final int x, y, z;
  public BlockPos(int x, int y, int z) { this.x = x; this.y = y; this.z = z; }
  public int getX() { return x; } public int getY() { return y; } public int getZ() { return z; }
  public boolean equals(Object o) { return o instanceof BlockPos p && p.x == x && p.y == y && p.z == z; }
  public int hashCode() { return (x * 31 + y) * 31 + z; }
  public String toString() { return x + "," + y + "," + z; }
}
''',
    'net/minecraft/resources/ResourceLocation.java': '''
package net.minecraft.resources;
public final class ResourceLocation { private final String id; public ResourceLocation(String id) { this.id = id; } public String toString() { return id; } }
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
    'net/minecraft/world/level/Level.java': 'package net.minecraft.world.level; public class Level {}',
    'net/minecraft/server/level/ServerLevel.java': '''
package net.minecraft.server.level;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.Level;
import java.util.ArrayList;
import java.util.List;
public class ServerLevel extends Level {
  public final ResourceKey<Level> dim = ResourceKey.create("minecraft:overworld");
  public long time = 1000;
  public final List<ServerPlayer> players = new ArrayList<>();
  public ResourceKey<Level> dimension() { return dim; }
  public long getGameTime() { return time; }
  public List<ServerPlayer> players() { return players; }
}
''',
    'net/minecraft/network/chat/Component.java': '''
package net.minecraft.network.chat;
public class Component {
  private final String text;
  private Component(String text) { this.text = text; }
  public static Component literal(String text) { return new Component(text); }
  public String getString() { return text; }
}
''',
    'net/minecraft/world/entity/Entity.java': '''
package net.minecraft.world.entity;
import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.Vec3;
import java.util.UUID;
public class Entity {
  public UUID uuid = UUID.randomUUID();
  public Vec3 pos = Vec3.ZERO;
  public Vec3 vel = Vec3.ZERO;
  public boolean alive = true, removed;
  public boolean arm, lost, inbound;
  public Entity vehicle;
  public boolean isAlive() { return alive; }
  public boolean isRemoved() { return removed; }
  public Vec3 position() { return pos; }
  public Vec3 getDeltaMovement() { return vel; }
  public UUID getUUID() { return uuid; }
  public Entity getVehicle() { return vehicle; }
  public BlockPos blockPosition() { return new BlockPos((int) Math.floor(pos.x), (int) Math.floor(pos.y), (int) Math.floor(pos.z)); }
}
''',
    'net/minecraft/server/level/ServerPlayer.java': '''
package net.minecraft.server.level;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.Entity;
import java.util.ArrayList;
import java.util.List;
public class ServerPlayer extends Entity {
  public final List<String> actionbar = new ArrayList<>();
  public final List<String> chat = new ArrayList<>();
  public void displayClientMessage(Component c, boolean overlay) { (overlay ? actionbar : chat).add(c.getString()); }
}
''',
    'net/minecraft/world/level/block/entity/BlockEntity.java': '''
package net.minecraft.world.level.block.entity;
import net.minecraft.core.BlockPos;
public class BlockEntity {
  protected final BlockPos worldPosition;
  public boolean removed;
  public BlockEntity(BlockPos pos) { this.worldPosition = pos; }
  public BlockPos getBlockPos() { return worldPosition; }
  public boolean isRemoved() { return removed; }
}
''',
    'org/apache/logging/log4j/Logger.java': '''
package org.apache.logging.log4j;
import java.util.ArrayList;
import java.util.List;
public class Logger {
  public static final List<String> lines = new ArrayList<>();
  public void info(String message, Object... args) { lines.add(message + " " + java.util.Arrays.toString(args)); }
}
''',
    'org/apache/logging/log4j/LogManager.java': '''
package org.apache.logging.log4j;
public class LogManager { public static Logger getLogger(String name) { return new Logger(); } }
''',
    'testrec/Calls.java': '''
package testrec;
import java.util.ArrayList;
import java.util.List;
public final class Calls { public static final List<String> log = new ArrayList<>(); }
''',
    'com/yourname/radaraddon/block/entity/SearchRadarBlockEntity.java': '''
package com.yourname.radaraddon.block.entity;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.entity.BlockEntity;
public class SearchRadarBlockEntity extends BlockEntity {
  public boolean powered, warmingUp, coolingDown;
  public final String tag;
  public SearchRadarBlockEntity(String tag, BlockPos pos) { super(pos); this.tag = tag; }
  public void setPowered(boolean on) {
    testrec.Calls.log.add(tag + ":" + on);
    if (on) { if (warmingUp || powered) return; coolingDown = false; warmingUp = true; }
    else { boolean was = powered || warmingUp; powered = false; warmingUp = false; if (was) coolingDown = true; }
  }
  public boolean isPowered() { return powered; }
  public boolean isWarmingUp() { return warmingUp; }
  public boolean isCoolingDown() { return coolingDown; }
}
''',
    'com/yourname/radaraddon/block/entity/TrackingRadarBlockEntity.java': '''
package com.yourname.radaraddon.block.entity;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.entity.BlockEntity;
public class TrackingRadarBlockEntity extends BlockEntity {
  public boolean powered, warmingUp, coolingDown;
  public final String tag;
  public TrackingRadarBlockEntity(String tag, BlockPos pos) { super(pos); this.tag = tag; }
  public void setPowered(boolean on) {
    testrec.Calls.log.add(tag + ":" + on);
    if (on) { if (warmingUp || powered) return; coolingDown = false; warmingUp = true; }
    else { boolean was = powered || warmingUp; powered = false; warmingUp = false; if (was) coolingDown = true; }
  }
  public boolean isPowered() { return powered; }
  public boolean isWarmingUp() { return warmingUp; }
  public boolean isCoolingDown() { return coolingDown; }
}
''',
    'com/yourname/radaraddon/block/entity/AirborneRadarBlockEntity.java': '''
package com.yourname.radaraddon.block.entity;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.entity.BlockEntity;
public class AirborneRadarBlockEntity extends BlockEntity {
  public boolean powered, userPowerOff;
  public final String tag;
  public AirborneRadarBlockEntity(String tag, BlockPos pos) { super(pos); this.tag = tag; }
  public void setPowered(boolean p) { testrec.Calls.log.add(tag + ":" + p); powered = p; }
  public void setPowered(boolean p, boolean fromUser) { throw new AssertionError("two-arg setPowered"); }
  public boolean isUserPowerOff() { return userPowerOff; }
  public boolean isPowered() { return powered; }
}
''',
    'com/yourname/radaraddon/ActiveMissileIndex.java': '''
package com.yourname.radaraddon;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;
import java.util.*;
public final class ActiveMissileIndex {
  public static final Map<UUID, Entity> live = new LinkedHashMap<>();
  public static int queries;
  public static List<ActiveMissileSnap> query(ServerLevel level, Vec3 center, double radius) {
    queries++;
    List<ActiveMissileSnap> out = new ArrayList<>();
    for (Entity e : live.values()) if (e.pos.distanceTo(center) <= radius) out.add(new ActiveMissileSnap(e.uuid, e.pos, level.time));
    return out;
  }
  public static Entity resolve(ServerLevel level, UUID id) { return live.get(id); }
}
''',
    'com/yourname/radaraddon/AntiRadiationHelper.java': '''
package com.yourname.radaraddon;
import net.minecraft.world.entity.Entity;
public final class AntiRadiationHelper {
  public static boolean isArm(Entity e) { return e != null && e.arm; }
  public static boolean hasLostLock(Entity e) { return e != null && e.lost; }
}
''',
    'com/yourname/radaraddon/combat/CombatRangeConfig.java': '''
package com.yourname.radaraddon.combat;
public final class CombatRangeConfig { public static final int ESM_MISSILE = 3000; }
''',
    'com/yourname/radaraddon/combat/RwrScan.java': '''
package com.yourname.radaraddon.combat;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;
public final class RwrScan {
  public static double hullHalf(ServerLevel level, long ownShipId) { return 48.0; }
  public static boolean inboundToSelf(ServerLevel level, long ownShipId, Vec3 ownPos, Vec3 ownVel, double hullHalf, Entity e) { return e.inbound; }
  public static int sector8(double bearingDeg) { double a = (bearingDeg + 360.0) % 360.0; return (int) ((a + 22.5) / 45.0) % 8; }
}
''',
    'com/yourname/radaraddon/guidance/ArmSeeker.java': '''
package com.yourname.radaraddon.guidance;
public final class ArmSeeker { public static final double COMMIT_RANGE = 50.0; }
''',
    'com/yourname/radaraddon/guidance/EmitterWatch.java': '''
package com.yourname.radaraddon.guidance;
public final class EmitterWatch { public static final int MEMORY_TICKS = 100; }
''',
    'com/yourname/radaraddon/munitions/AiCombatMass.java': '''
package com.yourname.radaraddon.munitions;
import java.util.HashSet;
import java.util.Set;
public final class AiCombatMass {
  public static final Set<Long> ai = new HashSet<>();
  public static boolean isTaovAi(long shipId) { return ai.contains(shipId); }
}
''',
    'com/yourname/radaraddon/vs2/VS2ReflectionHelper.java': '''
package com.yourname.radaraddon.vs2;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
public final class VS2ReflectionHelper {
  public static boolean isLiveMinecraftLevel(Level level) { return true; }
  public static Object getLoadedShipById(Level level, long shipId) { return shipId > 0 ? Long.valueOf(shipId) : null; }
  public static Object getShipById(Level level, long shipId) { return null; }
  public static AABB getShipyardAABB(Object ship) { long id = (Long) ship; return new AABB(id * 1000, 0, id * 1000, id * 1000 + 15.5, 31.5, id * 1000 + 15.5); }
  public static ServerLevel resolveShipyardLevel(Object ship, ServerLevel fallback) { return fallback; }
}
''',
    'com/yourname/radaraddon/vs2/VsShipCache.java': '''
package com.yourname.radaraddon.vs2;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.phys.Vec3;
import java.util.*;
public class VsShipCache {
  public static final Map<Long, CachedShip> ships = new LinkedHashMap<>();
  public static Collection<CachedShip> all(ServerLevel level) { return ships.values(); }
  public static Optional<CachedShip> get(ServerLevel level, long id) { return Optional.ofNullable(ships.get(id)); }
  public record CachedShip(long id, Vec3 pos, Vec3 vel, double dx, double dy, double dz, long updateTick) {}
}
''',
    'com/yourname/radaraddon/vs2/VsPhysics.java': '''
package com.yourname.radaraddon.vs2;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
public final class VsPhysics {
  public static Object shipAt(Level level, BlockPos pos) { return null; }
  public static long shipId(Object ship) { return ship instanceof Long l ? l : 0L; }
}
''',
    'com/yourname/radaraddon/world/ExistingBlockEntities.java': '''
package com.yourname.radaraddon.world;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;
public final class ExistingBlockEntities {
  public static final List<BlockEntity> loaded = new ArrayList<>();
  public static void forEachBox(Level level, int minX, int minY, int minZ, int maxX, int maxY, int maxZ, Consumer<BlockEntity> consumer) {
    for (BlockEntity be : new ArrayList<>(loaded)) {
      BlockPos p = be.getBlockPos();
      if (p.getX() < minX || p.getX() > maxX || p.getY() < minY || p.getY() > maxY || p.getZ() < minZ || p.getZ() > maxZ) continue;
      consumer.accept(be);
    }
  }
}
''',
}

HARNESS = r'''
import com.yourname.radaraddon.ActiveMissileIndex;
import com.yourname.radaraddon.ai.*;
import com.yourname.radaraddon.block.entity.*;
import com.yourname.radaraddon.munitions.AiCombatMass;
import com.yourname.radaraddon.vs2.VsShipCache;
import com.yourname.radaraddon.world.ExistingBlockEntities;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.phys.Vec3;
import testrec.Calls;
import java.util.*;

public class AiEvadeHarness {
  static int pass;
  static final List<String> failed = new ArrayList<>();
  static ServerLevel level = new ServerLevel();
  static final Vec3 SHIP_POS = new Vec3(0, 64, 0);

  static void check(boolean ok, String what) { if (!ok) throw new AssertionError(what); pass++; }

  static void reset() {
    AiRadarEvade.clearAll();
    ActiveMissileIndex.live.clear();
    ExistingBlockEntities.loaded.clear();
    Calls.log.clear();
    AiCombatMass.ai.clear();
    AiCombatMass.ai.add(7L);
    AiCombatMass.ai.add(8L);
    VsShipCache.ships.clear();
    level.players.clear();
    level.time = 1000;
  }
  static BlockPos yard(long ship, int i) { return new BlockPos((int) (ship * 1000) + i, 8, (int) (ship * 1000) + 2); }
  static SearchRadarBlockEntity search(String tag, long ship, int i, boolean on, boolean cooling) {
    SearchRadarBlockEntity r = new SearchRadarBlockEntity(tag, yard(ship, i)); r.powered = on; r.coolingDown = cooling;
    ExistingBlockEntities.loaded.add(r); return r;
  }
  static TrackingRadarBlockEntity track(String tag, long ship, int i, boolean on, boolean cooling) {
    TrackingRadarBlockEntity r = new TrackingRadarBlockEntity(tag, yard(ship, i)); r.powered = on; r.coolingDown = cooling;
    ExistingBlockEntities.loaded.add(r); return r;
  }
  static AirborneRadarBlockEntity air(String tag, long ship, int i, boolean on, boolean userOff) {
    AirborneRadarBlockEntity r = new AirborneRadarBlockEntity(tag, yard(ship, i)); r.powered = on; r.userPowerOff = userOff;
    ExistingBlockEntities.loaded.add(r); return r;
  }
  /** ARM / normal missile east of the ship flying west at `speed` blocks per tick. */
  static Entity missile(double dist, double speed, boolean arm, boolean lost, boolean inbound) {
    Entity e = new Entity();
    e.pos = new Vec3(SHIP_POS.x + dist, SHIP_POS.y, SHIP_POS.z);
    e.vel = new Vec3(-speed, 0, 0);
    e.arm = arm; e.lost = lost; e.inbound = inbound;
    ActiveMissileIndex.live.put(e.uuid, e);
    return e;
  }
  static void tick(long ship) { AiRadarEvade.tickShip(level, ship, SHIP_POS, Vec3.ZERO, level.time); }
  static void advance(int ticks) { level.time += ticks; }
  static AiRadarEvadeState st(long ship) { return AiRadarEvade.state(level.dimension(), ship); }
  static long count(String call) { return Calls.log.stream().filter(call::equals).count(); }
  static boolean only(String... calls) {
    List<String> want = new ArrayList<>(Arrays.asList(calls)); List<String> got = new ArrayList<>(Calls.log);
    Collections.sort(want); Collections.sort(got); return want.equals(got);
  }
  /** first-seen tick for the ship, then forget whatever it did. */
  static void seen(long ship) { tick(ship); Calls.log.clear(); advance(5); }

  static void c1Silent() {
    reset();
    search("S1", 7, 1, true, false); track("T1", 7, 2, true, false); search("S2", 7, 3, false, true);
    seen(7);
    Entity m = missile(400, 4, true, false, true);
    long now = level.time;
    tick(7);
    AiRadarEvadeState s = st(7);
    check(s != null && s.phase == AiRadarEvadePhase.SILENT, "c1 silent: phase SILENT");
    check(count("S1:false") == 1 && count("T1:false") == 1, "c1 silent: both open radars get one setPowered(false)");
    check(count("S2:false") == 0 && only("S1:false", "T1:false"), "c1 silent: radar already off gets nothing");
    int eta = (int) Math.ceil(400 / 4.0);
    long span = s.until - now;
    check(span >= 100 + eta && span <= 600, "c1 silent: until in [MEMORY+eta, 600] (span=" + span + ")");
    check(s.evades == 1 && s.silenced.size() == 2 && s.lastNote.contains("-> SILENT until " + s.until), "c1 silent: one evade logged");
    check(s.lastNote.contains("arm=" + m.uuid) && s.lastNote.contains("dist=400"), "c1 silent: log names arm and dist");
  }

  static void c2TooLate() {
    reset();
    search("S1", 7, 1, true, false); track("T1", 7, 2, true, false);
    seen(7);
    missile(120, 4, true, false, true);
    tick(7);
    AiRadarEvadeState s = st(7);
    check(s.phase == AiRadarEvadePhase.OPEN && Calls.log.isEmpty() && s.evades == 0, "c2 too late: no shutdown");
    check(s.lastNote.contains("-> too late"), "c2 too late: too late recorded");
  }

  static void c3Extend() {
    reset();
    search("S1", 7, 1, true, false); track("T1", 7, 2, true, false);
    seen(7);
    missile(400, 4, true, false, true);
    tick(7);
    long first = st(7).until;
    advance(5);
    Entity second = missile(300, 1, true, false, true);
    long now = level.time;
    tick(7);
    AiRadarEvadeState s = st(7);
    check(s.phase == AiRadarEvadePhase.SILENT && s.until > first, "c3 extend: until extended");
    check(s.until - now <= 600, "c3 extend: extension capped at 600");
    check(s.evades == 1 && only("S1:false", "T1:false"), "c3 extend: not a new evade, no new calls");
    advance(5);
    ActiveMissileIndex.live.remove(second.uuid);
    missile(250, 0, true, false, true);
    now = level.time;
    tick(7);
    check(st(7).until - now == 600 && st(7).evades == 1, "c3 extend: non-closing missile hits the 600 cap");
  }

  static void c4Reopen() {
    reset();
    search("S1", 8, 1, true, false); track("T1", 8, 2, true, false);
    AirborneRadarBlockEntity a1 = air("A1", 8, 3, true, false);
    search("S3", 8, 4, false, true);
    seen(8);
    Entity m = missile(400, 4, true, false, true);
    tick(8);
    AiRadarEvadeState s = st(8);
    check(s.phase == AiRadarEvadePhase.SILENT && only("S1:false", "T1:false", "A1:false"), "c4 reopen: three recorded");
    Calls.log.clear();
    a1.userPowerOff = true;  // the player switched the airborne radar off by hand while silent
    ActiveMissileIndex.live.remove(m.uuid);
    level.time = s.until - 1;
    tick(8);
    check(s.phase == AiRadarEvadePhase.SILENT && Calls.log.isEmpty(), "c4 reopen: still silent before until");
    level.time = s.until;
    tick(8);
    check(s.phase == AiRadarEvadePhase.REOPEN_PENDING && Calls.log.isEmpty(), "c4 reopen: pending, no reopen yet");
    advance(5);
    tick(8);
    check(s.phase == AiRadarEvadePhase.OPEN, "c4 reopen: back to OPEN");
    check(only("S1:true", "T1:true"), "c4 reopen: only the recorded radars reopen, user-off airborne skipped: " + Calls.log);
    check(s.lastNote.startsWith("-> REOPEN"), "c4 reopen: REOPEN logged");
  }

  static void c4bPendingThreat() {
    reset();
    search("S1", 7, 1, true, false);
    seen(7);
    Entity m = missile(400, 4, true, false, true);
    tick(7);
    AiRadarEvadeState s = st(7);
    ActiveMissileIndex.live.remove(m.uuid);
    level.time = s.until;
    tick(7);
    check(s.phase == AiRadarEvadePhase.REOPEN_PENDING, "c4b pending: pending");
    advance(5);
    missile(900, 4, true, false, true);
    Calls.log.clear();
    tick(7);
    check(s.phase == AiRadarEvadePhase.SILENT && Calls.log.isEmpty() && s.evades == 1, "c4b pending: new threat goes back to SILENT");
  }

  static void cycleEvade(long ship) {
    Entity m = missile(400, 4, true, false, true);
    tick(ship);
    AiRadarEvadeState s = st(ship);
    ActiveMissileIndex.live.remove(m.uuid);
    level.time = s.until;
    tick(ship);
    advance(5);
    tick(ship);
    advance(5);
  }

  static void c5Budget() {
    reset();
    search("S1", 7, 1, true, false); track("T1", 7, 2, true, false);
    seen(7);
    for (int i = 0; i < 6; i++) cycleEvade(7);
    AiRadarEvadeState s = st(7);
    check(s.evades == 6 && s.phase == AiRadarEvadePhase.OPEN, "c5 budget: six evades done");
    Calls.log.clear();
    missile(400, 4, true, false, true);
    tick(7);
    check(Calls.log.isEmpty() && s.phase == AiRadarEvadePhase.OPEN && s.evades == 6, "c5 budget: seventh does not shut down");
    check(s.lastNote.contains("-> evade budget spent"), "c5 budget: evade budget spent");
  }

  static void c6PlayerShip() {
    reset();
    search("P1", 9, 1, true, false); track("P2", 9, 2, true, false); search("P3", 9, 3, false, false);
    tick(9);
    advance(5);
    missile(400, 4, true, false, true);
    tick(9);
    advance(5);
    missile(1200, 4, true, false, true);
    tick(9);
    check(Calls.log.isEmpty() && st(9) == null, "c6 player ship: never touched (no shutdown, no first-seen)");
  }

  static void c7ArmFilter() {
    reset();
    search("S1", 7, 1, true, false); track("T1", 7, 2, true, false);
    seen(7);
    Entity plain = missile(400, 4, false, false, true);
    tick(7);
    check(Calls.log.isEmpty() && st(7).phase == AiRadarEvadePhase.OPEN, "c7 arm filter: plain missile does not trigger");
    ActiveMissileIndex.live.remove(plain.uuid);
    advance(5);
    Entity lost = missile(400, 4, true, true, true);
    tick(7);
    check(Calls.log.isEmpty() && st(7).phase == AiRadarEvadePhase.OPEN, "c7 arm filter: lost-lock arm does not trigger");
    ActiveMissileIndex.live.remove(lost.uuid);
    advance(5);
    Entity away = missile(400, 4, true, false, false);
    tick(7);
    check(Calls.log.isEmpty(), "c7 arm filter: arm not inbound does not trigger");
    ActiveMissileIndex.live.remove(away.uuid);
    advance(5);
    missile(300, 4, false, false, true);
    Entity arm = missile(900, 4, true, false, true);
    ArmThreat t = AiArmThreat.scan(level, 7, SHIP_POS, Vec3.ZERO, level.time);
    check(t != null && arm.uuid.equals(t.missileUuid()) && Math.abs(t.distance() - 900) < 1e-6, "c7 arm filter: arm behind a nearer plain missile is picked");
    check(t.sector8() == 0 && t.etaTicks() == 225, "c7 arm filter: sector and eta");
    tick(7);
    check(st(7).phase == AiRadarEvadePhase.SILENT && only("S1:false", "T1:false"), "c7 arm filter: arm behind plain missile triggers");
  }

  static void c8FirstSeen() {
    reset();
    search("S1", 7, 1, false, false); track("T1", 7, 2, false, false);
    SearchRadarBlockEntity hot = search("S2", 7, 3, false, true);
    air("A1", 7, 4, false, true);
    // state wiped as after a restart / chunk reload / new ship id
    AiRadarEvade.clearAll();
    tick(7);
    check(only("S1:true", "T1:true"), "c8 first-seen: closed radars reopened, cooling and user-off skipped: " + Calls.log);
    AiRadarEvadeState s = st(7);
    check(s != null && s.phase == AiRadarEvadePhase.OPEN && s.lastNote.contains("-> first-seen reopen 2 radars"), "c8 first-seen: state OPEN, logged");
    Calls.log.clear();
    hot.coolingDown = false;
    advance(AiRadarEvade.SWEEP_RETRY);
    tick(7);
    check(only("S2:true") && !s.sweepPending, "c8b sweep: radar cooling at first sight reopens after its cooldown");
    Calls.log.clear();
    advance(AiRadarEvade.SWEEP_RETRY);
    tick(7);
    check(Calls.log.isEmpty(), "c8b sweep: sweep is done");
  }

  static void c9Release() {
    reset();
    SearchRadarBlockEntity s1 = search("S1", 7, 1, true, false);
    seen(7);
    missile(400, 4, true, false, true);
    tick(7);
    check(st(7).phase == AiRadarEvadePhase.SILENT, "c9 release: silent");
    AiRadarEvade.releaseShip(7);
    check(st(7) == null, "c9 release: ship gone drops state");
    ActiveMissileIndex.live.clear();
    Calls.log.clear();
    advance(200);
    s1.coolingDown = false;  // its 100-tick cooldown has run out by the time the ship is seen again
    tick(7);
    check(only("S1:true"), "c9 release: next sight reopens the radar it had shut");
    AiRadarEvade.clearDimension(level.dimension());
    check(st(7) == null, "c9 release: dimension unload drops state");
  }

  static void c10PlayerHint() {
    reset();
    VsShipCache.ships.put(9L, new VsShipCache.CachedShip(9L, SHIP_POS, Vec3.ZERO, 20, 10, 40, level.time));
    VsShipCache.ships.put(7L, new VsShipCache.CachedShip(7L, new Vec3(5000, 64, 0), Vec3.ZERO, 20, 10, 40, level.time));
    ServerPlayer onDeck = new ServerPlayer();
    onDeck.pos = new Vec3(3, 70, 10);
    ServerPlayer aiCrew = new ServerPlayer();
    aiCrew.pos = new Vec3(5002, 70, 0);
    ServerPlayer ashore = new ServerPlayer();
    ashore.pos = new Vec3(-800, 64, 0);
    level.players.add(onDeck); level.players.add(aiCrew); level.players.add(ashore);
    missile(400, 4, true, false, true);
    AiArmWarn.tickPlayers(level, level.time);
    check(onDeck.actionbar.size() == 1 && onDeck.actionbar.get(0).equals("反辐射弹来袭 · 扇区 0"), "c10 hint: player ship gets one actionbar line " + onDeck.actionbar);
    check(onDeck.chat.isEmpty() && aiCrew.actionbar.isEmpty() && ashore.actionbar.isEmpty(), "c10 hint: only the player ship crew, as actionbar");
    advance(10);
    AiArmWarn.tickPlayers(level, level.time);
    check(onDeck.actionbar.size() == 1, "c10 hint: same missile not repeated");
    advance(10);
    missile(600, 4, true, false, true);
    ActiveMissileIndex.live.values().removeIf(e -> e.pos.x < 500);
    AiArmWarn.tickPlayers(level, level.time);
    check(onDeck.actionbar.size() == 2, "c10 hint: a new missile is announced");
    check(Calls.log.isEmpty(), "c10 hint: no radar touched");
  }

  static void run(String label, Runnable r) {
    try { r.run(); System.out.println("ok " + label); }
    catch (Throwable t) { failed.add(label); System.out.println("FAIL " + label + ": " + t.getMessage()); }
  }

  public static void main(String[] args) {
    for (Class<?> c : new Class<?>[]{AiRadarEvade.class, AiArmThreat.class, AiArmWarn.class, AiRadarEvadeState.class, ArmThreat.class, AiArmThreatMemo.class}) {
      check(c.getDeclaredClasses().length == 0, "no nested types in " + c.getSimpleName());
    }
    run("c1 silent", AiEvadeHarness::c1Silent);
    run("c2 too late", AiEvadeHarness::c2TooLate);
    run("c3 extend", AiEvadeHarness::c3Extend);
    run("c4 reopen", AiEvadeHarness::c4Reopen);
    run("c4b pending", AiEvadeHarness::c4bPendingThreat);
    run("c5 budget", AiEvadeHarness::c5Budget);
    run("c6 player ship", AiEvadeHarness::c6PlayerShip);
    run("c7 arm filter", AiEvadeHarness::c7ArmFilter);
    run("c8 first-seen", AiEvadeHarness::c8FirstSeen);
    run("c9 release", AiEvadeHarness::c9Release);
    run("c10 hint", AiEvadeHarness::c10PlayerHint);
    if (!failed.isEmpty()) { System.out.println("FAILED " + failed); System.exit(1); }
    System.out.println("PASS " + pass);
  }
}
'''

# (label that must fail, file, exact text to replace, replacement)
DEMOS = [
    ('c1 silent', 'AiRadarEvade.java', '\t\t\tif (!isRadiating(be)) continue;\n\t\t\tst.silenced.add', '\t\t\tst.silenced.add'),
    ('c5 budget', 'AiRadarEvade.java',
     '\t\tif (st.evades >= MAX_EVADES) {\n\t\t\tnote(shipId, st, now, head(threat) + " -> evade budget spent");\n\t\t\treturn;\n\t\t}\n', ''),
    ('c7 arm filter', 'AiArmThreat.java', '\t\t\tif (!AntiRadiationHelper.isArm(e)) continue;\n', ''),
    ('c8 first-seen', 'AiRadarEvade.java', '\t\t\tsweep(level, shipId, st, now);\n', ''),
]


def source_contracts():
    seeker = (PKG / 'guidance/ArmSeeker.java').read_text(encoding='utf-8')
    watch = (PKG / 'guidance/EmitterWatch.java').read_text(encoding='utf-8')
    ranges = (PKG / 'combat/CombatRangeConfig.java').read_text(encoding='utf-8')
    if 'COMMIT_RANGE = 50.0' not in seeker or 'MEMORY_TICKS = 100' not in watch or 'ESM_MISSILE = 3000' not in ranges:
        raise SystemExit('stub constants no longer match ArmSeeker / EmitterWatch / CombatRangeConfig')
    be = PKG / 'block/entity'
    for name, needs in (
            ('SearchRadarBlockEntity.java', ['public void setPowered(boolean targetPowered)', 'public boolean isWarmingUp()', 'public boolean isCoolingDown()']),
            ('TrackingRadarBlockEntity.java', ['public void setPowered(boolean targetPowered)', 'public boolean isWarmingUp()', 'public boolean isCoolingDown()']),
            ('AirborneRadarBlockEntity.java', ['public void setPowered(boolean p) {', 'public boolean isUserPowerOff()', 'public boolean isPowered()'])):
        text = (be / name).read_text(encoding='utf-8')
        for need in needs:
            if need not in text:
                raise SystemExit(f'{name} no longer has {need}')
    two_arg = re.compile(r'setPowered\([^()]*,')
    for name in NEW:
        text = (AI / name).read_text(encoding='utf-8')
        if two_arg.search(text):
            raise SystemExit(f'{name} calls two-arg setPowered')
        if 'RadiatingEmitterIndex' in text:
            raise SystemExit(f'{name} reads the emitter index')
        decls = re.findall(r'^\s*(?:public |private |protected |static |final |abstract )*(?:class|record|enum|interface) \w+', text, re.M)
        if len(decls) != 1:
            raise SystemExit(f'{name} declares {len(decls)} types; new types must be top-level')
    tick = (PKG / 'deadlystrike/DsServerTick.java').read_text(encoding='utf-8')
    brain = tick.find('guard(level, "ship-brain"')
    evade = tick.find('guard(level, "radar-evade", () -> com.yourname.radaraddon.ai.AiRadarEvade.tickLevel(level));')
    if brain < 0 or evade < 0 or evade < brain or tick.find('guard(', brain + 1) != evade:
        raise SystemExit('radar-evade guard is not right after ship-brain in DsServerTick.onLevelTick')
    if 'AiArmWarn.forget' not in tick:
        raise SystemExit('player hint table is not cleared on logout')
    if 'AiRadarEvade' in (PKG / 'deadlystrike/DsShipBrain.java').read_text(encoding='utf-8'):
        raise SystemExit('AiRadarEvade must not hang off DsShipBrain.tickShip')
    cache = (PKG / 'vs2/VsShipCache.java').read_text(encoding='utf-8')
    if cache.count('AiRadarEvade.releaseShip(id)') != 2 or cache.count('SensorAiLease.release(id)') != 2:
        raise SystemExit('AiRadarEvade.releaseShip is not next to both SensorAiLease.release calls')
    events = (PKG / 'ServerEvents.java').read_text(encoding='utf-8')
    if 'AiRadarEvade.clearDimension(dim)' not in events or 'AiRadarEvade::clearAll' not in events:
        raise SystemExit('AiRadarEvade is not cleared on level unload / server stop')
    guard = subprocess.run([sys.executable, str(ROOT / 'tools/ai/check_ai_sense_guard.py')], capture_output=True, text=True)
    if guard.returncode != 0:
        raise SystemExit('ai sense guard failed\n' + guard.stdout + guard.stderr)
    print('source contracts ok')


def run_java(overrides: dict) -> subprocess.CompletedProcess:
    with tempfile.TemporaryDirectory() as tmp:
        root = Path(tmp)
        sources = []
        for rel, text in STUBS.items():
            path = root / 'src' / rel
            path.parent.mkdir(parents=True, exist_ok=True)
            path.write_text(text, encoding='utf-8')
            sources.append(path)
        for path in REAL:
            if path.name in overrides:
                copy = root / 'src/com/yourname/radaraddon/ai' / path.name
                copy.parent.mkdir(parents=True, exist_ok=True)
                copy.write_text(overrides[path.name], encoding='utf-8')
                sources.append(copy)
            else:
                sources.append(path)
        harness = root / 'src/AiEvadeHarness.java'
        harness.write_text(HARNESS, encoding='utf-8')
        sources.append(harness)
        out = root / 'classes'
        out.mkdir()
        javac = [tool('javac'), '--release', '17', '-encoding', 'UTF-8', '-d', str(out), *[str(p) for p in sources]]
        compiled = subprocess.run(javac, capture_output=True, text=True)
        if compiled.returncode != 0:
            return compiled
        # enum switch / anonymous classes would emit Outer$1.class; tick-path types stay top-level.
        nested = sorted(p.name for p in (out / 'com/yourname/radaraddon/ai').glob('*$*.class'))
        if nested:
            return subprocess.CompletedProcess(javac, 1, 'FAIL nested class files: ' + ', '.join(nested) + '\n', '')
        return subprocess.run([tool('java'), '-Dfile.encoding=UTF-8', '-cp', str(out), 'AiEvadeHarness'],
                              capture_output=True, text=True, encoding='utf-8')


def main():
    source_contracts()
    result = run_java({})
    if result.returncode != 0 or 'PASS ' not in result.stdout:
        raise SystemExit(result.stdout + result.stderr)
    print(result.stdout.strip())
    for label, name, old, new in DEMOS:
        text = (AI / name).read_text(encoding='utf-8')
        if text.count(old) != 1:
            raise SystemExit(f'demo anchor for {label} not found once in {name}')
        demo = run_java({name: text.replace(old, new)})
        out = demo.stdout + demo.stderr
        if demo.returncode == 0 or f'FAIL {label}:' not in out:
            raise SystemExit(f'demo did not fail {label}\n{out}')
        others = [line for line in demo.stdout.splitlines() if line.startswith('FAIL ') and not line.startswith(f'FAIL {label}:')]
        print(f'demo fail {label}' + (f' (also: {len(others)} other)' if others else ''))
    print('ai radar evade ok')


if __name__ == '__main__':
    main()
