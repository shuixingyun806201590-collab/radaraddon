"""Game tick response probe. Run directly, or use --baseline 0f4d91719 to report the old curve.

Uses the actual profile lookup, navigation, world preset, laser correction and aero solver.
A point is visible throughout. Entity motion is simulated in free air even if it crosses
the reference plane. No live world, sensor, collision, or damage result is inferred.
"""
import argparse
import io
from pathlib import Path
import subprocess
import sys
import tempfile
import zipfile

sys.dont_write_bytecode = True
from test_game_scale_missiles import STUBS, fleet

PKG = 'com/yourname/radaraddon/'
PROBE = r'''package com.yourname.radaraddon.flight;
import com.yourname.radaraddon.*;
import com.yourname.radaraddon.guidance.*;
import com.yourname.radaraddon.fleet.*;
import com.yourname.radaraddon.bread.entity.*;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;
import java.util.Locale;

public class LaserResponseProbe {
 static void check(boolean ok,String label){ if (!ok) throw new AssertionError(label); }
 static void run(Entity e, MissileFlightScale scale, double side, double height, boolean moving, boolean baseline) {
  var p=MissileFlightProfiles.forEntity(e);
  var target=new Vec3(side,68+height,200);
  var pos=new Vec3(0,68,0);
  var vel=new Vec3(0,0,.85);
  var body=vel.normalize();
  double drift=0, y10=0, y30=0, a10=0, a30=0, maxOver=0, previous=0, planeError=Double.NaN;
  int reversals=0, lastFlip=-100, flipSpacing=999;
  double prevPitch=0;
  for (int tick=0;tick<180;tick++) {
   if(moving&&tick>9&&tick<30)target=target.add(-.65,0,0);
   Vec3 next=pos.add(vel);
   if(next.z>=target.z){
    planeError=pos.add(vel.scale((target.z-pos.z)/vel.z)).distanceTo(target);
    break;
   }
   pos=next;
   vel=vel.scale(.99);
   e.tickCount=tick+1;e.pos=pos;e.vel=vel;
   Vec3 desired=ProportionalNav.compute(pos,vel,target,Vec3.ZERO,null,false,null).desiredDir();
   Vec3 d=LaserSpotGuidance.laserCommand(e,target,desired);
   var s=new FlightSample();
   s.px=pos.x;s.py=pos.y;s.pz=pos.z;s.vx=vel.x;s.vy=vel.y;s.vz=vel.z;
   s.bodyX=body.x;s.bodyY=body.y;s.bodyZ=body.z;
   s.desiredX=d.x;s.desiredY=d.y;s.desiredZ=d.z;
   s.aero=true;s.gravity=p.useGravity();s.maxAoADeg=20;s.overshootRad=Math.PI;s.turnScale=1;
   s.gameTime=tick;s.engineTicks=tick;s.powered=tick<p.burnTicks();
   s.distAim=pos.distanceTo(target);s.terminal=s.distAim<=80;
   s.maxTurnDegPerTick=p.maxTurnDegPerTick();s.thrustPerTick=p.thrustPerTick();s.maxSpeed=p.maxSpeed();
   s.minSpeed=p.minSpeed();s.maxDiveAngleDeg=p.maxDiveAngleDeg();s.boostTicks=p.boostTicks();s.burnTicks=p.burnTicks();
   s.boostThrustMultiplier=p.boostThrustMultiplier();s.poweredDrag=p.poweredDrag();s.coastDrag=p.coastDrag();
   s.turnEnergyLoss=p.turnEnergyLoss();s.structG=p.structG(s.terminal);s.minControlSpeed=p.minControlSpeed();
   s.dragCoeff=p.dragCoeff();s.inducedCoeff=p.inducedCoeff();
   FlightWrite w=FlightKernelWork.integrate(scale.apply(s),1);
   vel=new Vec3(w.vx,w.vy,w.vz);body=new Vec3(w.bodyX,w.bodyY,w.bodyZ);
   check(Double.isFinite(vel.lengthSqr())&&vel.z>0&&vel.length()<=s.maxSpeed+1e-6,"velocity");
   if(tick<30)drift=Math.max(drift,Math.abs(pos.y-68));
   double error=Math.toDegrees(Math.atan2(target.x-pos.x,target.z-pos.z)-Math.atan2(vel.x,vel.z))*Math.signum(side);
   if(s.distAim>15 && Math.abs(error)>.1){if(error*previous<0)reversals++;previous=error;}
   if(s.distAim>15)maxOver=Math.max(maxOver,-error);
   Vec3 delta=target.subtract(pos);
   double pitch=Math.toDegrees(Math.atan2(delta.y,Math.hypot(delta.x,delta.z))-Math.atan2(vel.y,Math.hypot(vel.x,vel.z)));
   // Below 0.1 degrees numerical changes are immaterial. Slow pitch corrections are normal.
   if(s.distAim>15 && Math.abs(pitch)>.1){
    if(prevPitch*pitch<0){flipSpacing=Math.min(flipSpacing,tick-lastFlip);lastFlip=tick;}
    prevPitch=pitch;
   }
   if(tick==9){a10=Math.abs(error);y10=pos.y-68;}
   if(tick==29){a30=Math.abs(error);y30=pos.y-68;}
  }
  System.out.printf(Locale.ROOT,"%s scale=%.1f x=%+.0f h=%+.0f moving=%b dy10=%+.3f dy30=%+.3f maxAbsY=%.3f error10=%.3f error30=%.3f overshoot=%.3f flips=%d pitchJitter=%b crossing=%.3f%n",
    e.getClass().getSimpleName(),scale.speed(),side,height,moving,y10,y30,drift,a10,a30,maxOver,reversals,flipSpacing<5,planeError);
  if(!baseline) {
   if(height==0)check(drift<1,"lost level flight");
   else check(y30*height>0,"wrong pitch for spot height");
   check(reversals<=2&&maxOver<3,"unstable yaw");
   check(flipSpacing>=5,"repeated pitch reversals in less than five ticks");
   if(side!=0)check(a10<6&&a30<4,"late turn");
   check(planeError<2,"failed to center on approach");
  }
 }
 public static void main(String[] args) {
  boolean baseline=args.length>0;
  var cruise=MissileFlightProfiles.forClass("CruisemissiletansheEntity");
  check(cruise.maxTurnDegPerTick()==6 && cruise.structGMid()==60 && cruise.structGTerminal()==78,"ordinary cruise");
  check(FleetRound.HARPOON.profile().maxTurnDegPerTick()==4&&FleetRound.HARPOON.profile().structGMid()==35,"fleet cruise");
  var ordinaryBomb=MissileFlightProfiles.forClass("JdamEntity");
  check(ordinaryBomb.maxTurnDegPerTick()==2&&ordinaryBomb.structGMid()==90&&ordinaryBomb.structGTerminal()==100,"plain bomb");
  __BOMB_PROFILE__
  Entity standard=new CruisemissiletansheEntity();
  Vec3 neutral=new Vec3(0,0,1);
  check(LaserSpotGuidance.cruise(standard)&&LaserSpotGuidance.laserCommand(standard,neutral,neutral)==neutral,"ordinary cruise steering");
  if(!baseline)check(!LaserSpotGuidance.cruise(new FleetCruisemissileEntity()),"Vikhr must not inherit cruise steering");
  for(var scale:new MissileFlightScale[]{MissileFlightScale.DEFAULT,MissileFlightScale.WORLD_DEFAULT}){
   for(double side:new double[]{0,60,-60})run(new FleetCruisemissileEntity(),scale,side,0,false,baseline);
   for(double height:new double[]{24,-24})run(new FleetCruisemissileEntity(),scale,60,height,false,baseline);
   run(new FleetCruisemissileEntity(),scale,60,0,true,baseline);
   run(new Antitankmissile6tansheEntity(),scale,60,0,false,baseline);
   run(new MissiletansheEntity(),scale,60,0,false,baseline);
  }
 }
}'''


