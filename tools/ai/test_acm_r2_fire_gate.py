"""Execute production DsFireGate/DsLaunchContext with injectable world/rack boundaries.

The old-code probe transplants the unchanged baseline tryLittleBomb + spawnLittleBomb
methods into the same fixture. It is a regression counterexample, not Minecraft QA.
"""
from pathlib import Path
import subprocess
import tempfile
import re
import sys
from test_ds_learning_weapon import STUBS as BASE, JAVA

ROOT = Path(__file__).resolve().parents[2]
SRC = ROOT / 'src/main/java/com/yourname/radaraddon'
B = 'com/yourname/radaraddon/'
STUBS = {k: v for k, v in BASE.items() if k in (
    'net/minecraft/world/phys/Vec3.java', 'net/minecraft/world/phys/AABB.java')}

def stub(name, body):
    package, simple = name.rsplit('/', 1)
    STUBS[name + '.java'] = 'package ' + package.replace('/', '.') + '; ' + body

stub('net/minecraft/core/BlockPos', '''public record BlockPos(int x,int y,int z) {
 public static final BlockPos ZERO=new BlockPos(0,0,0); public BlockPos immutable(){return this;}
 public int getX(){return x;}public int getY(){return y;}public int getZ(){return z;}}''')
stub('net/minecraft/nbt/CompoundTag', '''public class CompoundTag {
 private final java.util.Map<String,Object> m=new java.util.HashMap<>();
 public void putLong(String k,long v){m.put(k,v);}public long getLong(String k){return ((Number)m.getOrDefault(k,0L)).longValue();}
 public void putBoolean(String k,boolean v){m.put(k,v);}public boolean getBoolean(String k){return Boolean.TRUE.equals(m.get(k));}
 public void putString(String k,String v){m.put(k,v);}public boolean contains(String k){return m.containsKey(k);}}''')
stub('net/minecraft/world/level/Level', 'public class Level {}')
stub('net/minecraft/world/entity/Entity', '''public class Entity {
 public final net.minecraft.server.level.ServerLevel world; public boolean removed;
 private final java.util.UUID id=java.util.UUID.randomUUID();private final net.minecraft.nbt.CompoundTag tag=new net.minecraft.nbt.CompoundTag();
 public Entity(net.minecraft.server.level.ServerLevel l){world=l;}public java.util.UUID getUUID(){return id;}
 public net.minecraft.world.level.Level level(){return world;}public boolean isRemoved(){return removed;}
 public net.minecraft.nbt.CompoundTag getPersistentData(){return tag;}public void setPos(double x,double y,double z){}
 public net.minecraft.world.phys.Vec3 getDeltaMovement(){return new net.minecraft.world.phys.Vec3(1,0,0);}}''')
stub('net/minecraft/world/entity/projectile/Projectile', '''public class Projectile extends net.minecraft.world.entity.Entity {
 public Projectile(net.minecraft.server.level.ServerLevel l){super(l);}public void shoot(double x,double y,double z,float a,float b){}}''')
