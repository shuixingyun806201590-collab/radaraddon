"""Execute original ATGM/AA classes and original rocket/cloud transaction methods.

MC world/admission, VS transforms, effects and registry constructors are boundary doubles.
The whole shipping RackNativeFire receipt is used. This does not test in-game animation or flight.
"""
from pathlib import Path
import os, re, subprocess, tempfile
from test_crew_fixed_racks import ROOT, B, CP_FILE, S as BASE

def method(source, signature):
    start=source.index(signature);i=source.index('{',start);depth=1;j=i+1
    while depth:
        if source[j]=='{':depth+=1
        if source[j]=='}':depth-=1
        j+=1
    return source[start:j]

S=dict(BASE)
S['net.minecraft.world.level.LevelAccessor']='''public interface LevelAccessor {
 boolean isClientSide();net.minecraft.world.level.block.entity.BlockEntity getBlockEntity(net.minecraft.core.BlockPos p);
 net.minecraft.world.level.block.state.BlockState getBlockState(net.minecraft.core.BlockPos p);}
'''
S['net.minecraft.world.level.Level']='''public class Level implements LevelAccessor {
 public boolean isClientSide(){return false;}
 public net.minecraft.world.level.block.entity.BlockEntity getBlockEntity(net.minecraft.core.BlockPos p){return ((net.minecraft.server.level.ServerLevel)this).cells.get(p);}
 public net.minecraft.world.level.block.state.BlockState getBlockState(net.minecraft.core.BlockPos p){return ((net.minecraft.server.level.ServerLevel)this).states.get(p);}
 public boolean hasChunkAt(net.minecraft.core.BlockPos p){return ((net.minecraft.server.level.ServerLevel)this).tailLoaded;}
 public void playSound(Object... args){}public void playLocalSound(Object... args){}public void sendBlockUpdated(Object...args){((net.minecraft.server.level.ServerLevel)this).updates++;}}
'''
S['net.minecraft.server.level.ServerLevel']=S['net.minecraft.server.level.ServerLevel'].replace('public boolean live=true,admit=true,campaign;', '''public boolean live=true,admit=true,campaign,signal,tailLoaded=true;public int updates;
 public final net.minecraft.util.RandomSource random=net.minecraft.util.RandomSource.create(7);
 public long getGameTime(){return 500;}public boolean hasNeighborSignal(Object p){return signal;}public void sendParticles(Object...args){}''')
S['net.minecraft.world.level.block.entity.BlockEntity']=S['net.minecraft.world.level.block.entity.BlockEntity'].replace('public boolean removed;','''public boolean removed,nativeAmmo;public int changed;
 private final net.minecraft.nbt.CompoundTag data=new net.minecraft.nbt.CompoundTag();
 public net.minecraft.nbt.CompoundTag getPersistentData(){return data;}public void setChanged(){changed++;}''')
S['net.minecraft.world.entity.projectile.Projectile']=S['net.minecraft.world.entity.projectile.Projectile'].replace('public void setOwner', '''public double x,y,z,dx,dy,dz;public float speed;
 private final net.minecraft.nbt.CompoundTag nbt=new net.minecraft.nbt.CompoundTag();
 public net.minecraft.nbt.CompoundTag getPersistentData(){return nbt;}
 public void setPos(double x,double y,double z){this.x=x;this.y=y;this.z=z;}
 public void shoot(double x,double y,double z,float speed,float spread){dx=x;dy=y;dz=z;this.speed=speed;}
 public void setOwner''')
S['net.minecraft.world.entity.projectile.AbstractArrow']='''public class AbstractArrow extends Projectile {
 public AbstractArrow(net.minecraft.server.level.ServerLevel l){super(l);}public void setBaseDamage(double x){}public void setKnockback(int n){}public void setSilent(boolean v){}}
'''
for name in ['Antitankmissile5tansheEntity','Antitankmissile6tansheEntity','AntiairmissiletansheEntity']:
    S[B+'bread.entity.'+name]=f'''public class {name} extends net.minecraft.world.entity.projectile.AbstractArrow {{
 public {name}(Object type,net.minecraft.server.level.ServerLevel l){{super(l);}}}}'''
