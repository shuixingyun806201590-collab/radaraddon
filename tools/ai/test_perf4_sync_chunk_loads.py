"""PERF-4 (user 11-08 "需要修复"; spark k4o903l3G9 / FbogwVWBFr; census: unknown +52514/min): our tick / scan / BE reads never load a
chunk, and the census names who adds UNKNOWN tickets and who forces chunks.

1. Call sites against a stub server world (javac + stubs). The stub level knows FULL chunks, chunks that hold a ticket but are still
   loading (Level.hasChunk true, getChunkNow null: exactly where the old guards let a read through) and absent chunks. Every read
   that vanilla would serve by a synchronous load (getBlockState / getHeight / getChunk(x, z) / getSignal / Forge's setPosRaw) on a
   chunk that is not FULL is counted as a load. The same probe runs the code of this branch and the code of the baseline commit:
   - unloaded target: new code loads nothing and degrades per the card (Norden: last height else NaN; EMALS: track ends; wheel top:
     NaN; wheel redstone: 0; tracking-radar scan: only loaded chunks; observer anchor: skipped this tick). The baseline loads (the
     regression demonstrated on the old code).
   - loaded target: new and old give the same result (Norden height, EMALS length / start, wheel top, signal, radar scan, anchor).
2. Census sources (real ChunkTicketSources): UNKNOWN tickets added from two classes through stub vanilla frames are ranked by class,
   the per-second sample budget drops the excess, the "not FULL" ranking counts loads only; vanilla-only stacks get a
   minecraft: name; forced tickets are grouped by 32x32-chunk regions with a sample, top 10.
3. Source contracts: the census hooks do nothing when the census is off, the mixins only observe and are listed, SRG names, no
   hasChunk / hasChunkAt / isLoaded guard left in the touched call sites, the 12 BE scans use getChunkNow.
Needs a JDK. Run: python tools/ai/test_perf4_sync_chunk_loads.py
"""
from pathlib import Path
import os
import re
import shutil
import subprocess
import tempfile

ROOT = Path(__file__).resolve().parents[2]
# PERF4_ROOT=<another checkout>: run the same test on other code (e.g. the baseline worktree, to watch it fail)
SRC_ROOT = Path(os.environ.get("PERF4_ROOT", ROOT))
SRC = SRC_ROOT / "src/main/java/com/yourname/radaraddon"
BASELINE = os.environ.get("PERF4_BASELINE", "a6f12a4c")
PASS = FAIL = SKIP = 0


def check(cond, msg):
    global PASS, FAIL
    if cond:
        PASS += 1
    else:
        FAIL += 1
        print("FAIL", msg)


def cut(text, signature):
    """The method whose header contains signature, javadoc excluded, up to its closing brace."""
    i = text.index(signature)
    i = text.rfind("\n", 0, i) + 1
    depth, j = 0, text.index("{", i)
    while True:
        if text[j] == "{":
            depth += 1
        elif text[j] == "}":
            depth -= 1
            if depth == 0:
                return text[i:j + 1]
        j += 1


def source(rel):
    p = SRC / rel
    return p.read_text(encoding="utf-8") if p.exists() else ""


def baseline(rel):
    r = subprocess.run(["git", "show", f"{BASELINE}:src/main/java/com/yourname/radaraddon/{rel}"], cwd=ROOT,
                       capture_output=True, text=True, encoding="utf-8")
    return r.stdout if r.returncode == 0 else None


def run_java(javac, java, sources, main, cp=""):
    t = Path(tempfile.mkdtemp(prefix="perf4_"))
    try:
        (t / "out").mkdir()
        files = []
        for rel, text in sources.items():
            p = t / "src" / rel
            p.parent.mkdir(parents=True, exist_ok=True)
            p.write_text(text, encoding="utf-8")
            files.append(str(p))
        args = [javac, "-encoding", "UTF-8", "-proc:none", "-nowarn", "-d", str(t / "out")]
        if cp:
            args += ["-cp", cp]
        r = subprocess.run(args + files, capture_output=True, text=True)
        if r.returncode != 0:
            return None, r.stdout + r.stderr
        p = subprocess.run([java, "-cp", os.pathsep.join(x for x in [str(t / "out"), cp] if x), main], capture_output=True, text=True)
        return p.stdout, p.stderr
    finally:
        shutil.rmtree(t, ignore_errors=True)