def main():
    ap = argparse.ArgumentParser(description=__doc__)
    ap.add_argument('--baseline', help='Read original production classes from this git revision, report only.')
    ref = ap.parse_args().baseline
    names = sorted(set(fleet.names + ['MissileFlightProfiles.java', 'combat/CombatRangeConfig.java',
        'flight/MissileFlightScale.java', 'guidance/aam/AamKind.java', 'guidance/aam/MediumAamSource.java', 'guidance/ir/IrSeekerSpec.java', 'guidance/AgmFamily.java',
        'guidance/LaserSpotGuidance.java']))
    if ref:
        archive = subprocess.check_output(['git', 'archive', '--format=zip', ref, '--', *names], cwd=fleet.SRC)
        with zipfile.ZipFile(io.BytesIO(archive)) as z:
            src = {n:z.read(n).decode('utf8') for n in names}
    else:
        src = {n:(fleet.SRC/n).read_text('utf8') for n in names}
    laser = src.pop('guidance/LaserSpotGuidance.java')
    if ref and 'public static Vec3 laserCommand(' not in laser:
        correction = 'public static Vec3 laserCommand(Entity e, Vec3 target,Vec3 desired){return desired;}'
    else:
        start = laser.index('public static Vec3 laserCommand(')
        correction = laser[start:laser.index('\n    }', start)+6]
    start = laser.index('static boolean isCruiseMunition(')
    classify = laser[start:laser.index('\n    }', start)+6]
    files = dict(STUBS)
    for name in ('Antitankmissile6tansheEntity', 'MissiletansheEntity', 'CruisemissiletansheEntity'):
        files[PKG+'bread/entity/'+name+'.java'] = ('package com.yourname.radaraddon.bread.entity; public class '
            + name+' extends net.minecraft.world.entity.Entity {}')
    files['net/minecraft/world/entity/Entity.java'] = files['net/minecraft/world/entity/Entity.java'].replace(
        'public class Entity {', '''import net.minecraft.world.phys.Vec3; public class Entity {
        public Vec3 pos,vel;public int tickCount;
        public Entity getType(){return this;}public String toShortString(){return getClass().getSimpleName();}
        public Vec3 position(){return pos;}public Vec3 getDeltaMovement(){return vel;}''')
    entity = PKG+'fleet/FleetCruisemissileEntity.java'
    files[entity] = files[entity].replace('FleetRound.HARPOON', 'FleetRound.VIKHR')
    files[PKG+'guidance/LaserSpotGuidance.java'] = '''package com.yourname.radaraddon.guidance;
        import com.yourname.radaraddon.fleet.*;import com.yourname.radaraddon.*;
        import net.minecraft.world.entity.Entity;import net.minecraft.world.phys.Vec3;
        public class LaserSpotGuidance {
        public static boolean cruise(Entity e){return isCruiseMunition(e);}''' + classify + correction + '}'
    files.update({PKG+n:body for n,body in src.items()})
    bomb = '' if ref else '''var guidedBomb=MissileFlightProfiles.bomb(true);
        check(guidedBomb.maxTurnDegPerTick()>ordinaryBomb.maxTurnDegPerTick()
          &&guidedBomb.structGMid()>ordinaryBomb.structGMid()&&guidedBomb.structGTerminal()>ordinaryBomb.structGTerminal()
          &&guidedBomb.thrustPerTick()==0&&guidedBomb.useGravity(),"laser bomb");'''
    files['LaserResponseProbe.java'] = PROBE.replace('__BOMB_PROFILE__',bomb)
    with tempfile.TemporaryDirectory(prefix='laser-response-') as tmp:
        for name,body in files.items():
            f = Path(tmp,name)
            f.parent.mkdir(parents=True,exist_ok=True)
            f.write_text(body,encoding='utf8')
        subprocess.run(['javac','-encoding','UTF-8','-d','.',*files],cwd=tmp,check=True)
        subprocess.run(['java','-cp','.','com.yourname.radaraddon.flight.LaserResponseProbe',
                        *(['report'] if ref else [])],cwd=tmp,check=True)


if __name__ == '__main__':
    main()
