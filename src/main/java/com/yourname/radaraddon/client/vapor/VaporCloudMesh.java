package com.yourname.radaraddon.client.vapor;

import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;

/**
 * A continuous 3-D condensation field integrated by camera-facing planes, far to near. Density lives in vertex alpha, so
 * the existing world-color path can carry it through a shader pack. No dominant-axis switch, billboard puffs or GL state.
 * All coordinates are relative to the camera before float conversion. Scratch arrays are render-thread-only and reused.
 */
public final class VaporCloudMesh {
	public static final int MAX_TRIANGLES = 20_000;
	private static final int MAX_CELLS = 28, PLANES = 32;
	private static final float[] ALPHA = new float[(MAX_CELLS + 1) * (MAX_CELLS + 1)];
	private static final float[] SHADE = new float[ALPHA.length];
	private static final int[] CORNERS = {0, 1, 2, 0, 2, 3};

	private VaporCloudMesh() {}

	/** Returns emitted triangles. A budget is applied to the entire volume before drawing, never to a truncated prefix. */
	public static int draw(VertexConsumer out, Matrix4f pose, Vec3 cam, Vec3 right, Vec3 up, double[] frame,
			VaporCloudState state, double shownTick, float opacity, float light, int triangleBudget) {
		return draw(out, pose, cam, right, up, frame, state, shownTick, opacity, light, triangleBudget, .97f, .98f);
	}

	/** Color-only overload for the existing shader-pack white-balance compensation. */
	public static int draw(VertexConsumer out, Matrix4f pose, Vec3 cam, Vec3 right, Vec3 up, double[] frame,
			VaporCloudState state, double shownTick, float opacity, float light, int triangleBudget, float red, float green) {
		VaporAeroResult r = state.result();
		if (r == null || !state.visible(shownTick) || !(opacity > 0) || !Float.isFinite(opacity)
				|| !Float.isFinite(light) || triangleBudget < 256 || frame == null || frame.length < 12) return 0;
		VaporCloudField f = state.field();
		double[] basis = new double[9];
		double[][] axes = {r.ex, r.ey, r.ez};
		for (int a = 0; a < 3; a++) for (int c = 0; c < 3; c++)
			basis[a * 3 + c] = frame[3 + c] * axes[a][0] + frame[6 + c] * axes[a][1] + frame[9 + c] * axes[a][2];
		for (double v : basis) if (!Double.isFinite(v)) return 0;
		double[] inverse = inverse(basis);
		if (inverse == null) return 0;
		Vec3 back = right.cross(up).normalize();
		double[] ar = local(inverse, right.x, right.y, right.z), au = local(inverse, up.x, up.y, up.z);
		double[] ab = local(inverse, back.x, back.y, back.z);
		double[] ac = local(inverse, cam.x - frame[0], cam.y - frame[1], cam.z - frame[2]);
		double[] sun = local(inverse, .349, .849, .399);
		double xmin = Double.POSITIVE_INFINITY, xmax = -xmin, ymin = xmin, ymax = -xmin, dmin = xmin, dmax = -xmin;
		for (int corner = 0; corner < 8; corner++) {
			double x = f.ox + (corner & 1) * (f.nx - 1) * f.h - ac[0];
			double y = f.oy + (corner >> 1 & 1) * (f.ny - 1) * f.h - ac[1];
			double z = f.oz + (corner >> 2 & 1) * (f.nz - 1) * f.h - ac[2];
			double wx = basis[0] * x + basis[3] * y + basis[6] * z;
			double wy = basis[1] * x + basis[4] * y + basis[7] * z;
			double wz = basis[2] * x + basis[5] * y + basis[8] * z;
			double px = right.x * wx + right.y * wy + right.z * wz;
			double py = up.x * wx + up.y * wy + up.z * wz, pd = back.x * wx + back.y * wy + back.z * wz;
			xmin = Math.min(xmin, px); xmax = Math.max(xmax, px);
			ymin = Math.min(ymin, py); ymax = Math.max(ymax, py);
			dmin = Math.min(dmin, pd); dmax = Math.max(dmax, pd);
		}
		// The volume can surround the camera. Do not generate behind-camera planes or divide by zero on its plane.
		dmax = Math.min(dmax, -.04);
		double width = xmax - xmin, height = ymax - ymin, depth = dmax - dmin;
		if (!(width > 0 && height > 0 && depth > 0) || !Double.isFinite(width + height + depth)) return 0;
		int budget = Math.min(MAX_TRIANGLES, triangleBudget);
		// Two density quadrature samples per slab retain the integration resolution with fewer translucent planes when
		// the configured multi-aircraft budget is small. Plane count depends only on that stable budget, never the camera.
		int planes = budget < 10_000 ? PLANES / 2 : PLANES;
		while (planes > 8 && 2 * 4 * 4 * planes > budget) planes--;
		// Keep topology independent of view angle. Rounding the projected aspect ratio to cell counts rephases the whole
		// sampling lattice at small camera rotations, producing a visible flash even though the volume itself is smooth.
		int cells = Math.min(MAX_CELLS, (int) Math.sqrt(budget / (2.0 * planes)));
		if (cells < 4) return 0;
		int cols = cells, rows = cells;
		double dx = width / cols, dy = height / rows, ds = depth / planes;
		double blend = state.blend(shownTick);
		double seconds = VaporCloudMaterial.phase(shownTick), shadowStep = Math.max(.3, f.scale * .12);
		int stride = cols + 1, triangles = 0;
		for (int layer = 0; layer < planes; layer++) {
			double d = dmin + (layer + .5) * ds;
			for (int j = 0; j <= rows; j++) for (int i = 0; i <= cols; i++) {
				double px = xmin + i * dx, py = ymin + j * dy;
				double ax = ac[0] + ar[0] * px + au[0] * py + ab[0] * d;
				double ay = ac[1] + ar[1] * px + au[1] * py + ab[1] * d;
				double az = ac[2] + ar[2] * px + au[2] * py + ab[2] * d;
				// Integrate within each slab with two Gauss points. A thin leading edge no longer appears/disappears when a
				// single plane centre crosses it; unlike frame-random jitter this is deterministic while paused.
				double offset = ds * .28867513459481287;
				float rho = .5f * (density(state, ax - ab[0] * offset, ay - ab[1] * offset, az - ab[2] * offset, blend, seconds)
						+ density(state, ax + ab[0] * offset, ay + ab[1] * offset, az + ab[2] * offset, blend, seconds));
				int index = j * stride + i;
				if (!(rho > 0)) { ALPHA[index] = 0; SHADE[index] = light; continue; }
				// Correct the optical path for perspective rays through each view-aligned slab.
				double path = ds * Math.min(8, Math.sqrt(px * px + py * py + d * d) / -d);
				ALPHA[index] = (float) -Math.expm1(-2.4 * opacity * rho * path);
				double shadow = .6 * state.sampleBlended(ax + sun[0] * shadowStep, ay + sun[1] * shadowStep, az + sun[2] * shadowStep, blend)
						+ .4 * state.sampleBlended(ax + sun[0] * shadowStep * 2, ay + sun[1] * shadowStep * 2, az + sun[2] * shadowStep * 2, blend);
				SHADE[index] = (float) (light * (.78 + .22 * Math.exp(-1.8 * shadow)));
			}
			for (int j = 0; j < rows; j++) for (int i = 0; i < cols; i++) {
				int p = j * stride + i;
				if (Math.max(Math.max(ALPHA[p], ALPHA[p + 1]), Math.max(ALPHA[p + stride], ALPHA[p + stride + 1])) < 1f / 510f) continue;
				for (int q : CORNERS) {
					int ix = i + ((q == 1 || q == 2) ? 1 : 0), iy = j + (q >= 2 ? 1 : 0), at = iy * stride + ix;
					double px = xmin + ix * dx, py = ymin + iy * dy;
					float x = (float) (right.x * px + up.x * py + back.x * d);
					float y = (float) (right.y * px + up.y * py + back.y * d);
					float z = (float) (right.z * px + up.z * py + back.z * d);
					float shade = SHADE[at];
					out.vertex(pose, x, y, z).color(channel(shade * red), channel(shade * green), channel(shade), channel(ALPHA[at])).endVertex();
				}
				triangles += 2;
			}
		}
		return triangles;
	}

