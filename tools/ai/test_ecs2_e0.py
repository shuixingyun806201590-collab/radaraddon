"""ECS-2 E0: the "ECS stopped working" fixes, on REAL sources with explicit game-boundary stubs.

  A  CiwsGunControl: OFF / unbound / unassigned guns go back to local autonomy, never held silent;
     SEMI no longer limits guns to <90 m / TTI<3.5 s; only an explicit hold() occupies a gun.
  B  ApsEngagementCoordinator: a threat that only resolves through ActiveMissileIndex (campaign shot,
     runtime virtual munition) can be engaged and is not marked LOST while it flies.
  C  EcsThreatClassifier: registered table first, name fallback last, interceptors never threats.
  D  EcsHitReceipts: bounded, expiring, per dimension.

--old runs A and B against ddd81f49 and REQUIRES them to fail (they encode the regressions).
Not a game run: Minecraft, VS and Forge are fixtures.
"""
import sys
import ecs2_fixtures as fx

CIWS_STUBS = {
    "net.minecraft.server.level.ServerLevel": '''public class ServerLevel {
 public final java.util.Map<net.minecraft.core.BlockPos,net.minecraft.world.level.block.entity.BlockEntity> bes=new java.util.LinkedHashMap<>();
 public ServerLevel getChunkSource(){return this;} public boolean hasChunk(int x,int z){return true;}
 public net.minecraft.world.level.chunk.LevelChunk getChunkNow(int x,int z){java.util.Map<net.minecraft.core.BlockPos,net.minecraft.world.level.block.entity.BlockEntity> m=new java.util.LinkedHashMap<>();
  for(var e:bes.entrySet())if((e.getKey().getX()>>4)==x&&(e.getKey().getZ()>>4)==z)m.put(e.getKey(),e.getValue());return new net.minecraft.world.level.chunk.LevelChunk(m);} }''',
    "net.minecraft.world.level.chunk.LevelChunk": '''public class LevelChunk {private final java.util.Map<net.minecraft.core.BlockPos,net.minecraft.world.level.block.entity.BlockEntity> m;
 public LevelChunk(java.util.Map<net.minecraft.core.BlockPos,net.minecraft.world.level.block.entity.BlockEntity> m){this.m=m;}
 public java.util.Map<net.minecraft.core.BlockPos,net.minecraft.world.level.block.entity.BlockEntity> getBlockEntities(){return m;} }''',
    "net.minecraft.world.level.block.entity.BlockEntity": '''public class BlockEntity {protected net.minecraft.core.BlockPos worldPosition;
 public BlockEntity(net.minecraft.core.BlockPos p){worldPosition=p;} public net.minecraft.core.BlockPos getBlockPos(){return worldPosition;} public boolean isRemoved(){return false;} }''',
    "com.yourname.radaraddon.block.entity.CiwsBlockEntity": '''public class CiwsBlockEntity extends net.minecraft.world.level.block.entity.BlockEntity {
 public boolean held;public java.util.UUID assigned;public com.yourname.radaraddon.aps.ApsMode mode;public int releases;
 public CiwsBlockEntity(net.minecraft.core.BlockPos p){super(p);}
 public void applyEcsVsPolicy(boolean b){}
 public void notifyEcs(com.yourname.radaraddon.aps.ApsMode m,java.util.UUID id){mode=m;held=true;assigned=id;}
 public void releaseEcs(){held=false;assigned=null;releases++;}
 public java.util.UUID assignedThreat(){return assigned;} }''',
    "com.yourname.radaraddon.combat.CombatRangeConfig": "public class CombatRangeConfig {public static final float CIWS_RANGE=180f;}",
    "com.yourname.radaraddon.vs2.VS2ReflectionHelper": "public class VS2ReflectionHelper {public static Object getShipManagingPos(Object l,net.minecraft.core.BlockPos p){return null;}public static long getShipId(Object s){return 0;}}",
    "com.yourname.radaraddon.vs2.VsShipCache": "public class VsShipCache {public static net.minecraft.world.phys.Vec3 getBlockWorldPos(net.minecraft.server.level.ServerLevel l,net.minecraft.core.BlockPos p){return net.minecraft.world.phys.Vec3.atCenterOf(p);}}",
    "com.yourname.radaraddon.world.ExistingBlockEntities": "public class ExistingBlockEntities {public static net.minecraft.world.level.block.entity.BlockEntity get(net.minecraft.server.level.ServerLevel l,net.minecraft.core.BlockPos p){return l.bes.get(p);}}",
}

