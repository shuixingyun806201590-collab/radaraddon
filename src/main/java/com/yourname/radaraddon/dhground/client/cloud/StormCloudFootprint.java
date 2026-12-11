package com.yourname.radaraddon.dhground.client.cloud;

import com.yourname.radaraddon.weather.RegionalWeatherField;
import com.yourname.radaraddon.weather.WeatherMotion;
import com.yourname.radaraddon.weather.WeatherNoise;
import com.yourname.radaraddon.weather.WeatherSample;

/**
 * Main-client-thread sound gate using the renderer's actual immutable shape volume.
 * Only the storm body and anvil from volume.glsl count: a broad weather front alone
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
    private static double storm, base, patch, bodyX, bodyZ, detailX, detailZ;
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
        base = 120.0 + 220.0 * WeatherNoise.channel(
                WeatherMotion.phaseX(tick, 0.0, x, RegionalWeatherField.STORM_PERIOD),
                WeatherMotion.phaseZ(tick, 0.0, z, RegionalWeatherField.STORM_PERIOD), evolution, 2);
        int scale = RegionalWeatherField.STORM_HORIZONTAL_SCALE;
        patch = .7 * WeatherNoise.channel(WeatherMotion.phaseX(tick, 0.0, x, 48000 * scale),
                WeatherMotion.phaseZ(tick, 0.0, z, 48000 * scale), .41f, 0)
                + .3 * WeatherNoise.channel(WeatherMotion.phaseX(tick, 0.0, x, 20000 * scale),
                WeatherMotion.phaseZ(tick, 0.0, z, 20000 * scale), .61f, 1);
        bodyX = WeatherMotion.phaseX(tick, 0.0, x, 10000 * scale);
        bodyZ = WeatherMotion.phaseZ(tick, 0.0, z, 10000 * scale);
        detailX = WeatherMotion.phaseX(tick, 0.0, x, 1800 * scale);
        detailZ = WeatherMotion.phaseZ(tick, 0.0, z, 1800 * scale);
    }

    /** Lower/upper storm-only density bounds for the authored full-detail volume.glsl shape. */
    private static double density(double y) {
        double lo = 0.0, hi = 0.0, h = (y - base) / 2800.0;
        if (storm > .001 && h > 0.0 && h < 1.0) {
            double envelope = smooth(0.0, .10, h) * (1.0 - smooth(.72, 1.0, h));
            double coverage = storm * (.15 + .17 * smooth(.25, .75, patch));
            coverage = Math.pow(coverage, 1.0 - .35 * smooth(.65, .88, h));
            double coverLo = Math.max(0.0, coverage - .0001), coverHi = Math.min(1.0, coverage + .0001);
            if (envelope + .00001 > 1.0 - coverHi) {
                sampleShape((float)(bodyX + h * 140.0 / 10000.0), (float)(y / 8000.0),
                        (float)(bodyZ + h * 45.0 / 10000.0));
                lo = Math.max(0.0, (normalizedShape(false) * Math.max(0.0, envelope - .00001)
                        - 1.0 + coverLo) / Math.max(coverLo, .001));
                hi = Math.max(0.0, (normalizedShape(true) * Math.min(1.0, envelope + .00001)
                        - 1.0 + coverHi) / Math.max(coverHi, .001));
                if (hi > 0.0) {
                    sampleShape((float)(detailX + h * 140.0 / 1800.0), (float)(y / 1800.0),
                            (float)(detailZ + h * 45.0 / 1800.0));
                    double blend = smooth(.02, .18, h);
                    double first = (bounded(sampledCells - FILTER_ERROR)
                            * (1.0 - 2.0 * blend) + blend) * .45;
                    double second = (bounded(sampledCells + FILTER_ERROR)
                            * (1.0 - 2.0 * blend) + blend) * .45;
                    double erosionLo = Math.min(first, second), erosionHi = Math.max(first, second);
                    lo = Math.max(0.0, (lo - erosionHi) / (1.0 - erosionHi));
                    hi = Math.max(0.0, (hi - erosionLo) / (1.0 - erosionLo));
                }
                lo *= 3.0; hi *= 3.0;
            }
        }
        double ah = (y - 2250.0) / 650.0;
        if (storm > .15 && ah > 0.0 && ah < 1.0) {
            sampleShape((float)bodyX, (float)(y / 9000.0), (float)bodyZ);
            double envelope = smooth(0.0, .18, ah) * (1.0 - smooth(.55, 1.0, ah));
            lo = Math.max(lo, Math.max(0.0, storm - .0001) * smooth(.84, .96, normalizedShape(false))
                    * Math.max(0.0, envelope - .00001) * .65);
            hi = Math.max(hi, Math.min(1.0, storm + .0001) * smooth(.84, .96, normalizedShape(true))
                    * Math.min(1.0, envelope + .00001) * .65);
        }
        maximumDensity = bounded(hi);
        return bounded(lo);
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
