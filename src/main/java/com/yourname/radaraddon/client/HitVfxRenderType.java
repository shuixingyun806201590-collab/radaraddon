package com.yourname.radaraddon.client;

import com.mojang.blaze3d.platform.GlStateManager;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.Tesselator;
import com.mojang.blaze3d.vertex.VertexFormat;
import net.minecraft.client.particle.ParticleRenderType;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.client.renderer.texture.TextureAtlas;
import net.minecraft.client.renderer.texture.TextureManager;

/**
 * VFX-HIT-1 additive particle batch (card 3.6): sparks, flash, glow, hot spot and fire add light (SRC_ALPHA, ONE), no depth
 * write, no culling. GL state is set in {@link #begin} (vertices are only drawn at {@code tesselator.end()}). With a shader pack
 * in use it falls back to vanilla translucent, like {@link ParticleWaterSheet}. Top-level class, no EventBus inner types.
 */
public final class HitVfxRenderType implements ParticleRenderType {
	public static final HitVfxRenderType ADDITIVE = new HitVfxRenderType();

	private HitVfxRenderType() {}

	@Override
	public void begin(BufferBuilder builder, TextureManager textures) {
		if (ShaderPipelineCompat.packInUse()) {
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
		if (ShaderPipelineCompat.packInUse()) {
			ParticleRenderType.PARTICLE_SHEET_TRANSLUCENT.end(tesselator);
			return;
		}
		tesselator.end();
		RenderSystem.defaultBlendFunc();
		RenderSystem.enableCull();
		RenderSystem.depthMask(true);
	}

	@Override
	public String toString() {
		return "radaraddon:hit_additive";
	}
}
