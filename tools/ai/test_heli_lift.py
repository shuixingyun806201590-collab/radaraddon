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
stub = """
import java.util.*;
import com.yourname.radaraddon.ai.tac.*;
import com.yourname.radaraddon.ai.coordination.*;
record BlockPos(int x,int y,int z){
 BlockPos north(int d){return offset(0,0,-d);}
 BlockPos offset(int a,int b,int c){return new BlockPos(x+a,y+b,z+c);}
 static BlockPos containing(Vec3 v){return new BlockPos(0,0,0);}
}
class Vec3 {
 double x,y,z;
 Vec3(double x,double y,double z){this.x=x;this.y=y;this.z=z;}
 Vec3 add(Vec3 v){return new Vec3(x+v.x,y+v.y,z+v.z);}
 Vec3 scale(double n){return new Vec3(x*n,y*n,z*n);}
 static Vec3 atBottomCenterOf(BlockPos p){return new Vec3(p.x(),p.y(),p.z());}
}
class ServerLevel {
 long t; boolean water;
 long getGameTime(){return t;}
 int getMinBuildHeight(){return -64;}
 int getHeight(int h,int x,int z){return 0;}
 Object getEntity(UUID id){return RegionSquads.squad.stream().filter(s->s.id.equals(id)).findFirst().orElse(null);}
 ServerLevel getWorldBorder(){return this;}
 boolean isWithinBounds(BlockPos p){return true;}
 boolean noCollision(Object a,Object b){return true;}
 List<Object> getEntities(Object a,Object b,java.util.function.Predicate<Object> ok){return List.of();}
}
class VsPhysics {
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
class CampaignChunks {static boolean loaded(ServerLevel l,BlockPos p){return true;}}
class LoadedBlocks {
 BlockPos pos;
 static LoadedBlocks state(ServerLevel l,BlockPos p){var s=new LoadedBlocks();s.pos=p;return s;}
 LoadedBlocks getCollisionShape(ServerLevel l,BlockPos p){return this;}
 boolean isEmpty(){return pos.y()>=0;}
}
class LivingEntity {}
class FriendlySoldier extends LivingEntity {
 Vec3 position(){return new Vec3(0,0,0);}
 UUID id=UUID.randomUUID();boolean riding;
 UUID getUUID(){return id;}
 double getX(){return 0;} double getZ(){return 0;}
 double distanceToSqr(Object a){return 0;}
 boolean isPassenger(){return riding;}
 void march(Vec3 p,long t,boolean b){}
}
class RegionSquads {
 static List<FriendlySoldier> squad=new ArrayList<>();
 static List<FriendlySoldier> members(ServerLevel l,Participant p){return squad;}
}
enum Direction {EAST}
record DeckSpot(BlockPos p,Direction dir) {
 Vec3 top(Object b){return new Vec3(0,2,p.z());}
 Vec3 normal(Object b){return new Vec3(1,0,0);}
 static Object space(Vec3 p){return null;}
}
class DeckSeat {
 static List<DeckSeat> all=new ArrayList<>();
 FriendlySoldier s;long start;ServerLevel l;boolean dropping;
 static DeckSeat boardCabin(ServerLevel l,long id,DeckSpot spot,FriendlySoldier s,Vec3 at){
  var seat=new DeckSeat();seat.l=l;seat.start=l.t;seat.s=s;s.riding=true;all.add(seat);return seat;
 }
 boolean isAlive(){return s.riding;} boolean isVehicle(){return s.riding;}
 boolean seated(){return l.t-start>=24;}
 boolean descending(){return dropping;}
 void release(){dropping=true;}
 void renew(){}
}
class HeliPilot {
 boolean landed,carrying;
 boolean settled(long id){return landed;}
 void occupied(boolean v){carrying=v;}
}
"""
probe = """
public class LiftProbe {
 static Participant squad=new Participant("F1",UUID.randomUUID(),-1,Participant.FOOT,0,0,8,true,true);
 static HeliOrder order(long id,int z){return new HeliOrder(id,new TacV(0,0,z),"trip",0,1,0,Double.NaN,26,999);}
 public static void main(String[] args){
  for(boolean cancel:new boolean[]{false,true}){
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
   assert DeckSeat.all.stream().allMatch(DeckSeat::descending);
   for(var seat:DeckSeat.all)seat.s.riding=false;
   l.t=100;trip.update(l,p,job,pad.point().flat(),selected,new HashSet<>(),cancel);
   assert !p.carrying && !trip.busy();
  }
  System.out.println("PASS capacity, boarding hold, transport, wet pad rejection, unload, cancellation");
 }
}
"""
with TemporaryDirectory() as tmp:
    java = Path(tmp) / "LiftProbe.java"
    java.write_text(stub + lift + probe, encoding="utf8")
    deps = [str(base / ("ai/tac/" + f + ".java")) for f in ("TacV", "HeliOrder")]
    deps.append(str(base / "ai/coordination/Participant.java"))
    subprocess.run(["javac", "-encoding", "UTF-8", "-proc:none", "-d", tmp, *deps, str(java)], check=True)
    subprocess.run(["java", "-ea", "-cp", tmp, "LiftProbe"], check=True)
