#!/usr/bin/env python3
"""Execute production MGS fuze block and actual contact methods at MC/VS boundaries.

The MGS contact/near-fuze block is extracted verbatim, not rewritten by the fixture.
World/campaign registration and the actual voxel ray service are boundaries. A union
of solid boxes supplies their geometric answers. This is not a Forge runtime test.
The baseline has no RF hull fallback; candidate must repair the same near-pass case.
"""
from pathlib import Path
import argparse
import shutil
import subprocess
import tempfile

ROOT = Path(__file__).resolve().parents[2]
parser = argparse.ArgumentParser(description=__doc__)
parser.add_argument('--baseline', type=Path, help='optional pre-fix source checkout for the failing-case comparison')
args = parser.parse_args()
BASE = args.baseline.resolve() if args.baseline else ROOT
SRC = ROOT / 'src/main/java/com/yourname/radaraddon'
BASE_SRC = BASE / 'src/main/java/com/yourname/radaraddon'

# Reuse only the established MC vector/box boundary definitions, before any IR test runs.
fixture = ROOT / 'tools/ai/test_ir_static_vs_fuze.py'
if not fixture.is_file():
    fixture = BASE / 'tools/ai/test_ir_static_vs_fuze.py'
context = {'__file__': str(fixture)}
prefix = fixture.read_text().split('\nflight =', 1)[0]
exec(prefix, context)
STUBS = context['STUBS']
method = context['method']


def add(name, code):
    STUBS[name.replace('.', '/') + '.java'] = code


