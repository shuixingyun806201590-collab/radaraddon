package com.yourname.radaraddon.client.thermal;

import java.util.LinkedHashMap;
import java.util.Map;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.VertexFormat;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.resources.ResourceLocation;

/** Alpha-tested actual model surfaces, independent of the material's RGB and scene lighting. */
public final class ThermalRenderTypes extends RenderType {
    private static final Map<ResourceLocation,RenderType> TYPES=new LinkedHashMap<>();
    private ThermalRenderTypes(){super("thermal_unused",DefaultVertexFormat.POSITION_COLOR_TEX,VertexFormat.Mode.QUADS,256,false,false,()->{},()->{});}
    public static ResourceLocation texture(RenderType type) {
        return ThermalTextureLookup.texture(type);
    }
    public static RenderType mask(ResourceLocation texture) {
        RenderType found=TYPES.get(texture);if(found!=null)return found;
        if(TYPES.size()>=512)TYPES.remove(TYPES.keySet().iterator().next());
        found=create("radaraddon_thermal_surface",DefaultVertexFormat.POSITION_COLOR_TEX,VertexFormat.Mode.QUADS,262144,false,false,
                CompositeState.builder().setShaderState(new ShaderStateShard(ThermalShaders::surface))
                .setTextureState(new TextureStateShard(texture,false,false)).setTransparencyState(NO_TRANSPARENCY)
                .setCullState(NO_CULL).setDepthTestState(LEQUAL_DEPTH_TEST).setWriteMaskState(COLOR_DEPTH_WRITE)
                .setLayeringState(POLYGON_OFFSET_LAYERING).createCompositeState(false));
        TYPES.put(texture,found);return found;
    }
    public static void reset(){TYPES.clear();ThermalTextureLookup.reset();}
}
