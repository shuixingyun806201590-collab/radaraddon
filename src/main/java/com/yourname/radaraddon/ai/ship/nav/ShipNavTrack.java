package com.yourname.radaraddon.ai.ship.nav;

import com.yourname.radaraddon.ai.ship.ShipHelmModel;

/**
 * Scratch buffer with one predicted own-ship track: positions, headings, speeds and travelled distance every {@link #DT} seconds.
 * {@link #predict} integrates the hull's helm smoothing (the thrust lerp with its rate and limit, the hull following the smoothed
 * thrust within a step) and a heading loop that turns at the steady yaw rate the pivot cap allows at the current speed, which is what
 * {@link ShipNavGuard} and {@link ShipNavFollower} order; a stop candidate orders full astern until the hull is dead in the water and
 * stays there. Owned by one guard, reused every tick (no allocation on the tick path).
 */
public final class ShipNavTrack {
	public static final double DT = 0.5;
	public final double[] x, z, h, v, d;
	public int n;

	public ShipNavTrack(int capacity) {
		x = new double[capacity];
		z = new double[capacity];
		h = new double[capacity];
		v = new double[capacity];
		d = new double[capacity];
	}

	private final double[] pt = new double[2];

	/**
	 * Fills the track from the own state for {@code seconds}: target heading {@code hT}, ordered thrust {@code order} (m/s, negative
	 * astern), {@code stop} = astern until stopped then hold. With a {@code route}, the heading is instead pure pursuit on the route
	 * shifted {@code offset} m to starboard: at every step the ship aims at the shifted route point {@code look} m ahead of arc length
	 * {@code s0 + distance travelled}. A route-following order is thus judged along the route's arcs (a route hugging a coast would
	 * otherwise read as heading for it), and a sidestep is judged as the parallel track it really produces, including the way back
	 * onto the route at offset 0.
	 */
	public void predict(ShipNavState own, ShipNavHull hull, double hT, double order, boolean stop, double seconds, double gain, ShipRoute route,
			double s0, double look, double offset) {
		ShipHelmModel m = hull.helm;
		double px = own.x, pz = own.z, ph = own.heading, lerp = own.speed, dist = 0.0;
		int steps = (int) Math.ceil(seconds / DT);
		if (steps >= x.length) steps = x.length - 1;
		n = 0;
		boolean stopped = false;
		for (int k = 0; k <= steps; k++) {
			x[n] = px;
			z[n] = pz;
			h[n] = ph;
			v[n] = lerp;
			d[n] = dist;
			n++;
			double o = order;
			if (stop) {
				if (stopped || lerp <= 0.05) {
					stopped = true;
					lerp = 0.0;
					o = 0.0;
				} else o = -hull.reverse;
			}
			double target = route == null ? hT : aim(route, s0 + dist + look, offset, px, pz, pt);
			double w = ShipNavMath.clampAbs(gain * ShipNavMath.wrap(target - ph), hull.yawMax(lerp));
			ph += w * DT;
			lerp += ShipNavMath.clampAbs(m.accRate * (o - lerp), m.maxAcc) * DT;
			if (stop && lerp < 0.0) lerp = 0.0;
			double step = lerp * DT;
			px += Math.sin(ph) * step;
			pz += Math.cos(ph) * step;
			dist += Math.abs(step);
		}
	}

	/** Heading from (px, pz) to the route point at arc length s shifted offset m to starboard (starboard unit = (-cos h, sin h)). */
	public static double aim(ShipRoute route, double s, double offset, double px, double pz, double[] pt) {
		route.pointAt(s, pt);
		double hs = route.headingAt(s);
		double ax = pt[0] - Math.cos(hs) * offset, az = pt[1] + Math.sin(hs) * offset;
		return ShipNavMath.headingOf(ax - px, az - pz);
	}
}
