package com.yourname.radaraddon.airc;

/**
 * AIRC: hydrostatics of a hull for one pose. The buoyancy is the envelope (solid and interior cells) under the sea surface; the water
 * inside a pool weighs it down at the water's own centroid, which is the pool's boxes cut by one level plane holding that volume, so
 * the water runs to the low side as the hull heels (the free-surface effect is this, not a coefficient). Top-level, no state.
 */
public final class AircHydro {
	private AircHydro() {
	}

	/** The displaced volume and its first moments into {@code out.disp*}. */
	public static void buoyancy(AircTopology t, AircPose p, AircForce out) {
		out.cutBoxes = t.bvh.submerged(p, out.sum, out.scratch, out.stack);
		out.dispVol = out.sum[AircClip.VOL];
		out.dispMx = out.sum[AircClip.MX];
		out.dispMy = out.sum[AircClip.MY];
		out.dispMz = out.sum[AircClip.MZ];
		out.waterplane = out.sum[AircClip.AREA];
	}

	/**
	 * The water in the pools and its first moments into {@code out.water*}. {@code water[q]} = m3 in pool q (taken between 0 and the
	 * pool's volume; NaN counts as none; null = no water anywhere); {@code level} (may be null, or shorter than the pools: the
	 * pools beyond it start cold) holds each pool's water plane height above the pool's lowest point from the last call and is
	 * updated (a warm start for the solve; 0 = none).
	 */
	public static void floodWeight(AircTopology t, double[] water, AircPose p, double[] level, AircForce out) {
		floodWeight(t, water, p, level, out, null);
	}

	/**
	 * The same; and into {@code each} (may be null; else four slots a pool) every pool's own water: its volume and its first
	 * moments (grid coordinates), nought for a pool without water. For what goes on to reckon with the pools one by one
	 * ({@link AircLift}) without cutting every pool's water out a second time.
	 */
	public static void floodWeight(AircTopology t, double[] water, AircPose p, double[] level, AircForce out, double[] each) {
		double v = 0, mx = 0, my = 0, mz = 0;
		int solved = 0;
		out.waterVol = out.waterMx = out.waterMy = out.waterMz = 0;
		out.solvedUnits = 0;
		if (water == null) return;
		AircBox[] units = t.units;
		double[] s = out.scratch;
		double ux = p.ux, uy = p.uy, uz = p.uz;
		int pools = Math.min(t.poolUnits.length, water.length);
		for (int q = 0; q < pools; q++) {
			double w = water[q];
			if (!(w > 0)) {
				if (each != null && 4 * q + 3 < each.length) each[4 * q] = each[4 * q + 1] = each[4 * q + 2] = each[4 * q + 3] = 0;
				continue;
			}
			int[] members = t.poolUnits[q];
			double full = t.poolVolume[q];
			if (w >= full * (1 - 1.0e-12)) {
				double v0 = v, x0 = mx, y0 = my, z0 = mz;
				for (int i : members) {
					AircBox b = units[i];
					double bv = b.volume();
					v += bv;
					mx += bv * 0.5 * (b.x0 + b.x1);
					my += bv * 0.5 * (b.y0 + b.y1);
					mz += bv * 0.5 * (b.z0 + b.z1);
				}
				if (level != null && q < level.length) level[q] = poolTop(t, q, p) - poolBottom(t, q, p);
				if (each != null && 4 * q + 3 < each.length) {
					each[4 * q] = v - v0;
					each[4 * q + 1] = mx - x0;
					each[4 * q + 2] = my - y0;
					each[4 * q + 3] = mz - z0;
				}
				continue;
			}
			// the pool's span, then Newton inside a bisection bracket; each evaluation also sums the moments, so the last one is the answer
			double bottom = Double.MAX_VALUE, top = -Double.MAX_VALUE;
			for (int i : members) {
				AircBox b = units[i];
				double lo = ux * (ux >= 0 ? b.x0 : b.x1) + uy * (uy >= 0 ? b.y0 : b.y1) + uz * (uz >= 0 ? b.z0 : b.z1);
				double hi = ux * (ux >= 0 ? b.x1 : b.x0) + uy * (uy >= 0 ? b.y1 : b.y0) + uz * (uz >= 0 ? b.z1 : b.z0);
				if (lo < bottom) bottom = lo;
				if (hi > top) top = hi;
			}
			// to 1e-9 of the water: the weight is the water's own volume whatever the level, the level only places its centroid
			double lo = bottom, hi = top, tol = 1.0e-9 * w;
			double guess = level == null || q >= level.length ? Double.NaN : level[q] + bottom;
			double eta = guess > lo && guess < hi ? guess : lo + (hi - lo) * (w / full);
			double pv = 0, px = 0, py = 0, pz = 0;
			for (int it = 0; it < 100; it++) {
				double area = 0;
				pv = px = py = pz = 0;
				for (int i : members) {
					AircBox b = units[i];
					double blo = ux * (ux >= 0 ? b.x0 : b.x1) + uy * (uy >= 0 ? b.y0 : b.y1) + uz * (uz >= 0 ? b.z0 : b.z1);
					if (eta <= blo) continue;
					double sx = b.x1 - b.x0, sy = b.y1 - b.y0, sz = b.z1 - b.z0;
					if (eta - blo >= Math.abs(ux) * sx + Math.abs(uy) * sy + Math.abs(uz) * sz) {
						// wholly under the level
						double bv = sx * sy * sz;
						pv += bv;
						px += bv * 0.5 * (b.x0 + b.x1);
						py += bv * 0.5 * (b.y0 + b.y1);
						pz += bv * 0.5 * (b.z0 + b.z1);
						continue;
					}
					AircClip.signed(sx, sy, sz, ux, uy, uz, eta - blo, s);
					double bv = s[AircClip.VOL];
					pv += bv;
					area += s[AircClip.AREA];
					px += bv * b.x0 + s[AircClip.MX];
					py += bv * b.y0 + s[AircClip.MY];
					pz += bv * b.z0 + s[AircClip.MZ];
				}
				double f = pv - w;
				if (Math.abs(f) <= tol) break;
				if (f > 0) hi = eta;
				else lo = eta;
				if (hi - lo <= 1.0e-14 * Math.max(1, top - bottom)) break;
				double next = area > 0 ? eta - f / area : Double.NaN;
				eta = next > lo && next < hi ? next : 0.5 * (lo + hi);
			}
			if (level != null && q < level.length) level[q] = eta - bottom;
			solved++;
			// the solved plane holds w to the solver's tolerance; the weight is w itself
			double k = pv > 0 ? w / pv : 0;
			v += w;
			mx += k * px;
			my += k * py;
			mz += k * pz;
			if (each != null && 4 * q + 3 < each.length) {
				each[4 * q] = w;
				each[4 * q + 1] = k * px;
				each[4 * q + 2] = k * py;
				each[4 * q + 3] = k * pz;
			}
		}
		out.waterVol = v;
		out.waterMx = mx;
		out.waterMy = my;
		out.waterMz = mz;
		out.solvedUnits = solved;
	}

