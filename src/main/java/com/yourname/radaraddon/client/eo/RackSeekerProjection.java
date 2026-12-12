package com.yourname.radaraddon.client.eo;

import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;
import org.joml.Vector4f;

/**
 * Projects the captured seeker's optical axis through the main world's current matrices.
 * The result is a direction marker, never a clamped window-layout position.
 * Top-level because the world/GUI hooks keep one reusable instance.
 */
public final class RackSeekerProjection {
    private final Vector4f clip = new Vector4f();
    private double nx = Double.NaN, ny = Double.NaN;

    /**
     * {@code view} transforms camera-relative world positions; {@code projection} is the
     * actual main-view projection, including its current zoom. A positive finite sightDepth
     * is a known distance along the seeker's current (possibly gimbal-limited) optical axis.
     * Otherwise the axis is projected at infinity, without inventing a range or a screen offset.
     *
     * Front-facing off-screen results remain valid: the caller can hide the video or draw an
     * explicitly labelled edge cue without moving the true marker. Behind/invalid results clear
     * the previous sample so switching racks cannot leave a stale point on screen.
     */
    public boolean project(Matrix4f view, Matrix4f projection, Vec3 camera, Vec3 eye,
                           Vec3 look, double sightDepth) {
        clear();
        if (view == null || projection == null || !finite(look)) return false;
        double length = Math.sqrt(look.x * look.x + look.y * look.y + look.z * look.z);
        if (!(length > 1e-10) || !Double.isFinite(length)) return false;
        double dx = look.x / length, dy = look.y / length, dz = look.z / length;
        boolean point = sightDepth > 0 && Double.isFinite(sightDepth);
        if (point) {
            if (!finite(camera) || !finite(eye)) return false;
            // Subtract camera in double precision before conversion to the float render matrices.
            dx = (eye.x - camera.x) + dx * sightDepth;
            dy = (eye.y - camera.y) + dy * sightDepth;
            dz = (eye.z - camera.z) + dz * sightDepth;
        }
        if (!Double.isFinite(dx) || !Double.isFinite(dy) || !Double.isFinite(dz)) return false;
        clip.set((float) dx, (float) dy, (float) dz, point ? 1f : 0f);
        view.transform(clip);
        projection.transform(clip);
        if (!Float.isFinite(clip.x) || !Float.isFinite(clip.y) || !Float.isFinite(clip.z)
                || !Float.isFinite(clip.w) || clip.w <= 1e-5f) return false;
        nx = clip.x / (double) clip.w;
        ny = -clip.y / (double) clip.w;
        if (!Double.isFinite(nx) || !Double.isFinite(ny)) { clear(); return false; }
        return true;
    }

    public void clear() { nx = ny = Double.NaN; }
    public boolean valid() { return Double.isFinite(nx) && Double.isFinite(ny); }
    public boolean onScreen() { return valid() && Math.abs(nx) <= 1 && Math.abs(ny) <= 1; }
    public double normalizedX() { return nx; }
    /** Downwards-positive screen coordinate. */
    public double normalizedY() { return ny; }
    public double screenX(int width) { return (nx + 1) * .5 * width; }
    public double screenY(int height) { return (ny + 1) * .5 * height; }

    private static boolean finite(Vec3 point) {
        return point != null && Double.isFinite(point.x) && Double.isFinite(point.y)
                && Double.isFinite(point.z);
    }
}
