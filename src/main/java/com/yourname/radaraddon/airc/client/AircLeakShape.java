package com.yourname.radaraddon.airc.client;

import com.yourname.radaraddon.airc.AircPortal;
import com.yourname.radaraddon.airc.AircTopology;

/**
 * AIRC-4: the water pouring through one opening, as a shape in the world. First the part of the opening the water stands in
 * on the side it comes from and is not met by water on the side it goes to; then the stream from there: it leaves along the
 * opening's normal at the speed its flow gives through that area (a breach deep under the sea shoots a jet across the cabin, a
 * hatch lets a column fall), falls as a thrown thing falls, runs down a wall it meets, and ends on the water or the floor
 * below. The stream narrows as it speeds up (the same water through a smaller section). A mutable holder the drawing and the
 * spray both fill; nothing is allocated.
 */
final class AircLeakShape {
	static final int MOST = 56;
	private static final double GRAVITY = 10.0, STEP = 0.5, CONTRACTION = 0.6;

	/** The pouring part of the opening: up to eight corners (world x y z), in order round it; its middle and its area. */
	final double[] wet = new double[24];
	int corners;
	double midX, midY, midZ, area;
	/** The unit normal of the opening towards the side the water goes to, in the world. */
	double nx, ny, nz;
	/** The pouring part's measures: across (level, in the opening) and the other way. */
	double wide, tall;
	/** How deep the water it comes from stands over the opening's middle (infinite: that pool is full). */
	double head;
	/** The height of the lowest point of the pouring part. */
	double lowY;
	/** The opening lies flat (a hatch) and the water goes down through it. */
	boolean floor;
	/** The stream's sections: middle, direction, how much of the opening's size is left, speed (m/s). */
	final double[] px = new double[MOST], py = new double[MOST], pz = new double[MOST], tx = new double[MOST], ty = new double[MOST], tz = new double[MOST], scale = new double[MOST], speed = new double[MOST];
	int sections;
	/** The section's own axes: `ax` is level and lies in the opening; a corner k of section i is middle + scale * (along[k] * a + up[k] * (t x a)). */
	double ax, ay, az;
	final double[] along = new double[8], up = new double[8];
	/** Where the stream ends: 0 nowhere (it runs out of sight), 1 on water, 2 on a floor; the place, and how it arrives. */
	int landing;
	double landX, landY, landZ, landSpeed, landVx, landVz;
	private final double[] ring = new double[24], next = new double[24];

