"""Execute the production WeaponDestruction wrapper down to Service.submit's flag.

Only external/lower-level dependencies are fixtures. A mutation removing the
inherited veto must fail, so the cluster queue's fixture-wrapper tests are not
the only evidence that false reaches block settlement.
"""
from pathlib import Path
import shutil
import subprocess
import tempfile
from test_cluster_sub_ops import STUBS as BASE, ROOT, JAVA, PACKAGE

STUBS = dict(BASE)
STUBS.pop('ClusterEntryTest.java')
STUBS.pop(PACKAGE+'destruction/WeaponDestruction.java')
STUBS[PACKAGE+'observer/ReplayCombatHooks.java']='package com.yourname.radaraddon.observer; public class ReplayCombatHooks{public static void blast(Object level,Object request,Object round){}}'
STUBS.update({
 'net/minecraft/world/phys/Vec3.java': '''package net.minecraft.world.phys;public class Vec3 {
 public final double x,y,z;public static final Vec3 ZERO=new Vec3(0,0,0);public Vec3(double a,double b,double c){x=a;y=b;z=c;}
 public double lengthSqr(){return x*x+y*y+z*z;}public Vec3 normalize(){double d=Math.sqrt(lengthSqr());return d==0?ZERO:new Vec3(x/d,y/d,z/d);}}''',
 'net/minecraft/world/entity/projectile/Projectile.java': '''package net.minecraft.world.entity.projectile;
 import net.minecraft.world.entity.Entity;import net.minecraft.world.level.Level;public class Projectile extends Entity {
 public Projectile(Level l){super(l);}public Entity getOwner(){return null;}}''',
 'net/minecraftforge/common/MinecraftForge.java': '''package net.minecraftforge.common;public class MinecraftForge {
 public static final Bus EVENT_BUS=new Bus();public static class Bus {public boolean cancel;public boolean post(Object event){return cancel;}}}''',
 'net/minecraftforge/event/level/ExplosionEvent.java': '''package net.minecraftforge.event.level;public class ExplosionEvent {
 public static class Start {public Start(Object level,Object explosion){}}}''',
 PACKAGE+'RadarAddonMod.java': '''package com.yourname.radaraddon;public class RadarAddonMod {
 public static final Log LOGGER=new Log();public static class Log {public void info(String s){}}}''',
 PACKAGE+'munitions/TaovNukeStrike.java': '''package com.yourname.radaraddon.munitions;import net.minecraft.world.entity.Entity;
 public class TaovNukeStrike {public static boolean isNuclearWarhead(Entity e){return false;}}''',
 PACKAGE+'combat/ShipDamageEvents.java': '''package com.yourname.radaraddon.combat;import net.minecraft.world.entity.Entity;
 public class ShipDamageEvents {public static long launchShipOf(Entity e){return 0;}}''',
 PACKAGE+'campaign/CampaignCombat.java': '''package com.yourname.radaraddon.campaign;import net.minecraft.world.entity.Entity;
 public class CampaignCombat {public static java.util.UUID owner(Entity e){return null;}}''',
 PACKAGE+'campaign/CampaignCollision.java': '''package com.yourname.radaraddon.campaign;import java.util.UUID;
 import net.minecraft.server.level.ServerLevel;import net.minecraft.world.phys.Vec3;public class CampaignCollision {
 public static void blast(ServerLevel l,UUID id,Vec3 at,double p,UUID owner,UUID source){}}''',
 PACKAGE+'company/strike/StrikeHooks.java': '''package com.yourname.radaraddon.company.strike;
 public class StrikeHooks {public static void blast(Object l,Object at,double p,Object owner,boolean bomb){}}''',
 PACKAGE+'bread/BombFallAudio.java': '''package com.yourname.radaraddon.bread;
 public class BombFallAudio {public static boolean isBombClass(Object source){return false;}}''',
 PACKAGE+'destruction/WeaponEntityBlast.java': '''package com.yourname.radaraddon.destruction;
 import net.minecraft.server.level.ServerLevel;import net.minecraft.world.entity.Entity;import net.minecraft.world.phys.Vec3;
 public class WeaponEntityBlast {public static int applied;public static boolean custom;
 public static void apply(ServerLevel l,Entity e,Vec3 v,float p,boolean customFeedback){applied++;custom=customFeedback;}}''',
 PACKAGE+'destruction/DestructionExplosion.java': '''package com.yourname.radaraddon.destruction;
 import net.minecraft.server.level.ServerLevel;import net.minecraft.world.entity.Entity;import net.minecraft.world.phys.Vec3;
 public class DestructionExplosion {public DestructionExplosion(ServerLevel l,Entity e,Vec3 v,float p){}}''',
 PACKAGE+'destruction/DestructionMath.java': '''package com.yourname.radaraddon.destruction;public class DestructionMath {
 public static long mix(long x){return x;}}''',
 PACKAGE+'destruction/ImpactSnapshot.java': '''package com.yourname.radaraddon.destruction;
 import net.minecraft.world.phys.Vec3;import net.minecraft.core.BlockPos;
 public record ImpactSnapshot(Vec3 hit,Object face,BlockPos blockPos,long waited) {}''',
 PACKAGE+'destruction/ImpactSnapshots.java': '''package com.yourname.radaraddon.destruction;
 import net.minecraft.world.entity.Entity;public class ImpactSnapshots {public static ImpactSnapshot take(Entity e,long now){return null;}}''',
 PACKAGE+'destruction/ImpactPoint.java': '''package com.yourname.radaraddon.destruction;import net.minecraft.server.level.ServerLevel;
 import net.minecraft.world.entity.Entity;import net.minecraft.world.phys.Vec3;public class ImpactPoint {
 public static Vec3 refine(ServerLevel l,Entity e,Vec3 v){return v;}}''',
 PACKAGE+'destruction/ImpactIncident.java': '''package com.yourname.radaraddon.destruction;import net.minecraft.world.phys.Vec3;
 public class ImpactIncident {public static Vec3 resolve(ImpactSnapshot s,Vec3 v,long now){return null;}
 public static Vec3 centerFor(ImpactSnapshot s,Vec3 at,boolean world,java.util.function.UnaryOperator<Vec3> local,java.util.function.UnaryOperator<Vec3> global){return null;}}''',
 PACKAGE+'destruction/WarheadPenetration.java': '''package com.yourname.radaraddon.destruction;import net.minecraft.world.entity.Entity;
 public class WarheadPenetration {public static double of(Entity e,double p){return 0;}}''',
 PACKAGE+'destruction/WeaponDestructionService.java': '''package com.yourname.radaraddon.destruction;
 import java.util.*;import net.minecraft.server.level.ServerLevel;public class WeaponDestructionService {
 public static final WeaponDestructionService INSTANCE=new WeaponDestructionService();
 public static final List<DestructionRequest> requests=new ArrayList<>();public static final List<Boolean> flags=new ArrayList<>();
 public static final Set<UUID> ids=new HashSet<>();public static void rememberLaunch(UUID id,long ship){}
 public static WeaponDestructionService get(ServerLevel l){return INSTANCE;}
 public static boolean custom;
 public boolean submit(ServerLevel l,DestructionRequest request,boolean checked,boolean blocksAllowed,
                       net.minecraft.world.entity.Entity original,boolean customFeedback){
 custom=customFeedback;
 if(!ids.add(request.id()))return false;requests.add(request);flags.add(blocksAllowed);return true;}}''',
 'ParentVetoTest.java': '''import com.yourname.radaraddon.destruction.*;import net.minecraft.server.MinecraftServer;
 import net.minecraft.server.level.ServerLevel;import net.minecraft.world.entity.Entity;import net.minecraftforge.common.MinecraftForge;
 public class ParentVetoTest {static int n;static void check(boolean b,String message){n++;if(!b)throw new AssertionError(message);}
 static boolean last(){return WeaponDestructionService.flags.get(WeaponDestructionService.flags.size()-1);}
 public static void main(String[] args){var level=new ServerLevel(new MinecraftServer(),"overworld");
  check(WeaponDestruction.withEntityDamage(level,null,100,80,-40,4,false),"false veto still accepts living explosion");
  check(!last(),"inherited block veto must reach production Service.submit");
  check(WeaponEntityBlast.applied==1,"false block flag keeps living damage");
  var first=WeaponDestructionService.requests.get(0);check(first.source()==null&&first.owner()==null,"child needs no retained parent entity");
  WeaponDestruction.withEntityDamage(level,null,100,80,-40,4,false);
  check(WeaponDestructionService.requests.size()==2&&!first.id().equals(WeaponDestructionService.requests.get(1).id()),"children keep independent event IDs");
  check(!last()&&WeaponEntityBlast.applied==2,"second child is not swallowed by main-blast dedupe");
  WeaponDestruction.withEntityDamage(level,null,100,80,-40,4);check(last(),"old signature remains enabled by default");
  Entity parent=new Entity(level);parent.getPersistentData().putBoolean("noGrief",true);
  WeaponDestruction.withEntityDamage(level,parent,100,80,-40,4,true);check(!last(),"new true flag cannot bypass current source veto");
  Entity normal=new Entity(level);WeaponDestruction.withEntityDamage(level,normal,100,80,-40,4,false);
  check(!last(),"explicit inherited false narrows normal source permission");
  check(!WeaponEntityBlast.custom&&!WeaponDestructionService.custom,"legacy feedback stays enabled");
  int before=WeaponEntityBlast.applied;
  var at=new net.minecraft.world.phys.Vec3(100,80,-40);
  check(WeaponDestruction.withCustomFeedback(level,at,4),"dedicated feedback accepted");
  check(WeaponEntityBlast.applied==before+1&&last(),"dedicated feedback keeps block and entity damage");
  check(WeaponEntityBlast.custom&&WeaponDestructionService.custom,"both event paths know the effect was sent");
  WeaponDestruction.withEntityDamage(level,null,100,80,-40,4);
  check(!WeaponEntityBlast.custom&&!WeaponDestructionService.custom,"simultaneous ordinary blast is independent");
  int queued=WeaponDestructionService.requests.size(),living=WeaponEntityBlast.applied;
  MinecraftForge.EVENT_BUS.cancel=true;
  check(!WeaponDestruction.withEntityDamage(level,null,100,80,-40,4,false),"Forge Start remains able to cancel child");
  check(!WeaponDestruction.withCustomFeedback(level,at,4),"Forge Start veto also applies to dedicated feedback");
  check(queued==WeaponDestructionService.requests.size()&&living==WeaponEntityBlast.applied,"cancelled child has no settlement/living damage");
  System.out.println("PASS "+n+" production parent-veto wrapper assertions");
 }}'''
})
STUBS['net/minecraft/world/entity/Entity.java'] = STUBS['net/minecraft/world/entity/Entity.java'].replace(
    'public boolean alive=true,foreign,fuse;',
    'public boolean alive=true,foreign,fuse;public final java.util.UUID uuid=java.util.UUID.randomUUID();'
    'public java.util.UUID getUUID(){return uuid;}public net.minecraft.world.phys.Vec3 position(){return new net.minecraft.world.phys.Vec3(100,80,-40);}'
    'public Entity getType(){return this;}public String toShortString(){return "fixture";} public int getId(){return 0;}public int tickCount;')
