"""PL-008 FC-1 fire-control seat: REAL ConsoleFireControl + ConsoleFireControlPorts + ConsoleCorePorts + ConsoleCoreInputs
+ ConsoleRadarPorts against a fake FCR / level / seats (boundary stubs below).

  A  port table: left face = 16 ext.fc_* ports (IN 0..7, OUT 8..15); ConsoleRadarPorts never hands ext.* to the radar driver.
  B  binding: same ship, <= 48 blocks, nearest, ties by asLong; other-ship / far FCRs ignored; rebinding when it vanishes.
  C  inputs act only when WIRED (an unwired console never touches an FCR it found): power, TWS, guidance, unlock, lock
     (= the console's own set.mark selection; switches a different lock).
  D  fire: verdict order (no FCR / not armed / no seated operator / FCR off / no weapon / IFF hold); success calls the FCR's
     own fire path with console=true and the seated operator, lights ext.fc_away for 60 ticks; failures tell the operator.
  E  OUT snapshot: on / locked / track (settled) / quality / slant range / hold / ready rounds of the selected weapon.
  F  FC-2: rate steering / gate geometry (dish math angles), manual mode only when wired, dish stare every tick, LOCK in
     manual captures the gate target, TTG / HIT / MISS from the FCR's latest round, FCR picked by ext.fc_sel, packet 7 FC section.
--old: ConsoleFireControl absent on 0e86475d (must fail).  --mutate: each source mutation must make the harness fail.
"""
import sys
import console_fixtures as fx

OLD = "0e86475d"

