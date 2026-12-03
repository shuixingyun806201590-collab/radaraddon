package com.yourname.radaraddon.weather;

/** Caller-owned scratch result. Shared math is mirrored by shaders/cloud/disturbance.glsl. */
public final class WeatherImpulseSample {
    public double densityScale=1, flash;
    public void reset() { densityScale=1; flash=0; }
    public void add(WeatherImpulse impulse, long tick, double partial, double x, double y, double z) {
        double age=impulse.age(tick,partial), radius=impulse.radius();
        if(age<0 || age>=WeatherImpulse.LIFE_TICKS/20.)return;
        double dx=x-impulse.x(),dy=y-impulse.y(),dz=z-impulse.z(),d2=dx*dx+dy*dy+dz*dz;
        if(d2>square(radius+500))return;
        double d=Math.sqrt(d2), fade=1-RegionalWeatherField.smooth(55,90,age);
        double growth=1-Math.exp(-age*0.5), front=Math.min(age*340,radius), width=80+front*.04;
        double ring=Math.exp(-square((d-front)/width))*Math.exp(-Math.max(0,age-radius/340)*.4);
        double clear=(1-RegionalWeatherField.smooth(radius*.6,radius,d))*growth;
        densityScale+=impulse.strength()*fade*(-.7*clear+.4*ring);
        flash+=impulse.strength()*4*Math.exp(-age*2.5)/(1+d2/3000000)
                *(1-RegionalWeatherField.smooth(radius,radius+500,d));
    }
    public void finish() { densityScale=Math.max(.08,Math.min(1.8,densityScale));flash=Math.min(2,flash); }
    private static double square(double x){return x*x;}
}
