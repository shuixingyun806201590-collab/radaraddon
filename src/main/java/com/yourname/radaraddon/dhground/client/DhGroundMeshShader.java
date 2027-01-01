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
	private static ShaderInstance shader, cloud, skyCached, cloudDynamic, highSky;
	static ShaderInstance highSky() { return highSky; }
	static ShaderInstance cloudDynamic() { return cloudDynamic; }
	static ShaderInstance skyCached() { return skyCached; }
	/** The mesh's vertex format (SP-B: with a normal, for the lighting after a shader pack). */
	/** Position, uv, colour, normal (SP-B), and UV2 (seamless LOD 3, Fable 11-24): the coarser surface less its own height (quarter blocks) and when its tile first went live (tenths of a second, wrapped). */
	public static final com.mojang.blaze3d.vertex.VertexFormat FORMAT = new com.mojang.blaze3d.vertex.VertexFormat(com.google.common.collect.ImmutableMap.<String, com.mojang.blaze3d.vertex.VertexFormatElement>builder()
		.put("Position", DefaultVertexFormat.ELEMENT_POSITION).put("UV0", DefaultVertexFormat.ELEMENT_UV0).put("Color", DefaultVertexFormat.ELEMENT_COLOR)
		.put("Normal", DefaultVertexFormat.ELEMENT_NORMAL).put("Padding", DefaultVertexFormat.ELEMENT_PADDING).put("UV2", DefaultVertexFormat.ELEMENT_UV2).build());

	private DhGroundMeshShader() {
	}

	static void valley(ShaderInstance sh, boolean builtIn) {
		float weight = builtIn && DhGroundLandmarks.fingerprint() != 0
				? com.yourname.radaraddon.weather.client.WeatherAtmosphere.valleyMist() : 0f;
		sh.safeGetUniform("FarValley").set(weight);
	}

	public static ShaderInstance get() {
		return shader;
	}

	/** The far clouds' shader (far_cloud.*): position and colour (alpha the ring's fade), the cover per pixel. */
	public static ShaderInstance cloud() {
		return cloud;
	}

	@SubscribeEvent
	public static void register(RegisterShadersEvent e) throws IOException {
		e.registerShader(new ShaderInstance(e.getResourceProvider(), new ResourceLocation("radaraddon", "far_stays"), DefaultVertexFormat.POSITION), DhGroundStays::install);
		e.registerShader(new ShaderInstance(e.getResourceProvider(), new ResourceLocation("radaraddon", "far_body_composite"), DefaultVertexFormat.POSITION_TEX), s -> FarFxDepth.model = s);
		e.registerShader(new ShaderInstance(e.getResourceProvider(), new ResourceLocation("radaraddon", "far_fx_color"), DefaultVertexFormat.POSITION_COLOR), s -> FarFxDepth.color = s);
		e.registerShader(new ShaderInstance(e.getResourceProvider(), new ResourceLocation("radaraddon", "soldier_lod"), DefaultVertexFormat.NEW_ENTITY), s -> FarFxDepth.soldier = s);
		e.registerShader(new ShaderInstance(e.getResourceProvider(), new ResourceLocation("radaraddon", "far_fx_tex"), DefaultVertexFormat.POSITION_TEX_COLOR), s -> FarFxDepth.tex = s);
		e.registerShader(new ShaderInstance(e.getResourceProvider(), new ResourceLocation("radaraddon", "far_fx_particle"), DefaultVertexFormat.PARTICLE), s -> FarFxDepth.particle = s);
		e.registerShader(new ShaderInstance(e.getResourceProvider(), new ResourceLocation("radaraddon", "far_fx_smoke"), DefaultVertexFormat.PARTICLE), s -> FarFxDepth.smoke = s);
		e.registerShader(new ShaderInstance(e.getResourceProvider(), new ResourceLocation("radaraddon", "far_mesh"), FORMAT), s -> {
			shader = s;
			DhGroundObjectClient.resourceReloaded();
		});
		e.registerShader(new ShaderInstance(e.getResourceProvider(), new ResourceLocation("radaraddon", "far_cloud"), DefaultVertexFormat.POSITION_COLOR), s -> cloud = s);
		e.registerShader(new ShaderInstance(e.getResourceProvider(), new ResourceLocation("radaraddon", "far_high_sky"), DefaultVertexFormat.POSITION_COLOR), s -> highSky = s);
		if(DhGroundMeshClouds.DYNAMIC_GPU) e.registerShader(new ShaderInstance(e.getResourceProvider(),new ResourceLocation("radaraddon","far_cloud_dynamic"),DefaultVertexFormat.POSITION_COLOR),s->cloudDynamic=s);
		skyCached=null;
		if(DhGroundSkyGpu.ENABLED) try {
			e.registerShader(new ShaderInstance(e.getResourceProvider(),new ResourceLocation("radaraddon","far_sky_cached"),DefaultVertexFormat.POSITION_COLOR),s->skyCached=s);
		} catch (IOException | RuntimeException ex) {
			com.yourname.radaraddon.RadarAddonMod.LOGGER.warn("[DhGround] Cached sky unavailable, using CPU strips",ex);
		}
	}
}

