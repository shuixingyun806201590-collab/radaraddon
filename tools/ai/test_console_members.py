"""PL-008 D1 (TK-007 1.2/1.4/1.5/3.7/3.8): console membership BFS, placement verdicts, core recompute,
NBT round trip, layout snapshot, carried drop data, panel load audit, channel (0/2/3/4 after the D1+D2a merge, +6 seat with D5, protocol 2).
Integration section (feat/pl008-int): the merged panel BE keeps BOTH sides -- D1 CorePos/audit/layout and D2a
typed Parts/lease/dirty cells/value flush; PanelSync carries typed parts + CorePos; part census follows core members.
Compiles the REAL production classes in console/ (D1 + D2a part layer) against minimal stubs and runs them;
core Minecraft types (Direction/BlockPos/NBT/byte-exact FriendlyByteBuf) come from console_fixtures.
Run: python tools/ai/test_console_members.py   (fails on code before D1: the classes do not exist)
"""
from pathlib import Path
import shutil
import console_fixtures as fx
import subprocess
import sys

ROOT = Path(__file__).resolve().parents[2]
OUT = ROOT / 'build/console-members-test'
SRC = ROOT / 'src/main/java/com/yourname/radaraddon/console'
PROD = ['ConsoleNodeKind', 'ConsoleScan', 'ConsoleMeasure', 'ConsolePlaceVerdict', 'ConsoleMembers',
        'ConsoleCoreBlockEntity', 'ConsolePanelBlockEntity', 'ConsolePanelAudit', 'ConsoleAuditEntry', 'ConsoleLog',
        'ConsoleNetwork', 'ConsolePanelSyncPacket', 'ConsoleCoreSyncPacket',
        # D2a part layer, needed by the merged panel BE / channel (feat/pl008-int)
        'ConsolePanelKind', 'ConsoleFaceFrame', 'ConsoleHit', 'ConsolePartPortSpec', 'ConsolePartField', 'ConsoleAct',
        'ConsolePartType', 'ConsolePartTypes', 'ConsoleAntMsg', 'ConsolePart', 'ConsolePanelParts', 'ConsolePartLease',
        'ConsoleActPacket', 'ConsoleValueEntry', 'ConsoleValuePacket', 'ConsoleValueFlush', 'ConsolePartCensus',
        # D2b wiring layer held by the core BE (feat/pl008-d2b-wiring)
        'ConsoleSignal', 'ConsoleCableEnd', 'ConsoleCable', 'ConsolePort', 'ConsoleCorePorts', 'ConsoleCoreInputs',
        'ConsoleGraphHost', 'ConsoleGraph', 'ConsoleFeedbackPacket', 'ConsolePartPorts', 'ConsolePortLookup',
        'ConsoleCablePath', 'ConsolePortGeometry', 'ConsoleVideoHandle', 'ConsoleCableGeometry',
        # D5: packet 6 is registered by ConsoleNetwork
        'ConsoleSeatRules', 'ConsoleSeatPacket',
        # D3b: the core holds a RadarSetState (pure, radar/) and reads OUT ports from ConsoleRadarPorts; packet 7
        'ConsoleRadarPorts', 'ConsoleRadarLive', 'ConsoleRadarSyncPacket',
        # D6: packet 1 is registered by ConsoleNetwork; the core writes Layout.Seats through ConsoleBlueprint.seatTag
        'ConsoleTemplatePacket', 'ConsoleBlueprint',
        # FC-1: the core holds the fire-control OUT snapshot and reads ext.fc_* OUT ports from the pure table
        'ConsoleFcLive', 'ConsoleFireControlPorts']
# real classes outside console/ (path relative to the mod package)
PROD_EXTRA = ['radar/RadarSetState']