# ------------------------------------------------------------------------------------------------ stubs (vanilla shapes)
STUBS = {
    "javax/annotation/Nullable.java": "package javax.annotation; public @interface Nullable {}",
    "net/minecraft/util/Mth.java": "package net.minecraft.util; public class Mth { public static int floor(double d){ return (int) Math.floor(d); } }",
    "net/minecraft/core/Direction.java": r"""
package net.minecraft.core;
public enum Direction {
  DOWN(0,-1,0), UP(0,1,0), NORTH(0,0,-1), SOUTH(0,0,1), WEST(-1,0,0), EAST(1,0,0);
  final int x, y, z; Direction(int x, int y, int z){ this.x = x; this.y = y; this.z = z; }
  public int getStepX(){ return x; } public int getStepY(){ return y; } public int getStepZ(){ return z; }
  public Direction getOpposite(){ switch (this) { case DOWN: return UP; case UP: return DOWN; case NORTH: return SOUTH; case SOUTH: return NORTH; case WEST: return EAST; default: return WEST; } }
  public Direction getClockWise(){ switch (this) { case NORTH: return EAST; case EAST: return SOUTH; case SOUTH: return WEST; case WEST: return NORTH; default: return this; } }
  public Direction getCounterClockWise(){ return getClockWise().getOpposite(); }
  public enum Axis { X, Y, Z }
}""",
    "net/minecraft/core/BlockPos.java": r"""
package net.minecraft.core;
public class BlockPos {
  protected int x, y, z;
  public BlockPos(int x, int y, int z){ this.x = x; this.y = y; this.z = z; }
  public int getX(){ return x; } public int getY(){ return y; } public int getZ(){ return z; }
  public BlockPos relative(Direction d){ return relative(d, 1); }
  public BlockPos relative(Direction d, int n){ return new BlockPos(x + d.getStepX() * n, y + d.getStepY() * n, z + d.getStepZ() * n); }
  public BlockPos immutable(){ return new BlockPos(x, y, z); }
  public BlockPos subtract(BlockPos o){ return new BlockPos(x - o.x, y - o.y, z - o.z); }
  public double distSqr(BlockPos o){ double a = x - o.x, b = y - o.y, c = z - o.z; return a * a + b * b + c * c; }
  @Override public boolean equals(Object o){ return o instanceof BlockPos p && p.x == x && p.y == y && p.z == z; }
  @Override public int hashCode(){ return (x * 31 + y) * 31 + z; }
  @Override public String toString(){ return "(" + x + "," + y + "," + z + ")"; }
  public static class MutableBlockPos extends BlockPos {
    public MutableBlockPos(){ super(0, 0, 0); }
    public MutableBlockPos set(int x, int y, int z){ this.x = x; this.y = y; this.z = z; return this; }
  }
}""",
    "net/minecraft/world/phys/Vec3.java": r"""
package net.minecraft.world.phys;
public class Vec3 { public static final Vec3 ZERO = new Vec3(0, 0, 0); public final double x, y, z;
  public Vec3(double x, double y, double z){ this.x = x; this.y = y; this.z = z; } }""",
    "net/minecraft/world/phys/shapes/VoxelShape.java": r"""
package net.minecraft.world.phys.shapes;
import net.minecraft.core.Direction;
public class VoxelShape { final double top; public VoxelShape(double top){ this.top = top; }
  public boolean isEmpty(){ return top < 0; } public double max(Direction.Axis a){ return top; } }""",
    "net/minecraft/world/level/block/state/properties/Property.java":
        "package net.minecraft.world.level.block.state.properties; public class Property<T extends Comparable<T>> {}",
    "net/minecraft/world/level/block/state/properties/DirectionProperty.java":
        "package net.minecraft.world.level.block.state.properties; public class DirectionProperty extends Property<net.minecraft.core.Direction> {}",
    "net/minecraft/world/level/block/Block.java": r"""
package net.minecraft.world.level.block;
import net.minecraft.world.level.block.state.BlockState;
public class Block { final BlockState def; public Block(boolean air){ def = new BlockState(this, null, air ? -1 : 1.0, air); }
  public BlockState defaultBlockState(){ return def; } }""",
    "net/minecraft/world/level/block/Blocks.java": r"""
package net.minecraft.world.level.block;
public class Blocks { public static final Block AIR = new Block(true), VOID_AIR = new Block(true), STONE = new Block(false); }""",
    "net/minecraft/world/level/block/state/BlockState.java": r"""
package net.minecraft.world.level.block.state;
import net.minecraft.core.BlockPos; import net.minecraft.core.Direction;
import net.minecraft.world.level.BlockGetter; import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.properties.Property; import net.minecraft.world.phys.shapes.VoxelShape;
public class BlockState { final Block block; final Direction facing; final double top; final boolean air;
  public BlockState(Block b, Direction f, double top, boolean air){ block = b; facing = f; this.top = top; this.air = air; }
  public Block getBlock(){ return block; } public boolean isAir(){ return air; }
  @SuppressWarnings("unchecked") public <T extends Comparable<T>> T getValue(Property<T> p){ return (T) facing; }
  public VoxelShape getCollisionShape(BlockGetter g, BlockPos p){ return new VoxelShape(air ? -1 : top); }
  @Override public String toString(){ return air ? "air" : block.getClass().getSimpleName() + (facing == null ? "" : ":" + facing); } }""",
    "net/minecraft/world/level/block/entity/BlockEntity.java": r"""
package net.minecraft.world.level.block.entity;
import net.minecraft.core.BlockPos;
public class BlockEntity { protected BlockPos worldPosition; public boolean removed;
  public BlockEntity(BlockPos p){ worldPosition = p; } public BlockPos getBlockPos(){ return worldPosition; } public boolean isRemoved(){ return removed; } }""",
    "net/minecraft/world/level/levelgen/Heightmap.java":
        "package net.minecraft.world.level.levelgen; public class Heightmap { public enum Types { MOTION_BLOCKING, MOTION_BLOCKING_NO_LEAVES, WORLD_SURFACE } }",
    "net/minecraft/world/level/BlockGetter.java": r"""
package net.minecraft.world.level;
public interface BlockGetter { net.minecraft.world.level.block.state.BlockState getBlockState(net.minecraft.core.BlockPos p);
  boolean isOutsideBuildHeight(net.minecraft.core.BlockPos p); }""",
    "net/minecraft/world/level/LevelReader.java":
        "package net.minecraft.world.level; public interface LevelReader extends BlockGetter { boolean hasChunk(int x, int z); }",
    "net/minecraft/world/level/chunk/ChunkSource.java": "package net.minecraft.world.level.chunk; public abstract class ChunkSource {}",
    "net/minecraft/world/level/chunk/ChunkAccess.java": "package net.minecraft.world.level.chunk; public abstract class ChunkAccess {}",
    "net/minecraft/world/level/Level.java": r"""
package net.minecraft.world.level;
import net.minecraft.core.BlockPos; import net.minecraft.core.Direction;
public abstract class Level implements LevelReader {
  public boolean isClientSide;
  public abstract net.minecraft.world.level.chunk.ChunkSource getChunkSource();
  public abstract net.minecraft.world.level.chunk.LevelChunk getChunk(int x, int z);
  public abstract int getHeight(net.minecraft.world.level.levelgen.Heightmap.Types t, int x, int z);
  public abstract int getSignal(BlockPos p, Direction d);
  public int getSeaLevel(){ return 63; } public int getMinBuildHeight(){ return -64; } public int getMaxBuildHeight(){ return 320; }
  public boolean isOutsideBuildHeight(BlockPos p){ return p.getY() < getMinBuildHeight() || p.getY() >= getMaxBuildHeight(); }
}""",
    "net/minecraft/world/level/chunk/LevelChunk.java": r"""
package net.minecraft.world.level.chunk;
import net.minecraft.core.BlockPos; import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.entity.BlockEntity; import net.minecraft.world.level.block.state.BlockState;
import java.util.Map;
public class LevelChunk extends ChunkAccess { final ServerLevel w; final int cx, cz;
  public LevelChunk(ServerLevel w, int cx, int cz){ this.w = w; this.cx = cx; this.cz = cz; }
  public BlockState getBlockState(BlockPos p){ return w.raw(p); }
  public int getHeight(net.minecraft.world.level.levelgen.Heightmap.Types t, int lx, int lz){ return w.rawHeight(cx * 16 + lx, cz * 16 + lz) - 1; }
  public Map<BlockPos, BlockEntity> getBlockEntities(){ return w.bes(cx, cz); } }""",
    "net/minecraft/server/level/ServerChunkCache.java": r"""
package net.minecraft.server.level;
import net.minecraft.world.level.chunk.LevelChunk;
public class ServerChunkCache extends net.minecraft.world.level.chunk.ChunkSource { final ServerLevel w;
  ServerChunkCache(ServerLevel w){ this.w = w; }
  public LevelChunk getChunkNow(int x, int z){ w.nowCalls++; return w.isFull(x, z) ? new LevelChunk(w, x, z) : null; }
  public void move(ServerPlayer p){} }""",
    "net/minecraft/server/network/ServerGamePacketListenerImpl.java":
        "package net.minecraft.server.network; public class ServerGamePacketListenerImpl { public void resetPosition(){} }",
    "net/minecraft/server/level/ServerPlayer.java": r"""
package net.minecraft.server.level;
import net.minecraft.world.phys.Vec3;
public class ServerPlayer { final ServerLevel lvl; public double x, y, z; public float fallDistance = 3;
  public net.minecraft.server.network.ServerGamePacketListenerImpl connection = new net.minecraft.server.network.ServerGamePacketListenerImpl();
  public ServerPlayer(ServerLevel l, double x, double y, double z){ lvl = l; this.x = x; this.y = y; this.z = z; }
  public ServerLevel serverLevel(){ return lvl; } public void setCamera(Object o){} public void setDeltaMovement(Vec3 v){}
  /** Forge's Entity.setPosRaw: level.getChunk(x >> 4, z >> 4), a synchronous load. */
  public void setPos(double nx, double ny, double nz){ lvl.touch((int) Math.floor(nx) >> 4, (int) Math.floor(nz) >> 4); x = nx; y = ny; z = nz; }
  public void teleportTo(double nx, double ny, double nz){ setPos(nx, ny, nz); } }""",
    "net/minecraft/server/MinecraftServer.java":
        "package net.minecraft.server; public class MinecraftServer { public boolean main = true; public boolean isSameThread(){ return main; } }",
    "net/minecraft/server/level/ServerLevel.java": r"""
package net.minecraft.server.level;
import net.minecraft.core.BlockPos; import net.minecraft.core.Direction;
import net.minecraft.world.level.block.Blocks; import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState; import net.minecraft.world.level.chunk.LevelChunk;
import java.util.*;
/** Stub world: FULL chunks, ticketed-but-loading chunks, absent ones; counts every synchronous load. */
public class ServerLevel extends net.minecraft.world.level.Level {
  final Set<Long> full = new HashSet<>(), loading = new HashSet<>();
  final Map<BlockPos, BlockState> blocks = new HashMap<>(); final Map<Long, Integer> heights = new HashMap<>();
  final Map<BlockPos, Integer> signals = new HashMap<>(); final Map<Long, Map<BlockPos, BlockEntity>> bes = new HashMap<>();
  public int loads, nowCalls; final ServerChunkCache cache = new ServerChunkCache(this);
  final net.minecraft.server.MinecraftServer server = new net.minecraft.server.MinecraftServer();
  public net.minecraft.server.MinecraftServer getServer(){ return server; }
  static long key(int x, int z){ return (long) x << 32 ^ (z & 0xffffffffL); }
  public ServerLevel full(int x, int z){ full.add(key(x, z)); loading.remove(key(x, z)); return this; }
  public ServerLevel loading(int x, int z){ loading.add(key(x, z)); full.remove(key(x, z)); return this; }
  public void set(BlockPos p, BlockState s){ blocks.put(p, s); } public void height(int x, int z, int h){ heights.put(key(x, z), h); }
  public void signal(BlockPos p, int v){ signals.put(p, v); }
  public void be(BlockEntity be){ bes.computeIfAbsent(key(be.getBlockPos().getX() >> 4, be.getBlockPos().getZ() >> 4), k -> new HashMap<>()).put(be.getBlockPos(), be); }
  boolean isFull(int x, int z){ return full.contains(key(x, z)); }
  /** A main-thread getChunk(x, z, FULL, true): a chunk that is not FULL is loaded (or generated) right now. */
  public void touch(int x, int z){ if (!isFull(x, z)) { loads++; full(x, z); } }
  public BlockState raw(BlockPos p){ return blocks.getOrDefault(p, Blocks.AIR.defaultBlockState()); }
  public int rawHeight(int x, int z){ return heights.getOrDefault(key(x, z), getMinBuildHeight()); }
  public Map<BlockPos, BlockEntity> bes(int x, int z){ return bes.getOrDefault(key(x, z), new HashMap<>()); }
  @Override public ServerChunkCache getChunkSource(){ return cache; }
  @Override public boolean hasChunk(int x, int z){ return full.contains(key(x, z)) || loading.contains(key(x, z)); }
  @Override public LevelChunk getChunk(int x, int z){ touch(x, z); return new LevelChunk(this, x, z); }
  @Override public BlockState getBlockState(BlockPos p){ if (isOutsideBuildHeight(p)) return Blocks.VOID_AIR.defaultBlockState(); touch(p.getX() >> 4, p.getZ() >> 4); return raw(p); }
  @Override public int getHeight(net.minecraft.world.level.levelgen.Heightmap.Types t, int x, int z){
    if (!hasChunk(x >> 4, z >> 4)) return getMinBuildHeight(); touch(x >> 4, z >> 4); return rawHeight(x, z); }
  /** Vanilla getSignal reads the block and, for weak power, its neighbours. */
  @Override public int getSignal(BlockPos p, Direction d){ touch(p.getX() >> 4, p.getZ() >> 4);
    for (Direction n : Direction.values()) { BlockPos q = p.relative(n); touch(q.getX() >> 4, q.getZ() >> 4); }
    return signals.getOrDefault(p, 0); }
}""",
    # our own collaborators of the call sites
    "com/yourname/radaraddon/vehicle/wheel/WheelVec.java":
        "package com.yourname.radaraddon.vehicle.wheel; public final class WheelVec { public WheelVec(double x, double y, double z){} }",
    "com/yourname/radaraddon/vehicle/catapult/CatapultTuning.java":
        "package com.yourname.radaraddon.vehicle.catapult; public final class CatapultTuning { public static final double BRAKE_ZONE = 3.0; public static final int MIN_TRACK = 8, MAX_TRACK = 128; }",
    "com/yourname/radaraddon/vehicle/catapult/EmalsTrackBlock.java": r"""
package com.yourname.radaraddon.vehicle.catapult;
import net.minecraft.core.Direction; import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.DirectionProperty;
public class EmalsTrackBlock extends net.minecraft.world.level.block.Block {
  public static final DirectionProperty FACING = new DirectionProperty(); public static final EmalsTrackBlock INSTANCE = new EmalsTrackBlock();
  EmalsTrackBlock(){ super(false); }
  public static BlockState track(Direction f){ return new BlockState(INSTANCE, f, 1.0, false); }
  public static boolean sameTrack(BlockState s, Direction f){ return s.getBlock() instanceof EmalsTrackBlock && s.getValue(FACING) == f; } }""",
    "com/yourname/radaraddon/vehicle/wheel/WheelHeightProbe.java":
        "package com.yourname.radaraddon.vehicle.wheel; public interface WheelHeightProbe { double top(double x, double z, double yTop, double yBottom); }",
    "com/yourname/radaraddon/radar/ScanContext.java":
        "package com.yourname.radaraddon.radar; public final class ScanContext { public static long ownShipId(net.minecraft.world.level.Level l, net.minecraft.core.BlockPos p){ return 0L; } }",
}

