package com.yourname.radaraddon.dhground.client;

import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.BufferUploader;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.Tesselator;
import com.mojang.blaze3d.vertex.VertexFormat;
import com.mojang.blaze3d.vertex.VertexSorting;
import com.yourname.radaraddon.dhground.DhGroundMeshMath;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.client.renderer.texture.DynamicTexture;
import org.joml.Matrix4f;
import org.lwjgl.opengl.GL11;

/**
 * FAR-MESH ⑩ (PL-025 §8, plan agreed with Fable 11-24; meshClouds, off by default): a far cloud layer of our own, a flat ring at
 * the cloud base (meshCloudY) from beyond vanilla's clouds out to the mesh's edge, bent with the made-up planet like the mesh.
 * Its cover a made-up pattern (value noise, two octaves, not the world's seed), drifting; colour by the sky's light, gone into
 * the haze the farther. Drawn after the mesh, tested against its depth (mountains in front), not written. Vanilla's clouds are
 * left as they are (hiding them high up is a later step). Top-level (project rule); render thread.
 */
final class DhGroundMeshClouds {
	private DhGroundMeshClouds() {
	}

	/** Texels of the cover pattern a side, and blocks a texel: the pattern repeats every SIZE * TEXEL blocks. */
	static final int SIZE = 256, TEXEL = 96;
	static final int RINGS = 28, AROUND = 72;
	private static DynamicTexture cover;
	/** Bench (r8's straight-edged sheet low down): -Dradaraddon.farmesh.cloudDebug=true draws each vertex in its uv (red, green) and ring (blue), opaque, no texture. */
	private static final boolean DEBUG = Boolean.getBoolean("radaraddon.farmesh.cloudDebug");