CIWS_DISPATCH = r'''
import com.yourname.radaraddon.aps.*;import com.yourname.radaraddon.block.entity.*;import net.minecraft.core.*;import net.minecraft.server.level.*;import net.minecraft.world.phys.*;import java.util.*;
public class CiwsDispatchChecks {
 static int n;static void req(boolean c,String m){if(!c)throw new AssertionError(m);n++;}
 public static void main(String[] a){
  ServerLevel l=new ServerLevel();BlockPos ecs=new BlockPos(0,64,0);
  CiwsBlockEntity g1=new CiwsBlockEntity(new BlockPos(4,64,0)),g2=new CiwsBlockEntity(new BlockPos(-4,64,0)),g3=new CiwsBlockEntity(new BlockPos(0,64,6));
  for(var g:List.of(g1,g2,g3))l.bes.put(g.getBlockPos(),g);
  UUID t=new UUID(1,1);
  // OFF (observe only, or an old console that never re-bound an antenna) must not occupy the guns.
  CiwsGunControl.dispatch(l,ecs,ApsMode.OFF,List.of(),false);
  req(!g1.held&&!g2.held&&!g3.held,"OFF dispatch leaves every gun to local autonomy (old: notifyEcs(OFF,null) held all guns silent)");
  // AUTO: the two nearest guns take the threat, the third is released, not muted.
  var hint=new ApsThreatHint(t,100,4,true,new Vec3(100,64,0),true,10,5);
  CiwsGunControl.dispatch(l,ecs,ApsMode.AUTO,List.of(hint),false);
  int assigned=0;for(var g:List.of(g1,g2,g3))if(t.equals(g.assigned))assigned++;
  req(assigned==2,"two guns per threat");
  long heldIdle=List.of(g1,g2,g3).stream().filter(g->g.held&&g.assigned==null).count();
  req(heldIdle==0,"an unassigned gun is released, not held with a null target");
  // SEMI: guns are always automatic now; a 150 m inbound threat at 6 s is engaged.
  for(var g:List.of(g1,g2,g3)){g.held=false;g.assigned=null;}
  var semi=new ApsThreatHint(t,150,6,true,new Vec3(150,64,0),true,10,5);
  CiwsGunControl.dispatch(l,ecs,ApsMode.SEMI,List.of(semi),false);
  req(t.equals(g1.assigned)||t.equals(g2.assigned)||t.equals(g3.assigned),"SEMI does not wait for <90 m / TTI<3.5 s before the guns open");
  System.out.println("PASS CIWS dispatch "+n);
 }
}
'''

CIWS_NEW = r'''
import com.yourname.radaraddon.aps.*;import com.yourname.radaraddon.block.entity.*;import net.minecraft.core.*;import net.minecraft.server.level.*;import java.util.*;
public class CiwsReleaseChecks {
 static int n;static void req(boolean c,String m){if(!c)throw new AssertionError(m);n++;}
 public static void main(String[] a){
  ServerLevel l=new ServerLevel();BlockPos ecs=new BlockPos(0,64,0);
  CiwsBlockEntity g1=new CiwsBlockEntity(new BlockPos(4,64,0)),g2=new CiwsBlockEntity(new BlockPos(-4,64,0));l.bes.put(g1.getBlockPos(),g1);l.bes.put(g2.getBlockPos(),g2);
  CiwsGunControl.hold(l,ecs);req(g1.held&&g2.held&&g1.assigned==null,"explicit hold (doctrine weapons hold) occupies the guns");
  CiwsGunControl.release(l,ecs);req(!g1.held&&!g2.held,"release hands them back");
  req(CiwsGunControl.guns(l,ecs).size()==2,"weapon panel sees the same loaded guns");
  System.out.println("PASS CIWS release/hold "+n);
 }
}
'''

