"""PL-008 D3b: console core ports drive the radar set (TK-007 §3.5 steps 2-3, §4.2, §5 "in use", §6 CRT fallback).

Compiles the REAL ConsoleCoreBlockEntity + ConsoleRadar (scan glue) + ConsoleRadarPorts + ConsoleRadarSyncPacket (packet 7),
radar/RadarSetState + RadarSetDriver + RadarSetHost, radar/SensorIdlePower, client/console/ConsoleCrtWires (+ the whole
console part/graph layer) on the test_console_members fake world; the D3a scan kernel (RadarSetScan), ScanContext, antenna,
data link registry, emitter index, VS and the other sensor block entities are recording stubs. Then drives
ConsoleCoreBlockEntity.serverTick tick by tick:

  A  unwired = everything off (no warm-up, no radiation, no scan, no data link, all OUT ports 0)
  B  every IN port of TK-007 4.2 (front 0..15): wired -> effect, cable cut -> default
  C  every OUT port (right 0..10, back 0..2): wired into a lamp / meter / terminal / CRT -> value, cut -> part default
  D  wired port whose panel chunk is unloaded is HELD (not treated as cut)
  E  SensorIdlePower: 10 min idle -> off; seated / CRT watcher -> stays on; wake() only with set.pwr wired on
  F  NBT RadarSet keys round trip, D1-era RadarSet{AntX..} loads switched off
  G  packet 7 codec / size / reject / sent only on change; CRT wires: Video kind, wired value only with an inbound cable
Nothing here runs Minecraft: "stub harness passes", never "game verified".
Run: python tools/ai/test_console_radar.py [--old] [--mutate]
"""
import os
import subprocess
import sys
import tempfile
from pathlib import Path

import console_fixtures as fx
import test_console_members as tm

BASE_REV = "ababc64a"  # feat/pl008-int head when D3b started (D2b/D4/D5 merged; core OUT = constants)
PKG = "com/yourname/radaraddon/"
REAL = (["console/" + n + ".java" for n in tm.PROD] + ["console/ConsoleRadar.java"]
        + ["radar/RadarSetState.java", "radar/RadarSetDriver.java", "radar/RadarSetHost.java",
           "radar/SensorIdlePower.java", "combat/CombatRangeConfig.java",
           "client/console/ConsoleCrtWires.java", "client/console/ConsoleVideoKind.java",
           "client/console/ConsoleVideoRef.java"])

STUBS = {k: v for k, v in tm.STUBS.items() if not k.endswith("console/ConsoleRadar.java")}
_SL = "net/minecraft/server/level/ServerLevel.java"
STUBS[_SL] = STUBS[_SL].replace(
    "public long getGameTime(){return gameTime;}",
    "public long getGameTime(){return gameTime;}"
    "public final net.minecraft.resources.ResourceKey<net.minecraft.world.level.Level> dim=new net.minecraft.resources.ResourceKey<>();"
    "public net.minecraft.resources.ResourceKey<net.minecraft.world.level.Level> dimension(){return dim;}"
    "public static final java.util.List<ServerPlayer> PLAYERS=new java.util.ArrayList<>();public java.util.List<ServerPlayer> players(){return PLAYERS;}"
    "public net.minecraft.server.MinecraftServer getServer(){return null;}"
    "public net.minecraft.world.level.block.entity.BlockEntity getBlockEntity(BlockPos p){return bes.get(p) instanceof net.minecraft.world.level.block.entity.BlockEntity b?b:null;}")
assert "dimension()" in STUBS[_SL]
_SP = "net/minecraft/server/level/ServerPlayer.java"
STUBS[_SP] = ("package net.minecraft.server.level;public class ServerPlayer{public net.minecraft.world.inventory.AbstractContainerMenu containerMenu;"
              "public boolean isAlive(){return true;}public boolean isSpectator(){return false;}public net.minecraft.world.level.Level level(){return null;}"
              "public static final java.util.List<String> MSGS=new java.util.ArrayList<>();public void displayClientMessage(net.minecraft.network.chat.Component c,boolean bar){MSGS.add(c.key);}}")
STUBS["net/minecraft/network/chat/Component.java"] = ("package net.minecraft.network.chat;public class Component{public final String key;Component(String k){key=k;}"
                                                      "public static Component translatable(String k,Object... a){return new Component(k);}}")
_SEATS = "com/yourname/radaraddon/console/ConsoleSeats.java"
STUBS[_SEATS] = STUBS[_SEATS].replace(
    "public static boolean isSeatedAt(net.minecraft.server.level.ServerPlayer p,net.minecraft.core.BlockPos c){return false;}",
    "public static boolean isSeatedAt(net.minecraft.server.level.ServerPlayer p,net.minecraft.core.BlockPos c){return seated;}").replace(
    "public class ConsoleSeats{",
    "public class ConsoleSeats{public static boolean seated;public static boolean anySeated(net.minecraft.server.level.ServerLevel sl,net.minecraft.core.BlockPos c){return seated&&ConsoleWorld.core(sl,c)!=null;}")
# operator = seated or standing within 8 blocks (real rule tested in test_console_fc with the real ConsoleOperator)
STUBS["com/yourname/radaraddon/console/ConsoleOperator.java"] = (
    "package com.yourname.radaraddon.console;public final class ConsoleOperator{public static boolean near;"
    "public static java.util.List<net.minecraft.server.level.ServerPlayer> at(net.minecraft.server.level.ServerLevel sl,net.minecraft.core.BlockPos c){"
    "java.util.List<net.minecraft.server.level.ServerPlayer> o=new java.util.ArrayList<>();for(net.minecraft.server.level.ServerPlayer p:sl.players())if(near||ConsoleSeats.isSeatedAt(p,c))o.add(p);return o;}}")
_AI = "com/yourname/radaraddon/radar/AntennaIndex.java"


def be(name, extra=""):
    return ("package com.yourname.radaraddon.block.entity;public class " + name + " extends net.minecraft.world.level.block.entity.BlockEntity{"
            "public " + name + "(){super(null,null,null);}public boolean isPowered(){return false;}public boolean isWarmingUp(){return false;}"
            "public boolean isUserPowerOff(){return false;}public void setPowered(boolean b){}" + extra + "}")


def menu(name):
    return ("package com.yourname.radaraddon.menu;public class " + name + " extends net.minecraft.world.inventory.AbstractContainerMenu{"
            "public net.minecraft.core.BlockPos getBlockPos(){return null;}}")


