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
}
