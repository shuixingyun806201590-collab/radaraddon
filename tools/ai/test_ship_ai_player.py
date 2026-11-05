"""SH-3 player ship AI core (user 10-29: "玩家放上就能当 AI 舰", real CBC guns incl. TAOV structure turrets and ordinance_tel, virtual
missiles, owner IFF rule, orders / rules of engagement screen).

Three layers, all calling the real production classes:
  1. Pure rules compiled alone: ShipIffRule matrix, ShipGunMath, ShipPlanner orders (HOLD / GOTO / FOLLOW / PATROL radius) in a closed loop
     through ShipNavDrive + ShipHelmModel (TAOV's helm law).
  2. The game side on a stub world (Minecraft / Forge / VS / CBC / TAOV / the mod's helpers replaced by small stubs with the same
     signatures): ShipDriver takes a hull under an owned core and nothing else (no core, campaign, TAOV: untouched), ShipPilot reads the
     core's orders, ShipSense picks targets by ShipIff / ShipOwnerPolicy, ShipGuns lays and fires three turret kinds (CBC mount, TAOV
     structure turret = mount + cannon_companion, ordinance_tel) on FireControlSolver's real solution with the right units, holds for an
     empty breech, a friend in the line, the rules of engagement; ShipCoreData / ShipCoreCommandPacket (screen sync and permissions).
  3. Mutations of the production source: each must make at least one check fail. Plus source contracts for what is not compiled here.

Run: python tools/ai/test_ship_ai_player.py [--base origin/integrate-20261014]
"""
import json
import os
import re
import shutil
import subprocess
import sys
import tempfile
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
SRC = ROOT / "src/main/java/com/yourname/radaraddon"
RES = ROOT / "src/main/resources"
PASS = FAIL = 0


def check(ok, what):
    global PASS, FAIL
    if ok:
        PASS += 1
        print("PASS", what)
    else:
        FAIL += 1
        print("FAIL", what)


def javac():
    home = os.environ.get("JAVA_HOME")
    for cand in ([Path(home) / "bin"] if home else []) + [Path(p).parent for p in filter(None, [shutil.which("javac")])]:
        for exe in ("javac", "javac.exe"):
            if (cand / exe).exists():
                return cand / exe, cand / exe.replace("javac", "java")
    return None, None


def read(rel):
    return (SRC / rel).read_text(encoding="utf-8")


PURE = ["ai/tac/TacV.java", "ai/ship/ShipHelmModel.java", "ai/ship/ShipMode.java", "ai/ship/ShipOrder.java", "ai/ship/ShipRoe.java",
        "ai/ship/ShipLoadout.java", "ai/ship/ShipPicture.java", "ai/ship/ShipMemory.java", "ai/ship/ShipCommand.java", "ai/ship/ShipPlanner.java",
        "ai/ship/ShipNavDrive.java", "ai/ship/ShipFleet.java", "ai/ship/ShipIffFacts.java", "ai/ship/ShipIffVerdict.java", "ai/ship/ShipIffRule.java",
        "ai/ship/ShipGunMath.java", "ai/ship/ShipBuoyancyLaw.java"]
NAV = sorted(str(p.relative_to(SRC)).replace("\\", "/") for p in (SRC / "ai/ship/nav").glob("*.java"))
# production game-side classes compiled against the stubs
GAME = ["ai/ship/ShipTargetPolicy.java", "ai/ship/ShipCampaignPolicy.java", "ai/ship/ShipOwnerPolicy.java", "ai/ship/ShipIff.java",
        "ai/ship/ShipAttackLog.java", "ai/ship/ShipIncomingFilter.java", "ai/ship/ShipGunAccess.java", "ai/ship/ShipGunCollector.java",
        "ai/ship/ShipGuns.java", "ai/ship/ShipHelm.java", "ai/ship/ShipSense.java", "ai/ship/ShipTarget.java", "ai/ship/ShipPilot.java", "ai/ship/ShipDriver.java",
        "ai/ship/core/ShipCores.java", "ai/ship/core/ShipCoreSpot.java", "ai/ship/core/ShipCoreBlockEntity.java",
        "network/ShipCoreCommandPacket.java", "network/ShipCoreCommandWork.java", "menu/ShipCoreData.java",
        "firecontrol/FireControlSolver.java", "firecontrol/FireControlSolution.java", "firecontrol/FireControlSimHit.java", "firecontrol/FireControlPitchResult.java",
        "firecontrol/FireControlWarmStart.java", "firecontrol/FireControlWarmEntry.java", "firecontrol/MunitionLoadout.java",
        "radionet/AirSupportHulls.java"]  # PL-014 R6: ShipIff judges support hulls as player vehicles

