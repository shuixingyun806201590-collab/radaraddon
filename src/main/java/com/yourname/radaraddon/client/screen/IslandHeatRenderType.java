package com.yourname.radaraddon.client.screen;

import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.VertexFormat;
import net.minecraft.client.renderer.RenderType;

/** Faint outline behind the hull. Keep depth writes off for diagnostic geometry. */
final class IslandHeatRenderType extends RenderType {
    private IslandHeatRenderType() {
        super("radaraddon_unused_heat",DefaultVertexFormat.POSITION_COLOR_NORMAL,VertexFormat.Mode.LINES,
                256,false,false,()->{},()->{});
    }
    static final RenderType BEHIND=create("radaraddon_heat_behind",DefaultVertexFormat.POSITION_COLOR_NORMAL,
            VertexFormat.Mode.LINES,65536,false,false,CompositeState.builder()
                    .setShaderState(RENDERTYPE_LINES_SHADER).setTransparencyState(TRANSLUCENT_TRANSPARENCY)
                    .setCullState(NO_CULL).setDepthTestState(NO_DEPTH_TEST).setWriteMaskState(COLOR_WRITE)
                    .createCompositeState(false));
    static final RenderType FILL=create("radaraddon_heat_fill",DefaultVertexFormat.POSITION_COLOR,
            VertexFormat.Mode.TRIANGLE_STRIP,65536,false,false,CompositeState.builder()
                    .setShaderState(POSITION_COLOR_SHADER).setTransparencyState(TRANSLUCENT_TRANSPARENCY)
                    .setCullState(NO_CULL).setWriteMaskState(COLOR_WRITE).createCompositeState(false));
}
