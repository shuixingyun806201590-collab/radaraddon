"""Actual runtime/codec/IR commands, with Minecraft boundaries reused from far-flight harness."""
import test_munition_farflight_runtime as base
EXTRA=r'''
  ServerLevel ir=new ServerLevel();for(int cx=-4;cx<=4;cx++)for(int cz=-4;cz<=4;cz++)load(ir,cx,cz);
  var cold=new MunitionRecord(UUID.randomUUID(),3);cold.state.positionY=100;cold.state.velocityX=30;cold.virtual=true;
  cold.representation=RepresentationAdapter.prepare(ir,cold);cold.representation.getPersistentData().putBoolean("drop",true);
  MunitionSavedData.get(ir).records.put(cold.id,cold);double coldFuel=cold.state.fuelMassKg;
  tick(ir);check(cold.state.elapsedSeconds==.05 && cold.state.velocityX>0,"cold retains inherited motion");
  check(cold.state.enginePhase==0 && cold.state.fuelMassKg==coldFuel,"cold no fuel burn");
  cold.pendingImpact=true;cold.impact=cold.position();tick(ir);
  check(CloseMissileCommand.dud(cold) && !cold.pendingImpact && cold.state.velocityX==0,"cold ground hit becomes stopped dud");
  double dudY=cold.state.positionY;tick(ir);check(cold.state.positionY==dudY && cold.dudTicks==1,"dud not advanced by gravity or engine");
  var saved=MunitionCodec.save(cold);var loaded=MunitionCodec.load(saved);
  check(loaded!=null && loaded.dudTicks==1 && loaded.state.fuelMassKg==coldFuel,"dud saved without resetting fuel/lifetime");
  MunitionSavedData.get(ir).records.put(loaded.id,loaded);tick(ir);check(CloseMissileCommand.dud(loaded) && loaded.dudTicks==2,"dud reload restores entity flag");
  loaded.dudTicks=899;tick(ir);check(loaded.terminated && MunitionRuntime.get(ir).metrics.impacts==0,"dud expires without explosion");
  WorldShipRayClip.forced=new Vec3(8,4,8);
  var low=new MunitionRecord(UUID.randomUUID(),3);low.state.positionX=8;low.state.positionY=4;low.state.positionZ=8;low.state.velocityX=12;low.virtual=true;
  low.representation=RepresentationAdapter.prepare(ir,low);low.representation.getPersistentData().putBoolean("drop",true);
  MunitionSavedData.get(ir).records.put(low.id,low);long impacts=MunitionRuntime.get(ir).metrics.impacts;double lowFuel=low.state.fuelMassKg;
  tick(ir);
  check(CloseMissileCommand.dud(low) && !low.pendingImpact && low.state.velocityX==0 && low.state.velocityY==0 && low.state.velocityZ==0,"low sweep becomes stopped dud");
  check(MunitionRuntime.get(ir).metrics.impacts==impacts && low.state.fuelMassKg==lowFuel && low.state.enginePhase==0,"low landing does not burn or explode");
  double lowY=low.state.positionY;tick(ir);check(low.state.positionY==lowY && low.state.velocityY==0 && !low.terminated,"dud stays on the ground");
  WorldShipRayClip.forced=null;
  var guided=new MunitionRecord(UUID.randomUUID(),3);guided.state.elapsedSeconds=1;guided.state.positionY=100;guided.virtual=true;
  guided.representation=RepresentationAdapter.prepare(ir,guided);MunitionSavedData.get(ir).records.put(guided.id,guided);
  CloseMissileCommand.offer(guided.representation,new Vec3(1,0,1));CloseMissileCommand.observe(ir,guided.representation,guided.state,guided.command);
  check(guided.command.guidance.active && guided.command.guidance.expiresAtSeconds==1.25,"seeker initial observation expiry");
  ir.time+=3;guided.state.elapsedSeconds+=.15;guided.command.guidance.clear();CloseMissileCommand.observe(ir,guided.representation,guided.state,guided.command);
  check(Math.abs(guided.command.guidance.expiresAtSeconds-1.25)<1e-12,"observation does not refresh old direction");
  ir.time+=2;guided.command.guidance.clear();CloseMissileCommand.observe(ir,guided.representation,guided.state,guided.command);check(!guided.command.guidance.active,"stale direction expires");
  var stale=guided.representation;guided.representation=RepresentationAdapter.prepare(ir,guided);long seen=guided.seekerTick;
  CloseMissileCommand.offer(stale,new Vec3(0,1,0));check(guided.seekerTick==seen,"old representation cannot offer guidance");
  CloseMissileCommand.offer(guided.representation,new Vec3(0,1,0));check(guided.seekerTick==ir.time,"new representation reacquires");
  CloseMissileCommand.offer(guided.representation,null);check(!guided.seekerObservation.active && !guided.command.guidance.active,"explicit loss clears target");
  check(!MunitionCodec.load(MunitionCodec.save(guided)).seekerObservation.active,"reload requires fresh observation");
  guided.representation.discard();tick(ir);check(guided.terminated,"removed/picked up representation terminates record");
'''
base.S['FarRuntimeHarness.java']=base.S['FarRuntimeHarness.java'].replace('  System.out.println(',EXTRA+'  System.out.println(').replace('actual-runtime far-flight assertions','G3 + far-flight assertions')
if __name__=='__main__':base.main()
