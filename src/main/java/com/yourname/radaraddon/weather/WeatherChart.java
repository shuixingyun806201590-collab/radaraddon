package com.yourname.radaraddon.weather;

/** North-up horizontal chart. RGB palette is also used by the offline chart probe. */
public final class WeatherChart {
    public static final int SIZE=96;
    public static final String[] LAYERS={"降水","雷暴","风速","云底","能见度","风浪"};
    public static final int[] TIMES={0,5,15,30};
    public static final int[] SCALE={0x0a1d27,0x154656,0x167f95,0x38c6ae,0xbddb70,0xfac35c,0xff704b,0xd74377,0xf3ccff};
    private WeatherChart(){}
    public static double intensity(int layer,WeatherSample s,long t,double x,double z,double y,int sea){
        return Atmosphere.sat(switch(layer){
            case 1 -> s.storm;
            case 2 -> Math.hypot(Atmosphere.meanX(t,y,s),Atmosphere.meanZ(t,y,s))/30;
            case 3 -> s.coverage<.22?0:(345-s.cloudBase)/170;
            case 4 -> 1-Math.sqrt(Atmosphere.visibility(s,y,sea)/25000);
            case 5 -> Atmosphere.swell(t,x,z,s);
            default -> Atmosphere.rain(s,y);
        });
    }
    public static int color(double v){
        double s=Atmosphere.sat(v)*(SCALE.length-1);
        int i=Math.min((int)s,SCALE.length-2),a=SCALE[i],b=SCALE[i+1],rgb=0;
        for(int shift=0;shift<=16;shift+=8){
            int start=(a>>shift)&255,end=(b>>shift)&255;
            rgb|=(int)Math.round(start+(end-start)*(s-i))<<shift;
        }
        return rgb;
    }
    public static int hazard(WeatherSample s){
        return s.storm>.65 && s.rain>.4?2:s.rain>.8?1:0;
    }
}
