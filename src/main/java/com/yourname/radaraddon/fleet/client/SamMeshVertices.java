package com.yourname.radaraddon.fleet.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import org.joml.Matrix3f;
import org.joml.Matrix4f;

import java.util.List;
import static org.joml.Math.fma;

/** Authored mesh vertices, submitted through the consumer's complete-vertex path. */
final class SamMeshVertices {
    private SamMeshVertices() {}

    static boolean[] precomputeFlat(List<float[]> quads) {
        int n = quads.size();
        boolean[] flags = new boolean[n];
        for (int i = 0; i < n; i++) {
            float[] quad = quads.get(i);
            flags[i] = isFlat(quad);
        }
        return flags;
    }

    static boolean isFlat(float[] quad) {
        return sameNormal(quad, 8) && sameNormal(quad, 16) && sameNormal(quad, 24);
    }

    static void draw(List<float[]> quads, PoseStack.Pose pose, VertexConsumer out, int light, int overlay) {
        draw(quads, null, pose, out, light, overlay);
    }

    static void draw(List<float[]> quads, boolean[] flatFlags, PoseStack.Pose pose, VertexConsumer out, int light, int overlay) {
        int count = quads.size();
        if (count == 0) return;
        Matrix4f m = pose.pose();
        float m00 = m.m00(), m10 = m.m10(), m20 = m.m20(), m30 = m.m30();
        float m01 = m.m01(), m11 = m.m11(), m21 = m.m21(), m31 = m.m31();
        float m02 = m.m02(), m12 = m.m12(), m22 = m.m22(), m32 = m.m32();
        Matrix3f n = pose.normal();
        float n00 = n.m00(), n10 = n.m10(), n20 = n.m20();
        float n01 = n.m01(), n11 = n.m11(), n21 = n.m21();
        float n02 = n.m02(), n12 = n.m12(), n22 = n.m22();
        // Preserve JOML's operation order and its runtime FMA setting. The input w is always 1.
        for (int q = 0; q < count; q++) {
            float[] quad = quads.get(q);
            boolean flat = flatFlags != null ? flatFlags[q] : isFlat(quad);
            // A wrapped consumer may re-enter draw. Retain a flat face's values on the stack.
            float nx = 0, ny = 0, nz = 0;
            for (int i = 0; i < 32; i += 8) {
                if (i == 0 || !flat) {
                    float x = quad[i + 5], y = quad[i + 6], z = quad[i + 7];
                    nx = fma(n00, x, fma(n10, y, n20 * z));
                    ny = fma(n01, x, fma(n11, y, n21 * z));
                    nz = fma(n02, x, fma(n12, y, n22 * z));
                }
                float x = quad[i], y = quad[i + 1], z = quad[i + 2];
                float px = fma(m00, x, fma(m10, y, fma(m20, z, m30)));
                float py = fma(m01, x, fma(m11, y, fma(m21, z, m31)));
                float pz = fma(m02, x, fma(m12, y, fma(m22, z, m32)));
                out.vertex(px, py, pz, 1.0f, 1.0f, 1.0f, 1.0f,
                        quad[i + 3], quad[i + 4], overlay, light, nx, ny, nz);
            }
        }
    }

    private static boolean sameNormal(float[] quad, int vertex) {
        for (int axis = 5; axis < 8; axis++)
            if (Float.floatToRawIntBits(quad[axis]) != Float.floatToRawIntBits(quad[vertex + axis])) return false;
        return true;
    }
}