	/**
	 * Fills the holder for opening `portal` of t, through which `flow` m3/s pass from its side a to its side b (negative: from
	 * b to a), the ship lying by the shipyard-to-world map m (inverse `inv`), the pools' water at the world heights `surface`
	 * (negative infinity: none, positive infinity: full) and the sea at seaY (NaN: none). False: nothing pours there to be seen.
	 */
	boolean compute(AircTopology t, int portal, float flow, double[] m, double[] inv, double[] surface, double seaY) {
		sections = 0;
		landing = 0;
		if (portal < 0 || portal >= t.portals.length || !(Math.abs(flow) > 0.004f)) return false;
		AircPortal p = t.portals[portal];
		int from = flow > 0 ? p.a : p.b, to = flow > 0 ? p.b : p.a;
		double sign = flow > 0 ? 1 : -1;
		double highWater = from < 0 ? seaY : surface[t.unitPool[from]];
		// (the water it comes from is not a water it can land on: see waterAt)
		int source = from < 0 ? -1 : t.unitPool[from];
		double lowWater = to < 0 ? seaY : surface[t.unitPool[to]];
		if (Double.isNaN(highWater)) return false;
		if (Double.isNaN(lowWater)) lowWater = Double.NEGATIVE_INFINITY;
		// the opening's corners, round it
		int axis = p.axis;
		for (int c = 0; c < 4; c++) {
			double u = c == 0 || c == 3 ? p.u0 : p.u1, v = c < 2 ? p.v0 : p.v1;
			double lx = (axis == 0 ? p.plane : u) + t.ox, ly = (axis == 1 ? p.plane : axis == 0 ? u : v) + t.oy, lz = (axis == 2 ? p.plane : v) + t.oz;
			ring[3 * c] = m[0] * lx + m[1] * ly + m[2] * lz + m[3];
			ring[3 * c + 1] = m[4] * lx + m[5] * ly + m[6] * lz + m[7];
			ring[3 * c + 2] = m[8] * lx + m[9] * ly + m[10] * lz + m[11];
		}
		nx = sign * m[axis];
		ny = sign * m[4 + axis];
		nz = sign * m[8 + axis];
		floor = Math.abs(ny) >= 0.7;
		// a hatch the water would have to rise through: it wells up, it does not pour
		if (floor && ny > 0) return false;
		// between the water it comes from (above which the opening is dry) and the water it meets (below which nothing pours)
		int n = clip(ring, 4, next, highWater, false);
		n = clip(next, n, wet, lowWater, true);
		if (n < 3) return false;
		corners = n;
		double low = Double.POSITIVE_INFINITY, high = Double.NEGATIVE_INFINITY;
		for (int k = 0; k < n; k++) {
			low = Math.min(low, wet[3 * k + 1]);
			high = Math.max(high, wet[3 * k + 1]);
		}
		// (a step of a few millimetres between two waters is still drawn: left out, the edge of the floor showed as a slit
		// between a room's water and the lower water of the passage it runs into)
		if (!floor && high - low < 0.002) return false;
		lowY = low;
		// its area and its middle (a fan round the first corner)
		double sx = 0, sy = 0, sz = 0, sum = 0;
		for (int k = 1; k + 1 < n; k++) {
			double ux = wet[3 * k] - wet[0], uy = wet[3 * k + 1] - wet[1], uz = wet[3 * k + 2] - wet[2];
			double vx = wet[3 * k + 3] - wet[0], vy = wet[3 * k + 4] - wet[1], vz = wet[3 * k + 5] - wet[2];
			double cx = uy * vz - uz * vy, cy = uz * vx - ux * vz, cz = ux * vy - uy * vx, a = 0.5 * Math.sqrt(cx * cx + cy * cy + cz * cz);
			sum += a;
			sx += a * (wet[0] + wet[3 * k] + wet[3 * k + 3]) / 3;
			sy += a * (wet[1] + wet[3 * k + 1] + wet[3 * k + 4]) / 3;
			sz += a * (wet[2] + wet[3 * k + 2] + wet[3 * k + 5]) / 3;
		}
		if (!(sum > 1.0e-3)) return false;
		area = sum;
		midX = sx / sum;
		midY = sy / sum;
		midZ = sz / sum;
		head = highWater - midY;
		// the section's level axis: across the opening; for a hatch, one of the ship's own axes in it
		ax = nz;
		ay = 0;
		az = -nx;
		double len = Math.sqrt(ax * ax + az * az);
		if (len < 0.2) {
			int ua = p.uAxis();
			ax = m[ua];
			ay = m[4 + ua];
			az = m[8 + ua];
			len = Math.sqrt(ax * ax + ay * ay + az * az);
		}
		ax /= len;
		ay /= len;
		az /= len;
		double bx = ny * az - nz * ay, by = nz * ax - nx * az, bz = nx * ay - ny * ax;
		double a0 = 0, a1 = 0, u0 = 0, u1 = 0;
		for (int k = 0; k < n; k++) {
			double dx = wet[3 * k] - midX, dy = wet[3 * k + 1] - midY, dz = wet[3 * k + 2] - midZ;
			along[k] = dx * ax + dy * ay + dz * az;
			up[k] = dx * bx + dy * by + dz * bz;
			a0 = Math.min(a0, along[k]);
			a1 = Math.max(a1, along[k]);
			u0 = Math.min(u0, up[k]);
			u1 = Math.max(u1, up[k]);
		}
		wide = Math.max(a1 - a0, 1.0e-3);
		tall = Math.max(u1 - u0, 1.0e-3);

		// the stream: out of the opening at the speed its flow gives (through the narrowed section just behind an edge), then thrown
		double q = Math.abs(flow), v0 = Math.min(Math.max(q / (CONTRACTION * area), 0.4), 14.0);
		// (it begins a little on the side the water comes from, so that it overlaps the water standing there: begun a little
		// on the far side, a slit of the hull's edge showed between the two, seen in the user's game)
		double x = midX - nx * 0.04, y = midY - ny * 0.04, z = midZ - nz * 0.04, vx = nx * v0, vy = ny * v0, vz = nz * v0;
		add(x, y, z, vx, vy, vz, 1.0);
		boolean slid = false;
		for (int step = 1; step < MOST - 1; step++) {
			// (longer steps the farther it has gone: water poured from a ship high over the sea still reaches the sea)
			double v = Math.sqrt(vx * vx + vy * vy + vz * vz), dt = (step < 16 ? STEP : step < 32 ? 2 * STEP : 4 * STEP) / Math.max(v, 3.2);
			// (3.2 m/s: what half a metre's fall gives. A slow stream took a second to a step and fell five metres in it: water
			// through a long low gap went straight from the gap to the floor in one piece, flat against the wall, unseen)
			double x1 = x + vx * dt, y1 = y + vy * dt - 0.5 * GRAVITY * dt * dt, z1 = z + vz * dt;
			double water = waterAt(t, inv, surface, seaY, source, x1, y1, z1);
			if (Double.isNaN(water)) {
				// a wall or a floor: how far along this step it is met
				double lo = 0, hi = 1;
				for (int i = 0; i < 4; i++) {
					double f = 0.5 * (lo + hi);
					if (Double.isNaN(waterAt(t, inv, surface, seaY, source, x + vx * dt * f, y + (vy * dt - 0.5 * GRAVITY * dt * dt) * f, z + vz * dt * f))) hi = f;
					else lo = f;
				}
				x += vx * dt * lo;
				y += (vy * dt - 0.5 * GRAVITY * dt * dt) * lo;
				z += vz * dt * lo;
				vy -= GRAVITY * dt * lo;
				if (!slid && vx * vx + vz * vz > 1.0) {
					// against a wall: it runs down it
					slid = true;
					double back = 0.08 / Math.sqrt(vx * vx + vz * vz);
					x -= vx * back;
					z -= vz * back;
					vx = vz = 0;
					if (vy > -0.5) vy = -0.5;
					add(x, y, z, vx, vy, vz, section(q, Math.max(-vy, 2.0)));
					continue;
				}
				land(2, x, y, z, vx, vy, vz, q);
				break;
			}
			if (y1 <= water) {
				// into the water below: where this step crosses its surface
				double f = y > y1 ? Math.min(Math.max((y - water) / (y - y1), 0), 1) : 0;
				land(1, x + (x1 - x) * f, water, z + (z1 - z) * f, vx, vy - GRAVITY * dt * f, vz, q);
				break;
			}
			x = x1;
			y = y1;
			z = z1;
			vy -= GRAVITY * dt;
			add(x, y, z, vx, vy, vz, section(q, Math.sqrt(vx * vx + vy * vy + vz * vz)));
		}
		return sections >= 2;
	}