	/** The lowest point of a pool along the pose's up, as u.x (no h0: add {@link AircPose#h0} for the height above the sea). */
	public static double poolBottom(AircTopology t, int pool, AircPose p) {
		double lo = Double.MAX_VALUE;
		for (int i : t.poolUnits[pool]) {
			AircBox b = t.units[i];
			lo = Math.min(lo, p.ux * (p.ux >= 0 ? b.x0 : b.x1) + p.uy * (p.uy >= 0 ? b.y0 : b.y1) + p.uz * (p.uz >= 0 ? b.z0 : b.z1));
		}
		return lo;
	}

	/** The highest point of a pool, as u.x. */
	public static double poolTop(AircTopology t, int pool, AircPose p) {
		double hi = -Double.MAX_VALUE;
		for (int i : t.poolUnits[pool]) {
			AircBox b = t.units[i];
			hi = Math.max(hi, p.ux * (p.ux >= 0 ? b.x1 : b.x0) + p.uy * (p.uy >= 0 ? b.y1 : b.y0) + p.uz * (p.uz >= 0 ? b.z1 : b.z0));
		}
		return hi;
	}

	/**
	 * The water in a pool under the level plane {@code u.x = eta}: s[VOL] and s[AREA] (the free surface, the slope of the volume).
	 */
	public static void poolVolumeAt(AircTopology t, int pool, AircPose p, double eta, double[] s) {
		double ux = p.ux, uy = p.uy, uz = p.uz, v = 0, a = 0;
		for (int i : t.poolUnits[pool]) {
			AircBox b = t.units[i];
			double lo = ux * (ux >= 0 ? b.x0 : b.x1) + uy * (uy >= 0 ? b.y0 : b.y1) + uz * (uz >= 0 ? b.z0 : b.z1);
			if (eta <= lo) continue;
			AircClip.signed(b.x1 - b.x0, b.y1 - b.y0, b.z1 - b.z0, ux, uy, uz, eta - lo, s);
			v += s[AircClip.VOL];
			a += s[AircClip.AREA];
		}
		s[AircClip.VOL] = v;
		s[AircClip.AREA] = a;
	}

	/**
	 * The level (as u.x) at which a pool holds {@code volume}: Newton on the monotone volume with the free surface as its slope, inside
	 * a bisection bracket; {@code guess} (the last level, or NaN) starts it.
	 */
	public static double poolLevel(AircTopology t, int pool, AircPose p, double volume, double guess, double[] s) {
		double lo = poolBottom(t, pool, p), hi = poolTop(t, pool, p), full = t.poolVolume[pool];
		if (!(volume > 0)) return lo;
		if (volume >= full) return hi;
		double tol = Math.min(1.0e-10 * full, 1.0e-9 * volume), span = hi - lo;
		double eta = guess > lo && guess < hi ? guess : lo + span * (volume / full);
		for (int it = 0; it < 100; it++) {
			poolVolumeAt(t, pool, p, eta, s);
			double f = s[AircClip.VOL] - volume;
			if (Math.abs(f) <= tol) return eta;
			if (f > 0) hi = eta;
			else lo = eta;
			if (hi - lo <= 1.0e-14 * Math.max(1, span)) break;
			double area = s[AircClip.AREA];
			double next = area > 0 ? eta - f / area : Double.NaN;
			eta = next > lo && next < hi ? next : 0.5 * (lo + hi);
		}
		return 0.5 * (lo + hi);
	}

	/** The height (as {@link AircPose#height}) of the lowest corner of a box. */
	public static double lowest(AircBox b, AircPose p) {
		return p.h0 + p.ux * (p.ux >= 0 ? b.x0 : b.x1) + p.uy * (p.uy >= 0 ? b.y0 : b.y1) + p.uz * (p.uz >= 0 ? b.z0 : b.z1);
	}

	/** The height of the highest corner of a box. */
	public static double highest(AircBox b, AircPose p) {
		return p.h0 + p.ux * (p.ux >= 0 ? b.x1 : b.x0) + p.uy * (p.uy >= 0 ? b.y1 : b.y0) + p.uz * (p.uz >= 0 ? b.z1 : b.z0);
	}
}
