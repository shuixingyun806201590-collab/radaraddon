package com.yourname.radaraddon.weather;

/** Integer world-cell hashing stays stable during high speed flight and at world borders. */
public final class PrecipitationLayout {
 public static final int SIDE=16,CELL=4,COUNT=SIDE*SIDE,RAIN_LAYERS=8,RAIN_INSTANCES=COUNT*RAIN_LAYERS;
 public static final int IMPACTS=128,STREAM_FLOATS=COUNT*4+IMPACTS*8,MAX_INSTANCES=RAIN_INSTANCES+IMPACTS;
 private PrecipitationLayout(){}
 public static int hash(int x,int z){int v=x*1973+z*9277+89173;v=(v^(v>>>16))*0x85ebca6b;return v^(v>>>13);}
 public static double x(int cellX,int cellZ){return (double)cellX*CELL+.5+(hash(cellX,cellZ)&1023)*(3./1024);}
 public static double z(int cellX,int cellZ){return (double)cellZ*CELL+.5+((hash(cellX,cellZ)>>>10)&1023)*(3./1024);}
 public static int slot(int cellX,int cellZ){return Math.floorMod(cellX,SIDE)+Math.floorMod(cellZ,SIDE)*SIDE;}
 public static float fallPhase(long tick,double partial,boolean snow){
  long period=9600;int rate=snow?18:225;
  double v=(Math.floorMod(tick,period)*rate%period+partial*rate)/period;
  return (float)(v-Math.floor(v));
 }
 /** Low integer cycle bits accompany the bounded fractional phase; no world-age float precision loss. */
 public static int fallCycle(long tick,double partial,boolean snow){
  long period=snow?1600:128;
  return (int)(Math.floorDiv(tick,period)*3+(long)Math.floor((Math.floorMod(tick,period)*3+partial*3)/period));
 }
}