STUBS = {
    # ---------------- Minecraft ----------------
    "net/minecraft/world/phys/Vec3.java": """package net.minecraft.world.phys;
public class Vec3 {
 public static final Vec3 ZERO = new Vec3(0,0,0);
 public final double x,y,z;
 public Vec3(double x,double y,double z){this.x=x;this.y=y;this.z=z;}
 public Vec3 add(Vec3 o){return new Vec3(x+o.x,y+o.y,z+o.z);} public Vec3 add(double a,double b,double c){return new Vec3(x+a,y+b,z+c);}
 public Vec3 subtract(Vec3 o){return new Vec3(x-o.x,y-o.y,z-o.z);} public Vec3 scale(double k){return new Vec3(x*k,y*k,z*k);}
 public double dot(Vec3 o){return x*o.x+y*o.y+z*o.z;} public Vec3 cross(Vec3 o){return new Vec3(y*o.z-z*o.y,z*o.x-x*o.z,x*o.y-y*o.x);}
 public double length(){return Math.sqrt(x*x+y*y+z*z);} public double lengthSqr(){return x*x+y*y+z*z;}
 public Vec3 normalize(){double l=length();return l<1e-9?ZERO:new Vec3(x/l,y/l,z/l);}
 public double distanceTo(Vec3 o){return subtract(o).length();} public double distanceToSqr(Vec3 o){return subtract(o).lengthSqr();}
 public double horizontalDistance(){return Math.sqrt(x*x+z*z);} public double horizontalDistanceSqr(){return x*x+z*z;}
 public Vec3 multiply(double a,double b,double c){return new Vec3(x*a,y*b,z*c);}
 public static Vec3 atCenterOf(net.minecraft.core.BlockPos p){return new Vec3(p.getX()+.5,p.getY()+.5,p.getZ()+.5);}
 public String toString(){return "("+x+","+y+","+z+")";}
}""",
    "net/minecraft/world/phys/AABB.java": """package net.minecraft.world.phys;
public class AABB {
 public final double minX,minY,minZ,maxX,maxY,maxZ;
 public AABB(double a,double b,double c,double d,double e,double f){minX=Math.min(a,d);minY=Math.min(b,e);minZ=Math.min(c,f);maxX=Math.max(a,d);maxY=Math.max(b,e);maxZ=Math.max(c,f);}
 public AABB(Vec3 a,Vec3 b){this(a.x,a.y,a.z,b.x,b.y,b.z);}
 public double getXsize(){return maxX-minX;} public double getYsize(){return maxY-minY;} public double getZsize(){return maxZ-minZ;}
 public Vec3 getCenter(){return new Vec3((minX+maxX)/2,(minY+maxY)/2,(minZ+maxZ)/2);}
 public AABB inflate(double r){return new AABB(minX-r,minY-r,minZ-r,maxX+r,maxY+r,maxZ+r);}
 public boolean contains(Vec3 v){return v.x>=minX&&v.x<=maxX&&v.y>=minY&&v.y<=maxY&&v.z>=minZ&&v.z<=maxZ;}
}""",
    "net/minecraft/core/BlockPos.java": """package net.minecraft.core;
public class BlockPos {
 private final int x,y,z; public BlockPos(int x,int y,int z){this.x=x;this.y=y;this.z=z;}
 public int getX(){return x;} public int getY(){return y;} public int getZ(){return z;} public BlockPos immutable(){return this;}
 public static BlockPos containing(net.minecraft.world.phys.Vec3 v){return new BlockPos((int)Math.floor(v.x),(int)Math.floor(v.y),(int)Math.floor(v.z));}
 public BlockPos relative(Direction d){return new BlockPos(x+d.getStepX(),y+d.getStepY(),z+d.getStepZ());}
 public BlockPos offset(int a,int b,int c){return new BlockPos(x+a,y+b,z+c);}
 public String toShortString(){return x+", "+y+", "+z;}
 public boolean equals(Object o){return o instanceof BlockPos p&&p.x==x&&p.y==y&&p.z==z;} public int hashCode(){return (x*31+y)*31+z;}
 public String toString(){return "BlockPos{"+x+", "+y+", "+z+"}";}
}""",
    "net/minecraft/core/Direction.java": """package net.minecraft.core;
public enum Direction {
 DOWN(0,-1,0,Axis.Y,AxisDirection.NEGATIVE),UP(0,1,0,Axis.Y,AxisDirection.POSITIVE),NORTH(0,0,-1,Axis.Z,AxisDirection.NEGATIVE),SOUTH(0,0,1,Axis.Z,AxisDirection.POSITIVE),WEST(-1,0,0,Axis.X,AxisDirection.NEGATIVE),EAST(1,0,0,Axis.X,AxisDirection.POSITIVE);
 public enum Axis{X,Y,Z} public enum AxisDirection{POSITIVE,NEGATIVE}
 public static final class Plane { public static final Direction[] HORIZONTAL = {NORTH,SOUTH,WEST,EAST}; }
 private final int sx,sy,sz; private final Axis axis; private final AxisDirection ad;
 Direction(int a,int b,int c,Axis ax,AxisDirection d){sx=a;sy=b;sz=c;axis=ax;ad=d;}
 public int getStepX(){return sx;} public int getStepY(){return sy;} public int getStepZ(){return sz;} public Axis getAxis(){return axis;} public AxisDirection getAxisDirection(){return ad;}
}""",
    "net/minecraft/nbt/CompoundTag.java": """package net.minecraft.nbt;
import java.util.*;
public class CompoundTag { private final Map<String,Object> m=new HashMap<>();
 public boolean contains(String k){return m.containsKey(k);} public void putLong(String k,long v){m.put(k,v);} public long getLong(String k){Object o=m.get(k);return o instanceof Long l?l:0L;}
 public void putInt(String k,int v){m.put(k,v);} public int getInt(String k){Object o=m.get(k);return o instanceof Integer i?i:0;}
 public void putByte(String k,byte v){m.put(k,v);} public byte getByte(String k){Object o=m.get(k);return o instanceof Byte b?b:0;}
 public void putBoolean(String k,boolean v){m.put(k,v);} public boolean getBoolean(String k){Object o=m.get(k);return o instanceof Boolean b&&b;}
 public void putUUID(String k,UUID v){m.put(k,v);} public boolean hasUUID(String k){return m.get(k) instanceof UUID;} public UUID getUUID(String k){return (UUID)m.get(k);}
}""",
    "net/minecraft/world/level/Level.java": """package net.minecraft.world.level;
public class Level { public final String key; public final boolean isClientSide=false; public Level(String k){key=k;}
 public net.minecraft.world.level.block.state.BlockState getBlockState(net.minecraft.core.BlockPos p){return stub.World.of(this).state(p);} public boolean isClientSide(){return false;}
}""",
    "net/minecraft/server/level/ServerLevel.java": """package net.minecraft.server.level;
import java.util.*;
public class ServerLevel extends net.minecraft.world.level.Level { public long time; public final List<ServerPlayer> players=new ArrayList<>(); public final net.minecraft.server.MinecraftServer server;
 public ServerLevel(String k,net.minecraft.server.MinecraftServer s){super(k);server=s;}
 public long getGameTime(){return time;} public net.minecraft.server.MinecraftServer getServer(){return server;} public List<ServerPlayer> players(){return players;}
 public net.minecraft.world.entity.player.Player getPlayerByUUID(UUID id){for(ServerPlayer p:players)if(p.getUUID().equals(id))return p;return null;}
 public String dimension(){return key;} public int getSeaLevel(){return 63;} public final Random random=new Random(1);
 public List<net.minecraft.world.entity.Entity> getEntities(net.minecraft.world.entity.Entity except,net.minecraft.world.phys.AABB box,java.util.function.Predicate<net.minecraft.world.entity.Entity> f){List<net.minecraft.world.entity.Entity> out=new ArrayList<>();for(net.minecraft.world.entity.Entity e:stub.World.of(this).entities)if(e!=except&&box.contains(e.position())&&f.test(e))out.add(e);return out;}
}""",
    "net/minecraft/world/entity/player/Player.java": """package net.minecraft.world.entity.player;
public class Player extends net.minecraft.world.entity.Entity { public Player(net.minecraft.server.level.ServerLevel l){super(l);} }""",
    "net/minecraft/server/level/ServerPlayer.java": """package net.minecraft.server.level;
public class ServerPlayer extends net.minecraft.world.entity.player.Player { public long aboard; public boolean spectator,op; public float yRot;
 public ServerPlayer(ServerLevel l,java.util.UUID id){super(l);uuid=id;}
 public boolean isSpectator(){return spectator;} public boolean isCreative(){return false;} public boolean isInWater(){return false;} public net.minecraft.world.entity.Entity getVehicle(){return null;}
 public boolean hasPermissions(int n){return op;} public float getYRot(){return yRot;} public ServerLevel serverLevel(){return (ServerLevel)level();}
 public String getScoreboardName(){return uuid.toString();}
}""",
    "net/minecraft/world/entity/Entity.java": """package net.minecraft.world.entity;
public class Entity { protected java.util.UUID uuid=java.util.UUID.randomUUID(); public net.minecraft.world.phys.Vec3 pos=net.minecraft.world.phys.Vec3.ZERO, vel=net.minecraft.world.phys.Vec3.ZERO; public boolean alive=true; private final net.minecraft.nbt.CompoundTag data=new net.minecraft.nbt.CompoundTag(); private final net.minecraft.server.level.ServerLevel lvl;
 public Entity(net.minecraft.server.level.ServerLevel l){lvl=l;}
 public net.minecraft.world.phys.Vec3 position(){return pos;} public net.minecraft.world.phys.Vec3 getDeltaMovement(){return vel;} public boolean isAlive(){return alive;}
 public net.minecraft.nbt.CompoundTag getPersistentData(){return data;} public java.util.UUID getUUID(){return uuid;} public net.minecraft.world.level.Level level(){return lvl;}
}""",
    "net/minecraft/world/entity/projectile/Projectile.java": """package net.minecraft.world.entity.projectile;
public class Projectile extends net.minecraft.world.entity.Entity { public Projectile(net.minecraft.server.level.ServerLevel l){super(l);} }""",
    "net/minecraft/world/level/block/Block.java": """package net.minecraft.world.level.block; public class Block {}""",
    "net/minecraft/world/level/block/HorizontalDirectionalBlock.java": """package net.minecraft.world.level.block;
public class HorizontalDirectionalBlock extends Block { public static final String FACING = "facing"; }""",
    "net/minecraft/world/level/block/state/BlockState.java": """package net.minecraft.world.level.block.state;
public class BlockState { public final net.minecraft.world.level.block.Block block; public final net.minecraft.core.Direction facing;
 public BlockState(net.minecraft.world.level.block.Block b,net.minecraft.core.Direction f){block=b;facing=f;}
 public net.minecraft.world.level.block.Block getBlock(){return block;} public net.minecraft.core.Direction getValue(String p){return facing;} }""",
    "net/minecraft/world/level/block/entity/BlockEntityType.java": """package net.minecraft.world.level.block.entity; public class BlockEntityType<T> {}""",
    "net/minecraft/world/level/block/entity/BlockEntity.java": """package net.minecraft.world.level.block.entity;
public class BlockEntity { public net.minecraft.world.level.Level level; protected final net.minecraft.core.BlockPos worldPosition; private boolean removed; public int changed;
 public BlockEntity(BlockEntityType<?> t,net.minecraft.core.BlockPos p,net.minecraft.world.level.block.state.BlockState s){worldPosition=p;}
 public void onLoad(){} public void setRemoved(){removed=true;} public void onChunkUnloaded(){} public boolean isRemoved(){return removed;}
 protected void saveAdditional(net.minecraft.nbt.CompoundTag t){} public void load(net.minecraft.nbt.CompoundTag t){} public void setChanged(){changed++;}
 public net.minecraft.core.BlockPos getBlockPos(){return worldPosition;} public net.minecraft.world.level.Level getLevel(){return level;}
 public net.minecraft.nbt.CompoundTag save(){net.minecraft.nbt.CompoundTag t=new net.minecraft.nbt.CompoundTag();saveAdditional(t);return t;}
}""",
    "net/minecraft/world/inventory/ContainerData.java": """package net.minecraft.world.inventory; public interface ContainerData { int get(int i); void set(int i,int v); int getCount(); }""",
    "net/minecraft/network/FriendlyByteBuf.java": """package net.minecraft.network;
import java.util.*;
public class FriendlyByteBuf { private final Deque<Object> q=new ArrayDeque<>();
 public void writeBlockPos(net.minecraft.core.BlockPos p){q.add(p);} public net.minecraft.core.BlockPos readBlockPos(){return (net.minecraft.core.BlockPos)q.poll();}
 public void writeByte(int v){q.add((byte)v);} public int readUnsignedByte(){return ((Byte)q.poll())&0xFF;}
 public void writeInt(int v){q.add(v);} public int readInt(){return (Integer)q.poll();}
}""",
    "net/minecraft/server/MinecraftServer.java": """package net.minecraft.server;
import java.util.*;
public class MinecraftServer { public final List<net.minecraft.server.level.ServerLevel> levels=new ArrayList<>(); public final PlayerList pl=new PlayerList(this);
 public class PlayerList { final MinecraftServer s; PlayerList(MinecraftServer s){this.s=s;} public net.minecraft.server.level.ServerPlayer getPlayer(UUID id){for(net.minecraft.server.level.ServerLevel l:s.levels)for(net.minecraft.server.level.ServerPlayer p:l.players)if(p.getUUID().equals(id))return p;return null;} }
 public PlayerList getPlayerList(){return pl;} public Iterable<net.minecraft.server.level.ServerLevel> getAllLevels(){return levels;} public int getTickCount(){return 0;}
}""",
    # ---------------- Forge ----------------
    "net/minecraftforge/fml/common/Mod.java": """package net.minecraftforge.fml.common;
public @interface Mod { String value() default ""; @interface EventBusSubscriber { String modid() default ""; Bus bus() default Bus.FORGE; enum Bus { FORGE, MOD } } }""",
    "net/minecraftforge/eventbus/api/SubscribeEvent.java": """package net.minecraftforge.eventbus.api; public @interface SubscribeEvent {}""",
    "net/minecraftforge/event/TickEvent.java": """package net.minecraftforge.event;
public class TickEvent { public enum Phase { START, END } public final Phase phase; TickEvent(Phase p){phase=p;}
 public static class LevelTickEvent extends TickEvent { public final net.minecraft.world.level.Level level; public LevelTickEvent(Phase p,net.minecraft.world.level.Level l){super(p);level=l;} }
 public static class ServerTickEvent extends TickEvent { public ServerTickEvent(Phase p){super(p);} } }""",
    "net/minecraftforge/event/server/ServerStoppingEvent.java": """package net.minecraftforge.event.server;
public class ServerStoppingEvent { final net.minecraft.server.MinecraftServer s; public ServerStoppingEvent(net.minecraft.server.MinecraftServer s){this.s=s;} public net.minecraft.server.MinecraftServer getServer(){return s;} }""",
    "net/minecraftforge/event/entity/EntityJoinLevelEvent.java": """package net.minecraftforge.event.entity;
public class EntityJoinLevelEvent { final net.minecraft.world.entity.Entity e; final net.minecraft.world.level.Level l; public EntityJoinLevelEvent(net.minecraft.world.entity.Entity e,net.minecraft.world.level.Level l){this.e=e;this.l=l;} public net.minecraft.world.entity.Entity getEntity(){return e;} public net.minecraft.world.level.Level getLevel(){return l;} public boolean loaded; public boolean loadedFromDisk(){return loaded;} }""",
    "net/minecraftforge/network/NetworkEvent.java": """package net.minecraftforge.network;
public class NetworkEvent { public static class Context { public final net.minecraft.server.level.ServerPlayer sender; public Context(net.minecraft.server.level.ServerPlayer s){sender=s;} public void enqueueWork(Runnable r){r.run();} public net.minecraft.server.level.ServerPlayer getSender(){return sender;} public void setPacketHandled(boolean b){} } }""",
    "net/minecraftforge/server/ServerLifecycleHooks.java": """package net.minecraftforge.server; public class ServerLifecycleHooks { public static net.minecraft.server.MinecraftServer CURRENT; public static net.minecraft.server.MinecraftServer getCurrentServer(){return CURRENT;} }""",
    # ---------------- Create / CBC / TAOV ----------------
    "com/simibubi/create/content/contraptions/AbstractContraptionEntity.java": """package com.simibubi.create.content.contraptions;
import java.util.*;
public class AbstractContraptionEntity extends net.minecraft.world.entity.Entity { public final List<net.minecraft.world.entity.Entity> passengers=new ArrayList<>(); public Object contraption;
 public AbstractContraptionEntity(net.minecraft.server.level.ServerLevel l){super(l);} public List<net.minecraft.world.entity.Entity> getPassengers(){return passengers;} public Object getContraption(){return contraption;} }""",
    "rbasamoyai/createbigcannons/cannon_control/contraption/PitchOrientedContraptionEntity.java": """package rbasamoyai.createbigcannons.cannon_control.contraption;
public class PitchOrientedContraptionEntity extends com.simibubi.create.content.contraptions.AbstractContraptionEntity { public com.yourname.radaraddon.firecontrol.MunitionLoadout load;
 public PitchOrientedContraptionEntity(net.minecraft.server.level.ServerLevel l){super(l);} }""",
    "rbasamoyai/createbigcannons/cannon_control/contraption/MountedBigCannonContraption.java": """package rbasamoyai.createbigcannons.cannon_control.contraption; public class MountedBigCannonContraption {}""",
    "rbasamoyai/createbigcannons/cannon_control/cannon_mount/CannonMountInterfaceBlockEntity.java": """package rbasamoyai.createbigcannons.cannon_control.cannon_mount;
public class CannonMountInterfaceBlockEntity { public final stub.StubMount mount; public final boolean yaw; public float lastSpeed; public int writes, nonzero;
 public CannonMountInterfaceBlockEntity(stub.StubMount m,boolean yaw){mount=m;this.yaw=yaw;}
 public void setSpeed(float s){lastSpeed=s;writes++;if(s!=0)nonzero++;mount.integrate(yaw,s);} }""",
    "rbasamoyai/createbigcannons/cannon_control/cannon_mount/CannonMountBlockEntity.java": """package rbasamoyai.createbigcannons.cannon_control.cannon_mount;
public class CannonMountBlockEntity extends net.minecraft.world.level.block.entity.BlockEntity { public CannonMountBlockEntity(net.minecraft.core.BlockPos p){super(null,p,null);} }""",
    "com/verr1/taov/mixinduck/ICannonAccess.java": """package com.verr1.taov.mixinduck;
import net.minecraft.core.*; import net.minecraft.world.item.ItemStack;
public interface ICannonAccess { void taov$setYaw(float v); float taov$getYaw(); float taov$getPrevYaw(); void taov$setPitch(float v); float taov$getPitch(); float taov$getPrevPitch();
 void taov$fire(int s,boolean c); void taov$assemble(); void taov$disassemble(); boolean taov$isAssembled(); Direction taov$getInitialDirection();
 rbasamoyai.createbigcannons.cannon_control.contraption.PitchOrientedContraptionEntity taov$getContraption(); boolean taov$isRemoved(); BlockPos taov$getBlockPos();
 ItemStack taov$reloadCannon(ItemStack s,boolean sim); rbasamoyai.createbigcannons.cannon_control.cannon_mount.CannonMountInterfaceBlockEntity taov$getPitchInterface();
 rbasamoyai.createbigcannons.cannon_control.cannon_mount.CannonMountInterfaceBlockEntity taov$getYawInterface(); Direction taovmod$facing(); double taovmod$offset(); double taov$getReloadTime();
 boolean taov$setExtraSpread(float f); boolean taov$canAutoControl(); double taov$getCannonAddedLifetime(); void taov$setAllowFireByRedstone(boolean b); boolean taov$getAllowFireByRedstone(); }""",
    "net/minecraft/world/item/ItemStack.java": """package net.minecraft.world.item; public class ItemStack { public static final ItemStack EMPTY=new ItemStack(); }""",
    # ---------------- the mod's helpers (stubbed with the production signatures) ----------------
    "com/yourname/radaraddon/RadarAddonMod.java": """package com.yourname.radaraddon;
public class RadarAddonMod { public static final String MOD_ID="radaraddon"; public static final Log LOGGER=new Log();
 public static class Log { public final java.util.List<String> lines=new java.util.ArrayList<>(); public void info(String f,Object... a){lines.add(f+" "+java.util.Arrays.toString(a));} public void warn(String f,Object... a){lines.add(f);} } }""",
    "com/yourname/radaraddon/vs2/VsPhysics.java": """package com.yourname.radaraddon.vs2;
import net.minecraft.world.phys.*; import net.minecraft.core.BlockPos; import net.minecraft.world.level.Level;
public class VsPhysics {
 public static Object shipAt(Level l,BlockPos p){return stub.World.of(l).shipAt(p);}
 public static long shipId(Object s){return s instanceof stub.StubShip h?h.id:0L;}
 public static Vec3 worldPos(Object s){return s instanceof stub.StubShip h?h.pos:null;}
 public static Object shipById(Level l,long id){return stub.World.of(l).ships.get(id);}
 public static Vec3 pointVelocity(Object s,Vec3 p){return s instanceof stub.StubShip h?h.vel:null;}
 public static AABB worldBounds(Object s){return s instanceof stub.StubShip h?h.worldBox():null;}
 public static Vec3 directionToLocal(Object s,Vec3 w,boolean r){return w;}
 public static Vec3 pointToWorld(Object s,Vec3 local,boolean r){return s instanceof stub.StubShip h?h.toWorld(local):local;}
 public static boolean isLiveLevel(Level l){return true;}
 public static VsHelmInducer helmController(Object s){return s instanceof stub.StubShip h?h.inducer():null;} public static VsHelmInducer helmControllerIfPresent(Object s){return helmController(s);}
}""",
    "com/yourname/radaraddon/vs2/VS2ReflectionHelper.java": """package com.yourname.radaraddon.vs2;
import net.minecraft.world.phys.*; import net.minecraft.world.level.Level; import java.util.*;
public class VS2ReflectionHelper {
 public static boolean isLiveMinecraftLevel(Level l){return true;}
 public static boolean isShipInDimension(Object s,Level l){return s instanceof stub.StubShip h&&h.level==l;}
 public static AABB getShipyardAABB(Object s){return s instanceof stub.StubShip h?h.yard:null;}
 public static Vec3 transformDirectionToWorld(Object s,Vec3 d){return d;}
 public static long getShipId(Object s){return VsPhysics.shipId(s);}
 public static List<Object> getAllShips(Level l){return new ArrayList<>(stub.World.of(l).ships.values());}
 public static Vec3 getShipOmega(Object s){return Vec3.ZERO;}
}""",
    "com/yourname/radaraddon/vs2/VsShipCache.java": """package com.yourname.radaraddon.vs2;
import net.minecraft.world.phys.Vec3; import net.minecraft.server.level.ServerLevel; import java.util.*;
public class VsShipCache { public record CachedShip(long id,Vec3 pos,Vec3 vel,double dx,double dy,double dz,long updateTick){}
 public static List<CachedShip> queryAround(ServerLevel l,Vec3 o,double r,double minY){List<CachedShip> out=new ArrayList<>();for(stub.StubShip s:stub.World.of(l).ships.values())if(s.pos.distanceTo(o)<=r)out.add(new CachedShip(s.id,s.pos,s.vel,s.yard.getXsize(),s.yard.getYsize(),s.yard.getZsize(),0));return out;}
 public static Vec3 getBlockWorldPos(ServerLevel l,net.minecraft.core.BlockPos p){Object s=VsPhysics.shipAt(l,p);Vec3 c=Vec3.atCenterOf(p);return s==null?c:VsPhysics.pointToWorld(s,c,false);} }""",
    "com/yourname/radaraddon/vs2/FarCoordEntityGuard.java": """package com.yourname.radaraddon.vs2; public class FarCoordEntityGuard { public static boolean isForgeFakePlayer(net.minecraft.world.entity.Entity e){return false;} }""",
    "com/yourname/radaraddon/vs2/ShipBlockAccess.java": """package com.yourname.radaraddon.vs2; public class ShipBlockAccess { public static boolean NEAR=true; public static boolean isPlayerNear(net.minecraft.world.entity.player.Player p,net.minecraft.world.level.Level l,net.minecraft.core.BlockPos pos,double r){return NEAR;} }""",
    "com/yourname/radaraddon/world/ExistingBlockEntities.java": """package com.yourname.radaraddon.world;
import net.minecraft.world.level.block.entity.BlockEntity; import net.minecraft.core.BlockPos; import net.minecraft.world.level.Level;
public class ExistingBlockEntities { public static BlockEntity get(Level l,BlockPos p){return stub.World.of(l).bes.get(p);}
 public static void forEachBox(Level l,int ax,int ay,int az,int bx,int by,int bz,java.util.function.Consumer<BlockEntity> c){for(BlockEntity be:new java.util.ArrayList<>(stub.World.of(l).bes.values())){BlockPos p=be.getBlockPos();if(p.getX()>=ax&&p.getX()<=bx&&p.getY()>=ay&&p.getY()<=by&&p.getZ()>=az&&p.getZ()<=bz)c.accept(be);}} }""",
    "com/yourname/radaraddon/IffRegistry.java": """package com.yourname.radaraddon; public class IffRegistry { public static final java.util.Map<Long,Integer> CODES=new java.util.HashMap<>(); public static int get(net.minecraft.server.level.ServerLevel l,long s){return CODES.getOrDefault(s,0);} }""",
    "com/yourname/radaraddon/arena/TaovAiBridge.java": """package com.yourname.radaraddon.arena; public class TaovAiBridge { public static final java.util.Set<Long> POOLED=new java.util.HashSet<>(); public static boolean pooled(long id){return POOLED.contains(id);} }""",
    "com/yourname/radaraddon/ai/AiInfoName.java": """package com.yourname.radaraddon.ai; public class AiInfoName { public static String of(Object s){return s instanceof stub.StubShip h&&h.taov!=null?h.taov:"";} }""",
    "com/yourname/radaraddon/compat/taov/TaovAllyIff.java": """package com.yourname.radaraddon.compat.taov; import java.util.*;
public class TaovAllyIff { public static final Set<Long> ALLY=new HashSet<>(), PLAYER_SIDE=new HashSet<>();
 public static boolean isSameTeamOrAlly(net.minecraft.server.level.ServerLevel l,long a,long b){return ALLY.contains(b);} public static boolean isPlayerSideAi(net.minecraft.server.level.ServerLevel l,long b){return PLAYER_SIDE.contains(b);} }""",
    "com/yourname/radaraddon/compat/taov/TaovBuoyancyProbe.java": """package com.yourname.radaraddon.compat.taov; public class TaovBuoyancyProbe { public static final java.util.Set<Long> TAOV=new java.util.HashSet<>(); public static boolean taovBuoyant(Object s){return s instanceof stub.StubShip h&&TAOV.contains(h.id);} }""",
    "com/yourname/radaraddon/compat/taov/TaovAirFlightBridge.java": """package com.yourname.radaraddon.compat.taov; public class TaovAirFlightBridge { public static String worldKey(net.minecraft.server.level.ServerLevel l){return l.key;} }""",
    "com/yourname/radaraddon/campaign/CampaignUnit.java": """package com.yourname.radaraddon.campaign; public class CampaignUnit { public boolean dead; public boolean alive(){return !dead;} }""",
    "com/yourname/radaraddon/campaign/CampaignRuntime.java": """package com.yourname.radaraddon.campaign; public class CampaignRuntime { public static final java.util.Map<Long,CampaignUnit> UNITS=new java.util.HashMap<>(); public static CampaignUnit unit(net.minecraft.server.level.ServerLevel l,long id){return UNITS.get(id);} }""",
    "com/yourname/radaraddon/campaign/CampaignPlayerShip.java": """package com.yourname.radaraddon.campaign; public class CampaignPlayerShip { public static long of(net.minecraft.server.level.ServerPlayer p){return p.aboard;} }""",
    "com/yourname/radaraddon/campaign/CampaignAiPilots.java": """package com.yourname.radaraddon.campaign; import net.minecraft.server.level.*;
public class CampaignAiPilots { public static int letGo; public static boolean legalShip(ServerLevel l,long s,long t){return false;} public static boolean legalPlayer(ServerLevel l,long s,ServerPlayer p){return false;}
 public static String zone(long s){return null;} public static void letGo(long s){letGo++;} public static void release(ServerLevel l,long s,Object ship,String w){} }""",
    "com/yourname/radaraddon/campaign/CampaignGepardGun.java": """package com.yourname.radaraddon.campaign; public class CampaignGepardGun { public static boolean friendlyInLine(net.minecraft.server.level.ServerLevel l,net.minecraft.world.phys.Vec3 m,net.minecraft.world.phys.Vec3 a,long t){return false;} }""",
    "com/yourname/radaraddon/ai/tac/GaDriver.java": """package com.yourname.radaraddon.ai.tac; public class GaDriver { public static double groundAt(net.minecraft.server.level.ServerLevel l,double x,double z){return 62;} }""",
    "com/yourname/radaraddon/firecontrol/FireControlPrediction.java": """package com.yourname.radaraddon.firecontrol; public class FireControlPrediction { public static final int FC_DUAL_LIFE_TICKS = 1200; }""",
    "com/yourname/radaraddon/firecontrol/MunitionProbe.java": """package com.yourname.radaraddon.firecontrol;
public class MunitionProbe { public static MunitionLoadout probeFromPoce(net.minecraft.core.BlockPos p,rbasamoyai.createbigcannons.cannon_control.contraption.PitchOrientedContraptionEntity e){return e==null?null:e.load;}
 public static boolean isVacant(MunitionLoadout l){return l==null||l.label()==null||l.label().contains("空膛")||l.label().contains("非大口径");} }""",
    "com/yourname/radaraddon/ordnance/OrdinanceTelNestOps.java": """package com.yourname.radaraddon.ordnance; import com.simibubi.create.content.contraptions.AbstractContraptionEntity; import java.util.*;
public class OrdinanceTelNestOps { public static List<AbstractContraptionEntity> tree(AbstractContraptionEntity top){List<AbstractContraptionEntity> out=new ArrayList<>();if(top!=null)out.add(top);return out;} }""",
    "com/yourname/radaraddon/ordnance/OrdinanceTelBlockEntity.java": """package com.yourname.radaraddon.ordnance;
import net.minecraft.core.*; import net.minecraft.world.item.ItemStack; import rbasamoyai.createbigcannons.cannon_control.cannon_mount.CannonMountInterfaceBlockEntity; import rbasamoyai.createbigcannons.cannon_control.contraption.PitchOrientedContraptionEntity;
public class OrdinanceTelBlockEntity extends net.minecraft.world.level.block.entity.BlockEntity implements com.verr1.taov.mixinduck.ICannonAccess {
 public boolean yawAxis=true; public float yaw,pitch,tYaw,tPitch; public int shots; public com.simibubi.create.content.contraptions.AbstractContraptionEntity moved; public static final float SLEW=10;
 public OrdinanceTelBlockEntity(BlockPos p){super(null,p,null);}
 public boolean yawAxis(){return yawAxis;} public com.simibubi.create.content.contraptions.AbstractContraptionEntity moved(){return moved;}
 public void slew(){yaw+=Math.max(-SLEW,Math.min(SLEW,wrap(tYaw-yaw)));pitch+=Math.max(-SLEW,Math.min(SLEW,tPitch-pitch));}
 static float wrap(float a){a%=360;if(a<=-180)a+=360;if(a>180)a-=360;return a;}
 public void taov$setYaw(float v){tYaw=v;} public float taov$getYaw(){return yaw;} public float taov$getPrevYaw(){return yaw;} public void taov$setPitch(float v){tPitch=v;} public float taov$getPitch(){return pitch;} public float taov$getPrevPitch(){return pitch;}
 public void taov$fire(int s,boolean c){if(s>0&&c)shots++;} public void taov$assemble(){} public void taov$disassemble(){} public boolean taov$isAssembled(){return moved!=null;} public Direction taov$getInitialDirection(){return Direction.NORTH;}
 public PitchOrientedContraptionEntity taov$getContraption(){return null;} public boolean taov$isRemoved(){return isRemoved();} public BlockPos taov$getBlockPos(){return getBlockPos();}
 public ItemStack taov$reloadCannon(ItemStack s,boolean sim){return s;} public CannonMountInterfaceBlockEntity taov$getPitchInterface(){return null;} public CannonMountInterfaceBlockEntity taov$getYawInterface(){return null;}
 public Direction taovmod$facing(){return Direction.NORTH;} public double taovmod$offset(){return 0;} public double taov$getReloadTime(){return 5;} public boolean taov$setExtraSpread(float f){return true;} public boolean taov$canAutoControl(){return true;}
 public double taov$getCannonAddedLifetime(){return 400;} public void taov$setAllowFireByRedstone(boolean b){} public boolean taov$getAllowFireByRedstone(){return true;} }""",
    "com/yourname/radaraddon/ai/ship/core/ShipCoreRegistry.java": """package com.yourname.radaraddon.ai.ship.core; public class ShipCoreRegistry { public static final Reg CORE_BE=new Reg(); public static class Reg { public net.minecraft.world.level.block.entity.BlockEntityType<ShipCoreBlockEntity> get(){return null;} } }""",
    "com/yourname/radaraddon/ai/ship/core/ShipCoreBlock.java": """package com.yourname.radaraddon.ai.ship.core; public class ShipCoreBlock extends net.minecraft.world.level.block.Block { public static final ShipCoreBlock INSTANCE=new ShipCoreBlock(); }""",
    "com/yourname/radaraddon/compat/taov/TaovPilotOwner.java": """package com.yourname.radaraddon.compat.taov; public enum TaovPilotOwner { SHIP }""",
    "com/yourname/radaraddon/compat/taov/TaovHelmBridge.java": """package com.yourname.radaraddon.compat.taov; import net.minecraft.server.level.ServerLevel;
public class TaovHelmBridge { public static final java.util.Set<Long> HELM=new java.util.HashSet<>(); public static int drives, releases;
 public static double[] probe(ServerLevel l,Object ship){return ship instanceof stub.StubShip s&&HELM.contains(s.id)?new double[]{0,0,1}:null;}
 public static boolean drive(ServerLevel l,Object ship,TaovPilotOwner o,double thrust,double pivot){drives++;stub.StubShip s=(stub.StubShip)ship;s.thrust=thrust;s.pivot=pivot;s.taovHelmWrites++;return true;}
 public static boolean release(ServerLevel l,Object ship,TaovPilotOwner o){releases++;return true;} }""",
    "com/yourname/radaraddon/vs2/VsHelmInducer.java": """package com.yourname.radaraddon.vs2;
public class VsHelmInducer { public final stub.StubShip ship; VsHelmInducer(stub.StubShip s){ship=s;}
 public void command(double thrust,double pivot,double fx,double fy,double fz,double a,double b,double c,double d){ship.thrust=thrust;ship.pivot=pivot;ship.helmWrites++;}
 public void buoyancy(double sub,double draft,boolean yield){ship.buoySub=sub;ship.buoyDraft=draft;ship.buoyTaov=yield;ship.buoyWrites++;}
 public void stop(){ship.released++;} public double buoyantFactor(){return 1;} }""",
    "com/yourname/radaraddon/ai/ship/ShipNav.java": """package com.yourname.radaraddon.ai.ship; import com.yourname.radaraddon.ai.ship.nav.*; import net.minecraft.server.level.ServerLevel; import java.util.*;
public final class ShipNav { public static final ShipNavBudget BUDGET=new ShipNavBudget(512,4000); private static final Map<String,ShipNavMap> MAPS=new HashMap<>();
 static ShipNavMap map(ServerLevel l){return MAPS.computeIfAbsent(l.key,k->new ShipNavMap(new stub.Deep(),63));}
 static List<ShipNavContact> contacts(ServerLevel l,long sid,double x,double z,List<Long> fleet){List<ShipNavContact> out=new ArrayList<>();for(stub.StubShip s:stub.World.of(l).ships.values()){if(s.id==sid||Math.hypot(s.pos.x-x,s.pos.z-z)>800)continue;boolean m=fleet!=null&&fleet.contains(s.id);out.add(new ShipNavContact().set(s.id,s.pos.x,s.pos.z,s.vel.x,s.vel.z,20,m||ShipDriver.flies(s.id),m));}return out;} }""",
    "com/yourname/radaraddon/ai/ship/ShipWeapons.java": """package com.yourname.radaraddon.ai.ship; import net.minecraft.server.level.ServerLevel; import net.minecraft.world.phys.*; import net.minecraft.core.BlockPos;
final class ShipWeapons { static int virtualGun, missiles; static String gun(ServerLevel l,AABB h,Vec3 v,ShipTarget t,ShipLoadout lo,long src,int n){virtualGun++;return null;}
 static int missiles(ServerLevel l,AABB h,BlockPos r,long sid,long t,String round,int n){missiles+=n;return n;} }""",
    "com/yourname/radaraddon/ai/ship/ShipDepth.java": """package com.yourname.radaraddon.ai.ship; final class ShipDepth { static void clear(){} }""",
    # ---------------- the stub world ----------------
    "stub/Deep.java": """package stub; public class Deep implements com.yourname.radaraddon.ai.ship.nav.ShipDepthSource { public double floorY(int x,int z){return 23;} }""",
    "stub/StubShip.java": """package stub; import net.minecraft.world.phys.*;
public class StubShip { public double buoySub=Double.NaN,buoyDraft; public boolean buoyTaov; public int buoyWrites,taovHelmWrites; private com.yourname.radaraddon.vs2.VsHelmInducer ind; public com.yourname.radaraddon.vs2.VsHelmInducer inducer(){if(ind==null)ind=stub.Inducers.make(this);return ind;} public final long id; public final net.minecraft.world.level.Level level; public Vec3 pos, vel=Vec3.ZERO; public AABB yard; public String taov; public double thrust,pivot; public int helmWrites,released;
 public StubShip(long id,net.minecraft.world.level.Level l,Vec3 pos,AABB yard){this.id=id;level=l;this.pos=pos;this.yard=yard;}
 public Vec3 toWorld(Vec3 local){return local.subtract(yard.getCenter()).add(pos);}
 public AABB worldBox(){Vec3 h=new Vec3(yard.getXsize()/2,yard.getYsize()/2,yard.getZsize()/2);return new AABB(pos.subtract(h),pos.add(h));}
 public boolean holds(net.minecraft.core.BlockPos p){return p.getX()>=yard.minX&&p.getX()<=yard.maxX&&p.getY()>=yard.minY&&p.getY()<=yard.maxY&&p.getZ()>=yard.minZ&&p.getZ()<=yard.maxZ;} }""",
    "stub/World.java": """package stub; import java.util.*; import net.minecraft.core.*; import net.minecraft.world.level.block.state.BlockState;
public class World { private static final Map<net.minecraft.world.level.Level,World> ALL=new HashMap<>(); public static World of(net.minecraft.world.level.Level l){return ALL.computeIfAbsent(l,k->new World());}
 public final Map<Long,StubShip> ships=new TreeMap<>(); public final Map<BlockPos,net.minecraft.world.level.block.entity.BlockEntity> bes=new HashMap<>(); public final Map<BlockPos,BlockState> states=new HashMap<>(); public final List<net.minecraft.world.entity.Entity> entities=new ArrayList<>();
 public StubShip shipAt(BlockPos p){for(StubShip s:ships.values())if(s.holds(p))return s;return null;} public BlockState state(BlockPos p){BlockState s=states.get(p);return s==null?new BlockState(null,Direction.NORTH):s;} }""",
    "stub/StubMount.java": """package stub; import net.minecraft.core.*; import net.minecraft.world.item.ItemStack; import rbasamoyai.createbigcannons.cannon_control.cannon_mount.*; import rbasamoyai.createbigcannons.cannon_control.contraption.PitchOrientedContraptionEntity;
public class StubMount extends CannonMountBlockEntity implements com.verr1.taov.mixinduck.ICannonAccess {
 public float yaw,pitch; public int shots; public final java.util.List<Long> shotTicks=new java.util.ArrayList<>(); public PitchOrientedContraptionEntity poce; public final Direction dir; public final CannonMountInterfaceBlockEntity yawIf=new CannonMountInterfaceBlockEntity(this,true), pitchIf=new CannonMountInterfaceBlockEntity(this,false); public static long NOW; public float lastCmdYaw=Float.NaN,lastCmdPitch=Float.NaN;
 public StubMount(BlockPos p,Direction d){super(p);dir=d;}
 /** CBC's drive, as the TAOV law expects it: speed = -R*err/S, so the angle moves against the sign of the speed (pitch with the mount's sign). */
 public void integrate(boolean y,float s){boolean flag=(dir.getAxisDirection()==Direction.AxisDirection.POSITIVE)==(dir.getAxis()==Direction.Axis.X);float sgn=flag?-1f:1f;if(y)yaw-=s*0.1f;else pitch-=sgn*s*0.1f;}
 public void taov$setYaw(float v){lastCmdYaw=v;} public float taov$getYaw(){return yaw;} public float taov$getPrevYaw(){return yaw;} public void taov$setPitch(float v){lastCmdPitch=v;} public float taov$getPitch(){return pitch;} public float taov$getPrevPitch(){return pitch;}
 public void taov$fire(int s,boolean c){if(s>0&&c){shots++;shotTicks.add(NOW);}} public void taov$assemble(){} public void taov$disassemble(){} public boolean taov$isAssembled(){return poce!=null;} public Direction taov$getInitialDirection(){return dir;}
 public PitchOrientedContraptionEntity taov$getContraption(){return poce;} public boolean taov$isRemoved(){return isRemoved();} public BlockPos taov$getBlockPos(){return getBlockPos();}
 public ItemStack taov$reloadCannon(ItemStack s,boolean sim){return s;} public CannonMountInterfaceBlockEntity taov$getPitchInterface(){return pitchIf;} public CannonMountInterfaceBlockEntity taov$getYawInterface(){return yawIf;}
 public Direction taovmod$facing(){return dir;} public double taovmod$offset(){return 0;} public double taov$getReloadTime(){return 5;} public boolean taov$setExtraSpread(float f){return true;} public boolean taov$canAutoControl(){return poce!=null;}
 public double taov$getCannonAddedLifetime(){return 400;} public void taov$setAllowFireByRedstone(boolean b){} public boolean taov$getAllowFireByRedstone(){return true;} }""",
    "stub/Inducers.java": """package stub; public class Inducers { public static com.yourname.radaraddon.vs2.VsHelmInducer make(StubShip s){try{java.lang.reflect.Constructor<com.yourname.radaraddon.vs2.VsHelmInducer> c=com.yourname.radaraddon.vs2.VsHelmInducer.class.getDeclaredConstructor(StubShip.class);c.setAccessible(true);return c.newInstance(s);}catch(Exception e){throw new RuntimeException(e);}} }""",
    "stub/CannonCompanionBlockEntity.java": """package stub; public class CannonCompanionBlockEntity extends net.minecraft.world.level.block.entity.BlockEntity { public CannonCompanionBlockEntity(net.minecraft.core.BlockPos p){super(null,p,null);} }""",
}