PROBE = r"""
package probe;
import net.minecraft.core.*; import net.minecraft.server.level.*; import net.minecraft.world.phys.Vec3;
import net.minecraft.world.level.block.Blocks;
import com.yourname.radaraddon.vehicle.catapult.*;
public class Probe {
  static void out(String name, Object result, ServerLevel w){ System.out.println(name + "|" + result + "|" + w.loads); }
  static ServerLevel w(){ return new ServerLevel(); }
  static BlockPos p(int x, int y, int z){ return new BlockPos(x, y, z); }
  public static void main(String[] a){
    ServerLevel w;
    // ---- Norden ground under the impact point (bombsight.NordenSightBlockEntity.groundY)
    w = w().full(0, 0); w.height(5, 7, 70); out("norden_loaded", com.yourname.radaraddon.bombsight.NordenProbe.ground(w, 5.5, 7.5), w);
    w = w().loading(10, 0); w.height(165, 7, 80); out("norden_loading", com.yourname.radaraddon.bombsight.NordenProbe.ground(w, 165.2, 7.9), w);
    w = w(); out("norden_absent", com.yourname.radaraddon.bombsight.NordenProbe.ground(w, 325, 7), w);
    w = w().full(30, 0); w.height(485, 5, 90); double first = com.yourname.radaraddon.bombsight.NordenProbe.ground(w, 485.5, 5.5);
    w.loading(30, 0); out("norden_memo", first + "/" + com.yourname.radaraddon.bombsight.NordenProbe.ground(w, 485.5, 5.5), w);
    // ---- EMALS track length / start (vehicle.catapult.EmalsTrackGeom)
    w = w().full(0, 0); for (int x = 2; x < 7; x++) w.set(p(x, 64, 3), EmalsTrackBlock.track(Direction.EAST));
    EmalsTrackGeom g = EmalsTrackGeom.fromStart(w, p(2, 64, 3)); out("emals_loaded", g == null ? "null" : g.length() + "@" + g.start(), w);
    w = w().full(0, 0).loading(1, 0); for (int x = 12; x < 20; x++) w.set(p(x, 64, 3), EmalsTrackBlock.track(Direction.EAST));
    g = EmalsTrackGeom.fromStart(w, p(12, 64, 3)); out("emals_cross", g == null ? "null" : g.length() + "@" + g.start(), w);
    w = w().loading(0, 0); w.set(p(4, 64, 3), EmalsTrackBlock.track(Direction.EAST));
    g = EmalsTrackGeom.fromStart(w, p(4, 64, 3)); out("emals_start_unloaded", g == null ? "null" : g.length() + "@" + g.start(), w);
    w = w().full(0, 0).full(1, 0); for (int x = 12; x < 20; x++) w.set(p(x, 64, 3), EmalsTrackBlock.track(Direction.EAST));
    out("emals_startof_loaded", EmalsTrackGeom.startOf(w, p(17, 64, 3)), w);
    w = w().loading(0, 0).full(1, 0); for (int x = 12; x < 20; x++) w.set(p(x, 64, 3), EmalsTrackBlock.track(Direction.EAST));
    out("emals_startof_cross", EmalsTrackGeom.startOf(w, p(17, 64, 3)), w);
    // ---- wheel ground probe (vehicle.wheel.WheelLevelProbe.top)
    w = w().full(0, 0); w.set(p(3, 64, 3), Blocks.STONE.defaultBlockState());
    out("wheel_top_loaded", new com.yourname.radaraddon.vehicle.wheel.WheelLevelProbe(w).top(3.5, 3.5, 80, 0), w);
    w = w().loading(2, 2); w.set(p(35, 64, 35), Blocks.STONE.defaultBlockState());
    out("wheel_top_loading", new com.yourname.radaraddon.vehicle.wheel.WheelLevelProbe(w).top(35.5, 35.5, 80, 0), w);
    // off the server thread getChunkNow is always null: the old read is kept there (vanilla hands it to the server thread)
    w = w().loading(2, 2); w.getServer().main = false; w.set(p(35, 64, 35), Blocks.STONE.defaultBlockState());
    out("wheel_top_offthread", new com.yourname.radaraddon.vehicle.wheel.WheelLevelProbe(w).top(35.5, 35.5, 80, 0), w);
    // ---- wheel redstone input (vehicle.wheel.WheelBlockEntityBase.signal)
    w = w().full(0, 0); w.signal(p(6, 64, 5), 7);
    out("signal_loaded", new com.yourname.radaraddon.vehicle.wheel.SignalProbe(w, p(5, 64, 5)).signal(Direction.EAST), w);
    w = w().full(0, 0).loading(1, 0); w.signal(p(16, 64, 5), 7);
    out("signal_neighbour_chunk", new com.yourname.radaraddon.vehicle.wheel.SignalProbe(w, p(15, 64, 5)).signal(Direction.EAST), w);
    w = w().full(0, 0).loading(1, 0); w.signal(p(15, 64, 5), 9);
    out("signal_weak_power_chunk", new com.yourname.radaraddon.vehicle.wheel.SignalProbe(w, p(14, 64, 5)).signal(Direction.EAST), w);
    // ---- tracking radar fallback scan (block.entity.TrackingRadarBlockEntity.scanNearbyLockedTracking)
    w = w().full(0, 0).full(1, 0); w.be(com.yourname.radaraddon.block.entity.TrackingRadarBlockEntity.locked(p(20, 64, 4)));
    out("radar_loaded", com.yourname.radaraddon.block.entity.TrackingRadarBlockEntity.scan(w, 0L, p(8, 64, 4)), w);
    w = w().full(0, 0).loading(1, 0); w.be(com.yourname.radaraddon.block.entity.TrackingRadarBlockEntity.locked(p(20, 64, 4)));
    out("radar_loading", com.yourname.radaraddon.block.entity.TrackingRadarBlockEntity.scan(w, 0L, p(8, 64, 4)), w);
    // ---- observer anchor (observer.ObserverServer.anchor)
    w = w().full(0, 0).full(6, 6); ServerPlayer pl = new ServerPlayer(w, 0, 64, 0);
    com.yourname.radaraddon.observer.AnchorProbe.run(pl, new Vec3(100, 80, 100), true); out("anchor_loaded", pl.x + "," + pl.y + "," + pl.z, w);
    w = w().full(0, 0).loading(6, 6); pl = new ServerPlayer(w, 0, 64, 0);
    com.yourname.radaraddon.observer.AnchorProbe.run(pl, new Vec3(100, 80, 100), true);
    com.yourname.radaraddon.observer.AnchorProbe.run(pl, new Vec3(101, 80, 100), false); out("anchor_loading", pl.x + "," + pl.y + "," + pl.z, w);
  }
}
"""