STUBS.update({
    "net/minecraft/world/entity/Entity.java": "package net.minecraft.world.entity;public class Entity{}",
    "com/yourname/radaraddon/guidance/aam/AamKind.java": "package com.yourname.radaraddon.guidance.aam;public class AamKind{public static boolean isVlsSamName(String n){return false;}public static boolean isVlsClusterName(String n){return false;}}",
    "net/minecraft/resources/ResourceKey.java": "package net.minecraft.resources;public class ResourceKey<T>{}",
    "net/minecraft/server/MinecraftServer.java": "package net.minecraft.server;public class MinecraftServer{public net.minecraft.server.players.PlayerList getPlayerList(){return null;}}",
    "net/minecraft/server/players/PlayerList.java": "package net.minecraft.server.players;public class PlayerList{public java.util.List<net.minecraft.server.level.ServerPlayer> getPlayers(){return java.util.List.of();}public net.minecraft.server.level.ServerPlayer getPlayer(java.util.UUID u){return null;}}",
    "net/minecraft/world/inventory/AbstractContainerMenu.java": "package net.minecraft.world.inventory;public class AbstractContainerMenu{}",
    "net/minecraft/util/Mth.java": "package net.minecraft.util;public class Mth{public static int clamp(int v,int a,int b){return v<a?a:Math.min(b,v);}}",
    "net/minecraft/world/phys/Vec3.java": "package net.minecraft.world.phys;public class Vec3{public final double x,y,z;public Vec3(double x,double y,double z){this.x=x;this.y=y;this.z=z;}}",
    _AI: '''package com.yourname.radaraddon.radar;import net.minecraft.core.BlockPos;import com.yourname.radaraddon.block.entity.RadarAntennaBlockEntity;
public class AntennaIndex{public static final java.util.List<String> RELEASED=new java.util.ArrayList<>();public static RadarAntennaBlockEntity ant;
public static void releaseConsole(Object l,BlockPos dish,BlockPos console){RELEASED.add(dish+"<"+console);}
public static RadarAntennaBlockEntity findForConsole(net.minecraft.world.level.Level l,BlockPos c){return ant;}
public static BlockPos rfBlockOf(net.minecraft.world.level.Level l,BlockPos c){return ant!=null&&ant.feed?ant.pos:null;}}''',
    "com/yourname/radaraddon/block/entity/RadarAntennaBlockEntity.java": '''package com.yourname.radaraddon.block.entity;
public class RadarAntennaBlockEntity{public boolean feed=true;public net.minecraft.core.BlockPos pos=new net.minecraft.core.BlockPos(5,80,5);public net.minecraft.world.phys.Vec3 view=new net.minecraft.world.phys.Vec3(0,0,1);
public float feedGhz(){return 3f;}public float headingRateDegPerTick(){return 9f;}public float searchHalfDeg(com.yourname.radaraddon.RadarBand b){return 60f;}
public net.minecraft.world.phys.Vec3 viewVectorWorld(){return view;}}''',
    "com/yourname/radaraddon/RadarBand.java": "package com.yourname.radaraddon;public enum RadarBand{S,L;public static RadarBand fromGHz(float g){return S;}}",
    "com/yourname/radaraddon/IffRegistry.java": "package com.yourname.radaraddon;public class IffRegistry{public static int clamp(int c){return Math.max(0,Math.min(7777,c));}}",
    "com/yourname/radaraddon/DataLinkRegistry.java": '''package com.yourname.radaraddon;import net.minecraft.core.BlockPos;import java.util.*;
public class DataLinkRegistry{public enum Kind{SEARCH,AIRBORNE}public record DataLinkEntry(BlockPos radarPos){}
public static final Map<String,DataLinkEntry> REG=new HashMap<>();
public static void register(Object l,BlockPos p){REG.put(generateChannelName(null,p),new DataLinkEntry(p));}
public static void unregister(Object l,BlockPos p){REG.remove(generateChannelName(null,p));}
public static DataLinkEntry getEntry(Object l,String ch){return REG.get(ch);}public static boolean isLive(Object l,DataLinkEntry e){return e!=null;}
public static String generateChannelName(Object l,BlockPos p){return "DL-"+p.toShortString();}
public static String defaultCallsign(Kind k,BlockPos p){return "SR-"+p.getX();}public static String sanitizeCallsign(String s){return s==null?"":s.trim();}}''',
    "com/yourname/radaraddon/display/SensorFeedWatchRegistry.java": '''package com.yourname.radaraddon.display;
public class SensorFeedWatchRegistry{public static boolean watched;public static int pushes;
public static boolean hasWatchers(net.minecraft.server.level.ServerLevel l,net.minecraft.core.BlockPos p){return watched;}
public static void forEachWatcher(net.minecraft.server.level.ServerLevel l,net.minecraft.core.BlockPos p,java.util.function.Consumer<net.minecraft.server.level.ServerPlayer> c){if(watched)pushes++;}}''',
    "com/yourname/radaraddon/guidance/RadiatingEmitterKind.java": "package com.yourname.radaraddon.guidance;public enum RadiatingEmitterKind{SEARCH}",
    "com/yourname/radaraddon/guidance/RadiatingEmitterIndex.java": '''package com.yourname.radaraddon.guidance;import net.minecraft.core.BlockPos;
public class RadiatingEmitterIndex{public static final java.util.Map<BlockPos,BlockPos> ON=new java.util.HashMap<>();
public static void upsert(Object l,BlockPos p,long ship,RadiatingEmitterKind k,boolean r,BlockPos rf){ON.put(p,rf);}public static void remove(Object l,BlockPos p){ON.remove(p);}}''',
    "com/yourname/radaraddon/radar/RadarFeedOps.java": "package com.yourname.radaraddon.radar;public class RadarFeedOps{public static final int TUNE_COOLDOWN=60;}",
    "com/yourname/radaraddon/radar/RadarSetEmit.java": '''package com.yourname.radaraddon.radar;
public class RadarSetEmit{public static int radius(RadarSetState s,double max){return (int)Math.max(16,Math.min(s.searchRadius,max));}}''',
    "com/yourname/radaraddon/radar/ScanContext.java": '''package com.yourname.radaraddon.radar;import net.minecraft.world.phys.Vec3;
public class ScanContext{public final Vec3 origin=new Vec3(0,64,0);public final double maxRange=9000;
public static ScanContext forSearch(RadarSetHost h,net.minecraft.server.level.ServerLevel l,net.minecraft.core.BlockPos p){return new ScanContext();}
public static long ownShipId(net.minecraft.world.level.Level l,net.minecraft.core.BlockPos p){return 0L;}
public static double headingOf(Vec3 v){return Math.toDegrees(Math.atan2(v.z,v.x));}}''',
    # D3a scan kernel: recorded; scan() fills the fake contacts and publishes the link like RadarSetScan does
    "com/yourname/radaraddon/radar/RadarSetScan.java": '''package com.yourname.radaraddon.radar;import com.yourname.radaraddon.vs2.ShipScanResult;import java.util.*;
public class RadarSetScan{public static int drives,scans,emits;public static final List<ShipScanResult> FAKE=new ArrayList<>();public static boolean jam;public static float lastSectorHalf;
public static void drive(net.minecraft.world.level.Level l,net.minecraft.core.BlockPos p,RadarSetState s){if(s!=null&&s.active()){drives++;lastSectorHalf=s.sectorHalf;}}
public static void scan(RadarSetHost h,net.minecraft.world.level.Level l){if(!h.radarSet().active())return;scans++;h.replaceScanResults(FAKE);
 h.setLastJam(jam?com.yourname.radaraddon.sensor.RadarJamVerdict.JAMMED:com.yourname.radaraddon.sensor.RadarJamVerdict.NONE);publishLink(h,(net.minecraft.server.level.ServerLevel)l);emits++;}
public static void refreshIffFriends(RadarSetHost h,net.minecraft.server.level.ServerLevel l,ScanContext c){}
public static void publishLink(RadarSetHost h,net.minecraft.server.level.ServerLevel l){RadarSetState s=h.radarSet();
 if(!s.active()||!s.dlink||AntennaIndex.findForConsole(l,h.radarSetPos())==null)com.yourname.radaraddon.DataLinkRegistry.unregister(l,h.radarSetPos());else com.yourname.radaraddon.DataLinkRegistry.register(l,h.radarSetPos());}
public static void emit(RadarSetHost h,net.minecraft.server.level.ServerLevel l,List<ShipScanResult> r,boolean j,ScanContext c){emits++;}
public static void emitTo(RadarSetHost h,net.minecraft.server.level.ServerPlayer p,ScanContext c){}}''',
    "com/yourname/radaraddon/radar/SensorHalt.java": '''package com.yourname.radaraddon.radar;
public class SensorHalt{public static int halts;public static void haltRadar(net.minecraft.world.level.Level l,net.minecraft.core.BlockPos p){halts++;com.yourname.radaraddon.guidance.RadiatingEmitterIndex.remove(l,p);com.yourname.radaraddon.DataLinkRegistry.unregister(l,p);}}''',
    "com/yourname/radaraddon/radar/SensorTickGate.java": '''package com.yourname.radaraddon.radar;
public class SensorTickGate{public static boolean run=true;public static boolean shouldRun(net.minecraft.world.level.Level l,net.minecraft.core.BlockPos p){return run;}
public static boolean chunkLoaded(net.minecraft.server.level.ServerLevel l,net.minecraft.core.BlockPos p){return true;}}''',
    "com/yourname/radaraddon/radar/SensorAiLease.java": "package com.yourname.radaraddon.radar;public class SensorAiLease{public static boolean coversPos(net.minecraft.server.level.ServerLevel l,net.minecraft.core.BlockPos p){return false;}}",
    "com/yourname/radaraddon/vs2/VS2ReflectionHelper.java": "package com.yourname.radaraddon.vs2;public class VS2ReflectionHelper{public static Object getShipManagingPos(Object l,Object p){return null;}public static long getShipId(Object s){return 0;}}",
    "com/yourname/radaraddon/vs2/ShipScanResult.java": '''package com.yourname.radaraddon.vs2;
public class ShipScanResult{public final long shipId;public final net.minecraft.world.phys.Vec3 center;public final boolean iffFriend;
public ShipScanResult(long id,double x,double z,boolean f){shipId=id;center=new net.minecraft.world.phys.Vec3(x,64,z);iffFriend=f;}}''',
    "com/yourname/radaraddon/sensor/RadarFrame.java": "package com.yourname.radaraddon.sensor;public class RadarFrame{}",
    "com/yourname/radaraddon/sensor/RadarJamVerdict.java": "package com.yourname.radaraddon.sensor;public enum RadarJamVerdict{NONE,JAMMED}",
    "com/yourname/radaraddon/sensor/RadarJamRules.java": "package com.yourname.radaraddon.sensor;public class RadarJamRules{public static boolean suppressed(RadarJamVerdict v){return v==RadarJamVerdict.JAMMED;}}",
    "com/yourname/radaraddon/sensor/RadarTrackBank.java": "package com.yourname.radaraddon.sensor;public class RadarTrackBank{public void clear(){}}",
    "com/yourname/radaraddon/sensor/SensorDisplayField.java": "package com.yourname.radaraddon.sensor;public class SensorDisplayField{public void clear(){}}",
    "com/yourname/radaraddon/network/LockShipPacket.java": '''package com.yourname.radaraddon.network;
public class LockShipPacket{public static final java.util.List<Long> HANDOFFS=new java.util.ArrayList<>();
public static boolean handOff(net.minecraft.world.level.Level l,net.minecraft.core.BlockPos p,long id,net.minecraft.server.level.ServerPlayer s){HANDOFFS.add(id);return true;}}''',
    "com/yourname/radaraddon/console/ConsoleCoreMenu.java": "package com.yourname.radaraddon.console;public class ConsoleCoreMenu extends net.minecraft.world.inventory.AbstractContainerMenu{public net.minecraft.core.BlockPos getBlockPos(){return null;}}",
    "com/yourname/radaraddon/block/entity/AirborneRadarBlockEntity.java": be("AirborneRadarBlockEntity", "public static final java.util.Map<java.util.UUID,net.minecraft.core.BlockPos> HEADTRACK_PLAYERS=new java.util.HashMap<>();"),
    "com/yourname/radaraddon/block/entity/AirborneFcrBlockEntity.java": be("AirborneFcrBlockEntity", "public static final java.util.Map<java.util.UUID,net.minecraft.core.BlockPos> FCR_PLAYERS=new java.util.HashMap<>();"),
})
for n in ("CoordinateDesignatorBlockEntity", "ESMBlockEntity", "MissileWarningBlockEntity", "SearchRadarBlockEntity",
          "SonarBlockEntity", "TrackingRadarBlockEntity"):
    STUBS["com/yourname/radaraddon/block/entity/" + n + ".java"] = be(n)
