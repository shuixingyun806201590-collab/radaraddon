package com.yourname.radaraddon.flight;
import com.yourname.radaraddon.*;
import com.yourname.radaraddon.fleet.*;
import com.yourname.radaraddon.guidance.*;
import com.yourname.radaraddon.combat.*;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;
import java.util.Locale;

/** Numeric boundary adapter. Lifecycle assumptions are recorded by the Python runner. */
public final class AltitudeEnvelopeProbe {
 static final double CONTACT=3, SEA=63;
 static final double AIR_RETENTION=Double.parseDouble(System.getProperty("probe.airRetention","0.99"));
 static MissileFlightProfile profile(String id) {
  return id.equals("FAR")?MissileFlightProfiles.forClass("Farmissile1tansheEntity"):FleetRound.valueOf(id).profile();
 }
 static double cap(String id){return id.equals("FAR")?CombatRangeConfig.FAR_AAM_FLY:FleetRound.valueOf(id).range;}
 static double length(double x,double y,double z){return Math.sqrt(x*x+y*y+z*z);}
 static void check(boolean b,String msg){if(!b)throw new AssertionError(msg);}
 static FlightSample sample(MissileFlightProfile p,double height,double carrier){
  FlightSample s=new FlightSample();
  s.py=SEA+height;s.vx=carrier/20+1.17;s.bodyX=1;
  s.aero=true;s.aam=true;s.maxAoADeg=20;s.overshootRad=Math.PI/2;s.turnScale=1;
  s.maxTurnDegPerTick=p.maxTurnDegPerTick();s.thrustPerTick=p.thrustPerTick();s.maxSpeed=p.maxSpeed();
  s.minSpeed=p.minSpeed();s.maxDiveAngleDeg=p.maxDiveAngleDeg();
  s.boostTicks=p.boostTicks();s.burnTicks=p.burnTicks();s.boostThrustMultiplier=p.boostThrustMultiplier();
  s.poweredDrag=p.poweredDrag();s.coastDrag=p.coastDrag();s.turnEnergyLoss=p.turnEnergyLoss();
  s.structG=p.structGMid();s.minControlSpeed=p.minControlSpeed();s.dragCoeff=p.dragCoeff();s.inducedCoeff=p.inducedCoeff();
  s.speedStack=carrier/20;MissileFlightScale.WORLD_DEFAULT.apply(s);return s;
 }
 static void emit(String weapon,double h,double ht,double carrier,double vt,String aspect,boolean capped,double range,
                  String status,double time,FlightSample s,double closest){
  System.out.printf(Locale.ROOT,"%s,%.0f,%.0f,%.0f,%.0f,%s,%s,%.0f,%s,%.3f,%.3f,%.3f,%.3f,%.3f,%.3f%n",
   weapon,h,ht,carrier,vt,aspect,capped?"production":"diagnostic_unbounded",range,status,time,
   length(s.vx,s.vy,s.vz)*20,FlightKernelWork.availableG(s,s.py,length(s.vx,s.vy,s.vz)),closest,s.px,s.py-SEA);
 }
 static void run(String weapon,double h,double ht,double carrier,double vt,String aspect,boolean capped,double initial){
  MissileFlightProfile p=profile(weapon);FlightSample s=sample(p,h,carrier);
  Entity e=new Entity();e.p=new Vec3(0,s.py,0);MunitionFlightBudget.resetLaunch(e);
  var n=e.getPersistentData();n.putDouble("coastDrag",p.coastDrag());
  Vec3 targetV=switch(aspect){case "head"->new Vec3(-vt,0,0);case "tail"->new Vec3(vt,0,0);default->new Vec3(0,0,vt);};
  double tx=initial,ty=SEA+ht,tz=0,closest=Double.POSITIVE_INFINITY;
  double targetAccel=Double.parseDouble(System.getProperty("probe.targetAccel","0")),turn=0;
  boolean breaking=false;Vec3 prevObservedV=targetV;
  int burn=p.burnTicks();String status="TIME_LIMIT";double time=0;
  GuidanceMode law=GuidanceMode.fromString(System.getProperty("probe.law","PROPORTIONAL"));
  MissileSeekerRuntime seeker=new MissileSeekerRuntime();Vec3 cached=null;boolean cachedTerminal=false;
  boolean productionSchedule=System.getProperty("probe.guidance","production").equals("production");
  for(int tick=0;tick<2400;tick++){
   s.engineTicks=tick;s.gameTime=tick;s.powered=tick<burn;s.gravity=!s.powered;
   n.putBoolean("powered",s.powered);n.putInt(BurnoutProbe.NBT_COAST,Math.max(0,tick-burn));
   e.p=new Vec3(s.px,s.py,s.pz);e.v=new Vec3(s.vx,s.vy,s.vz);
   if(tick==burn){n.putDouble(BurnoutProbe.NBT_CAP,Math.max(.4,e.v.length()));n.putDouble(BurnoutProbe.NBT_COAST_Y,s.py);}
   s.turnScale=BurnoutProbe.turnScale(e);
   s.coastCap=s.powered?0:BurnoutProbe.coastSpeedCap(e);
   s.vx*=AIR_RETENTION;s.vy*=AIR_RETENTION;s.vz*=AIR_RETENTION;
   if(!s.powered) {
    s.vy-=BurnoutProbe.FALL_G;
    double sp=length(s.vx,s.vy,s.vz),next=Math.min(sp*BurnoutProbe.coastDrag(e),s.coastCap);
    if(next<sp){s.vx*=next/sp;s.vy*=next/sp;s.vz*=next/sp;}
   }
   double lx=tx-s.px,ly=ty-s.py,lz=tz-s.pz,dist=length(lx,ly,lz),speed=length(s.vx,s.vy,s.vz);
   closest=Math.min(closest,dist);s.distAim=dist;
   double closing=(lx*(s.vx*20-targetV.x)+ly*(s.vy*20-targetV.y)+lz*(s.vz*20-targetV.z))/Math.max(1e-9,dist);
   if(targetAccel>0&&vt>0&&closing>0&&dist/closing<=4)breaking=true;
   if(breaking&&turn<Math.PI/2){
    double a=Math.min(Math.PI/2-turn,targetAccel/vt*.05),c=Math.cos(a),sn=Math.sin(a);
    targetV=new Vec3(targetV.x*c-targetV.z*sn,0,targetV.x*sn+targetV.z*c);turn+=a;
   }
   boolean update=!productionSchedule||seeker.shouldSteerThisTick(tick,dist,seeker.phase==SeekerPhase.TERMINAL);
   s.terminal=weapon.equals("FAR")?(productionSchedule?seeker.phase==SeekerPhase.TERMINAL:dist<80):dist<120;
   if(!update)s.terminal=weapon.equals("FAR")?false:cachedTerminal;
   s.structG=p.structG(s.terminal);
   if(dist<CONTACT){status="CONTACT";time=tick*.05;break;}
   if(s.py<=SEA){status="SURFACE";time=tick*.05;break;}
   double cosine=(lx*s.vx+ly*s.vy+lz*s.vz)/Math.max(1e-9,dist*speed);
   double angle=Math.acos(Math.max(-1,Math.min(1,cosine)));
   if(update&&tick>20&&!AamRecover.allow(angle,Math.PI/2,speed,FlightKernelWork.availableG(s,s.py,speed),dist)){
    status="GUIDANCE_LOST";time=tick*.05;break;
   }
   if(!s.powered&&speed<p.minControlSpeed()*.9){status="CONTROL_LOW";time=tick*.05;break;}
   Vec3 pos=new Vec3(s.px,s.py,s.pz),vel=new Vec3(s.vx,s.vy,s.vz),target=new Vec3(tx,ty,tz);
   Vec3 aim=InterceptProbe.computeInterceptPoint(pos,Math.max(15,speed*20),target,targetV);
   Vec3 direction;
   if(!update){
    direction=weapon.equals("FAR")||cached==null?vel.normalize():cached;
   }else if(weapon.equals("FAR")){
    if(law==GuidanceMode.PURSUIT||dist<6)direction=target.subtract(pos).normalize();
    else direction=SeekerGLimit.clamp(ProportionalNav.compute(pos,vel,target,targetV,prevObservedV,law==GuidanceMode.APN,aim),speed,FlightKernelWork.availableG(s,s.py,speed)).desiredDir();
   }else{
    double[] d=FleetAimCommand.direction(aim.x-s.px,aim.y-s.py,aim.z-s.pz,FlightKernelWork.availableG(s,s.py,speed));
    direction=new Vec3(d[0],d[1],d[2]);
   }
   if(update){cached=direction;cachedTerminal=s.terminal;prevObservedV=targetV;}
   s.desiredX=direction.x;s.desiredY=direction.y;s.desiredZ=direction.z;
   FlightWrite w=FlightKernelWork.integrate(s,4);
   check(Double.isFinite(w.vx+w.vy+w.vz),"nonfinite flight");
   double rx=w.vx-targetV.x/20,ry=w.vy-targetV.y/20,rz=w.vz-targetV.z/20;
   double u=Math.max(0,Math.min(1,(lx*rx+ly*ry+lz*rz)/Math.max(1e-12,rx*rx+ry*ry+rz*rz)));
   double swept=length(lx-u*rx,ly-u*ry,lz-u*rz);closest=Math.min(closest,swept);
   e.p=new Vec3(s.px+u*w.vx,s.py+u*w.vy,s.pz+u*w.vz);
   boolean contact=swept<CONTACT&&(!capped||!MunitionFlightBudget.overEnvelope(e,cap(weapon)));
   s.vx=w.vx;s.vy=w.vy;s.vz=w.vz;s.bodyX=w.bodyX;s.bodyY=w.bodyY;s.bodyZ=w.bodyZ;
   s.px+=w.vx;s.py+=w.vy;s.pz+=w.vz;time=(tick+1)*.05;
   tx+=targetV.x/20;ty+=targetV.y/20;tz+=targetV.z/20;
   if(contact){status="CONTACT";break;}
   e.p=new Vec3(s.px,s.py,s.pz);
   if(capped&&MunitionFlightBudget.overEnvelope(e,cap(weapon))){status="RANGE_CAP";break;}
  }
  emit(weapon,h,ht,carrier,vt,aspect,capped,initial,status,time,s,closest);
 }
 static void sanity(){
  check(profile("FAR").burnTicks()==900,"generic profile identity");
  check(profile("AIM54").burnTicks()==1250&&cap("R37M")==11000,"named identities");
  FlightSample s=sample(profile("FAR"),1000,300);
  check(s.maxSpeed==400/20.&&s.speedStack==300/20.,"tuned self speed and unscaled platform");
  Entity e=new Entity();e.p=new Vec3(0,1000,0);MunitionFlightBudget.resetLaunch(e);
  e.p=new Vec3(6000,6000,0);check(!MunitionFlightBudget.overEnvelope(e,8000),"inside slant sphere");
  e.p=new Vec3(7000,6000,0);check(MunitionFlightBudget.overEnvelope(e,8000),"vertical consumes range");
  e.p=new Vec3(0,1000,0);check(!MunitionFlightBudget.overEnvelope(e,8000),"not accumulated path");
  check(Math.abs(FlightKernelWork.density(1029)-.58)<1e-12,"density plateau");
  check(Math.abs(FlightKernelWork.density(6029)-FlightKernelWork.density(1029))<1e-12,"old high altitude plateau");
  e.getPersistentData().putDouble(BurnoutProbe.NBT_CAP,15);
  e.getPersistentData().putDouble(BurnoutProbe.NBT_COAST_Y,2000);
  e.getPersistentData().putDouble("coastDrag",.994);
  check(BurnoutProbe.coastSpeedCap(e)>15,"height lost expands coast cap");
  e.p=new Vec3(0,2100,0);check(BurnoutProbe.coastSpeedCap(e)==15,"climb creates no coast speed");
  System.err.println("PASS adapter sanity: production profile, scale, slant range, density and coast-cap checks");
 }
 public static void main(String[] args){
  sanity();
  boolean quick=args.length>0&&args[0].equals("quick");
  int maxRange=Integer.getInteger("probe.maxRange",24000),step=Integer.getInteger("probe.rangeStep",0);
  if(step<=0)step=quick?2000:1000;
  System.out.println("weapon,height_m,target_height_m,carrier_mps,target_mps,aspect,cap_mode,initial_horizontal_m,result,time_s,speed_mps,available_accel_mps2,miss_m,final_horizontal_x_m,final_height_m");
  for(String weapon:new String[]{"FAR","AIM54","R37M"})
   for(double h:quick?new double[]{200,1000,4000}:new double[]{200,500,1000,2000,4000,6000})
    for(double ht:h==200?new double[]{h}:new double[]{h,200})
     if(ht==h||h!=200)
      for(double speed:quick?new double[]{300}:new double[]{200,300,400})
       for(String aspect:new String[]{"head","cross","tail"})
        for(boolean capped:new boolean[]{true,false})
         for(double range=1000;range<=maxRange;range+=step)
          run(weapon,h,ht,speed,speed,aspect,capped,range);
  // Symmetric low-to-high checks and the separately requested 1000 m/s escape.
  for(String weapon:new String[]{"FAR","AIM54","R37M"})
   for(double ht:new double[]{2000,4000,6000})
    for(boolean capped:new boolean[]{true,false})
     for(double range=1000;range<=12000;range+=2000)
      run(weapon,200,ht,300,300,"head",capped,range);
  for(String weapon:new String[]{"FAR","AIM54","R37M"})
   for(boolean capped:new boolean[]{true,false})
    for(double range:new double[]{1000,4000,8000})
     run(weapon,1000,1000,300,1000,"tail",capped,range);
 }
}