COORD_STUBS = {
    "net.minecraft.resources.ResourceLocation": "public record ResourceLocation(String s){public String toString(){return s;}}",
    "net.minecraft.resources.ResourceKey": "public record ResourceKey(net.minecraft.resources.ResourceLocation location){}",
    "net.minecraft.server.level.ServerLevel": '''public class ServerLevel {public final java.util.Map<java.util.UUID,net.minecraft.world.entity.Entity> real=new java.util.HashMap<>();public final java.util.Map<Integer,net.minecraft.world.entity.Entity> byId=new java.util.HashMap<>();
 public net.minecraft.resources.ResourceKey dimension(){return new net.minecraft.resources.ResourceKey(new net.minecraft.resources.ResourceLocation("minecraft:overworld"));}
 public net.minecraft.world.entity.Entity getEntity(java.util.UUID id){return real.get(id);} public net.minecraft.world.entity.Entity getEntity(int id){return byId.get(id);} public long getGameTime(){return 100;} }''',
    "net.minecraft.world.entity.Entity": '''public class Entity {public enum RemovalReason{KILLED,DISCARDED,UNLOADED_TO_CHUNK}
 private static int next=1;public final int id=next++;public java.util.UUID uuid=java.util.UUID.randomUUID();public boolean alive=true;public RemovalReason reason;
 public boolean isAlive(){return alive;}public boolean isRemoved(){return !alive;}public java.util.UUID getUUID(){return uuid;}public int getId(){return id;}
 public RemovalReason getRemovalReason(){return reason;}public Object getType(){return "test:agm_1tanshe";} }''',
    "net.minecraftforge.registries.ForgeRegistries": "public class ForgeRegistries {public static final ForgeRegistries ENTITY_TYPES=new ForgeRegistries();public Object getKey(Object o){return o;}}",
    "com.yourname.radaraddon.ActiveMissileIndex": '''public class ActiveMissileIndex {public static final java.util.Map<java.util.UUID,net.minecraft.world.entity.Entity> logical=new java.util.HashMap<>();
 public static net.minecraft.world.entity.Entity resolve(net.minecraft.server.level.ServerLevel l,java.util.UUID id){var e=logical.get(id);return e!=null?e:l.getEntity(id);} }''',
    "com.yourname.radaraddon.vs2.VsShipCache": "public class VsShipCache {public static net.minecraft.world.phys.Vec3 getRadarWorldPos(net.minecraft.server.level.ServerLevel l,net.minecraft.core.BlockPos p){return net.minecraft.world.phys.Vec3.ZERO;}}",
    "com.yourname.radaraddon.vs2.VS2ReflectionHelper": "public class VS2ReflectionHelper {public static Object getShipManagingPos(Object l,net.minecraft.core.BlockPos p){return null;}public static long getShipId(Object s){return 0;}}",
    "com.yourname.radaraddon.combat.IncomingMunitionFilter": "public class IncomingMunitionFilter {public static boolean ignoreForWarnAndAps(net.minecraft.server.level.ServerLevel l,long s,net.minecraft.world.phys.Vec3 p,net.minecraft.world.entity.Entity e){return false;}}",
    "com.yourname.radaraddon.aps.ApsInterceptorGuidance": '''public class ApsInterceptorGuidance {public static final double BALLISTIC_SEEK_M=16000;
 public static boolean isValidThreat(net.minecraft.world.entity.Entity e){return e!=null&&e.isAlive();}
 public static boolean isBallisticThreat(net.minecraft.world.entity.Entity e){return false;} }''',
    "com.yourname.radaraddon.aps.ApsFireControl": '''public class ApsFireControl {public static int fired;
 public static net.minecraft.world.entity.Entity fireAtThreat(net.minecraft.server.level.ServerLevel l,net.minecraft.core.BlockPos p,java.util.UUID id){return fireAtThreat(l,p,id,null);}
 public static net.minecraft.world.entity.Entity fireAtThreat(net.minecraft.server.level.ServerLevel l,net.minecraft.core.BlockPos p,java.util.UUID id,java.util.Set<net.minecraft.core.BlockPos> x){fired++;var e=new net.minecraft.world.entity.Entity();l.byId.put(e.getId(),e);return e;} }''',
    "com.yourname.radaraddon.aps.ApsDiagLog": '''public class ApsDiagLog {public static final java.util.List<String> lines=new java.util.ArrayList<>();
 public static void event(net.minecraft.server.level.ServerLevel l,net.minecraft.core.BlockPos p,String c,String m){lines.add(c+" "+m);}
 public static boolean shouldWriteSummary(net.minecraft.core.BlockPos p,boolean f){return false;} }''',
}