add('net.minecraft.world.level.Level', 'package net.minecraft.world.level; public class Level {}')
add('net.minecraft.server.level.ServerLevel', '''package net.minecraft.server.level;
public class ServerLevel extends net.minecraft.world.level.Level {
 public boolean live=true; public java.util.Random random=new java.util.Random(7); public long getGameTime(){return 100;}
}''')
add('net.minecraft.nbt.CompoundTag', '''package net.minecraft.nbt;
public class CompoundTag {
 public final java.util.Map<String,Object> values=new java.util.HashMap<>();
 public boolean contains(String k){return values.containsKey(k);} public void remove(String k){values.remove(k);}
 public void putLong(String k,long v){values.put(k,v);} public long getLong(String k){return ((Number)values.getOrDefault(k,0L)).longValue();}
 public void putDouble(String k,double v){values.put(k,v);} public double getDouble(String k){return ((Number)values.getOrDefault(k,0d)).doubleValue();}
 public void putInt(String k,int v){values.put(k,v);} public int getInt(String k){return ((Number)values.getOrDefault(k,0)).intValue();}
 public void putByte(String k,byte v){values.put(k,v);} public byte getByte(String k){return ((Number)values.getOrDefault(k,(byte)0)).byteValue();}
 public void putBoolean(String k,boolean v){values.put(k,v);} public boolean getBoolean(String k){return (Boolean)values.getOrDefault(k,false);}
 public void putString(String k,String v){values.put(k,v);} public String getString(String k){return (String)values.getOrDefault(k,"");}
}''')
add('net.minecraft.world.entity.Entity', '''package net.minecraft.world.entity;
import net.minecraft.world.phys.Vec3; import net.minecraft.world.level.Level; import net.minecraft.nbt.CompoundTag;
public class Entity {
 public double xo,yo,zo; public Vec3 pos,vel; public Level level;
 public boolean armed=true,ownBlast,managed=true,decoy,owner=true; public long launch=99,spawn=99; public long[] group={99};
 public CompoundTag nbt=new CompoundTag();
 public Entity(){this(new Vec3(0,0,0),new Vec3(0,0,0),new Vec3(0,0,0));}
 public Entity(Vec3 old,Vec3 now,Vec3 velocity){xo=old.x;yo=old.y;zo=old.z;pos=now;vel=velocity;}
 public Vec3 position(){return pos;} public Vec3 getDeltaMovement(){return vel;}
 public void setPos(double x,double y,double z){pos=new Vec3(x,y,z);}
 public Level level(){return level;} public CompoundTag getPersistentData(){return nbt;}
 public java.util.UUID getUUID(){return new java.util.UUID(1,2);}
}''')
add('net.minecraft.world.entity.projectile.AbstractArrow', '''package net.minecraft.world.entity.projectile;
public class AbstractArrow extends net.minecraft.world.entity.Entity {}''')
add('com.yourname.radaraddon.fleet.SpikeTvguidedEntity', '''package com.yourname.radaraddon.fleet;
public class SpikeTvguidedEntity extends net.minecraft.world.entity.Entity {}''')
add('com.yourname.radaraddon.ordnance.OrdinanceMissileEntity', '''package com.yourname.radaraddon.ordnance;
public class OrdinanceMissileEntity extends net.minecraft.world.entity.Entity {}''')
add('com.yourname.radaraddon.ordnance.OrdinanceKind', '''package com.yourname.radaraddon.ordnance;
public enum OrdinanceKind { NOSE_AP, NOSE_HE }''')
add('com.yourname.radaraddon.ordnance.OrdinanceWarhead', '''package com.yourname.radaraddon.ordnance;
public class OrdinanceWarhead { public static OrdinanceKind noseOf(OrdinanceMissileEntity e){return OrdinanceKind.NOSE_HE;} }''')
add('com.yourname.radaraddon.munitions.EarthPenetratorOps', '''package com.yourname.radaraddon.munitions;
public class EarthPenetratorOps {public static void arm(net.minecraft.world.entity.projectile.AbstractArrow a) {}}''')
STUBS.pop('com/yourname/radaraddon/guidance/aam/AamKind.java',None)
add('com.yourname.radaraddon.fleet.FleetRound', '''package com.yourname.radaraddon.fleet;
public class FleetRound {public boolean airToAir(){return false;} public boolean sam(){return false;}}''')
add('com.yourname.radaraddon.fleet.FleetCruisemissileEntity', '''package com.yourname.radaraddon.fleet;
public class FleetCruisemissileEntity extends net.minecraft.world.entity.Entity {public FleetRound round(){return new FleetRound();}}''')
add('com.yourname.radaraddon.guidance.aam.CountermeasureCloud', '''package com.yourname.radaraddon.guidance.aam;
public class CountermeasureCloud {public static boolean isCommitted(net.minecraft.world.entity.Entity e){return e.decoy;}}''')
add('com.yourname.radaraddon.guidance.RadarGuidanceLink', '''package com.yourname.radaraddon.guidance;
public class RadarGuidanceLink {public static boolean managed(net.minecraft.world.entity.Entity e){return e.managed;}}''')
add('com.yourname.radaraddon.guidance.SeekerGLimit', '''package com.yourname.radaraddon.guidance;
public class SeekerGLimit {public static boolean isAi(net.minecraft.world.entity.Entity e){return e.getPersistentData().getBoolean("ai_controlled");}}''')
add('com.yourname.radaraddon.vs2.VsPhysics', '''package com.yourname.radaraddon.vs2;
import net.minecraft.server.level.ServerLevel; import net.minecraft.world.phys.*;
public class VsPhysics {
 public static final class Hull {public boolean loaded=true,frozen=true,sameDimension=true; public Vec3 centre=new Vec3(0,400,0),velocity=Vec3.ZERO;
  public AABB[] solids={new AABB(-2,398,-2,2,402,2)};}
 public static Hull target=new Hull(); public static int reads;
 public static Object shipById(ServerLevel l,long id){reads++;if(!l.live)throw new AssertionError("FakeLevel read");return id==7?target:null;}
 public static Object loadedShipById(ServerLevel l,long id){Object s=VS2ReflectionHelper.getLoadedShipById(l,id);return s!=null&&((Hull)s).sameDimension?s:null;}
 public static Vec3 worldPos(Object s){return ((Hull)s).centre;}
 public static Vec3 pointVelocity(Object s,Vec3 p){return ((Hull)s).velocity;}
}''')
add('com.yourname.radaraddon.vs2.VS2ReflectionHelper', '''package com.yourname.radaraddon.vs2;
import net.minecraft.server.level.ServerLevel; import net.minecraft.world.phys.Vec3;
public class VS2ReflectionHelper {
 public static boolean isLiveMinecraftLevel(ServerLevel l){return l.live;}
 public static Object getLoadedShipById(ServerLevel l,long id){VsPhysics.reads++;if(!l.live)throw new AssertionError("FakeLevel read");return id==7&&VsPhysics.target.loaded?VsPhysics.target:null;}
 public static Vec3 worldPosToShipyard(Object s,double x,double y,double z){return new Vec3(x,y,z).subtract(VsPhysics.worldPos(s));}
 public static Vec3 shipyardPosToWorld(Object s,double x,double y,double z){return new Vec3(x,y,z).add(VsPhysics.worldPos(s));}
 public static Vec3 getPointWorldVelocity(Object s,Vec3 p){return VsPhysics.pointVelocity(s,p);}
}''')
add('com.yourname.radaraddon.vs2.WorldShipRayClip', '''package com.yourname.radaraddon.vs2;
import net.minecraft.server.level.ServerLevel; import net.minecraft.world.phys.*;
public class WorldShipRayClip {
 public static int queries,voxelQueries; public static double maxRay;
 public static void reset(){queries=voxelQueries=0;maxRay=0;VsPhysics.reads=0;}
 public static WorldShipRayHit clipShip(ServerLevel l,long id,Vec3 a,Vec3 b){
  queries++;maxRay=Math.max(maxRay,a.distanceTo(b));Object s=VS2ReflectionHelper.getLoadedShipById(l,id);if(s==null)return null;
  Vec3 nearest=null;double distance=Double.MAX_VALUE;
  for(AABB box:((VsPhysics.Hull)s).solids){Vec3 p=box.ray(a,b);if(p!=null&&a.distanceToSqr(p)<distance){nearest=p;distance=a.distanceToSqr(p);}}
  return nearest==null?null:new WorldShipRayHit(nearest,WorldShipRayKind.SHIP);
 }
 public static boolean hasCollisionVoxel(ServerLevel l,Vec3 p,long id){
  voxelQueries++;Object s=VS2ReflectionHelper.getLoadedShipById(l,id);if(s==null)s=VsPhysics.shipById(l,id);if(s==null)return false;
  for(AABB box:((VsPhysics.Hull)s).solids)if(p.x>=box.minX&&p.x<=box.maxX&&p.y>=box.minY&&p.y<=box.maxY&&p.z>=box.minZ&&p.z<=box.maxZ)return true;
  return false;
 }
}''')
add('com.yourname.radaraddon.vs2.ShipAimZone', '''package com.yourname.radaraddon.vs2;
public enum ShipAimZone {CENTER_MASS; public static ShipAimZone fromOrdinal(byte n){return CENTER_MASS;}}''')
add('com.yourname.radaraddon.campaign.CampaignKind', '''package com.yourname.radaraddon.campaign;
public enum CampaignKind {SHIP,FIGHTER,TANK; public boolean mobile(){return true;}}''')
add('com.yourname.radaraddon.campaign.CampaignUnit', '''package com.yourname.radaraddon.campaign;
public class CampaignUnit { public long shipId=7; public CampaignKind kind=CampaignKind.FIGHTER; public boolean alive(){return true;} public boolean live(){return true;} }''')
add('com.yourname.radaraddon.campaign.CampaignRuntime', '''package com.yourname.radaraddon.campaign;
public class CampaignRuntime {public static boolean campaign;public static boolean enabled(net.minecraft.server.level.ServerLevel l){return true;}
 public static CampaignUnit unit(net.minecraft.server.level.ServerLevel l,long id){return campaign&&id==7?new CampaignUnit():null;}}
''')
add('com.yourname.radaraddon.campaign.CampaignSavedData', '''package com.yourname.radaraddon.campaign;
public class CampaignSavedData {public Config config=new Config(); public static CampaignSavedData get(net.minecraft.server.level.ServerLevel l){return new CampaignSavedData();}
 public static class Config {public PlayerAirFeel playerAirFeel(){return PlayerAirFeel.DEFAULT;}}}
''')
add('com.yourname.radaraddon.campaign.CampaignCombat', '''package com.yourname.radaraddon.campaign;
public class CampaignCombat {public static Object owner(net.minecraft.world.entity.Entity e){return e.owner?e:null;}}
''')
add('com.yourname.radaraddon.campaign.CampaignAirFuze', '''package com.yourname.radaraddon.campaign;
import net.minecraft.world.phys.Vec3; public class CampaignAirFuze {
''' + method((SRC/'campaign/CampaignAirFuze.java').read_text(), 'public static double closestT(') + '\n}')
player = (SRC/'campaign/PlayerAirFuze.java').read_text()
add('com.yourname.radaraddon.campaign.PlayerAirFuze', '''package com.yourname.radaraddon.campaign;
import net.minecraft.server.level.ServerLevel;import net.minecraft.world.entity.Entity;import net.minecraft.world.phys.Vec3;
import com.yourname.radaraddon.vs2.*;public class PlayerAirFuze {
''' + '\n'.join(method(player, s) for s in ('public static PlayerAirFeel feel(', 'public static boolean playerRound(', 'public static boolean liveAircraft(', 'public static boolean hullPass(')) + '\n}')
safety = (SRC/'BreadMissileVsSafety.java').read_text()
add('com.yourname.radaraddon.BreadMissileVsSafety', '''package com.yourname.radaraddon;
import net.minecraft.world.entity.Entity;import net.minecraft.server.level.ServerLevel;
public class BreadMissileVsSafety {
 public static void rememberLaunchContext(Entity m){} public static long launchShipId(Entity m){return m.launch;}
 public static long spawnShipId(Entity m){return m.spawn;} public static long[] launchGroup(ServerLevel l,long id){return GROUP;}
 public static long[] GROUP={99}; public static void clearInGround(net.minecraft.world.entity.projectile.AbstractArrow m){}
''' + method(safety, 'public static boolean fuzeTargetOk(') + '\n}')
# Remove inherited IR-only placeholders: neither their result nor their callbacks is used here.
STUBS.pop('com/yourname/radaraddon/guidance/ir/IrFlightDiagnostics.java', None)
STUBS.pop('com/yourname/radaraddon/MissileGuidanceSystem.java', None)