STUBS = {
'org/jetbrains/annotations/Nullable.java': 'package org.jetbrains.annotations;public @interface Nullable{}',
'net/minecraft/core/Direction.java': '''package net.minecraft.core;public enum Direction{DOWN,UP,NORTH,SOUTH,WEST,EAST;
public int get2DDataValue(){return switch(this){case SOUTH->0;case WEST->1;case NORTH->2;case EAST->3;default->-1;};}}''',
'net/minecraft/core/BlockPos.java': '''package net.minecraft.core;public record BlockPos(int x,int y,int z){
public int getX(){return x;}public int getY(){return y;}public int getZ(){return z;}
public BlockPos offset(int a,int b,int c){return new BlockPos(x+a,y+b,z+c);}public BlockPos immutable(){return this;}
public long asLong(){return (((long)x&0x3FFFFFFL)<<38)|(((long)z&0x3FFFFFFL)<<12)|((long)y&0xFFFL);}
public static BlockPos of(long l){return new BlockPos((int)(l>>38),(int)(l<<52>>52),(int)(l<<26>>38));}
public String toShortString(){return x+", "+y+", "+z;}}''',
'net/minecraft/nbt/Tag.java': '''package net.minecraft.nbt;public interface Tag{int TAG_BYTE=1,TAG_INT=3,TAG_LONG=4,TAG_STRING=8,TAG_LIST=9,TAG_COMPOUND=10,TAG_LONG_ARRAY=12;Tag copy();}''',
'net/minecraft/nbt/ListTag.java': '''package net.minecraft.nbt;public class ListTag extends java.util.ArrayList<Tag> implements Tag{
public ListTag copy(){ListTag t=new ListTag();for(Tag x:this)t.add(x.copy());return t;}
public CompoundTag getCompound(int i){return get(i) instanceof CompoundTag c?c:new CompoundTag();}}''',
'net/minecraft/nbt/CompoundTag.java': '''package net.minecraft.nbt;import java.util.*;public class CompoundTag implements Tag{
final Map<String,Object> m=new LinkedHashMap<>();
public void putInt(String k,int v){m.put(k,v);}public int getInt(String k){return m.get(k) instanceof Integer i?i:0;}
public void putByte(String k,byte v){m.put(k,v);}public void putLong(String k,long v){m.put(k,v);}
public void putBoolean(String k,boolean v){m.put(k,(byte)(v?1:0));}public boolean getBoolean(String k){return m.get(k) instanceof Byte b&&b!=0;}
public void putString(String k,String v){m.put(k,v);}public String getString(String k){return m.get(k) instanceof String s?s:"";}
public void putLongArray(String k,long[] v){m.put(k,v.clone());}public long[] getLongArray(String k){return m.get(k) instanceof long[] a?a.clone():new long[0];}
public void put(String k,Tag v){m.put(k,v);}public void remove(String k){m.remove(k);}public boolean isEmpty(){return m.isEmpty();}
public CompoundTag getCompound(String k){return m.get(k) instanceof CompoundTag c?c:new CompoundTag();}
public ListTag getList(String k,int type){return m.get(k) instanceof ListTag l?l:new ListTag();}
public boolean contains(String k,int type){Object v=m.get(k);return switch(type){case TAG_INT->v instanceof Integer;case TAG_LIST->v instanceof ListTag;case TAG_COMPOUND->v instanceof CompoundTag;default->v!=null;};}
public void merge(CompoundTag o){for(var e:o.m.entrySet())m.put(e.getKey(),e.getValue() instanceof Tag t?t.copy():e.getValue());}
public CompoundTag copy(){CompoundTag c=new CompoundTag();for(var e:m.entrySet()){Object v=e.getValue();c.m.put(e.getKey(),v instanceof Tag t?t.copy():v instanceof long[] a?a.clone():v);}return c;}
public boolean equals(Object o){if(!(o instanceof CompoundTag c)||c.m.size()!=m.size())return false;for(var e:m.entrySet()){Object a=e.getValue(),b=c.m.get(e.getKey());if(a instanceof long[] x&&b instanceof long[] y){if(!Arrays.equals(x,y))return false;}else if(!Objects.equals(a,b))return false;}return true;}
public int hashCode(){return m.keySet().hashCode();}}''',
'net/minecraft/nbt/NbtUtils.java': '''package net.minecraft.nbt;public class NbtUtils{public static CompoundTag writeBlockState(net.minecraft.world.level.block.state.BlockState s){CompoundTag t=new CompoundTag();t.putString("Name",s.name());return t;}}''',
'net/minecraft/network/FriendlyByteBuf.java': '''package net.minecraft.network;import java.util.*;public class FriendlyByteBuf{final List<Object> v=new ArrayList<>();int i;public int bytes;
public void writeBlockPos(net.minecraft.core.BlockPos p){v.add(p);bytes+=8;}public net.minecraft.core.BlockPos readBlockPos(){return (net.minecraft.core.BlockPos)v.get(i++);}
public void writeBoolean(boolean b){v.add(b);bytes++;}public boolean readBoolean(){return (Boolean)v.get(i++);}
public void writeNbt(net.minecraft.nbt.CompoundTag t){v.add(t==null?null:t.copy());bytes+=4;}public net.minecraft.nbt.CompoundTag readNbt(){return (net.minecraft.nbt.CompoundTag)v.get(i++);}
public void writeLongArray(long[] a){v.add(a.clone());bytes+=1+8*a.length;}public long[] readLongArray(long[] into,int max){long[] a=(long[])v.get(i++);if(a.length>max)throw new IllegalStateException("too many");return a;}}''',
'net/minecraft/network/protocol/Packet.java': 'package net.minecraft.network.protocol;public interface Packet<T>{}',
'net/minecraft/network/protocol/game/ClientGamePacketListener.java': 'package net.minecraft.network.protocol.game;public interface ClientGamePacketListener{}',
'net/minecraft/world/level/block/state/BlockState.java': '''package net.minecraft.world.level.block.state;public record BlockState(String name,net.minecraft.core.Direction facing){
public BlockState(String n){this(n,net.minecraft.core.Direction.NORTH);}public net.minecraft.core.Direction getValue(Object prop){return facing;}}''',
'net/minecraft/world/level/Level.java': '''package net.minecraft.world.level;public class Level{public boolean isClientSide;public long getGameTime(){return 0;}}''',
'net/minecraft/server/level/ServerLevel.java': '''package net.minecraft.server.level;import java.util.*;import net.minecraft.core.BlockPos;
public class ServerLevel extends net.minecraft.world.level.Level{public long gameTime;public boolean live=true;
public final Map<BlockPos,com.yourname.radaraddon.console.ConsoleNodeKind> kinds=new HashMap<>();
public final Map<BlockPos,Object> bes=new HashMap<>();public final Set<BlockPos> unloaded=new HashSet<>();
public long getGameTime(){return gameTime;}public final ServerChunkCache chunks=new ServerChunkCache();public ServerChunkCache getChunkSource(){return chunks;}
public void put(BlockPos p,com.yourname.radaraddon.console.ConsoleNodeKind k,Object be){kinds.put(p,k);if(be!=null)bes.put(p,be);else bes.remove(p);}
public void clear(BlockPos p){kinds.remove(p);bes.remove(p);}}''',
'net/minecraft/server/level/ServerChunkCache.java': '''package net.minecraft.server.level;public class ServerChunkCache{public final net.minecraft.world.level.chunk.LevelChunk chunk=new net.minecraft.world.level.chunk.LevelChunk();
public net.minecraft.world.level.chunk.LevelChunk getChunkNow(int x,int z){return chunk;}}''',
'net/minecraft/server/level/ServerPlayer.java': 'package net.minecraft.server.level;public class ServerPlayer{public boolean isAlive(){return true;}public boolean isSpectator(){return false;}}',
'net/minecraft/world/level/block/entity/BlockEntity.java': '''package net.minecraft.world.level.block.entity;import net.minecraft.core.BlockPos;import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.level.Level;import net.minecraft.world.level.block.state.BlockState;
public class BlockEntity{protected final BlockPos worldPosition;protected Level level;private final BlockState state;public int changed;public boolean removed;
public BlockEntity(Object type,BlockPos p,BlockState s){worldPosition=p;state=s;}public BlockPos getBlockPos(){return worldPosition;}public Level getLevel(){return level;}
public void setLevel(Level l){level=l;}public BlockState getBlockState(){return state;}public void setChanged(){changed++;}public boolean isRemoved(){return removed;}public void onLoad(){}
public Object getUpdatePacket(){return null;}protected void saveAdditional(CompoundTag t){}public void load(CompoundTag t){}public CompoundTag saveWithoutMetadata(){CompoundTag t=new CompoundTag();saveAdditional(t);return t;}}''',
'net/minecraft/world/level/chunk/LevelChunk.java': '''package net.minecraft.world.level.chunk;import java.util.*;public class LevelChunk{public final Map<net.minecraft.core.BlockPos,net.minecraft.world.level.block.entity.BlockEntity> bes=new LinkedHashMap<>();
public Map<net.minecraft.core.BlockPos,net.minecraft.world.level.block.entity.BlockEntity> getBlockEntities(){return bes;}}''',
'net/minecraftforge/api/distmarker/Dist.java': 'package net.minecraftforge.api.distmarker;public enum Dist{CLIENT,DEDICATED_SERVER}',
'net/minecraftforge/fml/DistExecutor.java': '''package net.minecraftforge.fml;import java.util.function.Supplier;public class DistExecutor{
public static void unsafeRunWhenOn(net.minecraftforge.api.distmarker.Dist d,Supplier<Runnable> r){r.get().run();}}''',
'net/minecraftforge/network/NetworkEvent.java': '''package net.minecraftforge.network;public class NetworkEvent{public static class Context{public boolean handled;
public void enqueueWork(Runnable r){r.run();}public void setPacketHandled(boolean v){handled=v;}}}''',
'net/minecraftforge/network/NetworkDirection.java': 'package net.minecraftforge.network;public enum NetworkDirection{PLAY_TO_SERVER,PLAY_TO_CLIENT}',
'net/minecraftforge/network/PacketDistributor.java': '''package net.minecraftforge.network;import java.util.function.Supplier;public class PacketDistributor<T>{
public static final PacketDistributor<Object> TRACKING_CHUNK=new PacketDistributor<>("chunk"),PLAYER=new PacketDistributor<>("player");final String n;PacketDistributor(String n){this.n=n;}
public String with(Supplier<?> s){return n+":"+s.get();}}''',
'net/minecraftforge/network/NetworkRegistry.java': '''package net.minecraftforge.network;import java.util.function.*;public class NetworkRegistry{
public static net.minecraftforge.network.simple.SimpleChannel newSimpleChannel(Object id,Supplier<String> v,Predicate<String> c,Predicate<String> s){return new net.minecraftforge.network.simple.SimpleChannel(id,v.get());}}''',
'net/minecraftforge/network/simple/SimpleChannel.java': '''package net.minecraftforge.network.simple;import java.util.*;import java.util.function.*;
public class SimpleChannel{public final Object id;public final String version;public final Map<Integer,Class<?>> reg=new TreeMap<>();public final Map<Integer,Object> dir=new TreeMap<>();public final List<Object> sent=new ArrayList<>();
public SimpleChannel(Object id,String v){this.id=id;version=v;}
public <M> void registerMessage(int i,Class<M> c,BiConsumer<M,net.minecraft.network.FriendlyByteBuf> e,Function<net.minecraft.network.FriendlyByteBuf,M> d,BiConsumer<M,Supplier<net.minecraftforge.network.NetworkEvent.Context>> h,Optional<net.minecraftforge.network.NetworkDirection> dir){if(reg.put(i,c)!=null)throw new IllegalStateException("dup "+i);this.dir.put(i,dir.orElse(null));}
public void send(Object target,Object msg){sent.add(msg);}}''',
'com/yourname/radaraddon/RadarAddonLog.java': '''package com.yourname.radaraddon;public class RadarAddonLog{public static final java.util.List<String> LINES=new java.util.ArrayList<>();
public static void warn(String f,Object... a){LINES.add(String.format(f,a));}}''',
'com/yourname/radaraddon/vs2/VsPhysics.java': '''package com.yourname.radaraddon.vs2;public class VsPhysics{public static boolean isLiveLevel(net.minecraft.world.level.Level l){return l instanceof net.minecraft.server.level.ServerLevel s&&s.live;}}''',
'com/yourname/radaraddon/vs2/ShipBlockAccess.java': '''package com.yourname.radaraddon.vs2;public class ShipBlockAccess{public static double lastRange;
public static boolean isPlayerNear(Object p,Object l,net.minecraft.core.BlockPos pos,double r){lastRange=r;return true;}}''',
'com/yourname/radaraddon/radar/AntennaBindOps.java': '''package com.yourname.radaraddon.radar;public class AntennaBindOps{public enum Kind{SEARCH,FCR,AIRBORNE,ECS,CONSOLE}
public static int syncs;public static Kind lastKind;public static int syncDirectoryToViewers(net.minecraft.server.level.ServerLevel l,net.minecraft.core.BlockPos p,Kind k,int h,boolean b){syncs++;lastKind=k;return 0;}}''',
'com/yourname/radaraddon/radar/AntennaIndex.java': '''package com.yourname.radaraddon.radar;public class AntennaIndex{public static final java.util.List<String> RELEASED=new java.util.ArrayList<>();
public static void releaseConsole(Object l,net.minecraft.core.BlockPos dish,net.minecraft.core.BlockPos console){RELEASED.add(dish+"<"+console);}}''',
'com/yourname/radaraddon/console/ConsoleContent.java': '''package com.yourname.radaraddon.console;public class ConsoleContent{public static final Object CORE_ENTITY=new Object(),PANEL_ENTITY=new Object();
public static String id(String s){return "radaraddon:"+s;}}''',
'com/yourname/radaraddon/console/ConsoleCoreBlock.java': 'package com.yourname.radaraddon.console;public class ConsoleCoreBlock{public static final Object FACING=new Object();}',
'com/yourname/radaraddon/client/console/ConsoleClientHooks.java': '''package com.yourname.radaraddon.client.console;public class ConsoleClientHooks{public static Object last;
public static void panelSync(Object p){last=p;}public static void coreSync(Object p){last=p;}}''',
# Fake world: same contract as production ConsoleWorld (only loaded chunks; UNLOADED != removed).
'com/yourname/radaraddon/console/ConsoleWorld.java': '''package com.yourname.radaraddon.console;import net.minecraft.core.BlockPos;import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;import net.minecraft.world.level.block.state.BlockState;import java.util.function.Function;
public final class ConsoleWorld{
public static Function<BlockPos,ConsoleNodeKind> probe(Level level){ServerLevel s=(ServerLevel)level;return p->s.unloaded.contains(p)?ConsoleNodeKind.UNLOADED:s.kinds.getOrDefault(p,ConsoleNodeKind.NONE);}
public static BlockState stateIfLoaded(Level level,BlockPos p){ServerLevel s=(ServerLevel)level;if(s.unloaded.contains(p))return null;ConsoleNodeKind k=s.kinds.getOrDefault(p,ConsoleNodeKind.NONE);return new BlockState("radaraddon:"+k.name().toLowerCase());}
public static ConsoleCoreBlockEntity core(Level level,BlockPos p){ServerLevel s=(ServerLevel)level;return !s.unloaded.contains(p)&&s.bes.get(p) instanceof ConsoleCoreBlockEntity c&&!c.isRemoved()?c:null;}
public static ConsolePanelBlockEntity panel(Level level,BlockPos p){ServerLevel s=(ServerLevel)level;return !s.unloaded.contains(p)&&s.bes.get(p) instanceof ConsolePanelBlockEntity c&&!c.isRemoved()?c:null;}
public static net.minecraft.core.Direction seatFacing(Level level,BlockPos p){return null;}}''',
}

