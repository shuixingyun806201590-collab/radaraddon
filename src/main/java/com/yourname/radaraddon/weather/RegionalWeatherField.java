package com.yourname.radaraddon.weather;

/** Deterministic, bounded regional weather. Precipitation and cloud density share the same field. */
public final class RegionalWeatherField {
    public static final int WEATHER_PERIOD = 96000;
    public static final int STORM_HORIZONTAL_SCALE = 4;
    public static final int STORM_PERIOD = WEATHER_PERIOD * STORM_HORIZONTAL_SCALE;
    /** Fewer storm fronts; retain the full-strength core and the established horizontal scale. */
    public static final double STORM_FORMATION_START = .74, STORM_FORMATION_FULL = .90;
    /** Shared visible precipitation floor: light drizzle must also count in local game rules. */
    public static final double PRECIPITATION_THRESHOLD = .01;
    // An advected envelope with a short onset and a longer decaying tail.
    // Channel A offsets the pulse between cells without per-storm save data.
    public static double life(double evolution,double seed){
        double t=evolution*3+seed;
        t-=Math.floor(t);
        return smooth(.02,.20,t)*(1-smooth(.38,.96,t));
    }
    public static double front(double x,double z,double evolution){
        double core=WeatherNoise.channel(x,z,evolution,0);
        if(core<.71)return core;
        return core+.09*life(evolution,WeatherNoise.channel(x,z,evolution,3))-.065;
    }
    private RegionalWeatherField() {}
    public static double smooth(double lo, double hi, double value) {
        double x = Math.max(0, Math.min(1, (value - lo) / (hi - lo)));
        return x * x * (3 - 2 * x);
    }
    /** Rain forms within the cloud body, including mountain snow and flight through a storm. */
    public static double precipitationTop(WeatherSample weather){return weather.cloudBase+600+weather.storm*1800;}
    private static double regionalRain(double coverage, double humidity) {
        return smooth(0.49, 0.72, coverage) * smooth(0.38, 0.66, humidity);
    }
    public static void sample(long ticks, double partialTick, double x, double z, WeatherSample out) {
        double px = WeatherMotion.phaseX(ticks, partialTick, x, WEATHER_PERIOD);
        double pz = WeatherMotion.phaseZ(ticks, partialTick, z, WEATHER_PERIOD);
        double stormX = WeatherMotion.phaseX(ticks, partialTick, x, STORM_PERIOD);
        double stormZ = WeatherMotion.phaseZ(ticks, partialTick, z, STORM_PERIOD);
        // GLSL uses the same float phase and addition before its texture fetch.
        double evolution = (float)(0.17f + WeatherMotion.evolution(ticks, partialTick));
        out.coverage = WeatherNoise.channel(px,pz,evolution,0);
        out.humidity = WeatherNoise.channel(px,pz,evolution,1);
        out.variation = WeatherNoise.channel(px,pz,evolution,2);
        double stormCoverage = front(stormX,stormZ,evolution);
        out.storm = smooth(STORM_FORMATION_START, STORM_FORMATION_FULL, stormCoverage);
        // Circulation at the scale of the parent updraft. C1 taper at the
        // periodic cell boundaries keeps neighbouring wind samples continuous.
        out.swirlX=out.swirlZ=0;
        if(out.storm>.01){
            double u=stormX*32-Math.floor(stormX*32)-.5;
            double v=stormZ*32-Math.floor(stormZ*32)-.5;
            double radius=u*u+v*v;
            double speed=out.storm*12*(1-smooth(.035,.25,radius))/Math.sqrt(radius+.0025);
            out.swirlX=(v-.17*u)*speed;
            out.swirlZ=(-u-.17*v)*speed;
        }
        out.rain = regionalRain(out.coverage, out.humidity);
        // The storm contribution is at most out.storm, so many queries need no second humidity sample.
        if (out.storm > out.rain) {
            double stormHumidity = WeatherNoise.channel(stormX, stormZ, evolution, 1);
            out.rain = Math.max(out.rain, out.storm * regionalRain(1, stormHumidity));
        }
        out.lowMist = smooth(0.62,0.82,out.humidity) * (1 - out.storm * 0.7);
        out.cloudBase = 180 + out.variation * 140;
    }
}
