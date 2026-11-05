"""RAM-1 ECS chain for the SeaRAM: the REAL Ecs2Station / EcsPlanner / EcsShotLedger / EcsLiveWorld / EcsArmory /
EcsSeaRamShooter (plus the rest of the ECS-2 adapters) compiled with javac against the signature stubs of
test_ecs2_boundary.py, then a console scan with an incoming missile and a SeaRAM as the only anti-missile launcher:
it must be listed (label RAM, VLS pool), planned, dispatched to the turret as an ECS shot, entered in the engagement
book, take the ECS lease, wait for the result (shoot-look-shoot), drop out of the plan in REDSTONE / OFF mode, and be
released when the console goes OFF. The bread VLS still answers first when it has a ready cell.
Each mutant of the production sources must fail the run. Not a Minecraft compile: Gradle stays "编译待验".
Run: python tools/ai/test_searam_ecs.py
"""
import sys
import ecs2_fixtures as fx
import test_ecs2_boundary as boundary

boundary.S["com.yourname.radaraddon.aps.ApsFireControl"] = (
    "public class ApsFireControl {public static boolean cells=true;public static java.util.List<ApsCellStatus> findReadyCells("
    "net.minecraft.server.level.ServerLevel l,net.minecraft.core.BlockPos p){return cells?java.util.List.of(new ApsCellStatus("
    "new net.minecraft.core.BlockPos(1,64,1),4,0,true)):java.util.List.of();}}")

RUN = r'''
import com.yourname.radaraddon.ecs2.*;import com.yourname.radaraddon.aps.*;import com.yourname.radaraddon.antimissile.*;import net.minecraft.core.*;import net.minecraft.server.level.*;import java.util.*;
public class RamEcsRun {
 static int n;static void req(boolean c,String m){if(!c)throw new AssertionError(m);n++;}
 static EcsTrackView msl(UUID id,double d){return new EcsTrackView(id,EcsThreatClass.ANTI_SHIP,90,d,4,true,true,5,8,8,0,true,true,true,0,d,70,0,-8,0,0);}
 public static void main(String[] a){
  ApsFireControl.cells=false;
  ServerLevel l=new ServerLevel();BlockPos console=new BlockPos(0,64,0);
  var ram=new SeaRamBlockEntity(new BlockPos(6,64,6),l);l.bes.put(ram.getBlockPos(),ram);
  EcsArmory.clearAll();var w=new EcsLiveWorld(l,console,false);var st=new Ecs2Station();
  UUID id=new UUID(5,5);
  st.scan(w,ApsMode.AUTO,List.of(msl(id,300)),0,64,0);
  var sh=st.shooters();EcsShooterState rs=null;for(var s:sh)if("RAM".equals(s.label()))rs=s;
  req(rs!=null&&rs.kind()==EcsShooterKind.VLS&&rs.loaded()==11&&rs.health()==100,"weapon panel lists RAM in the VLS pool ("+sh+")");
  req(ram.shots==1&&ram.lastSource==SeaRamControl.S_ECS,"planned and dispatched to the turret as an ECS shot");
  req(ApsEngagementCoordinator.noted.contains(id),"ECS shot entered in the engagement book");
  req(console.equals(ram.lease),"the scan took the turret's ECS lease");
  l.time+=5;st.scan(w,ApsMode.AUTO,List.of(msl(id,280)),0,64,0);
  req(ram.shots==1&&st.lastPlan().reasons().get(id)==EcsRejectReason.WAIT_RESULT,"shoot-look-shoot: waits for the round in flight");
  // ECS off: weapons released, the turret goes back to its own mode at once.
  l.time+=5;st.scan(w,ApsMode.OFF,List.of(msl(id,260)),0,64,0);req(ram.lease==null,"ECS OFF releases the turret");
  // Too close for the VLS layer (documented: the CIWS layer owns < 30 blocks).
  var st2=new Ecs2Station();UUID id2=new UUID(6,6);l.time+=5;st2.scan(w,ApsMode.AUTO,List.of(msl(id2,20)),0,64,0);
  req(ram.shots==1&&st2.lastPlan().reasons().get(id2)==EcsRejectReason.TOO_CLOSE,"inside 30 blocks: TOO_CLOSE");
  // REDSTONE / OFF mode: listed but never planned, no lease.
  for(SeaRamMode m:new SeaRamMode[]{SeaRamMode.REDSTONE,SeaRamMode.OFF}){
   ram.mode=m;ram.lease=null;var st3=new Ecs2Station();UUID id3=new UUID(7,m.code);l.time+=5;st3.scan(w,ApsMode.AUTO,List.of(msl(id3,300)),0,64,0);
   var r3=st3.lastPlan().reasons().get(id3);
   req(ram.shots==1&&ram.lease==null&&(r3==EcsRejectReason.NO_AMMO||r3==EcsRejectReason.NO_SHOOTER),m+" mode: not planned ("+r3+")");
  }
  var t9=msl(new UUID(9,1),300);req(w.fire(new EcsPlanItem(t9.id(),EcsShooterKind.VLS,-1,1,t9.cls(),EcsLogCode.MANUAL_FIRE),t9,null)==-1&&ram.shots==1,"OFF turret refuses a direct VLS dispatch");
  ram.mode=SeaRamMode.AUTO;
  // Operator switched it off on the weapon panel: no lease, not planned.
  var st4=new Ecs2Station();st4.toggleForTest(ram.getBlockPos().asLong());UUID id4=new UUID(8,8);l.time+=5;ram.lease=null;
  st4.scan(w,ApsMode.AUTO,List.of(msl(id4,300)),0,64,0);req(ram.shots==1&&ram.lease==null,"disabled on the weapon panel: no lease, no shot");
  // A ready bread VLS answers first.
  ApsFireControl.cells=true;var st5=new Ecs2Station();UUID id5=new UUID(9,9);l.time+=5;int before=ApsEngagementCoordinator.launches;
  st5.scan(w,ApsMode.AUTO,List.of(msl(id5,300)),0,64,0);req(ApsEngagementCoordinator.launches==before+1&&ram.shots==1,"bread VLS first");
  // Bread VLS listed but cannot launch (cooling / hatch / IFF): the SeaRAM answers in its place.
  ApsEngagementCoordinator.refuse=true;var st6=new Ecs2Station();UUID id6=new UUID(10,10);l.time+=5;
  st6.scan(w,ApsMode.AUTO,List.of(msl(id6,300)),0,64,0);req(ram.shots==2,"bread VLS refuses -> SeaRAM fires");ApsEngagementCoordinator.refuse=false;
  System.out.println("PASS searam ECS chain "+n);
 }
}
'''

