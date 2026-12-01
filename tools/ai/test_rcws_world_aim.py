#!/usr/bin/env python3
"""R2: weapon-station world aim, server-owned stabiliser/lock, station-ship fire, refuse-when-full rounds.

Compiles the REAL RcwsStationBlockEntity, RcwsMountPose, RcwsActionPacket, RcwsAim* classes and
RcwsRoundBook/RcwsRound/RcwsBallistics against small Minecraft/VS stand-ins (a fake VS world with
rotating ships, a fake sight ray), then runs the checks. Mutation demos re-run on patched copies and
must fail: fire through the operator's ship, rounds capped by dropping the oldest, no server stabiliser.
No Gradle, no game.
"""
from pathlib import Path
import os
import re
import shutil
import subprocess
import sys
import tempfile

ROOT = Path(__file__).resolve().parents[2]
JAVA = ROOT / 'src/main/java'
P = 'com/yourname/radaraddon/'


def tool(name: str) -> str:
    """--jdk, then JAVA_HOME, then PATH; with or without .exe."""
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


REAL = [
    'rcws/RcwsStationBlockEntity.java',
    'rcws/RcwsMountPose.java',
    'rcws/RcwsAimFrame.java',
    'rcws/RcwsGroundFrame.java',
    'rcws/RcwsShipFrame.java',
    'rcws/RcwsTurretFrame.java',
    'rcws/RcwsCrewServo.java',
    'rcws/RcwsCrewControl.java',
    'rcws/RcwsAimProbe.java',
    'rcws/RcwsAimSolver.java',
    'rcws/RcwsAimState.java',
    'rcws/RcwsBallistics.java',
    'rcws/RcwsRound.java',
    'rcws/RcwsRoundBook.java',
    'rcws/RcwsPerf.java',
    'network/RcwsActionPacket.java',
    'vs2/WorldShipRayKind.java',
]

