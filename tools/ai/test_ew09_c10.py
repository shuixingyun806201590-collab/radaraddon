#!/usr/bin/env python3
"""EW-09 C10 rework: compile real DsAgmLock / SensorAiLease / SensorIdlePower / SensorTickGate."""
import os
import subprocess
import sys
import tempfile
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
SRC = ROOT / "src/main/java/com/yourname/radaraddon"
JAVA_BIN = Path(os.environ.get("JAVA_HOME", r"C:\Program Files\BellSoft\LibericaJDK-17")) / "bin"


def tool(name: str) -> str:
    for exe in (JAVA_BIN / (name + ".exe"), JAVA_BIN / name):
        if exe.exists():
            return str(exe)
    return name


JAVAC = tool("javac")
JAVA = tool("java")

STUBS = {
    "net/minecraft/core/BlockPos.java": """
package net.minecraft.core;
public class BlockPos {
  public final int x,y,z;
  public BlockPos(int x,int y,int z){this.x=x;this.y=y;this.z=z;}
  public int getX(){return x;} public int getY(){return y;} public int getZ(){return z;}
  public long asLong(){return ((long)x & 0x3FFFFFFL)<<38 | ((long)z & 0x3FFFFFFL)<<12 | ((long)y & 0xFFFL);}
  public static BlockPos of(long p){
    int x=(int)(p>>38); int y=(int)(p<<52>>52); int z=(int)(p<<26>>38);
    return new BlockPos(x,y,z);
  }
  public boolean equals(Object o){if(!(o instanceof BlockPos b))return false; return x==b.x&&y==b.y&&z==b.z;}
  public int hashCode(){return x*31+y*17+z;}
}
""",
    "com/yourname/radaraddon/ai/AiRwrSense.java": """
package com.yourname.radaraddon.ai;
public final class AiRwrSense { public static void releaseShip(long id){} }
""",
    "com/yourname/radaraddon/ai/AiRadarEvade.java": """
package com.yourname.radaraddon.ai;
public final class AiRadarEvade { public static void releaseShip(long id){} }
""",
    "net/minecraft/resources/ResourceKey.java": """
package net.minecraft.resources;
import net.minecraft.world.level.Level;
public final class ResourceKey<T> {
  public static final ResourceKey<Level> OVERWORLD = new ResourceKey<Level>();
}
""",
    "net/minecraft/world/phys/Vec3.java": """
package net.minecraft.world.phys;
import net.minecraft.core.BlockPos;
public class Vec3 {
  public final double x,y,z;
  public Vec3(double x,double y,double z){this.x=x;this.y=y;this.z=z;}
  public static Vec3 atCenterOf(BlockPos p){return new Vec3(p.getX()+0.5,p.getY()+0.5,p.getZ()+0.5);}
  public double distanceToSqr(Vec3 o){double dx=x-o.x,dy=y-o.y,dz=z-o.z;return dx*dx+dy*dy+dz*dz;}
  public double distanceTo(Vec3 o){return Math.sqrt(distanceToSqr(o));}
  public double lengthSqr(){return x*x+y*y+z*z;}
  public Vec3 scale(double k){return new Vec3(x*k,y*k,z*k);}
  public Vec3 add(Vec3 o){return new Vec3(x+o.x,y+o.y,z+o.z);}
}
""",
    "net/minecraft/world/phys/AABB.java": "package net.minecraft.world.phys; public class AABB { public double getXsize(){return 8;} public double getYsize(){return 8;} public double getZsize(){return 8;} }",
    "com/yourname/radaraddon/vs2/ShipScanResult.java": """
package com.yourname.radaraddon.vs2;
import net.minecraft.world.phys.Vec3;
public class ShipScanResult {
  public ShipScanResult(long id, Vec3 pos, Vec3 vel, double dx, double dy, double dz, double dist){}
}
""",
    "net/minecraft/world/level/block/state/BlockState.java": "package net.minecraft.world.level.block.state; public class BlockState {}",
    "net/minecraft/world/level/block/entity/BlockEntity.java": "package net.minecraft.world.level.block.entity; public class BlockEntity {}",
    "net/minecraft/world/inventory/AbstractContainerMenu.java": "package net.minecraft.world.inventory; public class AbstractContainerMenu {}",
    "net/minecraft/server/level/ServerChunkCache.java": "package net.minecraft.server.level; public class ServerChunkCache { public Object getChunkNow(int x,int z){return null;} }",
    "org/jetbrains/annotations/Nullable.java": "package org.jetbrains.annotations; public @interface Nullable {}",
    "net/minecraft/world/level/Level.java": """
package net.minecraft.world.level;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceKey;
public class Level {
  public boolean chunks=true;
  public Object getChunkSource(){return this;}
  public boolean hasChunk(int x,int z){return chunks;}
  public net.minecraft.world.level.block.state.BlockState getBlockState(BlockPos p){return null;}
  public ResourceKey<Level> dimension(){return ResourceKey.OVERWORLD;}
}
""",
    "net/minecraft/server/level/ServerPlayer.java": """
package net.minecraft.server.level;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.level.Level;
public class ServerPlayer {
  public Level world;
  public AbstractContainerMenu containerMenu;
  public Level level(){return world;}
  public double distanceToSqr(double x,double y,double z){return 1e9;}
}
""",
    "net/minecraft/server/players/PlayerList.java": """
package net.minecraft.server.players;
import net.minecraft.server.level.ServerPlayer;
import java.util.List; import java.util.UUID;
public class PlayerList {
  public ServerPlayer getPlayer(UUID id){return null;}
  public List<ServerPlayer> getPlayers(){return List.of();}
}
""",
    "net/minecraft/server/MinecraftServer.java": """
package net.minecraft.server;
import net.minecraft.server.players.PlayerList;
public class MinecraftServer {
  public PlayerList getPlayerList(){return new PlayerList();}
}
""",
    "net/minecraft/server/level/ServerLevel.java": """
package net.minecraft.server.level;
import net.minecraft.core.BlockPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
public class ServerLevel extends Level {
  public long tick;
  public BlockEntity be;
  public final Map<Long, BlockEntity> entities = new HashMap<>();
  public long getGameTime(){return tick;}
  public BlockEntity getBlockEntity(BlockPos p){
    BlockEntity hit = entities.get(p.asLong());
    return hit != null ? hit : be;
  }
  public List<ServerPlayer> players(){return List.of();}
  public MinecraftServer getServer(){return null;}
}
""",
    "com/yourname/radaraddon/block/entity/SearchRadarBlockEntity.java": """
package com.yourname.radaraddon.block.entity;
import net.minecraft.world.level.block.entity.BlockEntity;
public class SearchRadarBlockEntity extends BlockEntity {
  public boolean powered=true;
  public boolean isPowered(){return powered;}
  public void setPowered(boolean p){powered=p;}
  public boolean isWarmingUp(){return false;}
}
""",
    "com/yourname/radaraddon/block/entity/TrackingRadarBlockEntity.java": """
package com.yourname.radaraddon.block.entity;
import net.minecraft.world.level.block.entity.BlockEntity;
public class TrackingRadarBlockEntity extends BlockEntity {
  public boolean powered=true;
  public boolean isPowered(){return powered;}
  public void setPowered(boolean p){powered=p;}
  public boolean isWarmingUp(){return false;}
}
""",
    "com/yourname/radaraddon/block/entity/AirborneRadarBlockEntity.java": """
package com.yourname.radaraddon.block.entity;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.entity.BlockEntity;
import java.util.UUID; import java.util.concurrent.ConcurrentHashMap;
public class AirborneRadarBlockEntity extends BlockEntity {
  public static final ConcurrentHashMap<UUID, BlockPos> HEADTRACK_PLAYERS = new ConcurrentHashMap<>();
  public boolean powered=true;
  public boolean isPowered(){return powered;}
  public void setPowered(boolean p){powered=p;}
  public boolean isUserPowerOff(){return false;}
  public static boolean watching(BlockPos p){return false;}
}
""",
    "com/yourname/radaraddon/block/entity/AirborneFcrBlockEntity.java": """
package com.yourname.radaraddon.block.entity;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.entity.BlockEntity;
import java.util.UUID; import java.util.concurrent.ConcurrentHashMap;
public class AirborneFcrBlockEntity extends BlockEntity {
  public static final ConcurrentHashMap<UUID, BlockPos> FCR_PLAYERS = new ConcurrentHashMap<>();
  public boolean powered=true;
  public boolean isPowered(){return powered;}
  public void setPowered(boolean p){powered=p;}
  public boolean isUserPowerOff(){return false;}
}
""",
    "com/yourname/radaraddon/block/entity/SonarBlockEntity.java": """
package com.yourname.radaraddon.block.entity;
import net.minecraft.world.level.block.entity.BlockEntity;
public class SonarBlockEntity extends BlockEntity {
  public boolean powered=true;
  public boolean isPowered(){return powered;}
  public void setPowered(boolean p){powered=p;}
}
""",
    "com/yourname/radaraddon/block/entity/ESMBlockEntity.java": """
package com.yourname.radaraddon.block.entity;
import net.minecraft.world.level.block.entity.BlockEntity;
public class ESMBlockEntity extends BlockEntity {
  public boolean powered=true;
  public boolean isPowered(){return powered;}
  public void setPowered(boolean p){powered=p;}
}
""",
    "com/yourname/radaraddon/block/entity/MissileWarningBlockEntity.java": """
package com.yourname.radaraddon.block.entity;
import net.minecraft.world.level.block.entity.BlockEntity;
public class MissileWarningBlockEntity extends BlockEntity {
  public boolean powered=true;
  public boolean isPowered(){return powered;}
  public void setPowered(boolean p){powered=p;}
}
""",
    "com/yourname/radaraddon/block/entity/CoordinateDesignatorBlockEntity.java": """
package com.yourname.radaraddon.block.entity;
import net.minecraft.world.level.block.entity.BlockEntity;
public class CoordinateDesignatorBlockEntity extends BlockEntity {
  public boolean powered=true;
  public boolean isPowered(){return powered;}
  public void setPowered(boolean p){powered=p;}
}
""",
    "com/yourname/radaraddon/menu/SearchRadarMenu.java": "package com.yourname.radaraddon.menu; import net.minecraft.core.BlockPos; import net.minecraft.world.inventory.AbstractContainerMenu; public class SearchRadarMenu extends AbstractContainerMenu { public BlockPos getBlockPos(){return null;} }",
    "com/yourname/radaraddon/menu/TrackingRadarMenu.java": "package com.yourname.radaraddon.menu; import net.minecraft.core.BlockPos; import net.minecraft.world.inventory.AbstractContainerMenu; public class TrackingRadarMenu extends AbstractContainerMenu { public BlockPos getBlockPos(){return null;} }",
    "com/yourname/radaraddon/menu/AirborneRadarMenu.java": "package com.yourname.radaraddon.menu; import net.minecraft.core.BlockPos; import net.minecraft.world.inventory.AbstractContainerMenu; public class AirborneRadarMenu extends AbstractContainerMenu { public BlockPos getBlockPos(){return null;} }",
    "com/yourname/radaraddon/menu/AirborneFcrMenu.java": "package com.yourname.radaraddon.menu; import net.minecraft.core.BlockPos; import net.minecraft.world.inventory.AbstractContainerMenu; public class AirborneFcrMenu extends AbstractContainerMenu { public BlockPos getBlockPos(){return null;} }",
    "com/yourname/radaraddon/menu/SonarMenu.java": "package com.yourname.radaraddon.menu; import net.minecraft.core.BlockPos; import net.minecraft.world.inventory.AbstractContainerMenu; public class SonarMenu extends AbstractContainerMenu { public BlockPos getBlockPos(){return null;} }",
    "com/yourname/radaraddon/menu/ESMMenu.java": "package com.yourname.radaraddon.menu; import net.minecraft.core.BlockPos; import net.minecraft.world.inventory.AbstractContainerMenu; public class ESMMenu extends AbstractContainerMenu { public BlockPos getBlockPos(){return null;} }",
    "com/yourname/radaraddon/menu/MissileWarningMenu.java": "package com.yourname.radaraddon.menu; import net.minecraft.core.BlockPos; import net.minecraft.world.inventory.AbstractContainerMenu; public class MissileWarningMenu extends AbstractContainerMenu { public BlockPos getBlockPos(){return null;} }",
    "com/yourname/radaraddon/menu/CoordinateDesignatorMenu.java": "package com.yourname.radaraddon.menu; import net.minecraft.core.BlockPos; import net.minecraft.world.inventory.AbstractContainerMenu; public class CoordinateDesignatorMenu extends AbstractContainerMenu { public BlockPos getBlockPos(){return null;} }",
    "com/yourname/radaraddon/display/SensorFeedWatchRegistry.java": """
package com.yourname.radaraddon.display;
import net.minecraft.core.BlockPos; import net.minecraft.server.level.ServerLevel;
public class SensorFeedWatchRegistry {
  public static boolean hasWatchers(ServerLevel sl, BlockPos p){return false;}
}
""",
    "com/yourname/radaraddon/network/NetworkGuards.java": """
package com.yourname.radaraddon.network;
import net.minecraft.server.level.ServerPlayer;
public class NetworkGuards {
  public static final double SENSOR_WATCH_RANGE=96.0;
  public static boolean inDesignatorRts(ServerPlayer p){return false;}
}
""",
    "com/yourname/radaraddon/vs2/ShipBlockAccess.java": """
package com.yourname.radaraddon.vs2;
import net.minecraft.core.BlockPos; import net.minecraft.server.level.ServerPlayer; import net.minecraft.world.level.Level;
public class ShipBlockAccess {
  public static boolean isPlayerNearKnownShip(ServerPlayer p, Level w, BlockPos pos, double r, Object ship){return false;}
}
""",
    "com/yourname/radaraddon/vs2/VS2ReflectionHelper.java": """
package com.yourname.radaraddon.vs2;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import java.util.ArrayList;
import java.util.List;
public class VS2ReflectionHelper {
  public static Object ship = new Object();
  public static long shipId = 7L;
  public static List<Object> all = new ArrayList<>();
  public static Object getShipManagingPos(Level l, BlockPos p){return ship;}
  public static long getShipId(Object s){return shipId;}
  public static List<Object> getAllShips(ServerLevel l){return all;}
  public static Vec3 getShipPos(Object s){return new Vec3(0,64,0);}
  public static Vec3 getShipVelocity(Object s){return new Vec3(0,0,0);}
  public static AABB getShipAABB(Object s){return null;}
  public static AABB getShipyardAABB(Object s){return null;}
  public static Object shipManaging(ServerLevel l, BlockPos p){return ship;}
  public static Vec3 shipyardPosToWorld(Object s,double x,double y,double z){return new Vec3(x,y,z);}
}
""",
}