stub('net/minecraft/world/level/block/entity/BlockEntity', 'public class BlockEntity {}')
stub('net/minecraft/server/level/ServerLevel', '''public class ServerLevel extends net.minecraft.world.level.Level {
 public long tick=100;public boolean host=true,available=true,admit=true,claims=true,boom=false,logical=false;
 public int ammo=1,attempts;public com.yourname.radaraddon.deadlystrike.DsLoadout load;
 public final java.util.Map<java.util.UUID,net.minecraft.world.entity.Entity> entities=new java.util.HashMap<>();
 public long getGameTime(){return tick;}public net.minecraft.world.entity.Entity getEntity(java.util.UUID id){return entities.get(id);}
 public net.minecraft.world.level.block.entity.BlockEntity getBlockEntity(net.minecraft.core.BlockPos p){return rail;}
 public com.yourname.radaraddon.fleet.MineRailBlockEntity rail;
 public boolean addFreshEntity(net.minecraft.world.entity.Entity e){
  attempts++;com.yourname.radaraddon.deadlystrike.DsLaunchContext.stampIfPending(e);
  if(!admit)return false;entities.put(e.getUUID(),e);return true;}
 public boolean launch(){if(ammo<=0)return false;var e=new net.minecraft.world.entity.projectile.Projectile(this);
  boolean ok=addFreshEntity(e);if(ok)ammo--;if(boom)throw new IllegalStateException("after launch");return claims;}
}''')
stub(B+'deadlystrike/DsShotReceipts', 'public class DsShotReceipts {public static long admitted(net.minecraft.server.level.ServerLevel l,long h,long t,java.util.UUID b,String w){return 0;}}')
stub(B+'deadlystrike/DsLearnHits', 'public class DsLearnHits {public static void stamp(net.minecraft.world.entity.Entity e,long s){}}')
stub(B+'deadlystrike/DsWeaponCooldowns', 'public class DsWeaponCooldowns {public static DsWeaponCooldowns get(net.minecraft.server.level.ServerLevel l){return new DsWeaponCooldowns();}public boolean cooling(long s,long t){return false;}public void fired(long s,long t,long u){}}')
stub(B+'bread/cannon/SmokeLauncherOps','public class SmokeLauncherOps {public static boolean tryFireCommanded(net.minecraft.server.level.ServerLevel l,net.minecraft.core.BlockPos p){return l.launch();}}')
stub(B+'airborne/PendingPgBind','public class PendingPgBind {public static void begin(net.minecraft.world.phys.Vec3 v,long target,long shot){}public static void end(){}}')
stub(B+'guidance/aam/IrLaunchCueService', 'public class IrLaunchCueService {public static boolean captured=true;public static long target=2;public static Result evaluateAutonomous(net.minecraft.server.level.ServerLevel l,net.minecraft.core.BlockPos p,byte k){return new Result();}public static class Result {public long targetId=target,shotId=1;public boolean captured(){return captured;}}}')
stub(B+'GuidanceMode', 'public enum GuidanceMode {PROPORTIONAL}')
stub(B+'RadarAddonMod', '''public class RadarAddonMod {public static final Logger LOGGER=new Logger();
 public static class Logger {public void warn(String s,Object...o){}}}''')
stub(B+'LaserPodRackScan', '''public class LaserPodRackScan {public static boolean fire(net.minecraft.server.level.ServerLevel l,net.minecraft.core.BlockPos p){return l.launch();}}''')
stub(B+'bread/cannon/ContraptionRackAccess', '''public class ContraptionRackAccess {public static boolean tryFire(net.minecraft.server.level.ServerLevel l,net.minecraft.core.BlockPos p){return false;}}''')
stub(B+'vs2/VS2ReflectionHelper', '''public class VS2ReflectionHelper {public static boolean isLiveMinecraftLevel(Object l){return true;}
 public static Object getShipManagingPos(net.minecraft.server.level.ServerLevel l,net.minecraft.core.BlockPos p){return l.host?l:null;}
 public static long getShipId(Object s){return s==null?0:1;}public static Object getLoadedShipById(net.minecraft.server.level.ServerLevel l,long id){return l.available?l:null;}
 public static Object getShipById(net.minecraft.server.level.ServerLevel l,long id){return l.available?l:null;}
 public static net.minecraft.server.level.ServerLevel resolveShipyardLevel(Object s,net.minecraft.server.level.ServerLevel l){return l;}
 public static net.minecraft.world.phys.Vec3 getShipPos(Object s){return s==null?null:net.minecraft.world.phys.Vec3.ZERO;}
 public static net.minecraft.world.phys.Vec3 getShipNose(Object s){return s==null?null:new net.minecraft.world.phys.Vec3(1,0,0);}
 public static net.minecraft.world.phys.Vec3 getShipVelocity(Object s){return net.minecraft.world.phys.Vec3.ZERO;}public static net.minecraft.world.phys.Vec3 getShipForward(Object s){return getShipNose(s);}}''')
stub(B+'deadlystrike/DsEngagePolicy', '''public class DsEngagePolicy {public boolean allowRack=true;
 public boolean allowed=true;public int lockTicks=5,cooldownTicks=40;
 public boolean allows(DsWeaponSlot s){return allowed&&s.loaded;}}''')
stub(B+'deadlystrike/DsPolicyStore', '''public class DsPolicyStore {public static final DsEngagePolicy P=new DsEngagePolicy();public static DsEngagePolicy policy(long id){return P;}}''')
stub(B+'deadlystrike/DsLoadoutScan', '''public class DsLoadoutScan {
 public static DsLoadout of(net.minecraft.server.level.ServerLevel l,long id){return l.load==null?DsLoadout.empty(id,l.tick):l.load;}
 public static void invalidate(long id){DsWeaponWorldState.invalidateLoadout(id);}}''')
