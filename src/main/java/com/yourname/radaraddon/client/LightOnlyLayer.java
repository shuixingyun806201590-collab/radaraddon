package com.yourname.radaraddon.client;

import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;

/**
 * Tracers, halos and glow sprites are light, not occluders. A shader pack renders entities and block
 * entities once more into its shadow map, where the shadow program keeps every fragment whose texture
 * alpha is above its threshold and ignores vertex alpha, so such geometry would cast a solid shadow.
 */
public final class LightOnlyLayer {
    private LightOnlyLayer() {}

    /** The requested buffer, or a sink while the pack is rendering its shadow map. */
    public static VertexConsumer buffer(MultiBufferSource source, RenderType type) {
        return ShaderPipelineCompat.shadowPass() ? LightOnlySink.INSTANCE : source.getBuffer(type);
    }
}