S['net.minecraft.core.particles.SimpleParticleType']='public class SimpleParticleType {}'
S['net.minecraft.resources.ResourceLocation']='public class ResourceLocation {public ResourceLocation(String id){}public ResourceLocation(String ns,String path){}}'
S['net.minecraft.core.particles.ParticleTypes']='public class ParticleTypes {public static final SimpleParticleType POOF=new SimpleParticleType();}'
S[B+'bread.init.TestEntry']='public class TestEntry {public Object get(){return new net.minecraft.core.particles.SimpleParticleType();}}'
S[B+'bread.init.MianbaosModernwarfareModEntities']='''public class MianbaosModernwarfareModEntities {
 public static final TestEntry ANTITANKMISSILE_5TANSHE=new TestEntry(),ANTITANKMISSILE_6TANSHE=new TestEntry(),ANTIAIRMISSILETANSHE=new TestEntry();}'''
S[B+'bread.init.MianbaosModernwarfareModParticleTypes']='public class MianbaosModernwarfareModParticleTypes {public static final TestEntry SPARK=new TestEntry();}'
S[B+'bread.init.MianbaosModernwarfareModSounds']='public class MianbaosModernwarfareModSounds {public static final TestEntry COUNTERMEASURE_LAUNCHER=new TestEntry(),APS_OFF=new TestEntry();}'
S['net.minecraftforge.registries.ForgeRegistries']='''public class ForgeRegistries {public static final ForgeRegistries SOUND_EVENTS=new ForgeRegistries();public Object getValue(Object key){return null;}}'''
S[B+'vs2.VsPhysics']=S[B+'vs2.VsPhysics'].replace('public static long shipId', '''public static net.minecraft.world.phys.Vec3 directionToWorld(Object s,net.minecraft.world.phys.Vec3 p,boolean render){return new net.minecraft.world.phys.Vec3(-p.y,p.z,-p.x);}
 public static net.minecraft.world.phys.Vec3 pointToWorld(Object s,net.minecraft.world.phys.Vec3 p,boolean render){return directionToWorld(s,p,render).add(100,200,300);}
 public static long shipId''')
S[B+'vs2.VS2ReflectionHelper']='''public class VS2ReflectionHelper {
 public static boolean isLiveMinecraftLevel(net.minecraft.server.level.ServerLevel l){return l.live;}
 public static Object getShipManagingPos(net.minecraft.server.level.ServerLevel l,net.minecraft.core.BlockPos p){return VsPhysics.shipAt(l,p);}
 public static long getShipId(Object s){return VsPhysics.shipId(s);}
 public static net.minecraft.world.phys.Vec3 getPointWorldVelocity(Object s,Object p){return net.minecraft.world.phys.Vec3.ZERO;}}
'''
S[B+'bread.procedures.BlockPersistentNbt']='''public class BlockPersistentNbt {
 public static double getDouble(net.minecraft.world.level.LevelAccessor l,net.minecraft.core.BlockPos p,String key){var b=l.getBlockEntity(p);return b==null?0:b.getPersistentData().getDouble(key);}}
'''
S[B+'bread.procedures.McreatorArrow']='''public class McreatorArrow {public static net.minecraft.world.entity.projectile.Projectile of(net.minecraft.world.entity.projectile.Projectile p,int a,int b){return p;}}'''
S[B+'bread.procedures.RackVsLaunch']='''public class RackVsLaunch {
 public static double pitchBiasAt(Object l,double x,double y,double z){return 0;}
 public static RackLaunchSpawn resolveSeat(Object l,double x,double y,double z,double p){return new RackLaunchSpawn(x+.5,y+.5,z+1,0,0,1);}
 public static RackLaunchSpawn resolve(Object l,double x,double y,double z,double a,double b,double c){return resolveSeat(l,x,y,z,0);}
 public static void stampShipVelocityBeforeSpawn(Object...args){}}
'''
S[B+'AamDropSafe']='''public class AamDropSafe {public static void markFromRack(Object...a){}public static void flushLaunchDirSync(Object...a){}}'''
S[B+'cannon.TurretRadarBind']='public class TurretRadarBind {public static long lockedShip(Object l,Object p){return 77;}}'
S[B+'bread.cannon.AntiairLauncherTriad']='public class AntiairLauncherTriad {public static final double MUZZLE_ALONG=1.5;}'
S[B+'bread.cannon.AaLauncherAmmo']='''public class AaLauncherAmmo {
 public static int popVariant(net.minecraft.world.level.block.entity.BlockEntity be){int n=be.getPersistentData().getInt("missileammo");if(n<=0)return 0;be.getPersistentData().putInt("missileammo",n-1);return 8;}
 public static void restoreFront(net.minecraft.world.level.block.entity.BlockEntity be,int variant){if(variant!=8)throw new AssertionError();be.getPersistentData().putInt("missileammo",be.getPersistentData().getInt("missileammo")+1);}
 public static void tagMissile(net.minecraft.world.entity.projectile.AbstractArrow a,int v){a.getPersistentData().putInt("variant",v);}}
'''
S[B+'munition.MunitionLoad']=S[B+'munition.MunitionLoad'].replace('public class MunitionLoad {','''public class MunitionLoad {
 public static int aaFired;public static boolean aaReadyToFire(net.minecraft.world.level.block.entity.BlockEntity b){return b.getPersistentData().getInt("missileammo")>0&&b.getBlockState().ready;}
 public static void onAaFiredBe(Object...args){aaFired++;}''')
