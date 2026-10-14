"""Independent acceptance counterexamples for 607773a; compiles production classes.

Usage: python tools/ai/probe_aero_acceptance.py --repo PATH --jdk PATH
Minecraft/VS boundaries are minimal doubles, not game or performance validation.
Exit 1 means an expected invariant failed. Fixtures use a powered AGM at y=80.
"""
import argparse
from pathlib import Path
import subprocess
import tempfile

STUBS = {
'net.minecraft.world.phys.Vec3': '''public class Vec3 {
 public final double x,y,z; public static final Vec3 ZERO=new Vec3(0,0,0);
 public Vec3(double a,double b,double c){x=a;y=b;z=c;}
 public double lengthSqr(){return x*x+y*y+z*z;} public double length(){return Math.sqrt(lengthSqr());}
 public Vec3 scale(double k){return new Vec3(x*k,y*k,z*k);} public Vec3 normalize(){return length()<1e-12?ZERO:scale(1/length());}
 public Vec3 subtract(Vec3 b){return new Vec3(x-b.x,y-b.y,z-b.z);} public double dot(Vec3 b){return x*b.x+y*b.y+z*b.z;}
}''',
'net.minecraft.nbt.CompoundTag': '''public class CompoundTag {
 private final java.util.Map<String,Object> values=new java.util.HashMap<>();
 public boolean contains(String k){return values.containsKey(k);} public void putLong(String k,long v){values.put(k,v);}
 public long getLong(String k){return ((Number)values.getOrDefault(k,0L)).longValue();}
 public void putDouble(String k,double v){values.put(k,v);} public double getDouble(String k){return ((Number)values.getOrDefault(k,0.0)).doubleValue();}
 public void putInt(String k,int v){values.put(k,v);} public int getInt(String k){return ((Number)values.getOrDefault(k,0)).intValue();}
}''',
'net.minecraft.world.level.Level': '''public class Level {public long time=40;public long getGameTime(){return time;}}''',
'net.minecraft.world.entity.Entity': '''import net.minecraft.world.phys.Vec3;import net.minecraft.nbt.CompoundTag;import net.minecraft.world.level.Level;
public class Entity {
 public int tickCount=40;public boolean hasImpulse;public Vec3 pos=new Vec3(0,80,0),vel=new Vec3(3,0,0);
 private final CompoundTag tag=new CompoundTag();private final Level level=new Level();private final java.util.UUID id=java.util.UUID.randomUUID();
 public CompoundTag getPersistentData(){return tag;} public Level level(){return level;} public java.util.UUID getUUID(){return id;} public int getId(){return 1;}
 public Vec3 getDeltaMovement(){return vel;} public void setDeltaMovement(double x,double y,double z){vel=new Vec3(x,y,z);}
 public Vec3 position(){return pos;} public Vec3 getLookAngle(){return new Vec3(1,0,0);} public void setNoGravity(boolean b){}
}''',
'com.yourname.radaraddon.BreadMissileVsSafety': '''import net.minecraft.world.entity.Entity;import net.minecraft.world.phys.Vec3;
public class BreadMissileVsSafety {public static double launchSpeedStackBpt(Entity e){return 0;}public static void alignLookToDir(Entity e,Vec3 v,boolean b){}}''',
'com.yourname.radaraddon.MissileFlightProfiles': '''import net.minecraft.world.entity.Entity;
public class MissileFlightProfiles {public static MissileFlightProfile forEntity(Entity e){return new MissileFlightProfile(6,.045,3.8,1.05,75,false,false,45,500,1.25,.9992,.993,.018,84,110,2.5,.045/(3.8*3.8),.0095);}}''',
'com.yourname.radaraddon.MissileDynamics': '''import net.minecraft.world.entity.Entity;
public class MissileDynamics {public static double availableG(Entity e,MissileFlightProfile p,double v,boolean terminal,boolean ai){return terminal?110:84;}}''',
'com.yourname.radaraddon.guidance.aam.AamKind': '''import net.minecraft.world.entity.Entity;
public enum AamKind {NONE,VLS_SAM;public static AamKind fromEntity(Entity e){return NONE;}public boolean isAam(){return false;}public boolean isIr(){return false;}}''',
'com.yourname.radaraddon.guidance.SeekerGLimit': '''import net.minecraft.world.entity.Entity;
public class SeekerGLimit {public static boolean isAi(Entity e){return false;}public static boolean overshot(Entity e){return false;}public static double overshootRad(boolean ai){return Math.PI/2;}public static void markOvershoot(Entity e){}}''',
'com.yourname.radaraddon.munition.MissileBurnout': '''import net.minecraft.world.entity.Entity;
public class MissileBurnout {public static boolean inWetAscent(Entity e){return false;}public static boolean engineOn(Entity e){return true;}public static double turnScale(Entity e){return 1;}public static int engineTicks(Entity e){return 50;}public static double coastSpeedCap(Entity e){return 4;}public static boolean wantsGravity(Entity e){return false;}public static void captureCoastSpeed(Entity e){}}''',
'com.yourname.radaraddon.munition.runtime.CloseMissileCommand': '''import net.minecraft.world.entity.Entity;import net.minecraft.world.phys.Vec3;
public class CloseMissileCommand {public static boolean owns(Entity e){return false;}public static void offer(Entity e,Vec3 v){throw new AssertionError("unexpected runtime command");}}''',
'com.yourname.radaraddon.flight.MunitionKinematics': '''import net.minecraft.world.entity.Entity;import net.minecraft.world.phys.Vec3;
public class MunitionKinematics {public static Vec3 worldPos(Entity e){return e.position();}public static Vec3 worldDelta(Entity e){return e.getDeltaMovement();}public static Vec3 toWorldDir(Entity e,Vec3 v){return v;}public static Vec3 toEntityDir(Entity e,Vec3 v){return v;}}''',
'com.yourname.radaraddon.flight.FlightCore': '''public class FlightCore {
 public static int integrations;public static boolean enabled(){return true;}public static FlightBank bank(){return new FlightBank();}
 public static FlightWrite integrateNow(FlightSample s){integrations++;return FlightKernelWork.integrate(s,1);}
}''',
'com.yourname.radaraddon.flight.FlightBank': '''public class FlightBank {public FlightWrite takeFresh(long a,long b,long now){return null;}}''',
}
HARNESS = '''package com.yourname.radaraddon.flight;
import com.yourname.radaraddon.*;import com.yourname.radaraddon.guidance.*;
import net.minecraft.world.entity.Entity;import net.minecraft.world.phys.Vec3;
public class AcceptanceRepro {
 static int failures;
 static void expected(String name,boolean result){System.out.println((result?"PASS ":"FAIL ")+name);if(!result)failures++;}
 public static class AgmReviewEntity extends Entity {}
 public static void main(String[] args){
  Entity missile=new AgmReviewEntity();Vec3 command=new Vec3(0,0,1);
  FlightPublisher.steer(missile,command,MissileFlightProfiles.forEntity(missile),false,100);
  Vec3 first=missile.getDeltaMovement();double body1=missile.getPersistentData().getDouble(FlightPublisher.NBT_BODY_Z);
  FlightPublisher.steer(missile,command,MissileFlightProfiles.forEntity(missile),false,100);
  Vec3 second=missile.getDeltaMovement();double body2=missile.getPersistentData().getDouble(FlightPublisher.NBT_BODY_Z);
  System.out.printf(java.util.Locale.ROOT,"same tick integrations=%d bodyZ=%.9f -> %.9f velocityDelta=%.9f%n",FlightCore.integrations,body1,body2,second.subtract(first).length());
  expected("duplicate steer preserves committed result",first.subtract(second).length()<1e-12&&Math.abs(body1-body2)<1e-12);
  SurfacePassSnap normal=new SurfacePassSnap(),skim=new SurfacePassSnap();
  double[] distances={50,52,55,58,61,64,67};
  for(int i=0;i<distances.length;i++){
   double d=distances[i];SurfacePass.advance(normal,40+i,40+i,false,true,7,d,Math.PI,3.8,84);
   SurfacePass.advance(skim,40+i,40+i,d>56,true,7,d,Math.PI,3.8,84);
  }
  System.out.println("receding normal phase="+normal.phase+" skim phase="+skim.phase+" skim recede="+skim.recede);
  expected("committed terminal pass cannot reenter shaping grace",skim.phase==SurfacePassSnap.MISSED);
  Entity wrong=new AgmReviewEntity(),converted=new AgmReviewEntity();
  for(int i=0;i<6;i++){
   wrong.level().time=40+i;converted.level().time=40+i;double distance=10+2*i;
   Vec3 aim=new Vec3(-distance,80,0);
   SurfacePassGate.suppress(wrong,aim,new Vec3(40,0,40),false,7);
   SurfacePassGate.suppress(converted,aim,new Vec3(2,0,2),false,7);
  }
  System.out.println("gate with MGS mps missed="+SurfacePassGate.missed(wrong)+" converted bpt missed="+SurfacePassGate.missed(converted));
  expected("MGS velocity units preserve receding classification",SurfacePassGate.missed(wrong)==SurfacePassGate.missed(converted));
  System.out.println("FAILED "+failures+" independent acceptance invariants; no game simulation");
  if(failures!=0)System.exit(1);
 }
}'''

