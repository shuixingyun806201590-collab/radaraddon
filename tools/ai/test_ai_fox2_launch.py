"""User 11-05: AI rounds use designated-target tracking, not the full player acquisition mechanism.
The previous hard-gate/search-only harnesses are retained as history, superseded by the user's explicit simplification.
"""
from pathlib import Path
import subprocess
from test_ir_vehicle_capture import run, S, P, ROOT
from test_kg_bay_runtime import method
from fixtures.ai_ir_support import SOURCES as CM_BOUNDARIES

def sources(body):
    extra = {
        P+'ai/tac/TacWeapons.java': '''package com.yourname.radaraddon.ai.tac;
import net.minecraft.server.level.ServerLevel;import net.minecraft.world.phys.Vec3;
import net.minecraft.resources.ResourceLocation;import net.minecraft.world.entity.*;import net.minecraft.nbt.CompoundTag;
import net.minecraft.core.BlockPos;import net.minecraftforge.registries.ForgeRegistries;
import com.yourname.radaraddon.ai.*;import com.yourname.radaraddon.*;
import com.yourname.radaraddon.guidance.aam.AamKind;import com.yourname.radaraddon.bread.procedures.RackVsLaunch;
import com.yourname.radaraddon.munitions.TaovHeBlast;public class TacWeapons {'''+body+'}',
        'net/minecraft/resources/ResourceLocation.java':'package net.minecraft.resources;public record ResourceLocation(String id){}',
        'net/minecraft/world/entity/EntityType.java':'''package net.minecraft.world.entity;public class EntityType<T extends Entity>{public static int created;public Entity create(net.minecraft.server.level.ServerLevel l){created++;return new Entity(l);}}''',
        'net/minecraftforge/registries/ForgeRegistries.java':'''package net.minecraftforge.registries;public class ForgeRegistries {public static Registry ENTITY_TYPES=new Registry();public static class Registry {public net.minecraft.world.entity.EntityType<?> getValue(Object id){return new net.minecraft.world.entity.EntityType<>();}}}''',
        P+'ai/AiMissilePath.java':'''package com.yourname.radaraddon.ai;public class AiMissilePath{public static boolean clear(net.minecraft.server.level.ServerLevel l,net.minecraft.world.phys.Vec3 a,net.minecraft.world.phys.Vec3 b){return true;}}''',
        P+'ai/BvrAirShot.java':'''package com.yourname.radaraddon.ai;import net.minecraft.resources.ResourceLocation;public class BvrAirShot{public static ResourceLocation CLOSE=new ResourceLocation("close"),FAR=new ResourceLocation("far");public static float he(Object o){return 10;}}''',
        P+'ai/BvrShotWindow.java':'''package com.yourname.radaraddon.ai;import net.minecraft.world.phys.Vec3;public class BvrShotWindow{public static Vec3 launchDir(Vec3 a,Vec3 b){return b.subtract(a).normalize();}public static void lookAlong(net.minecraft.world.entity.Entity e,Vec3 d){}}''',
        P+'ai/BvrBioBurst.java':'package com.yourname.radaraddon.ai;public class BvrBioBurst{public static String TAG="bio";}',
        P+'ai/AiMissileKind.java':'package com.yourname.radaraddon.ai;public enum AiMissileKind{FAR2;public int id(){return 2;}}',
        P+'ai/tac/TacSense.java':'''package com.yourname.radaraddon.ai.tac;public class TacSense{public static net.minecraft.core.BlockPos brainPos(Object ship){return new net.minecraft.core.BlockPos(0,100,0);}}''',
        P+'bread/procedures/RackVsLaunch.java':'''package com.yourname.radaraddon.bread.procedures;public class RackVsLaunch{public static void stampShipVelocityBeforeSpawn(net.minecraft.world.entity.Entity e,net.minecraft.server.level.ServerLevel l,net.minecraft.core.BlockPos p){e.getPersistentData().putBoolean("stamped",true);}}''',
        P+'munitions/TaovHeBlast.java':'package com.yourname.radaraddon.munitions;public class TaovHeBlast{public static String NBT_AI_HE="he";}',
        P+'MissileGuidanceSystem.java':'''package com.yourname.radaraddon;public class MissileGuidanceSystem{public static int radar;public static void register(net.minecraft.world.entity.Entity e,long id){radar++;}}''',
        P+'guidance/ir/IrSeekerFlight.java':'''package com.yourname.radaraddon.guidance.ir;public class IrSeekerFlight{public static void cue(net.minecraft.world.entity.Entity e,IrCue c){e.getPersistentData().putLong("capture",c.shipId);}}''',
        P+'guidance/aam/IrLaunchCueService.java':'package com.yourname.radaraddon.guidance.aam;public class IrLaunchCueService{public static String NBT_SHOT="shot";public static long nextShot(){return 1;}}',
    }
    extra[P+'BreadMissileVsSafety.java']=S[P+'BreadMissileVsSafety.java'].replace('public class BreadMissileVsSafety {','public class BreadMissileVsSafety {public static String NBT_ARM_TICKS="arm";public static void rememberLaunchContext(net.minecraft.world.entity.Entity e){}').replace('return 0;','return e.getPersistentData().getLong("launch");')
    extra[P+'guidance/aam/AamKind.java']=S[P+'guidance/aam/AamKind.java'].replace('ARH_FOX3_FAR }','ARH_FOX3_FAR;public void tag(net.minecraft.world.entity.Entity e){e.getPersistentData().putBoolean("ir",this==IR_FOX2);} public static AamKind fromEntity(net.minecraft.world.entity.Entity e){return e.getPersistentData().getBoolean("ir")?IR_FOX2:ARH_FOX3_FAR;} }')
    extra['net/minecraft/nbt/CompoundTag.java']=S['net/minecraft/nbt/CompoundTag.java'].replace('private final Map', 'public void putBoolean(String k,boolean v){m.put(k,v);}public void putFloat(String k,float v){m.put(k,v);}public void putString(String k,String v){m.put(k,v);}public String getString(String k){return m.get(k) instanceof String s?s:"";}public void remove(String k){m.remove(k);}public boolean getBoolean(String k){return Boolean.TRUE.equals(m.get(k));} private final Map')
    extra['net/minecraft/world/entity/Entity.java']=S['net/minecraft/world/entity/Entity.java'].replace('public class Entity {','public class Entity {public net.minecraft.nbt.CompoundTag nbt=new net.minecraft.nbt.CompoundTag();public net.minecraft.nbt.CompoundTag getPersistentData(){return nbt;}public void setPos(Vec3 v){pos=v;}public void setDeltaMovement(Vec3 v){}')
    extra['net/minecraft/server/level/ServerLevel.java']=S['net/minecraft/server/level/ServerLevel.java'].replace('public long time=100;', '''public Entity last;public boolean addFreshEntity(Entity e){if(e.getPersistentData().getBoolean("ir")&&!e.getPersistentData().getBoolean("owned"))throw new AssertionError("IR cue must precede spawn");last=e;return true;}public long time=100;''')
    extra[P+'guidance/ir/IrSeekerFlight.java']='''package com.yourname.radaraddon.guidance.ir;
import net.minecraft.world.entity.Entity;import net.minecraft.world.phys.Vec3;import net.minecraft.nbt.CompoundTag;
public class IrSeekerFlight {public static final String NBT_SEARCH_ONLY="search",NBT_OWNED="owned",NBT_CUE_SHIP="ship",NBT_CUE_ENTITY="entity",NBT_CUE_CONTACT="contact",NBT_CUE_POS="cue",NBT_CUE_KEY="key";
'''+''.join(method('guidance/ir/IrSeekerFlight.java',signature) for signature in (
        'public static void cue(Entity e,long shipId)', 'public static void cue(Entity e,IrCue c)', 'public static void searchCue(Entity e,Vec3 point)'))+'}'
    extra.update(CM_BOUNDARIES)
    for key in ['guidance/ir/AiIrGuidance.java','guidance/aam/DecoySim.java']:
        extra[P+key]=(ROOT/'src/main/java'/P/key).read_text(encoding='utf-8')
    return extra

