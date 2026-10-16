package com.yourname.radaraddon.fleet;

import java.util.UUID;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.Level;

/** One continuous client presentation for the entire train, independent of inventory packets. */
public final class MineRailVisualState {
 private long cycle=Long.MIN_VALUE,stamp;
 private int[] stations=new int[0];
 private int feed,phase,releasedId=-1;
 private UUID releasedUuid;
 private float age;
 private double lastSample=Double.NaN;
 private boolean running,finished,released;

 public void receive(long cycle,int[] stations,int feed,int phase,long stamp,boolean complete,
                     int releasedId,UUID releasedUuid,Level level){
  if(phase<0&&!complete){running=false;return;}
  if(this.cycle!=cycle){
   this.cycle=cycle;this.stations=stations.clone();this.feed=feed;
   // A newly tracked idle rail must not replay a historical deployment.
   running=phase>=0&&stations.length>0;released=false;age=Math.max(0,phase);
   lastSample=level==null?Double.NaN:level.getGameTime();
  }
  this.phase=phase;this.stamp=stamp;finished=complete;
  this.releasedId=releasedId;this.releasedUuid=releasedUuid;
 }
 public boolean active(Level level,float partial){
  if(!running)return false;
  double now=level.getGameTime()+partial;
  double dt=Double.isNaN(lastSample)?0:Math.max(0,now-lastSample);lastSample=now;
  float end=feed+MineRailRules.END;
  float target=finished?end:Math.min(end,phase+Mth.clamp((float)(now-stamp),0,2));
  // Never rewind on a late packet; ease small clock corrections instead of resetting each tick.
  age+=Math.min(Math.max(0,target-age),(float)dt*Mth.clamp(1+(target-age-1)*.12f,.75f,1.25f));
  Entity entity=releasedId<0?null:level.getEntity(releasedId);
  if(entity!=null&&entity.getUUID().equals(releasedUuid))released=true;
  if(finished&&age>=end-.001f){running=false;return false;}
  return true;
 }
 public float age(){return age;}
 public int feedTicks(){return feed;}
 public int size(){return stations.length;}
 public boolean visible(int rank){
  // Keep the outgoing cart until its entity exists. Late tracking must not leave a ghost cart.
  return rank!=0||(!released&&age<feed+MineRailRules.SPAWN+6);
 }
 public float travel(int rank){
  float feedProgress=feed==0?1:MineRailRules.smooth(age/feed);
  float station=Mth.lerp(feedProgress,stations[rank],rank);
  float mainAge=age-feed;
  return -station+(rank==0?MineRailRules.departure(mainAge):MineRailRules.advance(mainAge));
 }
}