STUBS = {
    "com.yourname.radaraddon.FcrStrikeTracker": "import java.util.*;public final class FcrStrikeTracker{public record Latest(float ttg,int result,long tick){}public static final Map<net.minecraft.core.BlockPos,Latest> L=new HashMap<>();"
        "public static Latest latest(net.minecraft.server.level.ServerLevel sl,net.minecraft.core.BlockPos p){return L.get(p);}}",
    "com.yourname.radaraddon.block.entity.RadarAntennaBlockEntity": "import java.util.*;public class RadarAntennaBlockEntity{public static final int PRI_TRACK_STARE=50;public double heading=30;public List<String> cmds=new ArrayList<>();"
        "public double headingDegWorld(){return heading;}public float headingFromWorldAzimuth(double a){return (float)a;}public void commandStare(int pri,float h,net.minecraft.core.BlockPos from){cmds.add(pri+\":\"+Math.round(h*10)/10.0);heading=h;}}",
    "com.yourname.radaraddon.radar.AntennaIndex": "import java.util.*;public final class AntennaIndex{public static final Map<net.minecraft.core.BlockPos,com.yourname.radaraddon.block.entity.RadarAntennaBlockEntity> DISH=new HashMap<>();"
        "public static com.yourname.radaraddon.block.entity.RadarAntennaBlockEntity findForConsole(net.minecraft.world.level.Level l,net.minecraft.core.BlockPos p){return DISH.get(p);}}",
    "com.yourname.radaraddon.vs2.VsShipCache": "import java.util.*;public final class VsShipCache{public record CachedShip(long id,net.minecraft.world.phys.Vec3 pos){}public static final List<CachedShip> SHIPS=new ArrayList<>();"
        "public static net.minecraft.world.phys.Vec3 getBlockWorldPos(net.minecraft.server.level.ServerLevel sl,net.minecraft.core.BlockPos p){return new net.minecraft.world.phys.Vec3(p.getX(),p.getY(),p.getZ());}public static List<CachedShip> queryAround(net.minecraft.server.level.ServerLevel sl,net.minecraft.world.phys.Vec3 o,double r,double minY){List<CachedShip> out=new ArrayList<>();for(CachedShip c:SHIPS)if(c.pos().distanceTo(o)<=r)out.add(c);return out;}}",
    "com.yourname.radaraddon.carrier.GhostAircraftRegistry": "import java.util.*;public final class GhostAircraftRegistry{public record Contact(long id,net.minecraft.world.phys.Vec3 pos){}"
        "public static List<Contact> inRange(net.minecraft.server.level.ServerLevel sl,net.minecraft.world.phys.Vec3 o,double r){return List.of();}}",
    "com.yourname.radaraddon.console.ConsoleAntPanel": "public final class ConsoleAntPanel{public static final long REFRESH_TICKS=20L;public static int refreshes;public static net.minecraft.core.BlockPos lastFcr;"
        "public static boolean CTL=true;public static boolean dishControl(net.minecraft.server.level.ServerLevel sl,ConsoleCoreBlockEntity c){return CTL;}"
        "public static void refreshAll(net.minecraft.server.level.ServerLevel sl,ConsoleCoreBlockEntity c,net.minecraft.core.BlockPos fcr){refreshes++;lastFcr=fcr;}}",
    "com.yourname.radaraddon.block.entity.AirborneFcrBlockEntity": "public class AirborneFcrBlockEntity extends net.minecraft.world.level.block.entity.BlockEntity{public AirborneFcrBlockEntity(net.minecraft.core.BlockPos p){pos=p;}}",
    "net.minecraft.resources.ResourceKey": "public final class ResourceKey<T>{}",
    "com.yourname.radaraddon.vs2.VS2ReflectionHelper": "public final class VS2ReflectionHelper{public static Object getShipManagingPos(net.minecraft.world.level.Level l,net.minecraft.core.BlockPos p){Long s=com.yourname.radaraddon.radar.ScanContext.SHIP.get(p);return s==null||s==0L?null:s;}"
        "public static long getShipId(Object o){return (Long)o;}}",
    "com.yourname.radaraddon.firecontrol.FireControlTarget": "public final class FireControlTarget{public static final double SEARCH=96.0;}",
    "com.yourname.radaraddon.client.console.ConsoleClientHooks": "public final class ConsoleClientHooks{public static void radarSync(Object p){}}",
    "net.minecraft.core.BlockPos": fx.BLOCKPOS.replace("public String toShortString()", "public double distSqr(BlockPos o){double a=x-o.x,b=y-o.y,c=z-o.z;return a*a+b*b+c*c;}\n public String toShortString()"),
    "net.minecraft.world.phys.Vec3": "public class Vec3{public static final Vec3 ZERO=new Vec3(0,0,0);public final double x,y,z;public Vec3(double a,double b,double c){x=a;y=b;z=c;}public double distanceToSqr(Vec3 o){double d=distanceTo(o);return d*d;}public double distanceTo(Vec3 o){return Math.sqrt((x-o.x)*(x-o.x)+(y-o.y)*(y-o.y)+(z-o.z)*(z-o.z));}}",
    "net.minecraft.network.chat.Component": "public class Component{public final String key;Component(String k){key=k;}public static Component translatable(String k){return new Component(k);}}",
    "net.minecraft.world.entity.player.Player": "public class Player{}",
    "com.yourname.radaraddon.vs2.ShipBlockAccess": "public final class ShipBlockAccess{public static boolean isPlayerNear(net.minecraft.world.entity.player.Player p,net.minecraft.world.level.Level l,net.minecraft.core.BlockPos pos,double r){"
        "return p instanceof net.minecraft.server.level.ServerPlayer sp&&sp.near&&r>=8;}}",
    "net.minecraft.server.level.ServerPlayer": "public class ServerPlayer extends net.minecraft.world.entity.player.Player{public boolean near;public net.minecraft.core.BlockPos seatedAt;public java.util.List<String> msgs=new java.util.ArrayList<>();public void displayClientMessage(net.minecraft.network.chat.Component c,boolean bar){msgs.add(c.key);}}",
    "net.minecraft.world.level.block.entity.BlockEntity": "public class BlockEntity{protected net.minecraft.core.BlockPos pos;public boolean removed;public net.minecraft.core.BlockPos getBlockPos(){return pos;}public boolean isRemoved(){return removed;}}",
    "net.minecraft.world.level.chunk.LevelChunk": "import java.util.*;public class LevelChunk{public final Map<net.minecraft.core.BlockPos,net.minecraft.world.level.block.entity.BlockEntity> bes=new LinkedHashMap<>();public Map<net.minecraft.core.BlockPos,net.minecraft.world.level.block.entity.BlockEntity> getBlockEntities(){return bes;}}",
    "net.minecraft.server.level.ServerChunkCache": "import java.util.*;public class ServerChunkCache{public final Map<Long,net.minecraft.world.level.chunk.LevelChunk> chunks=new HashMap<>();public net.minecraft.world.level.chunk.LevelChunk getChunkNow(int x,int z){return chunks.get(((long)x<<32)^(z&0xFFFFFFFFL));}}",
    "net.minecraft.server.level.ServerLevel": "import java.util.*;public class ServerLevel extends net.minecraft.world.level.Level{public long time;public final List<ServerPlayer> players=new ArrayList<>();public final ServerChunkCache cache=new ServerChunkCache();"
        "public static final net.minecraft.resources.ResourceKey<net.minecraft.world.level.Level> DIM=new net.minecraft.resources.ResourceKey<>();public net.minecraft.resources.ResourceKey<net.minecraft.world.level.Level> dimension(){return DIM;}public int getMinBuildHeight(){return -64;}public long getGameTime(){return time;}public List<ServerPlayer> players(){return players;}public ServerChunkCache getChunkSource(){return cache;}"
        "public void put(net.minecraft.world.level.block.entity.BlockEntity be){net.minecraft.core.BlockPos p=be.getBlockPos();long k=((long)(p.getX()>>4)<<32)^((p.getZ()>>4)&0xFFFFFFFFL);cache.chunks.computeIfAbsent(k,q->new net.minecraft.world.level.chunk.LevelChunk()).bes.put(p,be);}}",
    "com.yourname.radaraddon.world.ExistingBlockEntities": "public final class ExistingBlockEntities{public static net.minecraft.world.level.block.entity.BlockEntity get(net.minecraft.world.level.Level l,net.minecraft.core.BlockPos p){"
        "if(!(l instanceof net.minecraft.server.level.ServerLevel sl))return null;var c=sl.cache.getChunkNow(p.getX()>>4,p.getZ()>>4);return c==null?null:c.bes.get(p);}}",
    "com.yourname.radaraddon.radar.ScanContext": "import java.util.*;public final class ScanContext{public static final Map<net.minecraft.core.BlockPos,Long> SHIP=new HashMap<>();public static long ownShipId(net.minecraft.world.level.Level l,net.minecraft.core.BlockPos p){return SHIP.getOrDefault(p,0L);}}",
    "com.yourname.radaraddon.IffRegistry": "import java.util.*;public final class IffRegistry{public static final Set<Long> FRIENDS=new HashSet<>();public static boolean isFriend(net.minecraft.server.level.ServerLevel l,long a,long b){return FRIENDS.contains(b);}}",
    "com.yourname.radaraddon.console.ConsoleSeats": "public final class ConsoleSeats{public static boolean isSeatedAt(net.minecraft.server.level.ServerPlayer p,net.minecraft.core.BlockPos c){return p!=null&&c!=null&&c.equals(p.seatedAt);}}",
    "com.yourname.radaraddon.console.ConsoleCoreBlockEntity": "public class ConsoleCoreBlockEntity{public final net.minecraft.core.BlockPos pos;public final com.yourname.radaraddon.radar.RadarSetState set=new com.yourname.radaraddon.radar.RadarSetState();public ConsoleFcLive live=ConsoleFcLive.NONE;"
        "public ConsoleFireControl fc;public ConsoleFcLive fcLive(){return live;}public ConsoleFireControl fireControl(){return fc;}"
        "public ConsoleCoreBlockEntity(net.minecraft.core.BlockPos p){pos=p;}public net.minecraft.core.BlockPos getBlockPos(){return pos;}public com.yourname.radaraddon.radar.RadarSetState radarSet(){return set;}void setFcLive(ConsoleFcLive l){live=l;}}",
    "com.yourname.radaraddon.network.FcrWeaponListEntry": "public record FcrWeaponListEntry(net.minecraft.core.BlockPos rackPos,boolean ready,byte readyCount,int rail,byte kind){public FcrWeaponListEntry(net.minecraft.core.BlockPos p,boolean r,byte c){this(p,r,c,0,(byte)0);}public boolean fireReady(){return ready;}}",
    "com.yourname.radaraddon.network.FcrWeaponActionPacket": "import java.util.*;public class FcrWeaponActionPacket{public static List<FcrWeaponListEntry> LIST=new ArrayList<>();public static List<String> FIRED=new ArrayList<>();public static boolean OK=true;"
        "public static List<FcrWeaponListEntry> buildList(net.minecraft.server.level.ServerLevel sl,net.minecraft.core.BlockPos p){return new ArrayList<>(LIST);}"
        "public static boolean fire(net.minecraft.server.level.ServerLevel sl,net.minecraft.server.level.ServerPlayer pl,com.yourname.radaraddon.block.entity.TrackingRadarBlockEntity f,net.minecraft.core.BlockPos fp,net.minecraft.core.BlockPos rp,boolean console,int rail,byte kind){FIRED.add(rp+\"|\"+console+\"|\"+(pl!=null)+(rail==0?\"\":\"|\"+rail+\"|\"+kind));return OK;}}",
    # FC-5: the core's own tracking radar; the real class only adapts TrackingRadarBlockEntity (javac-checked), its lock needs the core's dish like the real lock
    "com.yourname.radaraddon.console.ConsoleFcrRadar": "public final class ConsoleFcrRadar extends com.yourname.radaraddon.block.entity.TrackingRadarBlockEntity{public static int made;public int ticks;"
        "ConsoleFcrRadar(net.minecraft.server.level.ServerLevel sl,net.minecraft.core.BlockPos p){super(p);powered=true;made++;}void tickOnce(net.minecraft.server.level.ServerLevel sl){ticks++;}"
        "void dispose(){if(removed)return;if(isLocked())unlock();removed=true;}public void lock(long id,Object a){if(com.yourname.radaraddon.radar.AntennaIndex.DISH.containsKey(pos))super.lock(id,a);}"
        "public boolean dishCtl=true;void setDishControl(boolean on){dishCtl=on;}}",
    "com.yourname.radaraddon.block.entity.TrackingRadarBlockEntity": "import java.util.*;public class TrackingRadarBlockEntity extends net.minecraft.world.level.block.entity.BlockEntity{public enum TrackMode{STT,TWS}"
        "public boolean powered,warming,cooling,settled;public long locked;public float quality;public TrackMode mode=TrackMode.STT;public com.yourname.radaraddon.GuidanceMode guid=com.yourname.radaraddon.GuidanceMode.PROPORTIONAL;public List<String> log=new ArrayList<>();public net.minecraft.world.phys.Vec3 target;"
        "public TrackingRadarBlockEntity(net.minecraft.core.BlockPos p){pos=p;}public void setPowered(boolean b){powered=b;log.add(\"pwr\"+b);}public void setTrackMode(TrackMode m){mode=m;log.add(\"mode\"+m);}"
        "public void setGuidanceMode(com.yourname.radaraddon.GuidanceMode g){guid=g;log.add(\"guid\"+g);}public void unlock(){locked=0;log.add(\"unlock\");}public void addToQueue(long id){log.add(\"q\"+id);}"
        "public void lock(long id,Object actor){if(powered){locked=id;log.add(\"lock\"+id);}}public boolean isPowered(){return powered;}public boolean isWarmingUp(){return warming;}public boolean isCoolingDown(){return cooling;}"
        "public boolean isLocked(){return locked!=0;}public long getLockedShipId(){return locked;}public boolean isLockSettled(){return locked!=0&&settled;}public float getTrackQuality(){return quality;}"
        "public int iff;public int getIffCode(){return iff;}public void setIffCode(int c,long ship){iff=c;log.add(\"iff\"+c);}public long manualAt=Long.MIN_VALUE;public void markManual(long t){manualAt=t;}public double getLockRange(){return 2000;}"
        "public net.minecraft.world.phys.Vec3 lockedTargetPos(net.minecraft.server.level.ServerLevel sl){return locked==0?null:target;}public net.minecraft.world.phys.Vec3 getWorldPos(){return new net.minecraft.world.phys.Vec3(pos.getX(),pos.getY(),pos.getZ());}}",
}

