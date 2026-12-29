"""Production fleet guidance/terrain adapter with fake world and recording flight output; not a game test."""
import shutil, subprocess, tempfile
from pathlib import Path
from test_fleet_flight import SRC, STUBS
FILES=dict(STUBS)
FILES.update({
 'net/minecraft/nbt/CompoundTag.java':'''package net.minecraft.nbt; import java.util.*; public class CompoundTag {
 Map<String,Object> m=new HashMap<>(); public boolean contains(String k){return m.containsKey(k);}
 public long getLong(String k){return ((Number)m.getOrDefault(k,0L)).longValue();} public void putLong(String k,long v){m.put(k,v);}
 public double getDouble(String k){return ((Number)m.getOrDefault(k,0d)).doubleValue();} public void putDouble(String k,double v){m.put(k,v);}
 public boolean getBoolean(String k){return (boolean)m.getOrDefault(k,false);} public void putBoolean(String k,boolean v){m.put(k,v);}
 }''',
 'net/minecraft/world/level/Level.java':'package net.minecraft.world.level; public class Level {public long time;public long getGameTime(){return time;}}',
 'net/minecraft/world/level/levelgen/Heightmap.java':'package net.minecraft.world.level.levelgen;public class Heightmap{public enum Types{MOTION_BLOCKING}}',
 'net/minecraft/server/level/ServerLevel.java':'''package net.minecraft.server.level; public class ServerLevel extends net.minecraft.world.level.Level {
 public boolean live=true,unknown;public int queries,height=64;public ServerLevel getChunkSource(){return this;}
 public ServerLevel getChunkNow(int x,int z){queries++;return unknown?null:this;}
 public int getHeight(net.minecraft.world.level.levelgen.Heightmap.Types t,int x,int z){return height;}}
 ''',
 'net/minecraft/world/entity/Entity.java':'''package net.minecraft.world.entity; import net.minecraft.world.phys.Vec3; public class Entity {
 public java.util.UUID getUUID(){return new java.util.UUID(0,1);} public int tickCount; public net.minecraft.server.level.ServerLevel world=new net.minecraft.server.level.ServerLevel();
 public Vec3 pos=new Vec3(0,82,0),vel=new Vec3(0,0,2);public net.minecraft.nbt.CompoundTag n=new net.minecraft.nbt.CompoundTag();
 public net.minecraft.nbt.CompoundTag getPersistentData(){return n;}public net.minecraft.world.level.Level level(){return world;}
 public double getY(){return pos.y;}}
 ''',
 'com/yourname/radaraddon/fleet/FleetCruisemissileEntity.java':'package com.yourname.radaraddon.fleet;public class FleetCruisemissileEntity extends net.minecraft.world.entity.Entity{public int flightAge(){return tickCount;}public FleetRound kind=FleetRound.HARPOON;public FleetRound round(){return kind;}}',
 'com/yourname/radaraddon/bread/entity/Lmur305TvguidedtansheEntity.java':'package com.yourname.radaraddon.bread.entity; public class Lmur305TvguidedtansheEntity extends net.minecraft.world.entity.Entity {}',
 'com/yourname/radaraddon/MissileFlightProfiles.java':'package com.yourname.radaraddon;public class MissileFlightProfiles {public static final MissileFlightProfile LMUR_305=new MissileFlightProfile(11,.085,2.8,1.05,80,false,false,45,360,2.2,.9992,.9945,.014,220,300,.50,.01,.0032);}',
 'com/yourname/radaraddon/guidance/aam/AamKind.java':'package com.yourname.radaraddon.guidance.aam;public class AamKind{public static AamKind fromEntity(Object e){return new AamKind();}public boolean isAam(){return false;}}',
 'com/yourname/radaraddon/AntiRadiationHelper.java':'package com.yourname.radaraddon;public class AntiRadiationHelper{public static boolean isArm(Object e){return false;}}',
 'com/yourname/radaraddon/guidance/ArmLoft.java':'package com.yourname.radaraddon.guidance;import net.minecraft.world.phys.Vec3;public class ArmLoft{public static Vec3 aim(Object e,Vec3 p,Vec3 a,Vec3 t,double v){return a;}}',
 'com/yourname/radaraddon/flight/MissileTuning.java':'package com.yourname.radaraddon.flight;public class MissileTuning{public static double irGScale(Object e){return 1;}}',
 'com/yourname/radaraddon/fleet/SpikeTvguidedEntity.java':'package com.yourname.radaraddon.fleet;public class SpikeTvguidedEntity extends net.minecraft.world.entity.Entity{public int flightAge(){return tickCount;}}',
 'com/yourname/radaraddon/vs2/VS2ReflectionHelper.java':'package com.yourname.radaraddon.vs2;public class VS2ReflectionHelper{public static boolean isLiveMinecraftLevel(net.minecraft.server.level.ServerLevel l){return l.live;}}',
 'com/yourname/radaraddon/flight/MunitionKinematics.java':'package com.yourname.radaraddon.flight;import net.minecraft.world.entity.Entity;import net.minecraft.world.phys.Vec3;public class MunitionKinematics{public static Vec3 worldPos(Entity e){return e.pos;}public static Vec3 worldDelta(Entity e){return e.vel;}}',
 'com/yourname/radaraddon/flight/FlightPublisher.java':'''package com.yourname.radaraddon.flight;import net.minecraft.world.entity.Entity;import net.minecraft.world.phys.Vec3;import com.yourname.radaraddon.MissileFlightProfile;public class FlightPublisher{
 public static int held,steered;public static Vec3 last;public static void hold(Entity e){held++;}
 public static void steer(Entity e,Vec3 d,MissileFlightProfile p,boolean t,double distance){last=d;steered++;}}
 ''',
 'com/yourname/radaraddon/guidance/SeekerGLimit.java':'''package com.yourname.radaraddon.guidance;import net.minecraft.world.entity.Entity;public class SeekerGLimit{public static final double AI_G_MUL=.92;
 public static boolean overshot(Entity e){return e.n.getBoolean("overshot");}public static boolean isAi(Entity e){return false;}
 public static void markOvershoot(Entity e){e.n.putBoolean("overshot",true);}}
 ''',
 'com/yourname/radaraddon/guidance/SurfacePassGate.java':'package com.yourname.radaraddon.guidance;import net.minecraft.world.entity.Entity;public class SurfacePassGate{public static boolean missed(Entity e){return e.n.getBoolean("missed");}}',
 'net/minecraft/util/Mth.java':'package net.minecraft.util; public class Mth{public static double clamp(double x,double l,double h){return Math.max(l,Math.min(x,h));}}',
 'com/yourname/radaraddon/munition/MissileBurnout.java':'package com.yourname.radaraddon.munition;public class MissileBurnout{}',
})
mgs=(SRC/'MissileGuidanceSystem.java').read_text(encoding='utf-8');start=mgs.index('    public static Vec3 computeInterceptPoint(');end=mgs.index('    private static boolean isBreadModMissile',start)
FILES['com/yourname/radaraddon/MissileGuidanceSystem.java']='package com.yourname.radaraddon;import net.minecraft.world.phys.Vec3;public class MissileGuidanceSystem{private static final double LEAD_MAX_SECONDS=8;'+mgs[start:end]+'}'
dynamics=(SRC/'MissileDynamics.java').read_text(encoding='utf-8');FILES['com/yourname/radaraddon/MissileDynamics.java']=dynamics[:dynamics.index('    public static double turnDegCap')]+"}"
HARNESS='''package com.yourname.radaraddon.fleet;
import net.minecraft.world.phys.Vec3;import com.yourname.radaraddon.flight.FlightPublisher;
public class GuidanceProbe {
 static int checks;static void check(boolean b,String s){checks++;if(!b)throw new AssertionError(s);}
 public static void main(String[] args){
  var kh=new FleetCruisemissileEntity();kh.kind=FleetRound.KH38MT;
  check(FleetRadarGuidance.direction(kh,new Vec3(0,57,600),Vec3.ZERO).y<0,"existing EO flight path unchanged");
  for (var missile : new net.minecraft.world.entity.Entity[]{new SpikeTvguidedEntity(),new com.yourname.radaraddon.bread.entity.Lmur305TvguidedtansheEntity()}) {
   for (int d : new int[]{600,280,150,80}) {
    var aim=FleetRadarGuidance.direction(missile,new Vec3(0,57,d),Vec3.ZERO);
    check(aim!=null && aim.z>0 && (d>=280 ? aim.y>0 : aim.y<0),"pitch transition "+d);
    System.out.printf(java.util.Locale.ROOT,"%s %d pitch %.2f%n",missile.getClass().getSimpleName(),d,Math.toDegrees(Math.atan2(aim.y,aim.z)));
   }
  }
  for(var kind:new FleetRound[]{FleetRound.ESSM,FleetRound.SM6,FleetRound.AIM54,FleetRound.AIM260,FleetRound.R37M}){
   var aa=new FleetCruisemissileEntity();aa.kind=kind;aa.world.height=1000;
   var up=FleetRadarGuidance.direction(aa,new Vec3(100,500,0),Vec3.ZERO);
   check(up.y>0&&up.x>0,"air defense climbs toward elevated target");
   var level=FleetRadarGuidance.direction(aa,new Vec3(100,82,0),Vec3.ZERO);
   check(Math.abs(level.y)<.2,"air defense does not use surface terrain cruise path");
  }
  var e=new FleetCruisemissileEntity();e.n.putLong("target_ship",3411);
  check(FleetRadarGuidance.acquiring(e),"initial acquisition");
  FleetRadarGuidance.steer(e,new Vec3(8,90,180),Vec3.ZERO);
  check(FlightPublisher.last.y>0,"command lift toward higher target");check(!FleetRadarGuidance.acquiring(e),"course acquired");
  Vec3 command=FlightPublisher.last;
  for(int t=1;t<=4;t++){e.world.time=t;int before=FlightPublisher.steered;FleetRadarGuidance.continueCommand(e);check(FlightPublisher.steered==before+1&&command.distanceTo(FlightPublisher.last)<1e-10,"retain control between observations");}
  e.world.time=5;int holds=FlightPublisher.held;FleetRadarGuidance.continueCommand(e);check(FlightPublisher.held==holds+1,"expired command");
  e.world.time=1;e.n.putLong("target_ship",22);holds=FlightPublisher.held;FleetRadarGuidance.continueCommand(e);check(FlightPublisher.held==holds+1,"wrong target command");e.n.putLong("target_ship",3411);
  e.world.time=-1;holds=FlightPublisher.held;FleetRadarGuidance.continueCommand(e);check(FlightPublisher.held==holds+1,"clock rollback");
  e.world.time=1;
  for(String flag:new String[]{"missed","overshot"}){e.n.putBoolean(flag,true);holds=FlightPublisher.held;FleetRadarGuidance.continueCommand(e);check(FlightPublisher.held==holds+1,"cannot replay "+flag);e.n.putBoolean(flag,false);}
  var v=new FleetCruisemissileEntity();v.vel=new Vec3(0,2,0);v.tickCount=140;FleetRadarGuidance.steer(v,new Vec3(43,80,200),Vec3.ZERO);check(v.n.getBoolean("overshot"),"acquisition deadline");
  var terrain=new FleetCruisemissileEntity();terrain.world.height=110;
  Vec3 c=FleetTerrainAvoidance.course(terrain,terrain.pos,new Vec3(0,82,500),new Vec3(0,82,500),5);
  check(c.y>0,"loaded hill climbs");check(terrain.world.queries<=147,"bounded loaded query count");int queries=terrain.world.queries;
  terrain.world.time=1;FleetTerrainAvoidance.course(terrain,terrain.pos,new Vec3(0,82,500),new Vec3(0,82,500),5);check(queries==terrain.world.queries,"four tick cache");
  terrain.world.time=4;terrain.world.unknown=true;c=FleetTerrainAvoidance.course(terrain,terrain.pos,new Vec3(0,82,500),new Vec3(0,82,500),5);check(terrain.n.getBoolean("FleetTerrainUnknown")&&c.y>0,"unloaded terrain marked unknown");
  queries=terrain.world.queries;c=FleetTerrainAvoidance.course(terrain,terrain.pos,new Vec3(0,70,20),new Vec3(0,70,20),5);check(c.y==-12&&queries==terrain.world.queries,"terminal target remains reachable");
  terrain.world.live=false;terrain.world.time=8;FleetTerrainAvoidance.course(terrain,terrain.pos,new Vec3(0,82,500),new Vec3(0,82,500),5);check(queries==terrain.world.queries,"FakeLevel no query");
  System.out.println("PASS "+checks+" production guidance/terrain adapter checks (fake world)");
 }
}
'''
def main():
 names=['fleet/FleetRackKinds.java','fleet/S25OPhysics.java','MissileFlightProfile.java','flight/FlightAeroCoeff.java','fleet/FleetRound.java','fleet/FleetAimCommand.java','fleet/SpikeAttack.java','fleet/SpikeAttackPath.java','fleet/FleetRadarGuidance.java','fleet/FleetTerrainAvoidance.java','fleet/FleetTerrainCourse.java','fleet/FleetTerrainResult.java','fleet/FleetTerrainSampler.java']
 with tempfile.TemporaryDirectory(prefix='fleet-guidance-') as tmp:
  files=[SRC/n for n in names];dest=Path(tmp)
  for name,text in FILES.items():
   f=dest/name;f.parent.mkdir(parents=True,exist_ok=True);f.write_text(text,encoding='utf-8');files.append(f)
  f=dest/'GuidanceProbe.java';f.write_text(HARNESS,encoding='utf-8');files.append(f)
  subprocess.run([shutil.which('javac'),'-encoding','UTF-8','-d',tmp,*map(str,files)],check=True)
  subprocess.run([shutil.which('java'),'-cp',tmp,'com.yourname.radaraddon.fleet.GuidanceProbe'],check=True)
 # Guard integration order: contacts/pass checks precede fleet steering; cadence gaps replay command.
 guide=mgs[mgs.index('    private static String guideMissile'):mgs.index('    public static Vec3 computeInterceptPoint')]
 assert guide.index('SurfacePassGate.suppress')<guide.index('FleetRadarGuidance.steer')
 assert mgs.count('FleetRadarGuidance.continueCommand(missile)')==3
 print('PASS fleet dispatch after pass gate + three scheduler continuation paths')
if __name__=='__main__':main()
