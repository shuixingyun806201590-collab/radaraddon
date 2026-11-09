package com.yourname.radaraddon.client;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.Tesselator;
import com.mojang.blaze3d.vertex.VertexFormat;
import net.minecraft.client.particle.ParticleRenderType;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.client.renderer.texture.TextureAtlas;
import net.minecraft.client.renderer.texture.TextureManager;
import org.lwjgl.opengl.GL11;

/**
 * 大块不透明爆炸烟单独一批。GL 状态必须在 {@link #begin} 里设好：
 * 顶点是先攒再 {@code tessellator.end()}，粒子 {@code render()} 里改深度测试不会生效。
 * 禁止做成 EventBus 内部类。
 */
public final class ParticleWaterSheet implements ParticleRenderType {

	public static final ParticleWaterSheet BULKY_OPAQUE = new ParticleWaterSheet();

	private ParticleWaterSheet() {}

	@Override
	public void begin(BufferBuilder builder, TextureManager textures) {
		// Existing particles can still be queued under this type after a pack toggle.
		if (ShaderPipelineCompat.packInUse()) {
			ParticleRenderType.PARTICLE_SHEET_OPAQUE.begin(builder, textures);
			return;
		}
		ParticleWaterDepth.restoreForParticles();
		RenderSystem.disableBlend();
		RenderSystem.setShader(GameRenderer::getParticleShader);
		RenderSystem.setShaderTexture(0, TextureAtlas.LOCATION_PARTICLES);
		RenderSystem.depthMask(false);
		RenderSystem.enableDepthTest();
		RenderSystem.depthFunc(GL11.GL_LEQUAL);
		builder.begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.PARTICLE);
	}

	@Override
	public void end(Tesselator tesselator) {
		if (ShaderPipelineCompat.packInUse()) {
			ParticleRenderType.PARTICLE_SHEET_OPAQUE.end(tesselator);
			return;
		}
		tesselator.end();
		RenderSystem.depthFunc(GL11.GL_LEQUAL);
		RenderSystem.enableDepthTest();
		RenderSystem.depthMask(true);
	}

	@Override
	public String toString() {
		return "radaraddon:bulky_opaque";
	}
}
