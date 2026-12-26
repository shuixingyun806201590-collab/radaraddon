package com.yourname.radaraddon.weather;

/** Integer world-cell hashing stays stable during high speed flight and at world borders. */
public final class PrecipitationLayout {
 // Two independently wrapped grids. The audio API keeps its original first 256 slots.
 public static final int SIDE=16,CELL=4,FAR_CELL=12,COUNT=SIDE*SIDE,COLUMNS=COUNT*2;
 public static final int RAIN_LAYERS=16,FAR_LAYERS=4,RAIN_INSTANCES=COUNT*(RAIN_LAYERS+FAR_LAYERS);
 public static final int IMPACTS=256,STREAM_FLOATS=COLUMNS*4+IMPACTS*8,MAX_INSTANCES=RAIN_INSTANCES+IMPACTS*2;
 public static final int IMPACT_BUDGET=16;
 public static final double IMPACT_RADIUS=32;
 public static int layers(float amount){
  return amount<=0?0:amount<=.35f?6:amount<=.70f?12:RAIN_LAYERS;
 }
 private PrecipitationLayout(){}
 public static int hash(int x,int z){int v=x*1973+z*9277+89173;v=(v^(v>>>16))*0x85ebca6b;return v^(v>>>13);}
 public static double x(int cellX,int cellZ){return x(cellX,cellZ,CELL);}
 public static double z(int cellX,int cellZ){return z(cellX,cellZ,CELL);}
 public static double x(int cellX,int cellZ,int step){return (double)cellX*step+.5+(hash(cellX,cellZ)&1023)*((step-1.)/1024);}
 public static double z(int cellX,int cellZ,int step){return (double)cellZ*step+.5+((hash(cellX,cellZ)>>>10)&1023)*((step-1.)/1024);}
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
