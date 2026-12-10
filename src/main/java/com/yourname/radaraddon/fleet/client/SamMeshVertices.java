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
        for (float[] quad : quads) for (int i = 0; i < 32; i += 8) {
            position.set(quad[i], quad[i + 1], quad[i + 2], 1.0f).mul(pose.pose());
            normal.set(quad[i + 5], quad[i + 6], quad[i + 7]).mul(pose.normal());
            out.vertex(position.x(), position.y(), position.z(), 1.0f, 1.0f, 1.0f, 1.0f,
                    quad[i + 3], quad[i + 4], overlay, light, normal.x(), normal.y(), normal.z());
        }
    }
}
