package com.yourname.radaraddon.fleet.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import org.joml.Vector3f;
import org.joml.Vector4f;

import java.util.List;

/** Authored mesh vertices, submitted through the consumer's complete-vertex path. */
final class SamMeshVertices {
    private SamMeshVertices() {}

    static void draw(List<float[]> quads, PoseStack.Pose pose, VertexConsumer out, int light, int overlay) {
        if (quads.isEmpty()) return;
        // Match VertexConsumer's matrix overloads, but reuse the transform scratch for this bone.
        // Keep the consumer in the path: shader/wrapper consumers still receive every attribute.
        Vector4f position = new Vector4f();
        Vector3f normal = new Vector3f();
        for (float[] quad : quads) {
            // Authored flat faces repeat their normal at all four vertices. Transform it once;
            // keep individually authored/smooth normals on the original per-vertex path.
            boolean flat = sameNormal(quad, 8) && sameNormal(quad, 16) && sameNormal(quad, 24);
            if (flat) normal.set(quad[5], quad[6], quad[7]).mul(pose.normal());
            for (int i = 0; i < 32; i += 8) {
                position.set(quad[i], quad[i + 1], quad[i + 2], 1.0f).mul(pose.pose());
                if (!flat) normal.set(quad[i + 5], quad[i + 6], quad[i + 7]).mul(pose.normal());
                out.vertex(position.x(), position.y(), position.z(), 1.0f, 1.0f, 1.0f, 1.0f,
                        quad[i + 3], quad[i + 4], overlay, light, normal.x(), normal.y(), normal.z());
            }
        }
    }

    private static boolean sameNormal(float[] quad, int vertex) {
        for (int axis = 5; axis < 8; axis++)
            if (Float.floatToRawIntBits(quad[axis]) != Float.floatToRawIntBits(quad[vertex + axis])) return false;
        return true;
    }
}
