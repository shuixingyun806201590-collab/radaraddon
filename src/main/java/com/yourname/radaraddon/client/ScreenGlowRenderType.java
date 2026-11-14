package com.yourname.radaraddon.client;

import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.VertexFormat;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.resources.ResourceLocation;
import java.util.HashMap;
import java.util.Map;

/**
 * Screen quads for a shader pack: the same texture, blending, light map and depth rules as vanilla
 * {@code text} / {@code textSeeThrough}, but with the beacon beam shader and block layout. Oculus maps that
 * shader to the pack's unlit beacon program whichever phase is active; every text and entity shader drawn
 * from a block entity batch lands in the lit block program instead. Only requested while such a pack is on.
 * Top-level class used as a factory (the render state shards are protected).
 */
public final class ScreenGlowRenderType extends RenderType {
    private static final Map<ResourceLocation, RenderType> NORMAL = new HashMap<>(), SEE_THROUGH = new HashMap<>();

    private ScreenGlowRenderType() {
        super("radaraddon_screen_glow_unused", DefaultVertexFormat.BLOCK, VertexFormat.Mode.QUADS, 256, false, true, () -> {}, () -> {});
    }

    public static RenderType get(ResourceLocation texture, boolean seeThrough) {
        return (seeThrough ? SEE_THROUGH : NORMAL).computeIfAbsent(texture, t -> build(t, seeThrough));
    }

    private static RenderType build(ResourceLocation texture, boolean seeThrough) {
        CompositeState.CompositeStateBuilder state = CompositeState.builder()
                .setShaderState(RENDERTYPE_BEACON_BEAM_SHADER)
                .setTextureState(new TextureStateShard(texture, false, false))
                .setTransparencyState(TRANSLUCENT_TRANSPARENCY)
                .setLightmapState(LIGHTMAP);
        if (seeThrough) state.setDepthTestState(NO_DEPTH_TEST).setWriteMaskState(COLOR_WRITE);
        return create(seeThrough ? "radaraddon_screen_glow_see_through" : "radaraddon_screen_glow",
                DefaultVertexFormat.BLOCK, VertexFormat.Mode.QUADS, 256, false, true, state.createCompositeState(false));
    }
}