HARNESS = r'''
package com.yourname.radaraddon.console;
import com.yourname.radaraddon.block.entity.TrackingRadarBlockEntity;import com.yourname.radaraddon.network.*;import com.yourname.radaraddon.radar.ScanContext;import com.yourname.radaraddon.IffRegistry;
import net.minecraft.core.BlockPos;import net.minecraft.server.level.*;import java.util.*;
public class FcChecks {
 static int n;static void req(boolean c,String m){if(!c)throw new AssertionError(m);n++;}
 /** an FC seat driving the nearest external Tracking Radar block (sel 1; FC-5: sel 0 = the core's own radar) */
 static ConsoleCoreInputs in(){ConsoleCoreInputs i=new ConsoleCoreInputs();set(i,"ext.fc_sel",1);i.changed[ConsoleCorePorts.byId("ext.fc_sel").code()]=false;return i;}
 static ConsoleCoreInputs bare(){return new ConsoleCoreInputs();}
 /** wire (fed) a port with a value; changed = true */
 static void set(ConsoleCoreInputs i,String id,double v){ConsoleCorePorts.Spec s=ConsoleCorePorts.byId(id);i.values[s.code()]=v;i.fed[s.code()]=true;i.changed[s.code()]=true;}
 static void quiet(ConsoleCoreInputs i){Arrays.fill(i.changed,false);for(ConsoleCorePorts.Spec s:ConsoleCorePorts.all())if(s.type()==ConsoleSignal.E)i.values[s.code()]=0;}
 static TrackingRadarBlockEntity fcr(ServerLevel sl,BlockPos p,long ship){TrackingRadarBlockEntity t=new TrackingRadarBlockEntity(p);sl.put(t);ScanContext.SHIP.put(p,ship);return t;}
 public static void main(String[] a){
  // ---------------- A: port table
  int ins=0,outs=0;for(int c=0;c<16;c++){ConsoleCorePorts.Spec s=ConsoleCorePorts.at(ConsoleCorePorts.FACE_EXT,c);req(s!=null&&s.id().startsWith("ext.fc_"),"ext cell "+c);if(s.output())outs++;else ins++;req(s.output()==(c>=8),"IN 0..7 / OUT 8..15");}
  req(ins==8&&outs==8,"8 in / 8 out");
  ConsoleCoreInputs ri=in();set(ri,"ext.fc_pwr",1);set(ri,"set.pwr",1);Map<String,Object> drv=ConsoleRadarPorts.changedInputs(ri,null);
  req(drv.containsKey("set.pwr")&&drv.keySet().stream().noneMatch(k->k.startsWith("ext.")),"radar driver never sees ext.*: "+drv.keySet());
  // ---------------- B0: sel 1 with nothing but an airborne FCR nearby -> no binding, operator told which block is missing
  {ServerLevel s0=new ServerLevel();BlockPos c0=new BlockPos(0,64,0);ConsoleCoreBlockEntity cb0=new ConsoleCoreBlockEntity(c0);ConsoleFireControl f0=new ConsoleFireControl(cb0);
   s0.put(new com.yourname.radaraddon.block.entity.AirborneFcrBlockEntity(new BlockPos(3,64,0)));ServerPlayer o0=new ServerPlayer();o0.seatedAt=c0;s0.players.add(o0);
   ConsoleCoreInputs i0=in();set(i0,"ext.fc_pwr",1);s0.time=100;f0.tick(s0,i0);
   req(f0.fcrPos()==null&&o0.msgs.contains("console.fc.no_fcr_airborne"),"airborne FCR is not a seat FCR; operator told: "+o0.msgs);
   quiet(i0);s0.time=101;f0.tick(s0,i0);req(o0.msgs.size()==1,"no repeat without a new input");}
  // ---------------- B5 (FC-5): the core itself is the fire-control radar -> console + antenna is enough
  {ServerLevel s5=new ServerLevel();BlockPos c5=new BlockPos(100,64,100);ScanContext.SHIP.put(c5,3L);ConsoleCoreBlockEntity cb5=new ConsoleCoreBlockEntity(c5);ConsoleFireControl f5=new ConsoleFireControl(cb5);cb5.fc=f5;
   ServerPlayer o5=new ServerPlayer();o5.seatedAt=c5;s5.players.add(o5);
   s5.time=10;f5.tick(s5,bare());req(f5.fcrPos()==null&&f5.hosted()==null&&ConsoleFcrRadar.made==0,"no fire-control port wired: not an FC seat, no radar");
   ConsoleCoreInputs i5=bare();set(i5,"ext.fc_pwr",1);s5.time=11;f5.tick(s5,i5);
   TrackingRadarBlockEntity own=f5.hosted();
   req(c5.equals(f5.fcrPos())&&own instanceof ConsoleFcrRadar&&own.getBlockPos().equals(c5)&&cb5.live.bound(),"FC seat with no Tracking Radar block: sel 0 = the core's own radar at the core: "+f5.fcrPos());
   req(((ConsoleFcrRadar)own).ticks==1,"own radar ticked with the core");
   quiet(i5);s5.time=12;f5.tick(s5,i5);req(f5.hosted()==own&&((ConsoleFcrRadar)own).ticks==2&&ConsoleFcrRadar.made==1,"kept, not rebuilt, ticked every tick");
   cb5.set.selected=0;set(i5,"ext.fc_lock",1);s5.time=13;f5.tick(s5,i5);req(!own.isLocked()&&o5.msgs.contains("console.fc.lock_nomark"),"LOCK with nothing marked: told to MARK: "+o5.msgs);
   quiet(i5);cb5.set.selected=4242;set(i5,"ext.fc_lock",1);s5.time=14;f5.tick(s5,i5);req(!own.isLocked()&&o5.msgs.contains("console.fc.no_antenna"),"no dish on the core: lock refused, told why: "+o5.msgs);
   com.yourname.radaraddon.block.entity.RadarAntennaBlockEntity d5=new com.yourname.radaraddon.block.entity.RadarAntennaBlockEntity();com.yourname.radaraddon.radar.AntennaIndex.DISH.put(c5,d5);
   own.powered=false;quiet(i5);set(i5,"ext.fc_lock",1);s5.time=15;f5.tick(s5,i5);req(!own.isLocked()&&o5.msgs.contains("console.fc.lock_off"),"radar off: told: "+o5.msgs);
   own.powered=true;quiet(i5);set(i5,"ext.fc_lock",1);s5.time=16;f5.tick(s5,i5);req(own.getLockedShipId()==4242&&cb5.live.locked(),"with the core's dish: LOCK on the MARK works");
   ConsoleRadarSyncPacket p5=ConsoleRadarSyncPacket.of(cb5);req((p5.fcFlags()&ConsoleRadarSyncPacket.FC_OWN_LOCK)!=0&&p5.fcr()==c5.asLong(),"packet 7 tells the client the core's own radar is locked (client dish stares)");
   {net.minecraft.network.FriendlyByteBuf b5=new net.minecraft.network.FriendlyByteBuf();ConsoleRadarSyncPacket.encode(p5,b5);req(ConsoleRadarSyncPacket.decode(new net.minecraft.network.FriendlyByteBuf(b5.bytes())).equals(p5),"own-lock flag round trip");}
   FcrWeaponActionPacket.LIST=new ArrayList<>(List.of(new FcrWeaponListEntry(new BlockPos(101,64,101),true,(byte)2)));FcrWeaponActionPacket.FIRED.clear();
   quiet(i5);set(i5,"ext.fc_arm",1);set(i5,"ext.fc_fire",1);s5.time=17;f5.tick(s5,i5);req(FcrWeaponActionPacket.FIRED.equals(List.of(new BlockPos(101,64,101)+"|true|true")),"fires through the core's own radar: "+FcrWeaponActionPacket.FIRED);
   FcrWeaponActionPacket.FIRED.clear();FcrWeaponActionPacket.LIST=new ArrayList<>();
   own.powered=false;f5.wake(bare());req(own.powered,"wake: switch not wired -> back on");
   own.powered=false;ConsoleCoreInputs off=bare();set(off,"ext.fc_pwr",0);f5.wake(off);req(!own.powered,"wake respects a wired OFF switch");
   own.powered=true;s5.time=18;f5.tick(s5,bare());req(f5.hosted()==null&&own.removed&&!own.isLocked()&&f5.fcrPos()==null,"all fire-control cables removed: own radar unlocked and disposed");
   ConsoleCoreInputs pz=bare();set(pz,"ext.fc_pwr",0);quiet(pz);s5.time=19;f5.tick(s5,pz);req(f5.hosted()!=null&&f5.hosted()!=own&&!f5.hosted().powered,"rebuilt with a wired OFF power switch: starts off");
   // FC-6 ANT CTL: down = the own radar keeps its lock but does not steer the dish; no manual tracking; client dish not told to stare
   {ConsoleCoreInputs c6=bare();set(c6,"ext.fc_pwr",1);quiet(c6);ConsoleFcrRadar r6=(ConsoleFcrRadar)f5.hosted();r6.powered=true;com.yourname.radaraddon.radar.AntennaIndex.DISH.put(c5,new com.yourname.radaraddon.block.entity.RadarAntennaBlockEntity());
    r6.locked=4242;cb5.fc=f5;ConsoleAntPanel.CTL=false;s5.time=30;f5.tick(s5,c6);
    req(!r6.dishCtl&&!f5.ownDishControl()&&r6.isLocked(),"ANT CTL down: own radar told to leave the dish, lock kept");
    req((ConsoleRadarSyncPacket.of(cb5).fcFlags()&ConsoleRadarSyncPacket.FC_OWN_LOCK)==0,"ANT CTL down: client dish not told to stare");
    r6.locked=0;com.yourname.radaraddon.block.entity.RadarAntennaBlockEntity d6=com.yourname.radaraddon.radar.AntennaIndex.DISH.get(c5);d6.cmds.clear();
    set(c6,"ext.fc_man",1);s5.time=31;f5.tick(s5,c6);req(!cb5.live.manual()&&d6.cmds.isEmpty(),"ANT CTL down: manual tracking cannot grab the dish");
    ConsoleAntPanel.CTL=true;quiet(c6);s5.time=32;f5.tick(s5,c6);req(r6.dishCtl&&f5.ownDishControl()&&cb5.live.manual()&&!d6.cmds.isEmpty(),"ANT CTL up: dish control and manual tracking back");
    req((ConsoleRadarSyncPacket.of(cb5).fcFlags()&ConsoleRadarSyncPacket.FC_OWN_LOCK)!=0,"manual tracking on the own radar also tells clients the dish is held (searches yield locally)");
    com.yourname.radaraddon.radar.AntennaIndex.DISH.remove(c5);}
   f5.dispose();req(f5.hosted()==null&&f5.fcrPos()==null,"core removed / unloaded: own radar disposed");
   com.yourname.radaraddon.radar.AntennaIndex.DISH.remove(c5);}
  // ---------------- B: binding
  ServerLevel sl=new ServerLevel();BlockPos core=new BlockPos(0,64,0);ScanContext.SHIP.put(core,7L);
  ConsoleCoreBlockEntity cb=new ConsoleCoreBlockEntity(core);ConsoleFireControl fc=new ConsoleFireControl(cb);
  fcr(sl,new BlockPos(5,64,0),9L);           // other ship, closest
  TrackingRadarBlockEntity far=fcr(sl,new BlockPos(60,64,0),7L); // same ship, beyond 48
  TrackingRadarBlockEntity b1=fcr(sl,new BlockPos(0,64,12),7L);
  TrackingRadarBlockEntity b2=fcr(sl,new BlockPos(12,64,0),7L);   // same distance as b1: asLong tie-break
  sl.time=100;fc.tick(sl,in());
  BlockPos expect=b1.getBlockPos().asLong()<b2.getBlockPos().asLong()?b1.getBlockPos():b2.getBlockPos();
  req(expect.equals(fc.fcrPos()),"nearest same-ship FCR, tie by asLong: "+fc.fcrPos());
  req(cb.live.bound()&&!cb.live.on(),"bound snapshot, FCR off");
  TrackingRadarBlockEntity bound=expect.equals(b1.getBlockPos())?b1:b2,other=bound==b1?b2:b1;
  bound.removed=true;sl.time=101;fc.tick(sl,in());req(fc.fcrPos()==null||fc.fcrPos().equals(other.getBlockPos()),"vanished FCR dropped");
  sl.time=101+ConsoleFireControl.REBIND_TICKS;fc.tick(sl,in());req(other.getBlockPos().equals(fc.fcrPos()),"rebinds to the next one");
  TrackingRadarBlockEntity f=other;
  // ---------------- C: inputs act only when wired
  ConsoleCoreInputs un=in();Arrays.fill(un.changed,true);sl.time++;fc.tick(sl,un);req(f.log.isEmpty(),"unwired console never touches the FCR: "+f.log);
  ConsoleCoreInputs w=in();set(w,"ext.fc_pwr",1);set(w,"ext.fc_tws",1);set(w,"ext.fc_guid",2);sl.time++;fc.tick(sl,w);
  req(f.powered&&f.mode==TrackingRadarBlockEntity.TrackMode.TWS&&f.guid==com.yourname.radaraddon.GuidanceMode.PURSUIT,"power / TWS / guidance applied: "+f.log);
  quiet(w);f.log.clear();sl.time++;fc.tick(sl,w);req(f.log.isEmpty(),"levels act on change only");
  cb.set.selected=0;set(w,"ext.fc_lock",1);sl.time++;fc.tick(sl,w);req(!f.isLocked(),"lock with nothing marked does nothing");
  quiet(w);cb.set.selected=4242;set(w,"ext.fc_lock",1);sl.time++;fc.tick(sl,w);req(f.getLockedShipId()==4242&&f.log.contains("q4242"),"lock = console's marked target");
  quiet(w);cb.set.selected=5151;set(w,"ext.fc_lock",1);sl.time++;fc.tick(sl,w);req(f.getLockedShipId()==5151&&f.log.contains("unlock"),"lock switches to a new mark");
  quiet(w);set(w,"ext.fc_unlock",1);sl.time++;fc.tick(sl,w);req(!f.isLocked(),"unlock");
  // ---------------- D: fire gate
  ServerPlayer op=new ServerPlayer();sl.players.add(op);
  FcrWeaponActionPacket.LIST=new ArrayList<>(List.of(new FcrWeaponListEntry(new BlockPos(3,64,3),true,(byte)4,3,(byte)16),new FcrWeaponListEntry(new BlockPos(4,64,3),false,(byte)0)));
  quiet(w);set(w,"ext.fc_fire",1);sl.time++;fc.tick(sl,w);req(FcrWeaponActionPacket.FIRED.isEmpty(),"not armed: no fire");
  quiet(w);set(w,"ext.fc_arm",1);set(w,"ext.fc_fire",1);sl.time++;fc.tick(sl,w);req(FcrWeaponActionPacket.FIRED.isEmpty()&&op.msgs.isEmpty(),"armed but nobody seated: no fire (nobody near: nobody told)");
  op.near=true;f.powered=false;quiet(w);set(w,"ext.fc_fire",1);sl.time++;fc.tick(sl,w);
  req(FcrWeaponActionPacket.FIRED.isEmpty()&&op.msgs.equals(List.of("console.fc.fcr_off")),"standing at the console (not seated) is the operator: gets past the seat gate, told the next reason: "+op.msgs);
  f.powered=true;op.near=false;op.msgs.clear();
  op.seatedAt=core;f.powered=false;quiet(w);set(w,"ext.fc_fire",1);sl.time++;fc.tick(sl,w);req(FcrWeaponActionPacket.FIRED.isEmpty()&&op.msgs.contains("console.fc.fcr_off"),"FCR off refused + told: "+op.msgs);
  f.powered=true;f.locked=777;IffRegistry.FRIENDS.add(777L);ScanContext.SHIP.put(f.getBlockPos(),7L);quiet(w);set(w,"ext.fc_fire",1);sl.time++;fc.tick(sl,w);
  req(FcrWeaponActionPacket.FIRED.isEmpty()&&op.msgs.contains("console.fc.hold_fire"),"IFF friend -> hold fire");
  IffRegistry.FRIENDS.clear();quiet(w);set(w,"ext.fc_wpn",9);set(w,"ext.fc_fire",1);sl.time++;fc.tick(sl,w);req(FcrWeaponActionPacket.FIRED.isEmpty()&&op.msgs.contains("console.fc.no_weapon"),"weapon index past the list");
  quiet(w);set(w,"ext.fc_wpn",0);set(w,"ext.fc_fire",1);sl.time=5000;fc.tick(sl,w);
  req(FcrWeaponActionPacket.FIRED.size()==1&&FcrWeaponActionPacket.FIRED.get(0).equals(new BlockPos(3,64,3)+"|true|true|3|16"),"fires the selected rack via the FCR path, console=true, with the operator: "+FcrWeaponActionPacket.FIRED);
  ConsoleCorePorts.Spec away=ConsoleCorePorts.byId("ext.fc_away");
  req(ConsoleFireControlPorts.out(away,cb.live,5001)==1&&ConsoleFireControlPorts.out(away,cb.live,5000+ConsoleFireControlPorts.AWAY_TICKS)==0,"MSL AWAY for 60 ticks");
  FcrWeaponActionPacket.OK=false;quiet(w);set(w,"ext.fc_fire",1);sl.time=6000;fc.tick(sl,w);req(cb.live.firedTick()==5000,"failed fire keeps the last away time");
  req(ConsoleFireControlPorts.fireVerdict(false,false,false,false,false,true)==ConsoleFireControlPorts.NO_FCR&&ConsoleFireControlPorts.fireVerdict(true,false,false,false,false,true)==ConsoleFireControlPorts.NOT_ARMED
   &&ConsoleFireControlPorts.fireVerdict(true,true,false,false,false,true)==ConsoleFireControlPorts.NO_OPERATOR&&ConsoleFireControlPorts.fireVerdict(true,true,true,false,false,true)==ConsoleFireControlPorts.FCR_OFF
   &&ConsoleFireControlPorts.fireVerdict(true,true,true,true,false,true)==ConsoleFireControlPorts.NO_WEAPON&&ConsoleFireControlPorts.fireVerdict(true,true,true,true,true,true)==ConsoleFireControlPorts.HOLD_FIRE
   &&ConsoleFireControlPorts.fireVerdict(true,true,true,true,true,false)==ConsoleFireControlPorts.OK,"verdict order");
  // ---------------- E: OUT snapshot
  f.locked=31;f.settled=true;f.quality=0.75f;f.target=new net.minecraft.world.phys.Vec3(f.getBlockPos().getX()+300,f.getBlockPos().getY()+400,f.getBlockPos().getZ());
  quiet(w);sl.time=7000;fc.tick(sl,w);
  java.util.function.Function<String,Double> o=id->ConsoleFireControlPorts.out(ConsoleCorePorts.byId(id),cb.live,7000);
  req(o.apply("ext.fc_on")==1&&o.apply("ext.fc_locked")==1&&o.apply("ext.fc_track")==1&&Math.abs(o.apply("ext.fc_quality")-0.75)<1e-6,"on / locked / track / quality");
  req(Math.abs(o.apply("ext.fc_range")-500)<1e-3,"slant range 500 m: "+o.apply("ext.fc_range"));
  req(o.apply("ext.fc_ready")==4&&o.apply("ext.fc_hold")==0,"ready rounds of weapon 0");
  quiet(w);set(w,"ext.fc_wpn",1);sl.time=7001;fc.tick(sl,w);req(ConsoleFireControlPorts.out(ConsoleCorePorts.byId("ext.fc_ready"),cb.live,7001)==0,"not-ready weapon -> 0");
  f.warming=true;sl.time=7002;fc.tick(sl,w);req(ConsoleFireControlPorts.out(ConsoleCorePorts.byId("ext.fc_on"),cb.live,7002)==0,"warming is not on");
  req(ConsoleFireControlPorts.out(ConsoleCorePorts.byId("ext.fc_on"),ConsoleFcLive.NONE,0)==0&&ConsoleFireControlPorts.out(ConsoleCorePorts.byId("ext.fc_pwr"),cb.live,0)==0,"unbound / IN ports -> 0");
  req(ConsoleFireControlPorts.guidanceIndex(1.6)==2&&ConsoleFireControlPorts.guidanceIndex(-3)==0&&ConsoleFireControlPorts.guidanceIndex(Double.NaN)==0&&ConsoleFireControlPorts.weaponIndex(99)==15,"index clamps");
  // ================= FC-2
  // pure geometry
  float[] st=ConsoleFireControlPorts.steer(359f,84.5f,1,1);req(Math.abs(st[0]-1f)<1e-4&&st[1]==ConsoleFireControlPorts.MAX_EL,"steer wraps azimuth, clamps elevation");
  st=ConsoleFireControlPorts.steer(10f,0f,Double.NaN,-5);req(st[0]==10f&&st[1]==-1f,"NaN rate ignored, rate clamped to -1");
  double[] am=ConsoleFireControlPorts.aimOf(1,0,0),as=ConsoleFireControlPorts.aimOf(0,0,1),au=ConsoleFireControlPorts.aimOf(1,1,0);
  req(Math.abs(am[0])<1e-9&&Math.abs(as[0]-90)<1e-9&&Math.abs(au[1]-45)<1e-9,"aimOf: 0 = east, 90 = south (dish / az_mark), elevation");
  float gh=ConsoleFireControlPorts.gateHalfM(2000);req(Math.abs(gh-120)<1e-3&&ConsoleFireControlPorts.gateHalfM(100)==40f,"gate half 6% of lock range, >= 40 m");
  req(ConsoleFireControlPorts.inGate(358,5,1000,2,5,1000,gh)&&!ConsoleFireControlPorts.inGate(10,5,1000,2,5,1000,gh)&&!ConsoleFireControlPorts.inGate(2,12,1000,2,5,1000,gh)&&!ConsoleFireControlPorts.inGate(2,5,1300,2,5,1000,gh),"gate: +-4 deg az/el across north, range +-gate half");
  req(ConsoleFireControlPorts.pickInGate(List.of(new double[]{3,5,1000},new double[]{0.5,5,1010},new double[]{40,5,1000}),0,5,1000,gh)==1,"pick nearest in gate");
  req(ConsoleFireControlPorts.chooseNth(List.of(new double[]{100,1,5},new double[]{9,1,7},new double[]{50,0,1}),1)==0&&ConsoleFireControlPorts.chooseNth(List.of(new double[]{9,1,7}),1)==-1,"n-th nearest same-ship FCR");
  req(Math.abs(ConsoleFireControlPorts.ttgNow(10f,100,120)-9f)<1e-6&&ConsoleFireControlPorts.ttgNow(10f,100,200)==0f,"ttg counts down, stale after 2 s");
  // manual tracking on the live FC (f is bound, powered, unlocked)
  com.yourname.radaraddon.block.entity.RadarAntennaBlockEntity dish=new com.yourname.radaraddon.block.entity.RadarAntennaBlockEntity();com.yourname.radaraddon.radar.AntennaIndex.DISH.put(f.getBlockPos(),dish);
  f.locked=0;f.warming=false;f.powered=true;ConsoleCoreInputs mi=in();sl.time=8000;fc.tick(sl,mi);req(dish.cmds.isEmpty()&&!cb.live.manual(),"manual switch unwired: dish untouched");
  {ConsoleCoreInputs ui=in();ui.values[ConsoleCorePorts.byId("ext.fc_man").code()]=1;ui.changed[ConsoleCorePorts.byId("ext.fc_man").code()]=true;sl.time=8000;fc.tick(sl,ui);
   req(dish.cmds.isEmpty()&&!cb.live.manual(),"manual value 1 without a cable: still untouched");}
  set(mi,"ext.fc_man",1);set(mi,"ext.fc_az_rate",1);set(mi,"ext.fc_el_rate",0.5);sl.time=8001;fc.tick(sl,mi);
  req(cb.live.manual()&&Math.abs(cb.live.az()-32f)<1e-3&&Math.abs(cb.live.el()-5.5f)<1e-3,"manual: starts at the dish heading, rates integrate: "+cb.live.az()+"/"+cb.live.el());
  req(dish.cmds.size()==1&&dish.cmds.get(0).equals("50:32.0")&&f.manualAt==8001,"dish stared at track priority each tick, FCR marked manual: "+dish.cmds);
  for(int k=0;k<4;k++){sl.time++;fc.tick(sl,mi);}req(dish.cmds.size()==5,"stare refreshed every tick");
  req(Math.abs(ConsoleFireControlPorts.out(ConsoleCorePorts.byId("ext.fc_az"),cb.live,sl.time)-cb.live.az())<1e-6,"fc_az out = manual azimuth");
  // a target in the gate
  set(mi,"ext.fc_az_rate",0);set(mi,"ext.fc_el_rate",0);set(mi,"ext.fc_gate",0.5);
  float az0=cb.live.az(),el0=cb.live.el();double rng=1000,ra=Math.toRadians(az0),re=Math.toRadians(el0);
  net.minecraft.world.phys.Vec3 ow=f.getWorldPos();
  com.yourname.radaraddon.vs2.VsShipCache.SHIPS.add(new com.yourname.radaraddon.vs2.VsShipCache.CachedShip(9090,new net.minecraft.world.phys.Vec3(ow.x+Math.cos(ra)*Math.cos(re)*rng,ow.y+Math.sin(re)*rng,ow.z+Math.sin(ra)*Math.cos(re)*rng)));
  com.yourname.radaraddon.vs2.VsShipCache.SHIPS.add(new com.yourname.radaraddon.vs2.VsShipCache.CachedShip(8080,new net.minecraft.world.phys.Vec3(ow.x-500,ow.y,ow.z)));
  sl.time++;fc.tick(sl,mi);req(cb.live.inGate()&&ConsoleFireControlPorts.out(ConsoleCorePorts.byId("ext.fc_in_gate"),cb.live,sl.time)==1&&Math.abs(cb.live.gateM()-1000)<1e-3,"target in gate lights IN GATE");
  cb.set.selected=8080;quiet(mi);set(mi,"ext.fc_lock",1);sl.time++;fc.tick(sl,mi);
  req(f.getLockedShipId()==9090&&!cb.live.manual(),"LOCK in manual captures the gate target (not the mark) and leaves manual: "+f.getLockedShipId());
  f.locked=0;set(mi,"ext.fc_gate",0.1);sl.time++;fc.tick(sl,mi);req(cb.live.manual()&&!cb.live.inGate(),"gate moved off the target: not in gate");
  // strike readouts
  com.yourname.radaraddon.FcrStrikeTracker.L.put(f.getBlockPos(),new com.yourname.radaraddon.FcrStrikeTracker.Latest(12f,-1,sl.time));sl.time+=20;fc.tick(sl,mi);
  req(Math.abs(ConsoleFireControlPorts.out(ConsoleCorePorts.byId("ext.fc_ttg"),cb.live,sl.time)-11)<1e-3,"TTG from the FCR's latest round");
  com.yourname.radaraddon.FcrStrikeTracker.L.put(f.getBlockPos(),new com.yourname.radaraddon.FcrStrikeTracker.Latest(0f,1,sl.time));sl.time++;fc.tick(sl,mi);
  req(ConsoleFireControlPorts.out(ConsoleCorePorts.byId("ext.fc_hit"),cb.live,sl.time)==1&&ConsoleFireControlPorts.out(ConsoleCorePorts.byId("ext.fc_miss"),cb.live,sl.time)==0
   &&ConsoleFireControlPorts.out(ConsoleCorePorts.byId("ext.fc_hit"),cb.live,sl.time+ConsoleFireControlPorts.AWAY_TICKS)==0,"HIT for 3 s");
  // FCR selection by wire
  BlockPos cpos=core;TrackingRadarBlockEntity near=fcr(sl,new BlockPos(0,64,3),7L);ConsoleCoreInputs si=in();set(si,"ext.fc_sel",2);sl.time+=100;fc.tick(sl,si);
  req(fc.fcrPos()!=null&&!near.getBlockPos().equals(fc.fcrPos())&&!core.equals(fc.fcrPos()),"sel 2 = second nearest block: "+fc.fcrPos());
  set(si,"ext.fc_sel",0);sl.time++;fc.tick(sl,si);req(core.equals(fc.fcrPos())&&fc.hosted()!=null,"sel change rebinds at once; 0 = the core's own radar: "+fc.fcrPos());
  set(si,"ext.fc_sel",1);sl.time++;fc.tick(sl,si);req(near.getBlockPos().equals(fc.fcrPos())&&fc.hosted()==null,"1 = nearest block; own radar dropped: "+fc.fcrPos());
  // ================= FC-3 IFF
  req(ConsoleFireControlPorts.iffCode(1234.4)==1234&&ConsoleFireControlPorts.iffCode(0)==0&&ConsoleFireControlPorts.iffCode(10000)==0&&ConsoleFireControlPorts.iffCode(Double.NaN)==0&&ConsoleFireControlPorts.iffCode(-3)==0,"iff code 1..9999, else 0 = keep");
  req(ConsoleFireControlPorts.iffTarget(5,true,6,7)==5&&ConsoleFireControlPorts.iffTarget(0,true,6,7)==6&&ConsoleFireControlPorts.iffTarget(0,false,6,7)==7&&ConsoleFireControlPorts.iffTarget(0,true,0,7)==7,"interrogate: lock > gate > mark");
  {ConsoleFcLive ifl=new ConsoleFcLive(true,true,false,false,0,0,false,0,Long.MIN_VALUE,false,0,0,0,false,0,Long.MIN_VALUE,Long.MIN_VALUE,500,true);
   ConsoleCorePorts.Spec fr=ConsoleCorePorts.byId("ext.fc_iff_friend"),un2=ConsoleCorePorts.byId("ext.fc_iff_unknown");
   req(fr!=null&&un2!=null&&fr.output()&&un2.output()&&!ConsoleCorePorts.byId("ext.fc_iff").output()&&!ConsoleCorePorts.byId("ext.fc_iff_code").output(),"IFF ports: 2 IN / 2 OUT");
   req(ConsoleFireControlPorts.isFcPort("ext.fc_iff_friend"),"IFF OUT read from the FC snapshot");
   req(ConsoleFireControlPorts.out(fr,ifl,501)==1&&ConsoleFireControlPorts.out(un2,ifl,501)==0&&ConsoleFireControlPorts.out(fr,ifl,500+ConsoleFireControlPorts.AWAY_TICKS)==0,"friend lamp 3 s");
   req(ConsoleFireControlPorts.out(fr,ConsoleFcLive.NONE,0)==0&&ConsoleFireControlPorts.out(un2,ConsoleFcLive.NONE,0)==0,"never interrogated: both dark");}
  {near.log.clear();near.iff=0;ConsoleCoreInputs ii=in();ii.values[ConsoleCorePorts.byId("ext.fc_iff_code").code()]=4321;ii.changed[ConsoleCorePorts.byId("ext.fc_iff_code").code()]=true;sl.time++;fc.tick(sl,ii);
   req(near.iff==0,"code without a cable: transponder untouched");
   set(ii,"ext.fc_iff_code",4321);sl.time++;fc.tick(sl,ii);req(near.iff==4321,"wired code sets the FCR transponder: "+near.log);
   quiet(ii);set(ii,"ext.fc_iff_code",0);near.log.clear();sl.time++;fc.tick(sl,ii);req(near.iff==4321&&near.log.isEmpty(),"code 0 never clears the ship code");
   near.locked=6060;IffRegistry.FRIENDS.add(6060L);quiet(ii);ii.values[ConsoleCorePorts.byId("ext.fc_iff").code()]=1;ii.changed[ConsoleCorePorts.byId("ext.fc_iff").code()]=true;sl.time++;fc.tick(sl,ii);
   req(cb.live.iffTick()==Long.MIN_VALUE,"interrogate pulse without a cable: nothing");
   quiet(ii);set(ii,"ext.fc_iff",1);sl.time++;fc.tick(sl,ii);long t0=sl.time;
   req(cb.live.iffTick()==t0&&cb.live.iffFriend(),"interrogating a friendly lock -> FRIEND");
   IffRegistry.FRIENDS.clear();quiet(ii);set(ii,"ext.fc_iff",1);sl.time++;fc.tick(sl,ii);
   req(cb.live.iffTick()==sl.time&&!cb.live.iffFriend()&&ConsoleFireControlPorts.out(ConsoleCorePorts.byId("ext.fc_iff_unknown"),cb.live,sl.time)==1,"no reply -> UNKNOWN lamp");
   near.locked=0;cb.set.selected=0;long before=cb.live.iffTick();quiet(ii);set(ii,"ext.fc_iff",1);sl.time++;fc.tick(sl,ii);req(cb.live.iffTick()==before,"nothing to ask: lamps keep the last answer");}
  // ================= FC-3 slave (line-of-sight director)
  {double[] dp=ConsoleFireControlPorts.directorPoint(0,64,0,90f,0f,1000f);req(Math.abs(dp[0])<1e-6&&Math.abs(dp[2]-1000)<1e-6&&Math.abs(dp[1]-64)<1e-6,"director point: az 90 = south, gate distance");
   dp=ConsoleFireControlPorts.directorPoint(0,0,0,0f,30f,50f);req(Math.abs(Math.hypot(dp[0],dp[1])-ConsoleFireControlPorts.DIRECTOR_MIN_M)<1e-3&&Math.abs(dp[1]-100)<1e-3,"short gate -> 200 m, elevation applied");
   req(com.yourname.radaraddon.firecontrol.FcrDirector.fresh(10,14)&&!com.yourname.radaraddon.firecontrol.FcrDirector.fresh(10,15)&&!com.yourname.radaraddon.firecontrol.FcrDirector.fresh(10,9),"director fresh 4 ticks");
   req(com.yourname.radaraddon.firecontrol.FcrDirector.eligible(7,7,1e9)&&!com.yourname.radaraddon.firecontrol.FcrDirector.eligible(7,8,1)&&com.yourname.radaraddon.firecontrol.FcrDirector.eligible(0,0,96*96)&&!com.yourname.radaraddon.firecontrol.FcrDirector.eligible(0,0,97*97),"ship mounts: same ship any range; ground: 96 blocks");
   BlockPos mount=new BlockPos(near.getBlockPos().getX()+30,64,near.getBlockPos().getZ());ScanContext.SHIP.put(mount,7L);
   java.util.function.Supplier<java.util.Optional<com.yourname.radaraddon.firecontrol.FireControlTrack>> look=()->com.yourname.radaraddon.firecontrol.FcrDirector.nearest(sl,mount);
   near.locked=0;near.powered=true;com.yourname.radaraddon.radar.AntennaIndex.DISH.put(near.getBlockPos(),dish);
   ConsoleCoreInputs di=in();set(di,"ext.fc_man",1);set(di,"ext.fc_gate",0.5);sl.time+=10;fc.tick(sl,di);
   req(cb.live.manual()&&look.get().isEmpty(),"manual without SLAVE wired: mounts not driven");
   {ConsoleCoreInputs u=in();set(u,"ext.fc_man",1);u.values[ConsoleCorePorts.byId("ext.fc_slave").code()]=1;sl.time++;fc.tick(sl,u);req(look.get().isEmpty(),"slave value without a cable: nothing");}
   set(di,"ext.fc_slave",1);sl.time++;fc.tick(sl,di);var tk=look.get();
   req(tk.isPresent()&&near.getBlockPos().equals(tk.get().radarPos()),"SLAVE on in manual: mounts get this FCR's line of sight");
   net.minecraft.world.phys.Vec3 w0=near.getWorldPos();double[] want=ConsoleFireControlPorts.directorPoint(w0.x,w0.y,w0.z,cb.live.az(),cb.live.el(),cb.live.gateM());
   req(Math.abs(tk.get().pos().x-want[0])<1e-6&&Math.abs(tk.get().pos().z-want[2])<1e-6&&tk.get().vel().x==0,"aim point on the dish line of sight at the gate, no lead");
   ScanContext.SHIP.put(mount,9L);req(look.get().isEmpty(),"other ship's mounts ignore it");ScanContext.SHIP.put(mount,7L);
   sl.time+=com.yourname.radaraddon.firecontrol.FcrDirector.HOLD_TICKS+1;req(look.get().isEmpty(),"stale line of sight dropped");
   sl.time++;fc.tick(sl,di);req(look.get().isPresent(),"refreshed every tick");
   quiet(di);set(di,"ext.fc_slave",0);sl.time++;fc.tick(sl,di);req(look.get().isEmpty(),"SLAVE off clears at once");
   set(di,"ext.fc_slave",1);sl.time++;fc.tick(sl,di);req(look.get().isPresent(),"back on");
   quiet(di);set(di,"ext.fc_man",0);sl.time++;fc.tick(sl,di);req(look.get().isEmpty()&&!cb.live.manual(),"leaving manual clears (lock path is the FCR's own)");}
  {int r0=ConsoleAntPanel.refreshes;sl.time=((sl.time/20)+1)*20;fc.tick(sl,in());req(ConsoleAntPanel.refreshes==r0+1&&fc.fcrPos().equals(ConsoleAntPanel.lastFcr),"FC-4: ant panels refreshed every 20 ticks with the bound FCR");
   sl.time++;fc.tick(sl,in());req(ConsoleAntPanel.refreshes==r0+1,"not every tick");}
  // packet 7 fire-control section
  cb.fc=fc;ConsoleFcLive lv=new ConsoleFcLive(true,true,false,false,0,0,false,0,0,true,123.46f,7.04f,1000.4f,true,0,0,0);cb.live=lv;
  ConsoleRadarSyncPacket pk=ConsoleRadarSyncPacket.of(cb);net.minecraft.network.FriendlyByteBuf bb=new net.minecraft.network.FriendlyByteBuf();ConsoleRadarSyncPacket.encode(pk,bb);byte[] by=bb.bytes();
  ConsoleRadarSyncPacket back=ConsoleRadarSyncPacket.decode(new net.minecraft.network.FriendlyByteBuf(by));
  req(back.equals(pk)&&back.fcr()==fc.fcrPos().asLong()&&back.fcFlags()==(ConsoleRadarSyncPacket.FC_BOUND|ConsoleRadarSyncPacket.FC_MAN|ConsoleRadarSyncPacket.FC_IN_GATE)&&Math.abs(back.fcAz()-123.5f)<1e-4&&back.fcGate()==1000f,"packet 7 FC section round trip, quantised");
  req(by.length<=73,"packet 7 <= 73 B (FC section + MARK selection): "+by.length);
  byte[] bad=by.clone();bad[by.length-29]=(byte)0x80;boolean rej=false;try{ConsoleRadarSyncPacket.decode(new net.minecraft.network.FriendlyByteBuf(bad));}catch(RuntimeException ex){rej=true;}req(rej,"unknown fc flag rejected");
  {ConsoleRadarSyncPacket sp=new ConsoleRadarSyncPacket(new BlockPos(1,2,3),0,3000,0.5f,0.8f,90f,0.3f,0f,45f,0L,0,0L,0f,0f,0f,987654321L);
   net.minecraft.network.FriendlyByteBuf bs=new net.minecraft.network.FriendlyByteBuf();ConsoleRadarSyncPacket.encode(sp,bs);ConsoleRadarSyncPacket r2=ConsoleRadarSyncPacket.decode(new net.minecraft.network.FriendlyByteBuf(bs.bytes()));
   req(r2.selected()==987654321L&&r2.toTag().getLong("Sel")==987654321L,"MARK selection travels in packet 7 to the client cache");}
  System.out.println("FC OK "+n+" checks");
 }
}
'''