HARNESS = r"""
import com.yourname.radaraddon.ai.ship.*;
import com.yourname.radaraddon.ai.ship.core.*;
import com.yourname.radaraddon.ai.ship.nav.*;
import com.yourname.radaraddon.ai.tac.TacV;
import com.yourname.radaraddon.firecontrol.*;
import com.yourname.radaraddon.menu.ShipCoreData;
import com.yourname.radaraddon.network.ShipCoreCommandPacket;
import net.minecraft.core.*;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.*;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.*;
import net.minecraftforge.event.TickEvent;
import rbasamoyai.createbigcannons.cannon_control.contraption.*;
import stub.*;
import java.util.*;

public class ShipAiPlayerSim {
  static final Map<String, Object> R = new LinkedHashMap<>();
  static MinecraftServer server; static ServerLevel w; static World world; static long now;
  static final UUID OWNER = UUID.nameUUIDFromBytes("owner".getBytes()), OTHER = UUID.nameUUIDFromBytes("other".getBytes());
  static ServerPlayer owner, other, opPlayer;

  static String num(double v) { return Double.isFinite(v) ? String.format(Locale.ROOT, "%.4f", v) : "null"; }

  static StubShip ship(long id, double x, double z, int yardX, int yardZ) {
    AABB yard = new AABB(yardX, 60, yardZ, yardX + 40, 80, yardZ + 20);
    StubShip s = new StubShip(id, w, new Vec3(x, 63, z), yard); world.ships.put(id, s); return s;
  }
  static ShipCoreBlockEntity core(StubShip s, UUID who) {
    BlockPos p = new BlockPos((int) s.yard.minX + 20, 70, (int) s.yard.minZ + 10);
    ShipCoreBlockEntity be = new ShipCoreBlockEntity(p, null); be.level = w; if (who != null) be.setOwner(who);
    world.bes.put(p, be); world.states.put(p, new BlockState(ShipCoreBlock.INSTANCE, Direction.NORTH)); be.onLoad(); return be;
  }
  static PitchOrientedContraptionEntity loadedCannon(boolean loaded, BlockPos mount) {
    PitchOrientedContraptionEntity poce = new PitchOrientedContraptionEntity(w); poce.contraption = new MountedBigCannonContraption();
    Vec3 muzzle = Vec3.atCenterOf(mount).add(0, 2, 0);
    poce.load = loaded ? new MunitionLoadout(12.0, -0.05, 0.01, false, "CBC药12.00×3 he_shell g=-0.050 drag=0.010", true, mount, VsPhysicsMuzzle(mount), 400)
                       : new MunitionLoadout(12.0, -0.05, 0.01, false, "空膛", false, mount, VsPhysicsMuzzle(mount), 400);
    return poce;
  }
  static Vec3 VsPhysicsMuzzle(BlockPos mount) { return com.yourname.radaraddon.vs2.VsShipCache.getBlockWorldPos(w, mount).add(0, 2, 0); }
  static StubMount mount(StubShip s, int dx, boolean loaded, boolean companion) {
    BlockPos p = new BlockPos((int) s.yard.minX + dx, 70, (int) s.yard.minZ + 5);
    StubMount m = new StubMount(p, Direction.NORTH); m.level = w; m.poce = loadedCannon(loaded, p); world.bes.put(p, m);
    if (companion) { BlockPos c = p.relative(Direction.EAST); CannonCompanionBlockEntity cc = new CannonCompanionBlockEntity(c); cc.level = w; world.bes.put(c, cc); }
    return m;
  }
  static com.yourname.radaraddon.ordnance.OrdinanceTelBlockEntity tel(StubShip s, int dx, boolean primary) {
    BlockPos p = new BlockPos((int) s.yard.minX + dx, 70, (int) s.yard.minZ + 15);
    com.yourname.radaraddon.ordnance.OrdinanceTelBlockEntity t = new com.yourname.radaraddon.ordnance.OrdinanceTelBlockEntity(p); t.level = w; t.yawAxis = primary;
    com.simibubi.create.content.contraptions.AbstractContraptionEntity moved = new com.simibubi.create.content.contraptions.AbstractContraptionEntity(w);
    moved.passengers.add(loadedCannon(true, p)); t.moved = moved; world.bes.put(p, t); return t;
  }
  static void tick(int n, Runnable each) {
    for (int i = 0; i < n; i++) {
      now++; w.time = now; StubMount.NOW = now; ShipNav.BUDGET.beginTick();
      ShipDriver.onLevelTick(new TickEvent.LevelTickEvent(TickEvent.Phase.END, w));
      for (StubShip s : world.ships.values()) s.pos = s.pos.add(s.vel.scale(1 / 20.0));
      for (Object be : world.bes.values()) if (be instanceof com.yourname.radaraddon.ordnance.OrdinanceTelBlockEntity t) t.slew();
      if (each != null) each.run();
    }
  }

  public static void main(String[] a) {
    server = new MinecraftServer(); net.minecraftforge.server.ServerLifecycleHooks.CURRENT = server;
    w = new ServerLevel("overworld", server); server.levels.add(w); world = World.of(w);
    owner = new ServerPlayer(w, OWNER); owner.pos = new Vec3(60, 63, 0); w.players.add(owner);
    other = new ServerPlayer(w, OTHER); other.pos = new Vec3(-20000, 63, -20000); w.players.add(other);
    opPlayer = new ServerPlayer(w, UUID.nameUUIDFromBytes("op".getBytes())); opPlayer.op = true; opPlayer.pos = new Vec3(20000, 63, 0); w.players.add(opPlayer);
    com.yourname.radaraddon.IffRegistry.CODES.put(1L, 5678); com.yourname.radaraddon.IffRegistry.CODES.put(5L, 1234); com.yourname.radaraddon.IffRegistry.CODES.put(6L, 5678);

    // hulls: 1 = the owner's AI ship; 2 = a hull without a core (must never be touched); 3 = a campaign hull with a core; 4 = a TAOV AI hull with a core
    StubShip s1 = ship(1, 0, 0, 10000, 10000); ShipCoreBlockEntity c1 = core(s1, OWNER);
    StubShip s2 = ship(2, 300, -300, 20000, 20000); StubMount g2 = mount(s2, 10, true, false);
    StubShip s3 = ship(3, -9000, 300, 30000, 30000); core(s3, OWNER); com.yourname.radaraddon.campaign.CampaignRuntime.UNITS.put(3L, new com.yourname.radaraddon.campaign.CampaignUnit());
    StubShip s4 = ship(4, 9000, -300, 40000, 40000); s4.taov = "noxes"; core(s4, OWNER); com.yourname.radaraddon.arena.TaovAiBridge.POOLED.add(4L);
    StubShip s13 = ship(13, 9000, -600, 130000, 130000); s13.taov = "xgetl"; core(s13, OWNER); // built from a TAOV blueprint, not pooled: the owner's
    StubShip s8 = ship(8, 500, 500, 80000, 80000); core(s8, null); // a core without an owner: not taken
    StubShip s10 = ship(10, 9000, 9000, 100000, 100000); core(s10, OWNER); // a sister core of the same owner, far away
    StubMount g1 = mount(s1, 10, true, false), gT = mount(s1, 20, true, true), gE = mount(s1, 30, false, false);
    com.yourname.radaraddon.ordnance.OrdinanceTelBlockEntity t1 = tel(s1, 5, true), tNest = tel(s1, 35, false);

    tick(45, null);
    R.put("flies13", ShipDriver.flies(13)); R.put("flies1", ShipDriver.flies(1)); R.put("flies2", ShipDriver.flies(2)); R.put("flies3", ShipDriver.flies(3)); R.put("flies4", ShipDriver.flies(4)); R.put("flies8", ShipDriver.flies(8));
    ShipPilot p1 = ShipDriver.pilot(1);
    R.put("owner1", p1 != null && OWNER.equals(p1.owner)); R.put("order1", p1 == null ? "-" : p1.order().name());
    R.put("centreSet", c1.centreSet()); R.put("status1", ShipDriver.ownedStatus(w, 1, c1)); R.put("status3", ShipDriver.ownedStatus(w, 3, (ShipCoreBlockEntity) world.bes.get(new BlockPos(30020, 70, 30010))));
    R.put("status4", ShipDriver.ownedStatus(w, 4, (ShipCoreBlockEntity) world.bes.get(new BlockPos(40020, 70, 40010)))); R.put("status8", ShipDriver.ownedStatus(w, 8, (ShipCoreBlockEntity) world.bes.get(new BlockPos(80020, 70, 80010))));
    R.put("gunsFound", p1 == null ? -1 : p1.guns().total);
    List<String> kinds = new ArrayList<>(); if (p1 != null) for (ShipGunAccess g : p1.guns().list()) kinds.add(g.kindLabel() + "@" + g.pos.getX());
    R.put("gunKinds", kinds);
    R.put("noTargetIdle", p1 == null ? "-" : p1.guns().why);
    // no hostile yet: nobody shot, interfaces never driven, the hull with no core untouched
    R.put("shotsIdle", g1.shots + gT.shots + gE.shots + t1.shots);

    // 5: a hostile hull (IFF 1234 vs our 5678) 1000 m north crossing east at 10 m/s; the hull itself sails south at 5 m/s (gun velocity units)
    StubShip s5 = ship(5, 0, 1000, 50000, 50000); s5.vel = new Vec3(10, 0, 0); s1.vel = new Vec3(0, 0, 5);
    tick(120, null);
    R.put("target5", p1.targetKind() == 1 && Math.abs(p1.targetDist() - s5.pos.distanceTo(s1.pos)) < 30);
    R.put("shots1", g1.shots); R.put("shotsT", gT.shots); R.put("shotsE", gE.shots); R.put("shotsTel", t1.shots); R.put("shotsNest", tNest.shots);
    R.put("shots2", g2.shots); R.put("drive2", g2.yawIf.writes + g2.pitchIf.writes); R.put("helm2", s2.helmWrites);
    // the units of the solution: the gun's command vs the real solver fed the right units (hull velocity in blocks/tick, target in m/s)
    ShipGunAccess ga = null; for (ShipGunAccess g : p1.guns().list()) if (g.pos.equals(g1.getBlockPos())) ga = g;
    Vec3 muzzle = ga.muzzle(w);
    FireControlSolution want = FireControlSolver.solveCbc(muzzle, s1.vel.scale(1 / 20.0), s5.pos, s5.vel, 12.0, -0.05, 0.01, false, 400);
    FireControlSolution wrongGunVel = FireControlSolver.solveCbc(muzzle, s1.vel, s5.pos, s5.vel, 12.0, -0.05, 0.01, false, 400);
    FireControlSolution wrongLead = FireControlSolver.solveCbc(muzzle, s1.vel.scale(1 / 20.0), s5.pos, s5.vel.scale(1 / 20.0), 12.0, -0.05, 0.01, false, 400);
    Vec3 d = FireControlSolver.aimDirection(want.yawDeg(), want.pitchDeg());
    double wantYaw = ShipGunMath.yawDeg(d.x, d.z), wantPitch = ShipGunMath.pitchDeg(d.x, d.y, d.z);
    Vec3 d2 = FireControlSolver.aimDirection(wrongGunVel.yawDeg(), wrongGunVel.pitchDeg());
    Vec3 d3 = FireControlSolver.aimDirection(wrongLead.yawDeg(), wrongLead.pitchDeg());
    R.put("cmdYaw", num(ga.cmdYaw())); R.put("cmdPitch", num(ga.cmdPitch())); R.put("wantYaw", num(wantYaw)); R.put("wantPitch", num(wantPitch));
    R.put("wrongVelPitch", num(ShipGunMath.pitchDeg(d2.x, d2.y, d2.z))); R.put("wrongLeadYaw", num(ShipGunMath.yawDeg(d3.x, d3.z)));
    R.put("bearingYaw", num(ShipGunMath.yawDeg(s5.pos.x - muzzle.x, s5.pos.z - muzzle.z)));
    R.put("onTarget1", ga.onTarget() && ga.firedUnlaid == 0 && g1.shots > 0);
    List<Long> gaps = new ArrayList<>(); for (int i = 1; i < g1.shotTicks.size(); i++) gaps.add(g1.shotTicks.get(i) - g1.shotTicks.get(i - 1)); R.put("gaps1", gaps);
    R.put("mode1", p1.cmd == null ? "-" : p1.cmd.mode.name());

    // a friend (same IFF) 500 m north, right in the line: hold
    int before = g1.shots + gT.shots + t1.shots;
    Vec3 mid = muzzle.add(want.leadTarget()).scale(0.5);
    StubShip s6 = ship(6, mid.x, mid.z, 60000, 60000); s6.vel = s1.vel.add(s5.vel.scale(0.5));
    tick(60, null); R.put("friendHeld", g1.shots + gT.shots + t1.shots - before); R.put("friendWhy", ga.why);
    world.ships.remove(6L); tick(130, null); R.put("friendGoneShots", g1.shots + gT.shots + t1.shots - before);

    // rules of engagement: HOLD_FIRE idles the guns; RETURN_FIRE waits to be fired upon
    c1.setRoe(ShipRoe.HOLD_FIRE); tick(5, null); int w0 = g1.yawIf.nonzero; before = g1.shots + gT.shots + t1.shots;
    tick(100, null); R.put("holdFireShots", g1.shots + gT.shots + t1.shots - before); R.put("holdFireDrive", g1.yawIf.nonzero - w0); R.put("holdFireMay", p1.mayFire()); R.put("holdFireMode", p1.cmd.mode.name());
    c1.setRoe(ShipRoe.RETURN_FIRE); tick(100, null); R.put("returnFireQuiet", g1.shots + gT.shots + t1.shots - before);
    ShipAttackLog.attacked(1, 5, now); tick(60, null); R.put("returnFireShots", g1.shots + gT.shots + t1.shots - before); R.put("returnFireTarget", p1.targetKind());
    c1.setRoe(ShipRoe.FREE);

    // incoming fire detection: a projectile from hull 5 closing on hull 1
    net.minecraft.world.entity.projectile.Projectile shell = new net.minecraft.world.entity.projectile.Projectile(w);
    shell.pos = s1.pos.add(0, 2, 30); shell.vel = new Vec3(0, 0, -5); shell.getPersistentData().putLong("ShipAiFrom", 5L); world.entities.add(shell);
    ShipAttackLog.forgetAll(); tick(12, null); R.put("incomingSeen", ShipAttackLog.attackedBy(1, 5, now)); world.entities.clear();

    // a hull with no IFF code (a player's own ship, no campaign, no TAOV): not a target unless the owner says so
    world.ships.remove(5L); tick(40, null);
    StubShip s7 = ship(7, 0, 900, 70000, 70000);
    tick(40, null); R.put("unsetIgnored", p1.targetKind()); c1.setEngageUnset(true); tick(40, null); R.put("unsetEngaged", p1.targetKind()); c1.setEngageUnset(false); world.ships.remove(7L);

    // orders through the pilot: HOLD stops the helm, GOTO routes, FOLLOW takes a slot behind the owner's hull
    c1.setOrder(ShipOrder.HOLD); tick(40, null); R.put("holdThrust", num(s1.thrust)); R.put("holdMode", p1.cmd.mode.name());
    c1.setGoal(3000, 0); c1.setOrder(ShipOrder.GOTO); tick(40, null); R.put("gotoMode", p1.cmd.mode.name()); R.put("gotoThrust", num(s1.thrust));
    StubShip s9 = ship(9, 0, -400, 90000, 90000); s9.vel = new Vec3(0, 0, 8); owner.aboard = 9;
    c1.setOrder(ShipOrder.FOLLOW); tick(60, null); R.put("followMode", p1.cmd.mode.name()); R.put("followLead", p1.describe().contains("护航#1")); owner.aboard = 0; world.ships.remove(9L);

    // the screen's numbers and the owner-only commands
    ShipCoreData data = new ShipCoreData(w, c1, owner);
    c1.setGoal(-123456, 654321); R.put("goalX", (data.get(ShipCoreData.GOAL_X_HI) << 16) | (data.get(ShipCoreData.GOAL_X_LO) & 0xFFFF)); R.put("goalZ", (data.get(ShipCoreData.GOAL_Z_HI) << 16) | (data.get(ShipCoreData.GOAL_Z_LO) & 0xFFFF));
    R.put("mayEditOwner", data.get(ShipCoreData.MAY_EDIT)); R.put("mayEditOther", new ShipCoreData(w, c1, other).get(ShipCoreData.MAY_EDIT)); R.put("mayEditOp", new ShipCoreData(w, c1, opPlayer).get(ShipCoreData.MAY_EDIT));
    R.put("flownSlot", data.get(ShipCoreData.FLOWN)); R.put("gunsSlot", data.get(ShipCoreData.GUNS));
    ShipCoreCommandPacket pk = new ShipCoreCommandPacket(c1.getBlockPos(), ShipCoreCommandPacket.F_RADIUS, 1500, 0, 0);
    R.put("otherRefused", !ShipCoreCommandPacket.apply(pk, other) && c1.radius() != 1500);
    R.put("ownerApplied", ShipCoreCommandPacket.apply(pk, owner) && c1.radius() == 1500);
    R.put("opApplied", ShipCoreCommandPacket.apply(new ShipCoreCommandPacket(c1.getBlockPos(), ShipCoreCommandPacket.F_RADIUS, 900, 0, 0), opPlayer) && c1.radius() == 900);
    R.put("radiusClamped", ShipCoreCommandPacket.apply(new ShipCoreCommandPacket(c1.getBlockPos(), ShipCoreCommandPacket.F_RADIUS, 5, 0, 0), owner) && c1.radius() == ShipCoreBlockEntity.RADIUS_MIN);
    ShipCoreBlockEntity c8 = (ShipCoreBlockEntity) world.bes.get(new BlockPos(80020, 70, 80010));
    R.put("claimOther", ShipCoreCommandPacket.apply(new ShipCoreCommandPacket(c8.getBlockPos(), ShipCoreCommandPacket.F_CLAIM, 0, 0, 0), other) && OTHER.equals(c8.owner()));
    R.put("claimTaken", !ShipCoreCommandPacket.apply(new ShipCoreCommandPacket(c8.getBlockPos(), ShipCoreCommandPacket.F_CLAIM, 0, 0, 0), owner) && OTHER.equals(c8.owner()));
    net.minecraft.nbt.CompoundTag saved = c1.save(); ShipCoreBlockEntity re = new ShipCoreBlockEntity(c1.getBlockPos(), null); re.load(saved);
    R.put("nbtRoundTrip", OWNER.equals(re.owner()) && re.order() == c1.order() && re.roe() == c1.roe() && re.radius() == c1.radius() && re.goalX() == -123456 && re.centreSet() == c1.centreSet());
    R.put("nbtKeys", saved.contains("ShipAiOwner") && saved.contains("ShipAiOrder") && saved.contains("ShipAiRoe") && saved.contains("ShipAiRadius") && saved.contains("ShipAiOn"));

    // switch the core off: the hull is handed back; on again: taken again
    int rel = s1.released; c1.setOn(false); tick(5, null); R.put("offReleased", !ShipDriver.flies(1) && s1.released > rel); R.put("offStatus", ShipDriver.ownedStatus(w, 1, c1));
    c1.setOn(true); tick(45, null); R.put("onAgain", ShipDriver.flies(1));

    // the IFF matrix, straight from the world facts
    List<String> iff = new ArrayList<>();
    StubShip s5b = ship(5, 0, 1000, 50000, 50000);
    iff.add("self=" + ShipIff.judgeShip(w, 1, OWNER, false, 1));
    iff.add("code=" + ShipIff.judgeShip(w, 1, OWNER, false, 5));
    com.yourname.radaraddon.IffRegistry.CODES.put(5L, 5678); iff.add("same=" + ShipIff.judgeShip(w, 1, OWNER, false, 5)); com.yourname.radaraddon.IffRegistry.CODES.put(5L, 1234);
    StubShip s11 = ship(11, 9000, 1000, 110000, 110000); com.yourname.radaraddon.campaign.CampaignRuntime.UNITS.put(11L, new com.yourname.radaraddon.campaign.CampaignUnit());
    StubShip s12 = ship(12, 9000, 2000, 120000, 120000); s12.taov = "xgetl";
    iff.add("campaign=" + ShipIff.judgeShip(w, 1, OWNER, false, 11));
    iff.add("taov=" + ShipIff.judgeShip(w, 1, OWNER, false, 12));
    com.yourname.radaraddon.compat.taov.TaovAllyIff.ALLY.add(12L); iff.add("taovAlly=" + ShipIff.judgeShip(w, 1, OWNER, false, 12)); com.yourname.radaraddon.compat.taov.TaovAllyIff.ALLY.remove(12L);
    iff.add("sisterCampaign=" + ShipIff.judgeShip(w, 1, OWNER, false, 3));
    iff.add("unset=" + ShipIff.judgeShip(w, 1, OWNER, false, 2)); iff.add("unsetOn=" + ShipIff.judgeShip(w, 1, OWNER, true, 2));
    iff.add("sister=" + ShipIff.judgeShip(w, 1, OWNER, true, 10).name() + "/" + ShipIff.judgeShip(w, 1, OTHER, true, 10));
    owner.aboard = 2; iff.add("ownerShip=" + ShipIff.judgeShip(w, 1, OWNER, true, 2)); owner.aboard = 0;
    ShipAttackLog.attacked(1, 2, now); iff.add("attacker=" + ShipIff.judgeShip(w, 1, OWNER, false, 2)); ShipAttackLog.forgetAll();
    iff.add("ownerFoot=" + ShipIff.judgePlayer(w, 1, OWNER, true, owner)); iff.add("foot=" + ShipIff.judgePlayer(w, 1, OWNER, false, other) + "/" + ShipIff.judgePlayer(w, 1, OWNER, true, other));
    other.spectator = true; iff.add("spectator=" + ShipIff.judgePlayer(w, 1, OWNER, true, other)); other.spectator = false;
    R.put("iff", iff);
    R.put("mayFire", ShipIffRule.mayFire(ShipRoe.FREE, false) + "/" + ShipIffRule.mayFire(ShipRoe.RETURN_FIRE, false) + "/" + ShipIffRule.mayFire(ShipRoe.RETURN_FIRE, true) + "/" + ShipIffRule.mayFire(ShipRoe.HOLD_FIRE, true));
    double[] loc = ShipGunMath.toLocal(new double[]{0, Math.sin(Math.PI / 4), 0, Math.cos(Math.PI / 4)}, 1, 0, 0); // a hull yawed 90 deg about +Y: world +X is ship -Z... (q rotates ship->world)
    R.put("toLocal", num(loc[0]) + "," + num(loc[1]) + "," + num(loc[2]));
    R.put("yawDeg", num(ShipGunMath.yawDeg(-1, 0)) + "/" + num(ShipGunMath.yawDeg(0, 1)) + "/" + num(ShipGunMath.pitchDeg(0, 1, 1)));

    // SH-4 buoyancy: a flown hull with a core gets its draft measured and handed to the helm's buoyancy every tick; the core's draft setting is the target
    R.put("buoyWrites1", s1.buoyWrites > 0); R.put("buoySub1", num(s1.buoySub)); R.put("buoyDraft1", num(s1.buoyDraft)); R.put("buoyTaov1", s1.buoyTaov);
    c1.setDraft(70); tick(3, null); R.put("buoyDraftSet", num(s1.buoyDraft));
    R.put("buoyWrites2", s2.buoyWrites);
    com.yourname.radaraddon.compat.taov.TaovBuoyancyProbe.TAOV.add(1L); tick(205, null); R.put("buoyTaovYield", s1.buoyTaov); com.yourname.radaraddon.compat.taov.TaovBuoyancyProbe.TAOV.remove(1L);
    StubShip s14 = ship(14, 9000, 3000, 140000, 140000); core(s14, OWNER); com.yourname.radaraddon.compat.taov.TaovHelmBridge.HELM.add(14L);
    tick(45, null); R.put("flies14", ShipDriver.flies(14)); R.put("taovHelmDrive14", s14.taovHelmWrites > 0 && s14.helmWrites == 0); R.put("taovHelmYield14", s14.buoyTaov);
    R.put("subFormula", num(ShipBuoyancyLaw.submersion(58, 68, 63)) + "/" + num(ShipBuoyancyLaw.submersion(70, 80, 63)) + "/" + num(ShipBuoyancyLaw.submersion(40, 50, 63)));
    buoyancySim();
    orders();
    StringBuilder b = new StringBuilder("{");
    boolean first = true;
    for (Map.Entry<String, Object> e : R.entrySet()) {
      if (!first) b.append(","); first = false;
      Object v = e.getValue(); b.append("\"").append(e.getKey()).append("\":");
      if (v instanceof String s && !s.matches("-?[0-9.]+|null")) b.append("\"").append(s).append("\"");
      else if (v instanceof List<?> l) { b.append("["); for (int i = 0; i < l.size(); i++) { if (i > 0) b.append(","); b.append("\"").append(l.get(i)).append("\""); } b.append("]"); }
      else b.append(v);
    }
    System.out.println(b.append("}"));
  }

  /** The buoyancy law against a model of VS's buoyancy (force = factor x submerged fraction, scaled so factor 1 balances gravity at the hull's natural draft). */
  static void buoyancySim() {
    List<String> rows = new ArrayList<>();
    for (double natural : new double[]{2.5, 1.2, 0.3}) for (double target : new double[]{0.45, 0.7}) {
      double H = 10, sea = 63, minY = sea - 0.2 * H, vy = 0, factor = ShipBuoyancyLaw.FACTOR_START, dt = 1.0 / 60, g = 9.8, nat = natural;
      double settle = -1, errLate = 0, errAfterMass = 0, maxF = 0;
      for (int k = 0; k < 180 * 60; k++) {
        if (k == 100 * 60) nat = natural * 1.5; // the hull gets 50 % heavier (damage flooding, cargo)
        double sub = ShipBuoyancyLaw.submersion(minY, minY + H, sea);
        factor = ShipBuoyancyLaw.step(factor, sub, target, dt);
        double cmd = ShipBuoyancyLaw.command(factor, vy); maxF = Math.max(maxF, cmd);
        double acc = g * cmd * Math.min(sub, 1.0) / nat - g + ShipBuoyancyLaw.heaveDamp(vy) - 0.3 * vy;
        vy += acc * dt; minY += vy * dt;
        if (settle < 0 && k > 60 && Math.abs(sub - target) < 0.03 && Math.abs(vy) < 0.05) settle = k / 60.0;
        if (k > 80 * 60 && k < 100 * 60) errLate = Math.max(errLate, Math.abs(sub - target));
        if (k > 170 * 60) errAfterMass = Math.max(errAfterMass, Math.abs(sub - target));
      }
      rows.add(natural + "/" + target + "/" + num(settle) + "/" + num(errLate) + "/" + num(errAfterMass) + "/" + num(maxF));
    }
    R.put("buoySim", rows);
    R.put("buoyClamp", num(ShipBuoyancyLaw.clamp(1e9)) + "/" + num(ShipBuoyancyLaw.clamp(-5)) + "/" + num(ShipBuoyancyLaw.clamp(Double.NaN)) + "/" + num(ShipBuoyancyLaw.clampDraft(5)));
  }

  /** The orders in a closed loop through the real navigation and TAOV's helm law (ShipHelmModel). */
  static void orders() {
    ShipLoadout l = ShipLoadout.of("player");
    ShipNavBudget budget = new ShipNavBudget(512, 4000);
    ShipNavMap map = new ShipNavMap(new Deep(), 63);
    // HOLD from 10 m/s
    ShipHelmModel s = ShipHelmModel.xgetl(); s.vFwd = 10; ShipMemory m = new ShipMemory(); ShipNavDrive nav = new ShipNavDrive(ShipNavDrive.hull(l, 20)); ShipNavState st = new ShipNavState();
    double holdSpeed = 99;
    for (int k = 0; k <= 60 * 20; k++) { budget.beginTick(); ShipPicture p = pic(k, s, l); p.order = ShipOrder.HOLD; ShipCommand c = ShipPlanner.plan(p, m, l); st.set(s.x, s.z, s.heading, s.vFwd, s.wy); ShipNavCommand nc = nav.drive(c, st, new ArrayList<>(), map, budget, null, Double.POSITIVE_INFINITY); s.tick(nc.thrust, nc.pivot); holdSpeed = Math.abs(s.vFwd); }
    R.put("holdSpeed", num(holdSpeed)); R.put("holdModeSim", m.mode.name());
    // GOTO 1500 m east
    s = ShipHelmModel.xgetl(); m = new ShipMemory(); nav = new ShipNavDrive(ShipNavDrive.hull(l, 20)); double arrived = -1; String endMode = "";
    for (int k = 0; k <= 400 * 20; k++) { budget.beginTick(); ShipPicture p = pic(k, s, l); p.order = ShipOrder.GOTO; p.goal = new TacV(1500, 0, 0); ShipCommand c = ShipPlanner.plan(p, m, l); st.set(s.x, s.z, s.heading, s.vFwd, s.wy); ShipNavCommand nc = nav.drive(c, st, new ArrayList<>(), map, budget, null, Double.POSITIVE_INFINITY); s.tick(nc.thrust, nc.pivot); double dd = Math.hypot(s.x - 1500, s.z); if (arrived < 0 && dd < 60) arrived = k / 20.0; endMode = c.mode.name(); }
    R.put("gotoArrived", num(arrived)); R.put("gotoEnd", num(Math.hypot(s.x - 1500, s.z))); R.put("gotoEndMode", endMode);
    // PATROL with a 1000 m radius round (0,0)
    s = ShipHelmModel.xgetl(); s.x = 100; s.z = 0; m = new ShipMemory(); nav = new ShipNavDrive(ShipNavDrive.hull(l, 20)); double far = 0, farLate = 0;
    for (int k = 0; k <= 900 * 20; k++) { budget.beginTick(); ShipPicture p = pic(k, s, l); p.order = ShipOrder.PATROL; p.patrolRadius = 1000; ShipCommand c = ShipPlanner.plan(p, m, l); st.set(s.x, s.z, s.heading, s.vFwd, s.wy); ShipNavCommand nc = nav.drive(c, st, new ArrayList<>(), map, budget, null, Double.POSITIVE_INFINITY); s.tick(nc.thrust, nc.pivot); double r = Math.hypot(s.x, s.z); far = Math.max(far, r); if (k > 300 * 20) farLate = Math.max(farLate, r); }
    R.put("patrolFar", num(far)); R.put("patrolFarLate", num(farLate));
    // FOLLOW an external lead sailing north at 8 m/s, slot 1
    s = ShipHelmModel.xgetl(); s.x = 100; s.z = -300; m = new ShipMemory(); nav = new ShipNavDrive(ShipNavDrive.hull(l, 20)); ShipNavSlot slot = new ShipNavSlot(); List<Double> err = new ArrayList<>();
    double lx = 0, lz = 0;
    for (int k = 0; k <= 400 * 20; k++) { budget.beginTick(); lz += 8 / 20.0; TacV sl = ShipFleet.slot(new TacV(lx, 0, lz), 0, 1); slot.index = 1; slot.x = sl.x; slot.z = sl.z; slot.heading = 0; slot.speed = 8;
      ShipPicture p = pic(k, s, l); p.order = ShipOrder.FOLLOW; p.wing = true; p.slot = new TacV(sl.x, 0, sl.z); ShipCommand c = ShipPlanner.plan(p, m, l); st.set(s.x, s.z, s.heading, s.vFwd, s.wy);
      ShipNavCommand nc = nav.drive(c, st, new ArrayList<>(), map, budget, slot, Double.POSITIVE_INFINITY); s.tick(nc.thrust, nc.pivot); if (k > 200 * 20 && k % 20 == 0) err.add(Math.hypot(sl.x - s.x, sl.z - s.z)); }
    Collections.sort(err); R.put("followMedianErr", num(err.isEmpty() ? 1e9 : err.get(err.size() / 2))); R.put("followModeSim", m.mode.name());
    // HOLD_FIRE through the planner: a target in the band, no shots, no manoeuvre on it
    s = ShipHelmModel.xgetl(); m = new ShipMemory(); int gun = 0, asm = 0; String modeNoFire = "";
    for (int k = 0; k <= 60 * 20; k++) { ShipPicture p = pic(k, s, l); p.hasTarget = true; p.targetShip = true; p.tpos = new TacV(0, 0, 1200); p.asm = 4; p.mayFire = false; ShipCommand c = ShipPlanner.plan(p, m, l); if (c.fireGun) gun++; asm += c.asm; modeNoFire = c.mode.name(); }
    R.put("noFireGun", gun); R.put("noFireAsm", asm); R.put("noFireMode", modeNoFire);
  }

  static ShipPicture pic(int k, ShipHelmModel s, ShipLoadout l) {
    ShipPicture p = new ShipPicture(); p.t = k / 20.0; p.pos = new TacV(s.x, 0, s.z); p.heading = s.heading; p.speed = s.vFwd; p.yawRate = s.wy; p.home = new TacV(0, 0, 0); p.radius = 20; return p;
  }
}
"""

