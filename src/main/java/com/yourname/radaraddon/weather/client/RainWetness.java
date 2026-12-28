package com.yourname.radaraddon.weather.client;

/**
 * Surface water has a longer time constant than airborne rain. Integrate the
 * same regional input as Level.getRainLevel (Iris rainStrength / wetness),
 * without feeding the residual wetness back into rain, sound or server rules.
 */
final class RainWetness {
    private float wet;
    private double lastX, lastZ;
    private boolean positioned;

    void reset() {
        positioned = false;
        wet = 0;
    }

    void tick(double x, double z, float rain) {
        double dx = x - lastX, dz = z - lastZ;
        if (positioned && dx*dx + dz*dz > 128*128) wet = 0;
        positioned = true;
        lastX = x;
        lastZ = z;
        float target = Float.isFinite(rain) ? Math.max(0, Math.min(1, rain)) : 0;
        // Half response ~1.2 s to saturate, ~17 s to dry. No frame-rate dependence.
        wet += (target - wet) * (target > wet ? .028f : .002f);
        if (target == 0 && wet < .001f) wet = 0;
    }

    float value() { return wet; }
}
