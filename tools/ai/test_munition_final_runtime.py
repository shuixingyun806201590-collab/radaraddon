"""Real runtime + ignition + extracted production seeker refresh; world/target search are boundary doubles."""
import test_munition_farflight_runtime as base
from pathlib import Path
S=base.S
root=base.ROOT
source=(root/'MissileGuidanceSystem.java').read_text(encoding='utf-8')
a=source.index('    public static void refreshLogicalSeeker(');b=source.index('    /** 若尚未有合同',a)
method=source[a:b]
# The actual scheduled MGS loop must resolve the logical identity, not only world entities.
assert 'Entity missile = ActiveMissileIndex.resolve(level,uuid);' in source
S['com/yourname/radaraddon/MissileGuidanceSystem.java']='''package com.yourname.radaraddon;
import net.minecraft.server.level.ServerLevel;import net.minecraft.world.entity.Entity;
import com.yourname.radaraddon.guidance.aam.*;
public class MissileGuidanceSystem {
 public static final java.util.Map<java.util.UUID,Long> TRACK_DATA=new java.util.HashMap<>();
 public static int acquisitions,registrations;
 public static void register(Entity e,long target){registrations++;TRACK_DATA.put(e.getUUID(),target);}
 public static boolean tryAcquireNearestShip(Entity e,double range,double cone){acquisitions++;return false;}
'''+method+'}'
S['com/yourname/radaraddon/CombatRangeConfig.java']='package com.yourname.radaraddon; public class CombatRangeConfig {public static final double CLOSE_AAM_LOCK=1000;}'
S['com/yourname/radaraddon/guidance/aam/AamKind.java']='package com.yourname.radaraddon.guidance.aam; public class AamKind {public static AamKind fromEntity(net.minecraft.world.entity.Entity e){return new AamKind();}}'
S['com/yourname/radaraddon/guidance/aam/AamProfile.java']='package com.yourname.radaraddon.guidance.aam; public class AamProfile {public static AamProfile of(AamKind k){return new AamProfile();} public double seekerRange(){return 1000;}}'
S['com/yourname/radaraddon/guidance/aam/IrUncage.java']='package com.yourname.radaraddon.guidance.aam; public class IrUncage {public static double liveHalfCone(net.minecraft.world.entity.Entity e,AamProfile p){return 30;}}'
S.pop('com/yourname/radaraddon/ordnance/OrdinanceIgnition.java',None)
S['com/yourname/radaraddon/ordnance/OrdinanceBallisticFlight.java']='package com.yourname.radaraddon.ordnance; public class OrdinanceBallisticFlight {public static final int IGNITE_TICKS=16;public static final String NBT_ENG="ord_eng";}'
S['com/yourname/radaraddon/ordnance/OrdinanceAssembly.java']=S['com/yourname/radaraddon/ordnance/OrdinanceAssembly.java'].replace('return com.yourname.radaraddon.flight.MunitionProfile.prototypeOrdinance();','return com.yourname.radaraddon.flight.MunitionProfile.prototypeOrdinance().withAssembly(10,2,1,1,1,1,1,1,com.yourname.radaraddon.flight.FlightMassCenters.ORIGIN,new double[]{2,8},new double[]{10,10},new double[]{.25,.1875});')
EXTRA=r'''
  ServerLevel audit=new ServerLevel();MunitionRuntime.get(audit);for(int cx=-4;cx<=4;cx++)for(int cz=-4;cz<=4;cz++)load(audit,cx,cz);
  var seeker=new MunitionRecord(UUID.randomUUID(),3);seeker.state.elapsedSeconds=1;seeker.state.positionY=160;seeker.virtual=true;seeker.representation=RepresentationAdapter.prepare(audit,seeker);
  MunitionSavedData.get(audit).records.put(seeker.id,seeker);
  CloseMissileCommand.observe(audit,seeker.representation,seeker.state,seeker.command);
  check(com.yourname.radaraddon.MissileGuidanceSystem.acquisitions==1,"logical IR restores autonomous acquisition without trail tick");
  seeker.representation.getPersistentData().putLong("target_ship",42);
  var restored=MunitionCodec.load(MunitionCodec.save(seeker));MunitionSavedData.get(audit).records.put(restored.id,restored);restored.representation=RepresentationAdapter.prepare(audit,restored);
  CloseMissileCommand.observe(audit,restored.representation,restored.state,restored.command);
  check(com.yourname.radaraddon.MissileGuidanceSystem.registrations==1,"saved virtual IR reattaches seeker without world entity join");
  check(audit.getEntity(restored.id)==null && MunitionRuntime.get(audit).resolve(restored.id)==restored.representation,"worldless identity has a live logical representation");
  com.yourname.radaraddon.MissileGuidanceSystem.TRACK_DATA.clear();CloseMissileCommand.observe(audit,restored.representation,restored.state,restored.command);
  check(com.yourname.radaraddon.MissileGuidanceSystem.registrations==1,"lost-lock removal is not reset every observation");
  var module=new MunitionRecord(UUID.randomUUID(),5);module.state.positionY=160;module.virtual=true;module.representation=RepresentationAdapter.prepare(audit,module);MunitionSavedData.get(audit).records.put(module.id,module);
  module.guidanceObserved=true;
  for(int t=0;t<16;t++){tick(audit);check(!module.command.ignitionRequested && module.state.fuelMassKg==2,"cold delay invariant under observer phase");}
  tick(audit);check(module.command.ignitionRequested && module.state.fuelMassKg<2,"ignites immediately after 16 ticks independent of 5Hz phase");
  var shell=module.representation;shell.tickCount=0;
  check(MunitionRuntime.admissionEnabled(shell),"new saves enable admission by default");
  MunitionRuntime.get(audit).enabled(false);
  check(!MunitionRuntime.admissionEnabled(shell),"prototype off prevents costly eligibility probe");MunitionRuntime.get(audit).enabled(true);
  check(MunitionRuntime.admissionEnabled(shell),"new spawn admission enabled");shell.tickCount=2;check(!MunitionRuntime.admissionEnabled(shell),"legacy flight is never re-probed after spawn");
  ServerLevel eoWorld=new ServerLevel();for(int cx=-4;cx<=4;cx++)for(int cz=-4;cz<=4;cz++)load(eoWorld,cx,cz);
  var eo=new MunitionRecord(new UUID(0,1),3);eo.state.positionY=160;eo.state.velocityZ=40;eo.virtual=true;eo.representation=RepresentationAdapter.prepare(eoWorld,eo);
  eo.representation.getPersistentData().putBoolean("test_eo_owned",true);MunitionSavedData.get(eoWorld).records.put(eo.id,eo);
  int priorAcquisitions=com.yourname.radaraddon.MissileGuidanceSystem.acquisitions;
  tick(eoWorld);
  check(com.yourname.radaraddon.eo.OpticalSeekerAdapter.calls==1&&eo.command.guidance.active&&eo.command.guidance.x==.4,"runtime EO selects its observer and writes one command");
  check(com.yourname.radaraddon.MissileGuidanceSystem.acquisitions==priorAcquisitions,"runtime EO bypasses original radar seeker observation");
  double eoElapsed=eo.state.elapsedSeconds;MunitionRuntime.get(eoWorld).tick();
  check(com.yourname.radaraddon.eo.OpticalSeekerAdapter.calls==1&&eo.state.elapsedSeconds==eoElapsed,"duplicate level callback does not observe or integrate EO twice");
  CloseMissileCommand.offer(eo.representation,null);
  check(eo.command.guidance.active&&eo.command.guidance.x==.4,"legacy publisher cannot clear EO runtime command");
  tick(eoWorld);
  check(com.yourname.radaraddon.eo.OpticalSeekerAdapter.calls==1&&eo.state.elapsedSeconds>eoElapsed,"non-observation tick still advances EO flight physics");
  tick(eoWorld);check(com.yourname.radaraddon.eo.OpticalSeekerAdapter.calls==2,"EO observer runs at fixed ten Hz");
'''
S['FarRuntimeHarness.java']=S['FarRuntimeHarness.java'].replace('  System.out.println(',EXTRA+'  System.out.println(').replace('actual-runtime far-flight assertions','final audit runtime assertions')
if __name__=='__main__':base.main(('ordnance/OrdinanceIgnition.java',))
