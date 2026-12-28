"""Run python -B tools/ai/factory07/AirliftChecks.py <scratch>.
Use the production selector, reservations, return settlement method and unit NBT.
World/ship/warehouse fixtures supply independent inventories without a game.
"""
from pathlib import Path
import sys
import tempfile
import subprocess

root = Path(__file__).resolve().parents[3]
pkg = 'com.yourname.radaraddon.logistics'
src = root/'src/main/java'/pkg.replace('.', '/')
scratch = Path(sys.argv[1]).resolve()
scratch.mkdir(parents=True, exist_ok=True)
settle = (src/'Supplies.java').read_text(encoding='utf-8')
start = settle.index('    static boolean settleDeparture(')
end = settle.index('\n    }', start) + 6
stubs = {
    'net.minecraft.world.phys.Vec3': """
public class Vec3 {
 public final double x,y,z;
 public static final Vec3 ZERO=new Vec3(0,0,0);
 public Vec3(double a,double b,double c){x=a;y=b;z=c;}
 public double lengthSqr(){return x*x+y*y+z*z;}
 public double distanceToSqr(Vec3 p){return new Vec3(x-p.x,y-p.y,z-p.z).lengthSqr();}
}""",
    'net.minecraft.nbt.CompoundTag': """
public class CompoundTag extends HashMap<String,Object> {
 public CompoundTag copy(){var other=new CompoundTag();other.putAll(this);return other;}
 public Set<String> getAllKeys(){return keySet();}
 public List<?> getList(String k,int n){return (List<?>)get(k);}
 public boolean contains(String k){return containsKey(k);}
 public void putUUID(String k,UUID id){put(k,id);}
 public UUID getUUID(String k){return (UUID)get(k);}
 public boolean hasUUID(String k){return get(k) instanceof UUID;}
 public void putInt(String k,int n){put(k,n);}
 public int getInt(String k){return (int)getOrDefault(k,0);}
 public void putDouble(String k,double n){put(k,n);}
 public double getDouble(String k){return (double)getOrDefault(k,0d);}
 public void putLong(String k,long n){put(k,n);}
 public long getLong(String k){return (long)getOrDefault(k,0L);}
 public void putString(String k,String s){put(k,s);}
 public String getString(String k){return (String)getOrDefault(k,"");}
 public void putBoolean(String k,boolean v){put(k,v);}
 public boolean getBoolean(String k){return Boolean.TRUE.equals(get(k));}
 public CompoundTag getCompound(String k){return (CompoundTag)getOrDefault(k,new CompoundTag());}
}""",
    'net.minecraft.server.level.ServerLevel': """
public class ServerLevel {
 public boolean live=true,thread=true;
 public ServerLevel getServer(){return this;}
 public boolean isSameThread(){return thread;}
}""",
    'net.minecraft.server.level.ServerPlayer': """
public class ServerPlayer {
 public UUID owner=UUID.randomUUID();
 public boolean spectator;
 public ServerLevel level=new ServerLevel();
 public boolean isSpectator(){return spectator;}
 public boolean isAlive(){return true;}
 public UUID getUUID(){return owner;}
 public ServerLevel serverLevel(){return level;}
 public Vec3 position(){return Vec3.ZERO;}
}""",
    'com.yourname.radaraddon.campaign.soldier.SquadTemplate': """
public record SquadTemplate(int size){
 public static SquadTemplate common(int i){return new SquadTemplate(i==3?3:5);}
}""",
    pkg+'.Check': """
import static com.yourname.radaraddon.logistics.SupplyRules.*;
class Supplies {
""" + settle[start:end] + """
}
class FastCd {long deadline(long d,int n){return d;}}
class SupplyBook {
 static final SupplyBook b=new SupplyBook();
 final Map<UUID,SupplyPost> posts=new LinkedHashMap<>();
 static SupplyBook get(ServerLevel l){return b;}
 boolean locked;
 boolean locked(){return locked;}
 void setDirty(){}
}
class PostSites {
 static boolean live(ServerLevel l){return l.live;}
 static boolean carrierReady(ServerLevel l,SupplyPost p,boolean ground){return p.shipPresent && (!ground || p.barracks!=null);}
}
class SupplyPost {
 final UUID id=UUID.randomUUID(),owner;
 final Map<UUID,SupplyUnit> pool=new LinkedHashMap<>();
 boolean online=true,field,ship,shipPresent=true,runway=true;
 Object barracks=this;
 Vec3 pos;
 int fuel;
 SupplyPost(UUID owner,double x){
    this.owner=owner;pos=new Vec3(x,0,0);SupplyBook.b.posts.put(id,this);
 }
 boolean sea(){return ship;}
 boolean rearReady(){return barracks!=null || ship;}
 boolean airfield(){return runway;}
 boolean online(){return online;}
 Vec3 world(ServerLevel l){return pos;}
 SupplyUnit add(String name){
    var u=new SupplyUnit(name,false);pool.put(u.id,u);return u;
 }
 boolean pay(Map<String,Integer> debt){
    if(!debt.equals(Map.of(FUEL,1)) || fuel<=0)return false;
    fuel--;return true;
 }
}
public class Check {
 static int tests;
 static void ok(boolean b){tests++;if(!b)throw new AssertionError(tests);}
 public static void main(String[] args){
    var p=new ServerPlayer();
    var book=SupplyBook.b;
    var alien=new SupplyPost(UUID.randomUUID(),1);
    var gone=new SupplyPost(p.owner,2);
    var hull=new SupplyPost(p.owner,3);
    var fob=new SupplyPost(p.owner,5);
    var rear=new SupplyPost(p.owner,10);
    alien.add("n90m");gone.add("n90m");gone.online=false;
    hull.ship=true;hull.shipPresent=false;hull.add("n90m");
    fob.field=true;
    var truck=fob.add("n90m");
    ok(RadioStock.nearest(p,"n90m")==fob);
    truck.roster.putBoolean("lost",true);
    ok(RadioStock.nearest(p,"n90m")==null);
    truck.roster.remove("lost");truck.roster.putUUID("lease",UUID.randomUUID());
    ok(RadioStock.counts(p)[5]==0);
    truck.roster.remove("lease");
    hull.shipPresent=true;
    ok(RadioStock.nearest(p,"n90m")==hull);
    hull.barracks=null;
    ok(RadioStock.nearest(p,"n90m")==fob);
    ok(AirliftStock.reserve(p,true).refusal().contains("IL-76") && truck.parked());
    var plane=rear.add("il76");
    rear.runway=false;
    ok(AirliftStock.reserve(p,true).load()==null && plane.parked() && truck.parked());
    rear.runway=true;
    for(String key:List.of("attack","fighter","rseji","ch53"))rear.add(key);
    var squad=fob.add("squad");
    ok(Arrays.equals(RadioStock.counts(p),new int[]{1,1,1,1,1,1,1}));
    for(String key:List.of("attack","fighter","rseji","ch53","infantry","n90m","il76"))ok(RadioStock.count(p,key)==1);
    p.spectator=true;ok(AirliftStock.reserve(p,true).load()==null);p.spectator=false;
    p.level.thread=false;ok(RadioStock.count(p,"n90m")==0);p.level.thread=true;
    book.locked=true;ok(AirliftStock.reserve(p,false).load()==null);book.locked=false;
    var troops=AirliftStock.reserve(p,false).load();
    ok(troops.personnel()==5);
    squad.roster.putInt("squadLot",3);ok(troops.personnel()==3);
    squad.roster.put("resting",List.of(1,2));ok(troops.personnel()==2);
    ok(!squad.parked() && plane.parked() && AirliftStock.reserve(p,false).load()==null);
    troops.finish(false,false,0);ok(squad.parked()&&!troops.takeOff());
    troops=AirliftStock.reserve(p,false).load();
    ok(troops.takeOff()&&!troops.takeOff()&&!fob.pool.containsKey(squad.id));
    troops.finish(false,false,0);ok(RadioStock.count(p,"infantry")==0);
    var order=AirliftStock.reserve(p,true).load();
    ok(!truck.parked()&&!plane.parked()&&AirliftStock.reserve(p,true).load()==null);
    ok(!order.consume()&&new SupplyUnit(truck.save()).parked()&&new SupplyUnit(plane.save()).parked());
    order.finish(false,false,10);ok(truck.parked()&&plane.parked());
    order=AirliftStock.reserve(p,true).load();
    ok(order.takeOff()&&!order.takeOff());
    var reload=new SupplyUnit(plane.save());
    ok(reload.state.equals("WAIT_STOCK")&&reload.roster.getCompound("returnCost").getInt(FUEL)==1);
    order.finish(false,false,20);
    ok(truck.parked()&&plane.state.equals("WAIT_STOCK")&&!order.consume());
    rear.fuel=2;ok(Supplies.settleDeparture(rear,plane,21));
    ok(!Supplies.settleDeparture(rear,plane,22)&&rear.fuel==1);
    plane.state="PARK";
    order=AirliftStock.reserve(p,true).load();
    ok(order.takeOff());order.finish(false,true,30);
    ok(!truck.parked()&&plane.state.equals("REARM")&&plane.readyAt==3630&&rear.fuel==0);
    order.finish(true,false,31);
    ok(order.consume()&&!order.consume()&&!fob.pool.containsKey(truck.id));
    order.cancelCargo();ok(RadioStock.count(p,"n90m")==0);
    plane.state="PARK";var replacement=fob.add("n90m");
    order=AirliftStock.reserve(p,true).load();ok(order.takeOff());
    order.finish(true,false,42);
    ok(!rear.pool.containsKey(plane.id)&&!fob.pool.containsKey(replacement.id));
    System.out.println("AirliftChecks PASS "+tests);
 }
}"""
}
with tempfile.TemporaryDirectory(dir=scratch) as folder:
    work=Path(folder)
    files=[src/(n+'.java') for n in ('SupplyRules','SupplyUnit','RadioStock','AirliftStock')]
    for name,code in stubs.items():
        f=work/(name.split('.')[-1]+'.java')
        f.write_text('package '+name.rsplit('.',1)[0]+';\nimport java.util.*;\n'
                     'import net.minecraft.server.level.*;import net.minecraft.world.phys.Vec3;\n'
                     +code, encoding='utf-8')
        files.append(f)
    subprocess.run(['javac','-J-Xmx128m','-J-XX:ActiveProcessorCount=1','-proc:none','-encoding','UTF-8',
                    '-d',folder,*files],cwd=work,check=True)
    subprocess.run(['java','-Xmx64m','-XX:ActiveProcessorCount=1','-cp',folder,pkg+'.Check'],cwd=work,check=True)
