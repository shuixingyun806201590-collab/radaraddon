package com.yourname.radaraddon.antimissile;

import net.minecraft.world.phys.Vec3;

/**
 * SeaRAM art frame (art/searam-bread-study-20261105 @dcd4320f, tools/ai/import_antimissile.py): front -Z, +Y up, origin at the
 * block centre floor. Yaw turns about +Y through the origin by (180 - yaw) (Minecraft yaw: 0 = +Z), pitch about +X at
 * PIVOT (positive = up). SeaRamRenderer applies the same chain. Pure Java (javac stub tests).
 */
public final class SeaRamGeometry {
    private SeaRamGeometry() {}

    public static final int CELLS = 11;
    public static final double PIVOT_Y = 1.5312;
    /** Tube mouths in the pitch frame, cells 0..10 (4-3-4, fired top-left first). */
    private static final double[][] MOUTH = {
            {-.4462, .2688}, {-.1487, .2688}, {.1487, .2688}, {.4462, .2688},
            {-.2975, 0}, {0, 0}, {.2975, 0},
            {-.4462, -.2688}, {-.1487, -.2688}, {.1487, -.2688}, {.4462, -.2688}};
    public static final double MOUTH_Z = -2.25;
    public static final float PITCH_MIN = -10f, PITCH_MAX = 80f;

    /** Launcher direction for a yaw / pitch (degrees), block-local. */
    public static Vec3 direction(float yawDeg, float pitchDeg) {
        double y = Math.toRadians(yawDeg), p = Math.toRadians(pitchDeg);
        return new Vec3(-Math.cos(p) * Math.sin(y), Math.sin(p), Math.cos(p) * Math.cos(y));
    }

    /** Tube mouth of a cell relative to the block centre floor, block-local. */
    public static Vec3 mouth(int cell, float yawDeg, float pitchDeg) {
        double[] m = MOUTH[Math.max(0, Math.min(CELLS - 1, cell))];
        double p = Math.toRadians(pitchDeg), phi = Math.toRadians(180 - yawDeg);
        // Rx(p): y' = y cos - z sin, z' = y sin + z cos
        double x = m[0], y = m[1] * Math.cos(p) - MOUTH_Z * Math.sin(p), z = m[1] * Math.sin(p) + MOUTH_Z * Math.cos(p);
        y += PIVOT_Y;
        // Ry(phi): x' = x cos + z sin, z' = -x sin + z cos
        return new Vec3(x * Math.cos(phi) + z * Math.sin(phi), y, -x * Math.sin(phi) + z * Math.cos(phi));
    }

    public static float yawOf(Vec3 d) { return (float) Math.toDegrees(Math.atan2(-d.x, d.z)); }

    public static float pitchOf(Vec3 d) { return (float) Math.toDegrees(Math.atan2(d.y, Math.sqrt(d.x * d.x + d.z * d.z))); }
}