STUBS['net/minecraft/nbt/CompoundTag.java'] = STUBS['net/minecraft/nbt/CompoundTag.java'].replace(
    'public boolean getBoolean', 'public long getLong(String key){return 0;}public boolean contains(String s){return v.containsKey(s);}public boolean getBoolean')
STUBS[PACKAGE+'destruction/TerminalDiag.java']='package com.yourname.radaraddon.destruction; public class TerminalDiag{public static boolean declined(Object e,String reason,Object point){return false;}public static void note(String key,String message){}}'
STUBS[PACKAGE+'destruction/DiagThrottle.java']='package com.yourname.radaraddon.destruction; public class DiagThrottle{public static long allow(String key){return -1;}}'
STUBS[PACKAGE+'vs2/VsPhysics.java'] = STUBS[PACKAGE+'vs2/VsPhysics.java'][:-1] + '''
 public static Vec3 pointToLocal(Object ship,Vec3 p,boolean render){return p;}
 public static Vec3 directionToWorld(Object ship,Vec3 p,boolean render){return p;}}'''


def run(mutated=False):
    with tempfile.TemporaryDirectory(prefix='parent-veto-') as tmp:
        files=dict(STUBS)
        for name in ['WeaponDestruction','BlastWorldPoint','DestructionRequest','WarheadDestructionProfile','DestructionSchedule']:
            relative=PACKAGE+'destruction/'+name+'.java'
            files[relative]=(JAVA/relative).read_text(encoding='utf-8')
        if mutated:
            relative=PACKAGE+'destruction/WeaponDestruction.java'
            assert 'inheritedBlocksAllowed&&' in files[relative]
            files[relative]=files[relative].replace('inheritedBlocksAllowed&&','')
        paths=[]
        for name,source in files.items():
            path=Path(tmp)/name;path.parent.mkdir(parents=True,exist_ok=True);path.write_text(source,encoding='utf-8');paths.append(str(path))
        compiled=subprocess.run([shutil.which('javac'),'-encoding','UTF-8','-d',tmp,*paths],capture_output=True,text=True,encoding='utf-8')
        assert compiled.returncode==0,compiled.stderr
        return subprocess.run([shutil.which('java'),'-cp',tmp,'ParentVetoTest'],capture_output=True,text=True,encoding='utf-8',timeout=20)


if __name__ == '__main__':
    result=run();assert result.returncode==0,result.stdout+result.stderr;print(result.stdout,end='')
    result=run(mutated=True)
    assert result.returncode!=0 and 'inherited block veto must reach' in result.stderr,result.stdout+result.stderr
    print('Counterexample CONFIRMED: removing inherited veto fails production wrapper test')
