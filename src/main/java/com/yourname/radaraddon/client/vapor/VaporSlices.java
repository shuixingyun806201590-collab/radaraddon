package com.yourname.radaraddon.client.vapor;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.VertexFormat;
import com.yourname.radaraddon.client.ImmediateMeshGuard;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;

import java.util.HashMap;
import java.util.Map;

/**
 * VAPOR-3D volume without a custom shader (the fallback where the ray-march program cannot run): the density grid drawn as
 * slices along whichever grid axis faces the camera most, back to front. Without a pack each slice is one textured quad (alpha
 * = density). Under a pack the world buffer draws with the pack's entity-solid program, which keeps vertex alpha but not the
 * texture's (container BSL round, 11-24: textured slices showed as whole tinted rectangles), so there every slice is split
 * into its grid cells with the density in the corners' vertex alpha, empty cells skipped. Render thread only.
 */
final class VaporSlices {
	private static final Map<Long, VaporSliceTexture> TEXTURES = new HashMap<>();
	private static final ImmediateMeshGuard MESH = ImmediateMeshGuard.worldColor("vaporSlices", 65536);

	private VaporSlices() {}

	static void draw(VaporAeroResult r, double[] f, Vec3 cam, Matrix4f mat, float opacity, float light, long id, boolean pack) {
		VaporField fd = r.field;
		if (fd.total() <= 0 || !MESH.tryEnter()) return;
		int oldTexture = RenderSystem.getShaderTexture(0);
		try {
			VaporSliceTexture tex = pack ? null : TEXTURES.computeIfAbsent(id, k -> new VaporSliceTexture());
			if (tex != null) tex.update(fd);
			// grid index -> camera-relative world
			double[] m = new double[9];
			double[][] e = {r.ex, r.ey, r.ez};
			for (int a = 0; a < 3; a++) for (int c = 0; c < 3; c++) m[a * 3 + c] = (f[3 + c] * e[a][0] + f[6 + c] * e[a][1] + f[9 + c] * e[a][2]) * fd.h;
			double gx = fd.ox / fd.h, gy = fd.oy / fd.h, gz = fd.oz / fd.h;
			double ox = f[0] - cam.x + m[0] * gx + m[3] * gy + m[6] * gz, oy = f[1] - cam.y + m[1] * gx + m[4] * gy + m[7] * gz,
					oz = f[2] - cam.z + m[2] * gx + m[5] * gy + m[8] * gz;
			int[] n = {fd.nx, fd.ny, fd.nz};
			// view direction from the camera to the grid centre, in grid axes: the slices face the dominant one
			double cx = ox + (m[0] * n[0] + m[3] * n[1] + m[6] * n[2]) * .5, cy = oy + (m[1] * n[0] + m[4] * n[1] + m[7] * n[2]) * .5,
					cz = oz + (m[2] * n[0] + m[5] * n[1] + m[8] * n[2]) * .5;
			int axis = 0;
			double best = -1, dirSign = 1;
			for (int a = 0; a < 3; a++) {
				double ax = m[a * 3], ay = m[a * 3 + 1], az = m[a * 3 + 2], len = Math.sqrt(ax * ax + ay * ay + az * az);
				double d = (cx * ax + cy * ay + cz * az) / Math.max(1e-9, len);
				if (Math.abs(d) > best) { best = Math.abs(d); axis = a; dirSign = Math.signum(d); }
			}
			int b = axis == 0 ? 2 : 0, c = axis == 1 ? 2 : 1;
			float stepAlpha = (float) Math.min(1, (1 - Math.exp(-2.4 * fd.h)) / Math.max(1e-3, fd.h) * fd.h * 1.15) * opacity;
			int shade = (int) (248 * light);
			RenderSystem.enableBlend();
			RenderSystem.defaultBlendFunc();
			RenderSystem.enableDepthTest();
			RenderSystem.depthMask(false);
			RenderSystem.disableCull();
			RenderSystem.setShader(net.minecraft.client.renderer.GameRenderer::getPositionTexColorShader);
			if (pack || tex == null) {
				// no texture under a pack: the density goes into vertex alpha (crash fix: tex is null here, container BSL 11-24)
				cells(fd, null, axis, b, c, n, dirSign, m, ox, oy, oz, mat, stepAlpha, shade);
				return;
			}
			RenderSystem.setShaderTexture(0, tex.tex[axis].getId());
			BufferBuilder out = MESH.beginWorldTexture(VertexFormat.Mode.QUADS);
			int tiles = tex.tilesX[axis], rows = (n[axis] + tiles - 1) / tiles;
			float tw = 1f / tiles, th = 1f / rows;
			int[] g = new int[3];
			double[] p = new double[3];
			for (int k = 0; k < n[axis]; k++) {
				// back to front: farthest slice first
				int s = dirSign > 0 ? n[axis] - 1 - k : k;
				float u0 = (s % tiles) * tw + .5f / (tiles * n[b]), v0 = (s / tiles) * th + .5f / (rows * n[c]);
				float u1 = u0 + tw - 1f / (tiles * n[b]), v1 = v0 + th - 1f / (rows * n[c]);
				int[][] corners = {{0, 0}, {n[b] - 1, 0}, {n[b] - 1, n[c] - 1}, {0, n[c] - 1}};
				float[][] uv = {{u0, v0}, {u1, v0}, {u1, v1}, {u0, v1}};
				for (int q = 0; q < 4; q++) {
					g[axis] = s;
					g[b] = corners[q][0];
					g[c] = corners[q][1];
					p[0] = ox + m[0] * g[0] + m[3] * g[1] + m[6] * g[2];
					p[1] = oy + m[1] * g[0] + m[4] * g[1] + m[7] * g[2];
					p[2] = oz + m[2] * g[0] + m[5] * g[1] + m[8] * g[2];
					out.vertex(mat, (float) p[0], (float) p[1], (float) p[2]).uv(uv[q][0], uv[q][1]).color(shade, shade, Math.min(255, shade + 6),
							(int) (255 * Math.min(1, stepAlpha))).endVertex();
				}
			}
			MESH.drawIfBuilding();
		} finally {
			RenderSystem.setShaderTexture(0, oldTexture);
			RenderSystem.depthMask(true);
			RenderSystem.enableCull();
			RenderSystem.disableBlend();
			MESH.exit();
		}
	}

