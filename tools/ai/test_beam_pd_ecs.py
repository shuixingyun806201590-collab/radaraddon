"""LZ-1 ECS chain: the REAL Ecs2Station / EcsPlanner / EcsShotLedger / EcsLiveWorld / EcsArmory / EcsBeamPdShooter +
BeamPdTuning compiled against the signature stubs of test_ecs2_boundary.py (BeamPdBlockEntity stub = its ECS API), then a
console scan with an incoming missile and a beam turret as the only anti-missile weapon: listed as "LZ" (VLS pool, reach 600,
rounds = FE / kill estimate), planned, ordered (ecsEngage), lease taken, the ledger waits (id 0 = not followable) and books
the kill receipt as a hit, a second order is refused while busy, REDSTONE / OFF / no FE drop it from the plan, ECS OFF
releases it, a ready bread VLS still answers first. Each mutant must fail. Not a Minecraft compile.
Run: python tools/ai/test_beam_pd_ecs.py
"""
import sys
import ecs2_fixtures as fx
import test_searam_ecs as ramecs  # installs the switchable ApsFireControl stub into the boundary stub set

RUN = r'''
import com.yourname.radaraddon.ecs2.*;import com.yourname.radaraddon.aps.*;import com.yourname.radaraddon.antimissile.*;import com.yourname.radaraddon.beampd.*;import com.yourname.radaraddon.ActiveMissileIndex;
import net.minecraft.core.*;import net.minecraft.server.level.*;import java.util.*;
public class BeamEcsRun {
 static int n;static void req(boolean c,String m){if(!c)throw new AssertionError(m);n++;}
 static EcsTrackView msl(UUID id,double d){return new EcsTrackView(id,EcsThreatClass.ANTI_SHIP,90,d,4,true,true,5,8,8,0,true,true,true,0,d,70,0,-8,0,0);}
 static EcsShooterState lz(List<EcsShooterState> sh){for(var s:sh)if(s.label().startsWith("LZ"))return s;return null;}
 public static void main(String[] a){
  ApsFireControl.cells=false;
  ServerLevel l=new ServerLevel();BlockPos console=new BlockPos(0,64,0);
  var bz=new BeamPdBlockEntity(new BlockPos(7,64,7),l);l.bes.put(bz.getBlockPos(),bz);
  EcsArmory.clearAll();var w=new EcsLiveWorld(l,console,false);var st=new Ecs2Station();
  UUID id=new UUID(5,5);
  st.scan(w,ApsMode.AUTO,List.of(msl(id,300)),0,64,0);
  var s=lz(st.shooters());
  req(s!=null&&s.kind()==EcsShooterKind.VLS&&"LZ".equals(s.label())&&s.maxRange()==600&&s.health()==100,"weapon panel lists LZ in the VLS pool, reach 600");
  req(s.loaded()==BeamPdTuning.roundsFor(120000)&&s.loaded()>=1,"rounds = FE / kill estimate ("+s.loaded()+")");
  req(bz.orders==1&&console.equals(bz.lease),"planned, ordered and leased");
  var shots=st.lastPlan();
  l.time+=5;st.scan(w,ApsMode.AUTO,List.of(msl(id,280)),0,64,0);
  req(bz.orders==1&&st.lastPlan().reasons().get(id)==EcsRejectReason.WAIT_RESULT,"waits for its beam (shoot-look-shoot)");
  // the kill receipt (BeamPdKill: kind VLS, interceptor 0) books a hit
  EcsHitReceipts.record("minecraft:overworld",id,EcsShooterKind.VLS,0,l.getGameTime());
  l.time+=5;ActiveMissileIndex.e.alive=false;st.scan(w,ApsMode.AUTO,List.of(),0,64,0);ActiveMissileIndex.e.alive=true;
  req(st.ledgerHitsForTest()==1,"kill receipt booked as a hit");
  // busy: a second threat is not ordered to the same turret
  var st2=new Ecs2Station();UUID id2=new UUID(6,6);l.time+=5;
  st2.scan(w,ApsMode.AUTO,List.of(msl(id2,300)),0,64,0);req(bz.orders==1,"busy turret not ordered again ("+bz.orders+")");
  var t8=msl(new UUID(6,7),300);req(w.fire(new EcsPlanItem(t8.id(),EcsShooterKind.VLS,-1,1,t8.cls(),EcsLogCode.MANUAL_FIRE),t8,null)==-1&&bz.orders==1,"busy: direct dispatch refused");
  bz.target=null;
  var t0=msl(new UUID(6,8),300);req(w.fire(new EcsPlanItem(t0.id(),EcsShooterKind.VLS,-1,1,t0.cls(),EcsLogCode.MANUAL_FIRE),t0,null)==0&&bz.orders==2,"an order returns id 0 (no interceptor to follow)");
  bz.target=null;
  // no FE: not planned
  bz.fe=0;var st3=new Ecs2Station();UUID id3=new UUID(7,7);l.time+=5;st3.scan(w,ApsMode.AUTO,List.of(msl(id3,300)),0,64,0);
  req(bz.orders==2&&lz(st3.shooters()).ready()==0,"no FE: no order");bz.fe=120000;
  // REDSTONE / OFF: listed, never planned, no lease
  for(SeaRamMode m:new SeaRamMode[]{SeaRamMode.REDSTONE,SeaRamMode.OFF}){
   bz.mode=m;bz.lease=null;var s4=new Ecs2Station();UUID id4=new UUID(8,m.code);l.time+=5;s4.scan(w,ApsMode.AUTO,List.of(msl(id4,300)),0,64,0);
   req(bz.orders==2&&bz.lease==null&&lz(s4.shooters()).health()==0&&lz(s4.shooters()).label().startsWith("LZ "),m+": listed, not planned, no lease");
   var t9=msl(new UUID(9,m.code),300);req(w.fire(new EcsPlanItem(t9.id(),EcsShooterKind.VLS,-1,1,t9.cls(),EcsLogCode.MANUAL_FIRE),t9,null)==-1,m+": direct dispatch refused");
  }
  bz.mode=SeaRamMode.AUTO;
  var s7=new Ecs2Station();s7.toggleForTest(bz.getBlockPos().asLong());bz.lease=null;l.time+=5;s7.scan(w,ApsMode.AUTO,List.of(msl(new UUID(12,1),300)),0,64,0);
  req(bz.lease==null&&bz.orders==2,"disabled on the weapon panel: no lease, no order");
  // ECS OFF releases
  var s5=new Ecs2Station();l.time+=5;s5.scan(w,ApsMode.AUTO,List.of(msl(new UUID(10,1),300)),0,64,0);req(console.equals(bz.lease),"leased again");
  l.time+=5;s5.scan(w,ApsMode.OFF,List.of(msl(new UUID(10,1),300)),0,64,0);req(bz.lease==null,"ECS OFF releases the turret");
  // bread VLS first
  bz.target=null;ApsFireControl.cells=true;var s6=new Ecs2Station();int before=ApsEngagementCoordinator.launches,o=bz.orders;l.time+=5;
  s6.scan(w,ApsMode.AUTO,List.of(msl(new UUID(11,1),300)),0,64,0);req(ApsEngagementCoordinator.launches==before+1&&bz.orders==o,"bread VLS first");
  // flight bound for the ledger
  var sh=new EcsBeamPdShooter(bz,console);long ft=sh.flightTicks(l,msl(id,300));
  req(ft>=BeamPdTuning.DEPLOY_TICKS+BeamPdTuning.ticksToKill(300,1,16)&&ft<=400,"ledger bound covers doors + dwell ("+ft+")");
  System.out.println("PASS beam pd ECS chain "+n);
 }
}
'''

