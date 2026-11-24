package com.yourname.radaraddon.client.vapor;

/**
 * VAPOR-3D: iso-surface of a {@link VaporField} by marching tetrahedra (six tetrahedra per cell sharing the 0–6 diagonal, so no
 * 256-case tables). Triangles in aero-frame blocks with per-vertex normals pointing out of the cloud (minus the density
 * gradient). Pure algorithm.
 */
public final class VaporTets {
	private static final int[][] CORNER = {{0, 0, 0}, {1, 0, 0}, {1, 1, 0}, {0, 1, 0}, {0, 0, 1}, {1, 0, 1}, {1, 1, 1}, {0, 1, 1}};
	private static final int[][] TETS = {{0, 5, 1, 6}, {0, 1, 2, 6}, {0, 2, 3, 6}, {0, 3, 7, 6}, {0, 7, 4, 6}, {0, 4, 5, 6}};

	private VaporTets() {}

	/** Triangles of the {@code iso} surface, at most {@code maxTriangles}. */
	public static VaporMesh extract(VaporField f, float iso, int maxTriangles) {
		VaporMesh m = new VaporMesh(Math.min(maxTriangles, 4096));
		float[] gx = new float[f.density.length], gy = new float[f.density.length], gz = new float[f.density.length];
		for (int k = 0; k < f.nz; k++) for (int j = 0; j < f.ny; j++) for (int i = 0; i < f.nx; i++) {
			int c = f.index(i, j, k);
			gx[c] = f.at(i + 1, j, k) - f.at(i - 1, j, k);
			gy[c] = f.at(i, j + 1, k) - f.at(i, j - 1, k);
			gz[c] = f.at(i, j, k + 1) - f.at(i, j, k - 1);
		}
		float[] cv = new float[8];
		int[] ci = new int[8];
		float[] px = new float[4], py = new float[4], pz = new float[4], nx = new float[4], ny = new float[4], nz = new float[4];
		for (int k = 0; k < f.nz - 1; k++) for (int j = 0; j < f.ny - 1; j++) for (int i = 0; i < f.nx - 1; i++) {
			boolean any = false, all = true;
			for (int q = 0; q < 8; q++) {
				ci[q] = f.index(i + CORNER[q][0], j + CORNER[q][1], k + CORNER[q][2]);
				cv[q] = f.density[ci[q]];
				boolean in = cv[q] >= iso;
				any |= in;
				all &= in;
			}
			if (!any || all) continue;
			for (int[] t : TETS) {
				int mask = 0;
				for (int q = 0; q < 4; q++) if (cv[t[q]] >= iso) mask |= 1 << q;
				if (mask == 0 || mask == 15) continue;
				int ins = Integer.bitCount(mask);
				// collect the crossing points on the tetrahedron's edges between inside and outside corners
				int n = 0;
				for (int a = 0; a < 4; a++) for (int b = a + 1; b < 4; b++) {
					boolean ia = (mask >> a & 1) != 0, ib = (mask >> b & 1) != 0;
					if (ia == ib) continue;
					int ca = t[a], cb = t[b];
					float s = (iso - cv[ca]) / (cv[cb] - cv[ca]);
					px[n] = (float) (f.ox + (i + CORNER[ca][0] + (CORNER[cb][0] - CORNER[ca][0]) * s) * f.h);
					py[n] = (float) (f.oy + (j + CORNER[ca][1] + (CORNER[cb][1] - CORNER[ca][1]) * s) * f.h);
					pz[n] = (float) (f.oz + (k + CORNER[ca][2] + (CORNER[cb][2] - CORNER[ca][2]) * s) * f.h);
					nx[n] = -(gx[ci[ca]] + (gx[ci[cb]] - gx[ci[ca]]) * s);
					ny[n] = -(gy[ci[ca]] + (gy[ci[cb]] - gy[ci[ca]]) * s);
					nz[n] = -(gz[ci[ca]] + (gz[ci[cb]] - gz[ci[ca]]) * s);
					n++;
				}
				if (ins == 2 && n == 4) {
					// edges were collected in order (01,02,03,12,13,23) minus the same-side ones: points 0,1,3,2 go around
					if (!m.add(px, py, pz, nx, ny, nz, 0, 1, 3) || !m.add(px, py, pz, nx, ny, nz, 0, 3, 2)) return m;
				} else if (n == 3) {
					if (!m.add(px, py, pz, nx, ny, nz, 0, 1, 2)) return m;
				}
				if (m.triangles >= maxTriangles) return m;
			}
		}
		return m;
	}
}