PREVIOUS_GATE_HARNESS='''import com.yourname.radaraddon.guidance.ir.*;import com.yourname.radaraddon.vs2.*;
import com.yourname.radaraddon.ai.tac.TacWeapons;import com.yourname.radaraddon.MissileGuidanceSystem;
import net.minecraft.server.level.ServerLevel;import net.minecraft.world.phys.Vec3;import net.minecraft.world.entity.EntityType;
public class CaptureChecks{static int n;static void ok(boolean b,String s){n++;if(!b)throw new AssertionError(s);}
public static void main(String[]args){var l=new ServerLevel();var p=new Vec3(0,100,0);var nose=new Vec3(0,0,1);var t=new Vec3(0,100,500);
IrSceneShips.snap.ships=new VsShipCache.CachedShip[]{new VsShipCache.CachedShip(7,t,Vec3.ZERO,5,5)};
ok(!TacWeapons.missile(l,8L,8,7,p,nose,t,true)&&EntityType.created==0,"cold target must not spawn a FOX2");
IrSceneShips.engine=IrSignature.JET*2;l.time+=2;
ok(!TacWeapons.missile(l,8L,8,7,p,nose,t,true)&&EntityType.created==0,"warming must not create ammo");l.time+=2;
ok(TacWeapons.missile(l,8L,8,7,p,nose,t,true),"hot captured AI may fire");
ok(l.last.nbt.getLong("capture")==7&&l.last.nbt.getLong("shot")>0,"actual captured target and shot handed off");
ok(l.last.nbt.getBoolean("stamped"),"carrier velocity stamped");ok(MissileGuidanceSystem.radar==0,"FOX2 never re-enters radar registration");
IrSceneShips.engine=0;IrRackSeeker.clear();l.time+=20;ok(TacWeapons.missile(l,8L,8,7,p,nose,t,false),"FOX3 retains radar path without IR gate");
ok(MissileGuidanceSystem.radar==1,"FOX3 radar registration retained");System.out.println("PASS "+n+" tactical launch assertions");}}
'''