	/**
	 * A hatch in a floor with only a little water running to it is not full of water: the water goes over its rim and falls
	 * as a curtain round the hole. So it is when the flow is small for the hole, and whenever the water over the hatch is
	 * shallow against the hatch's size (a hatch runs full only under water about half as deep as it is wide).
	 * (Drawn as a full hatch narrowing to its stream, a flat sheet of water lay across the whole
	 * opening with a thin column under its middle: seen in the user's game, at a stairwell.)
	 */
	boolean curtain() {
		return floor && sections > 1 && (scale[1] < 0.6 || head < 0.5 * Math.min(wide, tall));
	}

	/**
	 * How much of the pouring part's width (across) and of its height (thick) the stream is drawn with at its section c. The
	 * water fills the opening where it comes through; farther on it has only the section its flow needs at the speed it has
	 * there, and it loses that from its smaller measure first: a sheet over a door's sill stays as wide as the door and thins
	 * (it was shrunk alike both ways: a thin column hung from the middle of a sheet a door wide); a square hole's jet narrows
	 * alike both ways. Then it spreads, steadily, to nearly twice that.
	 */
	double across(int c) {
		if (curtain()) return 0.9;
		if (c == 0) return 1.0;
		return Math.pow(Math.min(Math.max(scale[c], 0.12), 1.0), 2.0 * tall / (wide + tall)) * spread(c);
	}

	double thick(int c) {
		if (curtain()) return 0.9;
		if (c == 0) return 1.0;
		return Math.min(Math.max(Math.pow(Math.min(Math.max(scale[c], 0.12), 1.0), 2.0 * wide / (wide + tall)), 0.04 / tall), 1.0) * spread(c);
	}

	/**
	 * How hard the stream lands, 0 to 1, by how far it fell: water that runs over a sill onto a floor or a water at nearly the
	 * sill's own height does not splash (it did: a burst of spray stood in every doorway two wet rooms shared, seen in the
	 * user's game); from half a metre up it splashes in full. A stream that lands nowhere in sight: 1.
	 */
	double force() {
		return landing == 0 ? 1.0 : Math.min(Math.max((lowY - landY - 0.1) / 0.4, 0.0), 1.0);
	}

	/** How much of the opening's size a stream of q m3/s has left at speed v. */
	private double section(double q, double v) {
		return Math.min(Math.max(Math.sqrt(q / (Math.max(v, 0.1) * area)), 0.1), 1.0);
	}

	private void add(double x, double y, double z, double vx, double vy, double vz, double s) {
		int i = sections++;
		double v = Math.sqrt(vx * vx + vy * vy + vz * vz);
		px[i] = x;
		py[i] = y;
		pz[i] = z;
		tx[i] = vx / v;
		ty[i] = vy / v;
		tz[i] = vz / v;
		scale[i] = s;
		speed[i] = v;
	}

