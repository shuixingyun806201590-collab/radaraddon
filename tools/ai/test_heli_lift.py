"""Run the actual airlift dispatcher against a flat-world fixture, and verify the cabin in bundled NBT."""
from pathlib import Path
from tempfile import TemporaryDirectory
import subprocess
import jar_ai_blueprint as jab

root = Path(__file__).resolve().parents[2]
base = root / "src/main/java/com/yourname/radaraddon"
folder = root / "src/main/resources/data/radaraddon/ai_schematics"
_, blueprint = jab.read_nbt((folder / "default-ch53-lift.nbt").read_bytes())
assert blueprint["schematicsKey"][1]["name"][1] == "ch53-lift"
data = blueprint["schematicsContent"][1]
blocks, tags, palette = (data[k][1] for k in ("block_data", "saved_be_tags", "offset_palette"))
layout = {}
used = set()
for i in range(blocks["size"][1]):
    block = blocks[str(i)][1]
    pos = block["pos"][1]
    xyz = pos >> 38, (pos + 2048) % 4096 - 2048, ((pos >> 12) + 33554432) % 67108864 - 33554432
    layout[xyz] = palette[str(block["paletteId"][1])][1]["Name"][1]
    be = block["extraDataId"][1]
    if be >= 0:
        used.add(be)
        assert "element_" + str(be) in tags
assert len(used) == tags["count"][1]
for z in (-5,-2):
    assert layout[4,2,z] == 'radaraddon:rappel_anchor'
    assert (4,1,z) not in layout and (4,0,z) not in layout and (4,-1,z) not in layout
assert layout[0, 0, 5].endswith(":ai_flight")
for row in range(1, 7):
    assert (0, -1, -row) in layout
    for x in range(4):
        for y in range(2):
            assert (x, y, -row) not in layout
print("CH-53 lift: 6 clear rows,", len(layout), "blocks,", len(used), "unique block entities")

