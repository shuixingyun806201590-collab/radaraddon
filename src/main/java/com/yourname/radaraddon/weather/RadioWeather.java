package com.yourname.radaraddon.weather;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.phys.Vec3;

/** Only the zone radio sight rule, independent of the optional weather renderer. */
public final class RadioWeather {
    private RadioWeather(){}
    private static final ThreadLocal<WeatherSample> POINT=ThreadLocal.withInitial(WeatherSample::new);
    private static double rain(WeatherSample s,double y){
        double top=RegionalWeatherField.precipitationTop(s);
        return s.rain*(1-RegionalWeatherField.smooth(top-140,top,y));
    }
    private static double fog(WeatherSample s,double y,double sea){
        return s.lowMist*(1-RegionalWeatherField.smooth(sea+14,sea+104,y));
    }
    private static double cloud(WeatherSample s,double y){
        double above=y-s.cloudBase;
        return RegionalWeatherField.smooth(0,135,above)*(1-RegionalWeatherField.smooth(470+s.storm*1940,790+s.storm*2180,above))
                *Math.max(s.storm,RegionalWeatherField.smooth(.52,.84,s.coverage));
    }
    private static double extinction(WeatherSample s,double y,double sea){
        return rain(s,y)*(.00045+.0005*s.storm)+fog(s,y,sea)*.0015+cloud(s,y)*.003;
    }
    public static double depth(ServerLevel l,Vec3 a,Vec3 b){
        double length=a.distanceTo(b);
        if(length<1 || Math.min(a.y,b.y)>3400)return 1;
        int steps=Math.max(1,Math.min(16,(int)Math.ceil(length/360)));
        WeatherSample s=POINT.get();
        double optical=0;
        for(int i=0;i<steps;i++){
            double f=(i+.5)/steps,y=a.y+(b.y-a.y)*f;
            RegionalWeatherAccess.sample(l,0,a.x+(b.x-a.x)*f,a.z+(b.z-a.z)*f,s);
            optical+=extinction(s,y,l.getSeaLevel());
        }
        return Math.exp(-length*optical/steps);
    }
}