POST_LAUNCH_SEARCH_HARNESS='''import com.yourname.radaraddon.guidance.ir.*;import com.yourname.radaraddon.vs2.*;
import com.yourname.radaraddon.ai.tac.TacWeapons;import com.yourname.radaraddon.MissileGuidanceSystem;
import net.minecraft.server.level.ServerLevel;import net.minecraft.world.phys.Vec3;import net.minecraft.world.entity.EntityType;
public class CaptureChecks{static int n;static void ok(boolean b,String s){n++;if(!b)throw new AssertionError(s);}
public static void main(String[]args){var l=new ServerLevel();var p=new Vec3(0,100,0);var nose=new Vec3(0,0,1);var t=new Vec3(80,100,500);
IrSceneShips.snap.ships=new VsShipCache.CachedShip[]{new VsShipCache.CachedShip(7,t,Vec3.ZERO,5,5)};
ok(TacWeapons.missile(l,8L,8,7,p,nose,t,true)&&EntityType.created==1,"virtual AI must still launch without pre-capture");
var tag=l.last.nbt;var cue=IrCue.load(tag,"cue");
ok(tag.getBoolean("search")&&cue.kind==IrCue.POS&&cue.shipId==0,"missing capture only hands off a point, never a ship lock");
ok(cue.pos.distanceTo(t)<1e-6&&tag.getLong("shot")>0,"requested search direction precedes spawn");
ok(!tag.contains("target_ship")&&!tag.contains("ai_target_ship"),"legacy radar target removed");
ok(tag.getBoolean("stamped")&&MissileGuidanceSystem.radar==0,"inherited motion retained, no radar registration");
var seeker=new IrSeekerState();IrSeekerLogic.searchCue(seeker,IrSeekerSpec.AAM,p,nose,cue.pos);
ok(!seeker.locked&&seeker.key.isEmpty(),"search cue grants no lock");
ok(IrSeekerLogic.angleDeg(seeker.axis,t.subtract(p))<.01,"optical axis starts at intended search bearing");
var seen=IrSceneScan.scan(l,p,seeker.axis,20,IrSeekerSpec.AAM,8,null,true);
ok(IrSeekerLogic.step(seeker,IrSeekerSpec.AAM,p,nose,seen,2).outcome==IrSeekerStep.SEARCH,"cold target cannot generate fake guidance");
IrSceneShips.engine=IrSignature.JET*2;
seen=IrSceneScan.scan(l,p,seeker.axis,20,IrSeekerSpec.AAM,8,null,true);
ok(IrSeekerLogic.step(seeker,IrSeekerSpec.AAM,p,nose,seen,2).outcome==IrSeekerStep.TRACK&&seeker.key.equals("ship:7"),"actual heat acquired after launch");
l.time+=2;IrVirtualLaunch.capture(l,8,7,p,nose);l.time+=2;
ok(TacWeapons.missile(l,8L,8,7,p,nose,t,true),"captured virtual shot still launches");
ok(!l.last.nbt.getBoolean("search")&&l.last.nbt.getLong("ship")==7,"real capture preferred when available");
IrSceneShips.engine=0;IrRackSeeker.clear();l.time+=20;ok(TacWeapons.missile(l,8L,8,7,p,nose,t,false),"FOX3 unchanged");
ok(MissileGuidanceSystem.radar==1,"only FOX3 registered with radar");System.out.println("PASS "+n+" virtual-launch/search/thermal-acquisition assertions");}}
'''