MUTANTS = [
    ("ecs2/EcsArmory.java", "&& EcsSeaRamShooter.controllable(r)) out.add(new EcsSeaRamShooter(r, console));", "&& EcsSeaRamShooter.controllable(r)) {}"),
    ("ecs2/EcsSeaRamShooter.java", "be.cooldown(), 0, accepts ? 100 : 0, enabled,", "be.cooldown(), 0, 100, enabled,"),
    ("ecs2/EcsSeaRamShooter.java", "if (accepts && enabled) be.notifyEcs(console);", "be.notifyEcs(console);"),
    ("ecs2/EcsSeaRamShooter.java", "ApsEngagementCoordinator.noteLaunch(level, console, track.id(), arrow);", ""),
    ("ecs2/EcsSeaRamShooter.java", "Entity arrow = be.fireAt(level, threat, SeaRamControl.S_ECS);", "Entity arrow = be.fireAt(level, threat, SeaRamControl.S_AUTO);"),
    ("ecs2/EcsSeaRamShooter.java", "if (!SeaRamControl.ecsFires(be.mode()) || be.ammo() <= 0 || be.cooldown() > 0) return -1;", ""),
    ("ecs2/EcsLiveWorld.java", "if (s instanceof EcsSeaRamShooter r) r.release(console);", "if (s instanceof EcsSeaRamShooter r) {}"),
    ("ecs2/EcsLiveWorld.java", "                if (res >= 0) return res;\n", "                if (res >= 0) return res;\n                if (s instanceof EcsVlsShooter) return -1;\n"),
]


def tree(over=None):
    t = boundary.tree()
    t.real("antimissile/SeaRamControl.java")
    # Station hook for the weapon-panel switch: the real toggle path is a C2S command, this adds a test door only.
    key = fx.PKG + "ecs2/Ecs2Station.java"
    src = t.files[key]
    i = src.rindex("}")
    t.files[key] = src[:i] + "    public void toggleForTest(long k) { disabled.add(k); }\n}\n"
    if over:
        rel, old, new = over
        k = fx.PKG + rel
        assert t.files[k].count(old) == 1, (rel, old)
        t.files[k] = t.files[k].replace(old, new)
    t.raw("RamEcsRun.java", RUN)
    return t


def main():
    ok, out = fx.compile_run(tree(), "RamEcsRun")
    print("\n".join(x for x in out.strip().splitlines() if "Picked up" not in x)[-3000:])
    if not ok:
        return 1
    caught = 0
    for m in MUTANTS:
        ok2, out2 = fx.compile_run(tree(m), "RamEcsRun")
        if ok2:
            print("MUTANT SURVIVED:", m[0], m[1][:80])
            return 1
        if out2.startswith("COMPILE"):
            print("MUTANT DOES NOT COMPILE:", m[0], out2[:800])
            return 1
        caught += 1
    print("PASS searam ECS mutants %d/%d caught" % (caught, len(MUTANTS)))
    return 0


if __name__ == "__main__":
    sys.exit(main())