# ---- feat/pl008-int: the merged panel BE depends on the D2a part layer. Core Minecraft types switch to the
# byte-exact / superset stubs shared with the D2a harness; the world/BE stubs above stay D1's.
STUBS.update({
    'net/minecraft/core/Direction.java': 'package net.minecraft.core;' + fx.DIRECTION,
    'net/minecraft/core/BlockPos.java': 'package net.minecraft.core;' + fx.BLOCKPOS,
    'net/minecraft/nbt/Tag.java': 'package net.minecraft.nbt;' + fx.TAG,
    'net/minecraft/nbt/ListTag.java': 'package net.minecraft.nbt;' + fx.LISTTAG,
    'net/minecraft/nbt/CompoundTag.java': 'package net.minecraft.nbt;' + fx.COMPOUND,
    'net/minecraft/network/FriendlyByteBuf.java': 'package net.minecraft.network;' + fx.BYTEBUF,
    'net/minecraft/world/phys/AABB.java': 'package net.minecraft.world.phys;public class AABB{public AABB(net.minecraft.core.BlockPos p){}public AABB inflate(double d){return this;}public AABB minmax(AABB o){return this;}}',
    'com/yourname/radaraddon/client/console/ConsoleClientHooks.java': 'package com.yourname.radaraddon.client.console;public class ConsoleClientHooks{public static Object last;public static void coreSync(Object p){last=p;}public static void radarSync(Object p){last=p;}}',
    # D3b scan glue (needs the live server / VS / sensor kernel): the core's calls into it only
    'com/yourname/radaraddon/console/ConsoleRadar.java': 'package com.yourname.radaraddon.console;public class ConsoleRadar{public static int ticks;ConsoleRadar(ConsoleCoreBlockEntity c){}'
        'void apply(net.minecraft.server.level.ServerLevel sl,ConsoleCoreInputs in){}void tick(net.minecraft.server.level.ServerLevel sl){ticks++;}void idleSleep(){}void wake(){}void onBroken(net.minecraft.server.level.ServerLevel sl){}'
        'static int clampIff(int c){return c;}static String sanitizeCallsign(String s){return s;}}',
    # FC-1 fire-control glue (needs the FCR block entity / weapons): the core's calls into it only
    'com/yourname/radaraddon/console/ConsoleFireControl.java': 'package com.yourname.radaraddon.console;public class ConsoleFireControl{public static int ticks;ConsoleFireControl(ConsoleCoreBlockEntity c){}'
        'void tick(net.minecraft.server.level.ServerLevel sl,ConsoleCoreInputs in){ticks++;}void forget(){}void dispose(){}void wake(ConsoleCoreInputs in){}public boolean ownDishControl(){return true;}public net.minecraft.core.BlockPos fcrPos(){return null;}}',
    # FC-5 client dish hold (needs the antenna index): the core's call into it only
    'com/yourname/radaraddon/console/ConsoleFcStare.java': 'package com.yourname.radaraddon.console;public final class ConsoleFcStare{public static int holds;static void hold(net.minecraft.world.level.Level l,net.minecraft.core.BlockPos c){holds++;}}',
    'com/yourname/radaraddon/client/console/ConsoleClientSync.java': 'package com.yourname.radaraddon.client.console;public class ConsoleClientSync{public static Object last;public static void applyPanel(Object p){last=p;}public static void applyValues(Object p){last=p;}public static void feedback(Object p){last=p;}}',
    'com/yourname/radaraddon/console/ConsoleActServer.java': 'package com.yourname.radaraddon.console;public class ConsoleActServer{public static void handle(ConsoleActPacket p,net.minecraft.server.level.ServerPlayer s){}}',
    'com/yourname/radaraddon/console/ConsoleTemplateServer.java': 'package com.yourname.radaraddon.console;public class ConsoleTemplateServer{public static void handle(ConsoleTemplatePacket p,net.minecraft.server.level.ServerPlayer s){}}',
    # D5 seat glue (entities / riding) is covered by test_console_seat; here only the core's calls into it
    'com/yourname/radaraddon/console/ConsoleSeats.java': 'package com.yourname.radaraddon.console;public class ConsoleSeats{public static boolean isSeatedAt(net.minecraft.server.level.ServerPlayer p,net.minecraft.core.BlockPos c){return false;} static void validate(net.minecraft.server.level.ServerLevel sl,ConsoleCoreBlockEntity c){}}',
    'com/yourname/radaraddon/client/console/ConsoleSeatView.java': 'package com.yourname.radaraddon.client.console;public class ConsoleSeatView{public static void apply(Object p){}}',
    # block -> face frame: the fake BlockState carries the facing; every test panel is a wall panel
    'com/yourname/radaraddon/console/ConsolePanelBlock.java': 'package com.yourname.radaraddon.console;public class ConsolePanelBlock{public static ConsoleFaceFrame frameOf(net.minecraft.world.level.block.state.BlockState s){return ConsoleFaceFrame.of(ConsolePanelKind.WALL,s.facing(),s.facing());}}',
    'com/yourname/radaraddon/world/ExistingBlockEntities.java': 'package com.yourname.radaraddon.world;import net.minecraft.server.level.ServerLevel;import net.minecraft.world.level.block.entity.BlockEntity;'
        'public class ExistingBlockEntities{public static BlockEntity get(net.minecraft.world.level.Level l,net.minecraft.core.BlockPos p){ServerLevel s=(ServerLevel)l;return s.unloaded.contains(p)?null:s.bes.get(p) instanceof BlockEntity b?b:null;}}',
})
_BE = 'net/minecraft/world/level/block/entity/BlockEntity.java'
STUBS[_BE] = STUBS[_BE].replace(
    'public void setChanged(){changed++;}public boolean isRemoved(){return removed;}',
    'public void setBlockState(BlockState s){}public void setChanged(){changed++;}public boolean isRemoved(){return removed;}public void setRemoved(){removed=true;}'
    'public CompoundTag getUpdateTag(){return new CompoundTag();}public void handleUpdateTag(CompoundTag t){}'
    'public net.minecraft.world.phys.AABB getRenderBoundingBox(){return null;}')
