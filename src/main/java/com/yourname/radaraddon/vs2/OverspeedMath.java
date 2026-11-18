package com.yourname.radaraddon.vs2;

import java.util.Arrays;
import java.util.LinkedHashSet;

/**
 * VSPEED-1 (docs/ai/tasks/2026-11-17-vspeed1-overspeed-chunks.md 3.2): the pure arithmetic of the lane and of the readiness speed
 * limit. A VS 2.3 ship running into a chunk that is not in its physics world meets solid terrain (Krunch
 * getUnloadedLodSolidBlockState) and loses all its speed at once; VS takes a chunk into physics only when it ticks and is a key of
 * the ticket map. The lane is every chunk column the hull's footprint (grown by FOOT metres) sweeps along its horizontal velocity:
 * all columns, not the centre one only (bench s-w0: a hull whose side lay on a chunk border still hit the column beside it 509
 * times). The room is how far the footprint can move along a direction before it touches a column that is not ready; anything
 * not listed as ready counts as not ready. No Minecraft or VS types: tools/ai/test_vspeed_overspeed.py runs it. Top-level class.
 */
public final class OverspeedMath {

	/** Metres the hull's footprint is grown by on every side (VS contacts reach a little past the blocks). */
	public static final double FOOT = 2.0;
	/** Sampling step along the direction of travel, metres (a quarter chunk: a column is never stepped over). */
	public static final double STEP = 4.0;
	/**
	 * Each sampled footprint is grown by a further half step: the footprint moved anywhere within half a step of a sample lies
	 * inside it, so the samples together cover the whole sweep, diagonals included (offline test: a 4 m sampling without it
	 * missed corner columns of a diagonal sweep).
	 */
	static final double GROW = FOOT + STEP / 2;
	/** Shortest lane, metres. */
	public static final double MIN_AHEAD = 64.0;

	private OverspeedMath() {}

	/**
	 * Chunk columns (packed as ChunkPos.asLong) the footprint [minX, maxX] x [minZ, maxZ] covers now and along (vx, vz) for
	 * clamp(speed * seconds, MIN_AHEAD, maxAhead) metres, near first, at most max. No horizontal speed: the footprint only.
	 */
	public static long[] lane(double minX, double minZ, double maxX, double maxZ, double vx, double vz, double seconds, double maxAhead, int max) {
		LinkedHashSet<Long> out = new LinkedHashSet<>();
		double v = Math.hypot(vx, vz);
		double reach = 0;
		double ux = 0, uz = 0;
		if (Double.isFinite(v) && v > 1e-6) {
			ux = vx / v;
			uz = vz / v;
			reach = Math.max(MIN_AHEAD, Math.min(maxAhead, v * seconds));
		}
		for (double s = 0; s <= reach + 1e-9 && out.size() < max; s += STEP) {
			addFootprint(out, minX + ux * s, minZ + uz * s, maxX + ux * s, maxZ + uz * s, max);
			if (reach == 0) break;
		}
		long[] r = new long[Math.min(max, out.size())];
		int i = 0;
		for (long p : out) {
			if (i == r.length) break;
			r[i++] = p;
		}
		return r;
	}

	/**
	 * Metres the footprint can move along the unit direction (dx, dz) before it touches a column that is not in `ready` (sorted, as
	 * from {@link #sorted}); looks at most `need` metres ahead (returns `need` when all of that is ready). Conservative: one STEP is
	 * taken off the first distance that touches a column not ready. A footprint already touching one: 0.
	 */
	public static double room(double minX, double minZ, double maxX, double maxZ, double dx, double dz, long[] ready, double need) {
		if (ready == null || !(need > 0)) return 0;
		double d = Math.hypot(dx, dz);
		if (!(d > 1e-9) || !Double.isFinite(d)) return allReady(minX, minZ, maxX, maxZ, ready) ? need : 0;
		double ux = dx / d, uz = dz / d;
		for (double s = 0; s <= need; s += STEP) {
			if (!allReady(minX + ux * s, minZ + uz * s, maxX + ux * s, maxZ + uz * s, ready)) return Math.max(0, s - STEP);
		}
		return need;
	}

	/**
	 * {@link #room} for a footprint seen when the ship's reference point stood at (refX, refZ), the ship's reference point now
	 * being at (posX, posZ): the footprint moves with it. Both points must be the same point of the ship (code review C1: the
	 * centre of mass, from the transform, on both threads).
	 */
	public static double roomMoved(double minX, double minZ, double maxX, double maxZ, double refX, double refZ, double posX, double posZ,
			double dx, double dz, long[] ready, double need) {
		double ox = posX - refX, oz = posZ - refZ;
		return room(minX + ox, minZ + oz, maxX + ox, maxZ + oz, dx, dz, ready, need);
	}

	/** sqrt(2 * decel * room): the speed from which the ship still stops within `room`; 0 when there is no room. */
	public static double allowed(double room, double decel) {
		if (!(room > 0) || !(decel > 0)) return 0;
		return Math.sqrt(2 * decel * room);
	}

	/**
	 * How many new lane tickets one ship may add now: up to its in-flight cap and what is left of the global one, scaled by
	 * g = clamp((msptHard - mspt) / (msptHard - msptSoft), 0, 1) (the one formula of the card, 3.2).
	 */
	public static int newTickets(int perShip, int inflight, int globalLeft, double mspt, double msptSoft, double msptHard) {
		int room = Math.min(perShip - inflight, globalLeft);
		if (room <= 0) return 0;
		double span = msptHard - msptSoft;
		double g = span > 0 ? (msptHard - mspt) / span : (mspt < msptHard ? 1 : 0);
		if (!Double.isFinite(g)) g = 0;
		g = Math.max(0, Math.min(1, g));
		return (int) Math.floor(room * g);
	}

	/** The packed chunk positions sorted for {@link #room} (copied). */
	public static long[] sorted(long[] chunks) {
		long[] r = chunks == null ? new long[0] : chunks.clone();
		Arrays.sort(r);
		return r;
	}

	/** Same packing as {@code ChunkPos.asLong}. */
	public static long pack(int cx, int cz) {
		return (long) cx & 0xFFFFFFFFL | ((long) cz & 0xFFFFFFFFL) << 32;
	}

	public static int x(long p) {
		return (int) (p & 0xFFFFFFFFL);
	}

	public static int z(long p) {
		return (int) (p >>> 32 & 0xFFFFFFFFL);
	}

	private static boolean allReady(double minX, double minZ, double maxX, double maxZ, long[] ready) {
		int x0 = chunk(minX - GROW), x1 = chunk(maxX + GROW), z0 = chunk(minZ - GROW), z1 = chunk(maxZ + GROW);
		for (int cx = x0; cx <= x1; cx++) {
			for (int cz = z0; cz <= z1; cz++) {
				if (Arrays.binarySearch(ready, pack(cx, cz)) < 0) return false;
			}
		}
		return true;
	}

	private static void addFootprint(LinkedHashSet<Long> out, double minX, double minZ, double maxX, double maxZ, int max) {
		int x0 = chunk(minX - GROW), x1 = chunk(maxX + GROW), z0 = chunk(minZ - GROW), z1 = chunk(maxZ + GROW);
		for (int cx = x0; cx <= x1 && out.size() < max; cx++) {
			for (int cz = z0; cz <= z1 && out.size() < max; cz++) out.add(pack(cx, cz));
		}
	}

	private static int chunk(double block) {
		return (int) Math.floor(block) >> 4;
	}
}