stub(B+'bench/BenchAcmGate', 'public class BenchAcmGate {public static boolean hold;public static boolean holdWeapons(long id){return hold;}}')
stub(B+'bench/BenchShotKind', 'public enum BenchShotKind {LITTLE_BOMB_GATE,AGM_GATE}')
stub(B+'bench/BenchShotCounter', '''public class BenchShotCounter {
 public static int count;public static void inc(BenchShotKind k,long id){count++;}public static boolean pass(BenchShotKind k,long id,boolean b){if(b)count++;return b;}}''')
stub(B+'ordnance/OrdinanceFirePlan', '''public class OrdinanceFirePlan {
 public static OrdinanceFirePlan sam(com.yourname.radaraddon.GuidanceMode m,long id,Object n){return new OrdinanceFirePlan();}
 public static OrdinanceFirePlan cic(boolean b,long id,Object n){return new OrdinanceFirePlan();}}''')
stub(B+'ordnance/OrdinanceLaunch', '''public class OrdinanceLaunch {public static int aiStock(net.minecraft.server.level.ServerLevel l,net.minecraft.core.BlockPos p){return l.ammo>0?1:0;}public static boolean tryFire(net.minecraft.server.level.ServerLevel l,net.minecraft.core.BlockPos p,OrdinanceFirePlan f){return l.launch();}}''')
stub(B+'eo/OpticalAiLaunches', '''public class OpticalAiLaunches {
 public static boolean lock=true,laser=false;
 public static Object requestLaser(net.minecraft.server.level.ServerLevel l,net.minecraft.core.BlockPos p,net.minecraft.world.phys.Vec3 o,net.minecraft.world.phys.Vec3 a,long host,long target){return laser?new Object():null;}
 public static Object request(net.minecraft.server.level.ServerLevel l,net.minecraft.core.BlockPos p,net.minecraft.world.phys.Vec3 o,net.minecraft.world.phys.Vec3 a,long id){return lock?new Object():null;}
 public static void consumed(net.minecraft.server.level.ServerLevel l,net.minecraft.core.BlockPos p){}}''')
stub(B+'eo/OpticalWeaponService', '''public class OpticalWeaponService {
 public static boolean owns(net.minecraft.world.entity.Entity e){return false;}
 public static net.minecraft.world.phys.Vec3 rackOrigin(net.minecraft.server.level.ServerLevel l,net.minecraft.core.BlockPos p){return net.minecraft.world.phys.Vec3.ZERO;}
 public static net.minecraft.world.phys.Vec3 rackDirection(net.minecraft.server.level.ServerLevel l,net.minecraft.core.BlockPos p){return new net.minecraft.world.phys.Vec3(1,0,0);}
 public static net.minecraft.world.entity.Entity fireUsing(net.minecraft.server.level.ServerLevel l,net.minecraft.core.BlockPos p,Object c,java.util.function.BooleanSupplier s){
 if(!s.getAsBoolean())return null;return l.entities.values().stream().findFirst().orElse(null);}}''')
stub(B+'munition/runtime/MunitionRuntime', '''public class MunitionRuntime {public static Object live(net.minecraft.world.entity.Entity e){return ((net.minecraft.server.level.ServerLevel)e.level()).logical?e:null;}}''')
stub(B+'BreadMissileVsSafety', 'public class BreadMissileVsSafety {public static void rememberLaunchContext(net.minecraft.world.entity.Entity e){}}')
stub(B+'guidance/ArmSeeker', '''public class ArmSeeker {
 public static final String NBT_PREFER_SHIP="prefer",NBT_SEEK_DX="seek";
 public static void storeSeekDir(net.minecraft.world.entity.Entity e,net.minecraft.world.phys.Vec3 v){}
 public static boolean tryAutonomousAcquire(net.minecraft.world.entity.Entity e){return true;}}''')
stub(B+'airborne/AirbornePgBoard', '''public class AirbornePgBoard {public static net.minecraft.world.entity.Entity last;
 public static void applyGps(net.minecraft.world.entity.Entity e,net.minecraft.world.phys.Vec3 v){last=e;}}''')