_EV = 'net/minecraftforge/network/NetworkEvent.java'
STUBS[_EV] = STUBS[_EV].replace('public void setPacketHandled(boolean v){handled=v;}',
    'public void setPacketHandled(boolean v){handled=v;}public net.minecraft.server.level.ServerPlayer getSender(){return null;}')
_CH = 'net/minecraftforge/network/simple/SimpleChannel.java'
STUBS[_CH] = STUBS[_CH].replace('public void send(Object target,Object msg){sent.add(msg);}',
    'public void send(Object target,Object msg){sent.add(msg);}public void sendToServer(Object msg){sent.add(msg);}')
assert all(k in STUBS[_BE] for k in ('setBlockState', 'getUpdateTag')) and 'getSender' in STUBS[_EV] and 'sendToServer' in STUBS[_CH]

PROBE = r'''
import com.yourname.radaraddon.console.*;
import com.yourname.radaraddon.radar.*;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.*;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.state.BlockState;
import java.util.*;
import java.util.function.Function;

public class Probe {
 static int n; static void ok(boolean v, String why){ n++; if(!v) throw new AssertionError(why); }
 static BlockPos p(int x,int y,int z){ return new BlockPos(x,y,z); }
 static Function<BlockPos,ConsoleNodeKind> map(Map<BlockPos,ConsoleNodeKind> m){ return q -> m.getOrDefault(q, ConsoleNodeKind.NONE); }
 static ServerLevel world; static final BlockState CORE=new BlockState("radaraddon:console_core");
 static ConsolePanelBlockEntity panel(BlockPos q){ ConsolePanelBlockEntity b=new ConsolePanelBlockEntity(q,new BlockState("radaraddon:panel")); b.setLevel(world); world.put(q,ConsoleNodeKind.PANEL,b); return b; }
 static ConsoleCoreBlockEntity core(BlockPos q){ ConsoleCoreBlockEntity b=new ConsoleCoreBlockEntity(q,CORE); b.setLevel(world); world.put(q,ConsoleNodeKind.CORE,b); return b; }
 static void tick(ConsoleCoreBlockEntity c){ world.gameTime++; ConsoleCoreBlockEntity.serverTick(world,c.getBlockPos(),c.getBlockState(),c); }

 public static void main(String[] a){
  // ---------------- pure BFS (TK-007 1.2 / 1.4)
  Map<BlockPos,ConsoleNodeKind> m=new HashMap<>();
  BlockPos c0=p(0,64,0); m.put(c0,ConsoleNodeKind.CORE);
  for(int i=1;i<=3;i++) m.put(p(i,64,0),ConsoleNodeKind.PANEL);           // row east
  for(int k=1;k<=2;k++) m.put(p(3,64,k),ConsoleNodeKind.PANEL);           // L turn
  m.put(p(3,65,2),ConsoleNodeKind.FRAME); m.put(p(3,66,2),ConsoleNodeKind.PANEL); // frame bridge up, mixed facing ok
  ConsoleScan s=ConsoleMembers.collect(c0,map(m));
  ok(s.members().size()==7 && s.panels()==6 && s.frames()==1, "L shape + frame bridge all members: "+s);
  ok(!s.overflow() && s.complete() && s.otherCores().isEmpty(), "clean scan");
  ok(ConsoleMembers.collect(c0,map(m)).members().equals(s.members()) && new ArrayList<>(ConsoleMembers.collect(c0,map(m)).members()).equals(new ArrayList<>(s.members())), "deterministic order");
  m.put(p(10,64,0),ConsoleNodeKind.PANEL);
  ok(!ConsoleMembers.collect(c0,map(m)).members().contains(p(10,64,0)), "non-adjacent panel is not a member");
  // diagonal is not face-adjacent
  m.put(p(1,65,1),ConsoleNodeKind.PANEL);
  ok(!ConsoleMembers.collect(c0,map(m)).members().contains(p(1,65,1)), "diagonal neighbour is not a member");
  m.remove(p(1,65,1)); m.remove(p(10,64,0));
  // unloaded neighbour -> incomplete, not a member, not removed
  Map<BlockPos,ConsoleNodeKind> mu=new HashMap<>(m); mu.put(p(4,64,0),ConsoleNodeKind.UNLOADED);
  ConsoleScan su=ConsoleMembers.collect(c0,map(mu));
  ok(!su.complete() && su.unloaded().contains(p(4,64,0)), "unloaded chunk flagged");
  // another core is reported, never traversed
  Map<BlockPos,ConsoleNodeKind> m2=new HashMap<>(m); m2.put(p(4,64,0),ConsoleNodeKind.CORE); m2.put(p(5,64,0),ConsoleNodeKind.PANEL);
  ConsoleScan s2=ConsoleMembers.collect(c0,map(m2));
  ok(s2.otherCores().equals(List.of(p(4,64,0))) && !s2.members().contains(p(5,64,0)), "other core reported, not traversed");

  // placement: two cores
  ok(ConsoleMembers.judge(p(-1,64,0),ConsoleNodeKind.CORE,map(m))==ConsolePlaceVerdict.TWO_CORES, "second core adjacent rejected");
  ok(ConsoleMembers.judge(p(0,64,5),ConsoleNodeKind.CORE,map(m))==ConsolePlaceVerdict.OK, "isolated second core ok");
  Map<BlockPos,ConsoleNodeKind> two=new HashMap<>(m); two.put(p(0,64,6),ConsoleNodeKind.CORE); two.put(p(1,64,6),ConsoleNodeKind.PANEL);
  for(int k=2;k<=5;k++) two.put(p(1,64,k),ConsoleNodeKind.PANEL);         // second console reaching toward the first
  ok(ConsoleMembers.judge(p(1,64,1),ConsoleNodeKind.PANEL,map(two))==ConsolePlaceVerdict.TWO_CORES, "panel joining two consoles rejected");
  ok(ConsoleMembers.judge(p(1,64,1),ConsoleNodeKind.FRAME,map(two))==ConsolePlaceVerdict.TWO_CORES, "frame joining two consoles rejected");
  ok(ConsoleMembers.judge(p(2,64,1),ConsoleNodeKind.PANEL,map(m))==ConsolePlaceVerdict.OK, "ordinary panel ok");
  // 32 panel / 32 frame limits
  Map<BlockPos,ConsoleNodeKind> big=new HashMap<>(); big.put(c0,ConsoleNodeKind.CORE);
  for(int i=1;i<=32;i++) big.put(p(i,64,0),ConsoleNodeKind.PANEL);
  ok(ConsoleMembers.collect(c0,map(big)).panels()==32 && !ConsoleMembers.collect(c0,map(big)).overflow(), "32 panels fit");
  ok(ConsoleMembers.judge(p(33,64,0),ConsoleNodeKind.PANEL,map(big))==ConsolePlaceVerdict.LIMIT, "33rd panel rejected");
  ok(ConsoleMembers.judge(p(33,64,0),ConsoleNodeKind.FRAME,map(big))==ConsolePlaceVerdict.OK, "frame does not count as panel");
  Map<BlockPos,ConsoleNodeKind> bigU=new HashMap<>(big); bigU.put(p(33,64,0),ConsoleNodeKind.PANEL);
  ConsoleScan sb=ConsoleMembers.collect(c0,map(bigU)); ok(sb.panels()==32 && sb.overflow() && !sb.members().contains(p(33,64,0)), "bypass-placed 33rd panel is not a member");
  Map<BlockPos,ConsoleNodeKind> fr=new HashMap<>(); fr.put(c0,ConsoleNodeKind.CORE);
  for(int i=1;i<=32;i++) fr.put(p(-i,64,0),ConsoleNodeKind.FRAME);
  ok(ConsoleMembers.judge(p(-33,64,0),ConsoleNodeKind.FRAME,map(fr))==ConsolePlaceVerdict.LIMIT, "33rd frame rejected");
  // depth 64
  Map<BlockPos,ConsoleNodeKind> deep=new HashMap<>(); deep.put(c0,ConsoleNodeKind.CORE);
  for(int i=1;i<=64;i++) deep.put(p(i,64,0), i%2==0?ConsoleNodeKind.PANEL:ConsoleNodeKind.FRAME);
  ok(ConsoleMembers.judge(p(65,64,0),ConsoleNodeKind.PANEL,map(deep))==ConsolePlaceVerdict.LIMIT, "65 steps from core rejected");
  ok(ConsoleMembers.collect(c0,map(deep)).members().size()==64, "64 steps fit");
  // coreless pile is unlimited; placing a core next to an oversized pile is rejected
  Map<BlockPos,ConsoleNodeKind> pile=new HashMap<>(); for(int i=0;i<40;i++) pile.put(p(i,70,0),ConsoleNodeKind.PANEL);
  ok(ConsoleMembers.judge(p(40,70,0),ConsoleNodeKind.PANEL,map(pile))==ConsolePlaceVerdict.OK, "coreless pile not limited");
  ok(ConsoleMembers.judge(p(-1,70,0),ConsoleNodeKind.CORE,map(pile))==ConsolePlaceVerdict.LIMIT, "core on oversized pile rejected");
  ok(ConsolePlaceVerdict.TWO_CORES.langKey().equals("console.limit.core") && ConsolePlaceVerdict.LIMIT.langKey().equals("console.limit.panels"), "lang keys per TK-007");

  // ---------------- core BE (production class) on a fake world
  world=new ServerLevel();
  ConsoleCoreBlockEntity core=core(c0);
  List<ConsolePanelBlockEntity> row=new ArrayList<>();
  for(int i=1;i<=3;i++) row.add(panel(p(i,64,0)));
  world.put(p(3,64,1),ConsoleNodeKind.FRAME,null);
  ConsolePanelBlockEntity far=panel(p(3,64,2));
  row.get(1).setRawParts(partsOf("knob"));
  tick(core);
  ok(core.members().size()==5 && core.panelCount()==4 && core.frameCount()==1, "core members after first tick: "+core.members());
  ok(far.corePos()!=null && far.corePos().equals(c0) && row.get(0).powered(), "panels powered with CorePos");
  ok(AntennaBindOps.lastKind==AntennaBindOps.Kind.CONSOLE, "antenna directory synced as fifth console kind");
  CompoundTag lay=core.layout(); ok(lay.getInt("V")==1 && lay.getList("Blocks",10).size()==5, "layout snapshot captured: "+lay.getList("Blocks",10).size());
  ok(lay.getByte("Facing")==2, "layout stores core facing (north=2)");

  // NBT round trip: core Members, panel CoreX/Y/Z + Parts
  CompoundTag saved=core.saveWithoutMetadata();
  ok(saved.getLongArray("Members").length==5, "Members long[] saved");
  ConsoleCoreBlockEntity reloaded=new ConsoleCoreBlockEntity(c0,CORE); reloaded.load(saved);
  ok(reloaded.members().equals(core.members()), "members restored right after load, before any tick");
  ok(reloaded.membersDirty(), "reload schedules recompute (onLoad +1 tick)");
  CompoundTag ps=row.get(1).saveWithoutMetadata();
  ok(ps.getInt("CoreX")==0 && ps.getInt("CoreY")==64 && ps.getInt("CoreZ")==0, "panel CoreX/Y/Z saved");
  ConsolePanelBlockEntity rp=new ConsolePanelBlockEntity(p(2,64,0),new BlockState("x")); rp.load(ps);
  ok(c0.equals(rp.corePos()) && rp.rawParts().equals(partsOf("knob")), "panel CorePos + Parts round trip");
  ConsolePanelBlockEntity none=new ConsolePanelBlockEntity(p(9,9,9),new BlockState("x")); none.load(new CompoundTag());
  ok(none.corePos()==null && !none.powered() && !none.saveWithoutMetadata().contains("CoreX",3), "missing CoreX = no core");

  // break the frame -> far panel unpowered, hook sees it removed, layout NOT overwritten
  world.clear(p(3,64,1)); core.markMembersDirty(); tick(core);
  ok(far.corePos()==null && !far.powered(), "panel cut off by broken frame is unpowered");
  ok(core.members().size()==3, "members shrink");
  ok(core.layout().getList("Blocks",10).size()==5, "layout keeps last intact version after damage");
  // a new panel while damaged must not advance the snapshot
  panel(p(0,64,1)); core.markMembersDirty(); tick(core);
  ok(core.members().size()==4 && core.layout().getList("Blocks",10).size()==5, "snapshot does not advance while damaged");
  // repair -> intact again -> snapshot advances (6 blocks)
  world.put(p(3,64,1),ConsoleNodeKind.FRAME,null); core.markMembersDirty(); tick(core);
  ok(far.corePos()!=null && core.members().size()==6, "reconnected panel powered again");
  ok(core.layout().getList("Blocks",10).size()==6, "snapshot advances once intact");

  // unloaded chunk: member kept, CorePos kept, not counted as removed
  world.unloaded.add(p(3,64,2)); core.markMembersDirty(); tick(core);
  ok(core.members().contains(p(3,64,2)) && !core.membersComplete(), "unloaded member kept");
  world.unloaded.remove(p(3,64,2)); core.markMembersDirty(); tick(core);
  ok(core.membersComplete() && far.corePos()!=null, "back to complete");

  // 40-tick validation without explicit dirty
  world.clear(p(1,64,0)); for(int i=0;i<41;i++) tick(core);
  ok(!core.members().contains(p(1,64,0)), "periodic validation catches silent removal");
  world.put(p(1,64,0),ConsoleNodeKind.PANEL,row.get(0)); core.markMembersDirty(); tick(core);

  // antenna bind keys live in RadarSet{AntX..AntEx}; other RadarSet keys preserved (D3b: typed RadarSetState)
  core.radarSet().searchRadius=3;
  core.setAntennaBind(p(5,80,5),true);
  ok(p(5,80,5).equals(core.getBoundAntennaPos()) && core.isAntennaExclusive(), "bind stored");
  CompoundTag rs=core.saveWithoutMetadata().getCompound("RadarSet");
  ok(rs.getInt("AntX")==5 && rs.getInt("AntY")==80 && rs.getBoolean("AntEx") && rs.getInt("Range")==3, "RadarSet keys");
  core.setAntennaBind(null,false); ok(core.getBoundAntennaPos()==null && !core.isAntennaExclusive() && core.radarSet().searchRadius==3, "unbind keeps other RadarSet keys");
  ok(ConsoleCoreBlockEntity.mayOperateAntenna(new net.minecraft.server.level.ServerPlayer(),core) && com.yourname.radaraddon.vs2.ShipBlockAccess.lastRange==96.0, "operate range 96");

  // carried drop data (shulker-like): Cables + Layout, never RadarSet; restore by load(merged)
  ListTag cables=new ListTag(); cables.add(new ConsoleCable(ConsoleCableEnd.part(c0,p(1,64,0),0,"on"),ConsoleCableEnd.core(0,0,"set.pwr"),ConsoleSignal.B).toNbt());
  CompoundTag cab=new CompoundTag(); cab.putInt("AX",1); cab.putString("AP","on"); cables.add(cab);   // malformed: dropped with warnOnce
  core.setRawCables(cables); core.setAntennaBind(p(5,80,5),false);
  ok(core.cableCount()==1 && com.yourname.radaraddon.RadarAddonLog.LINES.stream().anyMatch(l->l.contains("malformed")), "typed cables: malformed entry dropped with [console] warnOnce");
  CompoundTag carry=core.carriedData();
  ok(carry!=null && carry.getList("Cables",10).size()==1 && carry.contains("Layout",10) && !carry.contains("RadarSet",10), "carried data = Cables + Layout only");
  ConsoleCoreBlockEntity placed=new ConsoleCoreBlockEntity(c0,CORE); placed.setLevel(world);
  CompoundTag merged=placed.saveWithoutMetadata(); merged.merge(carry); placed.load(merged);  // what vanilla BlockItem does
  ok(placed.cableCount()==1 && placed.layout().getList("Blocks",10).size()==6 && placed.getBoundAntennaPos()==null, "placing the item back restores cables + layout, not the antenna bind");
  ConsoleCoreBlockEntity empty=new ConsoleCoreBlockEntity(p(50,64,50),CORE); ok(empty.carriedData()==null, "empty core drops a plain stackable item");

  // core broken: every member panel unpowered, antenna released
  AntennaIndex.RELEASED.clear();
  invokeBroken(core);
  ok(row.get(0).corePos()==null && far.corePos()==null, "breaking the core unpowers all panels");
  ok(AntennaIndex.RELEASED.size()==1 && AntennaIndex.RELEASED.get(0).contains("5"), "antenna released on break");

  // load audit: panel pointing to a missing core in a loaded chunk is cleared; unloaded core chunk is left alone
  ConsolePanelBlockEntity stale=panel(p(20,64,0)); setCore(stale,p(21,64,0));
  ConsolePanelBlockEntity unk=panel(p(30,64,0)); setCore(unk,p(31,64,0)); world.unloaded.add(p(31,64,0));
  ConsolePanelAudit.enqueue(world,stale.getBlockPos()); ConsolePanelAudit.enqueue(world,unk.getBlockPos()); ConsolePanelAudit.drain();
  ok(stale.corePos()==null, "orphan panel cleared on load");
  ok(p(31,64,0).equals(unk.corePos()), "panel with unloaded core kept");
  // core exists but does not claim the panel -> cleared after the core has recomputed
  ConsoleCoreBlockEntity other=core(p(40,64,0)); ConsolePanelBlockEntity notMine=panel(p(42,64,0)); setCore(notMine,p(40,64,0));
  ConsolePanelAudit.enqueue(world,notMine.getBlockPos()); ConsolePanelAudit.drain();
  ok(p(40,64,0).equals(notMine.corePos()), "audit waits while core is dirty");
  tick(other); ConsolePanelAudit.drain();
  ok(notMine.corePos()==null, "audit clears panel the core does not claim");

  // two cores connected by bypass (/setblock): the larger asLong yields
  world=new ServerLevel();
  ConsoleCoreBlockEntity ca=core(p(0,64,0)), cb=core(p(2,64,0)); ConsolePanelBlockEntity mid=panel(p(1,64,0));
  tick(ca); tick(cb);
  ConsoleCoreBlockEntity winner=p(0,64,0).asLong()<p(2,64,0).asLong()?ca:cb, loser=winner==ca?cb:ca;
  ok(winner.members().contains(p(1,64,0)) && loser.members().isEmpty() && loser.conflicted() && winner.conflicted(), "deterministic yield between two cores");
  ok(winner.getBlockPos().equals(mid.corePos()), "panel belongs to the winner");
  ok(com.yourname.radaraddon.RadarAddonLog.LINES.stream().anyMatch(l->l.startsWith("[console] ")), "warnOnce uses [console] <pos> prefix");

  // ---------------- channel skeleton (TK-007 3.8)
  ConsoleNetwork.register();
  var ch=ConsoleNetwork.CHANNEL;
  ok(ConsoleNetwork.PROTOCOL.equals("10") && ch.version.equals("10") && ch.id.equals("radaraddon:console"), "independent channel radaraddon:console, protocol 10 (server-owned dish hold incl manual tracking)");
  ok(ch.reg.keySet().equals(Set.of(0,1,2,3,4,5,6,7)) && ch.reg.get(1)==ConsoleTemplatePacket.class && ch.reg.get(7)==ConsoleRadarSyncPacket.class && ch.reg.get(0)==ConsoleActPacket.class && ch.reg.get(2)==ConsolePanelSyncPacket.class
     && ch.reg.get(3)==ConsoleCoreSyncPacket.class && ch.reg.get(4)==ConsoleValuePacket.class && ch.reg.get(5)==ConsoleFeedbackPacket.class
     && ch.reg.get(6)==ConsoleSeatPacket.class, "D1+D2a+D2b+D5+D3b+D6 register exactly 0..7 at TK ids: "+ch.reg);
  ok(ch.dir.get(0)==net.minecraftforge.network.NetworkDirection.PLAY_TO_SERVER && ch.dir.get(2)==net.minecraftforge.network.NetworkDirection.PLAY_TO_CLIENT
     && ch.dir.get(3)==net.minecraftforge.network.NetworkDirection.PLAY_TO_CLIENT && ch.dir.get(4)==net.minecraftforge.network.NetworkDirection.PLAY_TO_CLIENT
     && ch.dir.get(5)==net.minecraftforge.network.NetworkDirection.PLAY_TO_CLIENT
     && ch.dir.get(6)==net.minecraftforge.network.NetworkDirection.PLAY_TO_CLIENT, "0 C2S, 2/3/4/5/6 S2C");
  ok(ConsoleNetwork.ID_ACT==0&&ConsoleNetwork.ID_TEMPLATE==1&&ConsoleNetwork.ID_VALUE==4&&ConsoleNetwork.ID_FEEDBACK==5&&ConsoleNetwork.ID_SEAT==6, "reserved ids match TK table");
  var buf=new net.minecraft.network.FriendlyByteBuf();
  ConsolePanelParts lampOnly=new ConsolePanelParts(); lampOnly.place(ConsolePartTypes.LAMP,1,1,1,1,null);
  ConsolePanelSyncPacket.encode(new ConsolePanelSyncPacket(p(1,2,3),p(4,5,6),lampOnly.list()),buf);
  ConsolePanelSyncPacket pd=ConsolePanelSyncPacket.decode(buf);
  ok(pd.panelPos().equals(p(1,2,3)) && p(4,5,6).equals(pd.corePos()) && pd.parts().size()==1 && pd.parts().get(0).type==ConsolePartTypes.LAMP, "panel sync round trip (typed parts)");
  buf=new net.minecraft.network.FriendlyByteBuf(); ConsolePanelSyncPacket.encode(new ConsolePanelSyncPacket(p(1,2,3),null,List.of()),buf);
  ok(ConsolePanelSyncPacket.decode(buf).corePos()==null, "panel sync without core");
  buf=new net.minecraft.network.FriendlyByteBuf(); ConsoleCoreSyncPacket.encode(ConsoleCoreSyncPacket.of(winner),buf);
  ConsoleCoreSyncPacket cd=ConsoleCoreSyncPacket.decode(buf);
  ok(cd.pos.equals(winner.getBlockPos()) && cd.members.length==1 && BlockPos.of(cd.members[0]).equals(p(1,64,0)) && cd.cables.isEmpty(), "core sync round trip (no cables)");
  boolean threw=false; buf=new net.minecraft.network.FriendlyByteBuf(); ConsoleCoreSyncPacket.encode(new ConsoleCoreSyncPacket(p(0,0,0),new long[300],List.of()),buf);
  try{ ConsoleCoreSyncPacket.decode(buf); }catch(IllegalStateException e){ threw=true; }
  ok(threw, "core sync caps members on decode");
  ConsoleCoreBlockEntity cl=new ConsoleCoreBlockEntity(p(0,0,0),CORE); cl.applySync(cd.members,cd.cables); ok(cl.members().contains(p(1,64,0)), "client applySync");
  ok(ca.getUpdatePacket()==null && mid.getUpdatePacket()==null, "getUpdatePacket null on core and panel");

  // ---------------- feat/pl008-int: D1 skeleton + D2a parts live in ONE panel BE (both sides' features present)
  world=new ServerLevel(); ch.sent.clear();
  ConsoleCoreBlockEntity ic=core(p(100,64,0));
  ConsolePanelBlockEntity ip=panel(p(101,64,0));
  world.put(p(102,64,0),ConsoleNodeKind.FRAME,null);
  ConsolePanelBlockEntity iq=panel(p(103,64,0));            // reachable only through the frame
  tick(ic);
  ok(p(100,64,0).equals(ip.corePos()) && p(100,64,0).equals(iq.corePos()), "int: D1 core powers both panels across the frame bridge");
  ok(ch.sent.stream().anyMatch(o->o instanceof ConsolePanelSyncPacket sp && sp.panelPos().equals(p(103,64,0)) && p(100,64,0).equals(sp.corePos())), "int: D1 CorePos change sends the D2a typed PanelSync (packet 2)");
  ConsolePart knob=ip.parts().place(ConsolePartTypes.KNOB,0,0,1,1,"GAIN");
  ConsolePart ppi=iq.parts().place(ConsolePartTypes.CRT_PPI,1,1,2,2,null);
  ok(knob!=null && ppi!=null && ip.parts().place(ConsolePartTypes.LAMP,0,0,1,1,null)==null, "int: D2a placement rules on D1 panels (occupied cell rejected)");
  ch.sent.clear(); ip.partsChanged(); iq.partsChanged();
  ConsolePanelSyncPacket lastSync=null; for(Object o:ch.sent) if(o instanceof ConsolePanelSyncPacket sp && sp.panelPos().equals(p(101,64,0))) lastSync=sp;
  ok(lastSync!=null && lastSync.parts().size()==1 && lastSync.parts().get(0).type==ConsolePartTypes.KNOB && "GAIN".equals(lastSync.parts().get(0).label) && p(100,64,0).equals(lastSync.corePos()), "int: partsChanged syncs typed parts + CorePos");
  ListTag lb=ic.layout().getList("Blocks",10); boolean sawKnob=false, sawPpi=false;
  for(int i=0;i<lb.size();i++){ ListTag pl=lb.getCompound(i).getList("Parts",10);
   for(int j=0;j<pl.size();j++){ CompoundTag t=pl.getCompound(j);
    if("knob".equals(t.getString("Type")) && "GAIN".equals(t.getString("Label")) && t.getCompound("State").contains("Val")) sawKnob=true;
    if("crt_ppi".equals(t.getString("Type")) && t.getByte("W")==2) sawPpi=true; } }
  ok(sawKnob && sawPpi, "int: D1 layout snapshot advances with D2a typed parts (state + label)");
  ok(ConsolePartCensus.of(world,p(101,64,0)).panels==1, "int: D2a pre-merge BFS census stops at a frame");
  ConsolePartCensus cen=ConsolePartCensus.ofMembers(world,ic.members());
  ok(cen.panels==2 && cen.parts==2 && cen.crts==1, "int: census over D1 core members spans the frame bridge: "+cen.panels+"/"+cen.parts+"/"+cen.crts);
  // D2a act -> dirty cell -> tick-end value flush (packet 4); panel itself still has no ticker
  ok(knob.type.write(knob.state,ConsoleAct.WHEEL_DELTA,5f,world.gameTime) && Math.abs(knob.state.getFloat("Val")-0.25f)<1e-6, "int: continuous knob drag clamped to +0.25 on the D1 panel");
  ip.markPartDirty(knob.cell); ch.sent.clear(); ConsoleValueFlush.tick(0L);
  ok(ch.sent.stream().anyMatch(o->o instanceof ConsoleValuePacket vp && vp.panelPos().equals(p(101,64,0)) && vp.entries().size()==1 && vp.entries().get(0).cell()==knob.cell), "int: value packet 4 for the dirty knob");
  ok(!ip.hasDirty(), "int: dirty cells drained");
  // D1 cut-off: panel unpowered, D2a parts kept; sync says so
  world.clear(p(102,64,0)); ic.markMembersDirty(); ch.sent.clear(); tick(ic);
  ok(iq.corePos()==null && !iq.powered() && iq.parts().size()==1, "int: cut-off panel unpowered, parts kept (TK-007 1.5)");
  ok(ch.sent.stream().anyMatch(o->o instanceof ConsolePanelSyncPacket sp && sp.panelPos().equals(p(103,64,0)) && sp.corePos()==null && sp.parts().size()==1), "int: unpowered PanelSync still carries the parts");
  // one save holds D1 CoreX/Y/Z + D2a typed Parts; unknown part type dropped with warnOnce
  CompoundTag sv=ip.saveWithoutMetadata();
  CompoundTag zz=new CompoundTag(); zz.putByte("Cell",(byte)15); zz.putString("Type","zzz_unknown"); sv.getList("Parts",10).add(zz);
  ConsolePanelBlockEntity rl=new ConsolePanelBlockEntity(p(101,64,0),new BlockState("x")); rl.load(sv);
  ok(p(100,64,0).equals(rl.corePos()) && rl.parts().size()==1 && "GAIN".equals(rl.parts().at(0,0).label) && Math.abs(rl.parts().at(0,0).state.getFloat("Val")-0.25f)<1e-6, "int: CoreX/Y/Z + typed Parts round trip in one BE");
  ok(com.yourname.radaraddon.RadarAddonLog.LINES.stream().anyMatch(l->l.startsWith("[console] ") && l.contains("zzz_unknown")), "int: unknown part dropped via [console] warnOnce");
  ok(rl.frame()!=null && rl.frame()==rl.frame(), "int: D2a face frame cached on the D1 BE");

  // ---------------- feat/pl008-d2b-wiring: cables live in the core, evaluated every core tick, dropped with the panel, carried by the item
  world=new ServerLevel(); ch.sent.clear();
  BlockPos wc=p(200,64,0); ConsoleCoreBlockEntity w=core(wc);
  ConsolePanelBlockEntity pa=panel(p(201,64,0)), pb=panel(p(202,64,0));
  ConsolePart sw=pa.parts().place(ConsolePartTypes.TOGGLE2,0,0,1,1,null), lamp=pa.parts().place(ConsolePartTypes.LAMP,1,0,1,1,null), kn=pb.parts().place(ConsolePartTypes.KNOB,0,0,1,1,null), mt=pb.parts().place(ConsolePartTypes.METER,1,0,1,1,null);
  tick(w);
  ok(pa.powered() && pb.powered(), "d2b: panels powered");
  ConsolePort swOn=ConsolePartPorts.portOf(wc,pa.getBlockPos(),sw,"on"), lampOn=ConsolePartPorts.portOf(wc,pa.getBlockPos(),lamp,"on"), knVal=ConsolePartPorts.portOf(wc,pb.getBlockPos(),kn,"val"), mtVal=ConsolePartPorts.portOf(wc,pb.getBlockPos(),mt,"val");
  ok(swOn.end().dx()==1 && swOn.end().dy()==0 && !swOn.end().core() && swOn.end().code()==sw.cell, "d2b: part end = offset from core + anchor cell");
  ok(w.graph().connect(swOn,ConsoleCorePorts.byId("set.pwr").port())==ConsoleFeedbackPacket.CONNECTED && w.graph().connect(swOn,lampOn)==ConsoleFeedbackPacket.CONNECTED && w.graph().connect(knVal,mtVal)==ConsoleFeedbackPacket.CONNECTED, "d2b: wire toggle->set.pwr, toggle->lamp, knob->meter");
  ch.sent.clear(); w.cablesChanged(world);
  ok(ch.sent.stream().anyMatch(o->o instanceof ConsoleCoreSyncPacket cs && cs.cables.size()==3), "d2b: cablesChanged sends packet 3 with the cables");
  ok(w.layout().getList("Cables",10).size()==3, "d2b: layout snapshot advanced with the cables");
  ok(ConsolePortLookup.resolve(world,wc,lampOn.end())!=null && ConsolePortLookup.resolve(world,wc,new ConsoleCableEnd(1,0,0,false,5,"on"))==null, "d2b: lookup resolves live ports only");
  sw.state.putByte("Pos",(byte)1); kn.state.putFloat("Val",0.75f);
  tick(w);
  ok(w.inputs().bool("set.pwr") && w.inputs().connected("set.pwr") && !w.inputs().connected("set.tx"), "d2b: core tick evaluates: set.pwr fed by the toggle, set.tx unwired");
  ok(lamp.state.getBoolean("On") && Math.abs(mt.state.getFloat("Val")-0.75f)<1e-6, "d2b: lamp lit, meter follows the knob");
  ok(pa.hasDirty(), "d2b: graph writes mark the lamp cell dirty for packet 4");
  ch.sent.clear(); ConsoleValueFlush.tick(0L);
  ok(ch.sent.stream().anyMatch(o->o instanceof ConsoleValuePacket vp && vp.panelPos().equals(p(201,64,0)) && vp.entries().stream().anyMatch(e->e.cell()==lamp.cell && e.state().getBoolean("On"))), "d2b: lamp state goes out in packet 4");
  ch.sent.clear(); tick(w); ok(ch.sent.stream().noneMatch(o->o instanceof ConsoleCoreSyncPacket), "d2b: steady tick sends no core sync");
  // save/load keeps cables; carried data; unloaded panel keeps its cable; removed panel loses it
  CompoundTag wsave=w.saveWithoutMetadata(); ok(wsave.getList("Cables",10).size()==3 && wsave.getList("Cables",10).getCompound(0).getInt("AX")==1, "d2b: Cables saved relative to the core");
  ConsoleCoreBlockEntity wl=new ConsoleCoreBlockEntity(wc,CORE); wl.load(wsave); ok(wl.cableCount()==3 && wl.graph().cables().equals(w.graph().cables()), "d2b: cables round trip through NBT in order");
  ok(w.carriedData().getList("Cables",10).size()==3, "d2b: core item carries the cables");
  world.unloaded.add(p(202,64,0)); w.markMembersDirty(); tick(w);
  ok(w.cableCount()==3 && w.members().contains(p(202,64,0)), "d2b: unloaded panel keeps its cable and membership");
  world.unloaded.remove(p(202,64,0)); world.clear(p(202,64,0)); w.markMembersDirty(); ch.sent.clear(); tick(w);
  ok(w.cableCount()==2 && w.graph().cables().stream().noneMatch(c->c.touchesPanel(2,0,0)), "d2b: breaking a panel deletes the cables ending on it (TK-007 1.5)");
  ok(ch.sent.stream().anyMatch(o->o instanceof ConsoleCoreSyncPacket cs && cs.cables.size()==2), "d2b: packet 3 after the deletion");
  // part removed from a panel but panel stays: evaluate-time validation drops the cable, lamp reset
  pa.parts().remove(1,0); tick(w);
  ok(w.cableCount()==1 && com.yourname.radaraddon.RadarAddonLog.LINES.stream().anyMatch(l->l.contains("dropped: sink port gone")), "d2b: part gone -> cable dropped at evaluate with [console] warnOnce");
  // core broken: cables stay for the drop; panels unpowered
  invokeBroken(w); ok(w.carriedData().getList("Cables",10).size()==1 && pa.corePos()==null, "d2b: breaking the core keeps the cables for the item (user ruling D0-3)");
  // packet 3 codec with cables
  buf=new net.minecraft.network.FriendlyByteBuf(); ConsoleCoreSyncPacket.encode(ConsoleCoreSyncPacket.of(wl),buf);
  ConsoleCoreSyncPacket wd=ConsoleCoreSyncPacket.decode(buf); ok(wd.cables.size()==3 && wd.cables.equals(wl.graph().cables()) && buf.bytes().length<=3+8*5+3*32, "d2b: core sync carries 3 cables, "+buf.bytes().length+" B");
  ConsoleCoreBlockEntity wcl=new ConsoleCoreBlockEntity(wc,CORE); wcl.applySync(wd.members,wd.cables); ok(wcl.graph().cables().equals(wl.graph().cables()) && wcl.graph().version()>0, "d2b: client applySync fills the graph and bumps the version for the renderer cache");
  // video handle stub for D4
  ConsolePanelBlockEntity pv=panel(p(203,64,0)); ConsolePart crt=pv.parts().place(ConsolePartTypes.CRT_PPI,0,0,2,2,null);
  ok(ConsoleVideoHandle.of(pv,crt)==null, "d2b: CRT without video -> null handle");
  crt.state.putByte("Video",(byte)ConsoleCorePorts.VIDEO_PPI); setCore(pv,wc);
  ConsoleVideoHandle vh=ConsoleVideoHandle.of(pv,crt); ok(vh!=null && vh.ppi() && vh.corePos().equals(wc), "d2b: CRT handle = {corePos, PPI} for D4");

  System.out.println("PASS "+n+" console D1 assertions (BFS/limits/two-core/recompute/NBT/layout/carry/audit/channel + D1/D2a integration + D2b wiring); live game NOT_RUN");
 }
 /** canonical typed Parts NBT (what ConsolePart.toNbt writes): Cell, Type, W, H, State */
 static ListTag partsOf(String type){ ListTag l=new ListTag(); CompoundTag t=new CompoundTag(); t.putByte("Cell",(byte)5); t.putString("Type",type); t.putByte("W",(byte)1); t.putByte("H",(byte)1); t.put("State",new CompoundTag()); l.add(t); return l; }
 static void setCore(ConsolePanelBlockEntity pb, BlockPos c){ CompoundTag t=new CompoundTag(); t.putInt("CoreX",c.getX()); t.putInt("CoreY",c.getY()); t.putInt("CoreZ",c.getZ()); pb.load(t); }
 static void invokeBroken(ConsoleCoreBlockEntity c){
  try{ var mth=ConsoleCoreBlockEntity.class.getDeclaredMethod("onBroken",ServerLevel.class); mth.setAccessible(true); mth.invoke(c,world); }
  catch(ReflectiveOperationException e){ throw new RuntimeException(e); }
 }
}
'''


