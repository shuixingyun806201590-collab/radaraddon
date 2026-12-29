"""Run the production crash ledger against in-memory VS, level and saved-data doubles."""
import tempfile
import subprocess
from pathlib import Path

root=Path(__file__).resolve().parents[3]
c=root/'src/main/java/com/yourname/radaraddon/testflight/craft'
with tempfile.TemporaryDirectory(prefix='crash-check-',dir=None) as work:
 t=Path(work)
 z=(c/'CrashLedger.java').read_text(encoding='utf8')
 (t/'CrashLedger.java').write_text('import java.util.*; import java.util.concurrent.ConcurrentHashMap;\n'+z[z.index('final class CrashLedger'):],encoding='utf8')
 s=(c/'CrashFlight.java').read_text(encoding='utf8')
 rules=(c/'CrashRules.java').read_text(encoding='utf8')
 (t/'CrashFlight.java').write_text('import java.util.*; import java.util.concurrent.ConcurrentHashMap;\n'+s[s.index("final class CrashFlight"):].replace('net.minecraft.server.MinecraftServer','MinecraftServer'),encoding='utf8')
 (t/'CrashRules.java').write_text(rules[rules.index('import java.util.UUID'):],encoding='utf8')
 sessions=(c/'CraftSessions.java').read_text(encoding='utf8')
 loss=sessions[sessions.index('    public static void lostHull('):sessions.index('    public static void missileDamage(')]
 release=sessions[sessions.index('    private static void damagedRelease('):sessions.index('    public static boolean stop(')]
 (t/'CraftSessions.java').write_text("""import java.util.*;
enum CampaignKind {FIGHTER,BOMBER,HELI,SHIP}
class CampaignRuntime {
 long shipId=254;double hp=100;CampaignKind kind=CampaignKind.FIGHTER;
 boolean alive(){return hp>0;}
 static CampaignRuntime unit(ServerLevel l,long id){return null;}
}
class CampaignCombat {static void damage(ServerLevel l,CampaignRuntime u,double hp,Object p){u.hp-=hp;}}
class DistressWindow {static int TICKS=20;}
class CraftSessions {
 static Map<UUID,CraftLease> ACTIVE=new HashMap<>(),GRACE=new HashMap<>();
 static Map<Long,CraftLease> DEPARTING=new HashMap<>();
 static int stops;
 static void stop(ServerPlayer pilot){stops++;ACTIVE.remove(Sim.s.player);}
""" + loss.replace("com.yourname.radaraddon.campaign.","") + release + "}",encoding='utf8')
 (t/'Sim.java').write_text("""
import java.util.*;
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
 List<ServerPlayer> players(){return occupied?List.of(new ServerPlayer()):List.of();}
 ServerLevel getServer(){return this;}boolean isSingleplayerOwner(Object o){return true;}
 long getGameTime(){return t;}ServerLevel getChunkSource(){return this;}ServerLevel getChunkNow(int x,int z){return ready?this:null;}
 int getMinBuildHeight(){return -64;}int getHeight(Object a,int x,int z){return 63;}
}
class Vehicle {BlockPos blockPosition(){return new BlockPos();}}
class EscapeSeat extends Vehicle{}
class ServerPlayer {
 boolean isAlive(){return true;}
 void stopRiding(){Sim.l.occupied=false;CraftSessions.DEPARTING.put(Sim.s.shipId,Sim.s);}
 ServerLevel serverLevel(){return Sim.l;}Vehicle getVehicle(){return new Vehicle();}Object getGameProfile(){return this;}}
class CraftLease {long graceUntil;ServerLevel origin=Sim.l; boolean missileHit=true;Vec3 lastSeatPoint=new Vec3(2,100,2);BlockPos seat=new BlockPos();boolean flightSeat=true,automaticSeat=true,legacy=false;CraftLease plane=this;
 Object ship=new Object();long shipId=254;UUID player=UUID.randomUUID();}
class VsPhysics{
 static boolean isShipInDimension(ServerLevel level,Object ship){return true;}
 static boolean inChunkClaim(Object ship,int x,int z){return Sim.l.claim;}
 static Object shipById(ServerLevel level,long id){return Sim.s.ship;}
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
class ShipYardSavedData {Map<Long,UUID> worldClaims=new HashMap<>(),insuredLive=new HashMap<>(); static ShipYardSavedData get(ServerLevel l){return new ShipYardSavedData();}}
class ShipCores {static UUID ownerOf(ServerLevel l,long id){return null;}}
class CampaignBodies {static boolean member(ServerLevel l,long id){return false;}}
class FlightEffect {static int IMPACT=1,FALL=2;static void send(ServerLevel l,int k,Vec3 a,Vec3 b){if(k==IMPACT)l.impact++;else l.fall++;}}
enum ShipLostReason {DISCARDED}
class VS2ShipOps{static ShipPresence shipPresence(ServerLevel l,long id){return l.deletes>0&&l.ok?ShipPresence.ABSENT:ShipPresence.PRESENT;}static boolean deleteShipConfirmed(ServerLevel l,Object s,ShipLostReason r){l.deletes++;return l.ok;}}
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
 boolean contains(String k){return containsKey(k);}boolean hasUUID(String k){return contains(k);}
 void putUUID(String k,UUID v){put(k,v);}UUID getUUID(String k){return (UUID)get(k);}
 void putLong(String k,long v){put(k,v);}long getLong(String k){return (long)get(k);}
 void putDouble(String k,double v){put(k,v);}double getDouble(String k){return (double)get(k);}
 ListTag getList(String k,int i){return (ListTag)get(k);}
}
class Sim{
 static CraftLease s; static ServerLevel l;static AABB box;
 public static void main(String[] a){
 for(String n:List.of("normal","missing","unloaded","passenger","resume","pooled","wrongClaim","retry","restartAir","restartBlast","twice","noHit","noPilotExit","terrainReturns","lateHit","groundImpact","deckImpact","wrongSeat")){
    CrashFlight.clear();l=new ServerLevel();box=new AABB();s=new CraftLease();
    l.ready=!Set.of("missing","terrainReturns","unloaded").contains(n);
    l.occupied=n.equals("passenger")||n.equals("resume");
    l.claim=!n.equals("wrongClaim");s.missileHit=!n.equals("noHit");
    if(n.equals("groundImpact") || n.equals("deckImpact") || n.equals("wrongSeat")){
        s.missileHit=false;s.flightSeat=!n.equals("wrongSeat");l.occupied=true;
        CraftSessions.ACTIVE.put(s.player,s);CraftSessions.stops=0;
        for(int k=0;k<2;k++){
            if(n.equals("groundImpact"))CraftSessions.lostHull(l,s.shipId,s.ship);
            else CraftSessions.lostHull(l,s.shipId,s.ship,new Vec3(4,110,4));
        }
        if(s.missileHit!=s.flightSeat || CraftSessions.stops!=(s.flightSeat?1:0)
            || !CraftSessions.DEPARTING.isEmpty() || l.occupied==s.flightSeat)throw new AssertionError(n);
    }else if(n.equals("lateHit")){s.missileHit=false;CrashFlight.abandon(new ServerPlayer(),s,box);}
    else if(!n.equals("noPilotExit"))CrashFlight.record(new ServerPlayer(),s);
    if(n.equals("twice"))CrashFlight.record(new ServerPlayer(),s);
    int first=-1,attempt=-1;
    for(int i=1;i<=510;i++){
        l.t=i;box.minY=i<5?86:64;
        if(n.equals("unloaded"))l.loaded=false;
        if(i==4&&n.equals("pooled"))CrashLedger.pooled(s.shipId);
        if(n.equals("resume")&&i==80)l.occupied=false;
        if(n.equals("terrainReturns")&&i==100)l.ready=true;
        if(n.equals("restartAir")&&i==3||n.equals("restartBlast")&&i==16)l.store.restart();
        if(n.equals("retry"))l.ok=i>=77;
        if(n.equals("lateHit") && i==10){s.missileHit=true;CrashFlight.record(new ServerPlayer(),s);}
        CrashFlight.tick(l);
        if(l.impact>0&&first<0)first=i;
        if(l.deletes>0&&attempt<0)attempt=i;
    }
    int good=Set.of("pooled","passenger","wrongClaim","noHit","noPilotExit","wrongSeat").contains(n)?0:1;
    if(l.deletes!=good+(n.equals("retry")?1:0)||l.impact!=good||good==1&&attempt-first!=54
      ||(n.equals("missing")||n.equals("unloaded"))&&first!=400||n.equals("terrainReturns")&&first!=100
      ||n.equals("deckImpact")&&first!=1)
        throw new AssertionError(n+" first="+first+" delete="+attempt+" calls="+l.deletes);
    System.out.println("PASS "+n+" impact="+first+" delete="+attempt+" calls="+l.deletes);
 }
 }}
""",encoding='utf8')
 subprocess.run(['javac','-encoding','UTF-8','Sim.java','CraftSessions.java','CrashRules.java','CrashFlight.java','CrashLedger.java'],cwd=t,check=True)
 subprocess.run(['java','-cp','.','Sim'],cwd=t,check=True)