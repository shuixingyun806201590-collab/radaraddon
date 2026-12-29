"""Execute real VS rider lookup, IR scene, seeker and virtual launch with deterministic world boundaries.
No proximity association: seats/deck -> SHIP; a nearby person remains LIVING. Not an in-game claim.
"""
from pathlib import Path
import subprocess, tempfile
from test_ir_seeker_r2 import STUBS as BASE
ROOT=Path(__file__).resolve().parents[2]
P='com/yourname/radaraddon/'
S=dict(BASE)
S.update({
'javax/annotation/Nullable.java':'package javax.annotation; public @interface Nullable {}',
'net/minecraft/core/BlockPos.java':'''package net.minecraft.core; public record BlockPos(int x,int y,int z){public static BlockPos containing(net.minecraft.world.phys.Vec3 p){return new BlockPos((int)p.x,(int)p.y,(int)p.z);}public int getX(){return x;}public int getZ(){return z;}}''',
'net/minecraft/world/phys/AABB.java':'''package net.minecraft.world.phys; public class AABB {public AABB(Vec3 a,Vec3 b){} public AABB inflate(double p){return this;}}''',
'net/minecraft/world/level/Level.java':'''package net.minecraft.world.level; public class Level {public boolean live=true;}''',
'net/minecraft/world/level/levelgen/Heightmap.java':'''package net.minecraft.world.level.levelgen; public class Heightmap {public enum Types {MOTION_BLOCKING_NO_LEAVES}}''',
'net/minecraft/server/level/ServerLevel.java':'''package net.minecraft.server.level; import java.util.*; import net.minecraft.world.entity.*;
public class ServerLevel extends net.minecraft.world.level.Level {public long time=100;public ServerLevel getChunkSource(){return this;}public ServerLevel getChunkNow(int x,int z){return this;}public List<LivingEntity> entities=new ArrayList<>();public long getGameTime(){return time;}public boolean hasChunkAt(net.minecraft.core.BlockPos p){return true;}public int getHeight(net.minecraft.world.level.levelgen.Heightmap.Types t,int x,int z){return 0;}public int getSeaLevel(){return 0;}public boolean isRaining(){return false;}
public <T extends LivingEntity> List<T> getEntitiesOfClass(Class<T> c,net.minecraft.world.phys.AABB box,java.util.function.Predicate<T> f){return entities.stream().filter(c::isInstance).map(c::cast).filter(f).toList();}}''',
'net/minecraft/world/entity/Drag.java':'''package net.minecraft.world.entity; public class Drag {public int age; public Long ship;public int getTicksSinceStoodOnShip(){return age;}public Long getLastShipStoodOn(){return ship;}}''',
'net/minecraft/world/entity/Entity.java':'''package net.minecraft.world.entity; import net.minecraft.world.phys.Vec3;import net.minecraft.server.level.ServerLevel;
public class Entity {public ServerLevel world;public Vec3 pos=new Vec3(0,100,50);public Entity vehicle;public Object mounted;public Drag drag=new Drag();public boolean ground;public int tickCount;public java.util.UUID id=java.util.UUID.randomUUID();public Entity(ServerLevel l){world=l;}public ServerLevel level(){return world;}public Entity getVehicle(){return vehicle;}public boolean onGround(){return ground;}public Drag getDraggingInformation(){return drag;}public net.minecraft.core.BlockPos blockPosition(){return net.minecraft.core.BlockPos.containing(pos);}public java.util.UUID getUUID(){return id;}public Vec3 position(){return pos;}public Vec3 getDeltaMovement(){return Vec3.ZERO;}}''',
'net/minecraft/world/entity/LivingEntity.java':'''package net.minecraft.world.entity;public class LivingEntity extends Entity {public LivingEntity(net.minecraft.server.level.ServerLevel l){super(l);}public boolean isAlive(){return true;}public boolean isSpectator(){return false;}public boolean isFallFlying(){return false;}public boolean isOnFire(){return false;}public double getBbHeight(){return 1.8;}public double getBbWidth(){return .6;}}''',
'net/minecraft/world/entity/player/Player.java':'''package net.minecraft.world.entity.player;public class Player extends net.minecraft.world.entity.LivingEntity {public Player(net.minecraft.server.level.ServerLevel l){super(l);}public Abilities getAbilities(){return new Abilities();}public static class Abilities{public boolean flying;}}''',
'org/valkyrienskies/mod/common/VSGameUtilsKt.java':'''package org.valkyrienskies.mod.common;public class VSGameUtilsKt {public static Object getShipMountedTo(net.minecraft.world.entity.Entity e){return e.mounted;}}''',
P+'vs2/VsPhysics.java':'''package com.yourname.radaraddon.vs2;import net.minecraft.world.entity.Entity;import net.minecraft.world.level.Level;import net.minecraft.core.BlockPos;import java.util.*;
public class VsPhysics {public static Map<Long,Object> ships=new HashMap<>();public static Map<BlockPos,Object> at=new HashMap<>();public static Object foreign;public static boolean isLiveLevel(Level l){return l!=null&&l.live;}public static Object shipAt(Level l,BlockPos p){if(!l.live)throw new AssertionError("preview read");return at.get(p);}public static Object entityShip(Entity e){return VsEntityShip.of(e);}public static long shipId(Object s){return s instanceof Long n?n:0;}public static Object loadedShipById(Level l,long id){return ships.get(id);}public static boolean knownElsewhere(Level l,Object s){return s==foreign;}}''',
P+'vs2/VsShipCache.java':'''package com.yourname.radaraddon.vs2;import net.minecraft.world.phys.Vec3;public class VsShipCache {public record CachedShip(long id,Vec3 pos,Vec3 vel,double dx,double dz){}public static java.util.Optional<CachedShip> get(net.minecraft.server.level.ServerLevel l,long id){return java.util.Arrays.stream(com.yourname.radaraddon.guidance.ir.IrSceneShips.snap.ships).filter(s->s.id()==id).findFirst();}}''',
P+'radar/OwnAirframe.java':'''package com.yourname.radaraddon.radar; public class OwnAirframe {public static long[] members(Object l,long id){return new long[]{id};}}''',
P+'sensor/AirframeGraph.java':'''package com.yourname.radaraddon.sensor; public class AirframeGraph {public static final long[] NONE={};public static boolean contains(long[] ids,long id){for(long i:ids)if(i==id)return true;return false;}}''',
P+'guidance/ir/IrSceneShipsSnap.java':'''package com.yourname.radaraddon.guidance.ir; public class IrSceneShipsSnap {public com.yourname.radaraddon.vs2.VsShipCache.CachedShip[] ships;
 public int size(){return ships.length;} public long id(int i){return ships[i].id();}
 public net.minecraft.world.phys.Vec3 position(int i){return ships[i].pos();}
 public net.minecraft.world.phys.Vec3 velocity(Object l,int i){return ships[i].vel();}
 public double halfWidth(Object l,int i){return ships[i].dx()/2;}}''',
P+'guidance/ir/IrSceneShips.java':'''package com.yourname.radaraddon.guidance.ir;public class IrSceneShips {public static IrSceneShipsSnap snap=new IrSceneShipsSnap();public static double engine;public static IrSceneShipsSnap get(net.minecraft.server.level.ServerLevel l){return snap;}public static double heat(net.minecraft.server.level.ServerLevel l,IrSceneShipsSnap s,int i){return engine;}}''',
P+'guidance/aam/IrHeatIndex.java':'package com.yourname.radaraddon.guidance.aam;public class IrHeatIndex {}',
P+'guidance/aam/AamSeekerLogic.java':'''package com.yourname.radaraddon.guidance.aam;public class AamSeekerLogic {public static net.minecraft.world.phys.Vec3 sunDirection(net.minecraft.server.level.ServerLevel l){return sun; }public static net.minecraft.world.phys.Vec3 sun; }''',
P+'guidance/aam/CountermeasureCloud.java':'package com.yourname.radaraddon.guidance.aam;public class CountermeasureCloud {public static int TYPE_FLARE=1;}',
P+'guidance/aam/DecoySim.java':'''package com.yourname.radaraddon.guidance.aam;import net.minecraft.world.phys.Vec3;public class DecoySim {public int age;public long launchShip;public Vec3 pos(){return Vec3.ZERO;}public Vec3 vel(){return Vec3.ZERO;}public int id(){return 1;}}''',
P+'guidance/aam/DecoyCloudIndex.java':'''package com.yourname.radaraddon.guidance.aam;public class DecoyCloudIndex {public static java.util.List<DecoySim> query(net.minecraft.server.level.ServerLevel l,net.minecraft.world.phys.Vec3 p,double r,int t){return java.util.List.of();}}''',
P+'BreadMissileVsSafety.java':'''package com.yourname.radaraddon;public class BreadMissileVsSafety {public static long launchShipId(net.minecraft.world.entity.Entity e){return 0;}}''',
P+'campaign/CampaignCombat.java':'''package com.yourname.radaraddon.campaign;public class CampaignCombat {public static java.util.UUID owner(net.minecraft.world.entity.Entity e){return null;}}''',
P+'campaign/CampaignRuntime.java':'''package com.yourname.radaraddon.campaign;public class CampaignRuntime {public static boolean enabled(net.minecraft.server.level.ServerLevel l){return false;}}''',
P+'campaign/CampaignSavedData.java':'''package com.yourname.radaraddon.campaign;public class CampaignSavedData {public java.util.Map<Long,Unit> units=new java.util.HashMap<>();public static CampaignSavedData get(net.minecraft.server.level.ServerLevel l){return new CampaignSavedData();}public static class Unit {public boolean alive(){return true;}public boolean live(){return false;}public long contact;public Kind kind=new Kind();public net.minecraft.world.phys.Vec3 pos,vel;}public static class Kind {public boolean mobile(){return true;}public String name(){return "FIGHTER";}}}''',
P+'campaign/PlayerAirFeel.java':'''package com.yourname.radaraddon.campaign;public class PlayerAirFeel {public static boolean aircraft(Object kind){return true;}}''',
P+'radar/AirTargetCheck.java':'''package com.yourname.radaraddon.radar;public class AirTargetCheck {public static boolean airOnly(net.minecraft.world.entity.Entity e){return true;}public static boolean isAir(net.minecraft.server.level.ServerLevel l,long id){return true;}public static boolean isAirLiving(net.minecraft.server.level.ServerLevel l,net.minecraft.world.entity.LivingEntity e){return !e.onGround();}}''',
P+'radar/SensorScanOps.java':'''package com.yourname.radaraddon.radar;public class SensorScanOps {public static boolean clear=true;public static boolean irClear(net.minecraft.server.level.ServerLevel l,net.minecraft.world.phys.Vec3 a,net.minecraft.world.phys.Vec3 b){return clear;}}''',
P+'RadarAddonMod.java':'''package com.yourname.radaraddon;public class RadarAddonMod {public static Log LOGGER=new Log();public static class Log {public void debug(String s,Object... a){}public void warn(String s,Object... a){}}}''',
P+'IffRegistry.java':'''package com.yourname.radaraddon;public class IffRegistry {public static boolean friend;public static boolean isFriend(net.minecraft.server.level.ServerLevel l,long a,long b){return friend;}}''',
P+'guidance/ir/IrScanBudget.java':'''package com.yourname.radaraddon.guidance.ir;public class IrScanBudget {public static boolean allowed=true;public static boolean tryAcquire(net.minecraft.server.level.ServerLevel l){return allowed;}}''',
})
HARNESS='''import com.yourname.radaraddon.guidance.ir.*;import com.yourname.radaraddon.vs2.*;import net.minecraft.server.level.ServerLevel;import net.minecraft.world.entity.*;import net.minecraft.world.entity.player.Player;import net.minecraft.world.phys.Vec3;import java.util.*;
public class CaptureChecks {
 static int n;static void ok(boolean b,String s){n++;if(!b)throw new AssertionError(s);}
 static Vec3 origin=new Vec3(0,100,0),nose=new Vec3(0,0,1);
 static List<IrHeatSource> scan(ServerLevel l,long own){return IrSceneScan.scan(l,origin,nose,12,IrSeekerSpec.MANPADS,own,null);}
 public static void main(String[] args){ServerLevel l=new ServerLevel();Long ship=7L;VsPhysics.ships.put(7L,ship);Player p=new Player(l);l.entities.add(p);
 IrSceneShips.snap.ships=new VsShipCache.CachedShip[]{new VsShipCache.CachedShip(7,new Vec3(0,100,50),Vec3.ZERO,5,5)};
 ok(VsPhysics.entityShip(p)==null,"nearby ground player is not aboard");ok(scan(l,0).stream().anyMatch(h->h.kind==IrHeatSource.LIVING),"unmounted living heat retained");
 p.mounted=ship;ok(VsPhysics.entityShip(p)==ship,"VS-mounted player in world coordinates");var seen=scan(l,0);
 ok(seen.size()==1&&seen.get(0).kind==IrHeatSource.SHIP&&seen.get(0).shipId==7,"rider heat belongs to exact hull, not ent lock");
 ok(Math.abs(seen.get(0).apparent-1.2)<1e-9,"body heat preserved, not a full engine");
 var seeker=new IrSeekerState();ok(IrSeekerLogic.step(seeker,IrSeekerSpec.MANPADS,origin,nose,seen,2).outcome==IrSeekerStep.TRACK&&seeker.key.equals("ship:7"),"MANPADS captures occupied cold hull at close range for IRCM eligibility");
 p.ground=true;ok(IrSceneScan.scan(l,origin,nose,12,IrSeekerSpec.AAM,8,null,true).get(0).apparent>1,"airborne hull retains grounded seated rider heat");p.ground=false;
 ok(scan(l,7).isEmpty(),"own ship and own occupants excluded");
 p.mounted=null;p.vehicle=new Entity(l);p.vehicle.pos=new Vec3(1000000,100,0);VsPhysics.at.put(p.vehicle.blockPosition(),ship);
 ok(VsPhysics.entityShip(p)==ship,"shipyard seat chain");p.vehicle=null;
 p.ground=true;p.drag.ship=7L;ok(VsPhysics.entityShip(p)==ship,"current deck contact");p.drag.age=1;ok(VsPhysics.entityShip(p)==null,"stale deck memory cannot shield a departed person");p.drag.age=0;p.ground=false;ok(VsPhysics.entityShip(p)==null,"airborne former rider excluded");
 p.mounted=ship;VsPhysics.foreign=ship;ok(VsPhysics.entityShip(p)==null,"foreign dimension association rejected");VsPhysics.foreign=null;l.live=false;ok(VsPhysics.entityShip(p)==null,"FakeLevel rejected before lookup");l.live=true;p.mounted=null;l.entities.clear();
 IrRackSeeker.clear();IrSceneShips.engine=0;ok(IrVirtualLaunch.capture(l,8,7,origin,nose)==null,"cold airplane designation cannot grant virtual launch");
 IrSceneShips.engine=IrSignature.JET;l.time+=2;ok(IrVirtualLaunch.capture(l,8,7,origin,nose)==null,"first observation only warms");l.time+=2;ok(IrVirtualLaunch.capture(l,8,7,origin,nose)!=null,"second hot observation permits launch");
 IrScanBudget.allowed=false;l.time+=5;ok(IrVirtualLaunch.capture(l,8,7,origin,nose)==null,"expired capture cannot fire when scan budget exhausted");IrScanBudget.allowed=true;
 ok(IrVirtualLaunch.capture(l,7,7,origin,nose)==null,"never own ship");
 com.yourname.radaraddon.IffRegistry.friend=true;l.time+=2;ok(IrVirtualLaunch.capture(l,8,7,origin,nose)==null,"friend rejected");com.yourname.radaraddon.IffRegistry.friend=false;
 IrRackSeeker.clear();com.yourname.radaraddon.radar.SensorScanOps.clear=false;l.time+=2;ok(IrVirtualLaunch.capture(l,8,7,origin,nose)==null,"occluded source rejected");
 com.yourname.radaraddon.radar.SensorScanOps.clear=true;IrRackSeeker.clear();IrSceneShips.engine=3000;com.yourname.radaraddon.guidance.aam.AamSeekerLogic.sun=nose;
 l.time+=2;IrVirtualLaunch.capture(l,8,7,origin,nose);l.time+=2;ok(IrVirtualLaunch.capture(l,8,7,origin,nose)!=null,"pre-launch sun is ignored and cannot replace the requested aircraft");
 System.out.println("PASS "+n+" real scene/lookup/virtual-capture cases");}}
'''