COORD_CHECKS = r'''
import com.yourname.radaraddon.aps.*;import com.yourname.radaraddon.ActiveMissileIndex;import net.minecraft.core.*;import net.minecraft.server.level.*;import net.minecraft.world.entity.*;import java.util.*;
public class CoordChecks {
 static int n;static void req(boolean c,String m){if(!c)throw new AssertionError(m+" log="+ApsDiagLog.lines);n++;}
 public static void main(String[] a){
  ServerLevel l=new ServerLevel();BlockPos ecs=new BlockPos(0,64,0);
  Entity shot=new Entity();ActiveMissileIndex.logical.put(shot.getUUID(),shot); // campaign/virtual: not in level.getEntity
  req(l.getEntity(shot.getUUID())==null,"fixture: the logical shot is not a world entity");
  req(ApsEngagementCoordinator.tryEngage(l,ecs,shot.getUUID(),true),"a campaign/virtual shot the radar measured can be engaged (old: FAIL invalidThreat)");
  req(ApsFireControl.fired==1,"one interceptor");
  ApsEngagementCoordinator.age(l,ecs);
  req(ApsEngagementCoordinator.statusOf(l,ecs,shot.getUUID())==ApsEngStatus.LAUNCHED,"a flying logical shot is not marked LOST by the ager");
  shot.alive=false;ApsEngagementCoordinator.age(l,ecs);
  req(ApsEngagementCoordinator.statusOf(l,ecs,shot.getUUID())==ApsEngStatus.LOST,"gone shot is LOST (unconfirmed), never KILL");
  System.out.println("PASS coordinator "+n);
 }
}
'''

