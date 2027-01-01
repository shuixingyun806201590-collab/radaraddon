package com.yourname.radaraddon.client;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import org.joml.Matrix3f;
import org.joml.Matrix4f;

/**
 * GT-1 巨型履带部件网格（art/track/giant.py bake 导出的 assets/radaraddon/giant_track/*.json）：四边形扁平数组，每个 23 个数 =
 * 4 × (x, y, z, u, v)（模型 px；uv 已按贴图集归一，像素阴影 / 轮面圆图按位置贴，见 giant.py）+ 法线。画时整体缩 1/16。
 */
public final class GiantMesh {
	private static final boolean FUSED = org.joml.Options.USE_MATH_FMA && GiantVertexMath.fused();

	private static float fma(float x, float y, float z) {
		return FUSED ? Math.fma(x, y, z) : x * y + z;
	}

	final int quads;
	final float[] pos, nrm, uv;
	// Classify wheel quads once, so the two banks can peel off the axle independently.
	private final byte[] bank;
	private final GiantBoxMesh boxes;

	private GiantMesh(int quads, float[] pos, float[] nrm, float[] uv) {
		this.quads = quads;
		this.pos = pos;
		this.nrm = nrm;
		this.uv = uv;
		bank = new byte[quads];
		for (int q = 0; q < quads; q++) {
			double radius2 = 0, x = 0;
			for (int o = q * 12; o < q * 12 + 12; o += 3) {
				x += pos[o];
				radius2 = Math.max(radius2, pos[o + 1] * pos[o + 1] + pos[o + 2] * pos[o + 2]);
			}
			bank[q] = (byte) (radius2 <= 10 || Math.abs(x / 4 - 32) < 1 ? 0 : x < 128 ? -1 : 1);
		}
		boxes = GiantBoxMesh.of(this);
	}

	static GiantMesh parse(JsonObject root) {
		JsonArray q = root.getAsJsonArray("quads");
		int n = q.size() / 23;
		float[] pos = new float[n * 12], nrm = new float[n * 3], uv = new float[n * 8];
		for (int k = 0; k < n; k++) {
			int o = k * 23;
			for (int c = 0; c < 4; c++) {
				for (int i = 0; i < 3; i++) pos[k * 12 + c * 3 + i] = q.get(o + c * 5 + i).getAsFloat();
				uv[k * 8 + c * 2] = q.get(o + c * 5 + 3).getAsFloat();
				uv[k * 8 + c * 2 + 1] = q.get(o + c * 5 + 4).getAsFloat();
			}
			for (int i = 0; i < 3; i++) nrm[k * 3 + i] = q.get(o + 20 + i).getAsFloat();
		}
		return new GiantMesh(n, pos, nrm, uv);
	}

	/** 按当前姿态画（模型 px：调用方先缩 1/16）。 */
	void draw(PoseStack.Pose pose, VertexConsumer vc, int light, int overlay) {
		draw(pose, vc, light, overlay, 255);
	}

	/** 同上，GT-1 R1 {@code shade} = 顶点灰度 0..255（受损压暗）。 */
	void draw(PoseStack.Pose pose, VertexConsumer vc, int light, int overlay, int shade) {
		drawBank(pose, vc, light, overlay, shade, 2);
	}

	/** Only assembled, closed pieces in the normal opaque world pass qualify. */
	void drawPart(PoseStack.Pose pose, VertexConsumer vc, int light, int overlay, int shade, boolean opaque) {
		drawPart(pose, vc, light, overlay, shade, opaque, false);
	}

	void drawPart(PoseStack.Pose pose, VertexConsumer vc, int light, int overlay, int shade, boolean opaque, boolean inside) {
		if (opaque && boxes != null && boxes.draw(pose.pose(), pose.normal(),
				com.mojang.blaze3d.systems.RenderSystem.getModelViewMatrix(),
				com.mojang.blaze3d.systems.RenderSystem.getProjectionMatrix(), vc, light, overlay, shade, inside)) return;
		draw(pose, vc, light, overlay, shade);
	}

	void drawBank(PoseStack.Pose pose, VertexConsumer vc, int light, int overlay, int shade, int piece) {
		if (piece == 2 && boxes != null) {
			boxes.emit(pose.pose(), pose.normal(), vc, light, overlay, shade, false);
			return;
		}
		float c = Math.max(0, Math.min(255, shade)) / 255f;
		Matrix4f m = pose.pose();
		Matrix3f nm = pose.normal();
		float m00=m.m00(), m10=m.m10(), m20=m.m20(), m30=m.m30();
		float m01=m.m01(), m11=m.m11(), m21=m.m21(), m31=m.m31();
		float m02=m.m02(), m12=m.m12(), m22=m.m22(), m32=m.m32();
		float n00=nm.m00(), n10=nm.m10(), n20=nm.m20();
		float n01=nm.m01(), n11=nm.m11(), n21=nm.m21();
		float n02=nm.m02(), n12=nm.m12(), n22=nm.m22();
		for (int q = 0; q < quads; q++) {
			if (piece != 2 && bank[q] != piece) continue;
			float nx = nrm[q * 3], ny = nrm[q * 3 + 1], nz = nrm[q * 3 + 2];
			// Preserve the original matrix operand order and consumer rounding.
			float ax = fma(n00, nx, fma(n10, ny, n20 * nz));
			float ay = fma(n01, nx, fma(n11, ny, n21 * nz));
			float az = fma(n02, nx, fma(n12, ny, n22 * nz));
			for (int k = 0; k < 4; k++) {
				int o = q * 12 + k * 3, t = q * 8 + k * 2;
				float x = pos[o], y = pos[o+1], z = pos[o+2];
				vc.vertex(fma(m00, x, fma(m10, y, fma(m20, z, m30))),
						fma(m01, x, fma(m11, y, fma(m21, z, m31))),
						fma(m02, x, fma(m12, y, fma(m22, z, m32))),
						c, c, c, 1, uv[t], uv[t+1], overlay, light, ax, ay, az);
			}
		}
	}
}
