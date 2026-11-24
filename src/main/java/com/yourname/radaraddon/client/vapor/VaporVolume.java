package com.yourname.radaraddon.client.vapor;

import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.pipeline.TextureTarget;
import com.mojang.blaze3d.platform.GlStateManager;
import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.BufferUploader;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.Tesselator;
import com.mojang.blaze3d.vertex.VertexFormat;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.ShaderInstance;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix3f;
import org.joml.Matrix4f;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL30;

import java.util.HashMap;
import java.util.Map;

/**
 * VAPOR-3D volume mode (card §2): the condensation field packed into an atlas of y slices (alpha = density), ray-marched by
 * {@code vapor_volume} inside the grid's box, clipped by a copy of the scene depth so the wing and the ground hide what lies
 * behind them. Only without a shader pack (the caller falls back to mesh mode). Render thread only.
 */
final class VaporVolume {
	private static final Map<Long, VaporVolumeTexture> TEXTURES = new HashMap<>();
	private static TextureTarget depth;
	private static boolean broken;

	private VaporVolume() {}

	static boolean ready() {
		return !broken && VaporShaders.volume() != null;
	}

	/**
	 * Once per frame before any volume draw: copies the scene depth (review: once a frame, not per aircraft). False when the
	 * current target is not the main one (a nested render, or Fabulous graphics' particle target): the caller uses mesh then.
	 */
	static boolean beginFrame() {
		Minecraft mc = Minecraft.getInstance();
		RenderTarget main = mc.getMainRenderTarget();
		int prevDraw = GL11.glGetInteger(GL30.GL_DRAW_FRAMEBUFFER_BINDING), prevRead = GL11.glGetInteger(GL30.GL_READ_FRAMEBUFFER_BINDING);
		if (main == null || !main.useDepth || prevDraw != main.frameBufferId) return false;
		int[] vp = new int[4];
		GL11.glGetIntegerv(GL11.GL_VIEWPORT, vp);
		try {
			if (depth == null || depth.width != main.width || depth.height != main.height) {
				if (depth != null) depth.destroyBuffers();
				depth = new TextureTarget(Math.max(1, main.width), Math.max(1, main.height), true, Minecraft.ON_OSX);
			}
			depth.copyDepthFrom(main);
			return true;
		} catch (Throwable t) {
			broken = true;
			WingScan.LOG.warn("[VAPOR] volume mode: cannot copy the scene depth, using mesh mode", t);
			return false;
		} finally {
			GlStateManager._glBindFramebuffer(GL30.GL_DRAW_FRAMEBUFFER, prevDraw);
			GlStateManager._glBindFramebuffer(GL30.GL_READ_FRAMEBUFFER, prevRead);
			GlStateManager._viewport(vp[0], vp[1], vp[2], vp[3]);
		}
	}

	/** Review 3D-4: frees an aircraft's atlas when the aircraft is forgotten. */
	static void release(long id) {
		VaporVolumeTexture t = TEXTURES.remove(id);
		if (t != null) t.close();
	}

