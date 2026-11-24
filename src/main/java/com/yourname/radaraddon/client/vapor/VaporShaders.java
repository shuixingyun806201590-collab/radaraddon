package com.yourname.radaraddon.client.vapor;

import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import net.minecraft.client.renderer.ShaderInstance;
import net.minecraft.resources.ResourceLocation;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.RegisterShadersEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.io.IOException;

/** VAPOR-3D volume mode's ray-march program ({@code shaders/core/vapor_volume.*}). Resource reload replaces the instance. */
@Mod.EventBusSubscriber(modid = "radaraddon", value = Dist.CLIENT, bus = Mod.EventBusSubscriber.Bus.MOD)
public final class VaporShaders {
	private static ShaderInstance volume;

	private VaporShaders() {}

	static ShaderInstance volume() { return volume; }

	@SubscribeEvent
	public static void register(RegisterShadersEvent event) throws IOException {
		event.registerShader(new ShaderInstance(event.getResourceProvider(), new ResourceLocation("radaraddon", "vapor_volume"),
				DefaultVertexFormat.POSITION), shader -> volume = shader);
	}
}
