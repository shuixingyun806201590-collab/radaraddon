package com.yourname.radaraddon.airc;

/**
 * AIRC: the dry room of a ship's chambers that lies under the sea: what pushes the ship up. Of every pool, the part under the
 * sea's plane less the part under its own water (when that stands lower than the sea); a pool whose water stands as high as
 * the sea outside, or higher, has no dry room under the sea. Volume, first moments (grid coordinates), the area the sea's
 * plane cuts out of that dry room (how fast the volume grows as the ship sinks), and all the dry room there is (the most
 * the volume can come to). A holder to be kept and filled again; one instance belongs to one thread.
 */
public final class AircLift {
	public double vol, mx, my, mz, area, room;
	/** How many pools' water levels the last call had to solve for itself (none when it was given them). */
	public int solved;
	/** How many pools' own water the last call had to cut out for itself (none when it was given it). */
	public int cut;
	/** How many pools the last call took whole, lying wholly under the sea. */
	public int whollyUnder;
	/** Of the topology last seen: every pool's box (x0 y0 z0 x1 y1 z1) and its whole first moments. */
	private AircTopology prepared;
	private double[] box = new double[0], whole = new double[0];

	private void prepare(AircTopology t) {
		if (t == prepared) return;
		int n = t.poolUnits.length;
		box = new double[6 * n];
		whole = new double[3 * n];
		for (int q = 0; q < n; q++) {
			double x0 = Double.MAX_VALUE, y0 = Double.MAX_VALUE, z0 = Double.MAX_VALUE, x1 = -Double.MAX_VALUE, y1 = -Double.MAX_VALUE, z1 = -Double.MAX_VALUE;
			for (int i : t.poolUnits[q]) {
				AircBox b = t.units[i];
				double bv = b.volume();
				whole[3 * q] += bv * 0.5 * (b.x0 + b.x1);
				whole[3 * q + 1] += bv * 0.5 * (b.y0 + b.y1);
				whole[3 * q + 2] += bv * 0.5 * (b.z0 + b.z1);
				x0 = Math.min(x0, b.x0);
				y0 = Math.min(y0, b.y0);
				z0 = Math.min(z0, b.z0);
				x1 = Math.max(x1, b.x1);
				y1 = Math.max(y1, b.y1);
				z1 = Math.max(z1, b.z1);
			}
			box[6 * q] = x0;
			box[6 * q + 1] = y0;
			box[6 * q + 2] = z0;
			box[6 * q + 3] = x1;
			box[6 * q + 4] = y1;
			box[6 * q + 5] = z1;
		}
		prepared = t;
	}
	private final double[] s = new double[AircClip.SLOTS], sea = new double[AircClip.SLOTS], own = new double[AircClip.SLOTS];

	/** The pose's heights are heights above the sea (the sea at 0). water[q]: m3 in pool q (null: none anywhere). */
	public void of(AircTopology t, double[] water, AircPose p) {
		of(t, water, p, null);
	}

	/**
	 * The same, given the pools' water levels above their lowest points as {@link AircHydro#floodWeight} left them for this
	 * very water and pose (null: not known). A step runs both; solving every wet pool's level a second time here cost more
	 * than all the rest of this.
	 */
	public void of(AircTopology t, double[] water, AircPose p, double[] level) {
		of(t, water, p, level, null);
	}

	/**
	 * The same, given besides every pool's own water (volume and first moments, four slots a pool) as
	 * {@link AircHydro#floodWeight(AircTopology, double[], AircPose, double[], AircForce, double[])} left it for this very
	 * water and pose (null: not known): then no pool's water is cut out here at all, only its part under the sea.
	 */
	public void of(AircTopology t, double[] water, AircPose p, double[] level, double[] each) {
		vol = mx = my = mz = area = room = 0;
		solved = 0;
		cut = 0;
		double plane = -p.h0, ux = p.ux, uy = p.uy, uz = p.uz;
		prepare(t);
		double[] bx = box, fm = whole;
		whollyUnder = 0;
		for (int q = 0; q < t.poolUnits.length; q++) {
			double full = t.poolVolume[q], w = water == null || q >= water.length || !(water[q] > 0) ? 0 : Math.min(water[q], full);
			room += full - w;
			if (w >= full * (1 - 1.0e-12)) continue;
			// (by the pool's box: nothing of a pool that stands wholly over the sea is under it; and a dry pool wholly under it
			// is under it whole, its volume and moments known beforehand. A ship has many more pools than wet ones, and
			// cutting every one of them at the sea's plane was nearly all this cost.)
			int o = 6 * q;
			if (ux * (ux >= 0 ? bx[o] : bx[o + 3]) + uy * (uy >= 0 ? bx[o + 1] : bx[o + 4]) + uz * (uz >= 0 ? bx[o + 2] : bx[o + 5]) >= plane) continue;
			boolean under = ux * (ux >= 0 ? bx[o + 3] : bx[o]) + uy * (uy >= 0 ? bx[o + 4] : bx[o + 1]) + uz * (uz >= 0 ? bx[o + 5] : bx[o + 2]) <= plane;
			if (under && !(w > 0)) {
				vol += full;
				mx += fm[3 * q];
				my += fm[3 * q + 1];
				mz += fm[3 * q + 2];
				whollyUnder++;
				continue;
			}
			double eta = Double.NEGATIVE_INFINITY;
			if (w > 0) {
				if (level != null && q < level.length) eta = AircHydro.poolBottom(t, q, p) + level[q];
				else {
					eta = AircHydro.poolLevel(t, q, p, w, Double.NaN, s);
					solved++;
				}
				// (its own water stands as high as the sea or higher: no dry room under the sea. Only to save the work:
				// without this the difference below comes out not above nought and the pool is passed over all the same.)
				if (eta >= plane) continue;
			}
			if (under) {
				// (a wet pool wholly under the sea: its part under the sea is all of it, known beforehand too. Most of a ship's
				// rooms lie under her waterline; only those the waterline runs through are cut.)
				sea[AircClip.VOL] = full;
				sea[AircClip.MX] = fm[3 * q];
				sea[AircClip.MY] = fm[3 * q + 1];
				sea[AircClip.MZ] = fm[3 * q + 2];
				sea[AircClip.AREA] = 0;
				whollyUnder++;
			} else below(t, q, p, plane, sea);
			if (!(sea[AircClip.VOL] > 0)) continue;
			if (!(w > 0)) own[AircClip.VOL] = own[AircClip.MX] = own[AircClip.MY] = own[AircClip.MZ] = 0;
			else if (each != null && level != null && 4 * q + 3 < each.length) {
				own[AircClip.VOL] = each[4 * q];
				own[AircClip.MX] = each[4 * q + 1];
				own[AircClip.MY] = each[4 * q + 2];
				own[AircClip.MZ] = each[4 * q + 3];
			} else {
				below(t, q, p, eta, own);
				cut++;
			}
			double v = sea[AircClip.VOL] - own[AircClip.VOL];
			if (!(v > 0)) continue;
			vol += v;
			mx += sea[AircClip.MX] - own[AircClip.MX];
			my += sea[AircClip.MY] - own[AircClip.MY];
			mz += sea[AircClip.MZ] - own[AircClip.MZ];
			area += sea[AircClip.AREA];
		}
	}