LOCK_HARNESS = r"""
import com.yourname.radaraddon.deadlystrike.DsAgmLock;
public class Ew09LockHarness {
  static int n;
  static void check(boolean b, String m){ if(!b) throw new AssertionError(m); n++; }
  static void acquire(long ship, long tgt, boolean ring, float det, float echo, int ticks, double nose){
    for(int i=0;i<ticks;i++) DsAgmLock.tick(ship,tgt,nose,ring,det,echo,45f,3f,75f);
  }
  public static void main(String[] a){
    acquire(1, 2, false, 0f, 0f, 59, 0);
    check(!DsAgmLock.held(1), "acc1 ordinary still open at tick 59");
    DsAgmLock.tick(1, 2, 0, false, 0f, 0f, 45f, 3f, 75f);
    check(DsAgmLock.held(1) && DsAgmLock.reason(1)==DsAgmLock.REASON_HELD, "acc1 ordinary no-ring locks at tick 60");
    DsAgmLock.clear(1);

    acquire(3, 4, true, 0f, 0f, 400, 0);
    check(!DsAgmLock.held(3) && DsAgmLock.reason(3)==DsAgmLock.REASON_NO_SIGNAL, "acc2 ring zero-echo never locks");
    DsAgmLock.clear(3);

    acquire(5, 6, true, 100f, 1f, 60, 0);
    check(DsAgmLock.held(5), "acc3 ring full echo locks in 60");
    DsAgmLock.clear(5);
    acquire(15, 16, true, 30f, 0.3f, 60, 0);
    check(!DsAgmLock.held(15), "acc3 weak echo still open at 60");
    acquire(15, 16, true, 30f, 0.3f, 380, 0);
    check(DsAgmLock.held(15), "acc3 weak echo locks within 440");
    DsAgmLock.clear(15);

    acquire(5, 6, true, 100f, 1f, 60, 0);
    acquire(5, 6, true, 0f, 0f, 20, 10);
    check(DsAgmLock.held(5) && DsAgmLock.reason(5)==DsAgmLock.REASON_HELD, "acc4 held stays in track with zero echo");
    DsAgmLock.tick(5, 6, 80, true, 0f, 0f, 45f, 3f, 75f);
    check(!DsAgmLock.held(5) && DsAgmLock.reason(5)==DsAgmLock.REASON_ACQUIRING, "acc4 out of track unlocks");
    DsAgmLock.clear(5);

    check(!DsAgmLock.releaseOutOfRange(9, 1200.0), "acc5 1200.0 keeps");
    check(DsAgmLock.releaseOutOfRange(9, 1200.1), "acc5 1200.1 releases");
    check(!DsAgmLock.releaseOutOfRange(0, 2000), "acc5 no target does not force release");
    acquire(8, 9, false, 0f, 0f, 60, 0);
    check(DsAgmLock.held(8), "acc5 locked at 400m");
    if (DsAgmLock.releaseOutOfRange(9, 1500)) DsAgmLock.clear(8);
    else DsAgmLock.tick(8, 9, 0, false, 0f, 0f, 45f, 3f, 75f);
    check(!DsAgmLock.held(8), "acc5 caller clears past 1500m");
    System.out.println("PASS "+n+" ew09 lock 1-5");
  }
}
"""