def main():
    if OUT.exists():
        shutil.rmtree(OUT)
    missing = [n for n in PROD if not (SRC / f'{n}.java').exists()]
    if missing:
        print('FAIL production classes missing (pre-D1 code):', ', '.join(missing))
        sys.exit(1)
    for path, text in STUBS.items():
        f = OUT / 'src' / path
        f.parent.mkdir(parents=True, exist_ok=True)
        f.write_text(text, encoding='utf-8')
    (OUT / 'src/Probe.java').write_text(PROBE, encoding='utf-8')
    sources = [str(p) for p in (OUT / 'src').rglob('*.java')] + [str(SRC / f'{n}.java') for n in PROD] \
        + [str(SRC.parent / f'{n}.java') for n in PROD_EXTRA]
    subprocess.run(['javac', '-encoding', 'UTF-8', '-nowarn', '-d', str(OUT / 'classes')] + sources, check=True)
    env = {k: v for k, v in __import__('os').environ.items() if k != 'JAVA_TOOL_OPTIONS'}
    r = subprocess.run(['java', '-ea', '-cp', str(OUT / 'classes'), 'Probe'], capture_output=True, text=True, env=env)
    if r.returncode:
        print(r.stdout + r.stderr)
        sys.exit(1)
    print(r.stdout, end='')


if __name__ == '__main__':
    main()