def run(mutation=None, extra=None, harness=None):
    files=['vs2/VsEntityShip.java','vs2/ReflectCache.java','vs2/VsMountedShip.java']
    files += ['guidance/ir/'+x+'.java' for x in ('IrSceneScan','IrHeatSource','IrSignature','IrSeekerSpec','IrSeekerLogic','IrSeekerState','IrSeekerStep','IrRackJudge','IrRackSeekerState','IrRackView','IrCue','IrRackSeeker','IrVirtualLaunch')]
    files += ['guidance/aam/'+x+'.java' for x in ('IrCaptureKey','IrCaptureRules','IrCaptureDetail')]
    with tempfile.TemporaryDirectory(prefix='ir-vehicle-') as td:
        t=Path(td);sources=[]
        for name,body in (S | (extra or {})).items():
            p=t/name;p.parent.mkdir(parents=True,exist_ok=True);p.write_text(body,encoding='utf-8');sources.append(str(p))
        h=t/'CaptureChecks.java';h.write_text(harness or HARNESS,encoding='utf-8');sources.append(str(h))
        for f in files:
            body=(ROOT/'src/main/java'/P/f).read_text(encoding='utf-8')
            if mutation and f==mutation[0]:
                assert body.count(mutation[1])==1, mutation[0]
                body=body.replace(mutation[1],mutation[2])
            p=t/P/f;p.parent.mkdir(parents=True,exist_ok=True);p.write_text(body,encoding='utf-8');sources.append(str(p))
        subprocess.run(['javac','-encoding','UTF-8','-d',str(t/'out')]+sources,check=True)
        result=subprocess.run(['java','-cp',str(t/'out'),'CaptureChecks'],capture_output=True,text=True)
        if result.returncode: raise AssertionError(result.stderr)
        return result.stdout.strip()

def main():
    print(run(),flush=True)
    cases=[
      ('guidance/ir/IrSceneScan.java','long aboard=com.yourname.radaraddon.vs2.VsPhysics.shipId(com.yourname.radaraddon.vs2.VsPhysics.entityShip(e));','long aboard=0;'),
      ('vs2/VsEntityShip.java','n.intValue() != 0','n.intValue() > 20'),
      ('guidance/ir/IrVirtualLaunch.java','age >= 0 && age <= IrRackSeeker.FRESH_TICKS && matches(view, targetShip)','matches(view, targetShip)'),
    ]
    for case in cases:
        try:run(case)
        except AssertionError as e:
            assert 'java.lang.AssertionError' in str(e),e
            print('CAUGHT compiled behavior mutant:',case[0],flush=True)
        else:raise AssertionError('survived '+case[0])
if __name__=='__main__':main()
