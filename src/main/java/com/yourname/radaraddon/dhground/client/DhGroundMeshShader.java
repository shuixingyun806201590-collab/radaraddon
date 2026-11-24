package com.yourname.radaraddon.dhground.client;

import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import java.io.IOException;
import net.minecraft.client.renderer.ShaderInstance;
import net.minecraft.resources.ResourceLocation;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.RegisterShadersEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/** FAR-MESH: the mesh's own shader (assets/radaraddon/shaders/core/far_mesh.*): position, light, colour texture, fog by distance. */
@Mod.EventBusSubscriber(modid = "radaraddon", value = Dist.CLIENT, bus = Mod.EventBusSubscriber.Bus.MOD)
public final class DhGroundMeshShader {
	private static ShaderInstance shader;
	/** The mesh's vertex format (SP-B: with a normal, for the lighting after a shader pack). */
	public static final com.mojang.blaze3d.vertex.VertexFormat FORMAT = DefaultVertexFormat.POSITION_TEX_COLOR_NORMAL;

	private DhGroundMeshShader() {
	}

	public static ShaderInstance get() {
		return shader;
	}

	@SubscribeEvent
	public static void register(RegisterShadersEvent e) throws IOException {
		e.registerShader(new ShaderInstance(e.getResourceProvider(), new ResourceLocation("radaraddon", "far_mesh"), FORMAT), s -> shader = s);
	}
}
