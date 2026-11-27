"""Actual flight facade/controller and bounded predictor; no game/TPS claim."""
from pathlib import Path
import argparse
import os
import subprocess
import tempfile
from test_munition_client_fx import java_tools

HARNESS=r'''package com.yourname.radaraddon.flight.prediction;
import com.yourname.radaraddon.flight.*;
import java.util.*;import java.lang.reflect.*;import java.lang.management.ManagementFactory;
public final class G2Checks {
 static int checks;
 static void check(boolean ok,String s){if(!ok)throw new AssertionError(s);checks++;}
 static void near(double a,double b,double eps,String s){check(Double.isFinite(a)&&Math.abs(a-b)<=eps,s+" "+a+" vs "+b);}
 static MunitionProfile profile(double delay){return new MunitionProfile("test:guided",1,180,12,0,1.6,1.6,.2,0,0,0,.035,.32,2,.2,.1,.06,.22,.05,0,4,100,new double[0],new double[0],new double[0]).withControls(new ControlSurfaceProfile(3,.35,.5,.5,.2,delay));}
 static FlightCommand aim(){var c=new FlightCommand();c.guidance.set(1,.2,1,true,Math.PI,Double.MAX_VALUE);return c;}
 static void same(MunitionState a,MunitionState b)throws Exception{for(Field f:MunitionState.class.getFields())if(!Modifier.isStatic(f.getModifiers()))check(f.get(a).equals(f.get(b)),"state "+f.getName());}
 static void controller()throws Exception{
  var p=profile(.5);var s=p.initialState();s.velocityZ=40;var c=aim();var e=new EnvironmentSnapshot();var r=new FlightStepResult();var w=new FlightScratch();
  FlightKernel.step(p,s,c,e,r,w);check(r.valid,"delay valid");near(r.nextState.surfaceY,0,0,"deployment delay");
  s.elapsedSeconds=.5;FlightKernel.step(p,s,c,e,r,w);check(r.valid,"control valid");near(s.surfaceY,0,0,"input untouched");near(r.nextState.surfaceY,.025,1e-12,"substep slew rate");
  check(r.nextState.surfaceX<0&&r.nextState.angularVelocityY>0,"pitch/yaw signs");near(r.nextState.surfaceZ,0,0,"roll forbidden");
  e.densityKgPerBlock3=0;FlightKernel.step(p,s,c,e,r,w);near(r.nextState.angularVelocityY,0,0,"no pressure no moment");near(r.nextState.velocityZ,40,1e-12,"no speed injection");near(r.nextState.velocityY,-.5,1e-12,"gravity remains");
  c.bodyForceZ=1e9;c.bodyTorqueY=1e9;FlightKernel.step(p,s,c,e,r,w);near(r.nextState.velocityZ,40,1e-12,"raw force cannot bypass surfaces");
  e=new EnvironmentSnapshot();c=aim();c.guidance.set(0,0,-1,true,Math.PI/2,100);FlightKernel.step(p,s,c,e,r,w);near(r.nextState.surfaceY,0,0,"GPS FOV");
  c=aim();c.guidance.expiresAtSeconds=.49;FlightKernel.step(p,s,c,e,r,w);near(r.nextState.surfaceY,0,0,"expired target");s.surfaceY=.2;FlightKernel.step(p,s,c,e,r,w);near(r.nextState.surfaceY,.175,1e-12,"finite neutral return");
  c=aim();s=p.initialState();s.velocityZ=40;s.elapsedSeconds=.5;
  for(int i=0;i<400;i++){FlightKernel.step(p,s,c,e,r,w);check(r.valid,"long finite");s.copyFrom(r.nextState);check(Math.abs(s.surfaceX)<=.35&&Math.abs(s.surfaceY)<=.35,"bounded deflection");}
  var copy=new MunitionState();copy.copyFrom(s);var rr=new FlightStepResult();FlightKernel.step(p,s,c,e,r,w);FlightKernel.step(p,copy,c,e,rr,new FlightScratch());same(r.nextState,rr.nextState);
  var stopped=p.initialState();stopped.elapsedSeconds=1;e=new EnvironmentSnapshot();e.gravityY=0;
  for(int i=0;i<40;i++){FlightKernel.step(p,stopped,c,e,r,w);check(r.valid,"rest valid");stopped.copyFrom(r.nextState);}near(stopped.velocityX,0,0,"rest x");near(stopped.velocityZ,0,0,"rest z");
  if(ManagementFactory.getThreadMXBean() instanceof com.sun.management.ThreadMXBean bean){bean.setThreadAllocatedMemoryEnabled(true);for(int i=0;i<30000;i++)FlightKernel.step(p,s,c,e,r,w);long id=Thread.currentThread().getId(),before=bean.getThreadAllocatedBytes(id);for(int i=0;i<10000;i++)FlightKernel.step(p,s,c,e,r,w);long bytes=bean.getThreadAllocatedBytes(id)-before;check(bytes<=4096,"allocation "+bytes);System.out.println("Controlled 10000 steps allocated bytes: "+bytes);}
 }
 static PredictionResult await(FlightPredictionService svc,PredictionKey key,long gen,long version)throws Exception{long until=System.nanoTime()+3_000_000_000L;while(System.nanoTime()<until){var r=svc.poll(key,gen,version,3_000_000_000L);if(r!=null)return r;Thread.sleep(2);}throw new AssertionError("timeout");}
 static PredictionKey key(){return new PredictionKey(UUID.randomUUID(),"test:world",UUID.randomUUID());}
 static PredictionRequest request(PredictionKey k,long v,long gen,int ticks){var p=profile(0);var s=p.initialState();s.positionY=100;s.velocityZ=40;return new PredictionRequest(k,v,gen,7,20,ticks,p,s,aim(),new EnvironmentSnapshot(),PredictionTerrain.UNKNOWN);}
 static void prediction()throws Exception{
  var k=key();var p=profile(0);var s=p.initialState();s.positionY=500;s.velocityZ=40;var c=aim();var e=new EnvironmentSnapshot();e.meanWindX=2;e.gustAmplitude=1;
  var snap=new PredictionRequest(k,1,1,7,20,100,p,s,c,e,PredictionTerrain.UNKNOWN);s.velocityZ=999;c.guidance.x=-1;e.gustAmplitude=90;
  try(var svc=new FlightPredictionService()){
   check(svc.submit(snap),"submit");var out=await(svc,k,1,1);check(out.status==PredictionResult.UNKNOWN_TERRAIN&&out.dynamicWind,"unknown not hit");
   s.copyFrom(snap.state);c.copyFrom(snap.command);e.copyFrom(snap.environment);var r=new FlightStepResult();var w=new FlightScratch();for(int i=0;i<100;i++){FlightKernel.sampleEnvironment(7,20+i,s.positionY,e);FlightKernel.step(p,s,c,e,r,w);s.copyFrom(r.nextState);}var end=new MunitionState();out.copyEndState(end);same(s,end);near(out.z(100),s.positionZ,0,"snapshot/actual parity");
   check(!svc.submit(snap),"same version reject");check(svc.submit(request(k,2,1,4)),"new version");check(svc.poll(k,1,1,Long.MAX_VALUE)==null,"old result invalidated");check(svc.submit(request(k,3,1,4)),"pending coalesced");var newest=await(svc,k,1,3);check(newest.completedNanos-out.completedNanos>100_000_000L,"rate ceiling");check(svc.poll(k,1,3,0)==null,"freshness");
   check(svc.submit(request(k,0,2,1200)),"new generation");check(!svc.submit(request(k,99,1,3)),"old generation reject");svc.cancel(k);Thread.sleep(30);check(svc.size()==0&&svc.poll(k,2,0,Long.MAX_VALUE)==null,"cancel publish guard");
   for(int i=0;i<64;i++)check(svc.submit(request(key(),1,1,2)),"slot admitted");check(!svc.submit(request(key(),1,1,2))&&svc.size()==64,"bounded slots");svc.close();check(svc.size()==0&&!svc.submit(snap),"closed");
  }
  try(var svc=new FlightPredictionService()){
   var a=key();svc.submit(request(a,1,1,1200));svc.clearDimension(a.session(),a.dimension());Thread.sleep(20);check(svc.size()==0,"dimension clear");svc.submit(request(a,2,1,1200));svc.clearSession(a.session());Thread.sleep(20);check(svc.size()==0,"session clear");
   var ground=new PredictionTerrain(-100,-100,200,1,1,new double[]{0});var falling=MunitionProfile.prototypeBomb().initialState();falling.positionY=.01;svc.submit(new PredictionRequest(a,3,1,0,0,4,MunitionProfile.prototypeBomb(),falling,new FlightCommand(),new EnvironmentSnapshot(),ground));var hit=await(svc,a,1,3);check(hit.status==PredictionResult.APPROXIMATE_HIT,"approximate height hit");near(hit.y(hit.points-1),0,1e-12,"surface crossing");
  }
 }
 static void terrain(){var grid=new PredictionTerrain(0,0,1,3,1,new double[]{0,10,0});near(grid.intersect(.1,5,.5,2.9,5,.5),.9/2.8,1e-12,"middle high cell");near(grid.intersect(2.9,5,.5,.1,5,.5),.9/2.8,1e-12,"reverse sweep");check(Double.isNaN(grid.intersect(-.1,5,.5,2.9,5,.5)),"outside unknown");var unknown=new PredictionTerrain(0,0,1,3,1,new double[]{Double.NaN,10,0});check(Double.isNaN(unknown.intersect(.1,5,.5,2.9,5,.5)),"unknown before hit");near(grid.intersect(2,5,.5,1,5,.5),0,0,"negative boundary");}
 static void productionGlide()throws Exception{
  var p=MunitionProfile.prototypeGlideBomb();var c=aim();var e=new EnvironmentSnapshot();var r=new FlightStepResult();var w=new FlightScratch();
  for(double speed:new double[]{0,20,100,200}){var s=p.initialState();s.velocityZ=speed;s.positionY=500;for(int i=0;i<1000;i++){FlightKernel.step(p,s,c,e,r,w);check(r.valid&&r.nextState.fuelMassKg==0,"production glide finite/unpowered");s.copyFrom(r.nextState);}}
  var single=p.initialState();single.velocityZ=40;var population=new MunitionState[200];for(int i=0;i<population.length;i++){population[i]=p.initialState();population[i].velocityZ=40;}
  for(int t=0;t<30;t++){FlightKernel.step(p,single,c,e,r,w);single.copyFrom(r.nextState);for(var s:population){FlightKernel.step(p,s,c,e,r,w);s.copyFrom(r.nextState);}}
  for(var s:population)same(single,s);
 }
 public static void main(String[] args)throws Exception{controller();productionGlide();terrain();prediction();System.out.println("PASS "+checks+" G2 assertions; actual core/predictor, no game performance claim");}
}'''