	private static float density(VaporCloudState state, double x, double y, double z, double blend, double seconds) {
		return VaporCloudMaterial.density(state.sampleBlended(x, y, z, blend), x, y, z, state.field().scale, seconds);
	}

	private static int channel(double x) { return (int) Math.round(Math.max(0, Math.min(1, x)) * 255); }
	private static double dot(double[] v, double x, double y, double z) { return v[0] * x + v[1] * y + v[2] * z; }
	private static double[] local(double[] m, double x, double y, double z) {
		return new double[]{m[0] * x + m[1] * y + m[2] * z, m[3] * x + m[4] * y + m[5] * z, m[6] * x + m[7] * y + m[8] * z};
	}

	/** Inverse rows of the forward matrix's columns. VS render frames may include scale as well as rotation. */
	private static double[] inverse(double[] m) {
		double ax = m[4] * m[8] - m[5] * m[7], ay = m[5] * m[6] - m[3] * m[8], az = m[3] * m[7] - m[4] * m[6];
		double determinant = m[0] * ax + m[1] * ay + m[2] * az;
		if (!Double.isFinite(determinant) || Math.abs(determinant) < 1e-12) return null;
		return new double[]{ax / determinant, ay / determinant, az / determinant,
				(m[7] * m[2] - m[8] * m[1]) / determinant, (m[8] * m[0] - m[6] * m[2]) / determinant, (m[6] * m[1] - m[7] * m[0]) / determinant,
				(m[1] * m[5] - m[2] * m[4]) / determinant, (m[2] * m[3] - m[0] * m[5]) / determinant, (m[0] * m[4] - m[1] * m[3]) / determinant};
	}
}