# Keep the actual imports out of the fixture. Stub only game services and deck entity motion.
lift = (base / "campaign/AirLift.java").read_text(encoding="utf8")
lift = lift[lift.index("final class AirLift"):]
taxi = (base / 'campaign/AirTaxi.java').read_text(encoding='utf8')
taxi = taxi[taxi.index('public final class AirTaxi'):].replace('public final class AirTaxi','final class AirTaxi')
lift=lift.replace("net.minecraft.server.level.ServerPlayer","ServerPlayer")
taxi=taxi.replace("(net.minecraft.world.entity.Entity)null","null")
assert "DeckSeat.mount(" not in taxi and "startRiding(" not in taxi
assert "lockCabin" not in (base/"crew/CrewEvents.java").read_text(encoding="utf8")
stub = """
import java.util.*;
import com.yourname.radaraddon.ai.tac.*;
import com.yourname.radaraddon.ai.coordination.*;
record BlockPos(int x,int y,int z){
 int getX(){return x;} int getY(){return y;} int getZ(){return z;}
 BlockPos north(int d){return offset(0,0,-d);}
 BlockPos offset(int a,int b,int c){return new BlockPos(x+a,y+b,z+c);}
 static BlockPos containing(double x,double y,double z){return new BlockPos((int)x,(int)y,(int)z);}
 static BlockPos containing(Vec3 v){return new BlockPos(0,0,0);}
}
class Vec3 {
 double x,y,z;
 Vec3(double x,double y,double z){this.x=x;this.y=y;this.z=z;}
 double distanceToSqr(Vec3 v){return Math.pow(x-v.x,2)+Math.pow(y-v.y,2)+Math.pow(z-v.z,2);}
 Vec3 add(Vec3 v){return new Vec3(x+v.x,y+v.y,z+v.z);}
 Vec3 scale(double n){return new Vec3(x*n,y*n,z*n);}
 static Vec3 atBottomCenterOf(BlockPos p){return new Vec3(p.x(),p.y(),p.z());}
}
class CompoundTag {
 Map<String,Object> tags=new HashMap<>();
 void put(String k,Object v){tags.put(k,v);}
 void putBoolean(String k,boolean v){put(k,v);}
 void putInt(String k,int v){put(k,v);}
 void putString(String k,String v){put(k,v);}
}
class ListTag extends ArrayList<CompoundTag>{}
class ServerLevel {
 ServerPlayer guest;
 List<ServerPlayer> players(){return guest==null?List.of(owner):List.of(owner,guest);}
 boolean uneven;

 long t; boolean water;
 ServerPlayer owner;ServerLevel getServer(){return this;}
 ServerLevel getPlayerList(){return this;}
 ServerPlayer getPlayer(UUID id){return owner;}
 String dimension(){return "main";}
 long getGameTime(){return t;}
 int getMinBuildHeight(){return -64;}
 int getHeight(int h,int x,int z){return uneven?(x&1)*4:0;}
 Object getEntity(UUID id){return RegionSquads.squad.stream().filter(s->s.id.equals(id)).findFirst().orElse(null);}
 ServerLevel getWorldBorder(){return this;}
 boolean isWithinBounds(BlockPos p){return true;}
 boolean noCollision(Object a,Object b){return true;}
 List<Object> getEntities(Object a,Object b,java.util.function.Predicate<Object> ok){return List.of();}
}
class VsPhysics {
 static Vec3 pointToLocal(Object b,Vec3 world,boolean f){return world;}
 static Object entityShip(ServerPlayer p){return p.l;}
 static Object loadedShipById(ServerLevel l,long id){return l;}
 static Object shipLevel(ServerLevel l,Object body){return l;}
 static long shipId(Object b){return 1;}
 static Object shipAt(ServerLevel l,BlockPos p){return l;}
 static Vec3 worldPos(Object b){return new Vec3(0,1,0);}
 static Vec3 pointToWorld(Object b,Vec3 v,boolean f){return v;}
}
class TaovAirFlightBridge {static BlockPos flightBlock(ServerLevel l,Object b){return new BlockPos(0,0,5);}}
class CrewSeats {static Vec3 stand(ServerLevel l,double x,double y,double z){return l.water?null:new Vec3(x,0,z);}}
class Heightmap {static class Types {static int MOTION_BLOCKING=0;}}
class CampaignIntel {static boolean inWorld(Vec3 v){return v!=null;}}
class CampaignChunks {static boolean loaded(ServerLevel l,BlockPos p){return true;}}
class LoadedBlocks {
 BlockPos pos;
 static LoadedBlocks state(ServerLevel l,BlockPos p){var s=new LoadedBlocks();s.pos=p;return s;}
 LoadedBlocks getCollisionShape(ServerLevel l,BlockPos p){return this;}
 boolean isEmpty(){return pos.y()>=0;}
}
class AirSupportSortie {
 static final int LOITER=1;
 UUID owner;String dim="main",blueprint="ch53-lift";long id=42,shipId=1,untilTick=10000;int state=1;
}
class AirSupportOps {
 static AirSupportSortie flight=new AirSupportSortie();
 static List<AirSupportSortie> all(){return List.of(flight);}
 static AirSupportSortie transport(ServerPlayer p){return p.getUUID().equals(flight.owner)?flight:null;}
}
class HeliDriver {static HeliPilot current;static HeliPilot pilot(long id){return current;}}
class MarchWindow {
 void begin(){}void finish(ServerLevel l){}void request(ServerLevel l,double x,double z){}
}
class Component {static String literal(String s){return s;}}
class LivingEntity {}
class ServerPlayer extends FriendlySoldier {
 ServerLevel l;boolean friend;
 ServerPlayer(ServerLevel level){l=level;}
 double x=5,y;boolean ground=true; boolean onGround(){return ground;}
 double getX(){return x;}double getY(){return 0;}double getZ(){return -1;}
 Vec3 position(){return new Vec3(x,y,-1);}
 boolean isAlive(){return true;}boolean isSpectator(){return false;}
 boolean isAlliedTo(ServerPlayer other){return other.friend;}
 ServerLevel serverLevel(){return l;}
 int ready,moved;
 void displayClientMessage(String s,boolean b){
  if(s.contains("绳降通道就绪"))ready++;
  if(s.contains("绳降不通"))moved++;
 }
}
class FriendlyArmor {static boolean riding(FriendlySoldier s){return false;}}
class RegionOrders {
 boolean urgent;
 static final RegionOrders INSTANCE=new RegionOrders();
 final RemoteCargo outside=new RemoteCargo();
 static RegionOrders get(ServerLevel l){return INSTANCE;}
 static RemoteCargo remoteGroups(ServerLevel l){return INSTANCE.outside;}
 void setDirty(){}
}
class RemoteCargo {
 boolean hasCargo(String key, UUID owner){return false;}
 boolean cancelLift(ServerLevel l, UUID owner, String key){throw new AssertionError("unexpected remote cargo");}
 String transport(ServerPlayer player,String key,String op,Set<String> groups,double x,double z,boolean append){
  throw new AssertionError("unexpected remote order");
 }
}
class FriendGroup{static int split;static int splitPassengers(ServerLevel l,UUID owner,Set<UUID> ids){split=ids.size();return 1;}}
class FriendlySoldier extends LivingEntity {
 UUID commander=AirSupportOps.flight.owner;
 UUID owner(){return commander;}
 boolean alive=true;
 boolean isAlive(){return alive;}
 boolean busyTransport(){return false;}
 Vec3 position(){return new Vec3(0,0,0);}
 UUID id=UUID.randomUUID();boolean riding;
 UUID getUUID(){return id;}
 double getX(){return 0;} double getZ(){return 0;}
 double range;
 double distanceToSqr(Object a){return range;}
 void meetTransport(Vec3 p,long t){}
 boolean isPassenger(){return riding;}
 void march(Vec3 p,long t,boolean b){}
}
class RegionSquads {
 static List<FriendlySoldier> squad=new ArrayList<>();
 static boolean eligibleForPickup(FriendlySoldier s,UUID owner){return !s.riding;}
 static List<FriendlySoldier> manifest(ServerLevel l,UUID owner,Set<String> keys){
  return keys.contains("F1")?squad.stream().filter(s->!s.riding).toList():List.of();
 }
 static List<FriendlySoldier> passengers(ServerLevel l,UUID owner,Set<String> keys,Vec3 near){
  return squad.stream().filter(s->!s.riding).limit(keys.isEmpty()?6:keys.contains("F1")?2:0).toList();
 }
 static List<FriendlySoldier> members(ServerLevel l,Participant p){return squad;}
}
enum Direction {EAST}
record DeckSpot(BlockPos p,Direction dir) {
 BlockPos base(){return p;}
 Vec3 top(Object b){return new Vec3(0,2,p.z());}
 Vec3 normal(Object b){return new Vec3(1,0,0);}
 static Object space(Vec3 p){return null;}
}
class CabinRopes {
 static boolean down,broken,playerOnLine;
 static Vec3 stepSurface(ServerLevel l,Vec3 p){return null;}
 static void reconcile(ServerLevel l,Object ship,long id,Map<UUID,DeckSeat> riders){
  for(var seat:DeckSeat.all)if(seat.isAlive() && seat.l==l)riders.put(seat.s.id,seat);
 }
 static boolean descending(ServerLevel l,Object b,BlockPos p,ServerPlayer who){return playerOnLine;}
 static void deploy(ServerLevel l,Object b,BlockPos p,boolean value){down=value;}
 static BlockPos anchor(BlockPos p,int lane){return p.offset(4,2,lane==0?-2:-5);}
 static BlockPos line(ServerLevel l,Object b,BlockPos p){return down?p:null;}
 static Vec3 feet(ServerLevel l,BlockPos p,LivingEntity e){return broken || p==null?null:new Vec3(0,0,0);}
}
class DeckSeat {
 long slide=-1;
 boolean onLine(){return slide>=0;}
 Object getFirstPassenger(){return s;}
 int lane(BlockPos origin){return all.indexOf(this)<3?0:1;}
 void rappel(BlockPos p,long t){slide=t;}
 static List<DeckSeat> all=new ArrayList<>();
 DeckSpot spot;
 boolean occupies(DeckSpot p){return p.equals(spot);}
 FriendlySoldier s;long start;ServerLevel l;boolean dropping;
 static DeckSeat boardCabin(ServerLevel l,long id,DeckSpot spot,FriendlySoldier s,Vec3 at){
  var seat=new DeckSeat();seat.spot=spot;seat.l=l;seat.start=l.t;seat.s=s;s.riding=true;all.add(seat);return seat;
 }
 boolean isAlive(){return s.riding;} boolean isVehicle(){return s.riding;}
 boolean seated(){return l.t-start>=24;}
 boolean descending(){return dropping;}
 void release(){dropping=true;}
 void renew(){}
}
class HeliPilot {
 boolean landed,carrying;
 AirTaxi taxi;HeliOrder order;
 boolean transport(){return true;}
 void assign(HeliOrder next){order=next;}
 boolean settled(long id){return landed;}
 void occupied(boolean v){carrying=v;}
}
"""
# Exercise the actual wheel's compact argument indexing, including the new submenu.
import re
wheel = (base / "client/RadioWheelOverlay.java").read_text(encoding="utf8")
indexer = wheel[wheel.index("private static byte natoByteAt("):]
indexer = indexer[:indexer.index("\n    }")+6]
keys = sorted(set(re.findall("KIND_[A-Z_]+", indexer)) | {"KIND_LIFT"})
choices = re.findall(r'addNato\("[^"]+",KIND_LIFT,\(byte\)(\d)\)',wheel)
assert choices == ["0","1","4"]
stub += "class WheelProbe {\n" + "".join(f"static final int {k}={i};\n" for i,k in enumerate(keys))
stub += "static List<Integer> kinds=Collections.nCopies(3,KIND_LIFT);static List<Byte> natoBytes=List.of("
stub += ",".join("(byte)"+i for i in choices) + ");\n" + indexer
stub += "static void verify(){assert natoByteAt(0)==0 && natoByteAt(1)==1 && natoByteAt(2)==4;}}\n"
probe = """
public class LiftProbe {
 static Participant squad=new Participant("F1",UUID.randomUUID(),-1,Participant.FOOT,0,0,8,true,true);
 static HeliOrder order(long id,int z){return new HeliOrder(id,new TacV(0,0,z),"trip",0,1,0,Double.NaN,26,999);}
 public static void main(String[] args){
  WheelProbe.verify();
  for(int mode=0;mode<3;mode++){
   boolean cancel=mode==1;
   CabinRopes.broken=mode==2;
   AirLift trip=new AirLift(1);ServerLevel l=new ServerLevel();HeliPilot p=new HeliPilot();
   RegionSquads.squad.clear();DeckSeat.all.clear();
   for(int i=0;i<8;i++)RegionSquads.squad.add(new FriendlySoldier());
   var selected=List.of(squad);var booked=new HashSet<UUID>();
   HeliOrder job=order(41,500);
   var first=trip.update(l,p,job,TacV.ZERO,selected,booked,false);
   assert first.landing() && booked.size()==6 && !p.carrying;
   l.t=5;p.landed=true;booked.clear();
   trip.update(l,p,job,TacV.ZERO,selected,booked,false);
   assert DeckSeat.all.size()==6 && p.carrying;
   l.t=10;
   assert trip.update(l,p,job,TacV.ZERO,selected,new HashSet<>(),false).point().z<2;
   l.t=35;trip.update(l,p,job,TacV.ZERO,selected,new HashSet<>(),false);
   l.t=40;p.landed=false;
   assert trip.update(l,p,job,TacV.ZERO,selected,new HashSet<>(),false).point().z==500;
   assert DeckSeat.all.stream().noneMatch(DeckSeat::descending);
   if(cancel)job=order(-4,201);
   l.water=true;l.t=45;
   assert !trip.update(l,p,job,job.point(),selected,new HashSet<>(),cancel).landing();
   l.water=false;l.t=60;
   var pad=trip.update(l,p,job,job.point(),selected,new HashSet<>(),cancel);
   assert pad.landing();
   p.landed=true;l.t=65;
   trip.update(l,p,job,pad.point().flat(),selected,new HashSet<>(),cancel);
   if(cancel)assert DeckSeat.all.stream().allMatch(DeckSeat::descending);
   else{
    assert CabinRopes.down && pad.landingY()>15;
    l.t=80;trip.update(l,p,job,pad.point().flat(),selected,new HashSet<>(),false);
    if(mode==0){
     for(int i=0;i<6;i++)assert DeckSeat.all.get(i).slide==80+(i%3)*24;
    }else{
     l.t=110;trip.update(l,p,job,pad.point().flat(),selected,new HashSet<>(),false);
     assert !CabinRopes.down;
     l.t=120;
     assert trip.update(l,p,job,pad.point().flat(),selected,new HashSet<>(),false).landingY()<6;
     assert DeckSeat.all.stream().allMatch(DeckSeat::descending);
    }
   }
   for(var seat:DeckSeat.all)seat.s.riding=false;
   l.t=160;trip.update(l,p,job,pad.point().flat(),selected,new HashSet<>(),cancel);
   assert !p.carrying && !trip.busy() && !CabinRopes.down;
  }
  ServerLevel l=new ServerLevel();
  var owner=new ServerPlayer(l);l.owner=owner;var stranger=new ServerPlayer(l);
  AirSupportOps.flight.owner=owner.id;
  assert AirTaxi.command(stranger,0,0,0).startsWith("§e");
  for(int mode=0;mode<5;mode++){
   var p=new HeliPilot();HeliDriver.current=p;
   RegionSquads.squad.clear();DeckSeat.all.clear();
   if(mode>0)for(int i=0;i<8;i++)RegionSquads.squad.add(new FriendlySoldier());
   if(mode>0)RegionSquads.squad.get(0).range=200;
   l.t=10;owner.x=5;owner.y=0;owner.ground=true;
   assert AirTaxi.land(owner,Double.NaN,0,"").startsWith("§e");
   assert AirTaxi.land(owner,0,52,"").startsWith("§a");
   p.taxi.tick(l,l,p);
   assert p.order.landing() && p.order.point().z==52.5 && p.order.landingY()<2;
   p.landed=true;
   for(int i=0;i<30;i++){l.t++;p.taxi.tick(l,l,p);}
   assert !owner.riding && !p.carrying && DeckSeat.all.isEmpty();
   assert AirTaxi.command(owner,2,0,0).startsWith("§e");
   // Underneath, on the roof, just outside the lip and jumping through the opening.
   for(int i=0;i<80;i++){
    owner.x=i<40?1:3.9;owner.y=i<20?-.55:i<40?3:0;
    if(i>=60){owner.x=1;owner.ground=false;}
    l.t++;p.taxi.tick(l,l,p);
   }
   assert !p.carrying && DeckSeat.all.isEmpty() && p.order.landingY()<2;
   owner.ground=true;owner.x=1;
   for(int i=0;i<12;i++){l.t++;p.taxi.tick(l,l,p);}
   assert !owner.riding && p.carrying;
   if(mode>0){
    assert DeckSeat.all.size()==5;
    if(mode==4){
     owner.x=8;
     for(int i=0;i<14;i++){l.t++;p.taxi.tick(l,l,p);}
     assert p.order.landingY()<2 && DeckSeat.all.stream().allMatch(DeckSeat::descending);
     continue;
    }
    for(int i=0;i<40;i++){l.t++;p.taxi.tick(l,l,p);}
    assert p.order.landingY()<2;
    if(mode!=3)RegionSquads.squad.get(0).range=0;
    for(int i=0;i<(mode==3?402:35);i++){l.t++;p.taxi.tick(l,l,p);}
    assert DeckSeat.all.size()==(mode==3?5:6);
    assert DeckSeat.all.stream().map(seat->seat.spot).distinct().count()==DeckSeat.all.size();
    assert DeckSeat.all.stream().noneMatch(DeckSeat::descending);
   }
   assert !owner.riding && p.order.landingY()>17;
   assert AirTaxi.command(owner,4,0,0).startsWith("§e");
   p.landed=false;l.t=600;
   assert AirTaxi.land(owner,1,36,"").startsWith("§a");
   p.taxi.tick(l,l,p);assert p.order.point().z==36.5 && p.order.landingY()<2;
   p.landed=true;l.t++;p.taxi.tick(l,l,p);
   assert DeckSeat.all.stream().allMatch(DeckSeat::descending);
   for(var seat:DeckSeat.all)seat.s.riding=false;
   for(int i=0;i<60;i++){l.t++;p.taxi.tick(l,l,p);}
   assert !owner.riding && p.order.landingY()<2;
   owner.x=7;
   for(int i=0;i<30;i++){l.t++;p.taxi.tick(l,l,p);}
   assert !p.carrying && p.order.landingY()<2;
   assert AirTaxi.command(owner,4,0,0).startsWith("§a") && p.taxi==null;
  }
  {
   l=new ServerLevel();owner=new ServerPlayer(l);l.owner=owner;owner.x=20;
   var trip=AirSupportOps.flight;trip.owner=owner.id;trip.untilTick=10000;
   var taxi=new HeliPilot();HeliDriver.current=taxi;
   DeckSeat.all.clear();RegionSquads.squad.clear();
   for(int i=0;i<8;i++)RegionSquads.squad.add(new FriendlySoldier());
   assert AirTaxi.dispatch(owner,trip,"embark",0,0,Set.of("F1"),false).startsWith("§a");
   taxi.landed=true;
   for(int n=0;n<40;n++){l.t++;taxi.taxi.tick(l,l,taxi);}
   assert FriendGroup.split==6 && DeckSeat.all.size()==6 && taxi.carrying;
  }
  // The ground commander stays at base. Carry six, six and three; do not reselect a late spawn.
  l=new ServerLevel();owner=new ServerPlayer(l);l.owner=owner;owner.x=20;
  var flight=AirSupportOps.flight;flight.owner=owner.id;
  var p=new HeliPilot();HeliDriver.current=p;
  DeckSeat.all.clear();RegionSquads.squad.clear();
  for(int i=0;i<15;i++)RegionSquads.squad.add(new FriendlySoldier());
  assert AirTaxi.dispatch(owner,flight,"unload",1,36,Set.of("F1"),false).startsWith("§a");
  RegionSquads.squad.add(new FriendlySoldier());
  flight.untilTick=10;
  p.landed=true;
  for(int count:new int[]{6,6,3}){
   int old=DeckSeat.all.size();
   for(int n=0;n<40;n++){l.t++;p.taxi.tick(l,l,p);}
   assert DeckSeat.all.size()==old+count && p.carrying && p.order.point().z==36.5;
   assert AirTaxi.extending(flight);
   assert AirTaxi.dispatch(owner,flight,"board",0,0,Set.of("F1"),false).startsWith("§e");
   l.guest=new ServerPlayer(l);l.guest.x=1;
   for(var seat:DeckSeat.all){assert seat.dropping;seat.s.riding=false;}
   for(int n=0;n<30;n++){l.t++;p.taxi.tick(l,l,p);}
   assert p.carrying && p.order.point().z==36.5;
   l.guest=null;
   for(int n=0;n<20;n++){l.t++;p.taxi.tick(l,l,p);}
  }
  assert !AirTaxi.extending(flight) && !p.carrying;
  l.t++;p.taxi.tick(l,l,p);assert p.taxi==null;
  flight.untilTick=10000;
  // Right-click movement never sets landing height. Shift-U waits until the move completes.
  p.landed=false;
  assert AirTaxi.dispatch(owner,flight,"advance",0,12,Set.of(),false).startsWith("§a");
  assert AirTaxi.dispatch(owner,flight,"unload",0,44,Set.of(),true).startsWith("§a");
  for(int n=0;n<20;n++){l.t++;p.taxi.tick(l,l,p);}
  assert !p.order.landing() && p.order.point().z==12;
  p.landed=true;l.t++;p.taxi.tick(l,l,p);p.landed=false;
  for(int n=0;n<10;n++){l.t++;p.taxi.tick(l,l,p);}
  assert p.order.landing() && p.order.point().z==44.5;
  // Boarding without a destination waits in hover. Uneven ground at destination uses the real ropes.
  RegionSquads.squad.clear();DeckSeat.all.clear();RegionSquads.squad.add(new FriendlySoldier());
  assert AirTaxi.dispatch(owner,flight,"board",0,0,Set.of("F1"),false).startsWith("§a");
  p.landed=true;
  for(int n=0;n<40;n++){l.t++;p.taxi.tick(l,l,p);}
  assert DeckSeat.all.size()==1 && p.order.landingY()>17;
  assert AirTaxi.dispatch(owner,flight,"unload",0,24,Set.of(),false).startsWith("§a");
  l.uneven=true;CabinRopes.broken=false;
  for(int n=0;n<55;n++){l.t++;p.taxi.tick(l,l,p);}
  assert CabinRopes.down && DeckSeat.all.get(0).onLine() && p.order.point().z==24.5;
  DeckSeat.all.get(0).s.riding=false;
  CabinRopes.playerOnLine=true;
  for(int n=0;n<25;n++){l.t++;p.taxi.tick(l,l,p);}
  assert CabinRopes.down;
  CabinRopes.playerOnLine=false;
  for(int n=0;n<25;n++){l.t++;p.taxi.tick(l,l,p);}
  assert !CabinRopes.down;
  // Player walks off during a failed rope attempt. All four riders must still be delivered.
  l.uneven=false;CabinRopes.broken=true;DeckSeat.all.clear();RegionSquads.squad.clear();
  int announcements=owner.ready;
  for(int i=0;i<4;i++)RegionSquads.squad.add(new FriendlySoldier());
  assert AirTaxi.land(owner,0,3,"").startsWith("§a");
  owner.x=1;
  for(int i=0;i<60;i++){l.t++;p.taxi.tick(l,l,p);}
  assert DeckSeat.all.size()==4 && p.carrying;
  assert AirTaxi.land(owner,0,30,"").startsWith("§a");
  l.uneven=true;
  for(int i=0;i<48;i++){l.t++;p.taxi.tick(l,l,p);}
  owner.x=20;
  for(int i=0;i<75;i++){l.t++;p.taxi.tick(l,l,p);}
  assert owner.ready==announcements && owner.moved==1 && !CabinRopes.down && p.carrying;
  l.uneven=false;
  for(int i=0;i<18;i++){l.t++;p.taxi.tick(l,l,p);}
  assert p.order.landingY()<3 && DeckSeat.all.stream().allMatch(DeckSeat::descending);
  for(int i=0;i<3;i++)DeckSeat.all.get(i).s.riding=false;
  for(int i=0;i<35;i++){l.t++;p.taxi.tick(l,l,p);}
  assert p.carrying && AirTaxi.extending(flight);
  DeckSeat.all.get(3).s.riding=false;
  for(int i=0;i<25;i++){l.t++;p.taxi.tick(l,l,p);}
  assert !p.carrying && owner.moved==1;
  System.out.println("PASS bad ropes -> dry pad, player leaves before four riders, no false ready or early completion");
  l.uneven=false;l.water=true;p.landed=false;
  assert AirTaxi.land(owner,0,12,"").startsWith("§a");
  for(int n=0;n<660;n++){l.t++;p.taxi.tick(l,l,p);}
  CompoundTag row=new CompoundTag();p.taxi.describe(row);
  assert row.tags.get("state").toString().startsWith("扩搜");
  assert !p.order.landing();
  l.water=false;
  for(int n=0;n<6;n++){l.t++;p.taxi.tick(l,l,p);}
  assert p.order.landing() && p.order.point().sub(new TacV(0,0,12)).flat().len()>80;
  System.out.println("PASS idle commander 6+6+3, guest exit and overtime, move + queued U, board, rope, expansion");
  System.out.println("PASS direct landing, walk-in deck contact only, no player mounts, abort on exit, AI seats, hover, RTS landing and disembark");
  System.out.println("PASS capacity, boarding hold, transport, wet pad rejection, unload, cancellation");
 }
}
"""
with TemporaryDirectory() as tmp:
    java = Path(tmp) / "LiftProbe.java"
    shuttle=(base/'campaign/ShuttleOrder.java').read_text(encoding='utf8')
    java.write_text(stub + shuttle[shuttle.index("record ShuttleOrder"):] + lift + taxi + probe, encoding="utf8")
    deps = [str(base / ("ai/tac/" + f + ".java")) for f in ("TacV", "HeliOrder")]
    deps.append(str(base / "ai/coordination/Participant.java"))
    subprocess.run(["javac", "-encoding", "UTF-8", "-proc:none", "-d", tmp, *deps, str(java)], check=True)
    subprocess.run(["java", "-ea", "-cp", tmp, "LiftProbe"], check=True)