MUTATIONS = [
    ("M1 ShipIffRule: an attacker is not hostile", "ai/ship/ShipIffRule.java", "		if (f.attacker) return ShipIffVerdict.HOSTILE;\n", ""),
    ("M2 ShipIffRule: no-IFF hulls always hostile", "ai/ship/ShipIffRule.java", "return f.engageUnset ? ShipIffVerdict.HOSTILE : ShipIffVerdict.NEUTRAL;", "return ShipIffVerdict.HOSTILE;"),
    ("M3 ShipGuns: target velocity fed per tick (lead 20x short)", "ai/ship/ShipGuns.java", "t.pos, t.vel, charge, gravity, drag, quadratic, ticks);", "t.pos, t.vel.scale(1 / 20.0), charge, gravity, drag, quadratic, ticks);"),
    ("M4 ShipGuns: no friend-in-line check", "ai/ship/ShipGuns.java", "			if (policy.friendInLine(l, sid, muzzle, s.leadTarget(), t.shipId)) {", "			if (false) {"),
    ("M5 ShipGunAccess: an empty breech counts as loaded", "ai/ship/ShipGunAccess.java", "		if (load == null || !load.fromCbc() || MunitionProbe.isVacant(load) || !(load.charge() > 0)) return false;", "		if (load == null) return false;"),
    ("M6 ShipDriver: a campaign hull with an owned core is taken", "ai/ship/ShipDriver.java", "		if (CampaignRuntime.unit(l, sid) != null) return \"战役舰船（由战役接管）\";\n", ""),
    ("M7 ShipPlanner: weapons ignore the rules of engagement", "ai/ship/ShipPlanner.java", "		if (!p.mayFire) return;\n", ""),
    ("M8 ShipGunMath: hull velocity handed to the solver in m/s", "ai/ship/ShipGunMath.java", "		return metresPerSecond / 20.0;", "		return metresPerSecond;"),
    ("M9 ShipPilot: a switched-off core keeps the hull", "ai/ship/ShipPilot.java", "		if (core == null || !core.on()) return false;", "		if (core == null) return false;"),
    ("M11 ShipBuoyancyLaw: integrator sign flipped", "ai/ship/ShipBuoyancyLaw.java", "		double f = factor + GAIN * e * dt;", "		double f = factor - GAIN * e * dt;"),
    ("M12 ShipBuoyancyLaw: no heave velocity feed", "ai/ship/ShipBuoyancyLaw.java", "		return clamp(factor - VEL_GAIN * vy);", "		return clamp(factor);"),
    ("M13 ShipPilot: the core's draft ignored", "ai/ship/ShipPilot.java", "		draft = core.draft() / 100.0;\n", ""),
    ("M14 ShipPilot: TAOV buoyancy not probed", "ai/ship/ShipPilot.java", "			taovBuoyant = com.yourname.radaraddon.compat.taov.TaovBuoyancyProbe.taovBuoyant(ship) || ShipHelm.taovHelm(l, ship);", "			taovBuoyant = ShipHelm.taovHelm(l, ship);"),
    ("M15 ShipHelm: the core drives beside a TAOV helm (two force sources)", "ai/ship/ShipHelm.java", "		if (core(l, sid) && !taovHelm(l, ship)) {", "		if (core(l, sid)) {"),
    ("M10 ShipGuns: fire without waiting for the turret to be laid", "ai/ship/ShipGuns.java", "			if (!on) {\n				g.why = \"转向中\";\n				no = g.why;\n				continue;\n			}\n", ""),
]