STUBS = {
    P + 'vs2/VsPhysics.java': '''package com.yourname.radaraddon.vs2;
public final class VsPhysics {public static boolean isLiveLevel(Object level){return level instanceof net.minecraft.server.level.ServerLevel;}}
''',
    # This historical fake-VS harness exercises ship transforms, not a real turret ring. Keep its non-turret boundary explicit.
    P + 'turret/TurretFrames.java': '''package com.yourname.radaraddon.turret;
import net.minecraft.core.BlockPos;import net.minecraft.world.level.Level;import net.minecraft.world.phys.Vec3;
public final class TurretFrames {
 public static Object ringAt(Level l,BlockPos p){return null;}
 public static Vec3 point(Level l,BlockPos p,Vec3 v,float t){return v;}
 public static Vec3 direction(Level l,BlockPos p,Vec3 v,float t){return v;}
 public static Vec3 directionToBuilt(Level l,BlockPos p,Vec3 v,float t){return v;}
}
''',
    'org/jetbrains/annotations/Nullable.java': '''package org.jetbrains.annotations;
import java.lang.annotation.*;
@Retention(RetentionPolicy.CLASS) @Target({ElementType.METHOD,ElementType.FIELD,ElementType.PARAMETER,ElementType.LOCAL_VARIABLE,ElementType.TYPE_USE})
public @interface Nullable {}
''',
    'net/minecraft/world/phys/Vec3.java': '''package net.minecraft.world.phys;
public class Vec3 {
 public static final Vec3 ZERO=new Vec3(0,0,0);
 public final double x,y,z;
 public Vec3(double x,double y,double z){this.x=x;this.y=y;this.z=z;}
 public Vec3 add(Vec3 o){return new Vec3(x+o.x,y+o.y,z+o.z);}
 public Vec3 add(double a,double b,double c){return new Vec3(x+a,y+b,z+c);}
 public Vec3 subtract(Vec3 o){return new Vec3(x-o.x,y-o.y,z-o.z);}
 public Vec3 scale(double s){return new Vec3(x*s,y*s,z*s);}
 public double dot(Vec3 o){return x*o.x+y*o.y+z*o.z;}
 public Vec3 cross(Vec3 o){return new Vec3(y*o.z-z*o.y,z*o.x-x*o.z,x*o.y-y*o.x);}
 public double lengthSqr(){return x*x+y*y+z*z;}
 public double length(){return Math.sqrt(lengthSqr());}
 public Vec3 normalize(){double l=length();return l<1e-4?ZERO:new Vec3(x/l,y/l,z/l);}
 public double distanceToSqr(Vec3 o){return subtract(o).lengthSqr();}
 public double distanceTo(Vec3 o){return subtract(o).length();}
 public static Vec3 atCenterOf(net.minecraft.core.BlockPos p){return new Vec3(p.getX()+0.5,p.getY()+0.5,p.getZ()+0.5);}
 public String toString(){return "("+x+", "+y+", "+z+")";}
}
''',
    'net/minecraft/world/phys/AABB.java': '''package net.minecraft.world.phys;
public class AABB {
 public final double minX,minY,minZ,maxX,maxY,maxZ;
 public AABB(double a,double b,double c,double d,double e,double f){minX=Math.min(a,d);minY=Math.min(b,e);minZ=Math.min(c,f);maxX=Math.max(a,d);maxY=Math.max(b,e);maxZ=Math.max(c,f);}
 public AABB inflate(double p){return new AABB(minX-p,minY-p,minZ-p,maxX+p,maxY+p,maxZ+p);}
 public boolean contains(double x,double y,double z){return x>=minX&&x<maxX&&y>=minY&&y<maxY&&z>=minZ&&z<maxZ;}
 public boolean contains(Vec3 v){return contains(v.x,v.y,v.z);}
}
''',
    'net/minecraft/core/BlockPos.java': '''package net.minecraft.core;
public class BlockPos {
 public static final BlockPos ZERO=new BlockPos(0,0,0);
 private final int x,y,z;
 public BlockPos(int x,int y,int z){this.x=x;this.y=y;this.z=z;}
 public int getX(){return x;} public int getY(){return y;} public int getZ(){return z;}
 public long asLong(){return ((long)x*31L+y)*31L+z;}
 public BlockPos immutable(){return this;}
 public static BlockPos containing(double x,double y,double z){return new BlockPos((int)Math.floor(x),(int)Math.floor(y),(int)Math.floor(z));}
 public boolean equals(Object o){return o instanceof BlockPos b&&b.x==x&&b.y==y&&b.z==z;}
 public int hashCode(){return (x*31+y)*31+z;}
}
''',
    'net/minecraft/core/Direction.java': '''package net.minecraft.core;
public enum Direction { DOWN, UP, NORTH, SOUTH, WEST, EAST }
''',
    'net/minecraft/util/Mth.java': '''package net.minecraft.util;
public class Mth {
 public static final float DEG_TO_RAD=(float)Math.PI/180F;
 public static final float RAD_TO_DEG=180F/(float)Math.PI;
 public static float wrapDegrees(float v){float f=v%360F;if(f>=180F)f-=360F;if(f<-180F)f+=360F;return f;}
 public static float clamp(float v,float a,float b){return v<a?a:Math.min(v,b);}
 public static double clamp(double v,double a,double b){return v<a?a:Math.min(v,b);}
 public static int clamp(int v,int a,int b){return v<a?a:Math.min(v,b);}
}
''',
    'net/minecraft/nbt/CompoundTag.java': '''package net.minecraft.nbt;
import java.util.HashMap;
public class CompoundTag {
 private final HashMap<String,Object> m=new HashMap<>();
 public void putFloat(String k,float v){m.put(k,v);} public float getFloat(String k){return m.get(k) instanceof Float f?f:0F;}
 public void putLong(String k,long v){m.put(k,v);} public long getLong(String k){return m.get(k) instanceof Long f?f:0L;}
 public void putInt(String k,int v){m.put(k,v);} public int getInt(String k){return m.get(k) instanceof Integer f?f:0;}
 public void putDouble(String k,double v){m.put(k,v);} public double getDouble(String k){return m.get(k) instanceof Double f?f:0D;}
 public void putBoolean(String k,boolean v){m.put(k,v);} public boolean getBoolean(String k){return m.get(k) instanceof Boolean f&&f;}
 public boolean contains(String k){return m.containsKey(k);}
}
''',
    'net/minecraft/network/FriendlyByteBuf.java': '''package net.minecraft.network;
import java.nio.ByteBuffer;
import net.minecraft.core.BlockPos;
public class FriendlyByteBuf {
 private final ByteBuffer b=ByteBuffer.allocate(256);
 public FriendlyByteBuf writeBlockPos(BlockPos p){b.putInt(p.getX());b.putInt(p.getY());b.putInt(p.getZ());return this;}
 public BlockPos readBlockPos(){return new BlockPos(b.getInt(),b.getInt(),b.getInt());}
 public FriendlyByteBuf writeByte(int v){b.put((byte)v);return this;}
 public byte readByte(){return b.get();}
 public FriendlyByteBuf writeFloat(float v){b.putFloat(v);return this;}
 public float readFloat(){return b.getFloat();}
 public void flip(){b.flip();}
}
''',
    'net/minecraft/network/chat/Component.java': '''package net.minecraft.network.chat;
public class Component {
 private final String s; private Component(String s){this.s=s;}
 public static Component literal(String s){return new Component(s);}
 public String getString(){return s;}
}
''',
    'net/minecraft/network/protocol/Packet.java': '''package net.minecraft.network.protocol;
public interface Packet<T> {}
''',
    'net/minecraft/network/protocol/game/ClientGamePacketListener.java': '''package net.minecraft.network.protocol.game;
public interface ClientGamePacketListener {}
''',
    'net/minecraft/network/protocol/game/ClientboundBlockEntityDataPacket.java': '''package net.minecraft.network.protocol.game;
public class ClientboundBlockEntityDataPacket implements net.minecraft.network.protocol.Packet<ClientGamePacketListener> {
 public static ClientboundBlockEntityDataPacket create(net.minecraft.world.level.block.entity.BlockEntity be){return new ClientboundBlockEntityDataPacket();}
}
''',
    'net/minecraft/sounds/SoundEvent.java': '''package net.minecraft.sounds;
public class SoundEvent {}
''',
    'net/minecraft/sounds/SoundSource.java': '''package net.minecraft.sounds;
public enum SoundSource { PLAYERS, BLOCKS }
''',
    'net/minecraft/world/level/Level.java': '''package net.minecraft.world.level;
public class Level {
 public boolean isClientSide;
 public long gameTime=100L;
 public final String dimKey;
 public Level(String dim){dimKey=dim;}
 public long getGameTime(){return gameTime;}
}
''',
    'net/minecraft/server/level/ServerLevel.java': '''package net.minecraft.server.level;
public class ServerLevel extends net.minecraft.world.level.Level {
 public ServerLevel(String dim){super(dim);}
 public void sendBlockUpdated(net.minecraft.core.BlockPos p,net.minecraft.world.level.block.state.BlockState a,net.minecraft.world.level.block.state.BlockState b,int f){}
 public net.minecraft.server.MinecraftServer getServer(){return null;}
}
''',
    'net/minecraft/server/MinecraftServer.java': '''package net.minecraft.server;
public class MinecraftServer { public net.minecraft.server.players.PlayerList getPlayerList(){return new net.minecraft.server.players.PlayerList();} }
''',
    'net/minecraft/server/players/PlayerList.java': '''package net.minecraft.server.players;
public class PlayerList { public java.util.List<net.minecraft.server.level.ServerPlayer> getPlayers(){return java.util.List.of();} }
''',
    'net/minecraft/server/network/ServerGamePacketListenerImpl.java': '''package net.minecraft.server.network;
public class ServerGamePacketListenerImpl { public void send(net.minecraft.network.protocol.Packet<?> p){} }
''',
    'net/minecraft/world/inventory/AbstractContainerMenu.java': '''package net.minecraft.world.inventory;
public class AbstractContainerMenu {}
''',
    'net/minecraft/world/item/ItemStack.java': '''package net.minecraft.world.item;
public class ItemStack {}
''',
    'net/minecraft/server/level/ServerPlayer.java': '''package net.minecraft.server.level;
import net.minecraft.world.phys.Vec3;
public class ServerPlayer {
 public net.minecraft.world.inventory.AbstractContainerMenu containerMenu=new net.minecraft.world.inventory.AbstractContainerMenu();
 public net.minecraft.server.network.ServerGamePacketListenerImpl connection=new net.minecraft.server.network.ServerGamePacketListenerImpl();
 public final java.util.List<String> messages=new java.util.ArrayList<>();
 private final java.util.UUID id; private final Vec3 pos; private final net.minecraft.world.level.Level level;
 public ServerPlayer(java.util.UUID id,Vec3 pos,net.minecraft.world.level.Level level){this.id=id;this.pos=pos;this.level=level;}
 public net.minecraft.world.level.Level level(){return level;}
 public boolean isAlive(){return true;}
 public java.util.UUID getUUID(){return id;}
 public Vec3 position(){return pos;}
 public net.minecraft.core.BlockPos blockPosition(){return net.minecraft.core.BlockPos.containing(pos.x,pos.y,pos.z);}
 public double distanceToSqr(Vec3 v){return pos.distanceToSqr(v);}
 public void displayClientMessage(net.minecraft.network.chat.Component c,boolean bar){messages.add(c.getString());}
 public void playNotifySound(net.minecraft.sounds.SoundEvent e,net.minecraft.sounds.SoundSource s,float a,float b){}
 public net.minecraft.world.item.ItemStack getMainHandItem(){return new net.minecraft.world.item.ItemStack();}
 public net.minecraft.world.item.ItemStack getOffhandItem(){return new net.minecraft.world.item.ItemStack();}
}
''',
    'net/minecraft/world/level/block/Block.java': '''package net.minecraft.world.level.block;
public class Block {}
''',
    'net/minecraft/world/level/block/state/properties/Property.java': '''package net.minecraft.world.level.block.state.properties;
public class Property<T> {}
''',
    'net/minecraft/world/level/block/state/BlockState.java': '''package net.minecraft.world.level.block.state;
import java.util.HashMap;
import net.minecraft.world.level.block.state.properties.Property;
public class BlockState {
 private final net.minecraft.world.level.block.Block block; private final HashMap<Property<?>,Object> values=new HashMap<>();
 public BlockState(net.minecraft.world.level.block.Block b){block=b;}
 public <T> BlockState with(Property<T> p,T v){values.put(p,v);return this;}
 public net.minecraft.world.level.block.Block getBlock(){return block;}
 public boolean hasProperty(Property<?> p){return values.containsKey(p);}
 @SuppressWarnings("unchecked") public <T> T getValue(Property<T> p){return (T)values.get(p);}
}
''',
    'net/minecraft/world/level/block/entity/BlockEntityType.java': '''package net.minecraft.world.level.block.entity;
public class BlockEntityType<T> {}
''',
    'net/minecraft/world/level/block/entity/BlockEntity.java': '''package net.minecraft.world.level.block.entity;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
public class BlockEntity {
 protected Level level; protected final BlockPos worldPosition; private final BlockState state;
 public int changes;
 public BlockEntity(BlockEntityType<?> t,BlockPos p,BlockState s){worldPosition=p;state=s;}
 public void setLevel(Level l){level=l;}
 public Level getLevel(){return level;}
 public BlockPos getBlockPos(){return worldPosition;}
 public BlockState getBlockState(){return state;}
 public void setChanged(){changes++;}
 public void setRemoved(){}
 public CompoundTag getUpdateTag(){return new CompoundTag();}
 protected void saveAdditional(CompoundTag t){}
 public void load(CompoundTag t){}
 public net.minecraft.network.protocol.Packet<net.minecraft.network.protocol.game.ClientGamePacketListener> getUpdatePacket(){return null;}
}
''',
    'net/minecraftforge/network/NetworkEvent.java': '''package net.minecraftforge.network;
public class NetworkEvent {
 public static class Context {
  private final net.minecraft.server.level.ServerPlayer sender;
  public Context(net.minecraft.server.level.ServerPlayer s){sender=s;}
  public net.minecraft.server.level.ServerPlayer getSender(){return sender;}
  public void enqueueWork(Runnable r){r.run();}
  public void setPacketHandled(boolean v){}
 }
}
''',
    'com/yourname/radaraddon/Sup.java': '''package com.yourname.radaraddon;
public class Sup<T> { private final T v; public Sup(T v){this.v=v;} public T get(){return v;} }
''',
    'com/yourname/radaraddon/RadarAddonMod.java': '''package com.yourname.radaraddon;
import net.minecraft.world.level.block.entity.BlockEntityType;
public class RadarAddonMod {
 public static final Sup<BlockEntityType<?>> RCWS_BE=new Sup<>(new BlockEntityType<>());
 public static final Log LOGGER=new Log();
 public static class Log { public void info(String s){} }
}
''',
    'com/yourname/radaraddon/IffRegistry.java': '''package com.yourname.radaraddon;
public class IffRegistry {
 public static int clamp(int c){return Math.max(0,Math.min(9999,c));}
 public static int get(net.minecraft.server.level.ServerLevel l,long id){return 0;}
}
''',
    'com/yourname/radaraddon/bread/init/MianbaosModernwarfareModSounds.java': '''package com.yourname.radaraddon.bread.init;
import com.yourname.radaraddon.Sup;
import net.minecraft.sounds.SoundEvent;
public class MianbaosModernwarfareModSounds {
 public static final Sup<SoundEvent> NEW_AUTOCANNON_FIRE=new Sup<>(new SoundEvent());
 public static final Sup<SoundEvent> NEW_MACHINEGUN_FIRE=new Sup<>(new SoundEvent());
}
''',
    'com/yourname/radaraddon/guidance/LaserIlluminationSnap.java': '''package com.yourname.radaraddon.guidance;
import net.minecraft.world.phys.Vec3;
public class LaserIlluminationSnap {
 public static final int GUN=2;
 public LaserIlluminationSnap(int a,int b,int c,Vec3 d,Vec3 e,Object f,net.minecraft.core.BlockPos g,long h){}
}
''',
    'com/yourname/radaraddon/guidance/LaserIlluminationIndex.java': '''package com.yourname.radaraddon.guidance;
public class LaserIlluminationIndex {
 public static void putPod(net.minecraft.server.level.ServerLevel l,net.minecraft.core.BlockPos p,LaserIlluminationSnap s){}
 public static void removePod(net.minecraft.server.level.ServerLevel l,net.minecraft.core.BlockPos p){}
}
''',
    'com/yourname/radaraddon/cannon/ModernCannonScopeBind.java': '''package com.yourname.radaraddon.cannon;
public class ModernCannonScopeBind {
 public static boolean isRcws(net.minecraft.world.item.ItemStack s){return true;}
 public static void writeSensitivity(net.minecraft.world.item.ItemStack s,float v){}
}
''',
    'com/yourname/radaraddon/world/ExistingBlockEntities.java': '''package com.yourname.radaraddon.world;
import java.util.HashMap;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.entity.BlockEntity;
public class ExistingBlockEntities {
 public static final HashMap<BlockPos,BlockEntity> AT=new HashMap<>();
 public static BlockEntity sensorAt(net.minecraft.world.level.Level l,BlockPos p){return AT.get(p);}
 public static BlockEntity sensorFor(net.minecraft.server.level.ServerPlayer s,BlockPos p){return AT.get(p);}
}
''',
    'com/yourname/radaraddon/rcws/MgRcwsBlock.java': '''package com.yourname.radaraddon.rcws;
import net.minecraft.core.Direction;
import net.minecraft.world.level.block.state.properties.Property;
public class MgRcwsBlock extends net.minecraft.world.level.block.Block {
 public static final Property<Direction> FACING=new Property<>();
}
''',
    'com/yourname/radaraddon/rcws/HeavyRcwsBlock.java': '''package com.yourname.radaraddon.rcws;
public class HeavyRcwsBlock extends net.minecraft.world.level.block.Block {
 public static final net.minecraft.world.level.block.state.properties.Property<net.minecraft.core.Direction> FACING=MgRcwsBlock.FACING;
}
''',
    'com/yourname/radaraddon/rcws/CannonTurretBlock.java': '''package com.yourname.radaraddon.rcws;
public class CannonTurretBlock extends net.minecraft.world.level.block.Block {
 public static final net.minecraft.world.level.block.state.properties.Property<net.minecraft.core.Direction> FACING=MgRcwsBlock.FACING;
}
''',
    'com/yourname/radaraddon/rcws/RcwsStationMenu.java': '''package com.yourname.radaraddon.rcws;
public class RcwsStationMenu extends net.minecraft.world.inventory.AbstractContainerMenu {
 private final net.minecraft.core.BlockPos pos;
 public RcwsStationMenu(net.minecraft.core.BlockPos p){pos=p;}
 public boolean controls(RcwsStationBlockEntity station){return pos.equals(station.getBlockPos());}
 public net.minecraft.core.BlockPos pos(){return pos;}
 public boolean stillValid(Object player){return true;}
}
''',
    'com/yourname/radaraddon/rcws/RcwsHeatGuide.java': '''package com.yourname.radaraddon.rcws;
import net.minecraft.world.phys.Vec3;
public class RcwsHeatGuide {
 public static Vec3 lastFrom, lastDir;
 public static boolean launch(net.minecraft.server.level.ServerLevel l,net.minecraft.server.level.ServerPlayer o,Vec3 from,Vec3 dir,long lock,boolean lase,
   double lx,double ly,double lz,boolean local,double a,double b,double c,net.minecraft.core.BlockPos pos){lastFrom=from;lastDir=dir;return true;}
}
''',
    # Mirrors the real RcwsRoundService.launch refusal path (checked against the real source in main()):
    # canAccept(dim) first, then RcwsRoundBook.occupy; a refused shot never touches a flying round.
    'com/yourname/radaraddon/rcws/RcwsRoundService.java': '''package com.yourname.radaraddon.rcws;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.phys.Vec3;
public final class RcwsRoundService {
 public record Launch(String dim, Vec3 from, Vec3 dir, boolean mg, long ownShip, UUID owner) {}
 public static final List<Launch> LAUNCHES=new ArrayList<>();
 static int next=100000;
 public static boolean canAccept(String dim){return RcwsRoundBook.canAccept(dim);}
 public static boolean canAccept(ServerLevel level){return level!=null&&canAccept(level.dimKey);}
 public static boolean launch(ServerLevel level,Vec3 from,Vec3 look,boolean mg,boolean prox,long ownShip,UUID owner,long stationKey){
  String dim=level.dimKey;
  if(!canAccept(dim)) return false;
  Vec3 dir=look.normalize();
  RcwsRound round=new RcwsRound(next++,mg?RcwsRound.MG:RcwsRound.CANNON,dim,
    new RcwsBallistics.Vec3d(from.x,from.y,from.z),new RcwsBallistics.Vec3d(dir.x,dir.y,dir.z),prox&&!mg,ownShip,owner,stationKey);
  if(!RcwsRoundBook.occupy(dim,round)) return false;
  LAUNCHES.add(new Launch(dim,from,dir,mg,ownShip,owner));
  return true;
 }
}
''',
    # GP-1: the heavy / pod cannon fires a real CBC round through GunPodCbc (no Minecraft entities here):
    # the stand-in records where it flies in the same LAUNCHES list, without touching the round book.
    'com/yourname/radaraddon/rcws/GunPodCbc.java': '''package com.yourname.radaraddon.rcws;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.phys.Vec3;
public final class GunPodCbc {
 public enum Result { FIRED, NO_ROUND, BLOCKED }
 public static Result fire(ServerLevel level,Vec3 from,Vec3 dir,int belt,boolean prox,long ownShip,ServerPlayer owner){
  RcwsRoundService.LAUNCHES.add(new RcwsRoundService.Launch(level.dimKey,from,dir.normalize(),false,ownShip,owner==null?null:owner.getUUID()));
  return Result.FIRED;
 }
 public static Vec3 shipVelPerTick(Object ship,Vec3 at){return Vec3.ZERO;}
}
''',
    'com/yourname/radaraddon/vs2/WorldShipRayHit.java': '''package com.yourname.radaraddon.vs2;
import net.minecraft.world.phys.Vec3;
public record WorldShipRayHit(Vec3 location, WorldShipRayKind kind, long shipId, net.minecraft.core.BlockPos blockPos) {
 public boolean miss(){return kind==WorldShipRayKind.MISS;}
}
''',
    'com/yourname/radaraddon/vs2/FakeShip.java': '''package com.yourname.radaraddon.vs2;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
/** Rigid ship: world = pos + R (yard - yardCenter). R = Ry(yaw) Rx(pitch) Rz(roll). */
public class FakeShip {
 public final long id; public final Vec3 yardCenter; public Vec3 pos; public double radius=1.5;
 public double[] r={1,0,0,0,1,0,0,0,1};
 public FakeShip(long id,Vec3 yardCenter,Vec3 pos){this.id=id;this.yardCenter=yardCenter;this.pos=pos;}
 public void rot(double yaw,double pitch,double roll){
  double a=Math.toRadians(yaw),b=Math.toRadians(pitch),c=Math.toRadians(roll);
  double[] ry={Math.cos(a),0,Math.sin(a),0,1,0,-Math.sin(a),0,Math.cos(a)};
  double[] rx={1,0,0,0,Math.cos(b),-Math.sin(b),0,Math.sin(b),Math.cos(b)};
  double[] rz={Math.cos(c),-Math.sin(c),0,Math.sin(c),Math.cos(c),0,0,0,1};
  r=mul(mul(ry,rx),rz);
 }
 static double[] mul(double[] p,double[] q){double[] o=new double[9];
  for(int i=0;i<3;i++)for(int j=0;j<3;j++){double s=0;for(int k=0;k<3;k++)s+=p[i*3+k]*q[k*3+j];o[i*3+j]=s;}return o;}
 public Vec3 dir(Vec3 d){return new Vec3(r[0]*d.x+r[1]*d.y+r[2]*d.z,r[3]*d.x+r[4]*d.y+r[5]*d.z,r[6]*d.x+r[7]*d.y+r[8]*d.z);}
 public Vec3 inv(Vec3 d){return new Vec3(r[0]*d.x+r[3]*d.y+r[6]*d.z,r[1]*d.x+r[4]*d.y+r[7]*d.z,r[2]*d.x+r[5]*d.y+r[8]*d.z);}
 public Vec3 toWorld(Vec3 yard){return pos.add(dir(yard.subtract(yardCenter)));}
 public Vec3 toYard(Vec3 world){return yardCenter.add(inv(world.subtract(pos)));}
 public AABB yardBox(){return new AABB(yardCenter.x-64,yardCenter.y-64,yardCenter.z-64,yardCenter.x+64,yardCenter.y+64,yardCenter.z+64);}
 public AABB worldBox(){return new AABB(pos.x-4,pos.y-4,pos.z-4,pos.x+4,pos.y+4,pos.z+4);}
}
''',
    'com/yourname/radaraddon/vs2/VS2ReflectionHelper.java': '''package com.yourname.radaraddon.vs2;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
public class VS2ReflectionHelper {
 public static final List<FakeShip> SHIPS=new ArrayList<>();
 public static boolean isVS2Present(){return true;}
 public static boolean isLiveMinecraftLevel(Level l){return l!=null;}
 public static Object getShipManagingPos(Level l,BlockPos p){
  for(FakeShip s:SHIPS) if(s.yardBox().contains(p.getX()+0.5,p.getY()+0.5,p.getZ()+0.5)) return s; return null;}
 public static List<Object> getAllShips(Level l){return new ArrayList<>(SHIPS);}
 public static AABB getShipyardAABB(Object s){return ((FakeShip)s).yardBox();}
 public static AABB getShipAABB(Object s){return ((FakeShip)s).worldBox();}
 public static long getShipId(Object s){return s instanceof FakeShip f?f.id:0L;}
 public static Object getLoadedShipById(Level l,long id){for(FakeShip s:SHIPS) if(s.id==id) return s; return null;}
 public static Object getShipById(Level l,long id){return getLoadedShipById(l,id);}
 public static Vec3 getShipPos(Object s){return s instanceof FakeShip f?f.pos:null;}
 public static Vec3 shipyardPosToWorld(Object s,double x,double y,double z){return s instanceof FakeShip f?f.toWorld(new Vec3(x,y,z)):null;}
 public static Vec3 worldPosToShipyard(Object s,double x,double y,double z){return s instanceof FakeShip f?f.toYard(new Vec3(x,y,z)):null;}
 public static Vec3 transformDirectionToWorld(Object s,Vec3 d){return d==null?null:transformDirectionToWorld(s,d.x,d.y,d.z);}
 public static Vec3 transformDirectionToWorld(Object s,double x,double y,double z){return s instanceof FakeShip f?f.dir(new Vec3(x,y,z)):null;}
}
''',
    'com/yourname/radaraddon/vs2/WorldShipRayClip.java': '''package com.yourname.radaraddon.vs2;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
/** Ships are spheres of FakeShip.radius at their world position; the ground is the plane y = GROUND_Y. */
public class WorldShipRayClip {
 public record Call(Vec3 from, Vec3 to, long skip) {}
 public static final List<Call> CALLS=new ArrayList<>();
 public static double GROUND_Y=Double.NEGATIVE_INFINITY;
 public static WorldShipRayHit clip(Level level,Vec3 from,Vec3 to,long skip){
  CALLS.add(new Call(from,to,skip));
  Vec3 d=to.subtract(from); double len=d.length(); Vec3 u=d.scale(1.0/len);
  double best=len; WorldShipRayHit hit=null;
  for(FakeShip s:VS2ReflectionHelper.SHIPS){
   if(s.id==skip) continue;
   Vec3 oc=from.subtract(s.pos); double b=oc.dot(u); double c=oc.lengthSqr()-s.radius*s.radius; double disc=b*b-c;
   if(disc<0) continue; double t=-b-Math.sqrt(disc); if(t<0||t>=best) continue;
   best=t; hit=new WorldShipRayHit(from.add(u.scale(t)),WorldShipRayKind.SHIP,s.id,null);
  }
  if(u.y<-1e-9){double t=(GROUND_Y-from.y)/u.y; if(t>=0&&t<best){best=t;hit=new WorldShipRayHit(from.add(u.scale(t)),WorldShipRayKind.BLOCK,0L,null);}}
  return hit!=null?hit:new WorldShipRayHit(to,WorldShipRayKind.MISS,0L,null);
 }
}
''',
}

