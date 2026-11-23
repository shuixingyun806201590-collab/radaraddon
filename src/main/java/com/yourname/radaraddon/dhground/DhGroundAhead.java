package com.yourname.radaraddon.dhground;

/**
 * FAR-MESH, server side (user 11-23: "by better technique, not lower settings"; Fable: after the rest): the tiles a fast mesh
 * client will want next, worked out before it asks. The server knows where its player (or the ship carrying it) goes; the
 * client's rings about where it will be LEADS seconds on (the finest three tiers drawn: those that fall behind) are made on the
 * tile threads when they are idle, and kept with the rest: when the client asks, they are known and go at once. Nothing is
 * sent for it, the allowance (DhGroundAsker) is the same; only the generator is asked, as for any tile. No game types
 * (tools/ai/test_dh_ground.py runs it as it is).
 */
public final class DhGroundAhead {
	/** Seconds on. */
	public static final double[] LEADS = {2.0, 4.0};
	/** Blocks a second under which there is nothing to do ahead. */
	public static final double SLOWEST = 30;

	private DhGroundAhead() {
	}

	/**
	 * The tiles of the client's finest three tiers about where it will be, nearest-to-then first, for each lead (sooner first):
	 * the same rings as DhGroundMesh (`cells` of a tier's cells, the finest drawn by the height over the sea, out to meshKm).
	 */
	public static long[] keys(double x, double z, double vx, double vz, double heightOverSea, int cells, double meshKm) {
		if (Math.hypot(vx, vz) < SLOWEST) return new long[0];
		double height = Math.max(1, heightOverSea);
		int from = 0;
		while (from < DhGroundTile.TIERS - 1 && (double) DhGroundTile.cell(from) * cells < 2 * height) from++;
		int top = from;
		while (top < DhGroundTile.TIERS - 1 && (double) DhGroundTile.cell(top) * cells < meshKm * 1000.0) top++;
		int fine = Math.min(top, from + 2);
		double[] radius = DhGroundRings.radii(fine + 1, from, cells);
		java.util.LinkedHashSet<Long> out = new java.util.LinkedHashSet<>();
		for (double lead : LEADS) for (long k : DhGroundRings.tiers(x + vx * lead, z + vz * lead, radius)) if (DhGroundTile.keyTier(k) <= fine) out.add(k);
		long[] a = new long[out.size()];
		int i = 0;
		for (long k : out) a[i++] = k;
		return a;
	}
}