def harness(norden_src, signal_src, scan_src, anchor_src, uses_memo):
    norden = f"""
package com.yourname.radaraddon.bombsight;
import net.minecraft.server.level.ServerLevel; import net.minecraft.util.Mth; import net.minecraft.world.level.levelgen.Heightmap;
public class NordenProbe {{
{norden_src}
  public static double ground(ServerLevel sl, double x, double z){{ return groundY(sl, x, z); }}
}}"""
    signal = f"""
package com.yourname.radaraddon.vehicle.wheel;
import net.minecraft.core.BlockPos; import net.minecraft.core.Direction; import net.minecraft.world.level.Level;
public class SignalProbe {{ final Level level; final BlockPos worldPosition;
  public SignalProbe(Level l, BlockPos p){{ level = l; worldPosition = p; }}
{signal_src.replace("protected int signal", "public int signal")}
}}"""
    scan = f"""
package com.yourname.radaraddon.block.entity;
import net.minecraft.core.BlockPos; import net.minecraft.world.level.Level; import net.minecraft.world.level.block.entity.BlockEntity;
import com.yourname.radaraddon.radar.ScanContext;
public class TrackingRadarBlockEntity extends BlockEntity {{ public boolean powered; public long lockedShipId;
  TrackingRadarBlockEntity(BlockPos p){{ super(p); }}
  public static TrackingRadarBlockEntity locked(BlockPos p){{ TrackingRadarBlockEntity t = new TrackingRadarBlockEntity(p); t.powered = true; t.lockedShipId = 42; return t; }}
{scan_src}
  public static boolean scan(Level l, long ship, BlockPos near){{ return scanNearbyLockedTracking(l, ship, near); }}
}}"""
    anchor = f"""
package com.yourname.radaraddon.observer;
import net.minecraft.server.level.ServerPlayer; import net.minecraft.world.phys.Vec3;
public class AnchorProbe {{
{anchor_src}
  public static void run(ServerPlayer p, Vec3 at, boolean jump){{ anchor(p, at, jump); }}
}}"""
    out = {"com/yourname/radaraddon/bombsight/NordenProbe.java": norden,
           "com/yourname/radaraddon/vehicle/wheel/SignalProbe.java": signal,
           "com/yourname/radaraddon/block/entity/TrackingRadarBlockEntity.java": scan,
           "com/yourname/radaraddon/observer/AnchorProbe.java": anchor}
    return out