HARNESS='''import com.yourname.radaraddon.guidance.ir.*;import com.yourname.radaraddon.vs2.*;
import com.yourname.radaraddon.ai.tac.TacWeapons;import com.yourname.radaraddon.MissileGuidanceSystem;
import com.yourname.radaraddon.guidance.aam.*;import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.phys.Vec3;import net.minecraft.world.entity.*;import java.util.*;
public class CaptureChecks{static int n;static void ok(boolean b,String s){n++;if(!b)throw new AssertionError(s);}
public static void main(String[]args){var l=new ServerLevel();var p=new Vec3(0,100,0);var nose=new Vec3(0,0,1);var t=new Vec3(80,100,500);
IrSceneShips.snap.ships=new VsShipCache.CachedShip[]{new VsShipCache.CachedShip(7,t,Vec3.ZERO,5,5)};
IrSceneShips.engine=0;IrScanBudget.allowed=false;
ok(TacWeapons.missile(l,8L,8,7,p,nose,t,true)&&EntityType.created==1,"virtual AI must still launch without pre-capture");
var m=l.last;var tag=m.nbt;tag.putLong("launch",8);
ok(AiIrGuidance.owns(m)&&tag.getLong(AiIrGuidance.TARGET)==7,"explicit simplified-AI target stamp precedes spawn");
ok(!tag.contains("target_ship")&&!tag.contains("ai_target_ship")&&tag.getBoolean("stamped")&&tag.getLong("shot")>0,"handoff and carrier stamp retained");
var s=new IrSeekerState();var q=AiIrGuidance.sample(l,m,p,s,IrSeekerSpec.AAM);
ok(q.outcome==IrSeekerStep.TRACK&&q.primary.shipId==7,"cold designated target tracked without capture or scan budget");
ok(s.key.equals("ship:7")&&s.locked&&MissileGuidanceSystem.radar==0,"common IRCM/fuze target identity, no radar guidance");
var moved=new Vec3(150,120,400);var velocity=new Vec3(20,0,-30);
IrSceneShips.snap.ships=new VsShipCache.CachedShip[]{new VsShipCache.CachedShip(7,moved,velocity,5,5)};
q=AiIrGuidance.sample(l,m,p,s,IrSeekerSpec.AAM);
ok(q.primary.pos.distanceTo(moved)<1e-8&&q.aimVel.distanceTo(velocity)<1e-8,"moving target updates position and velocity");
var player=new Entity(l);player.nbt.putBoolean("ir",true);AiIrGuidance.arm(player,7);
ok(!AiIrGuidance.owns(player)&&!player.nbt.contains(AiIrGuidance.TARGET),"player cannot opt in through arm");
player.nbt.putLong(AiIrGuidance.TARGET,7);ok(!AiIrGuidance.owns(player),"marker without AI flag excluded");
player.nbt.putBoolean("ai_controlled",true);player.nbt.putBoolean("ir",false);ok(!AiIrGuidance.owns(player),"AI radar missile excluded");
var legacy=new Entity(l);legacy.nbt.putBoolean("ai_controlled",true);legacy.nbt.putBoolean("ir",true);ok(!AiIrGuidance.owns(legacy),"unstamped legacy shot unchanged");
var flare=new DecoySim(UUID.randomUUID(),moved.add(2,0,0),new Vec3(.1,0,0),CountermeasureCloud.TYPE_CHAFF,7);flare.age=4;DecoyCloudIndex.clouds.add(flare);
ok(AiIrGuidance.sample(l,m,p,s,IrSeekerSpec.AAM).primary.kind==IrHeatSource.SHIP,"chaff alone does not decoy IR");
DecoyCloudIndex.clouds.clear();flare=new DecoySim(UUID.randomUUID(),new Vec3(-400,100,0),Vec3.ZERO,CountermeasureCloud.TYPE_FLARE,7);flare.age=4;DecoyCloudIndex.clouds.add(flare);
ok(AiIrGuidance.sample(l,m,p,s,IrSeekerSpec.AAM).primary.kind==IrHeatSource.SHIP,"off-axis flare ignored");
DecoyCloudIndex.clouds.clear();flare=new DecoySim(UUID.randomUUID(),moved,Vec3.ZERO,CountermeasureCloud.TYPE_FLARE,8);flare.age=4;DecoyCloudIndex.clouds.add(flare);
ok(AiIrGuidance.sample(l,m,p,s,IrSeekerSpec.AAM).primary.kind==IrHeatSource.SHIP,"own launcher flare ignored");
DecoyCloudIndex.clouds.clear();flare=new DecoySim(UUID.randomUUID(),moved.add(2,0,0),new Vec3(.1,0,0),CountermeasureCloud.TYPE_FLARE,7);flare.age=4;DecoyCloudIndex.clouds.add(flare);
q=AiIrGuidance.sample(l,m,p,s,IrSeekerSpec.AAM);ok(q.primary.kind==IrHeatSource.FLARE&&CountermeasureCloud.isCommitted(m),"near-target hot flare seduces simplified round");
ok(q.aimVel.distanceTo(new Vec3(2,0,0))<1e-8,"flare velocity converted to blocks per second");
flare.pos=flare.pos.add(60,0,0);ok(AiIrGuidance.sample(l,m,p,s,IrSeekerSpec.AAM).primary.pos.distanceTo(flare.pos)<1e-8,"seduced round follows moving flare");
flare.age=140;ok(AiIrGuidance.sample(l,m,p,s,IrSeekerSpec.AAM).outcome==IrSeekerStep.LOST&&!s.locked,"burnt flare loses guidance, no snap-back");
tag.remove(CountermeasureCloud.KEY);DecoyCloudIndex.clouds.clear();
com.yourname.radaraddon.IffRegistry.friend=true;ok(AiIrGuidance.sample(l,m,p,s,IrSeekerSpec.AAM).outcome==IrSeekerStep.LOST,"friendly target rejected");com.yourname.radaraddon.IffRegistry.friend=false;
tag.putLong("launch",7);ok(AiIrGuidance.sample(l,m,p,s,IrSeekerSpec.AAM).outcome==IrSeekerStep.LOST,"own target rejected");tag.putLong("launch",8);
IrSceneShips.snap.ships=new VsShipCache.CachedShip[0];ok(AiIrGuidance.sample(l,m,p,s,IrSeekerSpec.AAM).outcome==IrSeekerStep.LOST,"missing target loses guidance");
l.live=false;ok(AiIrGuidance.sample(l,m,p,s,IrSeekerSpec.AAM).outcome==IrSeekerStep.LOST,"FakeLevel rejected");l.live=true;
ok(TacWeapons.missile(l,8L,8,7,p,nose,t,false)&&MissileGuidanceSystem.radar==1,"FOX3 unchanged");
System.out.println("PASS "+n+" simplified AI guidance and countermeasure assertions");}}
'''

