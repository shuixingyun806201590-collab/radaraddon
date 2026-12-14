package com.yourname.radaraddon.limb.core;

/** Short horizon steering over loaded terrain. Positive angle is right of the goal. */
public final class WalkerPath {
	private WalkerPath() {}
	public static double choose(CoreGround g, double x, double z, double dx, double dz, double width, double gap, double previous) {
		double distance = Math.hypot(dx, dz);
		if (!(distance > 0.01)) return Double.NaN;
		double best = Double.POSITIVE_INFINITY, angle = Double.NaN;
		for (int j = 0; j <= 8; j++) {
			double a = Math.toRadians(((j+1)/2) * (j%2==0 ? -22.5 : 22.5));
			double score = Math.abs(a) + 0.35 * Math.abs(a - previous);
			if (score >= best) continue;
			double fx = (dx*Math.cos(a)-dz*Math.sin(a))/distance, fz = (dz*Math.cos(a)+dx*Math.sin(a))/distance;
			boolean valid = true;
			for (int lane = -1; lane <= 1 && valid; lane++) {
				double last = Double.NaN;
				int missing = 0;
				for (int k = 0; k <= Math.min(12, Math.ceil(distance)); k++) {
					double top = g.top((int)Math.floor(x+fx*k-fz*lane*width), (int)Math.floor(z+fz*k+fx*lane*width));
					if (!Double.isFinite(top)) { valid=false; break; }
					if (k > 0 && top < last-2) {
						if (++missing > gap) { valid=false; break; }
						score += 0.18;
						continue;
					}
					if (k > 0) {
						double rise = Math.abs(top-last);
						if (rise > 2) { valid=false; break; }
						score += rise * 0.025;
					}
					missing=0;
					last=top;
				}
				if (missing > 0) valid=false;
			}
			if (valid && score < best) {
				best=score;
				angle=a;
				if (score == 0) break;
			}
		}
		return angle;
	}
}