checks = r'''import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.phys.*;import net.minecraft.world.entity.Entity;
import com.yourname.radaraddon.vs2.*;import com.yourname.radaraddon.*;import com.yourname.radaraddon.campaign.*;
public class RadarFuzeChecks {
 static final ServerLevel LEVEL=new ServerLevel();static int count,failures;static final boolean FIXED=__FIXED__;
 static Entity missile(double oldX,double x,double height,double speed){Entity m=new Entity(new Vec3(oldX,height,0),new Vec3(x,height,0),new Vec3(speed,0,0));m.level=LEVEL;m.nbt.putLong("target_ship",7);m.nbt.putDouble("target_x",123);com.yourname.radaraddon.guidance.aam.AamKind.ARH_FOX3_FAR.tag(m);return m;}
 static String fire(Entity m){return MgsFuzeBoundary.fire(m,VsPhysics.target.centre);}
 static void check(boolean result,String reason){if(!result){System.out.println("FAIL "+reason);failures++;}else{System.out.println("PASS "+reason);count++;}}
 static boolean near(double a,double b){return Math.abs(a-b)<1e-7;}
 static boolean reason(String actual,String expected){return java.util.Objects.equals(actual,expected);}
 public static void main(String[] args){
  Entity m=missile(-10,0,406,10);String why=fire(m);
  check(reason(why,"aam_radar_hull_proximity"),"real MGS branch must fuze frozen player VS 4 m near pass");
  check(!m.nbt.contains("radaraddon_anchor_ship")&&near(m.nbt.getDouble("target_x"),123),"fuze does not create anchor or overwrite observed aim");
  check(!PlayerAirFuze.hullPass(LEVEL,missile(-10,0,406,10),7),"BAL1 still excludes player target");
  CampaignRuntime.campaign=true;
  check(PlayerAirFuze.hullPass(LEVEL,missile(-10,0,406,10),7),"actual BAL1 branch still covers campaign aircraft");CampaignRuntime.campaign=false;
  m=missile(-15,15,400,30);check(reason(fire(m),"aam_voxel_contact")&&near(m.position().x,-2),"real direct sweep catches 30 m/tick crossing");
  m=missile(-10,0,407,10);check(reason(fire(m),"aam_radar_hull_proximity"),"exact existing 5 m surface boundary must fuze");
  m=missile(-10,0,407.01,10);check(fire(m)==null,"5.01 m from true surface never bursts");
  m=missile(-10,0,406,10);m.managed=false;check(fire(m)==null,"ordinary unanchored non-RF round unchanged");
  m=missile(-10,0,406,10);com.yourname.radaraddon.guidance.aam.AamKind.IR_FOX2.tag(m);check(fire(m)==null,"real AamKind excludes pure IR from new RF-only hull branch even if managed");
  m=missile(-10,0,406,10);new ShipAimAnchor(7,new Vec3(0,2,0),ShipAimZone.CENTER_MASS).save(m,0);
  check(reason(fire(m),"aam_anchor_proximity"),"existing valid-anchor path keeps priority");
  m=missile(-10,0,406,10);m.decoy=true;check(fire(m)==null,"decoy-committed round does not recover target fuze");
  m=missile(-10,0,406,10);m.armed=false;WorldShipRayClip.reset();check(fire(m)==null&&WorldShipRayClip.queries==0,"unarmed does not query contact");
  m=missile(-10,0,406,10);m.launch=7;WorldShipRayClip.reset();check(fire(m)==null&&WorldShipRayClip.queries==0,"real OwnShipGuard rejects launch hull before queries");
  m=missile(-10,0,406,10);m.spawn=7;WorldShipRayClip.reset();check(fire(m)==null&&WorldShipRayClip.queries==0,"real OwnShipGuard rejects spawn hull before queries");
  m=missile(-10,0,406,10);BreadMissileVsSafety.GROUP=new long[]{99,7};WorldShipRayClip.reset();
  check(fire(m)==null&&WorldShipRayClip.queries==0,"real OwnShipGuard rejects attached subship before queries");BreadMissileVsSafety.GROUP=new long[]{99};
  VsPhysics.target.solids=new AABB[0];m=missile(-10,0,400,10);check(fire(m)==null,"empty target AABB and exact centre are never a real voxel");
  VsPhysics.target.solids=new AABB[]{new AABB(-8,398,3,-2,402,5),new AABB(2,398,3,8,402,5)};
  m=missile(-10,0,400,10);check(fire(m)==null,"hollow irregular hull crossing its empty centre is not a false contact");
  m=missile(-15,15,400,30);m.pos=new Vec3(15,400,4);m.zo=4;
  check(reason(fire(m),"aam_voxel_contact")&&near(m.position().x,-8),"irregular disconnected hull direct sweep chooses first real block");
  VsPhysics.target=new VsPhysics.Hull();VsPhysics.target.frozen=false;VsPhysics.target.velocity=new Vec3(40,0,0);
  m=missile(-10,0,406,10);check(reason(fire(m),"aam_radar_hull_proximity"),"moving hull must fuze along the same target-relative segment");
  VsPhysics.target=new VsPhysics.Hull();
  if(FIXED){ __HELPER_CHECKS__ }
  System.out.println(count+" PASS, "+failures+" FAIL: "+(FIXED?"candidate":"baseline")+" real-code fuze checks; MC/VS boundaries substituted; no Forge/runtime claim");
  if(failures>0)throw new AssertionError(failures+" production-behavior requirements failed");
 }
}'''

