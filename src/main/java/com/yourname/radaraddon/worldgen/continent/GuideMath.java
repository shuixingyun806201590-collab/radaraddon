package com.yourname.radaraddon.worldgen.continent;

import java.util.Arrays;
import java.util.stream.IntStream;

/**
 * TERR-2: grid helpers for {@link ContinentGuideBuilder} (pure Java, no Minecraft). All results are bit-for-bit reproducible:
 * own SplitMix64 random numbers, {@link StrictMath} for every transcendental, row-parallel loops only where each cell is
 * computed independently. A grid is a row-major {@code double[nz * nx]} (index {@code z * nx + x}).
 */
final class GuideMath {
	private GuideMath() {}

	/** SplitMix64 (fixed algorithm, unlike {@code java.util} generators across JDKs). */
	static final class Rng {
		private long s;

		Rng(long seed) { s = seed; }

		long nextLong() {
			long z = (s += 0x9E3779B97F4A7C15L);
			z = (z ^ (z >>> 30)) * 0xBF58476D1CE4E5B9L;
			z = (z ^ (z >>> 27)) * 0x94D049BB133111EBL;
			return z ^ (z >>> 31);
		}

		double nextDouble() { return (nextLong() >>> 11) * 0x1.0p-53; }

		double uniform(double a, double b) { return a + (b - a) * nextDouble(); }

		/** Integer in [lo, hi). */
		int nextInt(int lo, int hi) { return lo + (int) Math.floorMod(nextLong(), (long) (hi - lo)); }

		double gaussian() {
			double u1 = 1.0 - nextDouble(), u2 = nextDouble();
			return StrictMath.sqrt(-2.0 * StrictMath.log(u1)) * StrictMath.cos(2.0 * Math.PI * u2);
		}
	}

	static double smoothstep(double e0, double e1, double x) {
		double t = (x - e0) / (e1 - e0);
		t = t < 0 ? 0 : t > 1 ? 1 : t;
		return t * t * (3 - 2 * t);
	}

	static double clamp(double v, double lo, double hi) {
		return v < lo ? lo : v > hi ? hi : v;
	}

	/** The grid the builder works on: cell centres at x0 + (i + 0.5) * c. */
	static final class Grid {
		final int nx, nz, n;
		final double x0, z0, c;

		Grid(double x0, double z0, int nx, int nz, double c) {
			this.x0 = x0; this.z0 = z0; this.nx = nx; this.nz = nz; this.c = c; n = nx * nz;
		}

		double cx(int i) { return x0 + (i % nx + 0.5) * c; }
		double cz(int i) { return z0 + (i / nx + 0.5) * c; }

		/** Interpolated std of one octave: Catmull-Rom between unit gaussians gives about 0.75; scaled to the prototype's 0.85. */
		static final double OCT_SCALE = 1.13;

		/** One octave: unit gaussians on a lattice {@code cellM} blocks apart, Catmull-Rom between them. */
		void octave(Rng r, double cellM, double gain, double[] out) {
			double step = c / cellM;
			int lz = (int) (nz * step) + 5, lx = (int) (nx * step) + 5;
			double[] lat = new double[lz * lx];
			for (int i = 0; i < lat.length; i++) lat[i] = r.gaussian();
			// A lattice row contributes to many adjacent rows. Retain the exact horizontal
			// dot products and their original summation order, then accumulate into the octave sum.
			double[] rows = new double[lz * nx];
			for (int x = 0; x < nx; x++) {
				double fx = x * step + 1;
				int ix = (int) fx;
				double[] wx = cr(fx - ix);
				for (int z = 0; z < lz; z++) {
					int row = z * lx + ix - 1;
					rows[z * nx + x] = wx[0] * lat[row] + wx[1] * lat[row + 1] + wx[2] * lat[row + 2] + wx[3] * lat[row + 3];
				}
			}
			IntStream.range(0, nz).parallel().forEach(z -> {
				double fz = z * step + 1;
				int iz = (int) fz, start = (iz - 1) * nx;
				double[] w = cr(fz - iz);
				for (int x = 0; x < nx; x++) {
					int at = start + x;
					double s = w[0] * rows[at] + w[1] * rows[at + nx] + w[2] * rows[at + 2 * nx] + w[3] * rows[at + 3 * nx];
					out[z * nx + x] += gain * (s * OCT_SCALE);
				}
			});
		}