	/** Draws aircraft {@code id}'s field {@code r} placed by the main part's render frame {@code f}. */
	static void draw(VaporAeroResult r, double[] f, Vec3 cam, Matrix4f pose, float opacity, float light, long id, float seconds, float detail) {
		VaporField fd = r.field;
		if (fd.total() <= 0) return;
		ShaderInstance shader = VaporShaders.volume();
		if (shader == null || depth == null) return;
		VaporVolumeTexture tex = TEXTURES.computeIfAbsent(id, k -> new VaporVolumeTexture());
		tex.update(fd);
		// grid index -> camera-relative world: origin and one grid step along each aero axis
		double[] m = new double[9];
		double[][] e = {r.ex, r.ey, r.ez};
		for (int a = 0; a < 3; a++) for (int c = 0; c < 3; c++) m[a * 3 + c] = (f[3 + c] * e[a][0] + f[6 + c] * e[a][1] + f[9 + c] * e[a][2]) * fd.h;
		double gx = fd.ox / fd.h, gy = fd.oy / fd.h, gz = fd.oz / fd.h;
		double ox = f[0] - cam.x + m[0] * gx + m[3] * gy + m[6] * gz;
		double oy = f[1] - cam.y + m[1] * gx + m[4] * gy + m[7] * gz;
		double oz = f[2] - cam.z + m[2] * gx + m[5] * gy + m[8] * gz;
		Matrix3f toWorld = new Matrix3f((float) m[0], (float) m[1], (float) m[2], (float) m[3], (float) m[4], (float) m[5], (float) m[6], (float) m[7], (float) m[8]);
		Matrix3f toGrid = new Matrix3f(toWorld).invert();
		org.joml.Vector3f sun = new org.joml.Vector3f(.35f, .85f, .4f).normalize();
		toGrid.transform(sun).normalize();
		Matrix4f mv = new Matrix4f(RenderSystem.getModelViewMatrix()).mul(pose);
		shader.safeGetUniform("VolumeMV").set(mv);
		shader.safeGetUniform("ToGrid").set(toGrid);
		shader.safeGetUniform("GridOrigin").set((float) ox, (float) oy, (float) oz);
		shader.safeGetUniform("GridSize").set((float) fd.nx, (float) fd.ny, (float) fd.nz);
		shader.safeGetUniform("AtlasTiles").set((float) tex.tilesX, (float) tex.tilesY);
		shader.safeGetUniform("Opacity").set(opacity);
		shader.safeGetUniform("Light").set(light);
		shader.safeGetUniform("SunGrid").set(sun.x, sun.y, sun.z);
		shader.safeGetUniform("Seconds").set(seconds % 1000f);
		shader.safeGetUniform("Detail").set(detail);
		int oldTex0 = RenderSystem.getShaderTexture(0), oldTex1 = RenderSystem.getShaderTexture(1);
		try {
			RenderSystem.setShader(() -> shader);
			RenderSystem.setShaderTexture(0, tex.texture.getId());
			RenderSystem.setShaderTexture(1, depth.getDepthTextureId());
			RenderSystem.enableBlend();
			RenderSystem.defaultBlendFunc();
			RenderSystem.disableDepthTest();
			RenderSystem.depthMask(false);
			RenderSystem.enableCull();
			GL11.glCullFace(GL11.GL_FRONT); // back faces: one fragment per pixel, also with the camera inside the box
			BufferBuilder b = Tesselator.getInstance().getBuilder();
			b.begin(VertexFormat.Mode.TRIANGLES, DefaultVertexFormat.POSITION);
			double ex = fd.nx - 1, ey = fd.ny - 1, ez = fd.nz - 1;
			double[][] corner = new double[8][];
			for (int k = 0; k < 8; k++) {
				double a = (k & 1) * ex, bb = (k >> 1 & 1) * ey, c = (k >> 2 & 1) * ez;
				corner[k] = new double[]{ox + m[0] * a + m[3] * bb + m[6] * c, oy + m[1] * a + m[4] * bb + m[7] * c, oz + m[2] * a + m[5] * bb + m[8] * c};
			}
			int[][] faces = {{0, 2, 3, 1}, {4, 5, 7, 6}, {0, 1, 5, 4}, {2, 6, 7, 3}, {0, 4, 6, 2}, {1, 3, 7, 5}};
			for (int[] q : faces) for (int v : new int[]{q[0], q[1], q[2], q[0], q[2], q[3]})
				b.vertex(corner[v][0], corner[v][1], corner[v][2]).endVertex();
			BufferUploader.drawWithShader(b.end());
		} finally {
			GL11.glCullFace(GL11.GL_BACK);
			RenderSystem.enableDepthTest();
			RenderSystem.depthMask(true);
			RenderSystem.setShaderTexture(0, oldTex0);
			RenderSystem.setShaderTexture(1, oldTex1);
		}
	}

	static void clear() {
		for (VaporVolumeTexture t : TEXTURES.values()) t.close();
		TEXTURES.clear();
	}
}
