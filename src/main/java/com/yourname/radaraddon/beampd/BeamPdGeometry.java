package com.yourname.radaraddon.beampd;

import net.minecraft.world.phys.Vec3;

/**
 * LZ-1 art frame (art/compact-laser-defense-20261105 @2ed5dbd8, build_laser.py; tools/ai/import_beam_pd.py): front -Z,
 * +Y up, origin = centre of the base floor. Yaw turns about +Y through the origin by (180 - yaw) (Minecraft yaw: 0 = +Z),
 * pitch about +X at PIVOT (positive = up), as SeaRamGeometry. BeamPdRenderer applies the same chain. Pure Java.
 */
public final class BeamPdGeometry {
    private BeamPdGeometry() {}

    /** Pitch pivot (bone "pitch" origin 0, 1.53125, 0). */
    public static final double PIVOT_Y = 1.53125;
    /** Emitter (bone "emitter_glow" origin 0, 1.55, -0.791) in the pitch frame. */
    public static final double EMIT_Y = 1.55 - PIVOT_Y, EMIT_Z = -0.791;
    /** Door hinges (bones "shutter_left/right") in the pitch frame, and the art's open angle. */
    public static final double HINGE_X = 0.535, HINGE_Y = 1.55 - PIVOT_Y, HINGE_Z = -0.935;
    public static final float DOOR_OPEN_DEG = 105f;

    /** Beam direction for a yaw / pitch (degrees), block-local; same as SeaRamGeometry.direction. */
    public static Vec3 direction(float yawDeg, float pitchDeg) {
        double y = Math.toRadians(yawDeg), p = Math.toRadians(pitchDeg);
        return new Vec3(-Math.cos(p) * Math.sin(y), Math.sin(p), Math.cos(p) * Math.cos(y));
    }

    /** Emitter relative to the block centre floor, block-local. */
    public static Vec3 emitter(float yawDeg, float pitchDeg) {
        double p = Math.toRadians(pitchDeg), phi = Math.toRadians(180 - yawDeg);
        double x = 0, y = EMIT_Y * Math.cos(p) - EMIT_Z * Math.sin(p), z = EMIT_Y * Math.sin(p) + EMIT_Z * Math.cos(p);
        y += PIVOT_Y;
        return new Vec3(x * Math.cos(phi) + z * Math.sin(phi), y, -x * Math.sin(phi) + z * Math.cos(phi));
    }

    public static float yawOf(Vec3 d) { return (float) Math.toDegrees(Math.atan2(-d.x, d.z)); }

    public static float pitchOf(Vec3 d) { return (float) Math.toDegrees(Math.atan2(d.y, Math.sqrt(d.x * d.x + d.z * d.z))); }
}