	/** Pack path: every slice as its grid cells, untextured, density in the vertex alpha. */
	private static void cells(VaporField fd, VaporSliceTexture unused, int axis, int b, int c, int[] n, double dirSign, double[] m,
			double ox, double oy, double oz, Matrix4f mat, float stepAlpha, int shade) {
		RenderSystem.setShader(net.minecraft.client.renderer.GameRenderer::getPositionColorShader);
		BufferBuilder out = MESH.begin(VertexFormat.Mode.QUADS, com.mojang.blaze3d.vertex.DefaultVertexFormat.POSITION_COLOR);
		int[] g = new int[3];
		int[][] corner = {{0, 0}, {1, 0}, {1, 1}, {0, 1}};
		float[] al = new float[4];
		for (int k = 0; k < n[axis]; k++) {
			int s = dirSign > 0 ? n[axis] - 1 - k : k;
			g[axis] = s;
			for (int j = 0; j < n[c] - 1; j++) for (int i = 0; i < n[b] - 1; i++) {
				float sum = 0;
				for (int q = 0; q < 4; q++) {
					g[b] = i + corner[q][0];
					g[c] = j + corner[q][1];
					al[q] = fd.density[fd.index(g[0], g[1], g[2])] * stepAlpha;
					sum += al[q];
				}
				if (sum < .004f) continue;
				for (int q = 0; q < 4; q++) {
					g[b] = i + corner[q][0];
					g[c] = j + corner[q][1];
					float x = (float) (ox + m[0] * g[0] + m[3] * g[1] + m[6] * g[2]), y = (float) (oy + m[1] * g[0] + m[4] * g[1] + m[7] * g[2]),
							z = (float) (oz + m[2] * g[0] + m[5] * g[1] + m[8] * g[2]);
					out.vertex(mat, x, y, z).color(shade, shade, Math.min(255, shade + 6), (int) (255 * Math.max(0, Math.min(1, al[q])))).endVertex();
				}
			}
		}
		MESH.drawIfBuilding();
	}

	static void release(long id) {
		VaporSliceTexture t = TEXTURES.remove(id);
		if (t != null) t.close();
	}

	static void clear() {
		for (VaporSliceTexture t : TEXTURES.values()) t.close();
		TEXTURES.clear();
	}
}