def variant(read):
    """Sources of the call sites for one code version; read(rel) -> text or None."""
    norden = read("bombsight/NordenSightBlockEntity.java")
    wheel = read("vehicle/wheel/WheelBlockEntityBase.java")
    radar = read("block/entity/TrackingRadarBlockEntity.java")
    obs = read("observer/ObserverServer.java")
    emals = read("vehicle/catapult/EmalsTrackGeom.java")
    probe = read("vehicle/wheel/WheelLevelProbe.java")
    if None in (norden, wheel, radar, obs, emals, probe):
        return None
    src = dict(STUBS)
    src.update(harness(cut(norden, "static double groundY(ServerLevel sl"), cut(wheel, "protected int signal(Direction side)"),
                       cut(radar, "static boolean scanNearbyLockedTracking("), cut(obs, "static void anchor(ServerPlayer player"),
                       "NordenGroundMemo" in norden))
    src["com/yourname/radaraddon/vehicle/catapult/EmalsTrackGeom.java"] = emals
    src["com/yourname/radaraddon/vehicle/wheel/WheelLevelProbe.java"] = probe
    for rel in ("world/LoadedBlocks.java", "bombsight/NordenGroundMemo.java"):
        text = read(rel)
        if text is not None:
            src["com/yourname/radaraddon/" + rel] = text
    src["probe/Probe.java"] = PROBE
    return src


def parse(out):
    res = {}
    for line in out.strip().splitlines():
        name, value, loads = line.split("|")
        res[name] = (value, int(loads))
    return res


UNLOADED = {  # scenario -> what the new code must answer without loading anything (card section 3 degradation)
    "norden_loading": "NaN",              # unknown ground: the ballistics use sea level and mark the solution estimated
    "norden_absent": "NaN",
    "norden_memo": "90.0/90.0",           # the last height read in that column
    "emals_cross": "4@(12,64,3)",         # the track ends where its chunk is not loaded
    "emals_start_unloaded": "null",
    "emals_startof_cross": "(16,64,3)",
    "wheel_top_loading": "NaN",           # no ground
    "signal_neighbour_chunk": "0",        # redstone in a chunk that is not there is off
    "signal_weak_power_chunk": "0",
    "radar_loading": "false",             # only loaded chunks are scanned
    "anchor_loading": "0.0,64.0,0.0",     # skipped this tick (and the next while it is still loading)
}
LOADED = ["norden_loaded", "emals_loaded", "emals_startof_loaded", "wheel_top_loaded", "signal_loaded", "radar_loaded", "anchor_loaded"]
LOADED_WANT = {"norden_loaded": "70.0", "emals_loaded": "5@(2,64,3)", "emals_startof_loaded": "(12,64,3)", "wheel_top_loaded": "65.0",
               "signal_loaded": "7", "radar_loaded": "true", "anchor_loaded": "100.0,80.0,100.0"}


def call_sites(javac, java):
    new_src = variant(lambda rel: source(rel) if (SRC / rel).exists() else None)
    out, err = run_java(javac, java, new_src, "probe.Probe")
    check(out is not None, f"new call-site probe compiles and runs: {(err or '')[-1500:]}")
    if not out:
        return
    new = parse(out)
    for name, want in UNLOADED.items():
        v, loads = new.get(name, ("missing", -1))
        check(loads == 0, f"new {name}: no synchronous chunk load (got {loads})")
        check(v == want, f"new {name}: degrades to {want} (got {v})")
    for name in LOADED:
        v, loads = new.get(name, ("missing", -1))
        check(loads == 0 and v == LOADED_WANT[name], f"new {name}: {LOADED_WANT[name]} without loads (got {v}, {loads} loads)")
    check(new.get("wheel_top_offthread") == ("65.0", 1), f"off the server thread the old read is kept: {new.get('wheel_top_offthread')}")

    old_src = variant(baseline)
    if old_src is None:
        global SKIP
        SKIP += 1
        print(f"SKIP baseline {BASELINE} not in this clone: the old-code comparison did not run")
        return
    out2, err2 = run_java(javac, java, old_src, "probe.Probe")
    check(out2 is not None, f"baseline call-site probe compiles and runs: {(err2 or '')[-1500:]}")
    if not out2:
        return
    old = parse(out2)
    # the regression test on the old code: the same unloaded scenarios load chunks there (the test above fails on it)
    failing = [n for n, want in UNLOADED.items() if old[n][1] > 0 or old[n][0] != want]
    loading = [n for n in UNLOADED if old[n][1] > 0]
    print("  baseline loads per unloaded scenario:", {n: old[n][1] for n in UNLOADED})
    for site, names in (("Norden groundY", ["norden_loading", "norden_memo"]), ("EMALS fromStart/startOf", ["emals_cross", "emals_start_unloaded", "emals_startof_cross"]),
                        ("WheelLevelProbe.top", ["wheel_top_loading"]), ("WheelBlockEntityBase.signal", ["signal_neighbour_chunk", "signal_weak_power_chunk"]),
                        ("TrackingRadar scan", ["radar_loading"]), ("ObserverServer.anchor", ["anchor_loading"])):
        check(all(n in loading for n in names), f"baseline {site} loads chunks in its unloaded scenarios (regression shown on old code)")
    check(len(failing) >= 10, f"the unloaded-target test fails on the baseline ({len(failing)}/{len(UNLOADED)} scenarios)")
    for name in LOADED:
        check(old[name] == new[name], f"loaded {name}: new equals baseline ({new[name][0]} vs {old[name][0]})")


