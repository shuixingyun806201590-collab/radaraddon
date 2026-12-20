package com.yourname.radaraddon.weather;

/** One Lagrangian updraft per 12 km front cell. The centre crosses its
 * periodic seam only when the viewer is beyond the smooth 5.6 km taper. */
public final class StormCell {
    public double x,z,power,turn;
    private final WeatherSample core=new WeatherSample();
    private static double offset(float phase){
        double u=phase*32.;
        return (.5-(u-Math.floor(u)))*12000;
    }
    public void locate(long t,double partial,double px,double pz){
        int span=RegionalWeatherField.STORM_PERIOD;
        double dx=offset(WeatherMotion.phaseX(t,partial,px,span));
        double dz=offset(WeatherMotion.phaseZ(t,partial,pz,span));
        x=px+dx;z=pz+dz;
        RegionalWeatherField.sample(t,partial,x,z,core);
        double a=WeatherMotion.evolution(t,partial);
        double pulse=a*6+core.variation;
        double age=pulse-Math.floor(pulse);
        power=RegionalWeatherField.smooth(.63,.98,core.storm)*RegionalWeatherField.smooth(.48,.91,core.rain)
                *RegionalWeatherField.smooth(.15,.45,age)*(1-RegionalWeatherField.smooth(.54,.92,age));
        turn=(Math.floorMod(t,240L)+partial)*Math.PI/120;
    }
    public double local(double px,double pz){
        return power*(1-RegionalWeatherField.smooth(70,600,Math.hypot(x-px,z-pz)));
    }
}