REAL = ["console/ConsoleRadarSyncPacket.java", "console/ConsoleFireControl.java", "console/ConsoleOperator.java", "console/ConsoleFireControlPorts.java", "console/ConsoleFcLive.java",
        "console/ConsoleRadarPorts.java", "console/ConsoleRadarLive.java", "GuidanceMode.java", "radar/RadarSetState.java",
        "firecontrol/FcrDirector.java", "firecontrol/FcrDirectorAim.java", "firecontrol/FireControlTrack.java"]

MUTATIONS = {
    "unwired inputs act": ("console/ConsoleFireControl.java", "return in.connected(id) && in.changed(id);", "return in.changed(id);"),
    "no operator needed": ("console/ConsoleFireControl.java", "int verdict = ConsoleFireControlPorts.fireVerdict(true, armed, op != null,", "int verdict = ConsoleFireControlPorts.fireVerdict(true, armed, true,"),
    "other ship binds": ("console/ConsoleFireControlPorts.java", "if (c[1] == 0 || c[0] > r2) continue;", "if (c[0] > r2) continue;"),
    "hold fire ignored": ("console/ConsoleFireControlPorts.java", "        if (holdFire) return HOLD_FIRE;", ""),
    "ext leaks to radar": ("console/ConsoleRadarPorts.java", "            if (s.face() == ConsoleCorePorts.FACE_EXT || s.id().startsWith(\"ext.\")) continue;", ""),
    "manual ignores wiring": ("console/ConsoleFireControl.java", 'boolean want = in.connected("ext.fc_man") && in.bool("ext.fc_man")', 'boolean want = in.bool("ext.fc_man")'),
    "gate never matches": ("console/ConsoleFireControlPorts.java", "return daz <= GATE_HALF_DEG && Math.abs(tEl - el) <= GATE_HALF_DEG", "return daz <= 0 && Math.abs(tEl - el) <= GATE_HALF_DEG"),
    "compass angles": ("console/ConsoleFireControlPorts.java", "double az = Math.toDegrees(Math.atan2(dz, dx));", "double az = Math.toDegrees(Math.atan2(dx, -dz));"),
    "iff code unwired": ("console/ConsoleFireControl.java", 'if (wiredChange(in, "ext.fc_iff_code")) {', 'if (in.changed("ext.fc_iff_code")) {'),
    "iff code 0 clears": ("console/ConsoleFireControl.java", "if (code != 0 && code != fcr.getIffCode())", "if (code != fcr.getIffCode())"),
    "iff lamp swapped": ("console/ConsoleFireControlPorts.java", 'case "ext.fc_iff_friend": return b(l.bound() && l.iffFriend()', 'case "ext.fc_iff_friend": return b(l.bound() && !l.iffFriend()'),
    "iff mark first": ("console/ConsoleFireControlPorts.java", "        if (locked != 0L) return locked;\n        if (manual", "        if (marked != 0L) return marked;\n        if (locked != 0L) return locked;\n        if (manual"),
    "slave ignores wiring": ("console/ConsoleFireControl.java", 'boolean want = manual && in.connected("ext.fc_slave") && in.bool("ext.fc_slave");', 'boolean want = manual && in.bool("ext.fc_slave");'),
    "slave never clears": ("console/ConsoleFireControl.java", "            if (directing) FcrDirector.clear(sl, fcrPos);\n", ""),
    "director other ship": ("firecontrol/FcrDirector.java", "if (ownShip != 0L) return aimShip == ownShip;", "if (ownShip != 0L) return true;"),
    "director never stale": ("firecontrol/FcrDirector.java", "return now >= tick && now - tick <= HOLD_TICKS;", "return now >= tick;"),
    "ant never refreshed": ("console/ConsoleFireControl.java", "if (now % ConsoleAntPanel.REFRESH_TICKS == 0) ConsoleAntPanel.refreshAll(", "if (false) ConsoleAntPanel.refreshAll("),
    "airborne hint dropped": ("console/ConsoleFireControl.java", "sawAirborneFcr ? \"console.fc.no_fcr_airborne\" : \"console.fc.no_fcr\"", "\"console.fc.no_fcr\""),
    "own fcr never offered": ("console/ConsoleFireControl.java", "        found.add(null);\n        cand.add(new double[]{0, 1, c.asLong()});\n", ""),
    "own fcr not ticked": ("console/ConsoleFireControl.java", "if (fcr == own && own != null) own.tickOnce(sl);", ""),
    "non-seat keeps fcr": ("console/ConsoleFireControl.java", "            if (fcrPos != null) forget(); // 不当火控席了", "            if (false) forget(); // 不当火控席了"),
    "lock failure silent": ("console/ConsoleFireControl.java", "                if (!fcr.isLocked()) tellLockFail(sl, fcr);\n", ""),
    "no-mark silent": ("console/ConsoleFireControl.java", "                tell(sl, \"console.fc.lock_nomark\");", ""),
    "own-lock flag dropped": ("console/ConsoleRadarSyncPacket.java", "((l.locked() || l.manual()) && fcr.equals(core.getBlockPos()) && core.fireControl().ownDishControl() ? FC_OWN_LOCK : 0)", "0"),
    "wake ignores switch": ("console/ConsoleFireControl.java", "        if (in != null && in.connected(\"ext.fc_pwr\") && !in.bool(\"ext.fc_pwr\")) return;\n        own.setPowered(true);", "        own.setPowered(true);"),
    "starts on despite switch": ("console/ConsoleFireControl.java", "if (in.connected(\"ext.fc_pwr\") && !in.bool(\"ext.fc_pwr\")) own.setPowered(false);", ""),
    "standing operator ignored": ("console/ConsoleOperator.java", "if (!out.contains(p) && ShipBlockAccess.isPlayerNear(p, sl, core, NEAR)) out.add(p);", ""),
    "seated not first": ("console/ConsoleOperator.java", "        for (ServerPlayer p : sl.players()) if (ConsoleSeats.isSeatedAt(p, core)) out.add(p);\n", ""),
    "ant ctl ignored": ("console/ConsoleFireControl.java", "dishControl = fcr != own || own == null || ConsoleAntPanel.dishControl(sl, core);", "dishControl = true;"),
    "manual ignores ant ctl": ("console/ConsoleFireControl.java", "fcr.isPowered() && !fcr.isLocked() && dishControl;", "fcr.isPowered() && !fcr.isLocked();"),
    "client stares while free": ("console/ConsoleRadarSyncPacket.java", " && core.fireControl().ownDishControl() ? FC_OWN_LOCK", " ? FC_OWN_LOCK"),
    "manual not held": ("console/ConsoleRadarSyncPacket.java", "((l.locked() || l.manual()) && fcr.equals", "((l.locked()) && fcr.equals"),
    "sel ignored": ("console/ConsoleFireControl.java", "int i = ConsoleFireControlPorts.chooseNth(cand, boundSel);", "int i = ConsoleFireControlPorts.chooseNth(cand, 0);"),
}