# ------------------------------------------------------------------------------------------------ census sources
CENSUS_STUBS = {
    # the vanilla frames between a reader and the census hook (all skipped by name)
    "net/minecraft/world/level/Level.java": r"""
package net.minecraft.world.level;
public class Level { public static void getBlockState(long now, boolean ready){ net.minecraft.server.level.ServerChunkCache.getChunk(now, ready); } }""",
    "net/minecraft/server/level/ServerChunkCache.java": r"""
package net.minecraft.server.level;
public class ServerChunkCache { public static void getChunk(long now, boolean ready){ DistanceManager.addTicket(now, ready); } }""",
    "net/minecraft/server/level/DistanceManager.java": r"""
package net.minecraft.server.level;
/** The census mixin's addTicket head, merged into DistanceManager. */
public class DistanceManager { public static void addTicket(long now, boolean ready){ com.yourname.radaraddon.world.ChunkTicketCensusHook.unknown(now, ready); } }""",
    "net/minecraft/world/entity/Entity.java": r"""
package net.minecraft.world.entity;
public class Entity { public static void setPosRaw(long now){ net.minecraft.world.level.Level.getBlockState(now, false); } }""",
    "com/yourname/radaraddon/world/ChunkTicketCensusHook.java": r"""
package com.yourname.radaraddon.world;
/** Stands for ChunkTicketCensus.noteUnknown (same skip prefix): budget, caller, readiness. */
public class ChunkTicketCensusHook { public static void unknown(long now, boolean ready){
  if (!ChunkTicketSources.admitUnknown(now)) return; ChunkTicketSources.noteUnknown(ChunkTicketSources.callerNow(), ready); }
  public static void forced(long now){ if (ChunkTicketSources.admitForced(now)) ChunkTicketSources.noteForcedCall(ChunkTicketSources.callerNow()); }
  /** Stands for ChunkTicketCensus.noteForcedTicket: a "forced"-named ticket add with its type's census label. */
  public static void forcedTicket(long now, String label){
    if (ChunkTicketSources.admitForcedTicket(now)) ChunkTicketSources.noteForcedTicket(ChunkTicketSources.callerNow(), label); } }""",
    "net/minecraft/server/level/DistanceManagerForced.java": r"""
package net.minecraft.server.level;
public class DistanceManagerForced { public static void addRegionTicket(long now, String label){ com.yourname.radaraddon.world.ChunkTicketCensusHook.forcedTicket(now, label); } }""",
    "org/gamma/Keeper.java": "package org.gamma; public class Keeper { public static void keep(long now){ net.minecraft.server.level.DistanceManagerForced.addRegionTicket(now, \"forced\"); } }",
    "org/gamma/OwnForced.java": "package org.gamma; public class OwnForced { public static void keep(long now){ net.minecraft.server.level.DistanceManagerForced.addRegionTicket(now, \"forced#1f\"); } }",
    "com/alpha/Reader.java": "package com.alpha; public class Reader { public static void read(long now, boolean ready){ net.minecraft.world.level.Level.getBlockState(now, ready); } }",
    "org/beta/Loader.java": "package org.beta; public class Loader { public static void load(long now){ net.minecraft.world.level.Level.getBlockState(now, true); } }",
    "org/beta/Forcer.java": "package org.beta; public class Forcer { public static void force(long now){ com.yourname.radaraddon.world.ChunkTicketCensusHook.forced(now); } }",
    "com/yourname/radaraddon/world/SourcesProbe.java": r"""
package com.yourname.radaraddon.world;
import java.util.*;
public class SourcesProbe {
  static long pack(int x, int z){ return (x & 0xffffffffL) | ((long) z << 32); }
  public static void main(String[] a){
    long s0 = 5_000_000_000L, s1 = 6_000_000_000L;
    // second 0: alpha and beta alternate, 12 each (alpha's first 4 reads hit chunks that are not FULL); budget 20 -> 4 over
    for (int i = 0; i < 12; i++) { com.alpha.Reader.read(s0 + i, i >= 4); org.beta.Loader.load(s0 + i); }
    for (int i = 0; i < 5; i++) org.beta.Loader.load(s1 + i);           // second 1: 5 more from beta, all sampled
    net.minecraft.world.entity.Entity.setPosRaw(s1 + 9);              // a vanilla-only stack ending in this probe class
    for (int i = 0; i < 3; i++) org.beta.Forcer.force(s1 + i);
    long s2 = 7_000_000_000L;                                          // forced tickets: 15 + 5 sampled, 5 more over budget
    for (int i = 0; i < 15; i++) org.gamma.Keeper.keep(s2 + i);
    for (int i = 0; i < 5; i++) org.gamma.OwnForced.keep(s2 + 20 + i);
    for (int i = 0; i < 5; i++) org.gamma.Keeper.keep(s2 + 40 + i);
    Map<String, long[]> u = new HashMap<>(), f = new HashMap<>(), ft = new HashMap<>();
    long[][] t = ChunkTicketSources.drain(u, f, ft);
    List<String> lines = new ArrayList<>();
    ChunkTicketSources.describeUnknown(lines, t[0], u, 77);
    lines.add(ChunkTicketSources.describeForcedCalls(t[1], f));
    lines.add(ChunkTicketSources.describeForcedTickets(t[2], ft));
    long[] forced = { pack(1, 1), pack(-1, 5), pack(2, 3), pack(40, -3), pack(-32, 0), pack(31, 31) };
    lines.add(ChunkTicketSources.describeForced("minecraft:overworld", forced));
    long[] many = new long[12]; for (int i = 0; i < 12; i++) many[i] = pack(i * 32, 0);
    lines.add(ChunkTicketSources.describeForced("minecraft:the_nether", many));
    lines.add(ChunkTicketSources.describeForced("minecraft:the_end", new long[0]));
    lines.add("VANILLA " + ChunkTicketSources.callerOf(List.of("com.yourname.radaraddon.world.ChunkTicketSources", "net.minecraft.server.level.DistanceManager",
        "net.minecraft.server.level.ServerChunkCache", "net.minecraft.world.level.Level", "net.minecraft.world.entity.Entity", "net.minecraft.server.MinecraftServer")));
    lines.add("MIXED " + ChunkTicketSources.callerOf(List.of("net.minecraft.server.level.DistanceManager", "org.spongepowered.asm.Foo",
        "java.lang.Thread", "org.valkyrienskies.mod.common.world.WorldEntityHandler", "com.alpha.Reader")));
    long[][] after = ChunkTicketSources.drain(new HashMap<>(), new HashMap<>(), new HashMap<>());
    lines.add("RESET " + after[0][0] + " " + after[0][1] + " " + after[1][0] + " " + after[2][0]);
    for (String l : lines) System.out.println(l);
  }
}""",
}


