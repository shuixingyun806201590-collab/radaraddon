package com.yourname.radaraddon.dhground.client.cloud;

import com.yourname.radaraddon.weather.WeatherMotion;

/** Compatibility entry for the shared server/client advection; no Minecraft dependencies. */
public final class CloudMotion {
    private CloudMotion() {}
    public static float phaseX(long ticks, double partialTick, double cameraX, int period) {
        return WeatherMotion.phaseX(ticks, partialTick, cameraX, period);
    }
    public static float phaseZ(long ticks, double partialTick, double cameraZ, int period) {
        return WeatherMotion.phaseZ(ticks, partialTick, cameraZ, period);
    }
    public static double deltaSeconds(long ticks, double partialTick, long previousTicks, double previousPartialTick) {
        return WeatherMotion.deltaSeconds(ticks, partialTick, previousTicks, previousPartialTick);
    }
}