def run(java_bin, run_bin, tmp, overrides):
    src = Path(tmp) / "src"
    out = Path(tmp) / "out"
    if src.exists():
        shutil.rmtree(src)
    if out.exists():
        shutil.rmtree(out)
    out.mkdir(parents=True)
    files = []
    for rel, body in STUBS.items():
        f = src / rel
        f.parent.mkdir(parents=True, exist_ok=True)
        f.write_text(body, encoding="utf-8")
        files.append(str(f))
    for rel in PURE + NAV + GAME:
        body = overrides.get(rel, read(rel))
        f = src / "prod" / rel
        f.parent.mkdir(parents=True, exist_ok=True)
        f.write_text(body, encoding="utf-8")
        files.append(str(f))
    # the harness reaches ShipAttackLog.forget (package-private) through a tiny public shim in the same package
    shim = src / "prod/ai/ship/ShipAttackLogShim.java"
    shim.write_text("package com.yourname.radaraddon.ai.ship; public final class ShipAttackLogShim { private ShipAttackLogShim() {} public static void forgetAll(long v) { ShipAttackLog.forget(v); } }", encoding="utf-8")
    files.append(str(shim))
    harness = HARNESS.replace("ShipAttackLog.forgetAll()", "ShipAttackLogShim.forgetAll(1)")
    h = src / "ShipAiPlayerSim.java"
    h.write_text(harness, encoding="utf-8")
    files.append(str(h))
    env = dict(os.environ)
    env["JAVA_TOOL_OPTIONS"] = ""
    r = subprocess.run([str(java_bin), "-encoding", "UTF-8", "-proc:none", "-d", str(out)] + files, capture_output=True, text=True, env=env)
    if r.returncode != 0:
        return None, r.stderr
    r = subprocess.run([str(run_bin), "-cp", str(out), "ShipAiPlayerSim"], capture_output=True, text=True, timeout=900, env=env)
    if r.returncode != 0:
        return None, r.stderr + r.stdout
    for line in r.stdout.splitlines():
        if line.startswith("{"):
            return json.loads(line), ""
    return None, r.stdout


