"""Shipping quad scan/storage/moving transaction with explicit MC/Create/VS/network/spawn boundary doubles.

This is not Forge/VS runtime evidence. In particular the native spawn double admits/rejects the entity;
the real Ordinance flight, renderer, network transport and collision engine are not executed here.
"""
from pathlib import Path
import subprocess, tempfile
from test_quad_modular import STUBS as BASE_STUBS, BASE, ROOT
from test_munition_terrain import java_tools

STUBS = dict(BASE_STUBS)
STUBS.pop(BASE+'quad.QuadMount')
STUBS.update({
 'net.minecraft.core.BlockPos': '''public record BlockPos(int x,int y,int z) {
 public static final BlockPos ZERO=new BlockPos(0,0,0);public BlockPos immutable(){return this;}
 public BlockPos relative(Direction d,int n){var a=d.getNormal();return new BlockPos(x+n*a.x,y+n*a.y,z+n*a.z);}
 public BlockPos offset(BlockPos p){return new BlockPos(x+p.x,y+p.y,z+p.z);} }''',
 'net.minecraft.world.level.block.state.BlockState': '''public class BlockState {
 private final java.util.Map<Object,Object> values=new java.util.HashMap<>();public Object getBlock(){return new com.yourname.radaraddon.quad.QuadFrameBlock();}
 public <T>T getValue(Key<T> k){return (T)values.get(k);}public <T>BlockState setValue(Key<T> k,T v){var s=new BlockState();s.values.putAll(values);s.values.put(k,v);return s;}
 public static class Key<T>{} }''',
 'net.minecraft.server.level.ServerLevel': '''import net.minecraft.core.BlockPos;import net.minecraft.world.level.block.entity.BlockEntity;
 public class ServerLevel {public boolean live=true;public final java.util.Map<BlockPos,BlockEntity> cells=new java.util.HashMap<>();public BlockPos unloaded;public int writes;
 public boolean hasChunkAt(BlockPos p){return !p.equals(unloaded);}public void setBlock(BlockPos p,Object s,int flags){writes++;}
 public void sendBlockUpdated(BlockPos p,Object old,Object current,int flags){writes++;} }''',
 BASE+'world.ExistingBlockEntities': '''public class ExistingBlockEntities {public static Object get(net.minecraft.server.level.ServerLevel l,net.minecraft.core.BlockPos p){return l.hasChunkAt(p)?l.cells.get(p):null;} }''',
 BASE+'vs2.VsPhysics': '''import net.minecraft.world.phys.Vec3;
 public class VsPhysics {public static Object shipAt(Object l,Object p){return null;}public static boolean isLiveLevel(net.minecraft.server.level.ServerLevel l){return l.live;}
 public static Vec3 pointToWorld(Object s,Vec3 v,boolean r){return v;}public static Vec3 directionToWorld(Object s,Vec3 v,boolean r){return v;} }''',
 BASE+'cannon.CannonScopeAttachments': '''import net.minecraft.world.phys.Vec3;
 public class CannonScopeAttachments { public static boolean ship;
 public static Vec3 ensureWorldCoords(Object l,Object h,Vec3 p){return ship?new Vec3(1000-p.y,2000+p.x,p.z+3000):p;} }''',
 'net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplate': '''public class StructureTemplate {
 public record StructureBlockInfo(net.minecraft.core.BlockPos pos,net.minecraft.world.level.block.state.BlockState state,net.minecraft.nbt.CompoundTag nbt){} }''',
 'com.simibubi.create.content.contraptions.Contraption': '''import net.minecraft.core.BlockPos;import net.minecraft.world.level.block.entity.BlockEntity;
 import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplate.StructureBlockInfo;
 import com.simibubi.create.content.contraptions.behaviour.MovementContext;
 public class Contraption {public BlockPos anchor=new BlockPos(500,50,400);public AbstractContraptionEntity entity;
 public final java.util.Map<BlockPos,BlockEntity> presentBlockEntities=new java.util.HashMap<>();
 public final java.util.Map<BlockPos,StructureBlockInfo> blocks=new java.util.HashMap<>();public java.util.Map<BlockPos,Actor> actors=new java.util.HashMap<>();
 public java.util.Map<BlockPos,StructureBlockInfo> getBlocks(){return blocks;}public Actor getActorAt(BlockPos p){return actors.get(p);}
 public static class Actor {public StructureBlockInfo info;public MovementContext context=new MovementContext();public void setLeft(StructureBlockInfo i){info=i;}public MovementContext getRight(){return context;}}
 }''',
 'com.simibubi.create.content.contraptions.AbstractContraptionEntity': '''import net.minecraft.core.BlockPos;import net.minecraft.server.level.ServerLevel;import net.minecraft.world.phys.Vec3;
 import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplate.StructureBlockInfo;
 public class AbstractContraptionEntity {public final Contraption c=new Contraption();public final ServerLevel level;public boolean removed;
 private final java.util.UUID id=java.util.UUID.randomUUID();public AbstractContraptionEntity(ServerLevel l){level=l;c.entity=this;}
 public Contraption getContraption(){return c;}public boolean isRemoved(){return removed;}public ServerLevel level(){return level;}
 public Vec3 toGlobalVector(Vec3 p,float t){return new Vec3(20-p.z,30+p.y,40+p.x);}public int getId(){return 1;}public java.util.UUID getUUID(){return id;}
 public void setBlock(BlockPos p,StructureBlockInfo info){c.blocks.put(p,info);} }''',
 'com.simibubi.create.content.contraptions.behaviour.MovementContext': '''public class MovementContext {public com.simibubi.create.content.contraptions.Contraption contraption;public net.minecraft.core.BlockPos localPos;public net.minecraft.nbt.CompoundTag blockEntityData;}''',
 'com.simibubi.create.content.contraptions.behaviour.MovementBehaviour': '''public interface MovementBehaviour {default boolean renderAsNormalBlockEntity(){return false;}default void writeExtraData(MovementContext c){} }''',
 'net.minecraftforge.network.PacketDistributor': '''public class PacketDistributor {public static final PacketDistributor TRACKING_ENTITY=new PacketDistributor();public Object with(java.util.function.Supplier<?> s){return s.get();}}''',
 BASE+'quad.QuadNetwork': '''public class QuadNetwork {public static final Channel CHANNEL=new Channel();public static class Channel {public int sent;public QuadSyncPacket last;public void send(Object o,QuadSyncPacket p){sent++;last=p;}}}''',
 BASE+'quad.QuadSyncPacket': '''public record QuadSyncPacket(int entity,java.util.UUID identity,net.minecraft.core.BlockPos local,net.minecraft.nbt.CompoundTag data) {}''',
})
STUBS['net.minecraft.world.phys.Vec3']=STUBS['net.minecraft.world.phys.Vec3'].replace('public final double x,y,z;', 'public static final Vec3 ZERO=new Vec3(0,0,0);public final double x,y,z;')
STUBS['net.minecraft.nbt.CompoundTag']=STUBS['net.minecraft.nbt.CompoundTag'].replace('public void putDouble', 'public CompoundTag copy(){var t=new CompoundTag();t.putAll(this);return t;}public void putDouble')
STUBS['net.minecraft.nbt.CompoundTag']=STUBS['net.minecraft.nbt.CompoundTag'].replace('(CompoundTag)get(s)','(CompoundTag)getOrDefault(s,new CompoundTag())')
STUBS['net.minecraft.world.level.block.entity.BlockEntity']=STUBS['net.minecraft.world.level.block.entity.BlockEntity'].replace('public BlockPos getBlockPos()', 'public boolean isRemoved(){return false;}public CompoundTag saveWithFullMetadata(){return saveWithoutMetadata();}public BlockPos getBlockPos()')
STUBS['net.minecraft.world.level.block.entity.BlockEntity']=STUBS['net.minecraft.world.level.block.entity.BlockEntity'].replace('protected BlockPos worldPosition;', '''public interface Loader {BlockEntity load(BlockPos p,BlockState s,CompoundTag n);}
 public static Loader loader;public static BlockEntity loadStatic(BlockPos p,BlockState s,CompoundTag n){return loader==null?null:loader.load(p,s,n);}
 public void setLevel(ServerLevel l){level=l;}protected BlockPos worldPosition;''')