stub(B+'torpedo/TorpedoOps', '''public class TorpedoOps {public static boolean tryAirDrop(net.minecraft.server.level.ServerLevel l,net.minecraft.core.BlockPos p){return l.launch();}}''')
stub(B+'vs2/VsPhysics', '''public class VsPhysics {public static double mass(Object o){return 1000;}public static void applyForce(Object o,net.minecraft.world.phys.Vec3 v){}}''')
stub(B+'fleet/MineRailBlockEntity', '''public class MineRailBlockEntity extends net.minecraft.world.level.block.entity.BlockEntity {public boolean requestAi(){return true;}public boolean requestAi(long h,String a,String t,int line){return requestAi();}public int observedRounds(){return 1;}}''')
# Boundary fixtures for the unchanged old bomb fallback counterexample only.
stub(B+'bread/entity/LittlebombEntity', '''public class LittlebombEntity extends net.minecraft.world.entity.projectile.Projectile {public LittlebombEntity(Object type,net.minecraft.server.level.ServerLevel l){super(l);}}''')
stub(B+'bread/init/MianbaosModernwarfareModEntities', '''public class MianbaosModernwarfareModEntities {public static final java.util.function.Supplier<Object> LITTLEBOMB=Object::new;}''')
stub(B+'bread/procedures/McreatorArrow', '''public class McreatorArrow {public static <T>T of(T e,int a,int b){return e;}}''')
stub(B+'bread/procedures/RackLaunchSpawn', '''public record RackLaunchSpawn(double x,double y,double z,double dx,double dy,double dz) {}''')
stub(B+'bread/procedures/RackVsLaunch', '''public class RackVsLaunch {
 public static RackLaunchSpawn resolveBombDrop(net.minecraft.server.level.ServerLevel l,int x,int y,int z){return new RackLaunchSpawn(0,0,0,0,-1,0);}
 public static void tagBombDrop(net.minecraft.world.entity.Entity e,net.minecraft.server.level.ServerLevel l,net.minecraft.core.BlockPos p,RackLaunchSpawn s){}}''')