helper_checks = r'''
  m=missile(-10,0,406,10);WorldShipRayClip.reset();
  check(ShipAimContact.hullProximityPoint(LEVEL,m,7,5)!=null&&WorldShipRayClip.queries<=3&&WorldShipRayClip.maxRay<=5.0000001,"new fuze uses at most three true rays of existing 5 m reach");
  m=missile(-10,0,406,10);m.launch=7;WorldShipRayClip.reset();
  check(ShipAimContact.hullProximityPoint(LEVEL,m,7,5)==null&&VsPhysics.reads==0,"standalone helper also rejects own hull before world read");
  m=missile(-10,0,406,10);LEVEL.live=false;WorldShipRayClip.reset();
  check(ShipAimContact.hullProximityPoint(LEVEL,m,7,5)==null&&VsPhysics.reads==0,"FakeLevel guard precedes every helper world access");LEVEL.live=true;
  VsPhysics.target.loaded=false;m=missile(0,0,400,0);WorldShipRayClip.reset();
  check(ShipAimContact.hullProximityPoint(LEVEL,m,7,5)==null&&WorldShipRayClip.queries==0&&WorldShipRayClip.voxelQueries==0,"unloaded target with stale ship data and solid yard centre cannot fuze");VsPhysics.target.loaded=true;
  VsPhysics.target.sameDimension=false;m=missile(0,0,400,0);WorldShipRayClip.reset();
  check(ShipAimContact.hullProximityPoint(LEVEL,m,7,5)==null&&WorldShipRayClip.queries==0&&WorldShipRayClip.voxelQueries==0,"loaded ship in a different dimension cannot reach any collision query");VsPhysics.target.sameDimension=true;
  m=missile(0,0,406,0);check(ShipAimContact.hullProximityPoint(LEVEL,m,7,5)!=null,"zero missile velocity has finite fuze geometry");
  m=missile(-10,0,406,10);WorldShipRayClip.reset();check(ShipAimContact.hullProximityPoint(LEVEL,m,7,Double.NaN)==null&&VsPhysics.reads==0,"nonfinite radius rejected before reads");
  m=missile(-10,0,406,10);m.vel=new Vec3(Double.NaN,0,0);WorldShipRayClip.reset();
  check(ShipAimContact.hullProximityPoint(LEVEL,m,7,5)==null&&WorldShipRayClip.queries==0,"nonfinite path never reaches collision service");
  m=missile(-10,0,406,10);WorldShipRayClip.reset();
  check(reason(MgsFuzeBoundary.fire(m,new Vec3(27,406,0)),"aam_radar_hull_proximity"),"existing observation-distance gate includes exact radius + 2v + 2 boundary");
  m=missile(-10,0,406,10);WorldShipRayClip.reset();
  check(MgsFuzeBoundary.fire(m,new Vec3(27.01,406,0))==null&&WorldShipRayClip.queries==1,"outside observation-distance gate does not issue hull proximity rays");
  VsPhysics.target.solids=new AABB[]{new AABB(-80,398,-2,80,402,2)};
  m=missile(65,75,406,10);check(fire(m)==null,"large hull surface outside current measured-centre gate stays gated");
  VsPhysics.target=new VsPhysics.Hull();
'''


