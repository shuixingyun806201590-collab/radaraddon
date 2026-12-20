package com.yourname.radaraddon.dhground.client.cloud;

import com.yourname.radaraddon.weather.RegionalWeatherField;
import com.yourname.radaraddon.weather.WeatherMotion;
import com.yourname.radaraddon.weather.WeatherNoise;
import com.yourname.radaraddon.weather.WeatherSample;

/**
 * Main-client-thread sound gate using the renderer's actual immutable shape volume.
 * Only the storm plume and anvil from cloud_forms.glsl count: a broad weather front alone
 * is not a cloud overhead. No chunk reads, extra resource reads or GPU readbacks.
 */
public final class StormCloudFootprint {
    private static final int SIDE = 128, BYTES = SIDE * SIDE * SIDE * 4;
    private static final int VERTICAL_STEPS = 96, BOUNDARY_STEPS = 6;
    // The visual marcher accepts .002. A stronger witness keeps tenuous edges silent.
    private static final double CLOUD_WITNESS = .01;
    // RGBA8 filtering may round each of three interpolation stages, depending on the GPU.
    // Bound both full-precision and quantized filtering instead of assuming either driver.
    private static final double FILTER_ERROR = 3.0 / 255.0;
    private static final WeatherSample WEATHER = new WeatherSample();
    private static byte[] shape;
    private static boolean cached, cachedResult;
    private static long cachedTick, cachedX, cachedY, cachedZ;
    private static long columnTick;
    private static double storm, base, bodyX, bodyZ, detailX, detailZ;
    private static double coverLow, coverHigh, growthLow, growthHigh;
    private static double sampledBody, sampledCells, maximumDensity;

    private StormCloudFootprint() {}

    /** Takes a read-only reference to the exact bytes already uploaded by CumulusRenderer. */
    static void install(byte[] data) {
        if (data == null || data.length != BYTES) throw new IllegalArgumentException("Invalid storm shape volume");
        shape = data;
        cached = false;
    }

    static void clear() {
        shape = null;
        cached = false;
    }

    /**
     * A positive result requires a real occupied column and an eye below its lowest
     * witnessed cloud boundary. Repeated voices at the same tick/eye reuse the result.
     * Thin columns missed by the bounded vertical scan stay silent, never invent rain.
     */
    public static boolean belowCloud(long tick, double x, double y, double z) {
        if (shape == null || !Double.isFinite(x) || !Double.isFinite(y) || !Double.isFinite(z)) return false;
        long xb = Double.doubleToLongBits(x), yb = Double.doubleToLongBits(y), zb = Double.doubleToLongBits(z);
        if (cached && cachedTick == tick && cachedX == xb && cachedY == yb && cachedZ == zb) return cachedResult;
        cached = true; cachedTick = tick; cachedX = xb; cachedY = yb; cachedZ = zb;
        cachedResult = false;
        prepare(tick, x, z);
        if (storm <= .001 || y >= base + 2800.0) return false;
        // In particular, do not mistake a listener inside a cloud for one below it.
        density(y);
        if (maximumDensity > .002) return false;
        double stride = 2800.0 / VERTICAL_STEPS, lower = base;
        double cloudFloor = Double.NaN;
        for (int i = 1; i <= VERTICAL_STEPS; i++) {
            double upper = base + i * stride;
            double witnessed = density(upper);
            if (!Double.isFinite(cloudFloor) && maximumDensity > .002) {
                double low = lower, high = upper;
                for (int step = 0; step < BOUNDARY_STEPS; step++) {
                    double middle = (low + high) * .5;
                    density(middle);
                    if (maximumDensity > .002) high = middle; else low = middle;
                }
                cloudFloor = low - 2.0;
            }
            if (witnessed > CLOUD_WITNESS) {
                cachedResult = y < cloudFloor;
                return cachedResult;
            }
            lower = upper;
        }
        return false;
    }

    private static void prepare(long tick, double x, double z) {
        RegionalWeatherField.sample(tick, 0.0, x, z, WEATHER);
        storm = WEATHER.storm;
        double evolution = (float)(.17f + WeatherMotion.evolution(tick, 0.0));
        columnTick = tick;
        double sx = WeatherMotion.phaseX(tick, 0.0, x, RegionalWeatherField.STORM_PERIOD);
        double sz = WeatherMotion.phaseZ(tick, 0.0, z, RegionalWeatherField.STORM_PERIOD);
        base = 120.0 + 220.0 * WeatherNoise.channel(sx, sz, evolution, 2);
        double front = RegionalWeatherField.front(sx, sz, evolution);
        double start = RegionalWeatherField.STORM_FORMATION_START;
        double full = RegionalWeatherField.STORM_FORMATION_FULL;
        // Include the pulse derivative in the margin for quantized trilinear interpolation of WeatherNoise.
        coverLow = smooth(start, full, front - .011);
        coverHigh = smooth(start, full, front + .011);
        int scale = RegionalWeatherField.STORM_HORIZONTAL_SCALE;
        double patch = .7 * WeatherNoise.channel(WeatherMotion.phaseX(tick, 0.0, x, 48000 * scale),
                WeatherMotion.phaseZ(tick, 0.0, z, 48000 * scale), .41f, 0)
                + .3 * WeatherNoise.channel(WeatherMotion.phaseX(tick, 0.0, x, 20000 * scale),
                WeatherMotion.phaseZ(tick, 0.0, z, 20000 * scale), .61f, 1);
        growthLow = smooth(.22, .78, patch - .006);
        growthHigh = smooth(.22, .78, patch + .006);
        bodyX = WeatherMotion.phaseX(tick, 0.0, x, 10000 * scale);
        bodyZ = WeatherMotion.phaseZ(tick, 0.0, z, 10000 * scale);
        detailX = WeatherMotion.phaseX(tick, 0.0, x, 1800 * scale);
        detailZ = WeatherMotion.phaseZ(tick, 0.0, z, 1800 * scale);
    }

