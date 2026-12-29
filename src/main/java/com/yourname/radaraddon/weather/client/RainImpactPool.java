package com.yourname.radaraddon.weather.client;

import com.yourname.radaraddon.weather.PrecipitationLayout;
import java.nio.FloatBuffer;
import java.util.Arrays;

/** Fixed-capacity visual events, no entities, per-drop objects or unbounded pending work. */
public final class RainImpactPool {
 public static final int WATER=1,GROUND=2,DECK=3;
 private final double[] x=new double[PrecipitationLayout.IMPACTS],z=new double[PrecipitationLayout.IMPACTS];
 private final float[] y=new float[PrecipitationLayout.IMPACTS],amount=new float[PrecipitationLayout.IMPACTS],seed=new float[PrecipitationLayout.IMPACTS];
 private final int[] kind=new int[PrecipitationLayout.IMPACTS],life=new int[PrecipitationLayout.IMPACTS];
 private final long[] born=new long[PrecipitationLayout.IMPACTS];
 private int cursor,count;
 private long splashes;
 public int count(){return count;}
 public void clear(){Arrays.fill(kind,0);count=cursor=0;splashes=0;}
 public void add(double px,double py,double pz,int type,float strength,int random,long tick){
  if(type!=WATER&&type!=GROUND&&type!=DECK||!(strength>0))return;
  int i=cursor;cursor=(cursor+1)%kind.length;if(kind[i]==0)count++;
  x[i]=px;y[i]=(float)py;z[i]=pz;kind[i]=type;amount[i]=Math.min(1,strength);
  boolean spray=type!=WATER&&amount[i]>.53f;
  if(spray)splashes++;
  // Reuse the paired foam slot for drifting spray after the first beads
  // land. No additional records or quads, even when all 256 events are live.
  born[i]=tick;life[i]=type==WATER?16:spray?10:8;seed[i]=(random&65535)/65536f;
 }
 public boolean expire(long tick){
  boolean changed=false;
  for(int i=0;i<kind.length;i++)if(kind[i]!=0&&(tick<born[i]||tick-born[i]>=life[i])){kind[i]=0;count--;changed=true;}
  return changed;
 }
 /** Positions are relative to the integer grid, so turning/moving the camera does not move impacts. */
 public void append(FloatBuffer out,int originX,int originZ){
  for(int i=0;i<kind.length;i++){
   if(kind[i]==0){for(int k=0;k<8;k++)out.put(0);continue;}
   out.put((float)(x[i]-originX*4.0)).put(y[i]).put((float)(z[i]-originZ*4.0)).put(kind[i]);
   out.put(Math.floorMod(born[i],4096)).put(amount[i]).put(seed[i]).put(life[i]);
  }
 }
}