HARNESS = r'''
package com.yourname.radaraddon.rcws;
import com.yourname.radaraddon.network.RcwsActionPacket;
import com.yourname.radaraddon.vs2.FakeShip;
import com.yourname.radaraddon.vs2.VS2ReflectionHelper;
import com.yourname.radaraddon.vs2.WorldShipRayClip;
import com.yourname.radaraddon.world.ExistingBlockEntities;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.network.NetworkEvent;

public class RcwsWorldAimChecks {
  static int n;
  static void check(boolean c,String m){ if(!c) throw new AssertionError(m); n++; }
  static final Vec3 YARD_A=new Vec3(28100000.5,64.5,28100000.5);
  static final Vec3 YARD_B=new Vec3(28000000.5,64.5,28000000.5);
  static final Vec3 YARD_C=new Vec3(28200000.5,64.5,28200000.5);
  static final BlockPos AT_B=new BlockPos(28000004,65,28000002);

  public static void main(String[] a){
    String only=a.length>0?a[0]:"all";
    if(only.equals("all")||only.equals("pure")) pure();
    if(only.equals("all")||only.equals("remote")) remoteFire();
    if(only.equals("all")||only.equals("stab")) stabilise();
    if(only.equals("all")||only.equals("lock")) lock();
    if(only.equals("all")||only.equals("full")) refuseWhenFull();
    if(only.equals("all")||only.equals("packet")) packet();
    if(only.equals("all")||only.equals("crew")) crew();
    System.out.println("rcws world aim: "+n+" checks passed ("+only+")");
  }

  static RcwsBallistics.Vec3d v(Vec3 p){return new RcwsBallistics.Vec3d(p.x,p.y,p.z);}
  static Vec3 mc(RcwsBallistics.Vec3d p){return new Vec3(p.x(),p.y(),p.z());}
  static double angle(Vec3 a,Vec3 b){double c=a.normalize().dot(b.normalize());return Math.toDegrees(Math.acos(Math.max(-1,Math.min(1,c))));}
  static double miss(Vec3 o,Vec3 d,Vec3 p){Vec3 u=d.normalize();Vec3 w=p.subtract(o);double t=w.dot(u);if(t<0)return w.length();return w.subtract(u.scale(t)).length();}
  static RcwsAimFrame frame(FakeShip s){return new RcwsShipFrame(s);}

  static void reset(){
    VS2ReflectionHelper.SHIPS.clear(); WorldShipRayClip.CALLS.clear(); WorldShipRayClip.GROUND_Y=Double.NEGATIVE_INFINITY;
    RcwsRoundService.LAUNCHES.clear(); RcwsRoundBook.clearAll(); ExistingBlockEntities.AT.clear();
  }
  static FakeShip ship(long id,Vec3 yard,Vec3 pos){FakeShip s=new FakeShip(id,yard,pos);VS2ReflectionHelper.SHIPS.add(s);return s;}
  static RcwsStationBlockEntity heavyAt(BlockPos pos,ServerLevel level){
    RcwsStationBlockEntity st=new RcwsStationBlockEntity(pos,new BlockState(new HeavyRcwsBlock()).with(MgRcwsBlock.FACING,Direction.NORTH));
    st.setLevel(level); ExistingBlockEntities.AT.put(pos,st); st.look(); // rest pose (ensureAimed) before reading yaw/pitch
    return st;
  }
  static RcwsStationBlockEntity mgAt(BlockPos pos,ServerLevel level){
    RcwsStationBlockEntity st=new RcwsStationBlockEntity(pos,new BlockState(new MgRcwsBlock()).with(MgRcwsBlock.FACING,Direction.NORTH));
    st.setLevel(level); ExistingBlockEntities.AT.put(pos,st); st.look();
    return st;
  }
  static Vec3 eye(RcwsStationBlockEntity st,FakeShip s){return s.toWorld(RcwsMountPose.optic(st.getBlockPos(),st.getBlockState(),st.yaw(),st.pitch()));}
  static Vec3 sight(RcwsStationBlockEntity st,FakeShip s){return s.dir(RcwsMountPose.look(st.yaw(),st.pitch())).normalize();}
  static float[] worldYawPitch(Vec3 dir){return RcwsAimSolver.yawPitch(v(dir),0F);}

  // Real crew bridge + real station/solver; only world, ship pose and ray boundaries are fixtures.
  static void crew(){
    reset();var level=new ServerLevel("minecraft:overworld");
    var B=ship(2,YARD_B,new Vec3(100,70,-50));B.rot(67,12,8);
    var st=heavyAt(AT_B,level);RcwsCrewControl.begin(st,level);
    var target=new Vec3(150,66,-20);
    for(int i=0;i<160;i++){
      level.gameTime++;RcwsCrewControl.service(st);float yaw=st.yaw(),pitch=st.pitch();
      check(RcwsCrewControl.aim(st,level,target,level.gameTime),"crew accepts a finite target in world coordinates");
      check(Math.abs(RcwsAimSolver.wrap(st.yaw()-yaw))<=RcwsCrewServo.YAW_PER_TICK+.01F
          && Math.abs(st.pitch()-pitch)<=RcwsCrewServo.PITCH_PER_TICK+.01F,"real station follows rate-limited local servo");
      float afterYaw=st.yaw(),afterPitch=st.pitch();
      check(!RcwsCrewControl.aim(st,level,target.add(0,40,0),level.gameTime)
          && st.yaw()==afterYaw && st.pitch()==afterPitch,"second weapon channel cannot steer same station twice in a tick");
    }
    check(angle(st.worldLook(),target.subtract(st.worldMuzzle()))<.05,"crew bridge converges on rolled/pitched own ship target");
    check(!RcwsCrewControl.aim(st,level,new Vec3(Double.NaN,0,0),++level.gameTime),"crew bridge refuses invalid target");
    st.toggleLaser(level);check(st.lasing(),"original laser enabled");RcwsCrewControl.end(st,level);
    check(!st.lasing()&&st.lockShip()==0,"release clears old designation and illumination");
  }

  // ---- pure solver / state ----
  static void pure(){
    for(int y=-180;y<180;y+=15) for(int p=-85;p<=85;p+=17){
      float[] back=RcwsAimSolver.yawPitch(RcwsAimSolver.look(y,p),0F);
      check(Math.abs(RcwsAimSolver.wrap(back[0]-y))<1e-3&&Math.abs(back[1]-p)<1e-3,"look/yawPitch round trip "+y+","+p);
      Vec3 mcLook=RcwsMountPose.look(y,p); check(angle(mcLook,mc(RcwsAimSolver.look(y,p)))<1e-3,"solver look == RcwsMountPose.look "+y+","+p);
    }
    check(RcwsAimSolver.yawPitch(new RcwsBallistics.Vec3d(0,-1,0),33F)[0]==33F,"straight down keeps the current yaw");
    check(RcwsAimSolver.wrap(190F)==-170F&&RcwsAimSolver.wrap(-180F)==-180F&&RcwsAimSolver.wrap(180F)==-180F,"wrap like Mth.wrapDegrees");
    FakeShip s=new FakeShip(9,YARD_B,new Vec3(0,70,0)); s.rot(90,0,12);
    RcwsBallistics.Vec3d want=new RcwsBallistics.Vec3d(0.3,-0.2,0.93).normalize();
    float[] m=RcwsAimSolver.mount(want,frame(s),0F,-90F,90F,0F,0F);
    check(angle(mc(RcwsAimSolver.worldLook(m[0],m[1],frame(s))),mc(want))<1e-3,"mount -> worldLook returns the world direction");
    RcwsBallistics.Vec3d[] g=RcwsAimSolver.gate(want);
    check(g.length==17&&angle(mc(g[0]),mc(want))<1e-9,"gate: centre first, 16 spokes");
    for(int i=1;i<=8;i++) check(Math.abs(angle(mc(g[i]),mc(want))-0.75)<1e-6,"inner spoke at 0.75 deg");
    for(int i=9;i<=16;i++) check(Math.abs(angle(mc(g[i]),mc(want))-1.5)<1e-6,"outer spoke at 1.5 deg");
    // State machine: follow mode applies a settled direction once, then the gun rides the hull.
    RcwsAimState st=new RcwsAimState();
    st.settle(want,10);
    check(st.steer(10,RcwsBallistics.Vec3d.ZERO,null,want,null)!=null,"follow: settle applies once");
    check(st.steer(11,RcwsBallistics.Vec3d.ZERO,null,want,null)==null,"follow: then rides the hull");
    st.slew(want,20);
    check(st.slewing(23)&&!st.slewing(24),"slew report holds "+RcwsAimState.SLEW_TICKS+" ticks");
    check(st.firstTick(30)&&!st.firstTick(30)&&st.firstTick(31),"serviced once per tick");
    // STB with nothing under the sight holds the world direction.
    RcwsAimState hold=new RcwsAimState(); hold.stab(true);
    RcwsBallistics.Vec3d d1=hold.steer(1,RcwsBallistics.Vec3d.ZERO,null,want,(e,d)->null);
    check(d1!=null&&angle(mc(d1),mc(want))<1e-9,"STB holds the captured direction when the probe misses");
    RcwsBallistics.Vec3d d2=hold.steer(2,new RcwsBallistics.Vec3d(5,0,0),null,new RcwsBallistics.Vec3d(1,0,0),(e,d)->null);
    check(angle(mc(d2),mc(want))<1e-9,"STB ignores where the hull carried the barrel");
    // A lock wins over everything, and lockChanged clears the hand offset.
    hold.lead(3F,-2F); check(hold.leadYaw()==3F&&hold.leadPitch()==-2F,"lead stored");
    RcwsBallistics.Vec3d d3=hold.steer(3,RcwsBallistics.Vec3d.ZERO,new RcwsBallistics.Vec3d(0,0,50),want,null);
    check(angle(mc(d3),new Vec3(0,0,1))<1e-9,"lock point wins");
    hold.lockChanged(); check(hold.leadYaw()==0F&&hold.leadPitch()==0F,"new lock clears lead");
  }

  // ---- remote operation: operator on ship A, station on ship B ----
  static void remoteFire(){
    reset();
    ServerLevel level=new ServerLevel("minecraft:overworld");
    FakeShip A=ship(1,YARD_A,new Vec3(0,70,0)); A.rot(-45,0,0);
    FakeShip B=ship(2,YARD_B,new Vec3(100,70,-50)); B.rot(90,0,8);
    RcwsStationBlockEntity st=heavyAt(AT_B,level);
    check(st.loadGun(100),"load");
    ServerPlayer op=new ServerPlayer(UUID.randomUUID(),new Vec3(1,71,1),level);
    Vec3 target=new Vec3(150,66,-20);
    Vec3 muzzle0=B.toWorld(st.muzzle());
    Vec3 want=target.subtract(muzzle0).normalize();
    // What the client saw at t0 as mount angles; B turns 5 deg before the server handles it.
    float[] oldMount=RcwsAimSolver.mount(v(want),frame(B),st.yaw(),st.pitchFloor(),st.pitchCeil(),0F,0F);
    B.rot(95,0,8);
    st.aim(oldMount[0],oldMount[1]);
    st.fireGun(level,op);
    check(RcwsRoundService.LAUNCHES.size()==1,"baseline shot fired");
    double oldErr=angle(RcwsRoundService.LAUNCHES.get(0).dir(),want);
    check(oldErr>3.0,"baseline (client mount angles) is off by the hull turn, err="+oldErr);
    System.out.println("baseline: client mount angles miss by "+String.format("%.2f",oldErr)+" deg when the hull turns 5 deg");
    level.gameTime+=40;
    // R2: the client reports the world direction; the server converts with its own pose of B.
    // The operator lays the cross on the target (the muzzle swings with the barrel, so twice).
    for(int i=0;i<3;i++){
      want=target.subtract(B.toWorld(st.muzzle())).normalize();
      float[] wp=worldYawPitch(want);
      st.aimWorld(level,wp[0],wp[1],false);
    }
    st.fireGun(level,op);
    check(RcwsRoundService.LAUNCHES.size()==2,"R2 shot fired");
    RcwsRoundService.Launch shot=RcwsRoundService.LAUNCHES.get(1);
    Vec3 stationMuzzle=B.toWorld(st.muzzle());
    check(shot.from().distanceTo(stationMuzzle)<1e-6,"remote fire leaves the station ship's muzzle, off by "+shot.from().distanceTo(stationMuzzle));
    check(angle(shot.dir(),want)<0.01,"remote fire flies the reported world direction, err="+angle(shot.dir(),want));
    check(miss(shot.from(),shot.dir(),target)<0.5,"remote fire passes the target, miss="+miss(shot.from(),shot.dir(),target));
    check(shot.ownShip()==2L,"own-ship skip is the station ship");
    // Missile path uses the same frame.
    level.gameTime+=60;
    RcwsHeatGuide.lastFrom=null;
    st.fireHeat(level,op);
    check(op.messages.stream().anyMatch(m->m.contains("没有导弹")),"no missiles loaded -> refused");
  }

  // ---- server stabiliser: hold a ground point while B turns and moves ----
  static void stabilise(){
    reset();
    WorldShipRayClip.GROUND_Y=40.0;
    ServerLevel level=new ServerLevel("minecraft:overworld");
    FakeShip B=ship(2,YARD_B,new Vec3(100,70,-50));
    RcwsStationBlockEntity st=heavyAt(AT_B,level);
    Vec3 P=new Vec3(130,40,-10);
    st.setStab(true);
    Vec3 want=P.subtract(eye(st,B)).normalize();
    float[] wp=worldYawPitch(want);
    st.aimWorld(level,wp[0],wp[1],false);
    float y0=st.yaw(), p0=st.pitch();
    double worst=0;
    double yaw=0;
    for(int t=1;t<=40;t++){
      B.pos=B.pos.add(0.5,0,0.3); yaw+=2.0; B.rot(yaw,0,5*Math.sin(t/6.0));
      level.gameTime++;
      st.serviceAim();
      worst=Math.max(worst,miss(eye(st,B),sight(st,B),P));
    }
    check(worst<0.1,"server STB keeps the sight on the ground point while the hull turns 80 deg, worst miss="+worst);
    Vec3 rideEye=B.toWorld(RcwsMountPose.optic(st.getBlockPos(),st.getBlockState(),y0,p0));
    double ride=miss(rideEye,B.dir(RcwsMountPose.look(y0,p0)),P);
    check(ride>3.0,"control: riding the hull would miss by "+ride);
    System.out.println("stab: worst miss "+String.format("%.4f",worst)+" (riding the hull: "+String.format("%.1f",ride)+")");
    st.setStab(false);
    float y1=st.yaw(); B.rot(yaw+10,0,0); level.gameTime++; st.serviceAim();
    check(st.yaw()==y1,"STB off: mount angles stay, the gun rides the hull");
  }

  // ---- lock: gate capture along the server sight, track with B turning, hand offset ----
  static void lock(){
    reset();
    ServerLevel level=new ServerLevel("minecraft:overworld");
    FakeShip B=ship(2,YARD_B,new Vec3(100,70,-50));
    FakeShip C=ship(3,YARD_C,new Vec3(102,72,10)); C.radius=1.4;
    RcwsStationBlockEntity st=heavyAt(AT_B,level);
    for(int i=0;i<2;i++){
      float[] wp=worldYawPitch(C.pos.subtract(B.toWorld(st.muzzle())));
      st.aimWorld(level,wp[0],wp[1],false);
    }
    float[] at=worldYawPitch(C.pos.subtract(B.toWorld(st.muzzle())));
    st.aimWorld(level,at[0]+2.3F,at[1],false);
    WorldShipRayClip.CALLS.clear();
    st.lockAlongSight(level);
    check(st.lockShip()==3L,"gate captures the ship 2.3 deg off the centre ray");
    check(WorldShipRayClip.CALLS.size()>1,"centre ray alone missed; gate rays used: "+WorldShipRayClip.CALLS.size());
    Vec3 muzzle=B.toWorld(st.muzzle());
    for(WorldShipRayClip.Call c:WorldShipRayClip.CALLS){
      check(c.from().distanceTo(muzzle)<1e-6,"lock rays start at the station ship's muzzle");
      check(c.skip()==2L,"lock rays skip the station's own ship");
    }
    double worst=0, yaw=0;
    for(int t=1;t<=30;t++){
      C.pos=C.pos.add(2.5,0.3,0); yaw+=1.5; B.rot(yaw,0,0);
      level.gameTime++;
      st.serviceAim();
      Vec3 lp=C.toWorld(new Vec3(st.lockLx(),st.lockLy(),st.lockLz()));
      worst=Math.max(worst,miss(eye(st,B),sight(st,B),lp));
    }
    check(worst<0.1,"server lock tracking holds the lock point while both ships move, worst miss="+worst);
    st.setLead(2.0F,-1.0F);
    level.gameTime++;
    st.serviceAim();
    Vec3 lp=C.toWorld(new Vec3(st.lockLx(),st.lockLy(),st.lockLz()));
    float[] track=RcwsAimSolver.mount(v(lp.subtract(eye(st,B))),frame(B),st.yaw(),st.pitchFloor(),st.pitchCeil(),0F,0F);
    check(Math.abs(RcwsAimSolver.wrap(st.yaw()-track[0])-2.0F)<0.05F&&Math.abs((st.pitch()-track[1])+1.0F)<0.05F,
        "hand offset rides on the lock: dyaw="+RcwsAimSolver.wrap(st.yaw()-track[0])+" dpitch="+(st.pitch()-track[1]));
    WorldShipRayClip.CALLS.clear();
    float[] away=worldYawPitch(new Vec3(-1,0,0));
    st.setLead(0F,0F);
    // Re-press F with nothing in the gate drops the lock; the lock path ignores world aim while locked.
    C.pos=C.pos.add(0,200,0);
    st.lockAlongSight(level);
    check(st.lockShip()==0L,"F with nothing in the gate drops the lock");
    st.aimWorld(level,away[0],away[1],false);
    check(angle(sight(st,B),new Vec3(-1,0,0))<0.01,"after unlock the world aim drives the gun again");
  }

  // ---- shell store: per dimension, refuse when full, never drop a flying round (MG; GP-1 cannon is CBC) ----
  static void refuseWhenFull(){
    reset();
    ServerLevel over=new ServerLevel("minecraft:overworld");
    ServerLevel nether=new ServerLevel("minecraft:the_nether");
    FakeShip B=ship(2,YARD_B,new Vec3(100,70,-50));
    RcwsStationBlockEntity st=mgAt(AT_B,over);
    check(st.loadGun(100),"load");
    for(int i=1;i<=RcwsRoundBook.CAP;i++){
      check(RcwsRoundBook.occupy("minecraft:overworld",new RcwsRound(i,RcwsRound.CANNON,"minecraft:overworld",
          RcwsBallistics.Vec3d.ZERO,RcwsBallistics.Vec3d.ZERO,false,0L,null,0L)),"fill "+i);
    }
    ServerPlayer op=new ServerPlayer(UUID.randomUUID(),new Vec3(1,71,1),over);
    st.fireGun(over,op);
    java.util.HashSet<Integer> ids=new java.util.HashSet<>();
    for(RcwsRound r:RcwsRoundBook.list("minecraft:overworld")) ids.add(r.id);
    boolean all=true; for(int i=1;i<=RcwsRoundBook.CAP;i++) all&=ids.contains(i);
    check(all,"full dimension: no flying round was dropped");
    check(RcwsRoundService.LAUNCHES.isEmpty(),"full dimension: shot refused");
    check(RcwsRoundBook.count("minecraft:overworld")==RcwsRoundBook.CAP,"full dimension: still exactly CAP rounds");
    check(st.gunAmmo()==100,"refused shot keeps the ammo, ammo="+st.gunAmmo());
    // GP-1: a heavy cannon on the same full dimension still fires (its CBC round is not a logical round).
    RcwsStationBlockEntity heavy=heavyAt(new BlockPos(AT_B.getX(),AT_B.getY()+3,AT_B.getZ()),over);
    check(heavy.loadGun(100),"load heavy");
    heavy.fireGun(over,op);
    check(RcwsRoundService.LAUNCHES.size()==1&&heavy.gunAmmo()==99,"full book: heavy cannon still fires a CBC round");
    check(RcwsRoundBook.count("minecraft:overworld")==RcwsRoundBook.CAP,"heavy cannon never occupies the round book");
    RcwsRoundService.LAUNCHES.clear();
    check(op.messages.stream().anyMatch(m->m.contains("弹道饱和")),"operator is told 弹道饱和");
    check(st.gunLeft()>0,"refused station waits before retrying");
    // Another dimension is a separate book.
    RcwsStationBlockEntity st2=mgAt(new BlockPos(10,64,10),nether);
    check(st2.loadGun(100),"load nether");
    st2.fireGun(nether,op);
    check(RcwsRoundService.LAUNCHES.size()==1&&RcwsRoundBook.count("minecraft:the_nether")==1,"other dimension still fires");
    check(RcwsRoundService.LAUNCHES.get(0).from().distanceTo(Vec3.atCenterOf(new BlockPos(10,64,10)))<4,"ground station fires from its block (identity frame)");
    RcwsRoundBook.unload("minecraft:overworld");
    check(RcwsRoundBook.count("minecraft:overworld")==0&&RcwsRoundBook.count("minecraft:the_nether")==1,"unloading one dimension leaves the other");
    over.gameTime+=40;
    st.fireGun(over,op);
    check(RcwsRoundService.LAUNCHES.size()==2&&RcwsRoundBook.count("minecraft:overworld")==1,"freed dimension accepts again");
    RcwsRoundBook.clearAll();
    check(RcwsRoundBook.count("minecraft:overworld")==0&&RcwsRoundBook.count("minecraft:the_nether")==0,"server stop clears every dimension");
  }

  // ---- real RcwsActionPacket from an operator on ship A ----
  static void packet(){
    reset();
    ServerLevel level=new ServerLevel("minecraft:overworld");
    FakeShip A=ship(1,YARD_A,new Vec3(0,70,0)); A.rot(-45,0,0);
    FakeShip B=ship(2,YARD_B,new Vec3(100,70,-50)); B.rot(90,0,8);
    RcwsStationBlockEntity st=heavyAt(AT_B,level);
    check(st.loadGun(100),"load");
    ServerPlayer op=new ServerPlayer(UUID.randomUUID(),new Vec3(1,71,1),level);
    op.containerMenu=new RcwsStationMenu(AT_B);
    Vec3 target=new Vec3(150,66,-20);
    Vec3 want=target.subtract(B.toWorld(st.muzzle())).normalize();
    float[] wp=worldYawPitch(want);
    RcwsActionPacket aim=new RcwsActionPacket(AT_B,RcwsActionPacket.AIM_SETTLE,wp[0],wp[1]);
    FriendlyByteBuf buf=new FriendlyByteBuf(); RcwsActionPacket.encode(aim,buf); buf.flip();
    RcwsActionPacket back=RcwsActionPacket.decode(buf);
    check(back.op==RcwsActionPacket.AIM_SETTLE&&back.a==wp[0]&&back.b==wp[1]&&back.pos.equals(AT_B),"aim op round trip");
    RcwsActionPacket.handle(back,()->new NetworkEvent.Context(op));
    check(angle(sight(st,B),want)<0.01,"op 9 points the station at the world direction through ship B");
    float y=st.yaw(), p=st.pitch();
    RcwsActionPacket.handle(new RcwsActionPacket(AT_B,0,37F,12F),()->new NetworkEvent.Context(op));
    check(st.yaw()==y&&st.pitch()==p,"retired op 0 (client mount angles) is ignored");
    RcwsActionPacket.handle(new RcwsActionPacket(AT_B,1,0F,0F),()->new NetworkEvent.Context(op));
    check(RcwsRoundService.LAUNCHES.size()==1,"op 1 fires");
    RcwsRoundService.Launch shot=RcwsRoundService.LAUNCHES.get(0);
    check(shot.from().distanceTo(B.toWorld(st.muzzle()))<1e-6&&angle(shot.dir(),want)<0.01,"op 1 from an operator on ship A fires along ship B's barrel");
    RcwsActionPacket.handle(new RcwsActionPacket(AT_B,RcwsActionPacket.STAB,1F,0F),()->new NetworkEvent.Context(op));
    check(st.stab(),"op 10 turns STB on");
    RcwsActionPacket.handle(new RcwsActionPacket(AT_B,RcwsActionPacket.STAB,0F,0F),()->new NetworkEvent.Context(op));
    check(!st.stab(),"op 10 turns STB off");
    RcwsActionPacket.handle(new RcwsActionPacket(AT_B,RcwsActionPacket.AIM_SLEW,Float.NaN,0F),()->new NetworkEvent.Context(op));
    check(st.yaw()==y&&st.pitch()==p,"non-finite world aim is ignored");
    ServerPlayer stranger=new ServerPlayer(UUID.randomUUID(),new Vec3(1,71,1),level);
    RcwsActionPacket.handle(new RcwsActionPacket(AT_B,RcwsActionPacket.AIM_SETTLE,wp[0]+40F,wp[1]),()->new NetworkEvent.Context(stranger));
    check(st.yaw()==y,"a player without the station's menu cannot aim it");
  }
}
'''

