"""Run the shipping frame storage, scan and launch transaction in a small deterministic world."""
from pathlib import Path
import subprocess
import tempfile
from test_munition_terrain import java_tools

ROOT = Path(__file__).resolve().parents[2]
BASE = "com.yourname.radaraddon."
STUBS = {
    "net.minecraft.core.Direction": """public enum Direction {NORTH,EAST,SOUTH,WEST,UP,DOWN;
        public enum Axis {X,Y,Z; public boolean isVertical(){return this==Y;}}
        public Axis getAxis(){return ordinal()>3?Axis.Y:ordinal()%2==0?Axis.Z:Axis.X;}
        public Direction getCounterClockWise(){return values()[(ordinal()+3)%4];}
        public BlockPos getNormal(){return new BlockPos(ordinal()==1?1:ordinal()==3?-1:0,ordinal()==4?1:ordinal()==5?-1:0,ordinal()==2?1:ordinal()==0?-1:0);}
    }""",
    "net.minecraft.core.BlockPos": """public record BlockPos(int x,int y,int z){
        public BlockPos relative(Direction d,int n){var a=d.getNormal();return new BlockPos(x+n*a.x,y+n*a.y,z+n*a.z);}
    }""",
    "net.minecraft.world.phys.Vec3": """import net.minecraft.core.BlockPos;
    public class Vec3 {public final double x,y,z; public Vec3(double x,double y,double z){this.x=x;this.y=y;this.z=z;}
      public static Vec3 atCenterOf(BlockPos p){return new Vec3(p.x()+.5,p.y()+.5,p.z()+.5);}
      public static Vec3 atLowerCornerOf(BlockPos p){return new Vec3(p.x(),p.y(),p.z());}
      public Vec3 add(Vec3 p){return new Vec3(x+p.x,y+p.y,z+p.z);} public Vec3 subtract(Vec3 p){return add(p.scale(-1));}
      public double dot(Vec3 p){return x*p.x+y*p.y+z*p.z;} public double lengthSqr(){return dot(this);}
      public Vec3 scale(double k){return new Vec3(x*k,y*k,z*k);} public Vec3 normalize(){return scale(1/Math.sqrt(lengthSqr()));}
    }""",
    "net.minecraft.nbt.CompoundTag": """public class CompoundTag extends java.util.HashMap<String,Object>{
      public void putDouble(String s,double v){put(s,v);} public double getDouble(String s){return (double)getOrDefault(s,0d);}
      public void putInt(String s,int v){put(s,v);} public int getInt(String s){return (int)getOrDefault(s,0);}
      public void putBoolean(String s,boolean v){put(s,v);} public boolean getBoolean(String s){return (boolean)getOrDefault(s,false);}
      public void putByteArray(String s,byte[] v){put(s,v);} public byte[] getByteArray(String s){return (byte[])getOrDefault(s,new byte[0]);}
      public boolean contains(String s,int type){return get(s) instanceof CompoundTag;}
      public CompoundTag getCompound(String s){return (CompoundTag)get(s);}
    }""",
    "net.minecraft.world.level.block.Block": "public class Block { public static final int UPDATE_CLIENTS=2; }",
    "net.minecraft.world.level.block.state.BlockState": """public class BlockState {
        private final java.util.Map<Object,Object> values=new java.util.HashMap<>();
        public <T> T getValue(Key<T> k){return (T)values.get(k);}
        public <T> BlockState setValue(Key<T> k,T v){values.put(k,v);return this;} public static class Key<T>{}
    }""",
    "net.minecraft.world.level.block.entity.BlockEntity": """import net.minecraft.core.BlockPos;import net.minecraft.world.level.block.state.BlockState;
    import net.minecraft.nbt.CompoundTag;import net.minecraft.server.level.ServerLevel;
    public class BlockEntity {protected BlockPos worldPosition;private BlockState state;public ServerLevel level;
      public BlockEntity(Object type,BlockPos pos,BlockState state){this.worldPosition=pos;this.state=state;}
      public BlockPos getBlockPos(){return worldPosition;} public BlockState getBlockState(){return state;}public void setBlockState(BlockState s){state=s;}public void setChanged(){}
      protected void saveAdditional(CompoundTag t){} public void load(CompoundTag t){} public CompoundTag saveWithoutMetadata(){var t=new CompoundTag();saveAdditional(t);return t;}
      public CompoundTag getUpdateTag(){return null;} public net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket getUpdatePacket(){return null;}
    }""",
    "net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket": "public class ClientboundBlockEntityDataPacket {public static ClientboundBlockEntityDataPacket create(Object x){return null;}}",
    "net.minecraft.server.level.ServerLevel": """import net.minecraft.core.BlockPos;import net.minecraft.world.level.block.entity.BlockEntity;
    public class ServerLevel {public final java.util.Map<BlockPos,BlockEntity> cells=new java.util.HashMap<>();public BlockPos unloaded;
       public boolean hasChunkAt(BlockPos p){return !p.equals(unloaded);}public void setBlock(BlockPos p,Object s,int flags){}
       public void sendBlockUpdated(BlockPos p,Object old,Object current,int flags){}
    }""",
    BASE+"world.ExistingBlockEntities":"""public class ExistingBlockEntities {
      public static Object get(net.minecraft.server.level.ServerLevel l,net.minecraft.core.BlockPos p){return l.cells.get(p);}
    }""",
    BASE+"vs2.VsPhysics":"""import net.minecraft.world.phys.Vec3;
    public class VsPhysics {public static Object shipAt(Object l,Object p){return null;}
      public static Vec3 pointToWorld(Object s,Vec3 v,boolean render){return v;}public static Vec3 directionToWorld(Object s,Vec3 v,boolean render){return v;}
    }""",
    BASE+"quad.QuadFrameBlock":"""import net.minecraft.world.level.block.state.BlockState.Key;
    public class QuadFrameBlock {public static final Key<net.minecraft.core.Direction> FACING=new Key<>();public static final Key<Boolean> TIP=new Key<>();}""",
    BASE+"quad.QuadRegistry":"""public class QuadRegistry {public static final java.util.function.Supplier<Object> FRAME_ENTITY=()->null,MISSILE=()->null;}""",
    BASE+"quad.QuadMissileEntity":"""public class QuadMissileEntity {public int slot;public QuadMissileEntity(Object t,Object l){} void setRack(Object p,Object f,int slot){this.slot=slot;}void setOwner(Object x){}void setMovingRack(Object a,Object b){}}""",
    "net.minecraft.world.entity.Entity":"public class Entity {}",
    BASE+"quad.QuadMount":"""import net.minecraft.server.level.ServerLevel;import net.minecraft.core.BlockPos;import net.minecraft.world.phys.Vec3;
      public record QuadMount(ServerLevel level,Object entity,BlockPos pos) {
        public QuadFrameEntity frame(){return level.hasChunkAt(pos) && level.cells.get(pos) instanceof QuadFrameEntity f?f:null;}
        public QuadMount at(BlockPos p){return new QuadMount(level,entity,p);}public BlockPos original(){return pos;}
        public Vec3 worldPoint(Vec3 local){return local;}public void part(int slot,QuadPart part){frame().setPart(slot,part);}
      }""",
    BASE+"ordnance.OrdinanceKind":"public enum OrdinanceKind {MOTOR,CHARGE,CORE,NOSE,NOSE_AP,NOSE_GAS,NOSE_NUKE,NOSE_CLUSTER,NOSE_NAPALM,GUIDE_SARH,GUIDE_ARH,GUIDE_LASER,ECM,FILLER}",
    BASE+"ordnance.OrdinanceScan":"public class OrdinanceScan {public static final int MAX_LEN=16;}",
    BASE+"ordnance.OrdinanceBallisticFlight":"public class OrdinanceBallisticFlight {public static final double RANGE_M=20000;}",
    BASE+"ordnance.OrdinanceBuild":"""public record OrdinanceBuild(byte[] kinds,int filled,int quota,int units,double range,float mid,float term,boolean ready,OrdinanceKind nose,OrdinanceKind guide,boolean ecm){
        public static final int TANK_CAP=10000;public static final float DEFAULT_ACCEL=1;public static final double RANGE_PER_FUEL=1.2;}""",
    BASE+"ordnance.OrdinanceLaunch":"""import net.minecraft.world.phys.Vec3;import com.yourname.radaraddon.quad.QuadMissileEntity;
    public class OrdinanceLaunch {public static final float HE_BASE=14,HE_PER_FILLER=6;public static boolean accept=true;
      public static int shots; public static int slot;public static Vec3 target,center;public static float power;public static OrdinanceBuild build;
      public static boolean spawnGpsAssembly(Object l,QuadMissileEntity m,Object rack,Vec3 c,Vec3 dir,Vec3 gps,OrdinanceBuild b,float p){
        if(!accept)return false;shots++;slot=m.slot;center=c;target=gps;power=p;build=b;return true;}
    }""",
}