def tree(mutations=None, rev=None):
    t = fx.real_tree(rev)
    for k, v in STUBS.items():
        t.add(k, v)
    mutations = mutations or {}
    for rel in REAL:
        t.real(rel, rev, mutations.get(rel))
    t.files["com/yourname/radaraddon/console/FcChecks.java"] = HARNESS
    return t


def main():
    if "--old" in sys.argv:
        ok = fx.source("console/ConsoleFireControl.java", OLD) is not None
        print(("UNEXPECTED-PASS" if ok else "EXPECTED-FAIL") + " ConsoleFireControl absent on " + OLD)
        sys.exit(0 if ok else 1)
    if "--mutate" in sys.argv:
        killed = 0
        for label, (rel, old, new) in MUTATIONS.items():
            ok, out = fx.compile_run(tree({rel: (old, new)}), "com.yourname.radaraddon.console.FcChecks")
            tail = [x for x in out.strip().splitlines() if x.strip()][-1:] if out.strip() else []
            print(f"  mutation {label}: {'KILLED' if not ok else 'SURVIVED'} {' '.join(tail)[:150]}")
            killed += 0 if ok else 1
        print(f"MUTATION-KILLED {killed}/{len(MUTATIONS)}")
        sys.exit(0 if killed == len(MUTATIONS) else 3)
    # FC-5: lookups "tracking radar at this position" must also accept the console core (its own radar sits at the core)
    lookups = {"munitions/big_cannon/CannonMissileProjectile.java": 1, "munitions/big_cannon/GuidedShellProjectile.java": 1,
               "munitions/big_cannon/ClusterMunitionProjectile.java": 1, "guidance/WeaponAssignment.java": 1,
               "firecontrol/FireControlTarget.java": 2, "cannon/TurretRadarBind.java": 2, "network/LockShipPacket.java": 3,
               "network/SensorHandoffPacket.java": 1, "network/SendManualToTrackingPacket.java": 1, "AntiRadiationHelper.java": 2,
               "guidance/EmitterWatch.java": 1, "guidance/aam/ChaffDipole.java": 1, "carrier/CarrierStrikeTarget.java": 1}
    bad = [f"{f} ({(fx.JAVA / fx.PKG / f).read_text(encoding='utf-8').count('TrackingRadarBlockEntity.of(')}/{k})" for f, k in lookups.items()
           if (fx.JAVA / fx.PKG / f).read_text(encoding="utf-8").count("TrackingRadarBlockEntity.of(") < k]
    trb = (fx.JAVA / fx.PKG / "block/entity/TrackingRadarBlockEntity.java").read_text(encoding="utf-8")
    # 10-31 dish twitch: the client must not issue its own stare (server heading wins), every client-side search must yield
    stare = (fx.JAVA / fx.PKG / "console/ConsoleFcStare.java").read_text(encoding="utf-8")
    corebe = (fx.JAVA / fx.PKG / "console/ConsoleCoreBlockEntity.java").read_text(encoding="utf-8")
    twitch = []
    if "commandStare(" in stare.split("*/", 1)[1]:
        twitch.append("ConsoleFcStare issues its own stare")
    if "level.isClientSide && com.yourname.radaraddon.console.ConsoleFcStare.holds(level, dish)" not in trb:
        twitch.append("isLockedUsingDish ignores the console hold on the client")
    if "if (clientOwnLock) ConsoleFcStare.hold(level, worldPosition);" not in corebe or "clientStareUntil" in corebe:
        twitch.append("hold not registered on packet 7 / timed expiry back")
    if twitch:
        print("FAIL dish twitch guards: " + "; ".join(twitch))
        sys.exit(1)
    if bad or "instanceof com.yourname.radaraddon.console.ConsoleCoreBlockEntity c) return c.fireControl().hosted();" not in trb:
        print("FAIL FC-5 lookups not via TrackingRadarBlockEntity.of: " + ", ".join(bad))
        sys.exit(1)
    ok, out = fx.compile_run(tree(), "com.yourname.radaraddon.console.FcChecks")
    print(out.strip())
    if ok:
        print(f"PASS FC-5 static: {len(lookups)} position lookups accept the console core's own radar")
    sys.exit(0 if ok else 1)


if __name__ == "__main__":
    main()