MUTATIONS = [
    (
        'operator ship',
        'remote',
        'rcws/RcwsStationBlockEntity.java',
        [(
            '        boolean cannon = heavy();\n        Vec3 from = stationMuzzle(level);\n        Vec3 dir = stationLook(level);',
            '        boolean cannon = heavy();\n        RcwsAimFrame opFrame = demoRiderFrame(owner, level);\n'
            '        Vec3 from = mc(RcwsAimSolver.worldPoint(v(muzzle()), opFrame));\n'
            '        Vec3 dir = mc(RcwsAimSolver.worldLook(yaw, pitch, opFrame));',
        ), (
            '    public Vec3 worldMuzzle() {',
            '    /** Demo only: the pre-R2 riderShip lookup (the operator\'s ship). */\n'
            '    private RcwsAimFrame demoRiderFrame(ServerPlayer owner, ServerLevel level) {\n'
            '        if (owner == null) return stationFrame(level);\n'
            '        Object ship = VS2ReflectionHelper.getShipManagingPos(owner.level(), owner.blockPosition());\n'
            '        if (ship == null) {\n'
            '            for (Object each : VS2ReflectionHelper.getAllShips(owner.level())) {\n'
            '                net.minecraft.world.phys.AABB box = VS2ReflectionHelper.getShipAABB(each);\n'
            '                if (box != null && box.inflate(8.0).contains(owner.position())) { ship = each; break; }\n'
            '            }\n'
            '        }\n'
            '        return ship == null ? stationFrame(level) : new RcwsShipFrame(ship);\n'
            '    }\n\n'
            '    public Vec3 worldMuzzle() {',
        )],
        'remote fire leaves the station ship',
    ),
    (
        'drop oldest',
        'full',
        'rcws/RcwsRoundBook.java',
        [(
            '        return count(dim) < CAP;',
            '        return true;',
        ), (
            '        if (list.size() >= CAP) return false;',
            '        if (list.size() >= CAP) list.remove(0);',
        )],
        'no flying round was dropped',
    ),
    (
        'no server stabiliser',
        'stab',
        'rcws/RcwsStationBlockEntity.java',
        [(
            '        if (!aimState.firstTick(now)) return;\n        steer(sl, now);',
            '        if (!aimState.firstTick(now)) return;',
        )],
        'server STB keeps the sight on the ground point',
    ),
]