PURE_CHECKS = r'''
import com.yourname.radaraddon.ecs2.*;import java.util.*;
public class PureChecks {
 static int n;static void req(boolean c,String m){if(!c)throw new AssertionError(m);n++;}
 static EcsThreatClass c(String path){return EcsThreatClassifier.classify(EcsThreatProbe.entity(path,"x",null,false,false,false,false)).cls();}
 public static void main(String[] a){
  req(c("cruisemissiletanshe")==EcsThreatClass.CRUISE,"bread cruise missile");
  req(c("groundmissile_2tanshe")==EcsThreatClass.ANTI_SHIP,"VLS surface missile");
  req(c("agm_3tanshe")==EcsThreatClass.AIR_TO_GROUND,"AGM");
  req(c("jdam_2_tanshe")==EcsThreatClass.GUIDED_BOMB&&c("bombtanshe")==EcsThreatClass.GUIDED_BOMB,"bombs");
  req(c("rocketstanshewu")==EcsThreatClass.SHELL&&c("s25o_rocket")==EcsThreatClass.SHELL&&c("ur77_line_charge")==EcsThreatClass.SHELL,"rockets / S-25 / line charge are cannon class");
  req(c("portableantimissilemissiletanshe")==EcsThreatClass.FRIENDLY,"interceptor never a threat");
  req(c("rocket_shrapnel")==EcsThreatClass.FRIENDLY,"debris never a threat");
  var fleet=EcsThreatClassifier.classify(EcsThreatProbe.entity("fleet_missiles","fleetcruisemissileentity","ONIKS",false,false,false,false));
  req(fleet.cls()==EcsThreatClass.ANTI_SHIP&&fleet.fromTable(),"fleet round decides before the shared entity id");
  req(EcsThreatClassifier.classify(EcsThreatProbe.entity("fleet_missiles","x","KH31P",false,false,false,false)).cls()==EcsThreatClass.AIR_TO_GROUND,"ARM");
  req(EcsThreatClassifier.classify(EcsThreatProbe.entity("fleet_missiles","x","SM6",false,true,false,false)).cls()==EcsThreatClass.FRIENDLY,"own SAM is friendly");
  var shell=EcsThreatClassifier.classify(EcsThreatProbe.entity("big_shell","x",null,false,false,false,true));req(shell.cls()==EcsThreatClass.SHELL,"CBC shell flag");
  var unknown=EcsThreatClassifier.classify(EcsThreatProbe.entity("othermod_torpedo_x","x",null,false,false,false,false));
  req(unknown.cls()==EcsThreatClass.ANTI_SHIP&&!unknown.fromTable(),"name fallback marks itself");
  req(EcsThreatClassifier.classify(EcsThreatProbe.entity("othermod_rocket","x",null,false,false,false,false)).cls()==EcsThreatClass.SHELL,"unknown rocket fallback");
  req(EcsThreatClassifier.classify(EcsThreatProbe.platform(true,false,false)).cls()==EcsThreatClass.AIRCRAFT,"aircraft platform");
  req(EcsThreatClassifier.classify(EcsThreatProbe.platform(true,true,false)).cls()==EcsThreatClass.DRONE,"drone platform");
  req(EcsThreatClassifier.value(EcsThreatClass.ANTI_SHIP,false,true,3,10)>EcsThreatClassifier.value(EcsThreatClass.ANTI_SHIP,false,false,20,10),"inbound and close is more dangerous");
  req(EcsThreatClassifier.value(EcsThreatClass.CRUISE,true,false,-1,5)>EcsThreatClassifier.value(EcsThreatClass.CRUISE,false,false,-1,5),"nuclear payload");
  req(EcsThreatClassifier.value(EcsThreatClass.FRIENDLY,true,true,0,99)==0,"friendly is worthless");
  req(EcsThreatClassifier.value(EcsThreatClass.ANTI_SHIP,true,true,0,1e9)<=200,"bounded");
  for(var k:EcsThreatClass.values())req(EcsThreatClass.fromCode(k.code)==k&&EcsThreatClass.fromTag(k.tag)==k,"codes/tags round trip "+k);
  req(EcsThreatClass.fromTag("MSL")==EcsThreatClass.ANTI_SHIP&&EcsThreatClass.fromTag("CM")==EcsThreatClass.CRUISE,"old tags still map");
  // receipts
  EcsHitReceipts.clearAll();UUID t=new UUID(5,5);
  req(EcsHitReceipts.get("o",t,10)==null,"no receipt means unconfirmed");
  EcsHitReceipts.record("o",t,EcsShooterKind.VLS,7,10);
  req(EcsHitReceipts.get("o",t,11).interceptorId()==7,"receipt read back");
  req(EcsHitReceipts.get("n",t,11)==null,"other dimension");
  req(EcsHitReceipts.get("o",t,10+EcsHitReceipts.KEEP_TICKS+1)==null,"receipt expires");
  for(int i=0;i<EcsHitReceipts.CAP+50;i++)EcsHitReceipts.record("o",new UUID(9,i),EcsShooterKind.CIWS,0,20);
  req(EcsHitReceipts.get("o",new UUID(9,0),21)==null&&EcsHitReceipts.get("o",new UUID(9,EcsHitReceipts.CAP+49),21)!=null,"bounded, oldest dropped");
  EcsRejectTally tally=new EcsRejectTally();tally.add(EcsRejectReason.OUT_OF_ZONE);tally.add(EcsRejectReason.OUT_OF_ZONE);tally.add(EcsRejectReason.NO_AMMO);tally.add(EcsRejectReason.NONE);
  req(tally.total()==3&&tally.count(EcsRejectReason.OUT_OF_ZONE)==2&&tally.summary(1).equals("OUT_OF_ZONE=2"),"reject tally summary");
  req(tally.snapshot()[EcsRejectReason.NO_AMMO.code]==1,"snapshot by wire code");
  System.out.println("PASS pure "+n);
 }
}
'''