def checks(d):
    """Every check as (id, ok, text); the mutations must break at least one."""
    out = []

    def c(i, ok, what):
        out.append((i, bool(ok), what))

    c("A1", d["flies1"], "an owned core on a VS hull: the ship AI takes the hull")
    c("A2", not d["flies2"] and d["helm2"] == 0 and d["drive2"] == 0 and d["shots2"] == 0, "a hull with no core is never flown, its helm never written, its gun never driven or fired")
    c("A3", not d["flies3"] and d["status3"] == 3, "a campaign hull with an owned core is the campaign's (not taken by the owned path)")
    c("A4", not d["flies4"] and d["status4"] == 4, "a pooled TAOV AI hull with an owned core stays TAOV's")
    c("A4b", d["flies13"], "a hull that only carries TAOV's AI_INFO (built from a TAOV blueprint) is taken for its owner")
    c("A5", not d["flies8"] and d["status8"] == 6, "a core without an owner is not taken (screen says: claim it)")
    c("A6", d["owner1"] and d["order1"] == "PATROL" and d["centreSet"] and d["status1"] == 1, "the pilot carries the owner, starts in PATROL, sets the centre where the hull is")
    c("B1", d["gunsFound"] == 4 and sorted(d["gunKinds"]) == sorted(["炮座@10010", "结构炮塔@10020", "炮座@10030", "转台@10005"]),
      "gun roster: CBC mount, TAOV structure turret (mount + cannon_companion), empty mount, primary ordinance_tel; the nested tel level not listed: %s" % d["gunKinds"])
    c("B2", d["shotsIdle"] == 0, "no target: no gun fires")
    c("C1", d["target5"], "a hostile hull (different IFF codes) 1 km off is the target")
    c("C2", d["shots1"] >= 1 and d["shotsT"] >= 1 and d["shotsTel"] >= 1, "all three turret kinds lay and fire (mount %s, turret %s, tel %s)" % (d["shots1"], d["shotsT"], d["shotsTel"]))
    c("C3", d["shotsE"] == 0 and d["shotsNest"] == 0, "an empty breech never fires; the nested tel level is not fired on its own")
    gaps = [int(g) for g in d["gaps1"]]
    c("C4", all(g >= 100 for g in gaps) and len(gaps) >= 1, "shots of one gun at least its reload time apart (5 s): %s" % gaps)
    def f(v):
        return float("nan") if v is None else float(v)
    cy, cp, wy, wp = f(d["cmdYaw"]), f(d["cmdPitch"]), f(d["wantYaw"]), f(d["wantPitch"])
    c("C5", abs(cy - wy) < 0.6 and abs(cp - wp) < 0.6, "the gun's command equals the real solver's solution with the right units (cmd %.2f/%.2f, want %.2f/%.2f)" % (cy, cp, wy, wp))
    c("C6", abs(cp - f(d["wrongVelPitch"])) > 0.6, "hull velocity in m/s instead of blocks/tick would give another pitch (%.2f vs %.2f)" % (cp, f(d["wrongVelPitch"])))
    c("C7", abs(cy - f(d["wrongLeadYaw"])) > 0.6 and abs(cy - f(d["bearingYaw"])) > 1.0, "the lead is on the target's motion in m/s (yaw %.2f, bearing %.2f, 20x-short lead %.2f)" % (cy, f(d["bearingYaw"]), f(d["wrongLeadYaw"])))
    c("C8", d["onTarget1"], "the mount fires only when laid on its command")
    c("C9", d["mode1"] in ("CLOSE", "BROADSIDE", "OPEN"), "PATROL with a hostile in reach manoeuvres on it (%s)" % d["mode1"])
    c("D1", d["friendHeld"] == 0 and "友军" in d["friendWhy"], "a friend in the line of fire holds every gun (%s)" % d["friendWhy"])
    c("D2", d["friendGoneShots"] >= 1, "the guns fire again once the friend is out of the line")
    c("E1", d["holdFireShots"] == 0 and d["holdFireDrive"] == 0 and not d["holdFireMay"], "HOLD_FIRE: no shot, the turrets not driven")
    c("E2", d["holdFireMode"] in ("PATROL", "FORM"), "HOLD_FIRE: no manoeuvre on the target (%s)" % d["holdFireMode"])
    c("E3", d["returnFireQuiet"] == 0, "RETURN_FIRE: quiet until fired upon")
    c("E4", d["returnFireShots"] >= 1 and d["returnFireTarget"] == 1, "RETURN_FIRE: fires back at the attacker once fired upon")
    c("E5", d["incomingSeen"], "a projectile from another hull closing on the hull is logged as an attack")
    c("F1", d["unsetIgnored"] == 0 and d["unsetEngaged"] == 1, "a hull with no IFF code is not engaged unless the owner switches that on")
    c("G1", float(d["holdThrust"]) == 0 and d["holdMode"] == "HOLD", "HOLD: the helm is told thrust 0")
    c("G2", d["gotoMode"] == "GOTO" and float(d["gotoThrust"]) > 0, "GOTO: a route toward the point, thrust on")
    c("G3", d["followMode"] == "FORM" and d["followLead"], "FOLLOW: a formation slot behind the owner's hull (external lead)")
    c("H1", d["goalX"] == -123456 and d["goalZ"] == 654321, "screen data: coordinates survive the 16-bit split")
    c("H2", d["mayEditOwner"] == 1 and d["mayEditOther"] == 0 and d["mayEditOp"] == 1, "screen data: only the owner or an operator may edit")
    c("H3", d["flownSlot"] == 1 and d["gunsSlot"] == 4, "screen data: flown flag and gun count")
    c("H4", d["otherRefused"] and d["ownerApplied"] and d["opApplied"] and d["radiusClamped"], "command packet: another player refused, the owner and an operator applied, the radius clamped")
    c("H5", d["claimOther"] and d["claimTaken"], "command packet: an ownerless core can be claimed once")
    c("H6", d["nbtRoundTrip"] and d["nbtKeys"], "core NBT: optional ShipAi* keys round-trip")
    c("I1", d["offReleased"] and d["offStatus"] == 5, "a core switched off hands the hull back (helm released)")
    c("I2", d["onAgain"], "switched on again: the hull is taken again")
    iff = dict(x.split("=", 1) for x in d["iff"])
    c("J1", iff["self"] == "FRIEND" and iff["same"] == "FRIEND" and iff["taovAlly"] == "FRIEND" and iff["sister"] == "FRIEND/HOSTILE" and iff["ownerShip"] == "FRIEND" and iff["ownerFoot"] == "FRIEND" and iff["spectator"] == "FRIEND",
      "IFF: itself, same code, TAOV ally, a sister core, the owner's hull, the owner, a spectator are friends (%s)" % iff)
    c("J2", iff["code"] == "HOSTILE" and iff["campaign"] == "HOSTILE" and iff["taov"] == "HOSTILE" and iff["attacker"] == "HOSTILE",
      "IFF: a different code, a campaign unit, a hostile TAOV AI, an attacker are hostile")
    c("J2b", iff["sisterCampaign"] == "FRIEND", "IFF: a sister core wins over a campaign identity (the owner's own blueprint hull)")
    c("J3", iff["unset"] == "NEUTRAL" and iff["unsetOn"] == "HOSTILE" and iff["foot"] == "NEUTRAL/HOSTILE", "IFF: no code = neutral, hostile only with the switch")
    c("J4", d["mayFire"] == "true/false/true/false", "rules of engagement: FREE always, RETURN_FIRE once attacked, HOLD_FIRE never")
    lx, ly, lz = (float(v) for v in d["toLocal"].split(","))
    c("J5", abs(lx) < 1e-6 and abs(ly) < 1e-6 and abs(lz - 1) < 1e-6, "quaternion to local: world +X on a hull yawed +90 deg about +Y is ship +Z (%s)" % d["toLocal"])
    ya, yb, pc = (float(v) for v in d["yawDeg"].split("/"))
    c("J6", abs(ya - 90) < 1e-6 and abs(yb) < 1e-6 and abs(pc - 45) < 1e-6, "TAOV turret angles: yaw = atan2(-x, z), pitch = asin(y) (%s)" % d["yawDeg"])
    c("K1", float(d["holdSpeed"]) < 0.5 and d["holdModeSim"] == "HOLD", "HOLD stops the hull within 60 s (%.2f m/s)" % float(d["holdSpeed"]))
    c("K2", float(d["gotoArrived"]) > 0 and float(d["gotoEnd"]) < 80 and d["gotoEndMode"] == "HOLD", "GOTO reaches the point (%.0f s) and holds there (%.0f m)" % (float(d["gotoArrived"]), float(d["gotoEnd"])))
    c("K3", 700 <= float(d["patrolFarLate"]) <= 1250 and float(d["patrolFar"]) <= 1300, "PATROL keeps the set 1000 m radius (max %.0f m, later %.0f m)" % (float(d["patrolFar"]), float(d["patrolFarLate"])))
    c("K4", float(d["followMedianErr"]) <= 100 and d["followModeSim"] == "FORM", "FOLLOW holds its slot behind a moving lead (median error %.0f m)" % float(d["followMedianErr"]))
    c("L1", d["buoyWrites1"] and 0 <= float(d["buoySub1"]) <= 1 and abs(float(d["buoyDraft1"]) - 0.45) < 1e-6 and not d["buoyTaov1"],
      "buoyancy: a flown hull with a core hands its measured draft and the core's target (45 %%) to the helm's buoyancy (draft %s)" % d["buoySub1"])
    c("L2", abs(float(d["buoyDraftSet"]) - 0.70) < 1e-6, "buoyancy: the core's draft setting is the target (70 %)")
    c("L3", d["buoyWrites2"] == 0, "buoyancy: a hull without a core never gets a buoyancy command")
    c("L4", d["buoyTaovYield"], "buoyancy: a hull with TAOV's own buoyancy (floaters / ai_manager) is flagged so the core yields the factor")
    c("L5", d["subFormula"] == "0.5000/0.0000/1.0000", "buoyancy: draft = fraction of the hull height under the sea level (%s)" % d["subFormula"])
    sims = [r.split("/") for r in d["buoySim"]]
    c("L6", all(float(r[2]) > 0 and float(r[2]) <= 40 for r in sims), "buoyancy law: heavy (sinks at factor 1), medium and light hulls settle at 45 %% / 70 %% draft within 40 s: %s" % [r[2] for r in sims])
    c("L7", all(float(r[3]) <= 0.03 for r in sims), "buoyancy law: holds the draft within 3 %% (%s)" % [r[3] for r in sims])
    c("L8", all(float(r[4]) <= 0.03 for r in sims), "buoyancy law: re-settles after the hull gets 50 %% heavier (%s)" % [r[4] for r in sims])
    c("L9", all(float(r[5]) <= 25 for r in sims) and d["buoyClamp"] == "25.0000/0.2000/1.0000/0.9000", "buoyancy law: the factor stays within its bounds (%s)" % d["buoyClamp"])
    c("L10", d["flies14"] and d["taovHelmDrive14"], "coexistence: a hull with a core and a TAOV ai_helm is taken, driven through the TAOV helm only (no second force source)")
    c("L11", d["taovHelmYield14"], "coexistence: with a TAOV helm on the hull the core's buoyancy / righting yield")
    c("K5", d["noFireGun"] == 0 and d["noFireAsm"] == 0 and d["noFireMode"] == "PATROL", "no leave to fire: no gun, no missile, no manoeuvre on the target")
    return out


