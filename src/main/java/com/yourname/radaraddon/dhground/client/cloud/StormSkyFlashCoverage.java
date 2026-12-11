package com.yourname.radaraddon.dhground.client.cloud;

import com.yourname.radaraddon.weather.StormFlash;
import com.yourname.radaraddon.weather.WeatherMotion;
import com.yourname.radaraddon.weather.client.StormThunderCoverage;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;

/**
 * The vanilla sky-flash value changes the whole view's sky and lightmap. Only a
 * nearby flash under the camera's own storm may use that global response. Distant
 * bolts and their spatial cloud scattering remain visible through their shaders.
 * Main render thread; bounded shared coverage query, no chunks or extra resources.
 */
final class StormSkyFlashCoverage {
    private static final double MAX_HORIZONTAL_RANGE_SQUARED = 2000.0 * 2000.0;

    private StormSkyFlashCoverage() {}

    static boolean allows(Level level, long tick, StormFlash flash, Vec3 eye) {
        if (level == null || flash == null || eye == null
                || !Double.isFinite(flash.x) || !Double.isFinite(flash.y) || !Double.isFinite(flash.z)
                || !Double.isFinite(eye.x) || !Double.isFinite(eye.y) || !Double.isFinite(eye.z)) return false;
        double dx = flash.x - eye.x, dz = flash.z - eye.z;
        if (dx * dx + dz * dz > MAX_HORIZONTAL_RANGE_SQUARED) return false;
        double age = WeatherMotion.deltaSeconds(tick, 0, flash.born, 0);
        if (age < 0 || age > 0.9) return false;
        return StormThunderCoverage.allows(level, tick, flash.born, flash.x, flash.z,
                eye.x, eye.y, eye.z);
    }
}
