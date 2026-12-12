package com.yourname.radaraddon.client;

/**
 * One craft's transonic vapour cone, fed each client tick by {@link SonicBoomClient} and faded per frame by
 * {@link SonicVapourRenderer}. Top-level (render path).
 */
public final class SonicVapourState {
    /** Strength the tick logic asks for, 0..1 (0 once the craft leaves the band or stops reporting). */
    double target;
    /** Smoothed strength actually drawn. */
    double shown;
    /** Flow direction (unit), world. */
    double dx, dy, dz = 1;
    /** Airframe length (longest extent) and span (middle extent), blocks. */
    double length = 10, span = 8;
    /** Hull centre in shipyard coordinates, mapped through the render transform each frame; NaN = use {@link #wx}. */
    double yx = Double.NaN, yy, yz;
    /** Last tick position, world (fallback when there is no shipyard box). */
    double wx, wy, wz;
    long tick;
    long drawBatch, drawTick = -1;

    boolean submitted(long sampleTick, long completedBatch) {
        return drawTick == sampleTick && drawBatch != 0 && drawBatch == completedBatch;
    }

    boolean stillShowing(long now) {
        return tick == now && shown >= 0.01;
    }
    boolean ridden;
}