HARNESS = r'''
import com.yourname.radaraddon.deadlystrike.*;
import com.yourname.radaraddon.bench.*;
import com.yourname.radaraddon.deadlystrike.v2.*;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.Vec3;
public class R2FireGateProbe {
 static int n;static void ck(boolean v,String m){n++;if(!v)throw new AssertionError(m);}
 static ServerLevel world(int kind){var l=new ServerLevel();if(kind>=0)l.load=new DsLoadout(1,100,false,java.util.List.of(new DsWeaponSlot(DsWeaponChannel.RACK,BlockPos.ZERO,kind,true)));return l;}
 public static void main(String[] args){
  var p=BlockPos.ZERO;
  var empty=world(-1);
  ck(!DsFireGate.tryLittleBomb(empty,p,2)&&empty.attempts==0,"unmounted bomber must not create a round");
  ck(!DsFireGate.tryAgm(empty,p,2)&&empty.attempts==0,"unmounted AGM");
  ck(!DsFireGate.tryAiJdam(empty,p,2,new Vec3(2,3,4))&&empty.attempts==0,"unmounted JDAM");
  ck(!DsFireGate.tryAiArm(empty,p,2,p)&&empty.attempts==0,"unmounted ARM");
  ck(!DsFireGate.tryAirTorpedo(empty,p,2)&&empty.attempts==0,"unmounted torpedo");
  ck(!DsFireGate.tryAiAirMine(empty,p,2,3,2)&&empty.attempts==0,"unmounted mine");
  for(int kind:new int[]{44,7,13,14,15,4,50,36}){
   var l=world(kind);boolean ok=launch(l,kind);ck(ok&&l.ammo==0&&l.attempts==1,"one mounted launch "+kind);
   ck(!launch(l,kind)&&l.attempts==1,"cooldown blocks repeated proposal "+kind);
   l.tick+=50;ck(!launch(l,kind)&&l.entities.size()==1,"exhaustion never creates a second round "+kind);
   var e=l.entities.values().iterator().next();ck(e.getPersistentData().getLong(DsLaunchContext.NBT_HOST_SHIP)==1 || kind==50,"launch host "+kind);
  }
  ck(!DsFireGate.tryAiAirMine(world(36),p,1,2,2),"MK62 intent cannot substitute a different dispenser warhead");
  var reject=world(44);reject.admit=false;
  ck(!DsFireGate.tryLittleBomb(reject,p,2)&&reject.ammo==1,"canceled admission not FIRED");
  ck(!DsFireGate.cooling(reject,1,DsPolicyStore.P),"failed launch does not start cooldown");
  reject.admit=true;ck(DsFireGate.tryLittleBomb(reject,p,2),"retry after rejection");
  var partial=world(44);partial.boom=true;
  ck(DsFireGate.tryLittleBomb(partial,p,2)&&partial.attempts==1,"exception after admission cannot cause duplicate retry");
  var veto=world(44);DsPolicyStore.P.allowed=false;
  ck(!DsFireGate.tryLittleBomb(veto,p,2)&&veto.attempts==0,"policy veto");DsPolicyStore.P.allowed=true;
  BenchAcmGate.hold=true;ck(!DsFireGate.tryLittleBomb(veto,p,2)&&veto.attempts==0,"staging hold");BenchAcmGate.hold=false;
  var agm=world(7);com.yourname.radaraddon.eo.OpticalAiLaunches.lock=false;
  ck(!DsFireGate.tryAgm(agm,p,2)&&agm.attempts==0,"optical lock lost");com.yourname.radaraddon.eo.OpticalAiLaunches.lock=true;
  var a=world(44);var b=world(44);DsFireGate.markFired(a,1,DsPolicyStore.P);
  ck(!DsFireGate.cooling(b,1,DsPolicyStore.P),"same ship id in another world has no inherited cooldown");
  ck(!DsFireGate.lockHeld(a,1,2,DsPolicyStore.P),"lock begins");a.tick+=5;
  ck(DsFireGate.lockHeld(a,1,2,DsPolicyStore.P)&&!DsFireGate.lockHeld(b,1,2,DsPolicyStore.P),"lock age isolated");
  a.tick=1;ck(!DsFireGate.lockHeld(a,1,2,DsPolicyStore.P),"rewound time restarts lock");
  DsWeaponWorldState.unload(a);ck(!DsFireGate.cooling(a,1,DsPolicyStore.P),"unload clears transient state");
  DsFireGate.markFired(a,1,DsPolicyStore.P);DsWeaponWorldState.forget(1);ck(!DsFireGate.cooling(a,1,DsPolicyStore.P),"ship retirement forgets state");
  DsFireGate.markFired(a,1,DsPolicyStore.P);DsWeaponWorldState.clear();ck(!DsFireGate.cooling(a,1,DsPolicyStore.P),"stop clears caches");
  b.available=false;ck(!DsFireGate.noseOn(b,1,2),"unknown geometry is not aligned");
  var gps=world(4);ck(DsFireGate.tryAiJdam(gps,p,2,new Vec3(2,3,4)),"GPS mounted launch");
  ck(com.yourname.radaraddon.airborne.AirbornePgBoard.last==gps.entities.values().iterator().next(),"GPS binds the exact newly admitted projectile");
  var arm=world(15);ck(DsFireGate.tryAiArm(arm,p,2,p),"ARM mounted launch");
  var e=arm.entities.values().iterator().next();ck(e.getPersistentData().getLong("prefer")==2&&e.getPersistentData().getLong("target_ship")==0,"ARM seeker preference is not a radar track");
  var snap=new DsSituationSnapshot(100,"test",null,null,false,false,false,true,true,0,2,3,4);
  var proposal=new DsActionProposal("a","m",DsActionKind.BOMB_RELEASE,"g2",java.util.List.of("WEAPON"),1,0,true,0);
  var mounted=world(44);var driver=new DsSurfaceDriver(mounted,1);
  ck(driver.apply(proposal,snap).kind==DsReceiptKind.FIRED&&mounted.ammo==0,"production adapter to gate to admitted entity to FIRED");
  var blocked=world(44);blocked.admit=false;
  ck(new DsSurfaceDriver(blocked,1).apply(proposal,snap).kind==DsReceiptKind.BLOCKED,"adapter canceled spawn receipt");
  ck(driver.apply(null,snap).kind==DsReceiptKind.BLOCKED,"null proposal is a blocked receipt");
  var rail=world(51);rail.rail=new com.yourname.radaraddon.fleet.MineRailBlockEntity();
  snap=snap.withJoint(new DsJointView("r2",0,Double.NaN,false,false,null,false));DsMineLines.freeze("r2",1,0,0,1,0);
  var mine=new DsActionProposal("a","m",DsActionKind.MINE_DROP,"LINE:1",java.util.List.of("WEAPON"),1,0,true,0);
  ck(new DsSurfaceDriver(rail,1).apply(mine,snap).kind==DsReceiptKind.ACCEPTED&&rail.attempts==0,"queued mine animation is ACCEPTED, never FIRED");
  ck(new DsWeaponSlot(DsWeaponChannel.RACK,p,13,true,0).loaded==false,"zero ammunition overrides optimistic presence");
  ck(new DsWeaponSlot(DsWeaponChannel.ORDINANCE,p,35,true).ammunition==-1,"unknown modular ammunition remains unknown");
  System.out.println("PASS "+n+" production gate and adapter assertions");
 }
 static boolean launch(ServerLevel l,int k){return switch(k){
 case 44->DsFireGate.tryLittleBomb(l,BlockPos.ZERO,2);
 case 7->DsFireGate.tryAgm(l,BlockPos.ZERO,2);
 case 13,14->DsFireGate.tryAirRackExact(l,BlockPos.ZERO,2,k==13);
 case 15->DsFireGate.tryAiArm(l,BlockPos.ZERO,2,BlockPos.ZERO);
 case 4->DsFireGate.tryAiJdam(l,BlockPos.ZERO,2,new Vec3(1,2,3));
 case 50->DsFireGate.tryAirTorpedo(l,BlockPos.ZERO,2);
 default->DsFireGate.tryAirMine(l,BlockPos.ZERO);};}
}'''

