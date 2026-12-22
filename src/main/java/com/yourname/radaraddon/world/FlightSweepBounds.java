package com.yourname.radaraddon.world;

import net.minecraft.world.phys.AABB;

final class FlightSweepBounds {
    private FlightSweepBounds() {}
    static boolean includes(AABB body, AABB box) {
        // expandTowards retains at least one original face per axis. Do not
        // match arbitrary broad-phase area tests, distant boxes or NaNs.
        return axis(body.minX, body.maxX, box.minX, box.maxX)
                && axis(body.minY, body.maxY, box.minY, box.maxY)
                && axis(body.minZ, body.maxZ, box.minZ, box.maxZ);
    }
    private static boolean axis(double low, double high, double a, double b) {
        double left = low - a, right = b - high;
        return left >= -0.01 && right >= -0.01 && left + right <= 32.0
                && Math.min(left, right) <= 0.01;
    }
}