def census_sources(javac, java):
    src = dict(CENSUS_STUBS)
    src["com/yourname/radaraddon/world/ChunkTicketSources.java"] = source("world/ChunkTicketSources.java")
    out, err = run_java(javac, java, src, "com.yourname.radaraddon.world.SourcesProbe")
    check(out is not None and "unknown ticket sources" in out, f"census sources probe ran: {(err or '')[-1500:]}")
    if not out:
        return
    lines = out.strip().splitlines()
    print("  " + "\n  ".join(lines[:4]))
    top = lines[0]
    check("30 adds in 77 s, 26 sampled (max 20/s), 4 over budget" in top, f"budget: 30 adds, 26 sampled, 4 dropped: {top[:120]}")
    m = re.search(r"top by samples: (.*)$", top)
    ranks = m.group(1).split("; ") if m else []
    check(ranks[:2] == ["1. org.beta.Loader 15 (not FULL 0)", "2. com.alpha.Reader 10 (not FULL 4)"],
          f"ranked by class name count, vanilla / census frames skipped: {ranks}")
    check(len(ranks) == 3 and ranks[2] == "3. com.yourname.radaraddon.world.SourcesProbe 1 (not FULL 1)",
          f"a vanilla-only path (Entity.setPosRaw) is charged to the first non-vanilla caller: {ranks[2:]}")
    load = lines[1]
    check(load.endswith("top: 1. com.alpha.Reader 4; 2. com.yourname.radaraddon.world.SourcesProbe 1") and ": 5 of 26 samples" in load,
          f"sync-load ranking counts only chunks that were not FULL: {load}")
    check(lines[2] == "forced chunk calls (add): 3, 3 sampled, 0 over budget | top: 1. org.beta.Forcer 3", f"forced callers: {lines[2]}")
    check(lines[3] == "forced ticket adds: 25, 20 sampled (max 20/s), 5 over budget | top: 1. org.gamma.Keeper 15; 2. org.gamma.OwnForced [forced#1f] 5",
          f"forced ticket callers ranked, a same-named mod type kept apart, budget applied: {lines[3]}")
    lines = lines[:3] + lines[4:]
    check(lines[3] == "minecraft:overworld: forced chunks 6 in 3 regions of 32x32 chunks | top: r(0,0) 3 e.g. chunk(1,1) block(16,16);"
          " r(-1,0) 2 e.g. chunk(-1,5) block(-16,80); r(1,-1) 1 e.g. chunk(40,-3) block(640,-48)", f"forced regions: {lines[3]}")
    check(lines[4].count(" e.g. ") == 10 and "forced chunks 12 in 12 regions" in lines[4], f"top 10 regions only: {lines[4][:100]}")
    check(lines[5].endswith("| top: none"), f"no forced chunks: {lines[5]}")
    check(lines[6] == "VANILLA minecraft:Entity", f"vanilla-only stack named after the first vanilla class past chunk plumbing: {lines[6]}")
    check(lines[7] == "MIXED org.valkyrienskies.mod.common.world.WorldEntityHandler", f"first non-vanilla frame (VS): {lines[7]}")
    check(lines[8] == "RESET 0 0 0 0", f"counters reset on each report: {lines[8]}")
    label_part(javac, java)


LABEL_PROBE = r"""
package com.yourname.radaraddon.world;
import net.minecraft.server.level.TicketType; import java.util.*;
public class LabelProbe {
  static final Object LOCK = new Object();
  static final IdentityHashMap<Object, String> LABELS = new IdentityHashMap<>();
  static final Map<String, Object> NAME_OWNERS = new HashMap<>();
%s
  public static void main(String[] a){
    TicketType<Object> own = new TicketType<>("forced"), keep1 = new TicketType<>("mymod_keep"), keep2 = new TicketType<>("mymod_keep");
    String o = label(own);   // a mod's "forced" seen before vanilla's: still apart (vanilla owns its names)
    System.out.println(label(TicketType.FORCED) + " " + (o.equals(label(own)) ? "stable" : "unstable") + " " + o.startsWith("forced#") + " "
        + label(keep1) + " " + label(keep2).startsWith("mymod_keep#") + " " + label(TicketType.UNKNOWN) + " " + label(TicketType.PLAYER));
  }
}"""
TICKET_TYPE = r"""
package net.minecraft.server.level;
public class TicketType<T> { final String name; public TicketType(String n){ name = n; } @Override public String toString(){ return name; }
  public static final TicketType<Object> START = new TicketType<>("start"), DRAGON = new TicketType<>("dragon"), PLAYER = new TicketType<>("player"),
    FORCED = new TicketType<>("forced"), LIGHT = new TicketType<>("light"), PORTAL = new TicketType<>("portal"),
    POST_TELEPORT = new TicketType<>("post_teleport"), UNKNOWN = new TicketType<>("unknown"); }"""


def label_part(javac, java):
    census = source("world/ChunkTicketCensus.java")
    if "static String label(Object type)" not in census:
        check(False, "ChunkTicketCensus.label missing")
        return
    src = {"net/minecraft/server/level/TicketType.java": TICKET_TYPE,
           "com/yourname/radaraddon/world/LabelProbe.java": LABEL_PROBE % cut(census, "static String label(Object type)")}
    out, err = run_java(javac, java, src, "com.yourname.radaraddon.world.LabelProbe")
    check(out is not None and out.strip() == "forced stable true mymod_keep true unknown player",
          f"ticket types with the same name are labelled apart, vanilla keeps its names: {out or (err or '')[-800:]}")