    // CPU witness of cloud_forms.glsl stormThreshold. Growth and cover always
    // lower the threshold. Both endpoints of the lid advance with growth.
    private static double threshold(double h, double cover, double growth) {
        double foot = .19 * (1.0 - smooth(0.0, .15, h));
        double waist = .028 * smooth(.16, .53, h);
        double fan = smooth(.56, .82, h);
        double maturity = smooth(.42, .96, cover);
        double lid = smooth(.56 + .23 * growth, .91 + .09 * growth, h);
        return .850 + .145 * (1.0 - cover) + .061 * (.5 - growth)
                + foot + waist + .245 * lid - .077 * maturity * fan;
    }

    /** Bounds of the full-detail, sheared storm in cloud_forms.glsl. */
    private static double density(double y) {
        maximumDensity = 0.0;
        double h = (y - base) / 2800.0;
        if (storm <= .001 || h <= 0.0 || h >= 1.0) return 0.0;

        // 32^3 noise interpolants can differ between graphics drivers. Bound
        // their effect on the base by the maximum vertical derivative of the
        // profile. Offsets depend on absolute Y, never the noisy base.
        double lowEdge = threshold(h, coverHigh, growthHigh) - .0015;
        if (lowEdge >= 1.0) return 0.0;
        double highEdge = threshold(h, coverLow, growthLow) + .0015;
        double tilt = (y - 230.0) / 2800.0;
        double fan = smooth(.56, .86, tilt);
        double x = CloudShear.offsetX(columnTick, 0.0, y) + 175.0 * tilt + 294.0 * fan;
        double z = CloudShear.offsetZ(columnTick, 0.0, y) + 61.0 * tilt + 92.0 * fan;
        sampleShape((float)((bodyX + x / 40000.0) * 4.0), (float)(y / 21500.0),
                (float)((bodyZ + z / 40000.0) * 4.0));
        double lo = normalizedShape(false) - highEdge;
        double hi = normalizedShape(true) - lowEdge;
        if (hi <= 0.0) return 0.0;
        sampleShape((float)((detailX + x / 7200.0) * 3.0), (float)(y / 2150.0),
                (float)((detailZ + z / 7200.0) * 3.0));
        // An offset spectator camera may sample the blended detail or the far
        // proxy instead. Require a valid witness throughout that whole interval.
        lo -= (1.0 - Math.min(.70, bounded(sampledCells - FILTER_ERROR))) * .087;
        hi -= (1.0 - Math.max(.70, bounded(sampledCells + FILTER_ERROR))) * .087;
        maximumDensity = bounded(hi * 9.0) * smooth(.001, .16, coverHigh);
        return bounded(lo * 9.0) * smooth(.001, .16, coverLow);
    }

    private static double normalizedShape(boolean upper) {
        double body = bounded(sampledBody + (upper ? FILTER_ERROR : -FILTER_ERROR));
        double cells = bounded(sampledCells + (upper ? -FILTER_ERROR : FILTER_ERROR));
        return (body + 1.0 - cells) / (2.0 - cells);
    }

    private static double bounded(double value) {
        return Math.max(0.0, Math.min(1.0, value));
    }

    /** GL_REPEAT + level-zero GL_LINEAR RGBA8 sampling, with no per-probe allocation. */
    private static void sampleShape(double u, double v, double w) {
        double tx = (u - Math.floor(u)) * SIDE - .5;
        double ty = (v - Math.floor(v)) * SIDE - .5;
        double tz = (w - Math.floor(w)) * SIDE - .5;
        int ix = (int)Math.floor(tx), iy = (int)Math.floor(ty), iz = (int)Math.floor(tz);
        double fx = tx - ix, fy = ty - iy, fz = tz - iz;
        double body = 0.0, cells = 0.0;
        byte[] bytes = shape;
        for (int dz = 0; dz < 2; dz++) for (int dy = 0; dy < 2; dy++) for (int dx = 0; dx < 2; dx++) {
            double weight = (dx == 0 ? 1.0 - fx : fx) * (dy == 0 ? 1.0 - fy : fy) * (dz == 0 ? 1.0 - fz : fz);
            int index = ((((iz + dz) & 127) * SIDE + ((iy + dy) & 127)) * SIDE + ((ix + dx) & 127)) * 4;
            body += (bytes[index] & 255) * weight;
            cells += ((bytes[index + 1] & 255) * .625 + (bytes[index + 2] & 255) * .25
                    + (bytes[index + 3] & 255) * .125) * weight;
        }
        sampledBody = body / 255.0;
        sampledCells = cells / 255.0;
    }

    private static double smooth(double low, double high, double value) {
        return RegionalWeatherField.smooth(low, high, value);
    }
}
