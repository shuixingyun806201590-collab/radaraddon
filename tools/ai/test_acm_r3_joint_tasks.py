"""Execute production task lifecycle, radio persistence, reservations and arbitration with world/actuator seams.
Not a TAOV flight or Forge runtime test.
"""
from pathlib import Path
import subprocess, tempfile
from test_munition_runtime import STUBS as NBT
from test_ds_learning_b2_link import JAVA, SRC
P='com/yourname/radaraddon/'
S={k:v for k,v in NBT.items() if k.startswith('net/minecraft/nbt/')}
def stub(name,body):
    pkg,_=name.rsplit('/',1); S[name+'.java']='package '+pkg.replace('/','.')+'; '+body
S['net/minecraft/nbt/CompoundTag.java']=S['net/minecraft/nbt/CompoundTag.java'].replace('public void putInt(', 'public void putByte(String k,byte v){values.put(k,v);}public byte getByte(String k){return (byte)getInt(k);}public void putInt(')
stub('net/minecraft/core/BlockPos','public record BlockPos(int x,int y,int z){public static final BlockPos ZERO=new BlockPos(0,0,0);public static BlockPos of(long n){return ZERO;}public BlockPos immutable(){return this;}public long asLong(){return 0;}}')
stub('net/minecraft/network/FriendlyByteBuf','public class FriendlyByteBuf {public void writeBlockPos(net.minecraft.core.BlockPos p){}public net.minecraft.core.BlockPos readBlockPos(){return net.minecraft.core.BlockPos.ZERO;}public void writeVarInt(int n){}public int readVarInt(){return 0;}public void writeLong(long n){}public long readLong(){return 0;}public void writeUUID(java.util.UUID u){}public java.util.UUID readUUID(){return new java.util.UUID(0,0);}public void writeUtf(String s,int max){}public String readUtf(int max){return "";}}')
stub('net/minecraft/world/phys/Vec3','public class Vec3 {public final double x,y,z;public Vec3(double a,double b,double c){x=a;y=b;z=c;}public double distanceToSqr(Vec3 v){return (x-v.x)*(x-v.x)+(y-v.y)*(y-v.y)+(z-v.z)*(z-v.z);}public Vec3 add(double a,double b,double c){return new Vec3(x+a,y+b,z+c);}}')
stub('net/minecraft/world/level/saveddata/SavedData','public abstract class SavedData {public void setDirty(){}public abstract net.minecraft.nbt.CompoundTag save(net.minecraft.nbt.CompoundTag n);}')
stub('net/minecraft/server/level/ServerLevel','''public class ServerLevel {
 public long now=100;public boolean ally=true,los=true,radio=false,fcr=false;public int admitted;
 public final java.util.Map<Long,com.yourname.radaraddon.deadlystrike.DsLoadout> loads=new java.util.HashMap<>();
 public com.yourname.radaraddon.deadlystrike.v2.DsSituationSnapshot surface;
 public final Storage storage=new Storage();public Storage getDataStorage(){return storage;}
 public long getGameTime(){return now;}public boolean hasChunkAt(net.minecraft.core.BlockPos p){return radio||fcr;}
 public static class Storage {Object data;public <T>T computeIfAbsent(java.util.function.Function<net.minecraft.nbt.CompoundTag,T> l,java.util.function.Supplier<T>s,String k){if(data==null)data=s.get();return (T)data;}}
}''')
stub(P+'vs2/VS2ReflectionHelper','public class VS2ReflectionHelper {public static boolean isLiveMinecraftLevel(net.minecraft.server.level.ServerLevel l){return true;}public static Object getLoadedShipById(net.minecraft.server.level.ServerLevel l,long n){return l;}}')
stub(P+'vs2/VsShipCache','public class VsShipCache {public record CachedShip(long id,net.minecraft.world.phys.Vec3 pos){}}')
stub(P+'ai/TacticalWing','public class TacticalWing {public static String world(net.minecraft.server.level.ServerLevel l){return "w"+System.identityHashCode(l);}public static long team(net.minecraft.server.level.ServerLevel l,long n){return l.ally?1:n;}public static void release(net.minecraft.server.level.ServerLevel l,long n){TargetReservations.releaseShip(world(l),n);}}')
stub(P+'ai/TacticalBrain','public class TacticalBrain {public static long claim(String w,long t,long a,long v,boolean b,long n){return TargetReservations.tryReserve(w,t,v,a,n,b)?v:0;}}')
stub(P+'aps/CiwsVsTargeting','public class CiwsVsTargeting {public static boolean clearLos(net.minecraft.server.level.ServerLevel l,net.minecraft.world.phys.Vec3 a,net.minecraft.world.phys.Vec3 b,long c,long d){return l.los;}}')
stub(P+'combat/ShipDamageLedger','public class ShipDamageLedger {public static double damageRatio(String w,long n,long t){return 0;}}')
stub(P+'IffRegistry','public class IffRegistry {public static int get(net.minecraft.server.level.ServerLevel l,long n){return 1;}public static boolean isFriend(net.minecraft.server.level.ServerLevel l,long a,long b){return l.ally;}}')
stub(P+'compat/taov/TaovAllyIff','public class TaovAllyIff {public static boolean isSameTeamOrAlly(net.minecraft.server.level.ServerLevel l,long a,long b){return l.ally;}}')
stub(P+'bench/BenchAcmGate','public class BenchAcmGate {public static boolean watches(long n){return false;}}')
stub(P+'deadlystrike/v2/DsStagingGate','public class DsStagingGate {public static boolean blocks(long n){return false;}}')
stub(P+'deadlystrike/v2/DsV2Bindings','public class DsV2Bindings {public static boolean engaged(long n){return false;}public static boolean auto(long n){return false;}}')
stub(P+'deadlystrike/DsLoadoutScan','public class DsLoadoutScan {public static DsLoadout of(net.minecraft.server.level.ServerLevel l,long n){return l.loads.getOrDefault(n,DsLoadout.empty(n,l.now));}}')
stub(P+'deadlystrike/DsMountedGuns','public class DsMountedGuns {public static int ammunition(net.minecraft.server.level.ServerLevel l,Object b){return 0;}}')
stub(P+'deadlystrike/DsSurfaceSense','public class DsSurfaceSense {public static com.yourname.radaraddon.deadlystrike.v2.DsSituationSnapshot of(net.minecraft.server.level.ServerLevel l,com.yourname.radaraddon.vs2.VsShipCache.CachedShip s){return l.surface;}}')
stub(P+'deadlystrike/DsSurfaceDriver','public class DsSurfaceDriver implements com.yourname.radaraddon.deadlystrike.v2.DsUnitAdapter {net.minecraft.server.level.ServerLevel l;public DsSurfaceDriver(net.minecraft.server.level.ServerLevel w,long n){l=w;}public com.yourname.radaraddon.deadlystrike.v2.DsExecutionReceipt apply(com.yourname.radaraddon.deadlystrike.v2.DsActionProposal p,com.yourname.radaraddon.deadlystrike.v2.DsSituationSnapshot s){l.admitted++;return com.yourname.radaraddon.deadlystrike.v2.DsExecutionReceipt.accepted(p);}}')
stub(P+'deadlystrike/DsDecisionAudit','public class DsDecisionAudit {public static com.yourname.radaraddon.deadlystrike.v2.DsUnitAdapter wrapTask(Object w,long n,String s,int t,String role,com.yourname.radaraddon.deadlystrike.v2.DsUnitAdapter a){return a;}}')
stub(P+'radionet/RadioStationSnap','public class RadioStationSnap {public net.minecraft.core.BlockPos pos=net.minecraft.core.BlockPos.ZERO;public long shipId;public int iff=1;public RadioStationSnap(long n){shipId=n;}}')
stub(P+'radionet/RadioNetIndex','public class RadioNetIndex {public static java.util.List<RadioStationSnap> sameIff(net.minecraft.server.level.ServerLevel l,int i){return l.radio||l.fcr?java.util.List.of(new RadioStationSnap(1),new RadioStationSnap(2),new RadioStationSnap(3),new RadioStationSnap(4),new RadioStationSnap(5)):java.util.List.of();}}')
stub(P+'radionet/TacticalRadioBlockEntity','public class TacticalRadioBlockEntity {public int getIffCode(){return 1;}}')
stub(P+'world/ExistingBlockEntities','public class ExistingBlockEntities {public static Object get(net.minecraft.server.level.ServerLevel l,net.minecraft.core.BlockPos p){return l.radio?new com.yourname.radaraddon.radionet.TacticalRadioBlockEntity():l.fcr?new com.yourname.radaraddon.block.entity.AirborneFcrBlockEntity():null;}}')
stub(P+'block/entity/AirborneFcrBlockEntity','public class AirborneFcrBlockEntity {}')
# PL-014 D8 seam: real logic is covered by test_radio_r1; here a tactical radio or an FCR station of the net counts.
stub(P+'radionet/RadioStationPublish','public class RadioStationPublish {public static boolean isLiveStation(net.minecraft.server.level.ServerLevel l,net.minecraft.core.BlockPos p,int iff){Object be=com.yourname.radaraddon.world.ExistingBlockEntities.get(l,p);return be instanceof TacticalRadioBlockEntity t&&t.getIffCode()==iff||be instanceof com.yourname.radaraddon.block.entity.AirborneFcrBlockEntity;}}')
stub(P+'radionet/RadioMarkSnap','public class RadioMarkSnap {public java.util.UUID owner;public String ownerName;public int iff,code;public double x,y,z;public long createdTick;public byte affiliation,function,source;}')
stub(P+'deadlystrike/learn/DsLearnLease','public class DsLearnLease {}')
stub(P+'deadlystrike/learn/DsLearnPilot','public class DsLearnPilot {public static DsLearnLease lease(Object w,long n){return null;}public static DsLearnLease attach(Object w,long n,long t){return null;}}')
stub(P+'deadlystrike/learn/DsLearnTrace','public class DsLearnTrace {public static boolean wantsAudit(DsLearnLease l,long t){return false;}public static boolean audit(DsLearnLease l,DsDecisionEvidence e){return false;}}')
stub(P+'combat/ShipLostEvent','public class ShipLostEvent {public net.minecraft.server.level.ServerLevel level;public long targetShipId,gameTime;public ShipLostReason reason;public ShipLostEvent(net.minecraft.server.level.ServerLevel l,long id,ShipLostReason r){level=l;targetShipId=id;reason=r;gameTime=l.now;}}')
H=r'''
import com.yourname.radaraddon.deadlystrike.*;import com.yourname.radaraddon.deadlystrike.v2.*;import com.yourname.radaraddon.radionet.*;import net.minecraft.server.level.*;import net.minecraft.world.phys.*;import net.minecraft.nbt.*;import java.util.*;
public class JointProbe {
 static int n;static void ck(boolean b,String m){n++;if(!b)throw new AssertionError(m);}
 static DsSituationSnapshot picture(ServerLevel w,boolean ground,boolean air,boolean inbound,boolean drop){return new DsSituationSnapshot(w.now,"d",ground?new DsTargetRef("d","SURFACE","g99",w.now,true,false):null,air?new DsTargetRef("d","AIR","98",w.now,true,false):null,false,drop,false,true,true,0,1000,20,0,inbound,100,100,false,false);}
 static DsJointUnit unit(ServerLevel w,long id,int kind,int ammo,boolean air,boolean heli,double x,boolean ground,boolean enemy,boolean inbound,boolean drop){w.loads.put(id,new DsLoadout(id,w.now,air,kind<0?List.of():List.of(new DsWeaponSlot(DsWeaponChannel.RACK,net.minecraft.core.BlockPos.ZERO,kind,ammo>0,ammo))));return DsJointTasks.publish(w,id,w,new Vec3(x,100,0),air,heli,picture(w,ground,enemy,inbound,drop));}
 public static void main(String[]args){
  var w=new ServerLevel();var leader=unit(w,1,44,4,true,false,0,true,true,false,true);var c=DsJointTasks.update(w,leader);
  ck(c!=null&&RadioNetSavedData.get(w).calls.size()==1,"real strike stock creates existing radio call");
  var escort=unit(w,2,14,2,true,false,80,false,true,false,false);ck(DsJointTasks.update(w,escort)==c&&c.joint.member(2).role.equals("ESCORT"),"fighter readback joins same task");
  var sead=unit(w,3,15,2,true,false,100,true,false,false,false);ck(DsJointTasks.update(w,sead)==c&&c.joint.member(3).role.equals("SEAD"),"ARM unit same lifecycle");
  var ship=unit(w,4,10,2,false,false,110,true,false,false,false);ck(DsJointTasks.update(w,ship)==c&&c.joint.member(4).role.equals("SUPPORT"),"ship same lifecycle");
  var heli=unit(w,5,7,2,true,true,120,true,false,false,false);ck(DsJointTasks.update(w,heli)==c&&c.joint.member(5).role.equals("SCOUT"),"helicopter same lifecycle");
  for(int i=0;i<2;i++){w.now+=20;leader=unit(w,1,44,4,true,false,0,true,true,false,true);escort=unit(w,2,14,2,true,false,80,false,true,false,false);DsJointTasks.update(w,escort);DsJointTasks.update(w,leader);}
  ck(c.joint.phase.equals("EXECUTE"),"accepted escort releases strike assembly");
  var frame=DsActionArbiter.grant(DsJointTasks.propose(w,leader,c));ck(frame.granted.stream().anyMatch(p->p.kind==DsActionKind.BOMB_RELEASE),"real arbiter grants strike and flight");
  leader.picture=picture(w,true,true,false,false);ck(DsJointTasks.propose(w,leader,c).stream().noneMatch(p->p.kind==DsActionKind.BOMB_RELEASE),"bomb waits for actual release window");
  leader.picture=picture(w,true,true,true,true);ck(DsJointTasks.propose(w,leader,c).stream().allMatch(p->p.kind==DsActionKind.GRAPH_DEFEND||p.kind==DsActionKind.COUNTERMEASURE),"emergency self-defense interrupts strike");
  ship=unit(w,4,10,1,false,false,110,true,false,false,false);DsJointTasks.update(w,ship);ck(c.joint.member(4).status.equals("RETREAT")&&!ship.strikeReady(),"ship retains last physical defensive missile");
  leader.picture=picture(w,true,true,false,true);escort.own=new Vec3(700,100,0);w.radio=true;ck(DsJointTasks.propose(w,escort,c).stream().noneMatch(p->p.kind==DsActionKind.AAM_FAR),"escort tether stops pursuit");
  w.radio=false;w.los=false;ck(!DsJointTasks.linked(w,escort,leader),"team alone cannot share live telemetry");
  var fix=DsJointTasks.movementPicture(w,escort,c);ck(fix.aimX==escort.picture.aimX,"disconnect supplies no fresh leader position");
  DsJointTasks.update(w,escort);ck(c.joint.member(2).reason.equals("COMMUNICATION_LOST"),"communication failure distinct from flight");
  w.now+=101;escort.tick=w.now;DsJointTasks.propose(w,escort,c);ck(c.joint.member(2).status.equals("RETREAT"),"link loss has bounded timeout");
  ck(!new DsTargetRef("d","AIR","98",w.now+1,true,false).usable("d",w.now),"future observation is unknown, not fresh");
  var saved=RadioNetSavedData.get(w).save(new CompoundTag());var restored=RadioNetSavedData.load(saved);var t=restored.calls.get(0).joint;
  ck(t!=null&&t.phase.equals("REPLAN")&&t.member(1).heardAt==-1&&t.member(1).status.equals("REJOIN_REQUIRED"),"restart preserves task but no live command or heartbeat");
  ck(t.members.size()==5&&t.reviews.size()>0&&t.reviews.get(0).status.equals("PENDING_VALIDATION"),"bounded team review survives restart without promoting policy");
  var other=new ServerLevel();ck(!DsJointTasks.owns(other,1),"same id in another world cannot inherit task");
  w.now=500;w.los=true;escort.own=new Vec3(80,100,0);ck(!DsJointTasks.linked(w,escort,leader),"stale telemetry cannot be a live link");
  DsJointTasks.lost(new com.yourname.radaraddon.combat.ShipLostEvent(w,99,com.yourname.radaraddon.combat.ShipLostReason.DELETED_BY_SHIPYARD));ck(c.joint.outcome.equals("REMOVED_UNKNOWN"),"cleanup is not a kill");
  w.now+=200;DsJointTasks.maintain(w);ck(c.joint.terminal(),"retreat terminates even when actors stop ticking");
  var backupWorld=new ServerLevel();
  var first=unit(backupWorld,1,44,2,true,false,0,true,false,false,true);var backupCall=DsJointTasks.update(backupWorld,first);
  var backup=unit(backupWorld,4,10,3,false,false,20,true,false,false,false);DsJointTasks.update(backupWorld,backup);
  backupWorld.now+=20;first=unit(backupWorld,1,44,0,true,false,0,true,false,false,true);backup=unit(backupWorld,4,10,3,false,false,20,true,false,false,false);DsJointTasks.update(backupWorld,first);
  ck(backupCall.joint.leader==4,"ammunition loss reassigns to a capable acknowledged same-goal replacement");
  var scout=unit(backupWorld,5,7,1,true,true,40,true,false,false,false);DsJointTasks.update(backupWorld,scout);
  backupWorld.now+=20;backup=unit(backupWorld,4,10,3,false,false,20,false,false,false,false);DsJointTasks.update(backupWorld,backup);
  ck(DsJointTasks.propose(backupWorld,backup,backupCall).stream().anyMatch(p->p.proposalId.endsWith(":handoff")),"fresh scout observation supplies acquisition task");
  ck(DsJointTasks.movementPicture(backupWorld,backup,backupCall).aimX==1000,"handoff uses transmitted observed fix");
  scout.picture=new DsSituationSnapshot(backupWorld.now-20,"d",new DsTargetRef("d","SURFACE","g99",backupWorld.now-41,true,false),null,false,false,false,true,true,0,1000,20,0);
  ck(DsJointTasks.propose(backupWorld,backup,backupCall).stream().noneMatch(p->p.proposalId.endsWith(":handoff")),"relay cannot freshen an expired target observation");
  backupWorld.los=false;backupWorld.radio=false;ck(DsJointTasks.propose(backupWorld,backup,backupCall).stream().noneMatch(p->p.proposalId.endsWith(":handoff")),"disconnected scout cannot update target fix");
  backupWorld.los=true;backupWorld.now+=20;
  backup=unit(backupWorld,4,10,3,false,false,20,true,false,false,false);DsJointTasks.update(backupWorld,backup);
  var shotAction=DsJointTasks.propose(backupWorld,backup,backupCall).stream().filter(p->p.kind==DsActionKind.AGM_FIRE).findFirst().orElseThrow();
  var actual=DsExecutionReceipt.fired(shotAction,1);var owner=backupCall.joint.member(4);int before=owner.shots;
  DsJointTasks.receipt(backupWorld,backup,backupCall,shotAction,actual);DsJointTasks.receipt(backupWorld,backup,backupCall,shotAction,actual);
  ck(owner.shots==before+1,"duplicate task receipt cannot spend a physical shot twice");
  DsJointTasks.receipt(new ServerLevel(),backup,backupCall,shotAction,actual);ck(owner.shots==before+1,"foreign world task receipt rejected before counters");
  var previous=backup;backup=unit(backupWorld,4,10,3,false,false,20,true,false,false,false);DsJointTasks.receipt(backupWorld,previous,backupCall,shotAction,actual);
  ck(owner.shots==before+1,"replaced telemetry owner cannot deliver late task receipt");
  DsJointTasks.clear(backupWorld);DsJointTasks.receipt(backupWorld,backup,backupCall,shotAction,actual);ck(owner.shots==before+1,"unloaded task cannot receive late delivery");
  var no=new ServerLevel();ck(DsJointTasks.update(no,unit(no,9,44,0,true,false,0,true,false,false,true))==null,"unarmed bomber creates no fictional strike package");
  var task=new RadioJointTask();task.team=1;task.target=3;task.started=100;task.phaseAt=100;task.advance(100,false,false,false,false,false);task.advance(260,false,false,false,false,false);ck(task.phase.equals("RETREAT"),"no replacement cannot wait forever");
  for(int i=0;i<20;i++)task.review(3,i,"TEAM","LINK_TIMEOUT",300+i);ck(task.reviews.size()==8,"reflection capacity bounded");
  var malformed=task.save();malformed.putInt("version",99);ck(RadioJointTask.load(malformed)==null,"unknown task schema is not executed");
  var dw=new ServerLevel();dw.los=false;var d1=unit(dw,1,44,4,true,false,0,true,true,false,true);var d2=unit(dw,2,14,2,true,false,80,false,true,false,false);
  ck(!DsJointTasks.linked(dw,d2,d1),"no station and no line of sight: no link");
  dw.fcr=true;ck(DsJointTasks.linked(dw,d2,d1),"airborne FCR stations of the net carry the radio link (PL-014 D8)");
  System.out.println("PASS "+n+" production joint lifecycle assertions");
 }
}
'''
FILES=['radionet/RadioCallSnap.java','radionet/RadioNetSavedData.java','radionet/RadioJointTask.java','radionet/RadioJointMember.java','radionet/RadioJointReview.java','deadlystrike/DsJointTasks.java','deadlystrike/DsJointUnit.java','deadlystrike/DsLoadout.java','deadlystrike/DsWeaponSlot.java','deadlystrike/DsWeaponChannel.java','deadlystrike/v2/DsActionKind.java','deadlystrike/v2/DsActionProposal.java','deadlystrike/v2/DsActionArbiter.java','deadlystrike/v2/DsActionFrame.java','deadlystrike/v2/DsExecutionReceipt.java','deadlystrike/v2/DsReceiptKind.java','deadlystrike/v2/DsSituationSnapshot.java','deadlystrike/v2/DsTargetRef.java','deadlystrike/v2/DsJointView.java','deadlystrike/v2/DsSenseExtra.java','deadlystrike/v2/DsUnitAdapter.java','deadlystrike/learn/DsDecisionEvidence.java','deadlystrike/learn/DsFailureCause.java','combat/ShipLostReason.java','ai/TargetReservations.java','ai/TacticalConfig.java','fleet/FleetRackKinds.java']
def run(mutant=False,old_relay=False,old_receipt=False,pre_d8=False):
    files=dict(S)
    for rel in FILES: files[P+rel]=(SRC/rel).read_text(encoding='utf-8')
    if mutant:
        key=P+'deadlystrike/DsJointTasks.java'; old='if (a == null || b == null || !a.fresh(now) || !b.fresh(now)) return false;'
        assert old in files[key]; files[key]=files[key].replace(old,'if (a == null || b == null) return false;')
    if old_relay:
        files[P+'deadlystrike/DsJointTasks.java']=subprocess.check_output(['git','show','02d1d34b:src/main/java/'+P+'deadlystrike/DsJointTasks.java'],cwd=Path(__file__).resolve().parents[2]).decode('utf-8')
    if old_receipt:
        files[P+'deadlystrike/DsJointTasks.java']=subprocess.check_output(['git','show','648aec43:src/main/java/'+P+'deadlystrike/DsJointTasks.java'],cwd=Path(__file__).resolve().parents[2]).decode('utf-8')
    if pre_d8:
        files[P+'deadlystrike/DsJointTasks.java']=subprocess.check_output(['git','show','032ced36:src/main/java/'+P+'deadlystrike/DsJointTasks.java'],cwd=Path(__file__).resolve().parents[2]).decode('utf-8')
    files['JointProbe.java']=H
    with tempfile.TemporaryDirectory(prefix='acm-r3-joint-') as d:
        paths=[]
        for name,source in files.items():
            p=Path(d)/name;p.parent.mkdir(parents=True,exist_ok=True);p.write_text(source,encoding='utf-8');paths.append(str(p))
        c=subprocess.run([str(JAVA/'javac.exe'),'-encoding','UTF-8','-d',d,*paths],capture_output=True,text=True)
        if c.returncode: raise RuntimeError(c.stderr)
        r=subprocess.run([str(JAVA/'java.exe'),'-ea','-cp',d,'JointProbe'],capture_output=True,text=True)
        return r.returncode,r.stdout+r.stderr
if __name__=='__main__':
    code,out=run(); print(out,end=''); assert code==0,out
    code,out=run(True); assert code!=0 and 'stale telemetry cannot be a live link' in out,out
    print('EXPECTED MUTATION FAILURE: '+out.splitlines()[0])

    code,out=run(old_relay=True);assert code!=0 and 'relay cannot freshen an expired target observation' in out,out
    print('EXPECTED PRE-FIX FAILURE: '+out.splitlines()[0])

    code,out=run(old_receipt=True);assert code!=0 and 'duplicate task receipt cannot spend a physical shot twice' in out,out
    print('EXPECTED PRE-FIX FAILURE: '+out.splitlines()[0])

    code,out=run(pre_d8=True);assert code!=0 and 'airborne FCR stations of the net carry the radio link' in out,out
    print('EXPECTED PRE-D8 FAILURE: tactical-radio-only link ignores FCR stations')
