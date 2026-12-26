package com.yourname.radaraddon.weather;

/** Deterministic cloud-base forks and intracloud lightning; visual geometry never creates a world strike. */
public final class StormFlashField {
 public static final int LIMIT=4,CELL=6000,PERIOD=240;
 private StormFlashField(){}
 private static long mix(long n){n=(n^(n>>>30))*0xbf58476d1ce4e5b9L;n=(n^(n>>>27))*0x94d049bb133111ebL;return n^(n>>>31);}
 public static int fill(long tick,double eyeX,double eyeZ,StormFlash[] out,WeatherSample weather){
  int centreX=(int)Math.floor(eyeX/CELL),centreZ=(int)Math.floor(eyeZ/CELL),count=0;
  long bucket=Math.floorDiv(tick,PERIOD);int phase=Math.floorMod(tick,PERIOD);
  for(int z=centreZ-3;z<=centreZ+3;z++)for(int x=centreX-3;x<=centreX+3;x++)for(int old=0;old<2;old++){
   long seed=mix(x*0x9e3779b97f4a7c15L+z*0x632be59bd9b4e019L+(bucket-old));
   int offset=(int)Math.floorMod(seed,PERIOD),age=phase-offset+old*PERIOD;
   if(age<0||age>=18||tick<Long.MIN_VALUE+age)continue;
   double px=(double)x*CELL+((seed>>>16)&65535)*(CELL/65536.),pz=(double)z*CELL+((seed>>>32)&65535)*(CELL/65536.);
   double dx=px-eyeX,dz=pz-eyeZ,d2=dx*dx+dz*dz;if(d2>14000.*14000)continue;
   RegionalWeatherField.sample(tick-age,0,px,pz,weather);if(weather.storm<.86||weather.rain<.70)continue;
   int slot=count;
   if(count==LIMIT){slot=0;for(int i=1;i<LIMIT;i++)if(out[i].distanceSquared>out[slot].distanceSquared)slot=i;if(d2>=out[slot].distanceSquared)continue;}else count++;
   StormFlash flash=out[slot];flash.cellX=x;flash.cellZ=z;flash.born=tick-age;flash.x=px;flash.z=pz;
   if(((seed>>>8)&3)!=0){
    // The old 1300..2300m-only sources were buried inside opaque storm clouds from below.
    // Most forks emerge through the actual cloud base; scene/DH depth clips real terrain.
    flash.y=weather.cloudBase+120+weather.humidity*120;
    flash.span=(float)(flash.y-Math.max(-32,weather.cloudBase-260));
   }else{flash.y=1300+weather.variation*1000;flash.span=(float)(350+weather.humidity*450);}
   flash.seed=(int)(seed&65535);flash.distanceSquared=d2;
  }
  return count;
 }
}