HARNESS='''import net.minecraft.core.*;import net.minecraft.world.phys.Vec3;import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.state.BlockState;import com.simibubi.create.content.contraptions.*;
import com.simibubi.create.content.contraptions.behaviour.MovementContext;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplate.StructureBlockInfo;
import com.yourname.radaraddon.ordnance.*;import static com.yourname.radaraddon.quad.QuadPart.*;
import com.yourname.radaraddon.cannon.CannonScopeAttachments;
public class QuadMountTest {
 static int checks;static void ok(boolean v,String m){checks++;if(!v)throw new AssertionError(m);}
 static BlockState state(Direction d){return new BlockState().setValue(QuadFrameBlock.FACING,d).setValue(QuadFrameBlock.TIP,false);}
 static void same(Vec3 a,Vec3 b,String m){ok(a.subtract(b).lengthSqr()<1e-9,m);}
 public static void main(String[] args){
 for(boolean ship:new boolean[]{false,true})for(Direction face:Direction.values()){
   CannonScopeAttachments.ship=ship;var l=new ServerLevel();var entity=new AbstractContraptionEntity(l);var c=entity.getContraption();
   var origin=new BlockPos(2,3,4);var parts=new QuadPart[]{ENGINE,FUEL,CHARGE,CHARGE,GPS,CLUSTER};var frames=new QuadFrameEntity[6];
   for(int n=0;n<6;n++){
     var p=origin.relative(face,n);var f=new QuadFrameEntity(p,state(face));f.level=l;frames[n]=f;
     c.presentBlockEntities.put(p,f);c.blocks.put(p,new StructureBlockInfo(p,f.getBlockState(),f.getUpdateTag()));c.actors.put(p,new Contraption.Actor());
     // Real-level BEs at the same small local coordinates must remain untouched.
     var poison=new QuadFrameEntity(p,state(face));poison.setPart(0,HE);l.cells.put(p,poison);
     for(int slot=0;slot<4;slot++)new QuadMount(l,entity,p).part(slot,parts[n]);
   }
   var mount=new QuadMount(l,entity,origin);
   ok(l.writes==0,"moving writes never address a real world at a local BE position");
   ok(frames[0].launcher(),"engine frame records persistent lane addresses");
   var original=mount.original();ok(original.equals(c.anchor.offset(origin)),"launch velocity / ownership hint is original ship address");
   var point=new Vec3(7,8,9);same(mount.localPoint(mount.worldPoint(point)),point,"nested moving / ship transform inverse");
   for(int slot=0;slot<4;slot++){
     var lane=QuadAssembly.scan(mount,slot);ok(lane.complete()&&lane.target()==null,"complete lane needs explicit GPS");
     lane.guidance().target(slot,new Vec3(100+slot,200,300));
   }
   var gps=frames[4];var tag=c.getBlocks().get(origin.relative(face,4)).nbt();
   ok(tag.getCompound("GPS2").getDouble("X")==102,"native block snapshot gets current GPS");
   ok(c.getActorAt(origin.relative(face,4)).getRight().blockEntityData.getCompound("GPS3").getDouble("X")==103,"actor snapshot gets current GPS");
   var context=new MovementContext();context.localPos=origin.relative(face,4);context.contraption=c;
   new QuadMoving().writeExtraData(context);ok(context.blockEntityData.getCompound("GPS0").getDouble("X")==100,"actor save uses current BE");
   OrdinanceLaunch.accept=false;int packets=QuadNetwork.CHANNEL.sent,shots=OrdinanceLaunch.shots;
   ok(QuadAssembly.fire(mount,2,null).equals("blocked"),"native spawn rejection propagated");
   ok(OrdinanceLaunch.shots==shots&&QuadNetwork.CHANNEL.sent==packets&&frames[5].part(2)==CLUSTER,"reject has no consume / visual update / receipt");
   OrdinanceLaunch.accept=true;
   for(int slot=0;slot<4;slot++){
     ok(QuadAssembly.fire(mount,slot,null).equals("fired"),"native admitted shot");
     same(OrdinanceLaunch.center,mount.worldPoint(QuadSlots.center(origin,face,slot).add(QuadSlots.vector(face).scale(2.5))),"actual world spawn follows moving pose");
     ok(OrdinanceLaunch.target.x==100+slot&&OrdinanceLaunch.power==17,"independent GPS and quarter charge");
     for(int row=0;row<6;row++){
       ok(frames[row].part(slot)==null,"only admitted lane consumed");
       var snapshot=c.blocks.get(origin.relative(face,row)).nbt();
       ok(snapshot.getByteArray("Parts")[slot]==0,"save/disassembly snapshot contains consumption");
       ok(((QuadFrameEntity)l.cells.get(origin.relative(face,row))).part(0)==HE,"world alias not consumed");
     }
     for(int other=slot+1;other<4;other++)ok(frames[0].part(other)==ENGINE,"neighbours still loaded");
   }
   ok(frames[0].launcher()&&QuadAssembly.scan(mount,0).parts().isEmpty(),"empty lane persists without ghost ammunition");
   var clone=new QuadFrameEntity(origin,state(face));clone.load(c.blocks.get(origin).nbt());ok(clone.launcher()&&clone.part(0)==null,"empty mount survives real snapshot roundtrip");
   net.minecraft.world.level.block.entity.BlockEntity.loader=(p,s,n)->{var f=new QuadFrameEntity(p,s);f.load(n);return f;};
   c.presentBlockEntities.clear();ok(mount.frame()!=null&&mount.frame().launcher()&&mount.frame().part(0)==null,"server NBT-only reload restores empty engine address without inventing ammunition");
   ok(l.writes==0&&OrdinanceLaunch.shots==shots+4,"exact four shots and no world mutation");
   // The neighbouring world cannot complete a truncated contraption lane.
   for(int row=0;row<6;row++)new QuadMount(l,entity,origin.relative(face,row)).part(0,parts[row]);
   c.blocks.remove(origin.relative(face,2));ok(!QuadAssembly.scan(mount,0).complete(),"scan cannot cross into world or another source");
   entity.removed=true;ok(mount.frame()==null,"destroyed moving source invalidates mount");entity.removed=false;
   l.live=false;ok(mount.frame()==null,"FakeLevel guard");
 }
 System.out.println("PASS "+checks+" moving quad transaction checks (explicit MC/Create/VS/spawn/network doubles)");
 }
}'''

