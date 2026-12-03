package com.yourname.radaraddon.client.embeddium;

import org.joml.Matrix4fc;

/** Conservative homogeneous clip test. Local model coordinates, never shipyard/world coordinates. */
public final class PartClipBounds {
    private PartClipBounds() {}

    public static boolean outside(Matrix4fc clip, float radius) {
        if (clip == null || !clip.isFinite() || !Float.isFinite(radius) || radius < 0) return false;
        float lo = -radius, hi = 1 + radius;
        return rejects(clip.m03()+clip.m00(), clip.m13()+clip.m10(), clip.m23()+clip.m20(), clip.m33()+clip.m30(), lo, hi)
            || rejects(clip.m03()-clip.m00(), clip.m13()-clip.m10(), clip.m23()-clip.m20(), clip.m33()-clip.m30(), lo, hi)
            || rejects(clip.m03()+clip.m01(), clip.m13()+clip.m11(), clip.m23()+clip.m21(), clip.m33()+clip.m31(), lo, hi)
            || rejects(clip.m03()-clip.m01(), clip.m13()-clip.m11(), clip.m23()-clip.m21(), clip.m33()-clip.m31(), lo, hi)
            || rejects(clip.m03()+clip.m02(), clip.m13()+clip.m12(), clip.m23()+clip.m22(), clip.m33()+clip.m32(), lo, hi)
            || rejects(clip.m03()-clip.m02(), clip.m13()-clip.m12(), clip.m23()-clip.m22(), clip.m33()-clip.m32(), lo, hi);
    }

    private static boolean rejects(float a, float b, float c, float d, float lo, float hi) {
        // Maximum plane value over all eight corners. A touching/intersecting model is retained.
        double maximum = (double)a*(a >= 0 ? hi : lo) + (double)b*(b >= 0 ? hi : lo)
            + (double)c*(c >= 0 ? hi : lo) + d;
        return Double.isFinite(maximum) && maximum < -0.0001;
    }
}