def contracts():
    bad = []

    def need(ok, what):
        if not ok:
            bad.append(what)

    drv = read("ai/ship/ShipDriver.java")
    need("ShipCores.owned(l)" in drv and "adoptOwned(" in drv and "TaovAiBridge.pooled(sid)" in drv, "ShipDriver takes hulls only through ShipCores.owned, refuses only pooled TAOV AI hulls")
    need("isLiveMinecraftLevel(l)" in drv and "isLiveMinecraftLevel(l)" in read("ai/ship/ShipAttackLog.java"), "FakeLevel guard before any VS lookup (ShipDriver, ShipAttackLog)")
    guns = read("ai/ship/ShipGuns.java")
    need("ExistingBlockEntities.forEachBox(" in guns and "getBlockEntity(" not in guns and "getBlockEntity(" not in read("ai/ship/ShipGunCollector.java"), "gun roster reads only existing block entities in loaded chunks")
    need("solveCbc(muzzle, gunVelPerTick, t.pos, t.vel," in guns and "ShipGunMath.perTick(1.0)" in guns, "solver fed the hull velocity in blocks/tick and the target velocity in m/s")
    need("taov$fire(15, true)" in read("ai/ship/ShipGunAccess.java") and "taov$reloadCannon" not in read("ai/ship/ShipGunAccess.java"), "guns fired with TAOV's redstone pulse, never loaded by the AI")
    net = read("network/ExtNetwork.java")
    helm = read("vs2/VsHelmInducer.java")
    need("setBuoyantFactor" in helm and "ShipBuoyancyLaw.step(" in helm and "if (buoy && !buoyYield)" in helm and "ShipBuoyancyLaw.FACTOR_START);" in helm,
         "VsHelmInducer: buoyancy factor from ShipBuoyancyLaw on the physics thread, not written while TAOV's buoyancy is on the hull, put back when it stops")
    need("rot.mul(ROT_STAB * inertia * tilt)" in helm and "if (!drive && !buoy) return;" in helm, "VsHelmInducer: righting torque also while only the buoyancy is live")
    need("ShipHelm.buoyancy(l, ship, sid, submersion, draft, taovBuoyant)" in read("ai/ship/ShipPilot.java") and "l.getSeaLevel()" in read("ai/ship/ShipPilot.java"), "ShipPilot measures the draft against the sea level every tick")
    need("Class.forName(\"com.verr1.taov" in read("compat/taov/TaovBuoyancyProbe.java") and "import com.verr1" not in read("compat/taov/TaovBuoyancyProbe.java"), "TaovBuoyancyProbe: reflection only, no hard TAOV reference")
    need(any(f'PROTOCOL = "{v}"' in net for v in ("8", "9", "10")), "ext channel protocol >= 8 (draft field; 9 = RLV-5)")
    need("VsHelmInducer" not in guns and "applyForce" not in guns and "VS2ReflectionHelper.getShipOmega" in guns, "guns touch no physics, only read the hull's yaw rate")
    net = read("network/ExtNetwork.java")
    need("ShipCoreCommandPacket.class" in net, "ext channel carries ShipCoreCommandPacket")
    need("SHIP_AI_CORE_MENU" in read("RadarAddonMod.java") and "ShipCoreScreen::new" in read("client/screen/ClientSetup.java"), "ship_ai_core menu and screen registered")
    main = read("network/RadarAddonNetwork.java")
    need("ShipCore" not in main, "nothing added to the main channel")
    be = read("ai/ship/core/ShipCoreBlockEntity.java")
    need("tag.contains(\"ShipAiOrder\")" in be and "!tag.contains(\"ShipAiOn\") || tag.getBoolean(\"ShipAiOn\")" in be, "core NBT keys optional (a campaign blueprint core loads as before)")
    need("ShipCampaignPolicy.INSTANCE, null" in drv and "CampaignAiPilots.legalShip(" in read("ai/ship/ShipCampaignPolicy.java"), "the campaign's warships keep the campaign's target rule")
    pil = read("ai/ship/ShipPilot.java")
    need("guns.tick(l, ship, sid, target, v, now, policy, pic.mayFire)" in pil and "owner == null && cmd.fireGun" in pil, "real guns first; the virtual gun only for a campaign hull without any")
    for lang in ("en_us", "zh_cn"):
        d = json.loads((RES / ("assets/radaraddon/lang/%s.json" % lang)).read_text(encoding="utf-8"))
        need(all(k in d for k in ("gui.radaraddon.ship_ai_core.order", "gui.radaraddon.ship_ai_core.roe", "gui.radaraddon.ship_ai_core.claim", "gui.radaraddon.ship_ai_core.flown4")), "lang %s: screen keys" % lang)
    tickpath = ["ai/ship/" + n for n in ("ShipPilot.java", "ShipDriver.java", "ShipSense.java", "ShipGuns.java", "ShipGunAccess.java", "ShipGunCollector.java", "ShipIff.java",
                                         "ShipOwnerPolicy.java", "ShipCampaignPolicy.java", "ShipAttackLog.java", "ShipIncomingFilter.java", "core/ShipCores.java", "core/ShipCoreBlockEntity.java")]
    lam = [f for f in tickpath if re.search(r"->|::|new [A-Z]\w*(<[^>]*>)?\(\)\s*\{", read(f))]
    need(not lam, "tick path: no lambdas / method refs / anonymous classes: %s" % lam)
    for f in ("ai/ship/ShipOrder.java", "ai/ship/ShipRoe.java", "ai/ship/ShipIffRule.java", "ai/ship/ShipIffFacts.java", "ai/ship/ShipGunMath.java"):
        need(not re.search(r"import net\.minecraft|import net\.minecraftforge|org\.valkyrienskies", read(f)), "pure: %s has no Minecraft / VS types" % f)
    return bad