def build(work: Path, patches=None, rel=None):
    src = work / 'src'
    if src.exists():
        shutil.rmtree(src)
    for r, text in STUBS.items():
        path = src / r
        path.parent.mkdir(parents=True, exist_ok=True)
        path.write_text(text, encoding='utf-8')
    for r in REAL:
        path = src / (P + r)
        path.parent.mkdir(parents=True, exist_ok=True)
        text = (JAVA / (P + r)).read_text(encoding='utf-8')
        if patches and r == rel:
            for old, new in patches:
                assert text.count(old) == 1, ('mutation anchor', r, old[:60], text.count(old))
                text = text.replace(old, new)
        path.write_text(text, encoding='utf-8')
    harness = src / (P + 'rcws/RcwsWorldAimChecks.java')
    harness.write_text(HARNESS, encoding='utf-8')
    classes = work / 'classes'
    if classes.exists():
        shutil.rmtree(classes)
    classes.mkdir()
    cmd = [tool('javac'), '--release', '17', '-encoding', 'UTF-8', '-nowarn', '-d', str(classes),
           *map(str, sorted(src.rglob('*.java')))]
    subprocess.run(cmd, check=True)
    return classes


def run(classes: Path, group: str):
    return subprocess.run([tool('java'), '-cp', str(classes), 'com.yourname.radaraddon.rcws.RcwsWorldAimChecks', group],
                          capture_output=True, text=True, encoding='utf-8')


