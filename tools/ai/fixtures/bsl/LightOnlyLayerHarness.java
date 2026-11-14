package com.yourname.radaraddon.client;

import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.blaze3d.vertex.VertexFormat;
import net.minecraft.client.renderer.MultiBufferSource;

/** Light-only geometry reaches the real buffer in the camera pass and never in the pack's shadow pass. */
public final class LightOnlyLayerHarness {
    private static int requests;

    private static int vertices(boolean shadow) {
        ShaderPipelineCompat.shadow = shadow;
        BufferBuilder builder = new BufferBuilder(256);
        builder.begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.NEW_ENTITY);
        MultiBufferSource source = type -> { requests++; return builder; };
        VertexConsumer out = LightOnlyLayer.buffer(source, null);
        // The emissive sprite as the flare and marker renderers emit it.
        for (int i = 0; i < 4; i++) {
            out.vertex(i, 1, 0).color(1f, .65f, .15f, .18f).uv(0, 1).overlayCoords(0, 10).uv2(0xF000F0)
                    .normal(0, 0, 1).endVertex();
        }
        var batch = builder.end();
        try {
            return batch.drawState().vertexCount();
        } finally {
            batch.release();
        }
    }

    public static void main(String[] args) {
        int camera = vertices(false);
        if (camera != 4 || requests != 1) throw new AssertionError("camera pass must draw the layer: " + camera + "/" + requests);
        int shadow = vertices(true);
        if (shadow != 0) throw new AssertionError("shadow pass received " + shadow + " light-only vertices");
        if (requests != 1) throw new AssertionError("shadow pass must not open a batch for the layer");
        System.out.println("PASS light-only layer: 4 vertices in the camera pass, none and no batch in the shadow pass");
    }
}