def run(candidate):
    source_root = SRC if candidate else BASE_SRC
    contact = (source_root/'vs2/ShipAimContact.java').read_text()
    header = contact[contact.index('public final class ShipAimContact {'):contact.index('    @Nullable')]
    signatures = ['public static ShipAimContact raycast(', 'public static ShipAimContact sweep(',
                  'public static boolean placeAtDirectContact(', 'public static Vec3 proximityPoint(',
                  'public static boolean isArmorPiercing(', 'private static Vec3 closestOnSegment(']
    if candidate:
        signatures += ['public static Vec3 hullProximityPoint(', 'private static boolean finite(']
    add('com.yourname.radaraddon.vs2.ShipAimContact', '''package com.yourname.radaraddon.vs2;
import net.minecraft.server.level.ServerLevel;import net.minecraft.world.entity.Entity;import net.minecraft.world.phys.Vec3;
import net.minecraft.core.BlockPos;import com.yourname.radaraddon.ordnance.*;
''' + header + '\n'.join(method(contact,s) for s in signatures) + '\n}')
    mgs = (source_root/'MissileGuidanceSystem.java').read_text()
    start = mgs.index('    private static String guideMissile(')
    fuze_block = method(mgs[start:], 'if (canDetonate && missile.level() instanceof ServerLevel sl)')
    add('com.yourname.radaraddon.MgsFuzeBoundary', '''package com.yourname.radaraddon;
import net.minecraft.world.entity.Entity;import net.minecraft.server.level.ServerLevel;import net.minecraft.world.phys.Vec3;
import net.minecraft.world.entity.projectile.AbstractArrow;import com.yourname.radaraddon.vs2.*;
import com.yourname.radaraddon.guidance.RadarGuidanceLink;import com.yourname.radaraddon.guidance.aam.AamKind;
public class MgsFuzeBoundary {
''' + method(mgs, 'static boolean fuzeTargetsOk(') + '''
 public static String fire(Entity missile,Vec3 impactAim){
  Vec3 pos=missile.position(),vel=missile.getDeltaMovement();double distAim=pos.distanceTo(impactAim);
  boolean canDetonate=missile.armed&&!missile.ownBlast&&fuzeTargetsOk(missile),aam=true,agm1=false,agm2=false;
  String className="farmissile1tanshe";
''' + fuze_block + '\n return null;\n}\n}')
    add('RadarFuzeChecks', checks.replace('__FIXED__',str(candidate).lower()).replace('__HELPER_CHECKS__',helper_checks if candidate else ''))
    with tempfile.TemporaryDirectory(prefix='radar-player-vs-fuze-') as tmp:
        base=Path(tmp);sources=[]
        for rel,content in STUBS.items():
            p=base/rel;p.parent.mkdir(parents=True,exist_ok=True);p.write_text(content);sources.append(str(p))
        sources += [str(SRC/'vs2/ShipAimAnchor.java'),str(SRC/'OwnShipGuard.java')]
        for rel in ('vs2/ShipHullRange.java','campaign/PlayerAirFeel.java','guidance/aam/AamKind.java'):
            current=SRC/rel
            sources.append(str(current if current.is_file() else BASE_SRC/rel))
        compiler=['javac'] if shutil.which('javac') else ['java','-m','jdk.compiler/com.sun.tools.javac.Main']
        result=subprocess.run(compiler+['-encoding','UTF-8','-d',str(base/'out')]+sources,text=True,capture_output=True)
        if result.returncode: print(result.stdout+result.stderr);raise SystemExit(result.returncode)
        result=subprocess.run(['java','-cp',str(base/'out'),'RadarFuzeChecks'],text=True,capture_output=True)
        print(result.stdout,end='')
        if candidate:
            if result.returncode: print(result.stderr);raise SystemExit(result.returncode)
        elif result.returncode == 0:
            raise AssertionError('baseline unexpectedly satisfies the same near-fuze requirements; regression not reproduced')
        else:
            expected = {
                'FAIL real MGS branch must fuze frozen player VS 4 m near pass',
                'FAIL exact existing 5 m surface boundary must fuze',
                'FAIL moving hull must fuze along the same target-relative segment',
            }
            actual = {line for line in result.stdout.splitlines() if line.startswith('FAIL ')}
            if actual != expected or 'production-behavior requirements failed' not in result.stderr:
                print(result.stderr)
                raise AssertionError('baseline failed for an unexpected reason; before/after proof is invalid')
            print('Baseline exits nonzero on the same 4 m / 5 m / moving-hull requirements, as required for this before/after proof.')


if args.baseline:
    run(False)
run(True)