for n in ("AirborneFcrMenu", "AirborneRadarMenu", "CoordinateDesignatorMenu", "ESMMenu", "MissileWarningMenu",
          "SearchRadarMenu", "SonarMenu", "TrackingRadarMenu"):
    STUBS["com/yourname/radaraddon/menu/" + n + ".java"] = menu(n)

HARNESS = r'''
import com.yourname.radaraddon.console.*;
import com.yourname.radaraddon.radar.*;
import com.yourname.radaraddon.client.console.*;
import com.yourname.radaraddon.vs2.ShipScanResult;
import com.yourname.radaraddon.block.entity.RadarAntennaBlockEntity;
import com.yourname.radaraddon.guidance.RadiatingEmitterIndex;
import com.yourname.radaraddon.DataLinkRegistry;
import com.yourname.radaraddon.network.LockShipPacket;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.*;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.state.BlockState;
import java.util.*;

public class RadarChecks {
 static int n; static void ok(boolean v,String why){n++;if(!v)throw new AssertionError(why);}
 static boolean near(double a,double b){return Math.abs(a-b)<1e-4;}
 static BlockPos p(int x,int y,int z){return new BlockPos(x,y,z);}
 static ServerLevel world; static final BlockState CORE=new BlockState("radaraddon:console_core");
 static final BlockPos C=p(0,64,0), PA=p(1,64,0), PB=p(2,64,0), PC=p(3,64,0);
 static ConsoleCoreBlockEntity core; static ConsolePanelBlockEntity pa,pb,pc;
 static ConsolePanelBlockEntity panel(BlockPos q){ConsolePanelBlockEntity b=new ConsolePanelBlockEntity(q,new BlockState("radaraddon:panel"));b.setLevel(world);world.put(q,ConsoleNodeKind.PANEL,b);return b;}
 static void tick(){world.gameTime++;ConsoleCoreBlockEntity.serverTick(world,C,core.getBlockState(),core);}
 static void ticks(int k){for(int i=0;i<k;i++)tick();}
 static RadarSetState s(){return core.radarSet();}
 static ConsolePort pp(ConsolePanelBlockEntity panel,ConsolePart part,String id){return ConsolePartPorts.portOf(C,panel.getBlockPos(),part,id);}
 static ConsolePort cp(String id){return ConsoleCorePorts.byId(id).port();}
 static void wire(ConsolePort a,ConsolePort b){int r=core.graph().connect(a,b);ok(r==ConsoleFeedbackPacket.CONNECTED,"connect "+a.id()+" -> "+b.id()+" = "+r);core.cablesChanged(world);}
 static void cut(String coreId){List<ConsoleCable> gone=core.graph().removePort(cp(coreId).end());for(ConsoleCable c:gone)ConsoleGraph.resetInput(core,c);ok(!gone.isEmpty(),"cut "+coreId);core.cablesChanged(world);}
 static ConsolePart put(ConsolePanelBlockEntity panel,ConsolePartType t,int cx,int cy){ConsolePart q=panel.parts().place(t,cx,cy,t.w,t.h,null);ok(q!=null,"place "+t.id);return q;}
 static ConsolePart put(ConsolePanelBlockEntity panel,ConsolePartType t,int cx,int cy,int w,int h){ConsolePart q=panel.parts().place(t,cx,cy,w,h,null);ok(q!=null,"place "+t.id);return q;}
 static double out(String id){return ConsoleRadarPorts.out(ConsoleCorePorts.byId(id),s(),core.radarLive(),world.gameTime);}
 static void fresh(){
  world=new ServerLevel();core=new ConsoleCoreBlockEntity(C,CORE);core.setLevel(world);world.put(C,ConsoleNodeKind.CORE,core);
  pa=panel(PA);pb=panel(PB);pc=panel(PC);
  AntennaIndex.ant=new RadarAntennaBlockEntity();RadiatingEmitterIndex.ON.clear();DataLinkRegistry.REG.clear();LockShipPacket.HANDOFFS.clear();
  RadarSetScan.FAKE.clear();RadarSetScan.scans=0;RadarSetScan.drives=0;RadarSetScan.jam=false;SensorTickGate.run=true;
  ConsoleSeats.seated=false;com.yourname.radaraddon.display.SensorFeedWatchRegistry.watched=false;SensorIdlePower.clearDimension(world.dimension());
 }
 /** pwr + tx switches wired and on, radar warmed up */
 static ConsolePart[] powerUp(){
  ConsolePart pw=put(pc,ConsolePartTypes.TOGGLE2,0,3), tx=put(pc,ConsolePartTypes.TOGGLE2,1,3);
  wire(pp(pc,pw,"on"),cp("set.pwr"));wire(pp(pc,tx,"on"),cp("set.tx"));
  pw.state.putByte("Pos",(byte)1);tx.state.putByte("Pos",(byte)1);ticks(RadarSetState.WARM_UP_TOTAL+2);
  ok(s().active()&&s().tx,"powered and radiating after warm-up");return new ConsolePart[]{pw,tx};
 }

 public static void main(String[] a){
  // ================= A: unwired = everything off (invariant 2)
  fresh();
  ConsolePart idleTog=put(pa,ConsolePartTypes.TOGGLE2,0,0);idleTog.state.putByte("Pos",(byte)1);
  ConsolePart idleKnob=put(pa,ConsolePartTypes.KNOB,1,0);idleKnob.state.putFloat("Val",1f);
  ticks(200);
  ok(core.members().size()==3,"three panels are members");
  ok(!s().powered&&!s().warmingUp&&!s().coolingDown&&!s().active(),"A: parts placed but no cable -> radar never powers (no warm-up)");
  ok(!s().tx&&!s().dlink&&!s().mti&&!s().tws&&s().gain==0f&&s().bright==0f&&s().azMark==0f&&s().rngMark==0f&&s().selected==0L,"A: tx/dlink/mti/tws/gain/bright/marks/selection all default off");
  ok(s().searchRadius==RadarSetState.rangeForStep(0)&&s().searchRadius==75,"A: range = step 0 (75 m)");
  ok(RadiatingEmitterIndex.ON.isEmpty()&&DataLinkRegistry.REG.isEmpty()&&RadarSetScan.scans==0&&RadarSetScan.drives==0,"A: no emitter, no data link, no scan, no antenna command");
  for(ConsoleCorePorts.Spec sp:ConsoleCorePorts.all())if(sp.output()&&sp.type()!=ConsoleSignal.V&&!Set.of("out.ant_ok","out.range_m","out.ant_az").contains(sp.id()))ok(out(sp.id())==0,"A: OUT "+sp.id()+" = 0 while off");
  ok(out("out.ant_ok")==1&&out("out.range_m")==75&&near(out("out.ant_az"),90),"A: instruments still read while off: ant_ok (bound dish), ant_az (dish heading), range_m (default range)");
  ok(out("out.video_ppi")==ConsoleCorePorts.VIDEO_PPI&&out("out.video_a")==ConsoleCorePorts.VIDEO_A&&out("out.video_b")==ConsoleCorePorts.VIDEO_B,"A: V ports = picture kind constants");
  {RadarSetState off=ConsoleRadarPorts.offState();ok(!off.powered&&!off.tx&&!off.dlink&&off.sectorHalf==RadarSetState.DEFAULT_SECTOR_HALF,"A: offState");}

  // ================= B: IN ports (TK-007 4.2 front 0..15)
  // set.pwr
  fresh();
  ConsolePart pw=put(pc,ConsolePartTypes.TOGGLE2,0,3);wire(pp(pc,pw,"on"),cp("set.pwr"));
  ticks(5);ok(!s().powered&&!s().warmingUp,"B pwr: wired but switch off -> off");
  pw.state.putByte("Pos",(byte)1);tick();
  ok(s().warmingUp&&!s().powered,"B pwr: switch on -> warm-up starts");
  ticks(RadarSetState.WARM_UP_TOTAL);ok(s().active(),"B pwr: warm-up done after "+RadarSetState.WARM_UP_TOTAL+" ticks");
  cut("set.pwr");tick();ok(!s().powered&&s().coolingDown,"B pwr: cable cut -> default off (cool-down)");
  ticks(RadarSetState.COOL_DOWN_TOTAL+2);ok(!s().coolingDown&&!s().active(),"B pwr: cool-down ends, stays off");
  // set.tx
  fresh();ConsolePart[] up=powerUp();
  ok(RadiatingEmitterIndex.ON.containsKey(C)&&RadarSetScan.scans>0,"B tx: radiating (emitter index) and scanning");
  RadarSetScan.FAKE.add(new ShipScanResult(11,400,0,false));ticks(30);ok(core.radar().radarSetResults().size()==1,"B tx: contacts appear");
  int scansBefore=RadarSetScan.scans,drivesBefore=RadarSetScan.drives;
  cut("set.tx");ticks(40);
  ok(!s().tx&&s().active(),"B tx: cut -> tx default false, set stays powered");
  ok(!RadiatingEmitterIndex.ON.containsKey(C)&&core.radar().radarSetResults().isEmpty()&&RadarSetScan.scans==scansBefore,"B tx: no emitter, no contacts, no further scans");
  ok(RadarSetScan.drives>drivesBefore,"B tx: antenna still commanded (turns without radiating)");
  // set.range (6-detent knob 0..5) / set.gain / set.bright / set.rng_mark (continuous knobs) / set.freq
  fresh();powerUp();
  ConsolePart rk=put(pa,ConsolePartTypes.KNOB,0,0);rk.state.putByte("Detents",(byte)6);rk.state.putFloat("Val",1f);
  wire(pp(pa,rk,"val"),cp("set.range"));tick();ok(s().searchRadius==9000,"B range: knob step 5 -> 9000: "+s().searchRadius);
  rk.state.putFloat("Val",0.4f);tick();ok(s().searchRadius==1500,"B range: knob 0.4*5 = step 2 -> 1500");
  cut("set.range");tick();ok(s().searchRadius==75,"B range: cut -> step 0 (75)");
  ConsolePart gk=put(pa,ConsolePartTypes.KNOB,1,0);gk.state.putFloat("Val",0.7f);wire(pp(pa,gk,"val"),cp("set.gain"));tick();
  ok(near(s().gain,0.7),"B gain: 0.7");cut("set.gain");tick();ok(s().gain==0f,"B gain: cut -> 0");
  ConsolePart bk=put(pa,ConsolePartTypes.KNOB,2,0);bk.state.putFloat("Val",0.6f);wire(pp(pa,bk,"val"),cp("set.bright"));tick();
  ok(near(s().bright,0.6),"B bright: 0.6");cut("set.bright");tick();ok(s().bright==0f,"B bright: cut -> 0");
  ConsolePart mk=put(pa,ConsolePartTypes.KNOB,3,0);mk.state.putFloat("Val",0.5f);wire(pp(pa,mk,"val"),cp("set.rng_mark"));tick();
  ok(near(s().rngMark,0.5),"B rng_mark: 0.5");cut("set.rng_mark");tick();ok(s().rngMark==0f,"B rng_mark: cut -> 0");
  {CompoundTag before=new CompoundTag();s().save(before);ConsolePart fk=put(pa,ConsolePartTypes.KNOB,0,1);fk.state.putFloat("Val",0.9f);wire(pp(pa,fk,"val"),cp("set.freq"));tick();
   CompoundTag after=new CompoundTag();s().save(after);ok(before.getCompound("RadarSet").getFloat("Gain")==after.getCompound("RadarSet").getFloat("Gain")&&s().searchRadius==75&&s().bright==0f,"B freq: decorative, changes nothing");cut("set.freq");tick();}
  // set.mti / set.tws / set.dlink (toggles)
  ConsolePart mt=put(pb,ConsolePartTypes.TOGGLE2,0,0);mt.state.putByte("Pos",(byte)1);wire(pp(pb,mt,"on"),cp("set.mti"));tick();
  ok(s().mti,"B mti: on");cut("set.mti");tick();ok(!s().mti,"B mti: cut -> off");
  ConsolePart tw=put(pb,ConsolePartTypes.TOGGLE2,1,0);tw.state.putByte("Pos",(byte)1);int d0=RadarSetScan.drives;wire(pp(pb,tw,"on"),cp("set.tws"));tick();
  ok(s().tws&&RadarSetScan.drives>d0,"B tws: sector scan on, antenna re-commanded");cut("set.tws");tick();ok(!s().tws,"B tws: cut -> circular scan");
  ConsolePart dl=put(pb,ConsolePartTypes.TOGGLE2,2,0);dl.state.putByte("Pos",(byte)1);wire(pp(pb,dl,"on"),cp("set.dlink"));ticks(30);
  ok(s().dlink&&DataLinkRegistry.REG.containsKey("DL-0, 64, 0"),"B dlink: on -> registered in DataLinkRegistry (key = core pos)");
  ticks(1);ok(out("out.dlink_ok")==1,"B dlink: out.dlink_ok");
  cut("set.dlink");ticks(2);ok(!s().dlink&&DataLinkRegistry.REG.isEmpty(),"B dlink: cut -> off and unregistered");
  // set.sector_ctr / set.sector_w / set.az_mark (wheels, 0..360)
  ConsolePart wc=put(pb,ConsolePartTypes.WHEEL,0,2,2,2);wc.state.putFloat("Ang",123f);wire(pp(pb,wc,"ang"),cp("set.sector_ctr"));tick();
  ok(near(s().sectorCtr,123),"B sector_ctr: 123");cut("set.sector_ctr");tick();ok(s().sectorCtr==0f,"B sector_ctr: cut -> 0");
  ConsolePart ww=put(pb,ConsolePartTypes.WHEEL,2,2,2,2);ww.state.putFloat("Ang",40f);wire(pp(pb,ww,"ang"),cp("set.sector_w"));tick();
  ok(near(s().sectorHalf,40)&&near(RadarSetScan.lastSectorHalf,40),"B sector_w: 40 deg half angle reaches the antenna command");
  ww.state.putFloat("Ang",200f);tick();ok(near(s().sectorHalf,75),"B sector_w: clamped to 75");
  cut("set.sector_w");tick();ok(near(s().sectorHalf,RadarSetState.MIN_SECTOR_HALF),"B sector_w: cut -> port default 0 -> clamped to the 10 deg minimum");
  ConsolePart wa=put(pc,ConsolePartTypes.WHEEL,2,0,2,2);wa.state.putFloat("Ang",200f);wire(pp(pc,wa,"ang"),cp("set.az_mark"));tick();
  ok(near(s().azMark,200),"B az_mark: 200");cut("set.az_mark");tick();ok(s().azMark==0f,"B az_mark: cut -> 0");
  // E ports: set.iff_int / set.mark / set.send_fcr (buttons)
  fresh();powerUp();
  RadarSetScan.FAKE.add(new ShipScanResult(21,0,300,false));RadarSetScan.FAKE.add(new ShipScanResult(22,-300,0,true));RadarSetScan.FAKE.add(new ShipScanResult(23,300,0,false));ticks(30);
  ok(core.radar().radarSetResults().size()==3,"three contacts");
  ConsolePart ib=put(pa,ConsolePartTypes.BUTTON,0,0),mb=put(pa,ConsolePartTypes.BUTTON,1,0),fb=put(pa,ConsolePartTypes.BUTTON,2,0);
  wire(pp(pa,ib,"press"),cp("set.iff_int"));wire(pp(pa,mb,"press"),cp("set.mark"));wire(pp(pa,fb,"press"),cp("set.send_fcr"));
  ib.state.putBoolean("Down",true);tick();long iffAt=world.gameTime;
  ok(s().iffUntil==iffAt+RadarSetDriver.IFF_SHOW_TICKS,"B iff_int: press -> 2 s IFF window");
  ticks(5);ok(s().iffUntil==iffAt+RadarSetDriver.IFF_SHOW_TICKS,"B iff_int: held button pulses once");
  ib.state.putBoolean("Down",false);tick();cut("set.iff_int");ib.state.putBoolean("Down",true);ticks(3);
  ok(s().iffUntil==iffAt+RadarSetDriver.IFF_SHOW_TICKS,"B iff_int: cut -> press does nothing");
  // mark: az 90 (south, +z) x rng 300/9000 -> contact 21 at (0,300)
  ConsolePart am=put(pb,ConsolePartTypes.WHEEL,0,0,2,2),rm=put(pb,ConsolePartTypes.KNOB,2,0);am.state.putFloat("Ang",90f);rm.state.putFloat("Val",300f/9000f);
  wire(pp(pb,am,"ang"),cp("set.az_mark"));wire(pp(pb,rm,"val"),cp("set.rng_mark"));
  ConsolePart rk2=put(pb,ConsolePartTypes.KNOB,3,0);rk2.state.putByte("Detents",(byte)6);rk2.state.putFloat("Val",1f);wire(pp(pb,rk2,"val"),cp("set.range"));
  tick();ok(s().selected==0L,"no mark before the press");
  // operator feedback (MARK / TO FC have no lamp of their own): action-bar messages to the operator standing at the console (no seat needed)
  net.minecraft.server.level.ServerPlayer opr=new net.minecraft.server.level.ServerPlayer();net.minecraft.server.level.ServerLevel.PLAYERS.add(opr);boolean wasSeated=ConsoleSeats.seated;ConsoleOperator.near=true;
  fb.state.putBoolean("Down",true);tick();ok(net.minecraft.server.level.ServerPlayer.MSGS.equals(List.of("console.radar.handoff_nomark"))&&LockShipPacket.HANDOFFS.isEmpty(),"TO FC with nothing marked: told, nothing handed off: "+net.minecraft.server.level.ServerPlayer.MSGS);
  fb.state.putBoolean("Down",false);tick();
  mb.state.putBoolean("Down",true);tick();ok(s().selected==21L,"B mark: press selects the contact nearest the az x range mark crossing: "+s().selected);
  ok(net.minecraft.server.level.ServerPlayer.MSGS.get(net.minecraft.server.level.ServerPlayer.MSGS.size()-1).equals("console.radar.mark_ok"),"MARK tells the operator what was selected");
  mb.state.putBoolean("Down",false);am.state.putFloat("Ang",0f);tick();mb.state.putBoolean("Down",true);tick();ok(s().selected==23L,"B mark: az 0 (east) -> contact 23");
  fb.state.putBoolean("Down",true);tick();ok(LockShipPacket.HANDOFFS.equals(List.of(23L)),"B send_fcr: press hands the selected target to the FCR: "+LockShipPacket.HANDOFFS);
  ticks(3);ok(LockShipPacket.HANDOFFS.size()==1,"B send_fcr: one hand-off per press");
  ok(net.minecraft.server.level.ServerPlayer.MSGS.get(net.minecraft.server.level.ServerPlayer.MSGS.size()-1).equals("console.radar.handoff_ok"),"TO FC tells the operator it was handed off");
  ConsoleSeats.seated=wasSeated;ConsoleOperator.near=false;net.minecraft.server.level.ServerLevel.PLAYERS.clear();
  mb.state.putBoolean("Down",false);fb.state.putBoolean("Down",false);tick();cut("set.mark");cut("set.send_fcr");
  am.state.putFloat("Ang",90f);mb.state.putBoolean("Down",true);fb.state.putBoolean("Down",true);ticks(3);
  ok(s().selected==23L&&LockShipPacket.HANDOFFS.size()==1,"B mark/send_fcr: cut -> presses do nothing");
  ok(ConsoleRadarPorts.pickMark(0,0,new double[0],new double[0],new long[0],0f,0.5f,1000)==0L,"pickMark: no contacts -> 0");
  // last cable removed -> graph empty -> inputs still evaluated, back to defaults
  fresh();{ConsolePart q=put(pc,ConsolePartTypes.TOGGLE2,0,0);q.state.putByte("Pos",(byte)1);wire(pp(pc,q,"on"),cp("set.pwr"));ticks(3);ok(s().warmingUp,"pwr only cable: warming");
   cut("set.pwr");ok(core.cableCount()==0,"graph empty");tick();ok(!s().powered&&!s().warmingUp,"B: removing the LAST cable still returns the port to default (graph evaluated when empty)");}

  // ================= C: OUT ports (right 0..10, back 0..2)
  fresh();
  ConsolePart lpw=put(pa,ConsolePartTypes.LAMP,0,0),lwm=put(pa,ConsolePartTypes.LAMP,1,0),ltx=put(pa,ConsolePartTypes.LAMP,2,0),lant=put(pa,ConsolePartTypes.LAMP,3,0),ljam=put(pa,ConsolePartTypes.LAMP,0,1),ldl=put(pa,ConsolePartTypes.LAMP,1,1);
  ConsolePart maz=put(pa,ConsolePartTypes.METER,2,1),mct=put(pa,ConsolePartTypes.METER,3,1);maz.state.putFloat("Max",360f);mct.state.putFloat("Max",64f);
  ConsolePart drg=put(pa,ConsolePartTypes.DIGITS,0,2),te=put(pa,ConsolePartTypes.TERMINAL,2,2),tt=put(pa,ConsolePartTypes.TERMINAL,3,2);
  te.state.putByte("Type",ConsolePartPortSpec.SIG_E);tt.state.putByte("Type",ConsolePartPortSpec.SIG_T);
  ConsolePart crt=put(pb,ConsolePartTypes.CRT_PPI,0,0,2,2),crta=put(pb,ConsolePartTypes.CRT_A,2,0),crtb=put(pb,ConsolePartTypes.CRT_B,2,2,2,2);
  wire(cp("out.pwr_ok"),pp(pa,lpw,"on"));wire(cp("out.warming"),pp(pa,lwm,"on"));wire(cp("out.tx_on"),pp(pa,ltx,"on"));wire(cp("out.ant_ok"),pp(pa,lant,"on"));
  wire(cp("out.jammed"),pp(pa,ljam,"on"));wire(cp("out.dlink_ok"),pp(pa,ldl,"on"));wire(cp("out.ant_az"),pp(pa,maz,"val"));wire(cp("out.contacts"),pp(pa,mct,"val"));
  wire(cp("out.range_m"),pp(pa,drg,"val"));wire(cp("out.iff_reply"),pp(pa,te,"in"));wire(cp("out.tgt_sel"),pp(pa,tt,"in"));
  wire(cp("out.video_ppi"),pp(pb,crt,"video"));wire(cp("out.video_a"),pp(pb,crta,"video"));wire(cp("out.video_b"),pp(pb,crtb,"video"));
  ticks(3);
  ok(!lpw.state.getBoolean("On")&&!lwm.state.getBoolean("On")&&!ltx.state.getBoolean("On"),"C: off -> pwr_ok/warming/tx_on lamps dark");
  ok(lant.state.getBoolean("On"),"C ant_ok: dish bound -> lamp on");
  ok(near(maz.state.getFloat("Val"),90),"C ant_az: antenna view (0,0,1) = 90 deg (south): "+maz.state.getFloat("Val"));
  ok(crt.state.getByte("Video")==1&&crta.state.getByte("Video")==2&&crtb.state.getByte("Video")==3,"C video_ppi/a/b -> CRT Video kind 1/2/3");
  ok(near(drg.state.getFloat("Val"),75),"C range_m: digits show 75");
  ConsolePart cpw=put(pc,ConsolePartTypes.TOGGLE2,0,3),ctx=put(pc,ConsolePartTypes.TOGGLE2,1,3),cdl=put(pc,ConsolePartTypes.TOGGLE2,2,3),cib=put(pc,ConsolePartTypes.BUTTON,3,3),cmb=put(pc,ConsolePartTypes.BUTTON,3,2);
  wire(pp(pc,cpw,"on"),cp("set.pwr"));wire(pp(pc,ctx,"on"),cp("set.tx"));wire(pp(pc,cdl,"on"),cp("set.dlink"));wire(pp(pc,cib,"press"),cp("set.iff_int"));wire(pp(pc,cmb,"press"),cp("set.mark"));
  cpw.state.putByte("Pos",(byte)1);ticks(3);ok(lwm.state.getBoolean("On")&&!lpw.state.getBoolean("On"),"C warming: lamp on during warm-up");
  ticks(RadarSetState.WARM_UP_TOTAL);ok(lpw.state.getBoolean("On")&&!lwm.state.getBoolean("On"),"C pwr_ok: lamp on after warm-up");
  ok(!ltx.state.getBoolean("On"),"C tx_on: tx off -> dark");ctx.state.putByte("Pos",(byte)1);ticks(3);ok(ltx.state.getBoolean("On"),"C tx_on: tx + powered + dish -> lit");
  AntennaIndex.ant.feed=false;ticks(2);ok(!ltx.state.getBoolean("On")&&lant.state.getBoolean("On"),"C tx_on: dish without feed -> dark (ant_ok stays)");AntennaIndex.ant.feed=true;
  RadarSetScan.FAKE.add(new ShipScanResult(31,500,0,false));RadarSetScan.FAKE.add(new ShipScanResult(32,0,-500,true));ticks(30);
  ok(near(mct.state.getFloat("Val"),2),"C contacts: meter 2: "+mct.state.getFloat("Val"));
  cdl.state.putByte("Pos",(byte)1);ticks(30);ok(ldl.state.getBoolean("On"),"C dlink_ok: lamp on");
  RadarSetScan.jam=true;ticks(30);ok(ljam.state.getBoolean("On"),"C jammed: lamp on");RadarSetScan.jam=false;ticks(30);ok(!ljam.state.getBoolean("On"),"C jammed: clears");
  cib.state.putBoolean("Down",true);int pulses=0;for(int i=0;i<12;i++){tick();if(te.state.getFloat("Val")!=0f)pulses++;}
  ok(pulses==1,"C iff_reply: friend in the contacts after an interrogation -> exactly one pulse: "+pulses);
  cmb.state.putBoolean("Down",true);ticks(2);ok(s().selected!=0L&&tt.state.getLong("Ref")==s().selected,"C tgt_sel: T terminal carries the selected ship id "+tt.state.getLong("Ref"));
  AntennaIndex.ant.view=new net.minecraft.world.phys.Vec3(-1,0,0);ticks(2);ok(near(maz.state.getFloat("Val"),180),"C ant_az follows the dish: 180");
  // cut every OUT -> part inputs back to their defaults
  for(String id:new String[]{"out.pwr_ok","out.tx_on","out.ant_ok","out.contacts","out.range_m","out.dlink_ok","out.ant_az","out.tgt_sel","out.video_ppi","out.video_a","out.video_b","out.warming","out.jammed","out.iff_reply"})cut(id);
  ticks(2);
  ok(!lpw.state.getBoolean("On")&&!ltx.state.getBoolean("On")&&!lant.state.getBoolean("On")&&!ldl.state.getBoolean("On"),"C cut: lamps back to off");
  ok(mct.state.getFloat("Val")==0f&&maz.state.getFloat("Val")==0f&&drg.state.getFloat("Val")==0f&&tt.state.getLong("Ref")==0L,"C cut: meter/digits/T terminal back to 0");
  ok(crt.state.getByte("Video")==0&&crta.state.getByte("Video")==0&&crtb.state.getByte("Video")==0,"C cut: CRTs back to 'no video'");

  // ================= D: wired port on an unloaded panel is held, not cut
  fresh();{ConsolePart[] u=powerUp();world.unloaded.add(PC);ticks(5);
   ok(s().active()&&s().tx,"D: switches' panel unloaded -> radar keeps its state (cable skipped, not treated as default)");
   ok(core.cableCount()==2,"D: cables kept");world.unloaded.remove(PC);ticks(2);ok(s().active(),"D: panel back, still on");
   u[0].state.putByte("Pos",(byte)0);tick();ok(!s().powered&&s().coolingDown,"D: and the switch works again");}
  {ConsoleGraph g=new ConsoleGraph();ConsoleGraphHost nh=new ConsoleGraphHost(){public boolean unloaded(ConsoleCableEnd e){return false;}public ConsolePort partPort(ConsoleCableEnd e){return null;}
    public double readPart(ConsoleCableEnd e,ConsolePort p){return 0;}public void writePart(ConsoleCableEnd e,ConsolePort p,double v){}public double coreOut(ConsoleCorePorts.Spec s){return 0;}public void dropped(ConsoleCable c,String w){}};
   Map<String,Object> ch=ConsoleRadarPorts.changedInputs(g.evaluate(nh),g);
   ok(ch.size()==13&&ch.get("set.pwr").equals(Boolean.FALSE)&&ch.get("set.range").equals(0.0)&&ch.get("set.iff_int")==null,"first evaluation hands every B/N IN default to the driver (E only on a pulse): "+ch.keySet());
   ok(ConsoleRadarPorts.changedInputs(g.evaluate(nh),g).isEmpty(),"steady: nothing handed over");}

  // ================= E: idle power-off and "in use"
  fresh();{ConsolePart[] u=powerUp();ConsoleSeats.seated=true;ticks(SensorIdlePower.IDLE_TICKS+400);
   ok(s().active(),"E: seated 10+ min -> not idle-powered-off");
   ConsoleSeats.seated=false;com.yourname.radaraddon.display.SensorFeedWatchRegistry.watched=true;ticks(SensorIdlePower.IDLE_TICKS+400);
   ok(s().active(),"E: someone watching a CRT (feed watcher) 10+ min -> stays on");
   com.yourname.radaraddon.display.SensorFeedWatchRegistry.watched=false;ticks(SensorIdlePower.IDLE_TICKS+400);
   ok(!s().powered,"E: nobody seated / watching for 10 min -> idle power-off");
   ok(core.inputs().bool("set.pwr"),"E: power switch still on");
   ticks(200);ok(!s().powered&&!s().warmingUp,"E: idle-off is not undone by the still-on switch (no change on the port)");
   SensorIdlePower.wake(world,C);tick();ok(s().warmingUp,"E: wake (CRT watcher / wall screen) with set.pwr wired on -> warms up again");
   ticks(RadarSetState.WARM_UP_TOTAL+2);cut("set.pwr");ticks(RadarSetState.COOL_DOWN_TOTAL+5);ok(!s().powered,"off");
   SensorIdlePower.wake(world,C);ticks(3);ok(!s().powered&&!s().warmingUp,"E: wake without a power cable does nothing (invariant 2)");}

  // ================= F: NBT
  fresh();{powerUp();s().selected=77L;s().azMark=12f;core.setAntennaBind(p(5,80,5),true);
   CompoundTag t=core.saveWithoutMetadata();CompoundTag rs=t.getCompound("RadarSet");
   ok(rs.getBoolean("Pwr")&&rs.getBoolean("Tx")&&rs.getLong("Sel")==77L&&rs.getInt("AntX")==5&&rs.getBoolean("AntEx")&&near(rs.getFloat("AzM"),12),"F: RadarSet keys saved (TK-007 4.3): "+rs);
   ConsoleCoreBlockEntity back=new ConsoleCoreBlockEntity(C,CORE);back.load(t);
   ok(back.radarSet().powered&&back.radarSet().tx&&back.radarSet().selected==77L&&p(5,80,5).equals(back.getBoundAntennaPos())&&back.isAntennaExclusive(),"F: load restores the radar set + antenna bind");
   CompoundTag d1=new CompoundTag();CompoundTag old=new CompoundTag();old.putInt("AntX",1);old.putInt("AntY",2);old.putInt("AntZ",3);old.putBoolean("AntEx",false);d1.put("RadarSet",old);
   ConsoleCoreBlockEntity legacy=new ConsoleCoreBlockEntity(C,CORE);legacy.load(d1);
   ok(!legacy.radarSet().powered&&!legacy.radarSet().tx&&!legacy.radarSet().dlink&&p(1,2,3).equals(legacy.getBoundAntennaPos())&&legacy.radarSet().sectorHalf==RadarSetState.DEFAULT_SECTOR_HALF,"F: D1-era RadarSet{AntX..} loads switched off, bind kept");
   ConsoleCoreBlockEntity none=new ConsoleCoreBlockEntity(C,CORE);none.load(new CompoundTag());ok(!none.radarSet().powered&&none.getBoundAntennaPos()==null,"F: no RadarSet key -> off");
   ok(core.carriedData()==null||!core.carriedData().contains("RadarSet",10),"F: radar state never rides on the dropped core item");}

  // ================= G: packet 7 + CRT wires
  {RadarSetState rs=ConsoleRadarPorts.offState();rs.powered=true;rs.tx=true;rs.mti=true;rs.gain=0.25f;rs.bright=0.5f;rs.azMark=33f;rs.rngMark=0.4f;rs.iffUntil=123456789L;rs.tws=true;rs.sectorCtr=10f;rs.sectorHalf=40f;
   ConsoleRadarSyncPacket pk=ConsoleRadarSyncPacket.of(p(7,8,9),rs);net.minecraft.network.FriendlyByteBuf b=new net.minecraft.network.FriendlyByteBuf();ConsoleRadarSyncPacket.encode(pk,b);byte[] by=b.bytes();
   ok(by.length<=73,"G: packet 7 <= 73 B (FC-2 fire-control section + MARK selection): "+by.length);
   ConsoleRadarSyncPacket back=ConsoleRadarSyncPacket.decode(new net.minecraft.network.FriendlyByteBuf(by));ok(back.equals(pk),"G: packet 7 round trip");
   CompoundTag tag=back.toTag();ok(tag.getBoolean("Mti")&&near(tag.getFloat("Gain"),0.25)&&near(tag.getFloat("Bright"),0.5)&&near(tag.getFloat("AzM"),33)&&near(tag.getFloat("RngM"),0.4)&&tag.getLong("IffU")==123456789L&&tag.getBoolean("Pwr"),"G: client tag carries the CRT fallback keys (Gain/Bright/Mti/AzM/RngM/IffU)");
   for(int i=0;i<by.length;i++){boolean rej=false;try{ConsoleRadarSyncPacket.decode(new net.minecraft.network.FriendlyByteBuf(Arrays.copyOf(by,i)));}catch(RuntimeException e){rej=true;}ok(rej,"G: truncated at "+i+" rejected");}
   byte[] bad=by.clone();bad[8]=(byte)0x80;boolean rej=false;try{ConsoleRadarSyncPacket.decode(new net.minecraft.network.FriendlyByteBuf(bad));}catch(IllegalArgumentException e){rej=true;}ok(rej,"G: unknown flag bit rejected");
   net.minecraft.network.FriendlyByteBuf nb=new net.minecraft.network.FriendlyByteBuf();ConsoleRadarSyncPacket.encode(new ConsoleRadarSyncPacket(p(0,0,0),0,0,Float.NaN,0,0,0,0,0,0),nb);
   rej=false;try{ConsoleRadarSyncPacket.decode(new net.minecraft.network.FriendlyByteBuf(nb.bytes()));}catch(IllegalArgumentException e){rej=true;}ok(rej,"G: NaN rejected");}
  fresh();{var ch=ConsoleNetwork.CHANNEL;ticks(3);ch.sent.clear();ticks(20);
   ok(ch.sent.stream().noneMatch(o->o instanceof ConsoleRadarSyncPacket),"G: steady radar -> no packet 7");
   ConsolePart gk3=put(pa,ConsolePartTypes.KNOB,0,0);gk3.state.putFloat("Val",0.3f);wire(pp(pa,gk3,"val"),cp("set.gain"));ch.sent.clear();tick();
   ok(ch.sent.stream().filter(o->o instanceof ConsoleRadarSyncPacket r&&near(r.gain(),0.3)).count()==1,"G: gain change -> exactly one packet 7");
   ch.sent.clear();ticks(5);ok(ch.sent.stream().noneMatch(o->o instanceof ConsoleRadarSyncPacket),"G: and nothing after");}
  // CRT wires (client resolver core): Video byte -> handle; display params only when the CRT port has an inbound cable
  fresh();{ConsolePart c=put(pb,ConsolePartTypes.CRT_PPI,0,0,2,2);ConsolePart w=put(pa,ConsolePartTypes.WHEEL,0,0,2,2);
   ok(ConsoleCrtWires.video(c,C)==null,"G: CRT without video -> no picture");
   ok(ConsoleCrtWires.wired(core.graph(),C,PB,c,"az_mark")==null,"G: az_mark not wired -> null (fallback to core state)");
   wire(cp("out.video_a"),pp(pb,c,"video"));w.state.putFloat("Ang",250f);wire(pp(pa,w,"ang"),pp(pb,c,"az_mark"));ticks(2);
   ConsoleVideoRef ref=ConsoleCrtWires.video(c,C);ok(ref!=null&&ref.kind()==ConsoleVideoKind.A&&ref.corePos().equals(C),"G: PPI tube wired to out.video_a draws the A-scope of this core");
   Float az=ConsoleCrtWires.wired(core.graph(),C,PB,c,"az_mark");ok(az!=null&&near(az,250),"G: wired az_mark value comes from the synced CRT state: "+az);
   ok(ConsoleCrtWires.wired(core.graph(),C,PB,c,"mti")==null&&ConsoleCrtWires.wired(core.graph(),C,PB,c,"bright")==null,"G: other params unwired -> null");
   ConsolePart tm=put(pc,ConsolePartTypes.TOGGLE2,0,0);tm.state.putByte("Pos",(byte)1);wire(pp(pc,tm,"on"),pp(pb,c,"mti"));ticks(2);
   ok(Float.valueOf(1f).equals(ConsoleCrtWires.wired(core.graph(),C,PB,c,"mti")),"G: wired mti = 1");
   net.minecraft.network.FriendlyByteBuf b=new net.minecraft.network.FriendlyByteBuf();ConsolePartTypes.CRT_PPI.encodeState(b,c.state);CompoundTag cs=ConsolePartTypes.CRT_PPI.decodeState(new net.minecraft.network.FriendlyByteBuf(b.bytes()));
   ok(Math.abs(cs.getFloat("AzMark")-250f)<0.01f&&cs.getBoolean("Mti")&&cs.getByte("Video")==2,"G: CRT wired values ride on the part sync (packets 2/4)");
   ok(ConsoleCrtWires.kindOf(0)==null&&ConsoleCrtWires.kindOf(1)==ConsoleVideoKind.PPI&&ConsoleCrtWires.kindOf(3)==ConsoleVideoKind.B&&ConsoleCrtWires.kindOf(4)==ConsoleVideoKind.E&&ConsoleCrtWires.kindOf(5)==ConsoleVideoKind.FC&&ConsoleCrtWires.kindOf(6)==null,"G: kind table (A4: 4 = E, FC-2: 5 = FC)");}

  System.out.println("PASS console radar "+n+" assertions (A off / B 16 IN ports / C 14 OUT ports / D held / E idle+seat / F NBT / G packet 7 + CRT wires; live Minecraft NOT_RUN)");
 }
}
'''

