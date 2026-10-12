package com.yourname.radaraddon.client;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.resources.ResourceLocation;
import org.joml.Matrix4f;

/**
 * GUI 色块走 {@link RenderType#gui()}，贴图走 {@link RenderType#textSeeThrough}。
 * 不 {@code setShader} / 不 {@code BufferUploader.drawWithShader}。
 * Oculus/BSL 会把立刻切程序当成 gbuffer，GPS 地图船体用 Tesselator 就会整屏黑。
 * 独立顶层类，禁止内部类型。
 */
public final class GuiShaderSafeMesh {

	private GuiShaderSafeMesh() {}

	public static VertexConsumer quads(GuiGraphics g) {
		return g.bufferSource().getBuffer(RenderType.gui());
	}

	public static void quad(VertexConsumer vc, Matrix4f mat,
			float x0, float y0, float x1, float y1, float x2, float y2, float x3, float y3,
			float r, float g, float b, float a) {
		vc.vertex(mat, x0, y0, 0).color(r, g, b, a).endVertex();
		vc.vertex(mat, x1, y1, 0).color(r, g, b, a).endVertex();
		vc.vertex(mat, x2, y2, 0).color(r, g, b, a).endVertex();
		vc.vertex(mat, x3, y3, 0).color(r, g, b, a).endVertex();
	}

	public static void tri(VertexConsumer vc, Matrix4f mat,
			float x0, float y0, float x1, float y1, float x2, float y2,
			float r, float g, float b, float a) {
		quad(vc, mat, x0, y0, x1, y1, x2, y2, x2, y2, r, g, b, a);
	}

	/**
	 * GUI 贴图四边形（可翻转 V）。走 bufferSource，给 Iris 包进 GUI 批次。
	 */
	public static void blit(GuiGraphics g, ResourceLocation tex,
			float x, float y, float w, float h, float u0, float v0, float u1, float v1) {
		blitTint(g, tex, x, y, w, h, u0, v0, u1, v1, 1f, 1f, 1f, 1f);
	}

	/** 轴对齐贴图。顶点色乘贴图像素，影子用暗色、船体用白。 */
	public static void blitTint(GuiGraphics g, ResourceLocation tex,
			float x, float y, float w, float h, float u0, float v0, float u1, float v1,
			float r, float gch, float b, float a) {
		if (g == null || tex == null || w <= 0f || h <= 0f) return;
		Matrix4f mat = g.pose().last().pose();
		VertexConsumer vc = g.bufferSource().getBuffer(RenderType.textSeeThrough(tex));
		int light = 0xF000F0;
		int ir = (int) (clamp01(r) * 255f);
		int ig = (int) (clamp01(gch) * 255f);
		int ib = (int) (clamp01(b) * 255f);
		int ia = (int) (clamp01(a) * 255f);
		float x1 = x + w;
		float y1 = y + h;
		vc.vertex(mat, x, y, 0).color(ir, ig, ib, ia).uv(u0, v0).uv2(light).endVertex();
		vc.vertex(mat, x, y1, 0).color(ir, ig, ib, ia).uv(u0, v1).uv2(light).endVertex();
		vc.vertex(mat, x1, y1, 0).color(ir, ig, ib, ia).uv(u1, v1).uv2(light).endVertex();
		vc.vertex(mat, x1, y, 0).color(ir, ig, ib, ia).uv(u1, v0).uv2(light).endVertex();
	}

	private static float clamp01(float v) {
		if (v < 0f) return 0f;
		return v > 1f ? 1f : v;
	}

	/**
	 * 任意四角贴图。角序与 {@link #quad} 相同，UV 从左上顺时针到右上。
	 * 已组装结构每帧只贴这一张，旋转靠四个角，不逐块变换。
	 */
	public static void blitQuad(GuiGraphics g, ResourceLocation tex,
			float x0, float y0, float x1, float y1, float x2, float y2, float x3, float y3,
			float r, float gch, float b, float a) {
		if (g == null || tex == null) return;
		Matrix4f mat = g.pose().last().pose();
		VertexConsumer vc = g.bufferSource().getBuffer(RenderType.textSeeThrough(tex));
		int light = 0xF000F0;
		int ir = (int) (clamp01(r) * 255f);
		int ig = (int) (clamp01(gch) * 255f);
		int ib = (int) (clamp01(b) * 255f);
		int ia = (int) (clamp01(a) * 255f);
		vc.vertex(mat, x0, y0, 0).color(ir, ig, ib, ia).uv(0f, 0f).uv2(light).endVertex();
		vc.vertex(mat, x1, y1, 0).color(ir, ig, ib, ia).uv(1f, 0f).uv2(light).endVertex();
		vc.vertex(mat, x2, y2, 0).color(ir, ig, ib, ia).uv(1f, 1f).uv2(light).endVertex();
		vc.vertex(mat, x3, y3, 0).color(ir, ig, ib, ia).uv(0f, 1f).uv2(light).endVertex();
	}

	public static void restoreAfterGuiMesh() {
		try {
			RenderSystem.setShaderColor(1f, 1f, 1f, 1f);
			RenderSystem.enableBlend();
			RenderSystem.defaultBlendFunc();
			RenderSystem.disableDepthTest();
		} catch (Throwable ignored) {
		}
	}
}