		private static double[] cr(double t) {
			double t2 = t * t, t3 = t2 * t;
			return new double[]{-0.5 * t3 + t2 - 0.5 * t, 1.5 * t3 - 2.5 * t2 + 1, -1.5 * t3 + 2 * t2 + 0.5 * t, 0.5 * t3 - 0.5 * t2};
		}

		double[] fbm(Rng r, double baseM, int octaves, double gain) {
			double[] s = new double[n];
			double a = 1, tot = 0;
			for (int o = 0; o < octaves; o++) {
				octave(r, baseM / (1 << o), a, s);
				tot += a;
				a *= gain;
			}
			for (int i = 0; i < n; i++) s[i] /= tot;
			return s;
		}

		double[] fbm(Rng r, double baseM, int octaves) { return fbm(r, baseM, octaves, 0.5); }

		/** Bilinear sample at fractional cell coordinates, clamped at the edges. */
		double bilinear(double[] f, double fz, double fx) {
			fz = clamp(fz, 0, nz - 1); fx = clamp(fx, 0, nx - 1);
			int iz = Math.min((int) fz, nz - 2), ix = Math.min((int) fx, nx - 2);
			double tz = fz - iz, tx = fx - ix;
			int o = iz * nx + ix;
			double a = f[o] + (f[o + 1] - f[o]) * tx, b = f[o + nx] + (f[o + nx + 1] - f[o + nx]) * tx;
			return a + (b - a) * tz;
		}

		/** Domain warp: the field read at a position pushed by two fbm fields (up to about amp blocks). */
		double[] warp(Rng r, double[] f, double amp, double baseM) {
			double[] wx = fbm(r, baseM, 3), wz = fbm(r, baseM, 3);
			double k = amp / c;
			double[] out = new double[n];
			IntStream.range(0, nz).parallel().forEach(z -> {
				for (int x = 0; x < nx; x++) {
					int i = z * nx + x;
					out[i] = bilinear(f, z + wz[i] * k, x + wx[i] * k);
				}
			});
			return out;
		}

		/** Euclidean distance (in cells) from each true cell to the nearest false cell; 0 on false cells. Felzenszwalb. */
		double[] edt(boolean[] m) {
			final double INF = 1e20;
			double[] f = new double[n];
			for (int i = 0; i < n; i++) f[i] = m[i] ? INF : 0;
			IntStream.range(0, nz).parallel().forEach(z -> {
				double[] row = new double[nx];
				System.arraycopy(f, z * nx, row, 0, nx);
				double[] d = dt1(row);
				System.arraycopy(d, 0, f, z * nx, nx);
			});
			IntStream.range(0, nx).parallel().forEach(x -> {
				double[] col = new double[nz];
				for (int z = 0; z < nz; z++) col[z] = f[z * nx + x];
				double[] d = dt1(col);
				for (int z = 0; z < nz; z++) f[z * nx + x] = d[z];
			});
			for (int i = 0; i < n; i++) f[i] = f[i] >= INF / 2 ? 1e9 : Math.sqrt(f[i]);
			return f;
		}

		private static double[] dt1(double[] f) {
			int len = f.length;
			double[] d = new double[len], zz = new double[len + 1];
			int[] v = new int[len];
			int k = 0;
			int first = -1;
			for (int q = 0; q < len; q++) if (f[q] < 1e19) { first = q; break; }
			if (first < 0) { Arrays.fill(d, 1e20); return d; }
			v[0] = first; zz[0] = -1e30; zz[1] = 1e30;
			for (int q = first + 1; q < len; q++) {
				if (f[q] >= 1e19) continue;
				double s;
				while (true) {
					int p = v[k];
					s = ((f[q] + (double) q * q) - (f[p] + (double) p * p)) / (2.0 * q - 2.0 * p);
					if (s <= zz[k] && k > 0) k--; else break;
				}
				if (s <= zz[k]) { v[k] = q; zz[k + 1] = 1e30; continue; }
				k++;
				v[k] = q; zz[k] = s; zz[k + 1] = 1e30;
			}
			k = 0;
			for (int q = 0; q < len; q++) {
				while (zz[k + 1] < q) k++;
				double dq = q - v[k];
				d[q] = dq * dq + f[v[k]];
			}
			return d;
		}

