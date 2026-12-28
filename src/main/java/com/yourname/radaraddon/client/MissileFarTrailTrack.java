package com.yourname.radaraddon.client;

import java.util.UUID;
import net.minecraft.world.phys.Vec3;

/** Bounded world-space exhaust history. A disconnected sample never bridges a teleport or motor restart. */
public final class MissileFarTrailTrack {
 public static final int CAP=128;
 public static final double HOLD=20,FADE=100,LIFE=HOLD+FADE;
 private boolean terminal;
 public final UUID id;
 public final Vec3[] position=new Vec3[CAP];
 public final double[] time=new double[CAP];
 final double[] turbulence=new double[CAP];
 public final boolean[] joined=new boolean[CAP];
 public int head,count;
 public boolean powered;
 public long receivedTick,lastServerTick=Long.MIN_VALUE;
 private long modelFrame = Long.MIN_VALUE;
 private Vec3 modelHead;
 private boolean joinModel;
 public MissileFarTrailTrack(UUID id){this.id=id;}
 public int prev(int age){return Math.floorMod(head-1-age,CAP);}
 public Vec3 last(){return count==0?Vec3.ZERO:position[prev(0)];}
 public void noteHead(long frame, Vec3 at) {
  if (!powered || count < 2 || !joined[prev(0)]) return;
  double step = last().distanceTo(position[prev(1)]);
  double limit = Math.min(384, Math.max(8, step * 4));
  joinModel = last().distanceToSqr(at) <= limit * limit;
  modelFrame = frame;
  modelHead = at;
 }
 public Vec3 modelHead(long frame, double now) {
  return joinModel ? flameHead(frame, now) : null;
 }
 public Vec3 flameHead(long frame, double now) {
  return frame == modelFrame && powered && count >= 2 && joined[prev(0)]
      && now >= receivedTick && now - receivedTick < 6 ? modelHead : null;
 }
 // A time-sync packet can advance both clocks between consecutive nozzle
 // samples on a slow client. Only repair a short missing link when the new
 // displacement still looks like one ordinary step of the same powered run.
 private boolean followsRun(Vec3 p,long serverTick,long tick){
  long gap=serverTick-lastServerTick,local=tick-receivedTick;
  if(gap<=8&&local<=10)return true;
  if(gap>60||local>60||local<0||count<2||!joined[prev(0)])return false;
  Vec3 a=position[prev(1)],b=last();
  double dx=b.x-a.x,dy=b.y-a.y,dz=b.z-a.z;
  double ux=p.x-b.x,uy=p.y-b.y,uz=p.z-b.z;
  double step=dx*dx+dy*dy+dz*dz,next=ux*ux+uy*uy+uz*uz;
  double forward=dx*ux+dy*uy+dz*uz;
  return step>.0025&&next<=Math.min(128*128,step*3.24)&&forward>0&&forward*forward>=.49*step*next;
 }
 public void push(double x,double y,double z,boolean on,long serverTick,long tick){
  if(terminal||serverTick<=lastServerTick)return;
  Vec3 p=new Vec3(x,y,z);
  boolean link=count>0&&powered&&on&&last().distanceToSqr(p)<512*512&&followsRun(p,serverTick,tick);
  lastServerTick=serverTick;receivedTick=tick;powered=on;
  // A motor-off hint stops emission, not the already deposited smoke.
  if(!on)return;
  if(count==CAP)compact(tick);
  position[head]=p;time[head]=tick;joined[head]=link;
  turbulence[head]=MissileTrailStyle.turbulence(tick,id.getLeastSignificantBits());
  head=(head+1)%CAP;count=Math.min(CAP,count+1);
 }
 /** End on the reported impact only when the emitting nozzle is still nearby.
  * No join over a gap, stale packet, engine cutoff or a UUID reused by a generic effect. */
 void impact(double x,double y,double z,long serverTick,long tick){
  if(terminal||!powered||count==0||serverTick<lastServerTick)return;
  Vec3 hit=new Vec3(x,y,z);
  if(!followsRun(hit,serverTick,tick))return;
  double limit=count>1 ? Math.min(384,Math.max(12,4*last().distanceTo(position[prev(1)]))) : 12;
  if(last().distanceToSqr(hit)>limit*limit)return;
  if(last().distanceToSqr(hit)>.0025)push(x,y,z,true,Math.max(serverTick,lastServerTick+1),tick);
  terminal=true;
  powered=false;
 }
 double taper(int age){return terminal ? (age==0?.08:age==1?.65:1) : 1;}
 /** Keep one invisible endpoint for the last join. Even at 20 samples/s the ring
  * covers the entire visible six seconds, so no timestamp resampling is needed. */
 public void compact(long tick){
  while(count>1&&tick-time[prev(count-2)]>LIFE){
   position[prev(count-1)]=null;
   count--;
   joined[prev(count-1)]=false;
  }
 }
 public boolean expired(long tick){return count==0?tick-receivedTick>10:tick-time[prev(0)]>LIFE+4;}
 /** Two-tick visual delay hides the network staircase without unbounded prediction. */
 public Vec3 smoothHead(double now){
  if(count<2||!joined[prev(0)])return last();
  int a=prev(1),b=prev(0);double dt=time[b]-time[a];
  double u=dt<=0?1:Math.max(0,Math.min(1,(now-2-time[a])/dt));
  return position[a].lerp(position[b],u);
 }
 public Vec3 drifted(int age,double now){return drifted(age,now,Vec3.ZERO);}
 Vec3 drifted(int age,double now,Vec3 camera){
  int i=prev(age);double t=Math.max(0,now-time[i]);
  Vec3 p=age==0&&powered?smoothHead(now):position[i];
  double phase=(id.getLeastSignificantBits()&65535)*.001+time[i]*.09;
  double spread=MissileTrailStyle.smooth((t-4)/50)*Math.min(1.15,t*.016);
  // Keep the hot jet attached; let older smoke rise and drift.
  double drift=Math.max(0,t-4);
  return new Vec3(p.x+(drift*.009+Math.sin(phase+t*.035)*spread)-camera.x,
      p.y+drift*.012-camera.y,p.z+(drift*.004+Math.cos(phase*.71+t*.027)*spread)-camera.z);
 }
}