def planner_sources(revision=None):
    """Compile the actual TacPilot magazine/observation/plan block, not a hand-written copy of the gate."""
    path='src/main/java/'+P+'ai/tac/TacPilot.java'
    text=(ROOT/path).read_text(encoding='utf-8') if revision is None else subprocess.check_output(['git','show',revision+':'+path],cwd=ROOT,text=True,encoding='utf-8')
    a=text.index('p.far = far;');b=text.index('if (c.mode != was)',a)
    out={}
    for name in ['TacPlanner','TacMemory','TacPicture','TacCommand','TacMode','TacV']:
        key=P+'ai/tac/'+name+'.java';out[key]=(ROOT/'src/main/java'/key).read_text(encoding='utf-8')
    key=P+'compat/taov/TaovFlightEnvelope.java';out[key]=(ROOT/'src/main/java'/key).read_text(encoding='utf-8')
    out[P+'ai/tac/PilotGateProbe.java']='''package com.yourname.radaraddon.ai.tac;
import net.minecraft.server.level.ServerLevel;import net.minecraft.world.phys.Vec3;
public class PilotGateProbe { public static boolean fire(ServerLevel l){long shipId=8,targetId=7;int far=0,close=4;
var memory=new TacMemory();var p=new TacPicture();p.pos=new TacV(0,100,0);p.tpos=new TacV(0,100,300);p.hasTarget=true;p.targetAir=true;p.t=100;p.vel=new TacV(0,0,60);
'''+text[a:b]+'''return c.fireClose && p.close==4;}}'''
    return out