MUTANTS = [
    ("ecs2/EcsArmory.java", "&& EcsBeamPdShooter.controllable(b)) out.add(new EcsBeamPdShooter(b, console));", "&& EcsBeamPdShooter.controllable(b)) {}"),
    ("ecs2/EcsBeamPdShooter.java", "be.yaw(), be.phase() == BeamPdTuning.P_LASING,\n                EcsBudget.VLS_MIN_RANGE, BeamPdTuning.RANGE,", "be.yaw(), be.phase() == BeamPdTuning.P_LASING,\n                EcsBudget.VLS_MIN_RANGE, 400,"),
    ("ecs2/EcsBeamPdShooter.java", "if (accepts && enabled) be.notifyEcs(console);", "be.notifyEcs(console);"),
    ("ecs2/EcsBeamPdShooter.java", "if (!SeaRamControl.ecsFires(be.mode()) || !BeamPdTuning.canLase(be.energy()) || be.ecsBusy()) return -1;", ""),
    ("ecs2/EcsBeamPdShooter.java", "boolean ready = BeamPdTuning.canLase(be.energy()) && !be.ecsBusy();", "boolean ready = true;"),
    ("ecs2/EcsBeamPdShooter.java", "0, accepts ? 100 : 0, enabled", "0, 100, enabled"),
    ("ecs2/EcsLiveWorld.java", "else if (s instanceof EcsBeamPdShooter z) z.release(console);", ""),
    ("ecs2/EcsBeamPdShooter.java", "return 0;\n    }", "return 77;\n    }"),
]


def tree(over=None):
    t = ramecs.boundary.tree()
    t.real("antimissile/SeaRamControl.java")
    key = fx.PKG + "ecs2/Ecs2Station.java"
    src = t.files[key]
    i = src.rindex("}")
    t.files[key] = src[:i] + "    public long ledgerHitsForTest() { return ledger.hits(); }\n    public void toggleForTest(long k) { disabled.add(k); }\n}\n"
    if over:
        rel, old, new = over
        k = fx.PKG + rel
        assert t.files[k].count(old) == 1, (rel, old)
        t.files[k] = t.files[k].replace(old, new)
    t.raw("BeamEcsRun.java", RUN)
    return t


def main():
    ok, out = fx.compile_run(tree(), "BeamEcsRun")
    print("\n".join(x for x in out.strip().splitlines() if "Picked up" not in x)[-3000:])
    if not ok:
        return 1
    caught = 0
    for m in MUTANTS:
        ok2, out2 = fx.compile_run(tree(m), "BeamEcsRun")
        if ok2:
            print("MUTANT SURVIVED:", m[0], m[1][:90])
            return 1
        if out2.startswith("COMPILE"):
            print("MUTANT DOES NOT COMPILE:", m[0], m[1][:60], "\n".join(x for x in out2.splitlines() if "Picked" not in x)[:800])
            return 1
        caught += 1
    print("PASS beam pd ECS mutants %d/%d caught" % (caught, len(MUTANTS)))
    return 0


if __name__ == "__main__":
    sys.exit(main())