	/**
	 * How far the pose may have turned (each part of its up), how far the ship may have risen or sunk (m), and what share of
	 * all the room the water in the ship may have changed by, for the last reckoning to stand; and for how many calls at most.
	 */
	public static final double TURN = 0.005, HEAVE = 0.05, WATER = 0.002;
	public static final int MOST_CALLS = 20;
	/** How often {@link #update} has reckoned anew; the height above the sea its centroid had when it last did. */
	public int reckoned;
	public double height;
	private AircTopology lastTopology;
	private double lastUx, lastUy, lastUz, lastH0, lastTotal, allRoom;
	private int age;

	/**
	 * As {@link #of(AircTopology, double[], AircPose, double[], double[])}, but only when the ship has turned, risen or sunk,
	 * or the water in it (`total`, m3 in all its pools) has changed, by more than the bounds above since the last reckoning,
	 * or that was MOST_CALLS calls ago; else what was reckoned then stands (false), and this call costs nothing that grows
	 * with the ship. (A reckoning goes through every pool of the ship, wet or dry: on a ship of thousands of pools that
	 * alone is half of what weighing its water costs.) A ship lying still is reckoned once a second; one that rolls and
	 * heaves, every few ticks. What uses the result must take the ship's height from {@link #height}, as it was then, and
	 * follow the ship's own height from there.
	 */
	public boolean update(AircTopology t, double[] water, AircPose p, double[] level, double[] each, double total) {
		if (t == lastTopology && ++age < MOST_CALLS && Math.abs(p.ux - lastUx) <= TURN && Math.abs(p.uy - lastUy) <= TURN && Math.abs(p.uz - lastUz) <= TURN && Math.abs(p.h0 - lastH0) <= HEAVE
				&& Math.abs(total - lastTotal) <= WATER * allRoom) return false;
		of(t, water, p, level, each);
		if (t != lastTopology) {
			allRoom = 0;
			for (double v : t.poolVolume) allRoom += v;
		}
		lastTopology = t;
		lastUx = p.ux;
		lastUy = p.uy;
		lastUz = p.uz;
		lastH0 = p.h0;
		lastTotal = total;
		age = 0;
		height = vol > 0 ? p.height(mx / vol, my / vol, mz / vol) : 0;
		reckoned++;
		return true;
	}

	/** The part of a pool under the plane u.x = eta: out[VOL], out[MX..MZ] (grid coordinates), out[AREA] (the plane inside the pool). */
	private void below(AircTopology t, int pool, AircPose p, double eta, double[] out) {
		double ux = p.ux, uy = p.uy, uz = p.uz, v = 0, x = 0, y = 0, z = 0, a = 0;
		for (int i : t.poolUnits[pool]) {
			AircBox b = t.units[i];
			double lo = ux * (ux >= 0 ? b.x0 : b.x1) + uy * (uy >= 0 ? b.y0 : b.y1) + uz * (uz >= 0 ? b.z0 : b.z1);
			if (eta <= lo) continue;
			double sx = b.x1 - b.x0, sy = b.y1 - b.y0, sz = b.z1 - b.z0;
			if (eta - lo >= Math.abs(ux) * sx + Math.abs(uy) * sy + Math.abs(uz) * sz) {
				double bv = sx * sy * sz;
				v += bv;
				x += bv * 0.5 * (b.x0 + b.x1);
				y += bv * 0.5 * (b.y0 + b.y1);
				z += bv * 0.5 * (b.z0 + b.z1);
				continue;
			}
			AircClip.signed(sx, sy, sz, ux, uy, uz, eta - lo, s);
			double bv = s[AircClip.VOL];
			v += bv;
			a += s[AircClip.AREA];
			x += bv * b.x0 + s[AircClip.MX];
			y += bv * b.y0 + s[AircClip.MY];
			z += bv * b.z0 + s[AircClip.MZ];
		}
		out[AircClip.VOL] = v;
		out[AircClip.MX] = x;
		out[AircClip.MY] = y;
		out[AircClip.MZ] = z;
		out[AircClip.AREA] = a;
	}
}
