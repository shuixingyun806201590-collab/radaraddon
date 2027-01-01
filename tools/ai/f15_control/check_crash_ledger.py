"""Replay the real wreck tracker against in-memory ship, world and persistence doubles."""
from pathlib import Path
import subprocess as sp
import tempfile

craft=Path(__file__).resolve().parents[3]/'src/main/java/com/yourname/radaraddon/testflight/craft'
stub="""import java.util.*;
class Vec3 {double x,y,z;Vec3(double x,double y,double z){this.x=x;this.y=y;this.z=z;}
 double distanceToSqr(Vec3 v){return (y-v.y)*(y-v.y);}double lengthSqr(){return y*y;} Vec3 scale(double n){return this;}}
class AABB {double minY=110;Vec3 getCenter(){return new Vec3(4,minY+3,4);}}
class BlockPos {BlockPos immutable(){return this;}static BlockPos of(long n){return new BlockPos();}long asLong(){return 55L;}static BlockPos containing(Vec3 v){return new BlockPos();} int getX(){return 4;}int getZ(){return 4;}}
class Heightmap {enum Types{MOTION_BLOCKING_NO_LEAVES}}
class ServerLevel extends MinecraftServer {
 Store getDataStorage(){return store;} Store store=new Store();
 boolean claim=true;

 long t=0; boolean ready=true,occupied=false,loaded=true,ok=true;
 int deletes=0,impact=0,fall=0;double fallback=Double.NaN;
 List<ServerPlayer> players(){return occupied?List.of(Sim.rider):List.of();}
 ServerLevel getServer(){return this;}boolean isSingleplayerOwner(Object o){return false;}
 long getGameTime(){return t;}ServerLevel getChunkSource(){return this;}ServerLevel getChunkNow(int x,int z){return ready?this:null;}
 int getMinBuildHeight(){return -64;}int getHeight(Object a,int x,int z){return 63;}
}
class Vehicle {boolean isRemoved(){return false;}UUID getUUID(){return Sim.s.seat;}BlockPos blockPosition(){return new BlockPos();}}
class EscapeSeat extends Vehicle{}

class ServerPlayer {
 boolean riding;
 UUID getUUID(){return Sim.s.player;}
 ServerLevel serverLevel(){return Sim.l;}
 Vehicle getVehicle(){return riding?new Vehicle():null;}
 Object getGameProfile(){return this;}
}
class Airframe {BlockPos seat=new BlockPos();}
class CraftLease {
 boolean protectedHull,crash=true;boolean crashed(){return crash;}CraftLease health=this;
 ServerLevel origin=Sim.l;Vec3 lastSeatPoint=new Vec3(2,100,2);
 UUID seat=UUID.randomUUID();boolean flightSeat=true;Airframe plane=new Airframe();
 Object ship=new Object();long shipId=254;UUID player=UUID.randomUUID();
}
class VsPhysics{
 static boolean isShipInDimension(ServerLevel level,Object ship){return true;}
 static boolean inChunkClaim(Object ship,int x,int z){return Sim.l.claim;}
 static Object shipById(ServerLevel level,long id){return Sim.gone?null:Sim.s.ship;}
 static void onShipPooled(java.util.function.Consumer<Long> fn){}static boolean isLiveLevel(ServerLevel l){return true;}
 static Object loadedShipById(ServerLevel l,long id){return l.loaded?Sim.s.ship:null;}
 static boolean isStaticHeld(long x){return false;}static boolean isStaticNow(Object o){return false;}
 static boolean testFlightActive(long i){return false;}static int cruiseStepsPerSecond(Object s){return -1;}
 static long shipId(Object s){return 254;}static Object seatedShip(ServerPlayer p){return Sim.s.ship;}
 static Object shipAt(ServerLevel l,BlockPos p){return Sim.s.ship;}
 static double groundAhead(ServerLevel l,double x,double z){return l.fallback;}
 static AABB worldBounds(Object s){return Sim.box;}
 static boolean isShipyardBlock(ServerLevel l,BlockPos b){return false;}
 static Vec3 linearVelocity(Object s){return new Vec3(0,-4,0);}static double inertiaMassOrNaN(Object s){return 120;}
 static void applyForce(Object s,Vec3 v){}
}
class ShipYardSavedData {Map<Long,UUID> worldClaims=new HashMap<>(),insuredLive=new HashMap<>(); static ShipYardSavedData get(ServerLevel l){return Sim.data;}}
class ShipCores {static UUID ownerOf(ServerLevel l,long id){return Sim.core;}}
class CampaignBodies {static boolean member(ServerLevel l,long id){return Sim.campaign;}}
class FlightEffect {static int IMPACT=1,FALL=2;static void send(ServerLevel l,int k,Vec3 a,Vec3 b){if(k==IMPACT)l.impact++;else l.fall++;}}
enum ShipLostReason {DISCARDED}
class VS2ShipOps{static ShipPresence shipPresence(ServerLevel l,long id){return Sim.gone||l.deletes>0&&l.ok?ShipPresence.ABSENT:ShipPresence.PRESENT;}static boolean deleteShipConfirmed(ServerLevel l,Object s,ShipLostReason r){l.deletes++;return l.ok;}}
class FlightLaw {static double clamp(double v,double a,double b){return Math.max(a,Math.min(b,v));}}
class RadarAddonMod {static RadarAddonMod LOGGER=new RadarAddonMod();void info(String s,Object...o){}void warn(String s,Object...o){if(o.length>1)throw new AssertionError(s);}}
class MinecraftServer {List<ServerLevel> getAllLevels(){return List.of(Sim.l);} MinecraftServer getPlayerList(){return this;}ServerPlayer getPlayer(UUID id){return new ServerPlayer();}}
enum ShipPresence{PRESENT,ABSENT}
class Store{
 CrashLedger value;CompoundTag tag;
 CrashLedger computeIfAbsent(java.util.function.Function<CompoundTag,CrashLedger> load,java.util.function.Supplier<CrashLedger> fresh,String key){
    if(value==null)value=tag==null?fresh.get():load.apply(tag);
    return value;
 }
 void restart(){tag=value.save(new CompoundTag());value=null;CrashFlight.clear();}
}
abstract class SavedData {abstract CompoundTag save(CompoundTag n);void setDirty(){}}
class ListTag extends ArrayList<CompoundTag> {CompoundTag getCompound(int i){return get(i);}}
class Tag {static int TAG_COMPOUND=10;}
class CompoundTag extends HashMap<String,Object>{
 void putBoolean(String k,boolean v){put(k,v);}boolean getBoolean(String k){return Boolean.TRUE.equals(get(k));}boolean contains(String k){return containsKey(k);}boolean hasUUID(String k){return contains(k);}
 void putUUID(String k,UUID v){put(k,v);}UUID getUUID(String k){return (UUID)get(k);}
 void putLong(String k,long v){put(k,v);}long getLong(String k){return (long)get(k);}
 void putDouble(String k,double v){put(k,v);}double getDouble(String k){return (double)get(k);}
 ListTag getList(String k,int i){return (ListTag)get(k);}
}

class Sim{
 static CraftLease s; static ServerLevel l; static AABB box; static UUID core;
 static ServerPlayer rider=new ServerPlayer(); static boolean campaign,gone; static ShipYardSavedData data;
 public static void main(String[] a){
 rider.riding=true;
 for(String n:List.of("normal","missing","unloaded","passenger","resume","pooled","wrongClaim","retry","restartAir","restartBlast","twice","noHit","noPilotExit","terrainReturns","lateHit","deckImpact","wrongSeat","campaign","otherClaim","otherInsurance","otherCore","own","foreignDuringBlast","coreDestroyed","gone")){
    CrashFlight.clear();l=new ServerLevel();box=new AABB();s=new CraftLease();data=new ShipYardSavedData();campaign=n.equals("campaign");gone=n.equals("gone");
    var other=UUID.randomUUID();core=n.equals("otherCore")?other:null;
    if(n.equals("otherClaim"))data.worldClaims.put(254L,other);
    if(n.equals("otherInsurance"))data.insuredLive.put(254L,other);
    if(n.equals("own"))data.worldClaims.put(254L,s.player);
    if(n.equals("coreDestroyed"))core=other;
    s.protectedHull=CrashFlight.protectedHull(l,s.shipId,s.player);
    if(n.equals("coreDestroyed"))core=null;
    l.ready=!Set.of("missing","terrainReturns","unloaded").contains(n);
    l.occupied=n.equals("passenger")||n.equals("resume");
    l.claim=!n.equals("wrongClaim");s.crash=!Set.of("noHit","lateHit").contains(n);s.flightSeat=!n.equals("wrongSeat");
    var p=new ServerPlayer();p.riding=n.equals("noPilotExit");CrashFlight.record(p,s);
    if(n.equals("deckImpact"))CrashLedger.confirmContact(l,254,new Vec3(4,110,4));
    if(n.equals("twice"))CrashFlight.record(p,s);
    int first=-1,attempt=-1;
    for(int i=1;i<=520;i++){
        l.t=i;box.minY=i<5?86:64;
        if(n.equals("unloaded"))l.loaded=i>=460;
        if(gone)l.loaded=false;
        if(i==4&&n.equals("pooled"))CrashLedger.pooled(s.shipId);
        if(n.equals("resume")&&i==80)l.occupied=false;
        if(n.equals("foreignDuringBlast")&&i==30)data.worldClaims.put(254L,other);
        if(n.equals("terrainReturns")&&i==100)l.ready=true;
        if((n.equals("restartAir")||n.equals("coreDestroyed"))&&i==3||n.equals("restartBlast")&&i==16)l.store.restart();
        if(n.equals("retry"))l.ok=i>=77;
        if(n.equals("lateHit") && i==10){s.crash=true;CrashFlight.record(p,s);}
        CrashFlight.tick(l);
        if(l.impact>0&&first<0)first=i;
        if(l.deletes>0&&attempt<0)attempt=i;
    }
    int visible=Set.of("pooled","wrongClaim","noHit","noPilotExit","wrongSeat").contains(n)?0:1;
    int good=Set.of("campaign","otherClaim","otherInsurance","otherCore","passenger","foreignDuringBlast","coreDestroyed","gone").contains(n)?0:visible;
    if(l.deletes!=good+(n.equals("retry")?1:0)||l.impact!=visible||good==1&&attempt-first<54
       ||Set.of("missing","unloaded","gone").contains(n)&&first!=400||n.equals("terrainReturns")&&first!=100
       ||n.equals("deckImpact")&&first!=1||visible==1&&l.fall!=first-(n.equals("lateHit")?9:0))
         throw new AssertionError(n+" first="+first+" delete="+attempt+" calls="+l.deletes+" fall="+l.fall);
    System.out.println("PASS "+n+" impact="+first+" delete="+attempt+" calls="+l.deletes+" fall="+l.fall);
 }
 }}
"""
with tempfile.TemporaryDirectory(prefix='flow-crash-replay-') as work:
 t=Path(work)
 (t/'Sim.java').write_text(stub,encoding='utf8')
 for c in ('CrashFlight','CrashLedger','CrashRules'):
    src=(craft/(c+'.java')).read_text(encoding='utf8')
    begin=src.index('final class '+c)
    (t/(c+'.java')).write_text('import java.util.*;import java.util.concurrent.ConcurrentHashMap;\n'+src[begin:].replace('net.minecraft.server.MinecraftServer','MinecraftServer'),encoding='utf8')
 sp.run(['javac','-encoding','UTF-8','Sim.java','CrashRules.java','CrashFlight.java','CrashLedger.java'],cwd=t,check=True)
 sp.run(['java','-cp','.','Sim'],cwd=t,check=True)
