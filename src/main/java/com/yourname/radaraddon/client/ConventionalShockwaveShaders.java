package com.yourname.radaraddon.client;

import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import net.minecraft.client.renderer.ShaderInstance;
import net.minecraft.resources.ResourceLocation;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.RegisterShadersEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import java.io.IOException;

/** Dedicated scene-refraction material. Resource reload replaces the instance. */
@Mod.EventBusSubscriber(modid="radaraddon",value=Dist.CLIENT,bus=Mod.EventBusSubscriber.Bus.MOD)
public final class ConventionalShockwaveShaders {
    private static ShaderInstance refraction;
    private static ShaderInstance dust;
    private ConventionalShockwaveShaders(){}
    public static ShaderInstance refraction(){return refraction;}
    public static ShaderInstance dust(){return dust;}
    @SubscribeEvent public static void register(RegisterShadersEvent event)throws IOException{
        event.registerShader(new ShaderInstance(event.getResourceProvider(),
                new ResourceLocation("radaraddon","shockwave_refraction"),DefaultVertexFormat.POSITION_TEX_COLOR),
                shader->refraction=shader);
        event.registerShader(new ShaderInstance(event.getResourceProvider(),
                new ResourceLocation("radaraddon","shockwave_dust"),DefaultVertexFormat.POSITION_TEX_COLOR),
                shader->dust=shader);
    }
}