def main():
    parser=argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--repo',required=True);parser.add_argument('--jdk',required=True)
    args=parser.parse_args()
    root=Path(args.repo)/'src/main/java/com/yourname/radaraddon'
    flight=('FlightSample FlightWrite FlightKernelWork FlightAeroCoeff FlightStepGuard '
            'MunitionProfile MunitionState FlightCommand FlightGuidance ControlSurfaceProfile '
            'FlightMassCenters FlightAssemblyInput FlightAssemblyModule FlightAssemblyEngine '
            'EnvironmentSnapshot FlightStepResult FlightScratch FlightPublisher').split()
    files=[root/'flight'/f'{n}.java' for n in flight]
    files += [root/'guidance'/f'{n}.java' for n in ('SurfacePass','SurfacePassSnap','SurfacePassGate')]
    files += [root/'MissileFlightProfile.java']
    with tempfile.TemporaryDirectory(prefix='radar-review-repro-') as folder:
        temp=Path(folder)
        for name,body in STUBS.items():
            package,_,short=name.rpartition('.')
            path=temp/(name.replace('.','/')+'.java');path.parent.mkdir(parents=True,exist_ok=True)
            path.write_text('package '+package+';\n'+body,encoding='utf-8');files.append(path)
        harness=temp/'AcceptanceRepro.java';harness.write_text(HARNESS,encoding='utf-8');files.append(harness)
        subprocess.run([str(Path(args.jdk)/'bin/javac.exe'),'-encoding','UTF-8','-d',folder,*map(str,files)],check=True)
        result=subprocess.run([str(Path(args.jdk)/'bin/java.exe'),'-cp',folder,'com.yourname.radaraddon.flight.AcceptanceRepro'])
        raise SystemExit(result.returncode)

if __name__=='__main__':main()
