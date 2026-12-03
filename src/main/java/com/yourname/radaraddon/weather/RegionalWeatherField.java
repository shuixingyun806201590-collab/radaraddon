package com.yourname.radaraddon.weather;

/** Deterministic, bounded regional weather. Precipitation and cloud density share the same field. */
public final class RegionalWeatherField {
    /** Shared visible precipitation floor: light drizzle must also count in local game rules. */
    public static final double PRECIPITATION_THRESHOLD = .01;
    private RegionalWeatherField() {}
    public static double smooth(double lo, double hi, double value) {
        double x = Math.max(0, Math.min(1, (value - lo) / (hi - lo)));
        return x * x * (3 - 2 * x);
    }
    /** Rain forms within the cloud body, including mountain snow and flight through a storm. */
    public static double precipitationTop(WeatherSample weather){return weather.cloudBase+600+weather.storm*1800;}
    public static void sample(long ticks, double partialTick, double x, double z, WeatherSample out) {
        double px = WeatherMotion.phaseX(ticks, partialTick, x, 96000);
        double pz = WeatherMotion.phaseZ(ticks, partialTick, z, 96000);
        // GLSL uses the same float phase and addition before its texture fetch.
        double evolution = (float)(0.17f + WeatherMotion.evolution(ticks, partialTick));
        out.coverage = WeatherNoise.channel(px,pz,evolution,0);
        out.humidity = WeatherNoise.channel(px,pz,evolution,1);
        out.variation = WeatherNoise.channel(px,pz,evolution,2);
        out.storm = smooth(0.62,0.80,out.coverage);
        out.rain = smooth(0.49,0.72,out.coverage) * smooth(0.38,0.66,out.humidity);
        out.lowMist = smooth(0.62,0.82,out.humidity) * (1 - out.storm * 0.7);
        out.cloudBase = 180 + out.variation * 140;
    }
}
