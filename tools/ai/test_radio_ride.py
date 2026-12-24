"""Run the ground pickup and actual roster split against a tiny stationary deck."""
import subprocess
from pathlib import Path
from tempfile import TemporaryDirectory

src = Path(__file__).resolve().parents[2] / "src/main/java/com/yourname/radaraddon/campaign"
ride = (src / "RadioRide.java").read_text(encoding="utf8")
ride = ride[ride.index("final class RadioRide"):]
for prefix in ["net.minecraft.server.level.", "net.minecraft.network.chat.", "com.yourname.radaraddon.compat.taov."]:
    ride = ride.replace(prefix, "")
roster = (src / "soldier/FriendGroup.java").read_text(encoding="utf8")
split = roster[roster.index("public static int splitPassengers"):].split("\n    }",1)[0]+"\n    }"
java = """
import java.util.*;
class Vec3 { double length(){return VsPhysics.speed;} }
class ServerPlayer {
 boolean isAlive(){return true;}
 void displayClientMessage(String text,boolean bar){}
}
class Component {static String literal(String s){return s;}}
class TaovFactionBridge {static String teamKey(ServerPlayer p){return "blue";}}
class ServerLevel {
 long now;
 long getGameTime(){return now;}
 Object getPlayerByUUID(UUID id){return new ServerPlayer();}
}
class FriendlyTank {
 String mode="auto",team="blue"; UUID owner=UUID.randomUUID();
 Object routed; int ship=1; ServerLevel level=new ServerLevel();
}
class RegionOrders {boolean urgent;static RegionOrders get(ServerLevel l){return new RegionOrders();}}
class FriendlyArmor {static void stop(FriendlyTank t){}}
class VsPhysics {
 static double speed;
 static Object loadedShipById(ServerLevel l,int id){return l;}
 static Vec3 worldPos(Object b){return new Vec3();}
 static Vec3 linearVelocity(Object b){return new Vec3();}
}
class CampaignIntel {static boolean inWorld(Vec3 v){return true;}}
class RegionSquads {static boolean eligibleForPickup(FriendlySoldier s,UUID id){return !s.riding;}}
class DeckSpot {
 static int count=2;
 static List<DeckSpot> find(FriendlyTank t,Object b){return Collections.nCopies(count,new DeckSpot());}
 Vec3 top(Object b){return new Vec3();}
 Vec3 normal(Object b){return new Vec3();}
 static Vec3 ground(ServerLevel l,Vec3 v,Vec3 n,FriendlySoldier s,boolean exit){return v;}
 boolean clear(ServerLevel l,Object b,FriendlySoldier s){return true;}
}
class DeckSeat {
 FriendlySoldier rider;
 static DeckSeat mount(ServerLevel l,int id,DeckSpot spot,FriendlySoldier s,Vec3 v){
  DeckSeat seat=new DeckSeat();seat.rider=s;s.riding=true;return seat;
 }
 Object getFirstPassenger(){return rider;}
 boolean isAlive(){return true;}
 boolean isVehicle(){return rider.riding;}
 boolean seated(){return rider.riding;}
 boolean descending(){return false;}
 void renew(){}
 void release(){rider.riding=false;}
}
enum SoldierKind {LMG,OTHER}
class FriendlySoldier { boolean smokeReserved;
 UUID id=UUID.randomUUID();boolean riding;int squad=1;double dist;
 UUID getUUID(){return id;}int squad(){return squad;}
 double getX(){return 0;}double getZ(){return 0;}
 boolean isAlive(){return true;}boolean isPassenger(){return riding;}
 Vec3 position(){return new Vec3();}double distanceToSqr(Vec3 v){return dist;}
 void meetTransport(Vec3 v,long t){}
 void resetOrder(boolean b){} FriendlySoldier getNavigation(){return this;} void stop(){}
 SoldierKind kind(){return SoldierKind.OTHER;}
}
class FriendRules {
 static int nextSquadId(){return 2;}
 static int slot(boolean[] q,boolean lmg){for(int i=0;i<q.length;i++)if(!q[i])return i;throw new AssertionError();}
}
class SoldierSquad {
 int size,id; SoldierSquad mind=this;
 SoldierSquad(int n,int a,int b,double x,double z){id=n;}
 void recompose(List<SoldierSquad> from,long t){}
 void retainMembers(Set<UUID> ids){}
}
class FriendGroup {
 static final int SQUAD=5;
 static Map<ServerLevel,Map<UUID,List<FriendlySoldier[]>>> SLOTS=new HashMap<>();
 static Map<FriendlySoldier[],SoldierSquad> SQUADS=new HashMap<>();
 static boolean[] taken(FriendlySoldier[] q){
  boolean[] t=new boolean[q.length];for(int i=0;i<q.length;i++)t[i]=q[i]!=null;return t;
 }
 static void place(FriendlySoldier s,FriendlySoldier[] q,int m){q[m]=s;s.squad=SQUADS.get(q).id;}
 static void refreshOrder(ServerLevel level,UUID id){}
""" + split + """
 public static void main(String[] args){
  for(int count:new int[]{0,2,5}){
   DeckSpot.count=count;FriendlyTank tank=new FriendlyTank();
   var groups=new ArrayList<FriendlySoldier[]>();var first=new FriendlySoldier[5];
   Arrays.setAll(first,i->new FriendlySoldier());groups.add(first);
   SLOTS.put(tank.level,Map.of(tank.owner,groups));SQUADS.put(first,new SoldierSquad(1,0,0,0,0));
   var people=List.copyOf(Arrays.asList(first));
   RadioRide ride=new RadioRide(tank);VsPhysics.speed=2;ride.board(people);ride.tick();
   assert ride.busy() && people.stream().noneMatch(s->s.riding);
   VsPhysics.speed=0;ride.tick();assert !ride.busy();
   assert people.stream().filter(s->s.riding).count()==count;
   assert groups.size()==(count==2?2:1);
   for(var s:people)assert s.squad==(count==2&&!s.riding?2:1);
   ride.unload(Set.of("F1"));VsPhysics.speed=2;ride.tick();
   assert people.stream().filter(s->s.riding).count()==count;
   VsPhysics.speed=0;ride.tick();ride.tick();assert ride.empty();
   assert people.stream().noneMatch(s->s.riding);
   people.get(0).dist=100;ride.board(List.of(people.get(0)));ride.tick();
   tank.level.now+=1201;ride.tick();assert ride.empty();
  }
  System.out.println("PASS ground stop, boarding, 0/2/5 seats, split, dismount, timeout");
 }
}
""" + ride
with TemporaryDirectory() as tmp:
    Path(tmp,"Ride.java").write_text(java,encoding="utf8")
    subprocess.run(["javac","-J-Xmx128m","-encoding","UTF-8","Ride.java"],cwd=tmp,check=True)
    subprocess.run(["java","-Xmx64m","-ea","FriendGroup"],cwd=tmp,check=True)
