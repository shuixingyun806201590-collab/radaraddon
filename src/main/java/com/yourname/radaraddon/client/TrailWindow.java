package com.yourname.radaraddon.client;

import org.joml.Matrix4f;
import org.joml.Vector4f;

/** Camera-relative side planes only. The effect projects far vertices onto
 * their rays, so using a vanilla near/far test would erase distant trails. */
final class TrailWindow {
    private final Matrix4f clip = new Matrix4f();
    private final Vector4f[] plane = {new Vector4f(), new Vector4f(), new Vector4f(), new Vector4f()};

    void set(Matrix4f projection, Matrix4f model, Matrix4f pose) {
        clip.set(projection).mul(model).mul(pose);
        for (int i=0;i<4;i++) clip.frustumPlane(i,plane[i]);
    }

    // Only reject an entire interval when both ends miss the SAME side.
    // Normalised planes with an invalid coefficient pass through conservatively.
    int outside(double x, double y, double z, double radius) {
        int mask=0;
        for (int i=0;i<4;i++) {
            Vector4f p=plane[i];
            if (x*p.x+y*p.y+z*p.z+p.w < -radius) mask|=1<<i;
        }
        return mask;
    }
}