S[B+'bread.block.entity.FarrocketslauncherheadBlockEntity']=S[B+'bread.block.entity.FarrocketslauncherheadBlockEntity'].replace('public int total()', '''public com.yourname.radaraddon.bread.cannon.FarRocketOps.Kind consumeOne(){if(state.ammo<=0)return null;state.ammo--;return com.yourname.radaraddon.bread.cannon.FarRocketOps.Kind.HE;}
 public void add(com.yourname.radaraddon.bread.cannon.FarRocketOps.Kind k,int n){state.ammo+=n;}
 public void setCooldown(int n){cooldown=n;}public int total()''')
S[B+'bread.block.entity.CountermeasurelauncherBlockEntity']='''public class CountermeasurelauncherBlockEntity extends net.minecraft.world.level.block.entity.BlockEntity {
 public long last,lock;public int aborts;public CountermeasurelauncherBlockEntity(net.minecraft.core.BlockPos p,net.minecraft.world.level.block.state.BlockState s){super(p,s);}
 public int getAmmo(){return state.ammo;}public void setAmmo(int n){state.ammo=n;}public long getLastFireTick(){return last;}
 public void setLastFireTick(long n){last=n;}public void setReloadLockUntil(long n){lock=n;}public void abortPendingLoad(){aborts++;}}
'''
S[B+'guidance.aam.CountermeasureCloud']='public class CountermeasureCloud {public static final String TYPE_BOTH="both";}'
S[B+'guidance.aam.DecoyCloudIndex']='''public class DecoyCloudIndex {public static boolean accept;public static int emitted;
 public static net.minecraft.world.phys.Vec3 shootVel(Object l,net.minecraft.world.phys.Vec3 dir,float speed,float spread){return dir.scale(speed);}
 public static Object spawn(Object...args){if(!accept)return null;emitted++;return new Object();}}
'''
S[B+'LaserPodRackScan']=S[B+'LaserPodRackScan'].replace('return classify(s,p);','''if(be!=null&&be.nativeAmmo){var d=be.getPersistentData();return new Slot((int)(d.getDouble("missile1ammo")+d.getDouble("missile2ammo"))+d.getInt("missileammo"));}return classify(s,p);''')

