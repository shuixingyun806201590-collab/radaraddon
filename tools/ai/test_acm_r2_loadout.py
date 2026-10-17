"""Production loadout scanner: world identity, expiration, and measured ammunition."""
from pathlib import Path
import subprocess
import tempfile
import test_acm_r2_fire_gate as t

FILES = dict(t.STUBS)
B = t.B

def stub(name, body):
    package, _ = name.rsplit('/', 1)
    FILES[name+'.java'] = 'package '+package.replace('/', '.')+'; '+body

stub('net/minecraft/core/BlockPos', '''public record BlockPos(int x,int y,int z) {
 public static final BlockPos ZERO=new BlockPos(0,0,0); public BlockPos immutable(){return this;}
 public int getX(){return x;}public int getY(){return y;}public int getZ(){return z;}public long asLong(){return x;}}''')
stub('net/minecraft/world/level/block/state/BlockState', '''public class BlockState {
 public int kind,count;public BlockState(int k,int n){kind=k;count=n;}}''')
stub('net/minecraft/world/level/block/entity/BlockEntity', '''public class BlockEntity {
 public net.minecraft.core.BlockPos pos=net.minecraft.core.BlockPos.ZERO;
 public net.minecraft.world.level.block.state.BlockState state=new net.minecraft.world.level.block.state.BlockState(13,1);
 public Object world;public Object getLevel(){return world;}public net.minecraft.core.BlockPos getBlockPos(){return pos;}public net.minecraft.world.level.block.state.BlockState getBlockState(){return state;}}''')
stub(B+'bread/block/entity/SmokeLauncherBlockEntity','public class SmokeLauncherBlockEntity extends net.minecraft.world.level.block.entity.BlockEntity {public int getAmmo(){return 0;}}')
for name in ['AIMissileBlockEntity','BvrAirBrainBlockEntity','FighterAirBrainBlockEntity']:
    stub(B+'block/entity/'+name, 'public class '+name+' extends net.minecraft.world.level.block.entity.BlockEntity {}')
stub(B+'ordnance/OrdinanceCoreBlockEntity', 'public class OrdinanceCoreBlockEntity extends net.minecraft.world.level.block.entity.BlockEntity {}')
stub(B+'bread/block/entity/HighexplosiveguidedtorpedoblockBlockEntity', '''public class HighexplosiveguidedtorpedoblockBlockEntity extends net.minecraft.world.level.block.entity.BlockEntity {public int count;}''')
stub(B+'fleet/MineRailKind', 'public enum MineRailKind {RELEASE}')
stub(B+'fleet/MineRailBlockEntity', '''public class MineRailBlockEntity extends net.minecraft.world.level.block.entity.BlockEntity {
 public int observedRounds(){return 0;}public boolean loaded(){return false;}public MineRailKind kind(){return MineRailKind.RELEASE;}}''')
stub(B+'LaserPodRackScan', '''public class LaserPodRackScan {
 public record Slot(net.minecraft.core.BlockPos pos,boolean loaded,int count,byte kind){}
 public static void collectLoadedShipRacks(net.minecraft.server.level.ServerLevel l,Object ship,long id,net.minecraft.world.phys.AABB yard,java.util.List<Slot> out,int max){out.addAll(l.paletted);}
 public static Slot classify(net.minecraft.world.level.block.state.BlockState s,net.minecraft.core.BlockPos p,net.minecraft.world.level.block.entity.BlockEntity b){
 return new Slot(p,s.count>0,s.count,(byte)s.kind);}}''')
stub(B+'bread/cannon/ContraptionRackAccess', '''public class ContraptionRackAccess {
 public static void collect(net.minecraft.server.level.ServerLevel l,net.minecraft.world.phys.AABB b,long id,boolean yes,java.util.List<com.yourname.radaraddon.LaserPodRackScan.Slot> out){out.addAll(l.extra);}}''')
stub(B+'world/ExistingBlockEntities', '''public class ExistingBlockEntities {
 public static void forEachBox(net.minecraft.server.level.ServerLevel l,int a,int b,int c,int d,int e,int f,java.util.function.Consumer<net.minecraft.world.level.block.entity.BlockEntity> cb){l.scans++;l.bes.forEach(be->{be.world=l;cb.accept(be);});}}''')
