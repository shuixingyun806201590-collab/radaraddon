package com.yourname.radaraddon.client.vapor;

import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;

/**
 * VAPOR-3D mesh mode (card §2): the condensation field's iso-shells (outer faint, inner dense) shaded by their normals and
 * faded where they turn edge-on to the view, and the tip vortices as 3D tubes of the radius the Lamb–Oseen core gives at each
 * point's age. Triangles, position + texture + colour (the flowing noise texture: under a shader pack only textured geometry
 * keeps its transparency, untextured colour is lifted to at least half opaque), camera-relative; one reused instance, render
 * thread only.
 */
final class VaporSolid {
	static final float[] SHELL_ALPHA = {.16f, .22f, .3f};
	static final int RING = 10;
	/** Seconds for the tip vortex to roll up into its full condensed core. */
	static final double ROLL_UP = .25;
	private static final double[] SUN = norm(new double[]{.35, .85, .4});

	private VertexConsumer out;
	private Matrix4f mat;
	private float light = 1, gain = 1, seconds;
	private float tu, tv;
	/** aero → camera-relative world: origin and the three aero axes in world. */
	private double ox, oy, oz;
	private final double[] m = new double[9];

	VaporSolid begin(VertexConsumer out, Matrix4f mat, float gain, float seconds) {
		this.seconds = seconds;
		this.out = out;
		this.mat = mat;
		this.gain = gain;
		return this;
	}

	void light(float l) { light = l; }

	/** Aero frame of {@code r} placed by the main part's render frame {@code f} (origin + local axes in world), camera {@code cam}. */
	void frame(double[] f, VaporAeroResult r, Vec3 cam) {
		ox = f[0] - cam.x; oy = f[1] - cam.y; oz = f[2] - cam.z;
		double[][] e = {r.ex, r.ey, r.ez};
		for (int a = 0; a < 3; a++) for (int c = 0; c < 3; c++)
			m[a * 3 + c] = f[3 + c] * e[a][0] + f[6 + c] * e[a][1] + f[9 + c] * e[a][2];
	}

	/**
	 * The field's shells at visibility {@code vis}, outermost first, within {@code budget} triangles (review 3D-2: a frame-wide
	 * budget handed out nearest first, so far aircraft keep only the outer shell or none). Returns the triangles used.
	 */
	int shells(VaporAeroResult r, float vis, int budget) {
		int used = 0;
		for (int s = 0; s < r.shells.length; s++) {
			VaporMesh mesh = r.shells[s];
			if (mesh == null) continue;
			if (used + mesh.triangles > budget) break;
			used += mesh.triangles;
			float base = SHELL_ALPHA[s] * vis * gain;
			float[] p = mesh.pos, n = mesh.normal;
			for (int v = 0; v < mesh.triangles * 3; v++) {
				int o = v * 3;
				double x = ox + m[0] * p[o] + m[3] * p[o + 1] + m[6] * p[o + 2];
				double y = oy + m[1] * p[o] + m[4] * p[o + 1] + m[7] * p[o + 2];
				double z = oz + m[2] * p[o] + m[5] * p[o + 1] + m[8] * p[o + 2];
				// noise pinned to the air: stretched along the chord, flowing aft; each shell its own offset
				tu = p[o + 2] / 2.5f + s * .31f;
				tv = (p[o] + p[o + 1] * .6f) / 5f + seconds * (.8f + .25f * s);
				double nx = m[0] * n[o] + m[3] * n[o + 1] + m[6] * n[o + 2];
				double ny = m[1] * n[o] + m[4] * n[o + 1] + m[7] * n[o + 2];
				double nz = m[2] * n[o] + m[5] * n[o + 1] + m[8] * n[o + 2];
				vertex(x, y, z, nx, ny, nz, base);
			}
		}
		return used;
	}

	/** One shaded vertex: brighter towards the sun, transparent where the surface is seen edge-on (soft silhouette). */
	private void vertex(double x, double y, double z, double nx, double ny, double nz, float base) {
		double len = Math.sqrt(x * x + y * y + z * z);
		double facing = len < 1e-6 ? 1 : Math.abs((nx * x + ny * y + nz * z) / len);
		double sun = Math.max(0, nx * SUN[0] + ny * SUN[1] + nz * SUN[2]);
		float a = (float) (base * Math.pow(facing, 2.2));
		float shade = (float) (light * (.78 + .22 * sun));
		int r = (int) (250 * shade), g = (int) (252 * shade), b = (int) (255 * shade);
		out.vertex(mat, (float) x, (float) y, (float) z).uv(tu, tv).color(Math.min(255, r), Math.min(255, g), Math.min(255, b),
				(int) (255 * Math.max(0, Math.min(1, a)))).endVertex();
	}

	/**
	 * A tip vortex as a tube through the trail's world points (newest first), starting at {@code head} (camera-relative, or null).
	 * Radius from {@link VaporAero#tubeRadius} at each point's age; opacity from its core cooling past the dew point.
	 */
	void tube(VaporTrail t, double[] head, Vec3 cam, double now, float vis) {
		// the condensed region is dense in the core and thin at its edge: a faint halo at the full radius, a denser core inside
		tube(t, head, cam, now, vis, 1, .35f);
		tube(t, head, cam, now, vis, .45f, 1f);
	}