def source_checks():
    n = 0

    def ok(cond, msg):
        nonlocal n
        assert cond, msg
        n += 1

    read = lambda r: (JAVA / (P + r)).read_text(encoding='utf-8')
    rcws_net = read('network/RcwsNetwork.java')
    ok(re.search(r'PROTOCOL\s*=\s*"3"', rcws_net), 'rcws channel protocol 3')
    ok(re.findall(r'registerMessage\(id\+\+,\s*(\w+)\.class', rcws_net)
       == ['RcwsActionPacket', 'RequestEnterCannonTurretPacket', 'RcwsShotPacket', 'RcwsImpactPacket'],
       'rcws channel ids unchanged; no new packet')
    main = read('network/RadarAddonNetwork.java')
    ok('PROTOCOL_VERSION = "380"' in main, 'integration main channel protocol 380 (verified at crew RCWS baseline 3f0bb2290; unchanged by crew tools)')
    ok(len(re.findall(r'\.registerMessage\(\s*id\+\+', main)) == 251, 'current integration main channel has 251 literal registrations')
    ok(re.search(r'PROTOCOL\s*=\s*"15"', read('network/ExtNetwork.java')), 'integration ext channel 15 (UUID rack visual; unchanged by crew tools)')
    be = read('rcws/RcwsStationBlockEntity.java')
    ok('riderShip' not in be and 'owner.level()' not in be and 'owner.blockPosition()' not in be,
       'station BE never resolves the operator ship')
    for name in ('public void fireGun(', 'public void fireHeat(', 'public void lockAlongSight(', 'private void refreshLaser('):
        body = be[be.index(name):]
        body = body[:body.index('\n    }\n')]
        ok('stationMuzzle(level)' in body and 'stationLook(level)' in body, name + ' uses the station frame')
    # GV-19 (user 11-05 "IFV的炮塔好像不会动"): a ship station turned by the ground AI (no operator) reaches the players near the ship
    flush = be[be.index('private void flushSync() {'):]
    flush = flush[:flush.index('\n    }\n')]
    ok('boolean watcher = seen != null' in flush and 'WATCH_RANGE * WATCH_RANGE' in flush and '!operator && !watcher' in flush,
       'ship station turns go to nearby players, not only the operator')
    ok('if (!yard && broadcast) {' in flush, 'a yard cell is still never broadcast to the whole server')
    menu = read('rcws/RcwsStationMenu.java')
    ok('station.serviceAim();' in menu, 'menu services the server aim every tick')
    pkt = read('network/RcwsActionPacket.java')
    ok('station.aim(' not in pkt, 'packet no longer takes client mount angles')
    ok('fireGun(yard, player)' in pkt and 'fireHeat(yard, player)' in pkt, 'fire uses the station level')
    screen = (JAVA / (P + 'client/screen/RcwsStationScreen.java')).read_text(encoding='utf-8')
    ok('send(0,' not in screen, 'screen no longer sends mount angles')
    for op in ('AIM_SLEW', 'AIM_SETTLE', 'STAB', 'LEAD'):
        ok('RcwsActionPacket.' + op in screen, 'screen sends ' + op)
    svc = read('rcws/RcwsRoundService.java')
    launch = svc[svc.index('long ownShip, UUID owner, long stationKey) {'):]
    ok('if (!canAccept(dim)) return false;' in launch and 'if (!occupy(dim, round)) return false;' in launch,
       'real launch refuses (the test stand-in mirrors this)')
    ok(re.search(r'LevelEvent\.Unload event\)\s*\{\s*if \(event\.getLevel\(\) instanceof ServerLevel level\) unload\(dimOf\(level\)\);', svc),
       'dimension unload clears that dimension')
    ok(re.search(r'ServerStoppingEvent event\)\s*\{\s*clearAll\(\);', svc), 'server stop clears all')
    book = read('rcws/RcwsRoundBook.java')
    ok('remove(0)' not in book and 'if (list.size() >= CAP) return false;' in book, 'book refuses, never FIFO')
    shell = read('rcws/RcwsShellFlight.java')
    ok('FLYING' not in shell and '> 48' not in shell, 'old 48-shell global list is gone')
    return n


def main():
    n = source_checks()
    print(f'source checks: {n} passed')
    with tempfile.TemporaryDirectory(prefix='rcws-world-aim-') as directory:
        work = Path(directory)
        classes = build(work)
        res = run(classes, 'all')
        sys.stdout.write(res.stdout)
        if res.returncode != 0:
            sys.stderr.write(res.stderr)
            raise SystemExit('rcws world aim checks failed')
        for name, group, rel, patches, expect in MUTATIONS:
            mwork = work / ('m-' + name.replace(' ', '-'))
            mwork.mkdir()
            mclasses = build(mwork, patches, rel)
            mres = run(mclasses, group)
            text = mres.stdout + mres.stderr
            if mres.returncode == 0 or expect not in text:
                sys.stdout.write(text)
                raise SystemExit(f'demo "{name}" did not fail on "{expect}"')
            line = next((ln for ln in text.splitlines() if 'AssertionError' in ln), '').strip()
            print(f'demo: {name} -> {group} fails: {line}')
    print('NOT_RUN: Forge/VS runtime, client screen (no MC classes here); compile with Gradle and test in game')


if __name__ == '__main__':
    main()