		/** Binary erosion with the 4-neighbour cross; cells beyond the grid count as false. */
		boolean[] erode(boolean[] m) {
			boolean[] o = new boolean[n];
			for (int z = 0; z < nz; z++)
				for (int x = 0; x < nx; x++) {
					int i = z * nx + x;
					o[i] = m[i] && x > 0 && x < nx - 1 && z > 0 && z < nz - 1 && m[i - 1] && m[i + 1] && m[i - nx] && m[i + nx];
				}
			return o;
		}

		/** 4-connected component labels (1..count, 0 = false), labels in scan order; sizes in {@code out[0]}. */
		int[] label(boolean[] m, int[][] sizesOut) {
			int[] lab = new int[n];
			int[] stack = new int[n];
			int count = 0;
			int[] sizes = new int[16];
			for (int s = 0; s < n; s++) {
				if (!m[s] || lab[s] != 0) continue;
				count++;
				if (count >= sizes.length) sizes = Arrays.copyOf(sizes, sizes.length * 2);
				int sp = 0, size = 0;
				stack[sp++] = s; lab[s] = count;
				while (sp > 0) {
					int i = stack[--sp];
					size++;
					int x = i % nx;
					if (x > 0 && m[i - 1] && lab[i - 1] == 0) { lab[i - 1] = count; stack[sp++] = i - 1; }
					if (x < nx - 1 && m[i + 1] && lab[i + 1] == 0) { lab[i + 1] = count; stack[sp++] = i + 1; }
					if (i >= nx && m[i - nx] && lab[i - nx] == 0) { lab[i - nx] = count; stack[sp++] = i - nx; }
					if (i + nx < n && m[i + nx] && lab[i + nx] == 0) { lab[i + nx] = count; stack[sp++] = i + nx; }
				}
				sizes[count] = size;
			}
			sizesOut[0] = Arrays.copyOf(sizes, count + 1);
			return lab;
		}

		/** Separable gaussian blur, radius 4 sigma, mirrored edges. */
		double[] gaussian(double[] f, double sigma) {
			int r = (int) (4 * sigma + 0.5);
			double[] w = new double[2 * r + 1];
			double sum = 0;
			for (int k = -r; k <= r; k++) { w[k + r] = StrictMath.exp(-0.5 * k * k / (sigma * sigma)); sum += w[k + r]; }
			for (int k = 0; k < w.length; k++) w[k] /= sum;
			double[] tmp = new double[n], out = new double[n];
			IntStream.range(0, nz).parallel().forEach(z -> {
				int row = z * nx;
				for (int k = -r; k <= r; k++) {
					double weight = w[k + r];
					int start = Math.min(nx, Math.max(0, -k)), end = Math.max(start, Math.min(nx, nx - k));
					for (int x = 0; x < start; x++) tmp[row + x] += weight * f[row + mirror(x + k, nx)];
					for (int x = start; x < end; x++) tmp[row + x] += weight * f[row + x + k];
					for (int x = end; x < nx; x++) tmp[row + x] += weight * f[row + mirror(x + k, nx)];
				}
			});
			IntStream.range(0, nz).parallel().forEach(z -> {
				int row = z * nx;
				for (int k = -r; k <= r; k++) {
					int src = mirror(z + k, nz) * nx;
					double weight = w[k + r];
					for (int x = 0; x < nx; x++) out[row + x] += weight * tmp[src + x];
				}
			});
			return out;
		}

		private static int mirror(int i, int len) {
			while (i < 0 || i >= len) i = i < 0 ? -i - 1 : 2 * len - i - 1;
			return i;
		}
	}

	/** numpy-style percentile (linear interpolation between order statistics). */
	static double percentile(double[] v, int count, double p) {
		double[] s = Arrays.copyOf(v, count);
		Arrays.sort(s);
		if (count == 0) return Double.NaN;
		double pos = (count - 1) * p / 100.0;
		int lo = (int) Math.floor(pos), hi = Math.min(count - 1, lo + 1);
		return s[lo] + (s[hi] - s[lo]) * (pos - lo);
	}
}