stub(B+'vs2/VS2ReflectionHelper', '''public class VS2ReflectionHelper {public static boolean isLiveMinecraftLevel(Object l){return true;}
 public static Object getLoadedShipById(net.minecraft.server.level.ServerLevel l,long id){return l.host?l:null;}
 public static Object getShipById(net.minecraft.server.level.ServerLevel l,long id){return getLoadedShipById(l,id);}
 public static net.minecraft.world.phys.AABB getShipyardAABB(Object s){return new net.minecraft.world.phys.AABB();}
 public static net.minecraft.world.phys.AABB getShipAABB(Object s){return new net.minecraft.world.phys.AABB();}
 public static net.minecraft.server.level.ServerLevel resolveShipyardLevel(Object s,net.minecraft.server.level.ServerLevel l){return l;}}''')
stub(B+'ordnance/OrdinanceLaunch','public class OrdinanceLaunch {public static int aiStock(net.minecraft.server.level.ServerLevel l,net.minecraft.core.BlockPos p){return l.moduleStock;}}')
stub(B+'torpedo/TorpedoOps', '''public class TorpedoOps {
 public static boolean isGuidedTube(net.minecraft.world.level.block.state.BlockState s){return s.kind==50;}
 public static boolean isDumbTube(net.minecraft.world.level.block.state.BlockState s){return s.kind==51;}
 public static int countAmmo(com.yourname.radaraddon.bread.block.entity.HighexplosiveguidedtorpedoblockBlockEntity b){return b.count;}}''')
stub('net/minecraft/server/level/ServerLevel', '''public class ServerLevel {
 public long tick=100;public boolean host=true;public int scans,moduleStock=-1;
 public final java.util.List<net.minecraft.world.level.block.entity.BlockEntity> bes=new java.util.ArrayList<>();
 public final java.util.List<com.yourname.radaraddon.LaserPodRackScan.Slot> extra=new java.util.ArrayList<>();
 public final java.util.List<com.yourname.radaraddon.LaserPodRackScan.Slot> paletted=new java.util.ArrayList<>();
 public long getGameTime(){return tick;}}''')
FILES.pop(B+'deadlystrike/DsLoadoutScan.java')
FILES['net/minecraft/world/phys/AABB.java'] = '''package net.minecraft.world.phys;public class AABB {public double minX,minY,minZ,maxX=1,maxY=1,maxZ=1;}'''
# Unused launch fixtures are excluded: the scanner test has no synthetic projectile owner.
keep = ['net/minecraft/core/BlockPos.java','net/minecraft/world/phys/AABB.java',
        'net/minecraft/world/level/block/state/BlockState.java','net/minecraft/world/level/block/entity/BlockEntity.java',
        'net/minecraft/server/level/ServerLevel.java']
keep += [B+p+'.java' for p in ['block/entity/AIMissileBlockEntity','block/entity/BvrAirBrainBlockEntity',
    'block/entity/FighterAirBrainBlockEntity','ordnance/OrdinanceCoreBlockEntity','ordnance/OrdinanceLaunch',
    'bread/block/entity/HighexplosiveguidedtorpedoblockBlockEntity','bread/block/entity/SmokeLauncherBlockEntity','fleet/MineRailKind','fleet/MineRailBlockEntity',
    'LaserPodRackScan','bread/cannon/ContraptionRackAccess','world/ExistingBlockEntities','vs2/VS2ReflectionHelper','torpedo/TorpedoOps']]
FILES = {k:v for k,v in FILES.items() if k in keep}
for name in ['DsLoadoutScan','DsLoadout','DsWeaponSlot','DsWeaponChannel','DsWeaponWorldState']:
    FILES[B+'deadlystrike/'+name+'.java'] = (t.SRC/'deadlystrike'/(name+'.java')).read_text(encoding='utf-8')