from test_munition_kernel import kernel_boundaries

def main():
    parser=argparse.ArgumentParser(description=__doc__);parser.add_argument('--jar',help='Verify packaged sealed kernel instead of source');args=parser.parse_args()
    root=Path(__file__).resolve().parents[2]/'src/main/java/com/yourname/radaraddon'
    names=('FlightSample','FlightWrite','FlightKernelWork','FlightKernel','FlightSeal','MunitionProfile','MunitionState','FlightCommand','FlightGuidance','ControlSurfaceProfile','FlightMassCenters','FlightAssemblyInput','FlightAssemblyModule','FlightAssemblyEngine','EnvironmentSnapshot','FlightStepResult','FlightScratch')
    files=[root/'flight'/f'{n}.java' for n in names]+[root/'seal/SealLoad.java']+list((root/'flight/prediction').glob('*.java'))
    javac,java=java_tools()
    with tempfile.TemporaryDirectory(prefix='munition-g2-core-') as folder:
        p=Path(folder);(p/'G2Checks.java').write_text(HARNESS,encoding='utf-8')
        inputs=['-cp',str(Path(args.jar).resolve())] if args.jar else list(map(str,[*files, *kernel_boundaries(folder)]))
        subprocess.run([javac,'-encoding','UTF-8','-d',folder,*inputs,str(p/'G2Checks.java')],check=True)
        cp=folder+os.pathsep+str(Path(args.jar).resolve()) if args.jar else folder
        subprocess.run([java,'-cp',cp,'com.yourname.radaraddon.flight.prediction.G2Checks'],check=True)
if __name__=='__main__':main()
