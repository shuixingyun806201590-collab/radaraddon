package com.yourname.radaraddon.client;

import com.mojang.blaze3d.platform.GlStateManager;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.Tesselator;
import com.mojang.blaze3d.vertex.VertexFormat;
import net.minecraft.client.Minecraft;
import net.minecraft.client.particle.ParticleRenderType;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.client.renderer.texture.TextureAtlas;
import net.minecraft.client.renderer.texture.TextureManager;

/**
 * VFX-HIT-1 / VFX-HIT-2 particle batches for self-lit hit effects (card VFX-HIT-2 3.6). Two kinds:
 * <ul>
 * <li>{@link #ADDITIVE}: flash and glow, light added to the scene (SRC_ALPHA, ONE), no depth write, no culling.</li>
 * <li>{@link #GLOW}: sparks, embers, tracer, hot spot, fire, the hot layer of a mark: normal blending, full bright.</li>
 * </ul>
 * Without a shader pack they are vanilla particle batches (the additive one with its own blend). Under BSL
 * ({@link ShaderPipelineCompat#emissivePack()}) particles, like everything BSL draws with its particle / entity programs, would
 * be lit by sun, shadow map and block light (lesson shader-pack-draw-landing), so both batches use the vanilla eyes shader, which
 * the pack replaces with its unlit spidereyes program, in the {@code NEW_ENTITY} layout, with colours prepared by
 * {@link PackEmissive}; the particles ask {@link #entity()} and write that layout (see {@link HitVfxVertex}). Under any other
 * pack they fall back to vanilla translucent (lit). In the pack's shadow pass the batches stay empty ({@link #skip()}).
 * GL state is set in {@link #begin}: vertices are drawn at {@code tesselator.end()}. Top-level class, no inner types.
 */
public final class HitVfxRenderType implements ParticleRenderType {
	public static final HitVfxRenderType ADDITIVE = new HitVfxRenderType(true, "radaraddon:hit_additive");
	public static final HitVfxRenderType GLOW = new HitVfxRenderType(false, "radaraddon:hit_glow");

	private final boolean additive;
	private final String name;
	/** This batch: NEW_ENTITY vertices with emissive colours (BSL). */
	private boolean entity;
	/** This batch: write nothing (the pack's shadow pass). */
	private boolean skip;
	/** This batch was begun as vanilla translucent. */
	private boolean vanilla;

	private HitVfxRenderType(boolean additive, String name) {
		this.additive = additive;
		this.name = name;
	}

	public boolean entity() { return entity; }

	public boolean skip() { return skip; }

	/** Channel (0..255) to write under BSL so that the finished frame shows about {@code channel}. */
	public static int emissive(int channel) {
		return PackEmissive.mark(channel);
	}

	@Override
	public void begin(BufferBuilder builder, TextureManager textures) {
		boolean pack = ShaderPipelineCompat.packInUse();
		skip = pack && ShaderPipelineCompat.shadowPass();
		entity = pack && !skip && ShaderPipelineCompat.emissivePack();
		vanilla = false;
		if (entity) {
			RenderSystem.depthMask(false);
			RenderSystem.enableBlend();
			if (additive) RenderSystem.blendFunc(GlStateManager.SourceFactor.SRC_ALPHA, GlStateManager.DestFactor.ONE);
			else RenderSystem.defaultBlendFunc();
			Minecraft mc = Minecraft.getInstance();
			mc.gameRenderer.overlayTexture().setupOverlayColor();
			mc.gameRenderer.lightTexture().turnOnLightLayer();
			RenderSystem.setShader(GameRenderer::getRendertypeEyesShader);
			RenderSystem.setShaderTexture(0, TextureAtlas.LOCATION_PARTICLES);
			builder.begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.NEW_ENTITY);
			return;
		}
		if (pack || !additive) {
			vanilla = true;
			ParticleRenderType.PARTICLE_SHEET_TRANSLUCENT.begin(builder, textures);
			return;
		}
		RenderSystem.depthMask(false);
		RenderSystem.disableCull();
		RenderSystem.setShader(GameRenderer::getParticleShader);
		RenderSystem.setShaderTexture(0, TextureAtlas.LOCATION_PARTICLES);
		RenderSystem.enableBlend();
		RenderSystem.blendFunc(GlStateManager.SourceFactor.SRC_ALPHA, GlStateManager.DestFactor.ONE);
		builder.begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.PARTICLE);
	}

	@Override
	public void end(Tesselator tesselator) {
		if (vanilla) {
			ParticleRenderType.PARTICLE_SHEET_TRANSLUCENT.end(tesselator);
			return;
		}
		tesselator.end();
		if (entity) {
			Minecraft.getInstance().gameRenderer.overlayTexture().teardownOverlayColor();
			RenderSystem.defaultBlendFunc();
			RenderSystem.depthMask(true);
			entity = false;
			return;
		}
		RenderSystem.defaultBlendFunc();
		RenderSystem.enableCull();
		RenderSystem.depthMask(true);
	}

	@Override
	public String toString() {
		return name;
	}
}