def ciws_tree(rev, harness, name):
    t = fx.base_tree()
    for k, v in CIWS_STUBS.items():
        t.add(k, v)
    for rel in ["aps/CiwsGunControl.java", "aps/ApsMode.java", "aps/ApsThreatHint.java", "aps/CiwsGunCache.java"]:
        t.real(rel, rev)
    t.raw(name + ".java", harness)
    return t


def coord_tree(rev):
    t = fx.base_tree()
    for k, v in COORD_STUBS.items():
        t.add(k, v)
    for rel in ["aps/ApsEngagementCoordinator.java", "aps/ApsMode.java", "aps/ApsThreatHint.java", "aps/ApsEngagement.java",
                "aps/ApsEngStatus.java", "aps/EcsEngageBook.java"]:
        t.real(rel, rev)
    t.raw("CoordChecks.java", COORD_CHECKS)
    return t


def pure_tree():
    t = fx.base_tree()
    for rel in ["EcsThreatClass", "EcsThreatProbe", "EcsThreatVerdict", "EcsThreatClassifier", "EcsHitReceipts",
                "EcsHitReceipt", "EcsShooterKind", "EcsRejectReason", "EcsRejectTally"]:
        t.real("ecs2/" + rel + ".java")
    t.raw("PureChecks.java", PURE_CHECKS)
    return t


def main():
    old = "--old" in sys.argv
    rev = fx.OLD_REV if old else None
    results = [
        ("A dispatch", fx.compile_run(ciws_tree(rev, CIWS_DISPATCH, "CiwsDispatchChecks"), "CiwsDispatchChecks")),
        ("B coordinator", fx.compile_run(coord_tree(rev), "CoordChecks")),
    ]
    if not old:
        results.append(("A release", fx.compile_run(ciws_tree(None, CIWS_NEW, "CiwsReleaseChecks"), "CiwsReleaseChecks")))
        results.append(("C/D pure", fx.compile_run(pure_tree(), "PureChecks")))
    bad = 0
    for name, (ok, out) in results:
        lines = out.strip().splitlines()
        why = [x for x in lines if "AssertionError" in x or x.startswith("COMPILE")]
        line = (why[0] if why and not ok else lines[-1]) if lines else ""
        if old:
            print(("EXPECTED-FAIL " if not ok else "UNEXPECTED-PASS ") + name + " :: " + line[:200])
            bad += ok
        else:
            print(("PASS " if ok else "FAIL ") + name + " :: " + (line if ok else out[-1500:]))
            bad += not ok
    if old:
        print("old baseline " + fx.OLD_REV + ": " + ("all key checks fail as required" if bad == 0 else f"{bad} check(s) unexpectedly pass"))
    if old:
        # --old is a regression proof: exit 1 means the old code FAILS these checks, as required.
        sys.exit(1 if bad == 0 else 2)
    sys.exit(1 if bad else 0)


if __name__ == "__main__":
    main()
