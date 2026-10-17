package com.yourname.radaraddon.client;

import java.util.UUID;
import net.minecraft.world.phys.Vec3;

/** Bounded world-space exhaust history. A disconnected sample never bridges a teleport or motor restart. */
public final class MissileFarTrailTrack {
 public static final int CAP=64;
 public static final double LIFE=80;
 public final UUID id;
 public final Vec3[] position=new Vec3[CAP];
 public final double[] time=new double[CAP];
 public final boolean[] joined=new boolean[CAP];
 public int head,count;
 public boolean powered;
 public long receivedTick,lastServerTick=Long.MIN_VALUE;
 public MissileFarTrailTrack(UUID id){this.id=id;}
 public int prev(int age){return Math.floorMod(head-1-age,CAP);}
 public Vec3 last(){return count==0?Vec3.ZERO:position[prev(0)];}
 public void push(double x,double y,double z,boolean on,long serverTick,long tick){
  if(serverTick<=lastServerTick)return;
  Vec3 p=new Vec3(x,y,z);
  boolean link=count>0&&powered&&on&&serverTick-lastServerTick<=8&&tick-receivedTick<=10
      &&last().distanceToSqr(p)<512*512;
  lastServerTick=serverTick;receivedTick=tick;powered=on;
  // A motor-off hint stops emission, not the already deposited smoke.
  if(!on)return;
  position[head]=p;time[head]=tick;joined[head]=link;
  head=(head+1)%CAP;count=Math.min(CAP,count+1);
 }
 public boolean expired(long tick){return count==0?tick-receivedTick>10:tick-time[prev(0)]>LIFE+4;}
 /** Two-tick visual delay hides the network staircase without unbounded prediction. */
 public Vec3 smoothHead(double now){
  if(count<2||!joined[prev(0)])return last();
  int a=prev(1),b=prev(0);double dt=time[b]-time[a];
  double u=dt<=0?1:Math.max(0,Math.min(1,(now-2-time[a])/dt));
  return position[a].lerp(position[b],u);
 }
 public Vec3 drifted(int age,double now){
  int i=prev(age);double t=Math.max(0,now-time[i]);
  Vec3 p=age==0?smoothHead(now):position[i];
  double phase=(id.getLeastSignificantBits()&65535)*.001+time[i]*.09;
  double spread=Math.min(1,t/30)*Math.min(1.2,t*.018);
  return p.add(t*.009+Math.sin(phase+t*.035)*spread,t*.012,
      t*.004+Math.cos(phase*.71+t*.027)*spread);
 }
}
