package com.yourname.radaraddon.fleet.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import org.joml.Vector3f;
import org.joml.Vector4f;

import java.util.List;

/** Authored mesh vertices, submitted through the consumer's complete-vertex path. */
final class SamMeshVertices {
    private SamMeshVertices() {}
    private static final ThreadLocal<Transform> SCRATCH=ThreadLocal.withInitial(Transform::new);
    private static final class Transform {
        final Vector4f position=new Vector4f();
        final Vector3f normal=new Vector3f();
    }

    static void draw(List<float[]> quads, PoseStack.Pose pose, VertexConsumer out, int light, int overlay) {
        if (quads.isEmpty()) return;
        Transform scratch=SCRATCH.get();
        Vector4f position=scratch.position;
        Vector3f normal=scratch.normal;
        for (float[] quad : quads) {
            // Authored flat faces repeat their normal at all four vertices. Transform it once;
            // keep individually authored/smooth normals on the original per-vertex path.
            boolean flat = sameNormal(quad, 8) && sameNormal(quad, 16) && sameNormal(quad, 24);
            if (flat) normal.set(quad[5], quad[6], quad[7]).mul(pose.normal());
            // A wrapped consumer may re-enter draw. Retain a flat face's values on the stack.
            float nx=normal.x,ny=normal.y,nz=normal.z;
            for (int i = 0; i < 32; i += 8) {
                position.set(quad[i], quad[i + 1], quad[i + 2], 1.0f).mul(pose.pose());
                if (!flat) normal.set(quad[i + 5], quad[i + 6], quad[i + 7]).mul(pose.normal());
                out.vertex(position.x(), position.y(), position.z(), 1.0f, 1.0f, 1.0f, 1.0f,
                        quad[i + 3], quad[i + 4], overlay, light, flat?nx:normal.x(), flat?ny:normal.y(), flat?nz:normal.z());
            }
        }
    }

    private static boolean sameNormal(float[] quad, int vertex) {
        for (int axis = 5; axis < 8; axis++)
            if (Float.floatToRawIntBits(quad[axis]) != Float.floatToRawIntBits(quad[vertex + axis])) return false;
        return true;
    }
}
