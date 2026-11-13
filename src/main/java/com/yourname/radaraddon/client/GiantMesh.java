package com.yourname.radaraddon.client;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import org.joml.Matrix3f;
import org.joml.Matrix4f;

/**
 * GT-1 巨型履带部件网格（art/track/giant.py 导出的 assets/radaraddon/giant_track/*.json：方块 from / to / 枢轴 / 绕 x、y、z 转角 / 纯色贴图格中心）：
 * 读入时就转成四边形（模型 px，画时整体缩 1/16），每面一个法线，四个角同一个 uv（纯色）。
 */
public final class GiantMesh {
	private static final int[][] FACES = {
			{0, 4, 6, 2}, {1, 3, 7, 5},   // -x, +x
			{0, 1, 5, 4}, {2, 6, 7, 3},   // -y, +y
			{0, 2, 3, 1}, {4, 5, 7, 6}};  // -z, +z
	private static final float[][] NORMALS = {{-1, 0, 0}, {1, 0, 0}, {0, -1, 0}, {0, 1, 0}, {0, 0, -1}, {0, 0, 1}};

	final int quads;
	final float[] pos, nrm, uv;

	private GiantMesh(int quads, float[] pos, float[] nrm, float[] uv) {
		this.quads = quads;
		this.pos = pos;
		this.nrm = nrm;
		this.uv = uv;
	}

	static GiantMesh parse(JsonObject root) {
		JsonArray tex = root.getAsJsonArray("tex");
		float tw = tex.get(0).getAsFloat(), th = tex.get(1).getAsFloat();
		JsonArray cubes = root.getAsJsonArray("cubes");
		int n = cubes.size() * 6;
		float[] pos = new float[n * 12], nrm = new float[n * 3], uv = new float[n * 2];
		int q = 0;
		for (JsonElement e : cubes) {
			JsonObject c = e.getAsJsonObject();
			float[] lo = vec(c.getAsJsonArray("from")), hi = vec(c.getAsJsonArray("to")), pv = vec(c.getAsJsonArray("pv")), rot = vec(c.getAsJsonArray("rot"));
			float[] cuv = vec(c.getAsJsonArray("uv"));
			float[][] corner = new float[8][];
			for (int i = 0; i < 8; i++) {
				float[] p = {(i & 1) != 0 ? hi[0] : lo[0], (i & 2) != 0 ? hi[1] : lo[1], (i & 4) != 0 ? hi[2] : lo[2]};
				corner[i] = rotate(p, pv, rot);
			}
			for (int f = 0; f < 6; f++) {
				for (int k = 0; k < 4; k++) System.arraycopy(corner[FACES[f][k]], 0, pos, q * 12 + k * 3, 3);
				float[] nn = rotate(NORMALS[f].clone(), new float[3], rot);
				System.arraycopy(nn, 0, nrm, q * 3, 3);
				uv[q * 2] = cuv[0] / tw;
				uv[q * 2 + 1] = cuv[1] / th;
				q++;
			}
		}
		return new GiantMesh(q, pos, nrm, uv);
	}

	private static float[] vec(JsonArray a) {
		float[] v = new float[a.size()];
		for (int i = 0; i < v.length; i++) v[i] = a.get(i).getAsFloat();
		return v;
	}

	/** 绕枢轴依次转 x、y、z（度；数据里每块只有一个非零）。 */
	private static float[] rotate(float[] p, float[] pv, float[] rotDeg) {
		double x = p[0] - pv[0], y = p[1] - pv[1], z = p[2] - pv[2];
		if (rotDeg[0] != 0) {
			double a = Math.toRadians(rotDeg[0]), c = Math.cos(a), s = Math.sin(a), ny = y * c - z * s, nz = y * s + z * c;
			y = ny;
			z = nz;
		}
		if (rotDeg[1] != 0) {
			double a = Math.toRadians(rotDeg[1]), c = Math.cos(a), s = Math.sin(a), nx = x * c + z * s, nz = -x * s + z * c;
			x = nx;
			z = nz;
		}
		if (rotDeg[2] != 0) {
			double a = Math.toRadians(rotDeg[2]), c = Math.cos(a), s = Math.sin(a), nx = x * c - y * s, ny = x * s + y * c;
			x = nx;
			y = ny;
		}
		return new float[]{(float) (x + pv[0]), (float) (y + pv[1]), (float) (z + pv[2])};
	}

	/** 按当前姿态画（模型 px：调用方先缩 1/16）。 */
	void draw(PoseStack.Pose pose, VertexConsumer vc, int light, int overlay) {
		Matrix4f m = pose.pose();
		Matrix3f nm = pose.normal();
		for (int q = 0; q < quads; q++) {
			float u = uv[q * 2], v = uv[q * 2 + 1], nx = nrm[q * 3], ny = nrm[q * 3 + 1], nz = nrm[q * 3 + 2];
			for (int k = 0; k < 4; k++) {
				int o = q * 12 + k * 3;
				vc.vertex(m, pos[o], pos[o + 1], pos[o + 2]).color(255, 255, 255, 255).uv(u, v).overlayCoords(overlay).uv2(light)
						.normal(nm, nx, ny, nz).endVertex();
			}
		}
	}
}
