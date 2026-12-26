package com.yourname.radaraddon.weather;

/** One sample per calling thread. No Level, chunk, or position references. */
final class RainColumn {
    final WeatherSample value = new WeatherSample();
    boolean valid;
    private long tick;
    private int x, z;

    WeatherSample base(long now, int blockX, int blockZ) {
        if (!valid || now != tick || blockX != x || blockZ != z) {
            RegionalWeatherField.sample(now, 0, blockX, blockZ, value);
            tick = now;
            x = blockX;
            z = blockZ;
            valid = true;
        }
        return value;
    }
}