FILES['LoadoutProbe.java'] = r'''
import com.yourname.radaraddon.deadlystrike.*;
import com.yourname.radaraddon.bread.block.entity.HighexplosiveguidedtorpedoblockBlockEntity;
import com.yourname.radaraddon.LaserPodRackScan;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.core.BlockPos;
public class LoadoutProbe {
 static int n;static void ck(boolean b,String m){n++;if(!b)throw new AssertionError(m);}
 public static void main(String[] a){
  var l=new ServerLevel();var be=new BlockEntity();be.state=new BlockState(13,4);l.bes.add(be);
  var first=DsLoadoutScan.of(l,1);ck(first.slots.size()==1&&first.slots.get(0).ammunition==4,"classifier actual count");
  ck(DsLoadoutScan.of(l,1)==first&&l.scans==1,"cache avoids repeated scan");
  var other=new ServerLevel();ck(DsLoadoutScan.of(other,1).slots.isEmpty(),"same id in different level cannot inherit racks");
  be.state=new BlockState(13,1);l.tick+=80;
  ck(DsLoadoutScan.of(l,1).slots.get(0).ammunition==1&&l.scans==2,"TTL refresh");
  be.state=new BlockState(13,2);l.tick=1;
  ck(DsLoadoutScan.of(l,1).slots.get(0).ammunition==2&&l.scans==3,"rewound tick invalidates cache");
  be.state=new BlockState(13,0);DsLoadoutScan.invalidate(1);
  ck(DsLoadoutScan.of(l,1).slots.isEmpty(),"exhausted rack cannot be proposed");
  var tube=new HighexplosiveguidedtorpedoblockBlockEntity();tube.state=new BlockState(50,0);l.bes.clear();l.bes.add(tube);
  DsLoadoutScan.invalidate(1);var slot=DsLoadoutScan.of(l,1).slots.get(0);
  ck(!slot.loaded&&slot.ammunition==0,"empty guided tube is not loaded");
  tube.count=3;DsLoadoutScan.invalidate(1);slot=DsLoadoutScan.of(l,1).slots.get(0);
  ck(slot.loaded&&slot.ammunition==3,"guided tube inventory count");
  var ord=new com.yourname.radaraddon.ordnance.OrdinanceCoreBlockEntity();l.bes.clear();l.bes.add(ord);DsLoadoutScan.invalidate(1);
  ck(DsLoadoutScan.of(l,1).slots.get(0).ammunition==-1,"modular readiness unknown, never fabricated one round");
  l.moduleStock=0;DsLoadoutScan.invalidate(1);ck(!DsLoadoutScan.of(l,1).slots.get(0).loaded,"unready modular structure is not loaded");
  l.moduleStock=1;DsLoadoutScan.invalidate(1);ck(DsLoadoutScan.of(l,1).slots.get(0).ammunition==1,"ready modular structure exposes its physical round");
  l.bes.clear();l.extra.add(new LaserPodRackScan.Slot(BlockPos.ZERO,true,3,(byte)14));DsLoadoutScan.invalidate(1);
  ck(DsLoadoutScan.of(l,1).slots.get(0).ammunition==3,"assembled rack count");
  l.extra.clear();l.paletted.add(new LaserPodRackScan.Slot(BlockPos.ZERO,true,1,(byte)44));DsLoadoutScan.invalidate(1);
  ck(DsLoadoutScan.of(l,1).slots.get(0).littleBomb(),"no-BE little bomb reaches AI from palette reader");
  l.host=false;DsWeaponWorldState.forget(1);ck(DsLoadoutScan.of(l,1).slots.isEmpty(),"deleted ship has no stale loadout");
  l.host=true;DsWeaponWorldState.unload(l);ck(DsLoadoutScan.of(l,1).slots.size()==1,"reload rescans real mount");
  System.out.println("PASS "+n+" production scanner assertions");
 }
}'''

def run(files):
    with tempfile.TemporaryDirectory(prefix='acm-r2-scan-') as d:
        root=Path(d);paths=[]
        for name,source in files.items():
            p=root/'src'/name;p.parent.mkdir(parents=True,exist_ok=True);p.write_text(source,encoding='utf-8');paths.append(str(p))
        subprocess.run([str(t.JAVA/'javac.exe'),'-encoding','UTF-8','--release','17','-d',str(root/'out'),*paths],check=True)
        return subprocess.run([str(t.JAVA/'java.exe'),'-ea','-cp',str(root/'out'),'LoadoutProbe'],capture_output=True,text=True)

if __name__ == '__main__':
    result=run(FILES);print(result.stdout+result.stderr,end='')
    if result.returncode:raise SystemExit(result.returncode)
    old=dict(FILES)
    old[B+'deadlystrike/DsLoadoutScan.java']=subprocess.check_output(['git','show','e970a3b9:src/main/java/com/yourname/radaraddon/deadlystrike/DsLoadoutScan.java'],cwd=t.ROOT).decode('utf-8')
    old['LoadoutProbe.java']=r'''import com.yourname.radaraddon.deadlystrike.*;
import net.minecraft.server.level.ServerLevel;import net.minecraft.world.level.block.entity.BlockEntity;
public class LoadoutProbe {public static void main(String[] a){
 var one=new ServerLevel();one.bes.add(new BlockEntity());DsLoadoutScan.of(one,1);
 var two=new ServerLevel();
 if(!DsLoadoutScan.of(two,1).slots.isEmpty())throw new AssertionError("same ship id inherited another world's rack");
}}'''
    result=run(old)
    if result.returncode==0 or "same ship id inherited another world's rack" not in result.stderr:
        raise AssertionError('old scanner counterexample missing: '+result.stdout+result.stderr)
    print('EXPECTED OLD-CODE FAILURE: '+result.stderr.splitlines()[0])