# ------------------------------------------------------------------------------------------------ source contracts
def contracts():
    census = source("world/ChunkTicketCensus.java")
    sources = source("world/ChunkTicketSources.java")
    dmc = source("mixin/perf/MixinDistanceManagerCensus.java")
    fmc = source("mixin/perf/MixinServerLevelForcedCensus.java")
    mixins = (SRC_ROOT / "src/main/resources/mixins.radaraddon.json").read_text(encoding="utf-8")
    check('"perf.MixinServerLevelForcedCensus"' in mixins, "forced census mixin listed")
    check('"m_8602_(IIZ)Z"' in fmc and '"setChunkForced(IIZ)Z"' in fmc, "ServerLevel.setChunkForced SRG m_8602_ (1.20.1)")
    check("require = 0" in fmc and "remap = false" in fmc and ".cancel()" not in fmc and "setReturnValue" not in fmc, "forced mixin optional, observes only")
    check("if (add && ChunkTicketCensus.enabled())" in fmc, "forced mixin does nothing with the census off or on remove")
    check("if (!ChunkTicketCensus.enabled()) return;" in dmc and "TicketType.UNKNOWN) ChunkTicketCensus.noteUnknown(this, pos)" in dmc,
          "UNKNOWN sampling only with the census on")
    nu = cut(census, "public static void noteUnknown(Object distanceManager, long pos)") if "noteUnknown(Object" in census else "\n"
    nf = cut(census, "public static void noteForcedCall()") if "noteForcedCall()" in census else "\n"
    check(nu.split("\n")[1].strip().startswith("if (!ENABLED || !ChunkTicketSources.admitUnknown("), "noteUnknown: off switch and budget before any stack walk")
    check(nf.split("\n")[1].strip().startswith("if (!ENABLED || !ChunkTicketSources.admitForced("), "noteForcedCall: off switch and budget first")
    check('n[0].startsWith("forced#")) s.forced.add(pos)' in census, "forced tickets (vanilla and same-named types) copied in the server-thread snapshot")
    check("else if (ChunkTicketCensus.forcedNamed(ticket.getType())) ChunkTicketCensus.noteForcedTicket(" in dmc, "forced-named ticket adds sampled in the add head")
    ft = cut(census, "public static void noteForcedTicket(Object type)") if "noteForcedTicket(Object" in census else "\n"
    check(ft.split("\n")[1].strip().startswith("if (!ENABLED || !ChunkTicketSources.admitForcedTicket("), "noteForcedTicket: off switch and budget first")
    check('n = type == TicketType.PLAYER ? "player" : label(type)' in census, "census groups use the labels (same-named types apart)")
    check("ChunkTicketSources.describeUnknown(sources" in census and "logged.addAll(sources)" in census and "lines.addAll(sources)" in census,
          "source lines in the 5-minute log and in /radar_chunks")
    check("import net." not in sources and "import com.yourname" not in sources, "ChunkTicketSources is plain Java")
    body = (sources.split("public final class ChunkTicketSources", 1) + [""])[1]
    check(not re.search(r"\b(class|interface|enum|record) \w+\s*[({<]|new \w+(<[^>]*>)?\(\)\s*\{", body), "no inner / anonymous classes or records")
    for bad in (".addTicket(", ".removeTicket(", ".getChunk(", "getChunkNow", "setChunkForced"):
        check(bad not in census and bad not in sources, f"census never calls {bad}")

    lb = source("world/LoadedBlocks.java")
    check("getChunkNow" in lb and ".getBlockState(pos)" in lb and "getChunkSource().getChunk(" not in lb, "LoadedBlocks reads through getChunkNow")
    # the six spark call sites
    norden = source("bombsight/NordenSightBlockEntity.java")
    check("sl.getHeight(" not in norden and "sl.isLoaded(" not in norden, "Norden: no Level.getHeight / isLoaded")
    emals = source("vehicle/catapult/EmalsTrackGeom.java")
    check("level.getBlockState(" not in emals, "EMALS geometry: no Level.getBlockState")
    probe = source("vehicle/wheel/WheelLevelProbe.java")
    check("level.getBlockState(" not in probe and "hasChunk(" not in probe, "wheel probe: chunk reads only")
    check("LoadedBlocks.signal(level" in source("vehicle/wheel/WheelBlockEntityBase.java"), "wheel redstone via LoadedBlocks.signal")
    obs = cut(source("observer/ObserverServer.java"), "static void anchor(ServerPlayer player")
    check("getChunkNow(" in obs and obs.index("getChunkNow(") < obs.index("setPos("), "observer anchor checks the chunk (getChunkNow) before moving")
    # the 12 BE scans that used hasChunk + getChunk(x, z)
    scans = ["ops/ServerOpsControl.java", "firecontrol/FireControlTarget.java", "network/PeriscopeMarkPacket.java", "economy/EconomyOps.java",
             "magazine/MagazineAutoFeed.java", "shipyard/TaovHarborPriceLookup.java", "compat/cc/CcTurretOps.java", "cannon/ScopeTaovBridgeInner.java",
             "cannon/TurretRadarBind.java", "cannon/BatteryTelescopeBridgeInner.java", "island/IslandStructureRestore.java",
             "airborne/AirborneEsmPlots.java", "block/entity/TrackingRadarBlockEntity.java"]
    for rel in scans:
        t = source(rel)
        check("LoadedBlocks.chunk(" in t and not re.search(r"hasChunk\([^;]*\)\) continue;\s*(try \{\s*)?(LevelChunk \w+ = |for \(BlockEntity \w+ : )\w+\.getChunk\(", t),
              f"{rel}: BE scan through getChunkNow")
    # the touched call sites keep no ticket-level guard (hasChunk / hasChunkAt / isLoaded); the rest of the code is PERF-4 section 6
    left = []
    for rel in scans + ["bombsight/NordenSightBlockEntity.java", "vehicle/catapult/EmalsTrackGeom.java", "vehicle/wheel/WheelLevelProbe.java",
                        "vehicle/wheel/WheelBlockEntityBase.java"]:
        for i, line in enumerate(source(rel).splitlines(), 1):
            if re.search(r"\.(hasChunk|hasChunkAt)\(|[\w)]\.isLoaded\([^)]", line) and "ModList" not in line:
                left.append(f"{rel}:{i}")
    check(not left, f"no hasChunk / hasChunkAt / isLoaded guard left in the touched call sites: {left[:8]}")


def main():
    global SKIP
    javac, java = shutil.which("javac"), shutil.which("java")
    if not javac or not java:
        SKIP += 1
        print("SKIP runtime: no JDK")
    else:
        call_sites(javac, java)
        if (SRC / "world/ChunkTicketSources.java").exists():
            census_sources(javac, java)
        else:
            check(False, "ChunkTicketSources missing (census sources)")
    contracts()
    print(f"PASS {PASS} FAIL {FAIL} SKIP {SKIP}")
    raise SystemExit(1 if FAIL else 0)


if __name__ == "__main__":
    main()
