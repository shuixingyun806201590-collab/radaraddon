package com.yourname.radaraddon.client.vapor;

import java.util.Arrays;

/** VAPOR-3D: a triangle soup (aero-frame positions, unit normals), filled by {@link VaporTets}. Plain data. */
public final class VaporMesh {
	public float[] pos, normal;
	public int triangles;

	VaporMesh(int capacity) {
		pos = new float[capacity * 9];
		normal = new float[capacity * 9];
	}

	boolean add(float[] x, float[] y, float[] z, float[] nx, float[] ny, float[] nz, int a, int b, int c) {
		if ((triangles + 1) * 9 > pos.length) {
			pos = Arrays.copyOf(pos, pos.length * 2);
			normal = Arrays.copyOf(normal, normal.length * 2);
		}
		int o = triangles * 9;
		for (int v : new int[]{a, b, c}) {
			pos[o] = x[v]; pos[o + 1] = y[v]; pos[o + 2] = z[v];
			float l = (float) Math.sqrt(nx[v] * nx[v] + ny[v] * ny[v] + nz[v] * nz[v]);
			if (l < 1e-6f) { normal[o] = 0; normal[o + 1] = 1; normal[o + 2] = 0; }
			else { normal[o] = nx[v] / l; normal[o + 1] = ny[v] / l; normal[o + 2] = nz[v] / l; }
			o += 3;
		}
		triangles++;
		return true;
	}
}