LEASE_HARNESS = r"""
import com.yourname.radaraddon.block.entity.SearchRadarBlockEntity;
import com.yourname.radaraddon.radar.SensorAiLease;
import com.yourname.radaraddon.radar.SensorIdlePower;
import com.yourname.radaraddon.radar.SensorTickGate;
import com.yourname.radaraddon.vs2.VS2ReflectionHelper;
import com.yourname.radaraddon.vs2.VsShipCache;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
public class Ew09LeaseHarness {
  static int n;
  static void check(boolean b, String m){ if(!b) throw new AssertionError(m); n++; }
  static void idle(ServerLevel sl, BlockPos pos, SearchRadarBlockEntity be, long from, long to, int grantEvery){
    for(long t=from;t<=to;t++){
      sl.tick=t;
      if(grantEvery>0 && t%grantEvery==0) SensorAiLease.grant(7, t);
      SensorIdlePower.tickIdle(sl, pos, be, false);
    }
  }
  public static void main(String[] a){
    VS2ReflectionHelper.shipId=7L;
    ServerLevel sl=new ServerLevel();
    BlockPos pos=new BlockPos(8,64,8);
    BlockPos other=new BlockPos(24,64,8);
    SearchRadarBlockEntity be=new SearchRadarBlockEntity();
    SearchRadarBlockEntity manual=new SearchRadarBlockEntity();
    sl.be=be; sl.chunks=true;
    sl.entities.put(pos.asLong(), be);
    sl.entities.put(other.asLong(), manual);

    idle(sl,pos,be,0,18000,10);
    check(be.isPowered(), "acc6 lease every 10 ticks keeps radar on through 18000");

    SensorAiLease.release(7);
    SensorIdlePower.clearDimension(sl.dimension());
    be.setPowered(true);
    idle(sl,pos,be,0,12000,0);
    check(!be.isPowered(), "acc7 no lease sleeps around 12000");

    SensorIdlePower.clearDimension(sl.dimension());
    be.setPowered(true);
    sl.tick=0; SensorAiLease.grant(7, 0);
    idle(sl,pos,be,0,200,0);
    check(be.isPowered(), "acc7 still on shortly after TTL");
    idle(sl,pos,be,201,12280,0);
    check(!be.isPowered(), "acc7 sleep 10 min after last renew");

    SensorIdlePower.clearDimension(sl.dimension());
    be.setPowered(true); manual.setPowered(true);
    SensorAiLease.release(7);
    idle(sl,pos,be,0,12000,0);
    check(!be.isPowered(), "acc8 idle-slept");
    manual.setPowered(false);
    sl.chunks=false;
    SensorIdlePower.wakeAiShip(sl, 7);
    check(!be.isPowered() && !manual.isPowered(), "acc8 unloaded skip; manual off not in table");
    sl.chunks=true;
    SensorIdlePower.wakeAiShip(sl, 7);
    check(be.isPowered(), "acc8 loaded idle-slept wakes");
    check(!manual.isPowered(), "acc8 direct setPowered false stays off");

    SensorIdlePower.clearDimension(sl.dimension());
    be.setPowered(true);
    idle(sl,pos,be,0,12000,0);
    check(!be.isPowered(), "acc8 resleep for player-wake");
    SensorIdlePower.wake(sl, pos);
    check(be.isPowered(), "acc8 player wake turns on");
    be.setPowered(false);
    SensorIdlePower.wakeAiShip(sl, 7);
    check(!be.isPowered(), "acc8 player-woken pos not revived by wakeAiShip");

    SensorIdlePower.clearDimension(sl.dimension());
    be.setPowered(true);
    idle(sl,pos,be,0,12000,0);
    check(!be.isPowered(), "acc8 slept before clearDimension");
    SensorIdlePower.clearDimension(sl.dimension());
    SensorIdlePower.wakeAiShip(sl, 7);
    check(!be.isPowered(), "acc8 clearDimension empties IDLE_SLEPT");

    SensorAiLease.release(7);
    SensorAiLease.grant(7, 10);
    check(SensorAiLease.active(7, 109), "acc9 TTL still live at 109");
    check(!SensorAiLease.active(7, 110), "acc9 TTL dead at 110");
    SensorAiLease.grant(7, 10);
    SensorAiLease.release(7);
    check(!SensorAiLease.active(7, 50), "acc9 release drops lease");
    SensorAiLease.grant(7, 10);
    VS2ReflectionHelper.all.clear();
    VS2ReflectionHelper.all.add(VS2ReflectionHelper.ship);
    sl.tick=10;
    VsShipCache.update(sl);
    check(SensorAiLease.active(7, 10), "acc9 lease survives while ship cached");
    VS2ReflectionHelper.all.clear();
    VsShipCache.update(sl);
    check(!SensorAiLease.active(7, 10), "acc9 cache drop releases lease");
    SensorAiLease.grant(7, 10);
    VS2ReflectionHelper.all.add(VS2ReflectionHelper.ship);
    VsShipCache.update(sl);
    VsShipCache.clearDimension(sl.dimension());
    check(!SensorAiLease.active(7, 10), "acc9 clearDimension releases lease");
    VS2ReflectionHelper.all.clear();
    check(!SensorTickGate.shouldRun(sl, pos), "acc9 no lease no player skips scan");
    SensorAiLease.grant(7, sl.tick);
    sl.chunks=true;
    check(SensorTickGate.shouldRun(sl, pos), "acc9 lease coversPos opens SensorTickGate");
    System.out.println("PASS "+n+" ew09 lease 6-9");
  }
}
"""


