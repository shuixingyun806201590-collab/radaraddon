import com.yourname.radaraddon.*;
import com.yourname.radaraddon.flight.*;
import com.yourname.radaraddon.guidance.*;
import com.yourname.radaraddon.guidance.aam.*;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;

/** Fixed and moving world observations. No VS/RF propagation or voxel collision is simulated. */
public class RadarMotionReplay {
 static int checks;
 static final Vec3 LOG_START=new Vec3(-10200.784,291.020,7219.051);
 static final Vec3 LOG_VEL=new Vec3(4.781,.290,-1.230),LOG_BORE=new Vec3(.964,.101,-.245);
 // This is a later IR explosion near the target, not an exact RF target centre.
 static final Vec3 NEAR_TARGET=new Vec3(-8460.4,480.2,6849.5);
 record Scene(String name,Vec3 start,Vec3 velocity,Vec3 bore,Vec3 target,Vec3 targetVel,int coldTicks){}
 record Result(double min,int closestTick,int marked,int steers,double speed88,double range128,boolean terminal){}
 static void require(boolean value,String reason){checks++;if(!value)throw new AssertionError(reason);}
 static double distance(Vec3 p,Vec3 q,Vec3 t){Vec3 d=q.subtract(p);double n=d.lengthSqr();double u=n<1e-12?0:Math.max(0,Math.min(1,t.subtract(p).dot(d)/n));return t.distanceTo(p.add(d.scale(u)));}
 static Entity missile(Scene s){
  Entity m=new com.yourname.radaraddon.bread.entity.FarmissileProbeEntity();m.world=new ServerLevel();m.tickCount=0;m.pos=s.start();m.velocity=s.velocity();
  var t=m.getPersistentData();t.putLong("target_ship",118);t.putBoolean("radaraddon_guided",true);
  t.putBoolean("fixture_cold_launch",true);t.putInt(AamDropSafe.NBT_IGNITE_TICKS,s.coldTicks());
  t.putDouble("fixture_bore_x",s.bore().x);t.putDouble("fixture_bore_y",s.bore().y);t.putDouble("fixture_bore_z",s.bore().z);
  // Upper-speed stack is inherited from the carrier; it is not additional thrust.
  t.putDouble("fixture_speed_stack",s.velocity().length());
  return m;
 }
 static Result run(Scene s,boolean baseline){
  Entity m=missile(s);double min=Double.MAX_VALUE,speed88=0,range128=0;int at=0,steers=0,mark=0;boolean terminal=false;
  Vec3 target=s.target();
  for(int i=1;i<=260;i++){
   m.tickCount=i;m.world.tick=i;Vec3 old=m.pos,oldTarget=target;
   target=target.add(s.targetVel().scale(.05));
   // Minecraft AbstractArrow moves by its previous delta, applies .99 drag and (when enabled) .05 gravity.
   m.pos=m.pos.add(m.velocity);m.velocity=m.velocity.scale(.99);
   if(i<=s.coldTicks()){
    m.velocity=m.velocity.add(0,-.05,0).scale(ColdEject.freefallDragFix());
   }else{
    if(i==s.coldTicks()+1&&s.coldTicks()>0){
     Vec3 axis=s.bore();double[] v=ColdEject.igniteVelocity(m.velocity.x,m.velocity.y,m.velocity.z,axis.x,axis.y,axis.z);
     m.velocity=new Vec3(v[0],v[1],v[2]);
    }
    m.getPersistentData().putInt("radar_eng_on",i-s.coldTicks());
   }
   double approach=distance(old.subtract(oldTarget),m.pos.subtract(target),Vec3.ZERO);
   if(approach<min){min=approach;at=i;}
   if(SeekerGLimit.overshot(m)){FlightPublisher.hold(m);}
   else{
    // Both versions execute their original runtime update. No short-circuit phase override.
    boolean due=baseline?MissileGuidanceSystem.baselineSchedule(m,target,true,64):MissileGuidanceSystem.schedule(m,target,true,64);
    if(due){MissileGuidanceSystem.motion(m,target,s.targetVel());steers++;}
   }
   MissileSeekerRuntime rt=MissileSeekerRuntime.get(m.getUUID());terminal|=rt.phase==SeekerPhase.TERMINAL;
   if(SeekerGLimit.overshot(m)&&mark==0)mark=i;
   if(i==88)speed88=m.velocity.length()*20;
   if(i==128)range128=m.pos.distanceTo(target);
  }
  return new Result(min,at,mark,steers,speed88,range128,terminal);
 }
 static void compare(Scene s){
  Result fixed=run(s,false);
  System.out.printf("%s %-22s closest=%.4fm tick=%d overshoot=%d commands=%d speed88=%.2fm/s range128=%.2fm terminal=%s%n",MissileGuidanceSystem.BASELINE_ONLY?"OLD-ENTRY":"CANDIDATE",s.name(),fixed.min(),fixed.closestTick(),fixed.marked(),fixed.steers(),fixed.speed88(),fixed.range128(),fixed.terminal());
  require(fixed.min()<5.0,s.name()+": production command path must enter existing 5 m neighbourhood, got "+fixed.min());
  require(fixed.terminal(),s.name()+": real runtime must reach TERMINAL (not be left at BOOST)");
  if(MissileGuidanceSystem.HAS_BASELINE){
   Result before=run(s,true);
   System.out.printf("BASELINE  %-22s closest=%.4fm tick=%d overshoot=%d commands=%d speed88=%.2fm/s range128=%.2fm terminal=%s%n",s.name(),before.min(),before.closestTick(),before.marked(),before.steers(),before.speed88(),before.range128(),before.terminal());
   require(before.min()>5.0,s.name()+": previous production schedule must fail the identical 5 m requirement, got "+before.min());
   require(before.marked()>0,s.name()+": baseline passes and clears its target");
   require(fixed.min()<before.min()/5,s.name()+": correction must improve actual trajectory, not only call count");
  }
 }
 static Scene analytic(String name,double height,Vec3 vt){return new Scene(name,new Vec3(0,400,0),new Vec3(5,0,0),new Vec3(1,0,0),new Vec3(1800,height,0),vt,10);}
 static void gates(){
  Scene s=analytic("gate",600,Vec3.ZERO);
  for(AamKind kind:AamKind.values()){
   Entity m=missile(s);m.tickCount=31;m.world.tick=31;kind.tag(m);
   MissileSeekerRuntime rt=MissileSeekerRuntime.get(m.getUUID());rt.age=40;rt.lastSteerGameTime=30;rt.phase=SeekerPhase.MIDCOURSE;
   boolean allowed=MissileGuidanceSystem.schedule(m,s.target(),true,64);
   boolean expected=kind==AamKind.SARH_FOX1||kind==AamKind.ARH_FOX3_MED||kind==AamKind.ARH_FOX3_MED_2||kind==AamKind.ARH_FOX3_FAR;
   require(allowed==expected,"continuous eligibility for "+kind);
   require(rt.age==41&&rt.phase==SeekerPhase.MIDCOURSE,"schedule still updates phase and age for "+kind);
  }
  for(String guard:new String[]{"unmanaged_rf","fixture_fleet","test_managed","cold","dud","terminal_budget"}){
   Entity m=missile(s);m.tickCount=31;m.world.tick=31;
   MissileSeekerRuntime rt=MissileSeekerRuntime.get(m.getUUID());rt.age=40;rt.lastSteerGameTime=30;rt.phase=SeekerPhase.MIDCOURSE;
   if(guard.equals("cold"))m.tickCount=5;
   else if(guard.equals("dud"))m.getPersistentData().putBoolean(AamDropSafe.NBT_DUD,true);
   else if(guard.equals("terminal_budget")){
    rt.phase=SeekerPhase.TERMINAL;
    while((m.world.tick+m.getUUID().getLeastSignificantBits())%3==0)m.world.tick++;
   }else m.getPersistentData().putBoolean(guard,true);
   boolean due=MissileGuidanceSystem.schedule(m,s.target(),!guard.equals("unmanaged_rf"),guard.equals("terminal_budget")?0:64);
   require(!due,"actual schedule preserves "+guard);
  }
  Entity m=missile(s);m.tickCount=5;m.world.tick=5;Vec3 initial=m.velocity;
  MissileGuidanceSystem.motion(m,s.target(),Vec3.ZERO);
  require(m.velocity.distanceTo(initial)<1e-12,"actual motion guard leaves cold launch unpowered");
  m=missile(s);m.tickCount=31;m.world.tick=31;m.getPersistentData().putBoolean(AamDropSafe.NBT_DUD,true);initial=m.velocity;
  MissileGuidanceSystem.motion(m,s.target(),Vec3.ZERO);
  require(m.velocity.distanceTo(initial)<1e-12,"actual motion guard leaves dud unpowered");
  m=missile(s);m.tickCount=31;m.world.tick=31;SeekerGLimit.markOvershoot(m);
  MissileGuidanceSystem.motion(m,s.target(),Vec3.ZERO);
  require(m.getPersistentData().getLong("target_ship")==0&&SeekerGLimit.overshot(m),"actual overshoot cannot regain target through continuous motion");
  for(String state:new String[]{"no_observation","LOST"}){
   m=missile(s);m.tickCount=31;m.world.tick=31;
   MissileSeekerRuntime rt=MissileSeekerRuntime.get(m.getUUID());rt.age=40;rt.lastSteerGameTime=30;
   boolean due=MissileGuidanceSystem.guardedTick(m,s.target(),!state.equals("no_observation"),state.equals("LOST")?AamSeekerOutcome.LOST:AamSeekerOutcome.OK);
   require(!due&&rt.age==40,"actual "+state+" return precedes schedule and continuous-control qualification");
   require(rt.phase==(state.equals("LOST")?SeekerPhase.LOST:SeekerPhase.LOST_MEMORY),"actual "+state+" updates existing loss state");
   if(state.equals("LOST"))require(m.getPersistentData().getLong("target_ship")==0,"actual LOST clears target");
  }
 }
 public static void main(String[] args){
  FlightCore.setEnabled(true);
  compare(analytic("analytic_level",400,Vec3.ZERO));
  compare(analytic("analytic_above",600,Vec3.ZERO));
  compare(analytic("analytic_crossing",500,new Vec3(0,0,40)));
  int n=0;
  for(Vec3 shift:new Vec3[]{Vec3.ZERO,new Vec3(20,0,0),new Vec3(-20,0,0),new Vec3(0,8,0),new Vec3(0,-8,0),new Vec3(0,0,20),new Vec3(0,0,-20)}){
   compare(new Scene("near_log_offset_"+(n++),LOG_START,LOG_VEL,LOG_BORE,NEAR_TARGET.add(shift),Vec3.ZERO,10));
  }
  gates();
  System.out.println(checks+" PASS: actual RF schedule/PN/G/publisher/kernel; world and observations substituted; no Forge or exact-shot claim");
 }
}