far=(ROOT/'bread/cannon/FarRocketOps.java').read_text(encoding='utf-8')
cloud=(ROOT/'bread/cannon/CountermeasureLauncherOps.java').read_text(encoding='utf-8')
FAR='''package com.yourname.radaraddon.bread.cannon;
import net.minecraft.core.*;import net.minecraft.server.level.*;import net.minecraft.world.level.*;
import net.minecraft.world.level.block.*;import net.minecraft.world.level.block.state.*;import net.minecraft.world.level.block.entity.*;
import com.yourname.radaraddon.bread.block.entity.*;import com.yourname.radaraddon.bread.procedures.*;
public class FarRocketOps {
 public enum Kind { HE }public static final int WORLD_COOLDOWN=10;public static final double ALONG=2;
 public static Block head=new Block(true,true),tail=new Block(false,false);
 public static boolean isHead(BlockState s){return s!=null&&s.getBlock()==head;}public static boolean isTail(BlockState s){return s!=null&&s.getBlock()==tail;}
 public static Direction facing(BlockState s){return Direction.SOUTH;}
 private static boolean spawn(ServerLevel l,RackLaunchSpawn launch,BlockPos p,Kind k){return RackNativeFire.add(l,p,new net.minecraft.world.entity.projectile.Projectile(l));}
 %METHODS%
}'''.replace('%METHODS%','\n'.join(method(far,s) for s in ['public static boolean hasWorldTail(','public static boolean tryFireWorld(','public static boolean fireCommanded(','private static boolean fireWorld(']))
CLOUD='''package com.yourname.radaraddon.bread.cannon;
import net.minecraft.core.*;import net.minecraft.core.particles.*;import net.minecraft.server.level.*;import net.minecraft.world.level.*;
import net.minecraft.world.level.block.*;import net.minecraft.world.level.block.state.*;import net.minecraft.world.level.block.entity.*;
import net.minecraft.sounds.*;import net.minecraft.util.Mth;import net.minecraft.world.phys.Vec3;
import com.yourname.radaraddon.bread.block.entity.*;import com.yourname.radaraddon.bread.procedures.*;import com.yourname.radaraddon.bread.init.*;
import com.yourname.radaraddon.guidance.aam.*;import com.yourname.radaraddon.vs2.VS2ReflectionHelper;
public class CountermeasureLauncherOps {
 public static final int FIRE_INTERVAL=8,RELOAD_LOCK_TICKS=4800;public static Block cloud=new Block(true,true);
 public static boolean isLauncher(Block b){return b==cloud;}
 public static boolean command(Level l,BlockPos p){return tryFire(l,p,false);}
 %METHOD%
}'''.replace('%METHOD%',method(cloud,'private static boolean tryFire('))
S.pop(B+'bread.cannon.FarRocketOps')