PRODUCTION=('QuadPart','QuadSlots','QuadFrameEntity','QuadAssembly','QuadLane','QuadMount','QuadMoving')

def run(mutation=None):
    javac,java=java_tools()
    with tempfile.TemporaryDirectory(prefix='crew-quad-mount-') as tmp:
        work=Path(tmp);sources=[]
        for name,body in {**STUBS,BASE+'quad.QuadMountTest':HARNESS}.items():
            package,simple=name.rsplit('.',1);p=work/(simple+'.java');p.write_text(f'package {package};\n{body}',encoding='utf-8');sources.append(str(p))
        for name in PRODUCTION:
            p=ROOT/'src/main/java/com/yourname/radaraddon/quad'/f'{name}.java';body=p.read_text(encoding='utf-8')
            if mutation and name==mutation[0]:
                assert mutation[1] in body,mutation[0]
                body=body.replace(mutation[1],mutation[2],1)
            out=work/f'{name}.java';out.write_text(body,encoding='utf-8');sources.append(str(out))
        sources.append(str(ROOT/'src/main/java/com/yourname/radaraddon/contraption/ContraptionSnapshots.java'))
        build=subprocess.run([javac,'-encoding','UTF-8','-d',str(work),*sources],capture_output=True,text=True,encoding='utf-8')
        if build.returncode: raise RuntimeError(build.stderr)
        return subprocess.run([java,'-cp',str(work),BASE+'quad.QuadMountTest'],capture_output=True,text=True,encoding='utf-8')

def main():
    result=run();print(result.stdout,end='');assert result.returncode==0,result.stderr
    mutations=[
      ('QuadMount','f.storePart(slot,part);changed(f);','f.setPart(slot,part);changed(f);','world-coordinate write'),
      ('QuadMount','frame.saveWithFullMetadata()','new net.minecraft.nbt.CompoundTag()','stale block/actor snapshot'),
      ('QuadAssembly','mount.worldPoint(localCenter),tip=mount.worldPoint(localCenter.add(axis))','localCenter,tip=localCenter.add(axis)','untransformed spawn'),
      ('QuadAssembly','gps, build, power(charges)))','gps, build, power(charges)) && false)','false native receipt'),
    ]
    for file,old,new,label in mutations:
        result=run((file,old,new));assert result.returncode!=0,'SURVIVED '+label
        assert 'AssertionError' in result.stderr,'non-assertion failure: '+result.stderr
        print('KILLED',label)

if __name__=='__main__':main()