HARNESS = """import net.minecraft.core.*;import net.minecraft.nbt.*;import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.phys.Vec3;import net.minecraft.world.level.block.state.BlockState;
import com.yourname.radaraddon.ordnance.*;import static com.yourname.radaraddon.quad.QuadPart.*;
public class QuadTest {
    static int checks;
    static void check(boolean ok,String why){if(!ok)throw new AssertionError(why);checks++;}
    static BlockState state(Direction d){return new BlockState().setValue(QuadFrameBlock.FACING,d).setValue(QuadFrameBlock.TIP,false);}
    public static void main(String[] args){
      var origin=new BlockPos(14,80,8);
      for(Direction dir:Direction.values()){
        var level=new ServerLevel();var frames=new QuadFrameEntity[6];
        var standard=new QuadPart[]{ENGINE,FUEL,CHARGE,CHARGE,GPS,HE};
        for(int row=0;row<6;row++){
          var pos=origin.relative(dir,row);var cell=new QuadFrameEntity(pos,state(dir));cell.level=level;level.cells.put(pos,cell);
          for(int lane=0;lane<4;lane++){cell.setPart(lane,row==5 && lane%2==1?CLUSTER:standard[row]);
            if(row==4)cell.setTarget(lane,new Vec3(100+lane,80,35));}
          var restored=new QuadFrameEntity(pos,cell.getBlockState());restored.load(cell.getUpdateTag());restored.level=level;
          frames[row]=restored;level.cells.put(pos,restored);
          for(int lane=0;lane<4;lane++){
            check(restored.part(lane)==cell.part(lane),"slot persistence");
            check(QuadSlots.slot(dir,pos,QuadSlots.center(pos,dir,lane))==lane,"hit-test and model offsets");
          }
        }
        var tail=frames[0];int before=OrdinanceLaunch.shots;
        check(tail.powerRose(true)&&!tail.powerRose(true),"one pulse");
        var saved=new QuadFrameEntity(origin,state(dir));saved.load(tail.getUpdateTag());
        check(!saved.powerRose(true)&&!saved.powerRose(false)&&saved.powerRose(true),"powered reload does not refire");
        level.unloaded=frames[2].getBlockPos();check(QuadAssembly.fire(level,tail,0).equals("incomplete"),"unloaded section");
        level.unloaded=null;frames[4].setTarget(0,null);
        check(QuadAssembly.fire(level,tail,0).equals("unprogrammed"),"missing target");
        OrdinanceLaunch.accept=false;QuadAssembly.fireNext(level,tail);
        check(OrdinanceLaunch.shots==before && frames[5].part(1)==CLUSTER && tail.nextSlot==0,"cancelled spawn retains parts");
        OrdinanceLaunch.accept=true;
        for(int lane:new int[]{1,2,3,0}){
          if(lane==0)frames[4].setTarget(0,new Vec3(100,80,35));
          QuadAssembly.fireNext(level,tail);
          check(OrdinanceLaunch.slot==lane && OrdinanceLaunch.target.x==100+lane,"round robin and own GPS");
          check(OrdinanceLaunch.build.nose()==(lane%2==1?OrdinanceKind.NOSE_CLUSTER:OrdinanceKind.NOSE),"own warhead");
          check(OrdinanceLaunch.power==17 && OrdinanceLaunch.build.filled()==2500,"two quarter charges and one fuel section");
          var expected=QuadSlots.center(origin,dir,lane).add(QuadSlots.vector(dir).scale(2.5));
          check(OrdinanceLaunch.center.subtract(expected).lengthSqr()<1e-9,"model and spawn alignment");
          for(var row:frames)check(row.part(lane)==null,"only this rail emptied");
          if(lane==1)for(int other:new int[]{0,2,3})for(var row:frames)check(row.part(other)!=null,"neighbours still loaded");
        }
        QuadAssembly.fireNext(level,tail);check(OrdinanceLaunch.shots==before+4 && level.cells.size()==6,"empty frames survive; no duplicate");
      }
      check(QuadAssembly.valid(java.util.List.of(ENGINE,FUEL,FUEL,CHARGE,GPS,CLUSTER)),"modular fuel");
      check(!QuadAssembly.valid(java.util.List.of(ENGINE,CHARGE,FUEL,GPS,HE)),"order");
      check(QuadAssembly.power(1)-QuadAssembly.power(0)==1.5f,"charge increment");
      System.out.println("PASS "+checks+" quad launch, state and geometry checks");
    }
}"""


def main():
    javac, java = java_tools()
    with tempfile.TemporaryDirectory(prefix="quad-modular-") as temp:
        work = Path(temp)
        sources = []
        for name, body in {**STUBS, BASE + "quad.QuadTest": HARNESS}.items():
            package, simple = name.rsplit(".", 1)
            path = work / (simple + ".java")
            path.write_text(f"package {package};\n{body}", encoding="utf-8")
            sources.append(str(path))
        production = ROOT / "src/main/java/com/yourname/radaraddon/quad"
        sources += [str(production / (s + ".java")) for s in ("QuadPart", "QuadSlots", "QuadFrameEntity", "QuadLane", "QuadAssembly")]
        subprocess.run([javac, "-encoding", "UTF-8", "-d", str(work), *sources], check=True)
        subprocess.run([java, "-cp", str(work), BASE + "quad.QuadTest"], check=True)


if __name__ == "__main__":
    main()
