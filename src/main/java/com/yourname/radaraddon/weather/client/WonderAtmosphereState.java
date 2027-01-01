package com.yourname.radaraddon.weather.client;

import com.yourname.radaraddon.worldgen.continent.WonderLandmark;
import static com.yourname.radaraddon.weather.RegionalWeatherField.smooth;

/** Client clock only. Persistent discoveries are 64 bits, indexed by authored id. */
final class WonderAtmosphereState {
    private int wetTicks, afterRain, suppression;
    private float mist;

    void reset() { wetTicks = afterRain = suppression = 0; mist = 0; }
    void combat() { suppression = 65; }
    boolean suppressed() { return suppression > 0; }
    float mist() { return mist; }

    void tick(long time, float rain, boolean fired, boolean jumped) {
        if (fired) combat();
        else if (suppression > 0) --suppression;
        if (jumped) { wetTicks = afterRain = 0; mist = 0; }
        if (rain > .01f) {
            wetTicks = Math.min(20,wetTicks + 1);
            afterRain = 0;
        } else {
            if (wetTicks >= 12) afterRain = 3000;
            else if (afterRain > 0) --afterRain;
            wetTicks = 0;
        }
        long day = Math.floorMod(time + 1800,24000) - 1800;
        double sunrise = smooth(-1380,-150,day) * smooth(2260,440,day);
        double lingering = .84 * smooth(0,900,afterRain) * smooth(3000,2860,afterRain);
        double target = Math.max(sunrise,lingering) * smooth(.22,.01,rain);
        mist += .08f*((float)target - mist);
        if (mist < .002f && target == 0) mist = 0;
    }

    static int stride(long frameNanos) { return frameNanos > 16_000_000L ? 2 : 1; }
    static float alpha(double elapsedTicks) {
        return (float)(smooth(0,12,elapsedTicks) * smooth(70,48,elapsedTicks));
    }

    /** Test the outer viewing circle, not its bounding square. One pending title at most. */
    static WonderLandmark entered(WonderLandmark[] sites, double x, double z, long visited) {
        WonderLandmark pick = null;
        double nearest = Double.MAX_VALUE;
        for (WonderLandmark s : sites) {
            if ((visited & 1L << s.id()) != 0) continue;
            double dx = x-s.x(), dz = z-s.z(), r = s.radius() + 450;
            double d = dx*dx + dz*dz;
            if (d < nearest && d <= r*r) { nearest=d; pick=s; }
        }
        return pick;
    }
}