MUTATIONS = {
    "core starts powered": ("console/ConsoleRadarPorts.java", "        s.powered = false;\n", ""),
    "unloaded wire treated as cut": ("console/ConsoleRadarPorts.java",
                                     "            if (!in.connected(s.id()) && graph != null && graph.inbound(s.port().end()) != null) continue;\n", ""),
    "tx_on ignores the dish": ("console/ConsoleRadarPorts.java", "return b(s.tx && s.active() && l.dish());", "return b(s.tx && s.active());"),
    "seat not counted as in use": ("radar/SensorIdlePower.java", "        return ConsoleSeats.anySeated(sl, pos);", "        return false;"),
    "set.mark not driven": ("radar/RadarSetDriver.java", "                        s.selected = h.markTarget();\n", ""),
    "empty graph not evaluated": ("console/ConsoleCoreBlockEntity.java", "    void evaluateGraph(ServerLevel sl) {\n",
                                  "    void evaluateGraph(ServerLevel sl) {\n        if (graph.isEmpty()) return;\n"),
    "tx=false keeps radiating": ("console/ConsoleRadar.java", "        sensorField.clear();\n        RadiatingEmitterIndex.remove(sl, core.getBlockPos());\n", "        sensorField.clear();\n"),
    "wake ignores the power port": ("console/ConsoleRadar.java", '&& core.inputs().bool("set.pwr")', ""),
    "CRT wired without a cable": ("client/console/ConsoleCrtWires.java",
                                  "        if (graph.inbound(ConsoleCableEnd.part(corePos, panelPos, part.cell, port)) == null) return null;\n", ""),
    "OUT ports constant again": ("console/ConsoleCoreBlockEntity.java",
                                 "return ConsoleRadarPorts.out(spec, radarSet, radarLive, level != null ? level.getGameTime() : 0L);",
                                 "return spec == null ? 0 : spec.dflt();"),
}


