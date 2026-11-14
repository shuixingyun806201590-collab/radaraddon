package com.yourname.radaraddon.client;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.VertexFormat;
import org.joml.Matrix3f;
import org.joml.Matrix4f;
import org.joml.Vector3f;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;

/** The pack must resolve a world mark's normal to world up for every camera attitude and matrix convention. */
public final class WorldUpNormalHarness {
    private static void verify(boolean value, String message) {
        if (!value) throw new AssertionError(message);
    }

    /** What the pack's vertex program computes: transpose(inverse(mat3(modelView))) * normal. */
    private static Vector3f shaderNormal(Matrix4f modelView, Vector3f attribute) {
        return new Matrix3f(modelView).invert().transpose().transform(new Vector3f(attribute)).normalize();
    }

    private static Vector3f packedNormal(Matrix4f modelView) {
        RenderSystem.getModelViewStack().pushPose();
        RenderSystem.getModelViewStack().last().pose().set(modelView);
        RenderSystem.applyModelViewMatrix();
        WorldColorBuffer builder = new WorldColorBuffer(128);
        builder.beginMaterial(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_COLOR, false);
        for (int i = 0; i < 4; i++) builder.vertex(i, 0, 0).color(1f, 1f, 1f, .05f).endVertex();
        var batch = builder.end();
        try {
            verify(batch.drawState().format() == DefaultVertexFormat.NEW_ENTITY, "pack format");
            ByteBuffer bytes = batch.vertexBuffer().order(ByteOrder.nativeOrder());
            Vector3f first = null;
            for (int i = 0; i < 4; i++) {
                int base = i * DefaultVertexFormat.NEW_ENTITY.getVertexSize() + 32;
                Vector3f n = new Vector3f(bytes.get(base) / 127f, bytes.get(base + 1) / 127f, bytes.get(base + 2) / 127f);
                if (first == null) first = n; else verify(first.equals(n), "one normal per batch");
            }
            return first;
        } finally {
            batch.release();
            RenderSystem.getModelViewStack().popPose();
            RenderSystem.applyModelViewMatrix();
        }
    }

    public static void main(String[] args) {
        RenderSystem.initRenderThread();
        ShaderPipelineCompat.active = true;
        float worst = 0f;
        float[][] attitudes = {{0, 0, 0}, {35, 0, 0}, {-80, 140, 0}, {89, -60, 0}, {60, 30, 25}, {-20, 200, -40}};
        for (float[] a : attitudes) {
            // GameRenderer.renderLevel: roll, pitch, then yaw + 180 on the pose stack.
            Matrix4f view = new Matrix4f().rotateZ((float) Math.toRadians(a[2])).rotateX((float) Math.toRadians(a[0]))
                    .rotateY((float) Math.toRadians(a[1] + 180f));
            RenderSystem.setInverseViewRotationMatrix(new Matrix3f(view).invert());
            Vector3f worldUpInView = new Matrix3f(view).transform(new Vector3f(0f, 1f, 0f));
            // Stage events: rotation is baked into positions, model-view is identity.
            Vector3f seen = shaderNormal(new Matrix4f(), packedNormal(new Matrix4f()));
            // Particle-style callers: the camera rotation is the model-view matrix.
            Vector3f seenRotated = shaderNormal(view, packedNormal(view));
            for (Vector3f s : new Vector3f[]{seen, seenRotated}) {
                float error = s.distance(worldUpInView);
                worst = Math.max(worst, error);
                verify(error < 0.03f, "pitch " + a[0] + " yaw " + a[1] + " roll " + a[2] + ": pack sees " + s
                        + ", world up is " + worldUpInView);
            }
        }
        // Before the first level frame the view rotation is unset; the mark must still have a usable normal.
        RenderSystem.setInverseViewRotationMatrix(new Matrix3f().zero());
        Vector3f fallback = packedNormal(new Matrix4f());
        verify(fallback.distance(new Vector3f(0f, 1f, 0f)) < 0.01f, "fallback normal " + fallback);
        verify(WorldUpNormal.forShader(new Matrix3f(), new Matrix4f().zero(), new Vector3f()).equals(0f, 1f, 0f),
                "degenerate model-view");
        System.out.println("PASS world marks keep a world-up normal for " + attitudes.length
                + " camera attitudes, both matrix conventions and the unset frame (worst error " + worst + ")");
    }
}
