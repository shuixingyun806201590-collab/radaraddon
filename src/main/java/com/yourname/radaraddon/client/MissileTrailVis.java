package com.yourname.radaraddon.client;

import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.particle.TextureSheetParticle;

/** Compatibility hook for the deployed particle constructors; distant visibility belongs to the ribbon. */
public final class MissileTrailVis {
 private MissileTrailVis(){}
 // Nearby Bread particles can be delivered before the matching nozzle sample.
 // Keep only a short bounded set of exhaust candidates, never arbitrary world particles.
 private static final int CAP=192;
 private static final TextureSheetParticle[] RECENT=new TextureSheetParticle[CAP];
 private static final double[] X=new double[CAP],Y=new double[CAP],Z=new double[CAP];
 private static final long[] BORN=new long[CAP];
 private static int next,count;
 private static ClientLevel world;

 static void clear(){
  java.util.Arrays.fill(RECENT,null);
  next=count=0;
  world=null;
 }
 static void expire(long now){
  if(count==0)return;
  for(int i=0;i<CAP;i++)if(RECENT[i]!=null && now-BORN[i]>4){RECENT[i]=null;count--;}
 }
 static void cover(ClientLevel level,MissileFarTrailTrack t){
  if(count==0||level!=world||!t.powered||t.count<2||!t.joined[t.prev(0)])return;
  var a=t.last();
  var b=t.position[t.prev(1)];
  double dx=b.x-a.x,dy=b.y-a.y,dz=b.z-a.z;
  double len=dx*dx+dy*dy+dz*dz;
  if(len<.0025)return;
  for(int i=0;i<CAP;i++){
   var particle=RECENT[i];
   if(particle==null||t.receivedTick-BORN[i]>4)continue;
   double x=X[i]-a.x,y=Y[i]-a.y,z=Z[i]-a.z;
   double u=MissileTrailStyle.clamp((x*dx+y*dy+z*dz)/len);
   x-=dx*u;y-=dy*u;z-=dz*u;
   if(x*x+y*y+z*z<.36){
    particle.remove();
    RECENT[i]=null;count--;
   }
  }
 }
 public static void scale(TextureSheetParticle particle,ClientLevel level,double x,double y,double z){
  if(particle==null||level==null)return;
  var mc=Minecraft.getInstance();if(mc.level!=level)return;
  if(world!=level){clear();world=level;}
  if(RECENT[next]==null)count++;
  RECENT[next]=particle;X[next]=x;Y[next]=y;Z[next]=z;
  BORN[next]=level.getGameTime();
  next=(next+1)%CAP;
  double d=Math.sqrt(mc.gameRenderer.getMainCamera().getPosition().distanceToSqr(x,y,z));
  particle.scale((float)(1+.65*Math.max(0,Math.min(1,(d-80)/600))));
 }
}