	private void land(int kind, double x, double y, double z, double vx, double vy, double vz, double q) {
		landing = kind;
		landX = x;
		landY = y;
		landZ = z;
		landVx = vx;
		landVz = vz;
		landSpeed = Math.sqrt(vx * vx + vy * vy + vz * vz);
		add(x, y, z, vx, vy, vz, section(q, landSpeed));
	}

	/**
	 * At a world point: NaN when a block of the hull is there; otherwise the height of the water that rules there (the pool's
	 * the point is in, or the sea's outside the hull; negative infinity: none). The water the stream comes from (pool `source`,
	 * -1: the sea) counts as none: the stream begins a little on that side of its opening, under that water, and a slow one
	 * had not left it after its first step, so it "landed" on the very water it came from: a sheet across the hatch with
	 * spray on it and no stream below (seen in the user's game, at a stairwell with ankle-deep water above).
	 */
	private static double waterAt(AircTopology t, double[] inv, double[] surface, double seaY, int source, double x, double y, double z) {
		int gx = (int) Math.floor(inv[0] * x + inv[1] * y + inv[2] * z + inv[3]) - t.ox, gy = (int) Math.floor(inv[4] * x + inv[5] * y + inv[6] * z + inv[7]) - t.oy,
				gz = (int) Math.floor(inv[8] * x + inv[9] * y + inv[10] * z + inv[11]) - t.oz;
		int u = t.unitAt(gx, gy, gz);
		if (u >= 0) return t.unitPool[u] == source ? Double.NEGATIVE_INFINITY : surface[t.unitPool[u]];
		if (u == AircTopology.CELL_SOLID) return Double.NaN;
		return source == -1 || Double.isNaN(seaY) ? Double.NEGATIVE_INFINITY : seaY;
	}

	/** How wide the stream is drawn at its section c, as a share of the opening's size: the opening's own at the opening, widening half a metre's step at a time to nearly twice that. */
	static double spread(int c) {
		return 1.0 + Math.min(c * 0.11, 0.9);
	}

	/** Is a block of the hull at this world point? */
	/** A world point lies outside the hull (not in a pool, not in a block of the hull). */
	static boolean outsideAt(AircTopology t, double[] inv, double x, double y, double z) {
		return t.unitAt((int) Math.floor(inv[0] * x + inv[1] * y + inv[2] * z + inv[3]) - t.ox, (int) Math.floor(inv[4] * x + inv[5] * y + inv[6] * z + inv[7]) - t.oy,
				(int) Math.floor(inv[8] * x + inv[9] * y + inv[10] * z + inv[11]) - t.oz) == AircTopology.CELL_EXTERIOR;
	}

	static boolean solidAt(AircTopology t, double[] inv, double x, double y, double z) {
		return t.unitAt((int) Math.floor(inv[0] * x + inv[1] * y + inv[2] * z + inv[3]) - t.ox, (int) Math.floor(inv[4] * x + inv[5] * y + inv[6] * z + inv[7]) - t.oy,
				(int) Math.floor(inv[8] * x + inv[9] * y + inv[10] * z + inv[11]) - t.oz) == AircTopology.CELL_SOLID;
	}

	/** Keeps of a polygon the part under the height y (or over it): the usual clipping by one plane. */
	private static int clip(double[] in, int n, double[] out, double y, boolean keepAbove) {
		if (n < 3) return 0;
		if (Double.isInfinite(y)) {
			// nothing is cut off, or all of it
			if ((y > 0) == keepAbove) return 0;
			System.arraycopy(in, 0, out, 0, 3 * n);
			return n;
		}
		int count = 0;
		for (int k = 0; k < n && count < 8; k++) {
			int j = (k + 1) % n;
			double ya = in[3 * k + 1], yb = in[3 * j + 1];
			boolean ia = keepAbove ? ya >= y : ya <= y, ib = keepAbove ? yb >= y : yb <= y;
			if (ia) {
				out[3 * count] = in[3 * k];
				out[3 * count + 1] = ya;
				out[3 * count++ + 2] = in[3 * k + 2];
			}
			if (ia != ib && count < 8) {
				double f = (y - ya) / (yb - ya);
				out[3 * count] = in[3 * k] + f * (in[3 * j] - in[3 * k]);
				out[3 * count + 1] = y;
				out[3 * count++ + 2] = in[3 * k + 2] + f * (in[3 * j + 2] - in[3 * k + 2]);
			}
		}
		return count;
	}
}
