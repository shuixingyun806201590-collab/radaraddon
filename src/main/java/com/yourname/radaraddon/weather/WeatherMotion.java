package com.yourname.radaraddon.weather;

/**
 * Cloud advection without converting absolute world age or horizontal position to float.
 * All periods are horizontal texture-repeat lengths in blocks. Heights stay in world space.
 */
public final class WeatherMotion {
    private WeatherMotion() {}

    // Integral of a veering 15-minute synoptic flow. The base drift keeps
    // integer tick precision. Only the bounded meander enters trig functions.
    private static double angle(long t,double p){return (Math.floorMod(t,18000L)+p)*(2*Math.PI/18000);}
    public static double bendX(long t,double p){return 680*Math.sin(angle(t,p));}
    public static double bendZ(long t,double p){return 925*(1-Math.cos(angle(t,p)));}
    public static double driftX(long t,double p){return 6+680*Math.PI/450*Math.cos(angle(t,p));}
    public static double driftZ(long t,double p){return 1.8+925*Math.PI/450*Math.sin(angle(t,p));}

    public static float phaseX(long ticks, double partialTick, double cameraX, int period) {
        return phase(ticks, partialTick, cameraX+bendX(ticks,partialTick), period, 30);
    }

    public static float phaseZ(long ticks, double partialTick, double cameraZ, int period) {
        return phase(ticks, partialTick, cameraZ+bendZ(ticks,partialTick), period, 9);
    }

    private static float phase(long ticks, double partialTick, double camera, int period, int hundredthsPerTick) {
        if (period <= 0 || !Double.isFinite(partialTick) || !Double.isFinite(camera))
            throw new IllegalArgumentException("Cloud phase requires a positive period and finite inputs");

        // At 20 TPS the two wind rates are exactly 30/100 and 9/100 blocks/tick.
        // 100 * period ticks closes the linear part on both axes.
        // Do the whole-tick arithmetic as integers before any double/float conversion.
        // For every positive int period, even the larger product below fits in long.
        long cycleTicks = 100L * period;
        long tickPhase = Math.floorMod(ticks, cycleTicks);
        long windHundredths = (tickPhase * hundredthsPerTick) % cycleTicks;
        double fractionalWind = (partialTick % cycleTicks) * hundredthsPerTick;
        double position = positiveRemainder(camera, period) + (windHundredths + fractionalWind) / 100.0;
        float phase = (float)(positiveRemainder(position, period) / period);
        // A value just below one can round to 1f. GL_REPEAT makes 0 the same phase;
        // return a canonical [0,1) value, including for negative-zero inputs.
        return phase >= 1.0f || phase == 0.0f ? 0.0f : phase;
    }

    private static double positiveRemainder(double value, double period) {
        double remainder = value % period;
        return remainder < 0.0 ? remainder + period : remainder;
    }

    /**
     * Elapsed simulation seconds. Subtract whole ticks before converting to double so
     * adjacent frames remain accurate even near either long limit. An actual jump
     * across those limits is a huge signed delta, not a wrapped ordinary frame.
     */
    public static double deltaSeconds(long ticks, double partialTick, long previousTicks, double previousPartialTick) {
        if (!Double.isFinite(partialTick) || !Double.isFinite(previousPartialTick))
            throw new IllegalArgumentException("Cloud delta requires finite partial ticks");
        long difference = ticks - previousTicks;
        double tickDifference = difference;
        if (((ticks ^ previousTicks) & (ticks ^ difference)) < 0L)
            tickDifference = (double)ticks - (double)previousTicks;
        return (tickDifference + (partialTick - previousPartialTick)) / 20.0;
    }
    /** One smooth weather evolution cycle per simulated hour; safe for ancient worlds. */
    public static float evolution(long ticks, double partialTick) {
        if (!Double.isFinite(partialTick)) throw new IllegalArgumentException("Non-finite partial tick");
        double phase = (Math.floorMod(ticks, 72000L) + partialTick % 72000.0) / 72000.0;
        return (float)(phase - Math.floor(phase));
    }

}
