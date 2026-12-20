package com.yourname.radaraddon.weather.client;

import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.VertexFormat;
import net.minecraft.client.renderer.RenderType;

/** Do not write depth over water, glass or translucent blocks. */
final class WeatherLayer extends RenderType {
    private WeatherLayer(){super("unused_rain",DefaultVertexFormat.POSITION_COLOR,VertexFormat.Mode.QUADS,256,false,false,()->{},()->{});}
    static final RenderType FILM=create("radaraddon_surface_film",DefaultVertexFormat.POSITION_COLOR,
            VertexFormat.Mode.QUADS,131072,false,false,CompositeState.builder()
            .setShaderState(POSITION_COLOR_SHADER).setTransparencyState(TRANSLUCENT_TRANSPARENCY)
            .setCullState(NO_CULL).setWriteMaskState(COLOR_WRITE).createCompositeState(false));
}
