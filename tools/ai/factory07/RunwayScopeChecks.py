"""Run real PostSites, SupplyPost, SupplyZone and SupplyRules with small Minecraft / VS fixtures.

python -B tools/ai/factory07/RunwayScopeChecks.py <scratch-directory>
"""
from pathlib import Path
import subprocess
import sys
import tempfile


SRC = Path(__file__).resolve().parents[3] / 'src/main/java/com/yourname/radaraddon/logistics'
PKG = 'com.yourname.radaraddon'
MC = 'net.minecraft'
SOURCES = {}


def fixture(package, name, body):
    SOURCES[name + '.java'] = f'package {package};\n' + """
import java.util.*;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.*;
import net.minecraft.world.level.Level;
import net.minecraft.nbt.*;
import net.minecraft.world.phys.Vec3;
""" + body


fixture(MC + '.core', 'BlockPos', """
public record BlockPos(int getX,int getY,int getZ) {
    public BlockPos offset(int x,int y,int z){return new BlockPos(getX+x,getY+y,getZ+z);}
    public BlockPos above(){return offset(0,1,0);}
    public double distSqr(BlockPos p){return Vec3.atCenterOf(this).distanceToSqr(Vec3.atCenterOf(p));}
    public long asLong(){return ((long)getX<<38)|((getZ&0x3ffffffL)<<12)|(getY&4095);}
    public static BlockPos of(long p){return new BlockPos((int)(p>>38),(int)(p<<52>>52),(int)(p<<26>>38));}
}
""")
fixture(MC + '.world.phys', 'Vec3', """
public class Vec3 {
    public final double x,y,z;
    public Vec3(double x,double y,double z){this.x=x;this.y=y;this.z=z;}
    public static Vec3 atCenterOf(BlockPos p){return new Vec3(p.getX()+.5,p.getY()+.5,p.getZ()+.5);}
    public static Vec3 atBottomCenterOf(BlockPos p){return new Vec3(p.getX()+.5,p.getY(),p.getZ()+.5);}
    public double lengthSqr(){return x*x+y*y+z*z;}
    public double distanceToSqr(Vec3 v){return (x-v.x)*(x-v.x)+(y-v.y)*(y-v.y)+(z-v.z)*(z-v.z);}
}
""")
fixture(MC + '.nbt', 'Tag', 'public interface Tag { int TAG_COMPOUND=10; }')
fixture(MC + '.nbt', 'ListTag', 'public class ListTag extends ArrayList<Tag> implements Tag {}')
fixture(MC + '.nbt', 'CompoundTag', """
public class CompoundTag extends HashMap<String,Object> implements Tag {
    public boolean contains(String k){return containsKey(k);}
    public boolean hasUUID(String k){return get(k) instanceof UUID;}
    public CompoundTag getCompound(String k){return (CompoundTag)get(k);}
    public ListTag getList(String k,int type){return (ListTag)get(k);}
    public Set<String> getAllKeys(){return keySet();}
""" + ''.join(f"""
    public void put{label}(String k,{kind} v){{put(k,v);}}
    public {kind} get{label}(String k){{return ({kind})get(k);}}
""" for label, kind in [('UUID','UUID'), ('Int','int'), ('Long','long'), ('LongArray','long[]'), ('Boolean','boolean')]) + '}')
fixture(MC + '.world.level', 'Level', """
public class Level {
    public static final Object OVERWORLD=new Object();
    public Object dimension(){return OVERWORLD;}
    public Map<BlockPos,Long> owners=new HashMap<>();
    public Set<Long> cold=new HashSet<>();
}
""")
fixture(MC + '.server.level', 'ServerLevel', """
public class ServerLevel extends Level {
    public BlockPos unloaded;
    public Map<BlockPos,Object> objects=new HashMap<>();
    public boolean hasChunkAt(BlockPos p){
        return unloaded==null||(p.getX()>>4)!=(unloaded.getX()>>4)||(p.getZ()>>4)!=(unloaded.getZ()>>4);
    }
    public boolean isOutsideBuildHeight(BlockPos p){return p.getY() < -64 || p.getY()>=320;}
    public long getGameTime(){return 0;}
    public ServerLevel getChunkSource(){return this;}
    public ServerLevel getChunkNow(int x,int z){
        if(unloaded!=null&&unloaded.getX()>>4==x&&unloaded.getZ()>>4==z)throw new AssertionError("read cold chunk");
        return this;
    }
    public Map<BlockPos,Object> getBlockEntities(){return objects;}
    public void removeBlock(BlockPos p,boolean b){throw new AssertionError();}
    public ServerLevel getBlockState(BlockPos p){throw new AssertionError();}
    public boolean is(Object block){throw new AssertionError();}
}
""")
fixture(MC + '.server.level', 'ServerPlayer', """
public class ServerPlayer {
    public final ServerLevel world=new ServerLevel();
    public final UUID owner=UUID.randomUUID();
    public boolean spectator;
    public String held="create:wrench";
    public double x=.5;
    public ServerLevel serverLevel(){return world;}
    public UUID getUUID(){return owner;}
    public double getX(){return x;}
    public double getZ(){return .5;}
    public Vec3 position(){return new Vec3(x,64,.5);}
    public boolean isSpectator(){return spectator;}
    public String getMainHandItem(){return held;}
}
""")
fixture(PKG + '.vs2', 'VsPhysics', """
public class VsPhysics {
    public static boolean isLiveLevel(Level l){return true;}
    public static Object shipAt(Level l,BlockPos p){return l.owners.get(p);}
    public static long shipId(Object s){return s==null?0:(long)s;}
    public static boolean isShipyardBlock(Level l,BlockPos p){return l.owners.containsKey(p);}
    public static Object shipById(Level l,long ship){return l.owners.containsValue(ship)?ship:null;}
    public static Object loadedShipById(Level l,long ship){return l.cold.contains(ship)?null:shipById(l,ship);}
    public static double shift;
    public static Vec3 pointToWorld(Object ship,Vec3 p,boolean render){return new Vec3(p.x-10000+shift,p.y,p.z);}
}
""")
fixture(PKG + '.campaign', 'LogisticRoads', """
public class LogisticRoads {
    public static int[] route(ServerLevel l,BlockPos b,BlockPos c,boolean direct){throw new AssertionError();}
}
""")
fixture(PKG + '.logistics', 'RunwayProbe', """
class SupplyBook {
    static final SupplyBook db=new SupplyBook();
    final Map<UUID,SupplyPost> posts=new LinkedHashMap<>();
    final Map<UUID,FreightOrder> jobs=new LinkedHashMap<>();
    Set<Long> debris=new HashSet<>();
    int writes;
    static SupplyBook get(ServerLevel l){return db;}
    boolean locked(){return false;}
    void setDirty(){writes++;}
    SupplyPost at(BlockPos pos){return posts.values().stream().filter(p->p.contains(pos)).findFirst().orElse(null);}
}
class FreightOrder {UUID from,to;}
class SupplyAnchor {
    UUID base,owner;
    final BlockPos at;
    final int kind;
    boolean removed;
    SupplyAnchor(ServerLevel l,BlockPos at,int kind){this.at=at;this.kind=kind;l.objects.put(at,this);}
    BlockPos getBlockPos(){return at;}
    boolean isRemoved(){return removed;}
    SupplyAnchor getBlockState(){return this;}
    boolean is(Object block){return Integer.valueOf(kind).equals(block);}
    void bind(SupplyPost p){base=p.id;owner=p.owner;}
}
class SupplyUnit {
    UUID id;
    SupplyUnit(CompoundTag t){throw new AssertionError();}
    int type(){throw new AssertionError();}
    CompoundTag save(){throw new AssertionError();}
}
class Warehouse {static String key(String held){return held;}}
class Supplies {static void orphan(ServerLevel l,SupplyBook b,SupplyPost p){throw new AssertionError();}}
class LogisticsRegistry {
    static Optional<Object> PART,FOB;
    static Optional<Integer> BARRACKS=Optional.of(0),AIRPORT=Optional.of(1);
}
class FobPart {static BlockPos root(BlockPos c,Object s){throw new AssertionError();}}

public class RunwayProbe {
    static final SupplyBook db=SupplyBook.db;
    static int checks;
    static void check(boolean ok,String label){
        if(!ok)throw new AssertionError(label);
        checks++;
    }
    static SupplyPost post(UUID owner,boolean field,BlockPos at,long ship){
        var p=new SupplyPost(UUID.randomUUID(),owner,field);
        if(field)p.core=at;else p.airport=at;
        p.ship=ship;db.posts.put(p.id,p);
        return p;
    }
    static void reject(ServerPlayer player,SupplyPost p,BlockPos a,BlockPos b,String reason){
        int writes=db.writes;
        var old=p.zone[4];
        String why=PostSites.select(player,p.anchor(),4,a,b);
        check(why.contains(reason)&&db.writes==writes&&p.zone[4]==old,"expected "+reason+" got "+why);
    }
    static void test(long ship){
        db.posts.clear();
        var player=new ServerPlayer();
        var home=new BlockPos(ship==0?0:10000,64,0);
        var p=post(player.owner,false,home,ship);
        new SupplyAnchor(player.world,home,1).bind(p);
        var a=home.offset(2,0,2); var b=a.offset(14,7,14);
        var aa=a.offset(1,0,1); var bb=b.offset(1,0,1);
        var owners=player.world.owners;
        if(ship!=0)for(var cell:List.of(home,a,b,aa,bb))owners.put(cell,ship);
        check(PostSites.scope(player)==p,"new airport");
        check(PostSites.select(player,home,4,a,b).isEmpty(),"minimum 15x15x8");
        check(PostSites.scope(player)==p,"assigned airport must remain editable");
        check(PostSites.select(player,home,4,bb,aa).isEmpty(),"reverse corners replace overlapping old area");
        check(p.zone[4].equals(SupplyZone.of(aa,bb)) && p.areas().size()==1,"replace in place");
        p=SupplyPost.load(p.save());db.posts.put(p.id,p);
        check(p.nextLanding==0,"legacy post has no pending wave");
        p.nextLanding=710; p=SupplyPost.load(p.save());db.posts.put(p.id,p);
        check(p.nextLanding==710,"restore original wave deadline after reload");
        check(PostSites.scope(player)==p && p.zone[4].equals(SupplyZone.of(aa,bb)),"save/load");
        check(PostSites.select(player,home,4,a,b).isEmpty(),"edit again after reload");
        for(var d:List.of(b.offset(-1,0,0),b.offset(0,-1,0),b.offset(0,0,-1)))
            reject(player,p,a,d,"尺寸");
        reject(player,p,home,b,"核心");
        reject(player,p,a,home.offset(100,7,100),"作用域");
        reject(player,p,home.offset(95,0,0),home.offset(0,7,95),"作用域");
        player.world.unloaded=b;reject(player,p,a,b,"角点");player.world.unloaded=null;
        player.held="minecraft:stick";reject(player,p,a,b,"扳手");player.held="create:wrench";
        player.spectator=true;reject(player,p,a,b,"不匹配");player.spectator=false;
        player.x=128.5;check(PostSites.scope(player)==p,"radius inclusive");
        player.x=128.51;reject(player,p,a,b,"不匹配");player.x=.5;
        check(!PostSites.select(player,home,0,a,b).isEmpty(),"airport rejects FOB slot");
        owners.put(b,ship+1);reject(player,p,a,b,ship==0?"跨船":"同一航母");
        owners.remove(b);
        if(ship!=0){reject(player,p,a,b,"同一航母");owners.put(b,ship);}
        var other=post(UUID.randomUUID(),false,home.offset(30,0,0),ship);
        other.zone[4]=SupplyZone.of(bb,bb.offset(14,7,14));
        reject(player,p,aa,bb,"重叠");
        other.zone[4]=null;other.airport=bb;
        reject(player,p,aa,bb,"核心");
        other.ship=ship+1;
        check(PostSites.select(player,home,4,aa,bb).isEmpty(),"other ship unrelated");
        if(ship!=0)return;
        p.barracks=a;reject(player,p,a,b,"核心");
        p.barracks=home.offset(-5,0,0);
        var fob=post(UUID.randomUUID(),true,a.offset(-1,0,-1),0);
        reject(player,p,a,b,"核心");
        db.posts.clear();db.posts.put(fob.id,fob);
        check(PostSites.scope(player)==null,"not owner");
        var f=post(player.owner,true,home,0);
        check(PostSites.scope(player)==f,"FOB selected");
        check(!PostSites.select(player,home,4,a,b).isEmpty(),"FOB rejects airport slot");
        check(!PostSites.select(player,home,0,home.offset(1,0,1),b).isEmpty(),"FOB full core");
        check(PostSites.select(player,home,0,a,b).isEmpty(),"FOB pad unchanged");
        check(!PostSites.select(player,home,1,a,b).isEmpty(),"FOB overlap");
        check(PostSites.select(player,home,0,aa,bb).isEmpty(),"FOB edit unchanged");
        player.x=96.51;check(PostSites.scope(player)==null,"FOB radius unchanged");
    }
    static SupplyAnchor place(ServerLevel l,BlockPos at,int kind,UUID owner,long ship){
        var a=new SupplyAnchor(l,at,kind);
        if(ship>0)l.owners.put(at,ship);
        PostSites.place(l,a,owner,kind);
        return a;
    }
    static void deck(boolean first){
        db.posts.clear();
        var player=new ServerPlayer();var l=player.world;var owner=player.owner;
        var air=new BlockPos(10000,64,0);var camp=air.offset(175,0,0);
        var a=air.offset(3,0,3);var b=a.offset(14,7,14);
        var foreign=place(l,air.offset(1,0,0),0,owner,18);
        var stranger=place(l,air.offset(-1,0,0),0,UUID.randomUUID(),17);
        var one=place(l,first?camp:air,first?0:1,owner,17);
        check(db.posts.get(one.base).ship==17&&!db.posts.get(one.base).online(),"unpaired ship");
        var two=place(l,first?air:camp,first?1:0,owner,17);
        check(one.base.equals(two.base)&&db.posts.size()==3,"same hull beyond land radius either order");
        check(!one.base.equals(foreign.base)&&!one.base.equals(stranger.base),"other hull and owner excluded");
        var p=db.posts.get(one.base);
        l.owners.put(a,17L);l.owners.put(b,17L);
        check(PostSites.select(player,air,4,a,b).isEmpty()&&PostSites.carrierReady(l,p,true),"deck operational without road");
        var pad=PostSites.servicePad(l,p);
        check(!p.road&&pad!=null&&pad.x==p.pad().x-10000&&SupplyRules.REARM==3600,"180s independent of roads");
        com.yourname.radaraddon.vs2.VsPhysics.shift=19;
        check(PostSites.servicePad(l,p).x==pad.x+19,"service pad follows moving carrier");
        com.yourname.radaraddon.vs2.VsPhysics.shift=Double.NaN;
        check(PostSites.servicePad(l,p)==null,"nonfinite ship transform");
        com.yourname.radaraddon.vs2.VsPhysics.shift=0;
        p.add(SupplyRules.FUEL,7);p=SupplyPost.load(p.save());db.posts.put(p.id,p);
        var runway=p.zone[4];
        PostSites.reconcile(l,two);PostSites.reconcile(l,one);
        check(p.zone[4]==runway&&p.get(SupplyRules.FUEL)==7&&PostSites.carrierReady(l,p,true),"reload keeps live deck");
        l.unloaded=camp;
        check(PostSites.carrierReady(l,p,false)&&!PostSites.carrierReady(l,p,true),"cold barracks blocks troop receipts only");
        l.unloaded=air;
        check(PostSites.servicePad(l,p)==null&&PostSites.scope(player)==null,"cold airport blocks service");
        l.unloaded=null;l.cold.add(17L);
        check(!PostSites.carrierReady(l,p,false),"stale ship record");
        l.cold.clear();l.owners.put(a,18L);
        check(!PostSites.carrierReady(l,p,false),"deck claim changed");
        l.owners.put(a,17L);
        var ca=first?one:two;var aa=first?two:one;
        ca.owner=UUID.randomUUID();
        check(!PostSites.carrierReady(l,p,true),"forged owner");
        ca.bind(p);
        var fake=new SupplyAnchor(l,camp,1);fake.bind(p);
        check(!PostSites.carrierReady(l,p,true),"wrong BE kind");
        l.objects.put(camp,ca);
        l.owners.put(camp,18L);PostSites.reconcile(l,ca);
        check(p.ship==17&&p.zone[4]==runway&&!PostSites.carrierReady(l,p,true),"split cannot move inventory");
        l.owners.put(air,18L);l.unloaded=camp;PostSites.reconcile(l,aa);
        check(p.ship==17&&p.zone[4]==runway&&!PostSites.carrierReady(l,p,false),"no partial rebind");
        l.unloaded=null;PostSites.reconcile(l,ca);
        check(p.ship==18&&p.zone[4]==null&&!p.online()&&p.get(SupplyRules.FUEL)==7,"both moved reselect deck");
        l.owners.put(a,18L);l.owners.put(b,18L);
        check(PostSites.select(player,air,4,a,b).isEmpty(),"renew runway");
        PostSites.remove(l,air,p.id);l.objects.remove(air);
        check(p.ship==18&&p.barracks.equals(camp)&&p.zone[4]==null&&!p.online(),"airport demolition keeps ship");
        var shore=place(l,new BlockPos(0,64,0),1,owner,0);
        check(!shore.base.equals(p.id),"land cannot claim surviving barracks");
        // The unrelated earlier barracks is now on this same craft. Remove it from this placement case.
        db.posts.remove(foreign.base);
        check(place(l,air,1,owner,18).base.equals(p.id),"rebuild airport preserves UUID");
        check(PostSites.select(player,air,4,a,b).isEmpty(),"rebuilt runway");
        PostSites.remove(l,camp,p.id);l.objects.remove(camp);
        check(PostSites.servicePad(l,p)!=null&&!PostSites.carrierReady(l,p,true),"barracks demolition preserves deck");
        check(place(l,camp,0,owner,18).base.equals(p.id)&&PostSites.carrierReady(l,p,true),"rebuild barracks");
        var late=air.offset(400,0,0);var lateCamp=late.offset(32,0,0);
        var airport=place(l,late,1,owner,77);
        l.unloaded=late;
        var barracks=place(l,lateCamp,0,owner,77);
        check(!airport.base.equals(barracks.base),"cold partner not trusted");
        var old=barracks.base;
        l.unloaded=null;PostSites.reconcile(l,airport);
        check(barracks.base.equals(airport.base)&&!db.posts.containsKey(old),"join after both anchors load");
        var a2=place(l,late,1,owner,77);
        a2.bind(p);PostSites.reconcile(l,a2);
        check(p.ship==18&&camp.equals(p.barracks),"pasted nbt cannot claim unrelated account");
    }
    public static void main(String... args){
        test(0);test(17);deck(false);deck(true);
        System.out.println("RunwayScopeChecks PASS "+checks);
    }
}
""")


def main():
    if len(sys.argv) != 2:
        raise SystemExit(__doc__)
    scratch = Path(sys.argv[1]).resolve()
    scratch.mkdir(parents=True, exist_ok=True)
    with tempfile.TemporaryDirectory(dir=scratch) as temp:
        path = Path(temp)
        for name, body in SOURCES.items():
            (path / name).write_text(body, encoding='utf-8')
        real = [SRC / (name + '.java') for name in ('PostSites', 'SupplyPost', 'SupplyZone', 'SupplyRules')]
        subprocess.run(['javac', '-J-Xmx128m', '-J-XX:ActiveProcessorCount=1', '-proc:none', '-encoding', 'UTF-8',
                        '-d', temp, *real, *path.glob('*.java')], cwd=path, check=True)
        subprocess.run(['java', '-Xmx64m', '-XX:ActiveProcessorCount=1', '-cp', temp,
                        PKG + '.logistics.RunwayProbe'], cwd=path, check=True)


if __name__ == '__main__':
    main()
