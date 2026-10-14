package com.yourname.radaraddon.client.thermal;
import java.io.IOException;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import net.minecraft.client.renderer.ShaderInstance;
import net.minecraft.resources.ResourceLocation;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.RegisterShadersEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/** A dedicated material shader, not an Iris-replaced vanilla entity/outline program. */
@Mod.EventBusSubscriber(modid="radaraddon",value=Dist.CLIENT,bus=Mod.EventBusSubscriber.Bus.MOD)
public final class ThermalShaders {
    private static ShaderInstance surface;
    private ThermalShaders(){}
    public static ShaderInstance surface(){return surface;}
    @SubscribeEvent public static void register(RegisterShadersEvent event)throws IOException{
        event.registerShader(new ShaderInstance(event.getResourceProvider(),new ResourceLocation("radaraddon","thermal_surface"),
                DefaultVertexFormat.POSITION_COLOR_TEX),shader->surface=shader);
    }
}