def tree(rev=None, mutations=None):
    t = fx.Tree()
    t.files.update(STUBS)
    mutations = mutations or {}
    for rel in REAL:
        t.real(rel, rev, mutations.get(rel))
    t.files["RadarChecks.java"] = HARNESS
    return t


def run(t):
    ok, out = fx.compile_run(t, "RadarChecks", timeout=180)
    return ok, "\n".join(x for x in out.splitlines() if "Picked up" not in x)


def main():
    if "--old" in sys.argv:
        try:
            ok, out = run(tree(rev=BASE_REV))
        except FileNotFoundError as e:
            ok, out = False, f"{e} absent"
        print(("UNEXPECTED-PASS" if ok else "EXPECTED-FAIL") + f" D3b radar ports on {BASE_REV}: " + (out.strip().splitlines() or [""])[-1][:160])
        sys.exit(2 if ok else 1)
    if "--mutate" in sys.argv:
        killed = 0
        for label, (rel, old, new) in MUTATIONS.items():
            ok, out = run(tree(mutations={rel: (old, new)}))
            killed += 0 if ok else 1
            tail = [x for x in out.strip().splitlines() if x.strip()][-1:]
            print(f"  mutation {label}: {'SURVIVED' if ok else 'KILLED'} {' '.join(tail)[:150]}")
        print(f"MUTATION-KILLED {killed}/{len(MUTATIONS)}")
        sys.exit(0 if killed == len(MUTATIONS) else 3)
    ok, out = run(tree())
    print(out[-4000:])
    sys.exit(0 if ok else 1)


if __name__ == "__main__":
    main()