def write_stubs(work: Path):
    files = []
    for rel, text in STUBS.items():
        path = work / rel
        path.parent.mkdir(parents=True, exist_ok=True)
        path.write_text(text.strip() + "\n", encoding="utf-8")
        files.append(path)
    return files


def compile_run(work: Path, sources: list[Path], main: str, extra_src: list[Path]):
    files = write_stubs(work)
    files.extend(extra_src)
    files.extend(sources)
    r = subprocess.run([JAVAC, "-encoding", "UTF-8", "-d", str(work), *[str(p) for p in files]], cwd=work, capture_output=True, text=True)
    if r.returncode != 0:
        sys.stderr.write(r.stdout + r.stderr)
        raise SystemExit("javac failed for " + main)
    r = subprocess.run([JAVA, "-cp", str(work), main], cwd=work, capture_output=True, text=True)
    sys.stdout.write(r.stdout)
    if r.returncode != 0:
        sys.stderr.write(r.stderr)
        raise SystemExit(main + " failed")


def main():
    with tempfile.TemporaryDirectory(prefix="ew09-lock-") as tmp:
        work = Path(tmp)
        harness = work / "Ew09LockHarness.java"
        harness.write_text(LOCK_HARNESS, encoding="utf-8")
        compile_run(work, [harness], "Ew09LockHarness", [SRC / "deadlystrike/DsAgmLock.java"])
    with tempfile.TemporaryDirectory(prefix="ew09-lease-") as tmp:
        work = Path(tmp)
        harness = work / "Ew09LeaseHarness.java"
        harness.write_text(LEASE_HARNESS, encoding="utf-8")
        compile_run(
            work,
            [harness],
            "Ew09LeaseHarness",
            [
                SRC / "radar/SensorAiLease.java",
                SRC / "radar/SensorIdlePower.java",
                SRC / "radar/SensorTickGate.java",
                SRC / "vs2/VsShipCache.java",
            ],
        )
    print("PASS ew09 acceptance 1-9")


if __name__ == "__main__":
    main()