TEST='''package com.yourname.radaraddon.bread.cannon;
import net.minecraft.server.level.*;import net.minecraft.core.*;import net.minecraft.world.phys.Vec3;
import net.minecraft.world.level.block.*;import net.minecraft.world.level.block.state.*;import net.minecraft.world.level.block.entity.*;
import net.minecraft.world.entity.projectile.*;import com.yourname.radaraddon.*;import com.yourname.radaraddon.crew.*;
import com.yourname.radaraddon.bread.procedures.*;import com.yourname.radaraddon.bread.block.entity.*;
public class NativeRackTest {
 static int checks;static void ok(boolean b,String why){checks++;if(!b)throw new AssertionError(why);}
 static void near(double a,double b,String why){ok(Math.abs(a-b)<1e-8,why+" "+a+" / "+b);}
 static BlockEntity put(ServerLevel l,BlockPos p,Block b){var s=new BlockState(b,0);l.states.put(p,s);var be=new BlockEntity(p,s);l.cells.put(p,be);return be;}
 public static void main(String[] args){
  var l=new ServerLevel();var player=new ServerPlayer(l);CrewGun.operator=player;var p=new BlockPos(1,3,5);var be=put(l,p,new Block(true,true));be.nativeAmmo=true;
  LaserPodRackScan.route=(lv,at)->{AgmmissilemixedrackgoProcedure.execute(lv,at.getX(),at.getY(),at.getZ());return true;};
  for(String key:new String[]{"missile1ammo","missile2ammo"}){
   be.getPersistentData().putDouble(key,2);l.admit=false;int changed=be.changed;
   ok(!RackNativeFire.fire(l,p,player)&&be.getPersistentData().getDouble(key)==2&&be.changed==changed,"original mixed ATGM reject preserves selected inventory "+key);
   l.admit=true;ok(RackNativeFire.fire(l,p,player)&&be.getPersistentData().getDouble(key)==1&&be.changed==changed+1,"original ATGM commit once "+key);
   ok(l.last.getClass().getSimpleName().equals(key.equals("missile1ammo")?"Antitankmissile6tansheEntity":"Antitankmissile5tansheEntity"),"original subtype remains selected");
   ok(((Projectile)l.last).owner==player,"actual operator stamped into original ATGM");be.getPersistentData().putDouble(key,0);
  }
  be.getPersistentData().putDouble("missile1ammo",2);be.getPersistentData().putDouble("missile2ammo",2);int adds=l.adds;
  ok(!RackNativeFire.fire(l,p,player)&&l.adds==adds,"native invalid mixed-type inventory not replaced by invented launch");be.getPersistentData().putDouble("missile1ammo",0);be.getPersistentData().putDouble("missile2ammo",0);
  be.getPersistentData().putInt("missileammo",2);be.getPersistentData().putString(AntiairLauncherMountFire.CHANNEL_KEY,"native-channel");
  LaserPodRackScan.route=(lv,at)->AntiairLauncherMountFire.fireWorld(lv,lv.cells.get(at),Direction.EAST);
  l.ships.put(p,1L);l.admit=false;int fired=com.yourname.radaraddon.munition.MunitionLoad.aaFired;
  ok(!RackNativeFire.fire(l,p,player)&&be.getPersistentData().getInt("missileammo")==2&&fired==com.yourname.radaraddon.munition.MunitionLoad.aaFired,"native AA rejected admission restores front variant and arming state");
  l.admit=true;ok(RackNativeFire.fire(l,p,player)&&be.getPersistentData().getInt("missileammo")==1&&com.yourname.radaraddon.munition.MunitionLoad.aaFired==fired+1,"native AA success consumes once");
  var aa=(AbstractArrow)l.last;double norm=Math.sqrt(1+.05*.05),dx=1/norm,dy=.05/norm;
  near(aa.x,100-(3.5+dy*1.5),"transformed muzzle x");near(aa.y,205.5,"transformed muzzle y");near(aa.z,300-(1.5+dx*1.5),"transformed muzzle z");
  near(aa.dx,-dy,"transformed pitch");near(aa.dy,0,"transformed yaw");near(aa.dz,-dx,"transformed axis");
  ok(aa.getPersistentData().getLong("target_ship")==77&&aa.getPersistentData().getString(AntiairLauncherMountFire.CHANNEL_KEY).equals("native-channel")&&aa.getPersistentData().getInt("variant")==8,"native AA target/channel/variant retained");
  ok(!AntiairLauncherMountFire.fireWorld(l,new BlockEntity(p,be.state),Direction.EAST),"stale world BE refused");
  CrewGun.owned=false;l.ships.remove(p);ok(AntiairLauncherMountFire.fireWorld(l,be,Direction.NORTH),"original uncrewed world entry works");aa=(AbstractArrow)l.last;
  near(aa.x,1.5,"land muzzle x");near(aa.z,5.5-dx*1.5,"land muzzle z");CrewGun.owned=true;
  var hp=new BlockPos(8,4,8);put(l,hp,FarRocketOps.head);var head=new FarrocketslauncherheadBlockEntity(hp,l.states.get(hp));head.state.ammo=2;l.cells.put(hp,head);put(l,hp.north(),FarRocketOps.tail);
  l.admit=false;int updates=l.updates;ok(!RackNativeFire.fire(l,hp,player)&&head.total()==2&&head.cooldown==0&&l.updates==updates,"native head reject restores inventory without cooldown/snapshot commit");
  l.admit=true;ok(RackNativeFire.fire(l,hp,player)&&head.total()==1&&head.cooldown==FarRocketOps.WORLD_COOLDOWN,"native commanded head fires without redstone");
  head.cooldown=0;CrewGun.owned=false;ok(!FarRocketOps.tryFireWorld(l,hp)&&head.total()==1,"original redstone path still requires signal");l.signal=true;
  l.tailLoaded=false;ok(!FarRocketOps.tryFireWorld(l,hp)&&head.total()==1,"unloaded tail refused without block lookup");l.tailLoaded=true;
  ok(FarRocketOps.tryFireWorld(l,hp)&&head.total()==0,"original powered path still works");CrewGun.owned=true;
  var cp=new BlockPos(10,2,10);put(l,cp,CountermeasureLauncherOps.cloud);var cm=new CountermeasurelauncherBlockEntity(cp,l.states.get(cp));cm.state.ammo=2;l.cells.put(cp,cm);
  LaserPodRackScan.route=(lv,at)->CountermeasureLauncherOps.command(lv,at);
  com.yourname.radaraddon.guidance.aam.DecoyCloudIndex.accept=false;ok(!RackNativeFire.fire(l,cp,player)&&cm.getAmmo()==2&&cm.last==0&&cm.lock==0&&cm.aborts==0,"cloud insertion reject preserves ammo and reload transaction");
  com.yourname.radaraddon.guidance.aam.DecoyCloudIndex.accept=true;ok(RackNativeFire.fire(l,cp,player)&&cm.getAmmo()==1&&cm.last==500&&cm.lock==5300&&cm.aborts==1,"native accepted cloud emits receipt then commits once");
  ok(!RackNativeFire.fire(l,cp,player)&&cm.getAmmo()==1,"native cloud fire interval cannot be bypassed");
  System.out.println("PASS "+checks+" original native ATGM/AA/rocket/cloud transaction checks (explicit runtime boundaries)");
 }
}'''

