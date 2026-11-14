package com.yourname.radaraddon.client;

import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.resources.ResourceLocation;

/**
 * Buffer for a self-lit screen (radar display, CRT, feed panel). Without a pack, in the pack's shadow pass
 * and under a pack whose emissive response is not known, this is exactly vanilla {@code text} /
 * {@code textSeeThrough}. Under BSL those types are lit by sun, shadow map and block light, so the screen
 * goes through the unlit beacon program with colours prepared by {@link PackEmissive}.
 */
public final class ScreenGlow {
    private ScreenGlow() {}

    public static VertexConsumer buffer(MultiBufferSource source, ResourceLocation texture, boolean seeThrough) {
        if (ShaderPipelineCompat.emissivePack() && !ShaderPipelineCompat.shadowPass()) {
            return new ScreenGlowConsumer(source.getBuffer(ScreenGlowRenderType.get(texture, seeThrough)));
        }
        return source.getBuffer(seeThrough ? RenderType.textSeeThrough(texture) : RenderType.text(texture));
    }
}