def main():
    base = "origin/integrate-20261014"
    if "--base" in sys.argv:
        base = sys.argv[sys.argv.index("--base") + 1]
    java_bin, run_bin = javac()
    if java_bin is None:
        print("FAIL javac not found")
        return 1
    with tempfile.TemporaryDirectory() as tmp:
        d, log = run(java_bin, run_bin, tmp, {})
        if d is None:
            check(False, "stub world compiles and the harness runs: " + log[-3000:])
            return 1
        check(True, "production classes compile against the stub world and the harness runs")
        for i, ok, what in checks(d):
            check(ok, i + " " + what)
        for name, rel, a, b in MUTATIONS:
            cur = read(rel)
            if cur.count(a) != 1:
                check(False, "mutation anchor missing: " + name)
                continue
            md, mlog = run(java_bin, run_bin, tmp, {rel: cur.replace(a, b)})
            if md is None:
                check(False, "mutation did not compile / run: %s %s" % (name, mlog[-400:]))
                continue
            killed = [i for i, ok, _ in checks(md) if not ok]
            check(bool(killed), "mutation killed: %s -> %s" % (name, ",".join(killed) if killed else "SURVIVED"))
    for b in contracts():
        check(False, "contract: " + b)
    check(not contracts(), "source contracts")
    print("%d passed, %d failed" % (PASS, FAIL))
    return 1 if FAIL else 0


if __name__ == "__main__":
    sys.exit(main())