def run(mutation=None):
    files={p:(ROOT/p).read_text(encoding='utf-8') for p in ['bread/cannon/RackNativeFire.java','bread/cannon/RackNativeShot.java',
        'bread/procedures/AgmmissilemixedrackgoProcedure.java','bread/cannon/AntiairLauncherMountFire.java']}
    files.update({'FarRocketOps.java':FAR,'CountermeasureLauncherOps.java':CLOUD,'NativeRackTest.java':TEST})
    if mutation:
        name,old,new=mutation;assert old in files[name];files[name]=files[name].replace(old,new,1)
    cp=CP_FILE.read_text(encoding='utf-8').strip()
    with tempfile.TemporaryDirectory(prefix='crew-native-') as tmp:
        sources=[];work=Path(tmp)
        for name,body in S.items():
            package,simple=name.rsplit('.',1);p=work/(name.replace('.','/')+'.java');p.parent.mkdir(parents=True,exist_ok=True)
            p.write_text(f'package {package};\n{body}',encoding='utf-8');sources.append(str(p))
        for name,body in files.items():
            p=work/name;p.parent.mkdir(parents=True,exist_ok=True);p.write_text(body,encoding='utf-8');sources.append(str(p))
        r=subprocess.run(['javac','-encoding','UTF-8','-cp',cp,'-d',tmp,*sources],capture_output=True,text=True,encoding='utf-8');assert not r.returncode,r.stderr
        return subprocess.run(['java','-cp',tmp+os.pathsep+cp,B+'bread.cannon.NativeRackTest'],capture_output=True,text=True,encoding='utf-8')

def main():
    scan=(ROOT/'LaserPodRackScan.java').read_text(encoding='utf-8')
    dispatch=method(scan,'public static boolean fire(')
    names=sorted(set(re.findall(r'(\w+Procedure)\.execute\(',dispatch)))
    assert len(names)==30,names
    for name in names:
        source=(ROOT/f'bread/procedures/{name}.java').read_text(encoding='utf-8')
        assert 'RackNativeFire.blocked' in source,name
        assert not re.search(r'\.addFreshEntity\(',source),name
        assert 'RackNativeFire.add' in source or 'AntiairLauncherMountFire.fireWorld' in source,name
    print('PASS 30 original procedure admission/ownership source contracts (not runtime coverage)')
    r=run();print(r.stdout,end='');assert not r.returncode,r.stderr
    mutants=[
        ('FarRocketOps.java','be.add(kind,1);',''),
        ('bread/cannon/AntiairLauncherMountFire.java','AaLauncherAmmo.restoreFront(be, variant);',''),
        ('bread/cannon/AntiairLauncherMountFire.java','from=com.yourname.radaraddon.vs2.VsPhysics.pointToWorld(ship,from,false);',''),
        ('CountermeasureLauncherOps.java','if (DecoyCloudIndex.spawn(sl, at, vel, CountermeasureCloud.TYPE_BOTH, sid) == null) return false;','DecoyCloudIndex.spawn(sl, at, vel, CountermeasureCloud.TYPE_BOTH, sid);'),
        ('bread/procedures/AgmmissilemixedrackgoProcedure.java','if (!com.yourname.radaraddon.bread.cannon.RackNativeFire.add(projectileLevel, BlockPos.containing(x, y, z), _entityToSpawn)) return;','com.yourname.radaraddon.bread.cannon.RackNativeFire.add(projectileLevel, BlockPos.containing(x, y, z), _entityToSpawn);'),
    ]
    for m in mutants:
        r=run(m);assert r.returncode and 'AssertionError' in r.stderr,(m,r.stdout,r.stderr)
        print('KILLED',m[0],m[1][:100])

if __name__=='__main__':main()
