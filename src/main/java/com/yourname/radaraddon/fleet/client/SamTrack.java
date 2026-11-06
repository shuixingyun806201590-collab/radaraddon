package com.yourname.radaraddon.fleet.client;

import com.google.gson.*;

/** BBModel signs and units are converted once by the importer. */
public final class SamTrack {
 private final float[][] keys;
 public SamTrack(JsonArray a){keys=new float[a.size()][4];for(int i=0;i<keys.length;i++)for(int j=0;j<4;j++)keys[i][j]=a.get(i).getAsJsonArray().get(j).getAsFloat();}
 public float sample(float time,int axis,float fallback){
  if(keys.length==0)return fallback;
  if(time<=keys[0][0])return keys[0][axis+1];
  for(int i=1;i<keys.length;i++)if(time<=keys[i][0]){
   float[] a=keys[i-1],b=keys[i];float f=(time-a[0])/Math.max(.00001f,b[0]-a[0]);return a[axis+1]+(b[axis+1]-a[axis+1])*f;
  }
  return keys[keys.length-1][axis+1];
 }
 /** Soldier path (PL-016 S8): no keys at all on this track. */
 public boolean empty(){return keys.length==0;}
 /**
  * Soldier path (PL-016 S8 render cost): the three axes at once with one binary search - the same values sample() gives axis by
  * axis with its linear scan (keys are in time order). out[0..2].
  */
 public void sample3(float time,float fallback,float[] out){
  if(keys.length==0){out[0]=out[1]=out[2]=fallback;return;}
  int n=keys.length;
  if(time<=keys[0][0]){out[0]=keys[0][1];out[1]=keys[0][2];out[2]=keys[0][3];return;}
  if(time>keys[n-1][0]){out[0]=keys[n-1][1];out[1]=keys[n-1][2];out[2]=keys[n-1][3];return;}
  int lo=1,hi=n-1;
  while(lo<hi){int m=(lo+hi)>>>1;if(time<=keys[m][0])hi=m;else lo=m+1;}
  float[] a=keys[lo-1],b=keys[lo];float f=(time-a[0])/Math.max(.00001f,b[0]-a[0]);
  out[0]=a[1]+(b[1]-a[1])*f;out[1]=a[2]+(b[2]-a[2])*f;out[2]=a[3]+(b[3]-a[3])*f;
 }
}