def method(s, signature):
    start = s.index(signature)
    pos = s.index('{', start) + 1
    depth = 1
    while depth:
        if s[pos] == '{': depth += 1
        elif s[pos] == '}': depth -= 1
        pos += 1
    return s[start:pos]

def run(old=False, extra=None, harness=HARNESS):
    files = dict(STUBS)
    for name in ['DsFireGate','DsLaunchContext','DsWeaponWorldState','DsLoadout','DsWeaponSlot','DsWeaponChannel','DsSurfaceDriver']:
        files[B+'deadlystrike/'+name+'.java'] = (SRC/'deadlystrike'/(name+'.java')).read_text(encoding='utf-8')
    for path in (SRC/'deadlystrike/v2').rglob('*.java'):
        files[B+'deadlystrike/v2/'+path.relative_to(SRC/'deadlystrike/v2').as_posix()] = path.read_text(encoding='utf-8')
    if old:
        baseline = subprocess.check_output(['git','show','e970a3b9:src/main/java/com/yourname/radaraddon/deadlystrike/DsFireGate.java'], cwd=ROOT).decode('utf-8')
        key=B+'deadlystrike/DsFireGate.java'
        new=files[key]
        new=new.replace(method(new,'public static boolean tryLittleBomb('),method(baseline,'public static boolean tryLittleBomb('))
        new=new.replace('public final class DsFireGate {','public final class DsFireGate {\n'+method(baseline,'private static boolean spawnLittleBomb('))
        imports='import net.minecraft.world.entity.projectile.Projectile;\n'+'\n'.join('import '+B.replace('/','.')+c+';' for c in ['bread.entity.LittlebombEntity','bread.init.MianbaosModernwarfareModEntities','bread.procedures.McreatorArrow','bread.procedures.RackVsLaunch','bread.procedures.RackLaunchSpawn'])
        files[key]=new.replace('import com.yourname.radaraddon.GuidanceMode;',imports+'\nimport com.yourname.radaraddon.GuidanceMode;')
    if extra:files.update(extra)
    files['R2FireGateProbe.java']=harness
    with tempfile.TemporaryDirectory(prefix='acm-r2-gate-') as d:
        out=Path(d);paths=[]
        for name,source in files.items():
            path=out/'src'/name;path.parent.mkdir(parents=True,exist_ok=True);path.write_text(source,encoding='utf-8');paths.append(str(path))
        compile=subprocess.run([str(JAVA/'javac.exe'),'-encoding','UTF-8','--release','17','-d',str(out/'out'),*paths],capture_output=True,text=True)
        if compile.returncode: raise RuntimeError(compile.stderr)
        r=subprocess.run([str(JAVA/'java.exe'),'-ea','-cp',str(out/'out'),'R2FireGateProbe'],capture_output=True,text=True)
        return r.returncode,r.stdout+r.stderr

if __name__=='__main__':
    code,msg=run();print(msg,end='')
    if code:sys.exit(code)
    code,msg=run(True)
    if not code or 'unmounted bomber must not create a round' not in msg:raise AssertionError('baseline counterexample not reproduced: '+msg)
    print('EXPECTED OLD-CODE FAILURE: '+msg.splitlines()[0])