	private void tube(VaporTrail t, double[] head, Vec3 cam, double now, float vis, float radiusScale, float alphaScale) {
		int n = t.count + (head != null ? 1 : 0);
		if (n < 2) return;
		double[] px = new double[n], py = new double[n], pz = new double[n], rad = new double[n], al = new double[n];
		int k = 0;
		if (head != null) {
			int i = t.at(0);
			px[0] = head[0]; py[0] = head[1]; pz[0] = head[2];
			rad[0] = 0;
			al[0] = 0;
			k = 1;
		}
		for (int a = 0; a < t.count; a++, k++) {
			int i = t.at(a);
			double age = Math.max(0, (now - t.time[i]) / 20.0);
			px[k] = t.x[i] - cam.x; py[k] = t.y[i] - cam.y; pz[k] = t.z[i] - cam.z;
			// roll-up: the trailing vortex sheet needs about a half span of travel to wind into a core; the condensed thread
			// starts thin and faint at the tip and swells to the Lamb-Oseen radius
			double roll = Math.min(1, age / ROLL_UP);
			roll = roll * roll * (3 - 2 * roll);
			rad[k] = VaporAero.tubeRadius(t.gamma[i], t.core[i], age) * (.15 + .85 * roll) * radiusScale;
			al[k] = alpha(t, i, age) * roll * alphaScale;
		}
		double[] u = new double[3], w = new double[3], prevU = null;
		double[][] ringA = new double[RING][6], ringB = new double[RING][6];
		boolean have = false;
		for (int i = 0; i < n; i++) {
			int i0 = Math.max(0, i - 1), i1 = Math.min(n - 1, i + 1);
			double tx = px[i1] - px[i0], ty = py[i1] - py[i0], tz = pz[i1] - pz[i0];
			double tl = Math.sqrt(tx * tx + ty * ty + tz * tz);
			if (tl < 1e-6) continue;
			tx /= tl; ty /= tl; tz /= tl;
			// parallel transport of the ring's reference direction, so the tube does not twist
			if (prevU == null) { u[0] = -tz; u[1] = 0; u[2] = tx; if (Math.abs(ty) > .9) { u[0] = 1; u[1] = 0; u[2] = 0; } }
			else { u[0] = prevU[0]; u[1] = prevU[1]; u[2] = prevU[2]; }
			double d = u[0] * tx + u[1] * ty + u[2] * tz;
			u[0] -= d * tx; u[1] -= d * ty; u[2] -= d * tz;
			norm(u);
			w[0] = ty * u[2] - tz * u[1]; w[1] = tz * u[0] - tx * u[2]; w[2] = tx * u[1] - ty * u[0];
			prevU = new double[]{u[0], u[1], u[2]};
			for (int r = 0; r < RING; r++) {
				double ang = 2 * Math.PI * r / RING, c = Math.cos(ang), s = Math.sin(ang);
				double nx = u[0] * c + w[0] * s, ny = u[1] * c + w[1] * s, nz = u[2] * c + w[2] * s;
				double[] q = ringB[r];
				q[0] = px[i] + nx * rad[i]; q[1] = py[i] + ny * rad[i]; q[2] = pz[i] + nz * rad[i];
				q[3] = nx; q[4] = ny; q[5] = nz;
			}
			if (have && (rad[i] > 0 || rad[i - 1] > 0)) {
				float a0 = (float) (al[i - 1] * vis * gain), a1 = (float) (al[i] * vis * gain);
				float va = (i - 1) * .35f, vb = i * .35f;
				for (int r = 0; r < RING; r++) {
					int r2 = (r + 1) % RING;
					float ua = r / (float) RING, ub = (r + 1) / (float) RING;
					double[] p0 = ringA[r], p1 = ringA[r2], p2 = ringB[r2], p3 = ringB[r];
					tu = ua; tv = va; vertex(p0[0], p0[1], p0[2], p0[3], p0[4], p0[5], a0);
					tu = ub; tv = va; vertex(p1[0], p1[1], p1[2], p1[3], p1[4], p1[5], a0);
					tu = ub; tv = vb; vertex(p2[0], p2[1], p2[2], p2[3], p2[4], p2[5], a1);
					tu = ua; tv = va; vertex(p0[0], p0[1], p0[2], p0[3], p0[4], p0[5], a0);
					tu = ub; tv = vb; vertex(p2[0], p2[1], p2[2], p2[3], p2[4], p2[5], a1);
					tu = ua; tv = vb; vertex(p3[0], p3[1], p3[2], p3[3], p3[4], p3[5], a1);
				}
			}
			double[][] tmp = ringA; ringA = ringB; ringB = tmp;
			have = true;
		}
	}

	private static double alpha(VaporTrail t, int i, double age) {
		double core = VaporAero.tubeCoreCooling(t.gamma[i], t.core[i], age);
		return t.alpha[i] * Math.max(0, Math.min(1, (core - VaporAero.DEW) / VaporAero.DEW)) * .45;
	}

	private static double[] norm(double[] v) {
		double l = Math.sqrt(v[0] * v[0] + v[1] * v[1] + v[2] * v[2]);
		if (l > 1e-9) { v[0] /= l; v[1] /= l; v[2] /= l; }
		return v;
	}
}