	/** `cloudY` the base; `curve` the mesh's FarCurve (1 / 2R scaled); `reach` the mesh's edge; `haze` its colour, `hazeL` its length. */
	static void draw(Matrix4f pose, Matrix4f projection, double camX, double camY, double camZ, double cloudY, double curve, double reach,
		float[] fog, float[] haze, double hazeL, double time, float rain) {
		if (cover == null) cover = make();
		double inner = Math.max(256, Minecraft.getInstance().options.getEffectiveRenderDistance() * 16.0), fadeIn = inner * 1.4;
		if (reach <= fadeIn) return;
		double period = (double) SIZE * TEXEL;
		double u0 = frac((camX + 5 * time) / period), v0 = frac((camZ + 3 * time) / period);
		float lum = 0.2126f * fog[0] + 0.7152f * fog[1] + 0.0722f * fog[2];
		float day = Math.max(0.08f, Math.min(1f, lum / 0.75f));
		boolean above = camY > cloudY;
		// (lit tops from above; from below their undersides, greyer; darker in rain)
		float base = (above ? 0.97f : 0.80f) * day * (1 - 0.35f * rain);
		double y = cloudY - camY, cloudL = 2 * hazeL;
		RenderSystem.backupProjectionMatrix();
		RenderSystem.setProjectionMatrix(projection, VertexSorting.DISTANCE_TO_ORIGIN);
		RenderSystem.setShader(DEBUG ? GameRenderer::getPositionColorShader : GameRenderer::getPositionTexColorShader);
		RenderSystem.setShaderTexture(0, cover.getId());
		// (cloud debug 11-24: the straight-edged sheet lay on the line where v passes 1: the texture held at its edge there, not
		// repeated; its wrap set again every draw, on unit 0, whatever set it since)
		RenderSystem.activeTexture(org.lwjgl.opengl.GL13.GL_TEXTURE0);
		RenderSystem.bindTexture(cover.getId());
		GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_WRAP_S, GL11.GL_REPEAT);
		GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_WRAP_T, GL11.GL_REPEAT);
		GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MIN_FILTER, GL11.GL_LINEAR);
		GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MAG_FILTER, GL11.GL_LINEAR);
		RenderSystem.enableBlend();
		RenderSystem.defaultBlendFunc();
		RenderSystem.enableDepthTest();
		RenderSystem.depthMask(false);
		RenderSystem.disableCull();
		BufferBuilder bb = Tesselator.getInstance().getBuilder();
		bb.begin(VertexFormat.Mode.QUADS, DEBUG ? DefaultVertexFormat.POSITION_COLOR : DefaultVertexFormat.POSITION_TEX_COLOR);
		for (int i = 0; i < RINGS; i++) {
			double r0 = ring(i, inner, reach), r1 = ring(i + 1, inner, reach);
			for (int k = 0; k < AROUND; k++) {
				double a0 = 2 * Math.PI * k / AROUND, a1 = 2 * Math.PI * (k + 1) / AROUND;
				vertex(bb, pose, r0, a0, y, curve, u0, v0, period, base, haze, cloudL, inner, fadeIn, reach, rain);
				vertex(bb, pose, r1, a0, y, curve, u0, v0, period, base, haze, cloudL, inner, fadeIn, reach, rain);
				vertex(bb, pose, r1, a1, y, curve, u0, v0, period, base, haze, cloudL, inner, fadeIn, reach, rain);
				vertex(bb, pose, r0, a1, y, curve, u0, v0, period, base, haze, cloudL, inner, fadeIn, reach, rain);
			}
		}
		BufferUploader.drawWithShader(bb.end());
		RenderSystem.depthMask(true);
		RenderSystem.disableBlend();
		RenderSystem.restoreProjectionMatrix();
	}

	/** Ring radii, closer together near (geometric from `inner` to `reach`). */
	static double ring(int i, double inner, double reach) {
		return inner * Math.pow(reach / inner, (double) i / RINGS);
	}

	/** Where the curve starts (blocks): DhGroundMesh.curveFrom on composite frames, 0 otherwise (as the mesh's FarCurveFrom). */
	static double curveFrom;

	private static double sink(double r) {
		if (curveFrom <= 0) return r * r;
		double past = Math.max(0, r - curveFrom);
		return past * past;
	}

	private static void vertex(BufferBuilder bb, Matrix4f pose, double r, double a, double y, double curve, double u0, double v0, double period,
		float base, float[] haze, double cloudL, double inner, double fadeIn, double reach, float rain) {
		double x = Math.cos(a) * r, z = Math.sin(a) * r;
		float t = (float) Math.exp(-r / cloudL);
		float alpha = (float) (DhGroundMeshSky.smooth(inner, fadeIn, r) * (1 - DhGroundMeshSky.smooth(0.85 * reach, reach, r)) * Math.min(1, 0.85 + 0.3 * rain));
		if (DEBUG) {
			double u = u0 + x / period, v = v0 + z / period;
			bb.vertex(pose, (float) x, (float) (y - sink(r) * curve), (float) z).color((float) (u - Math.floor(u)), (float) (v - Math.floor(v)), (float) (Math.log(r / inner) / Math.log(reach / inner)), 1f).endVertex();
			return;
		}
		bb.vertex(pose, (float) x, (float) (y - sink(r) * curve), (float) z)
			.uv((float) (u0 + x / period), (float) (v0 + z / period))
			.color(base * t + haze[0] * (1 - t), base * t + haze[1] * (1 - t), base * t + haze[2] * (1 - t), alpha)
			.endVertex();
	}

	private static double frac(double x) {
		return x - Math.floor(x);
	}

	/** The cover pattern: white, its alpha the cover (soft edged patches, about a third of the sky), repeating. */
	private static DynamicTexture make() {
		NativeImage img = new NativeImage(SIZE, SIZE, false);
		for (int i = 0; i < SIZE; i++) {
			for (int j = 0; j < SIZE; j++) {
				double n = 0.55 * value(i / 32.0, j / 32.0, SIZE / 32, 31) + 0.30 * value(i / 16.0, j / 16.0, SIZE / 16, 32) + 0.15 * value(i / 8.0, j / 8.0, SIZE / 8, 33);
				double c = Math.max(0, Math.min(1, (n - 0.08) / 0.35));
				c = c * c * (3 - 2 * c);
				int a = (int) Math.round(255 * c * 0.92);
				img.setPixelRGBA(i, j, a << 24 | 0xFFFFFF);
			}
		}
		DynamicTexture tex = new DynamicTexture(img);
		tex.bind();
		GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MIN_FILTER, GL11.GL_LINEAR);
		GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MAG_FILTER, GL11.GL_LINEAR);
		GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_WRAP_S, GL11.GL_REPEAT);
		GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_WRAP_T, GL11.GL_REPEAT);
		return tex;
	}

	/** Smooth value noise, -1 to 1, repeating every `wrap` lattice cells (the texture repeats without a seam). */
	private static double value(double x, double z, int w, int seed) {
		int ix = (int) Math.floor(x), iz = (int) Math.floor(z);
		double fx = x - ix, fz = z - iz;
		fx = fx * fx * (3 - 2 * fx);
		fz = fz * fz * (3 - 2 * fz);
		double a = h(ix, iz, w, seed), b = h(ix + 1, iz, w, seed), c = h(ix, iz + 1, w, seed), d = h(ix + 1, iz + 1, w, seed);
		return (a + (b - a) * fx) * (1 - fz) + (c + (d - c) * fx) * fz;
	}

	private static double h(int x, int z, int w, int seed) {
		return DhGroundMeshMath.hash(Math.floorMod(x, w) + seed * 7919, Math.floorMod(z, w));
	}

	static void release() {
		if (cover != null) cover.close();
		cover = null;
	}
}
