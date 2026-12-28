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
}
""")
fixture(MC + '.server.level', 'ServerLevel', """
public class ServerLevel extends Level {
    public BlockPos unloaded;
    public boolean hasChunkAt(BlockPos p){return !p.equals(unloaded);}
    public boolean isOutsideBuildHeight(BlockPos p){return p.getY() < -64 || p.getY()>=320;}
    public long getGameTime(){return 0;}
    public ServerLevel getChunkSource(){return this;}
    public ServerLevel getChunkNow(int x,int z){throw new AssertionError("unexpected chunk access");}
    public Map<BlockPos,Object> getBlockEntities(){throw new AssertionError();}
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
    public static Vec3 pointToWorld(Object ship,Vec3 p,boolean render){return new Vec3(p.x-10000,p.y,p.z);}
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
    Set<Long> debris=new HashSet<>();
    int writes;
    static SupplyBook get(ServerLevel l){return db;}
    boolean locked(){return false;}
    void setDirty(){writes++;}
    SupplyPost at(BlockPos pos){return posts.values().stream().filter(p->p.contains(pos)).findFirst().orElse(null);}
}
class SupplyAnchor {
    UUID base,owner;
    BlockPos getBlockPos(){throw new AssertionError();}
    void bind(SupplyPost p){throw new AssertionError();}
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
        check(PostSites.scope(player)==p && p.zone[4].equals(SupplyZone.of(aa,bb)),"save/load");
        check(PostSites.select(player,home,4,a,b).isEmpty(),"edit again after reload");
        for(var d:List.of(b.offset(-1,0,0),b.offset(0,-1,0),b.offset(0,0,-1)))
            reject(player,p,a,d,"尺寸");
        reject(player,p,home,b,"核心");
        reject(player,p,a,home.offset(100,7,100),"作用域");
        reject(player,p,home.offset(95,0,0),home.offset(0,7,95),"作用域");
        player.world.unloaded=a;reject(player,p,a,b,"角点");player.world.unloaded=null;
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
    public static void main(String... args){
        test(0);test(17);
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
