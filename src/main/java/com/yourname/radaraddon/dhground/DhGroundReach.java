package com.yourname.radaraddon.dhground;

/**
 * FAR-MESH (PL-025 §8 ⑨, Fable 11-24 "lay it out as far as the horizon"): how far out the mesh reaches, how bent the made-up
 * planet is, and which tiers are drawn, by the camera's height over the sea. No game types (tools/ai/test_dh_ground.py runs it).
 * <ul>
 * <li>edge E = max(MIN_EDGE, d / 0.9), d = 2h / tan(DIP): looking level the horizon lies DIP (10 degrees) under level, the
 * ground fills at least the lower third of a 70-degree view, and the horizon is always on the mesh (at 0.9 of its edge);
 * at most the reach the server answers;</li>
 * <li>radius R = max(meshPlanetKm, (0.9 E)^2 / 2h): the horizon at 0.9 E; meshPlanetKm is the most the planet may bend
 * (R never smaller);</li>
 * <li>the finest tier a ring at least 2h wide, the coarsest the first whose ring reaches E, both with a little hysteresis
 * (a tier is let go only when the need is HYSTERESIS past it), the coarsest's ring cut to E.</li>
 * </ul>
 */
public final class DhGroundReach {
	private DhGroundReach() {
	}

	/** Where the horizon lies under level, looking level. */
	public static final double DIP = Math.toRadians(10);
	/** The least edge: tier 8's full ring (2048 m cells, 48 of them), what was drawn before ⑨'s reach. */
	public static final double MIN_EDGE = 2048.0 * 48;
	public static final double HYSTERESIS = 1.15;

	/** The mesh's edge (blocks) for a camera `h` over the sea, at most `maxBlocks`. */
	public static double edge(double h, double maxBlocks) {
		double d = 2 * Math.max(1, h) / Math.tan(DIP);
		return Math.min(maxBlocks, Math.max(MIN_EDGE, d / 0.9));
	}

	/** The made-up planet's radius (blocks): the horizon at 0.9 of the edge, never smaller than `planetBlocks`. */
	public static double radius(double h, double edge, double planetBlocks) {
		double r = 0.9 * edge;
		return Math.max(planetBlocks, r * r / (2 * Math.max(1, h)));
	}

	/**
	 * The smallest tier whose ring (`cells` of its cells) reaches `need`, at most TIERS - 1; `was` (the tier before, -1 none) is
	 * kept while it still reaches `need` and the one under it would not reach HYSTERESIS times it.
	 */
	public static int tier(double need, int cells, int least, int was) {
		int t = least;
		while (t < DhGroundTile.TIERS - 1 && (double) DhGroundTile.cell(t) * cells < need) t++;
		if (was > t && was < DhGroundTile.TIERS && (double) DhGroundTile.cell(was - 1) * cells < need * HYSTERESIS) return was;
		return t;
	}

	/** The finest tier drawn: its ring at least twice the height wide. */
	public static int from(double h, int cells, int was) {
		return tier(2 * Math.max(1, h), cells, 0, was);
	}

	/** The coarsest tier drawn: its ring reaches the edge. */
	public static int top(double edge, int cells, int from, int was) {
		return tier(edge, cells, from, was);
	}

	/** Every tier's ring radius (0 under `from`), the coarsest's cut to the edge. */
	public static double[] radii(int from, int top, int cells, double edge) {
		double[] r = DhGroundRings.radii(top + 1, from, cells);
		r[top] = Math.min(r[top], Math.max(edge, top > from ? r[top - 1] : 0));
		return r;
	}
}