PLANNER_HARNESS='''import com.yourname.radaraddon.guidance.ir.*;import com.yourname.radaraddon.vs2.*;
import net.minecraft.server.level.ServerLevel;import net.minecraft.world.phys.Vec3;
public class CaptureChecks {public static void main(String[]args){var l=new ServerLevel();
IrSceneShips.snap.ships=new VsShipCache.CachedShip[]{new VsShipCache.CachedShip(7,new Vec3(0,100,300),Vec3.ZERO,5,5)};
if(!com.yourname.radaraddon.ai.tac.PilotGateProbe.fire(l))throw new AssertionError("actual pilot suppressed valid shot because optional capture was absent");
System.out.println("PASS actual TacPilot planner entry preserves uncaptured firing opportunity");}}
'''

if __name__=='__main__':
    body=method('ai/tac/TacWeapons.java','public static boolean missile(')
    print(run(extra=sources(body),harness=HARNESS),flush=True)
    print(run(extra=planner_sources(),harness=PLANNER_HARNESS),flush=True)
    try:run(extra=planner_sources('c473821f720b'),harness=PLANNER_HARNESS)
    except AssertionError as e:
        assert 'actual pilot suppressed valid shot' in str(e),e
        print('PASS deployed TacPilot gate compiles and reproduces no-launch regression')
    else:raise AssertionError('deployed gate unexpectedly fires')
    for revision,expected in [('c473821f720b','virtual AI must still launch'),('647e346c9ed4','IR cue must precede spawn'),('08b16f981','explicit simplified-AI target stamp')]:
        old=subprocess.check_output(['git','show',revision+':src/main/java/com/yourname/radaraddon/ai/tac/TacWeapons.java'],cwd=ROOT,text=True,encoding='utf-8')
        a=old.index('public static boolean missile(');b=old.index('\n\t/** One gun tick',a)
        try:run(extra=sources(old[a:b]),harness=HARNESS)
        except AssertionError as e:
            assert expected in str(e),e
            print('PASS compiled old-code counterexample:',revision)
        else:raise AssertionError('old code unexpectedly passes '+revision)
