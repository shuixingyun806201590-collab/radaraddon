package com.yourname.radaraddon.weather;

/** Stateless forecast, units in blocks, seconds and 0..1. No world or chunk reads.
 * Estimates are for gameplay. They are not observations from real stations. */
public final class Atmosphere {
    private Atmosphere(){}
    public static double sat(double x){return Math.max(0,Math.min(1,x));}
    public static double rain(WeatherSample s,double y){
        double top=RegionalWeatherField.precipitationTop(s);
        return s.rain*(1-RegionalWeatherField.smooth(top-140,top,y));
    }
    public static double fog(WeatherSample s,double y,double sea){
        return s.lowMist*(1-RegionalWeatherField.smooth(sea+14,sea+104,y));
    }
    public static double cloud(WeatherSample s,double y){
        double above=y-s.cloudBase;
        return RegionalWeatherField.smooth(0,135,above)*(1-RegionalWeatherField.smooth(470+s.storm*1940,790+s.storm*2180,above))
                *Math.max(s.storm,RegionalWeatherField.smooth(.52,.84,s.coverage));
    }
    public static double extinction(WeatherSample s,double y,double sea){
        return rain(s,y)*(.00045+.0005*s.storm)+fog(s,y,sea)*.0015+cloud(s,y)*.003;
    }
    public static double visibility(WeatherSample s,double y,double sea){
        return 3.0/(.00012+.003*rain(s,y)+.009*fog(s,y,sea)+.018*cloud(s,y));
    }
    public static double pressure(WeatherSample s){return 1027-15*s.coverage-7*s.humidity-26*s.storm;}
    public static double temperature(WeatherSample s,long day,double y,double sea){
        return 15+7*Math.cos((Math.floorMod(day,24000)-8000)*Math.PI/12000)
                +11*(s.variation-.5)-.009*(y-sea)-6*s.rain;
    }
    public static double strength(WeatherSample s){return s.storm*(.35+.65*s.rain);}
    public static double gust(long t,double x,double z){
        return .56*Math.sin(x*.022+z*.013+Math.floorMod(t,160)*Math.PI/80)
              +.44*Math.cos(x*.011-z*.032+Math.floorMod(t,260)*Math.PI/130);
    }
    public static double meanX(long t,double y,WeatherSample s){
        return -WeatherMotion.driftX(t,0)*(1+.6*sat(y/1700))+(s.variation-.5)*6-8*strength(s)+s.swirlX;
    }
    public static double meanZ(long t,double y,WeatherSample s){
        return -WeatherMotion.driftZ(t,0)+sat(y/1600)*5+(s.humidity-.5)*5+s.swirlZ;
    }
    public static double windX(long t,double x,double z,double y,WeatherSample s){
        return meanX(t,y,s)-strength(s)*7*gust(t,x,z);
    }
    public static double windZ(long t,double x,double z,double y,WeatherSample s){
        return meanZ(t,y,s)+strength(s)*13*gust(t,z,-x);
    }
    public static double speed(long t,double x,double z,double y,WeatherSample s){
        return Math.hypot(windX(t,x,z,y,s),windZ(t,x,z,y,s));
    }
    public static double swell(long t,double x,double z,WeatherSample s){
        // Exclude gusts from the long wave component.
        return sat(.034*Math.hypot(WeatherMotion.driftX(t,0),WeatherMotion.driftZ(t,0))
                +.17*s.rain+.60*strength(s));
    }
    public static double memory(long t,double x,double z,WeatherSample s,boolean sea,WeatherSample past){
        double value=sea?swell(t,x,z,s):s.rain;
        for(int i=1;i<=5;i++){
            long when=t-i*1200L;
            RegionalWeatherField.sample(when,0,x,z,past);
            double v=sea?swell(when,x,z,past):past.rain;
            value=Math.max(value,v*(1-i*(sea?.14:.17)));
        }
        return value;
    }
    public static String name(WeatherSample s,long day,double y,double sea){
        double rain=rain(s,y),cold=temperature(s,day,y,sea);
        if(rain>.05 && cold<=0)return rain>.68?"强降雪潜势":"降雪潜势";
        if(s.storm>.86 && rain>.72)return "强雷暴伴冰雹";
        if(s.storm>.65 && rain>.08)return "雷雨";
        if(rain>.75)return "暴雨";
        if(rain>.38)return "中雨";
        if(rain>.01)return "小雨";
        if(fog(s,y,sea)>.53)return "低雾";
        if(s.storm>.58)return "雷云发展";
        return s.coverage>.54?"阴天":s.coverage>.28?"多云":"晴";
    }
}
