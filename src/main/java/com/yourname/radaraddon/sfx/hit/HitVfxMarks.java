package com.yourname.radaraddon.sfx.hit;

/**
 * VFX-HIT-2 what a hit leaves behind (pure Java; card 3.3): the mark on the struck face and, for a kinetic round that went
 * through, the spall thrown off the back of the armour. Kept apart from {@link HitVfxPlan} (the moment of impact) so each
 * can be tested on its own. Distance, particle setting and intensity scale the spall like the impact layers.
 */
public final class HitVfxMarks {
	public static final int DECAL_NONE = 0, DECAL_SCRAPE = 1, DECAL_DENT = 2, DECAL_HOLE = 3, DECAL_CHIP = 4, DECAL_SPLINTER = 5;
	/** Ticks a dark mark stays, and its fade at the end. */
	public static final int DECAL_LIFE = 600, DECAL_FADE = 100;
	/** Marks alive at once on one client; the oldest goes first. */
	public static final int MAX_DECALS = 200;

	public static final HitVfxMarks NONE = new HitVfxMarks(DECAL_NONE, 0f, 0f, 0, -1, new int[4], 0f);

	public final int decal;
	/** Half sizes along the decal's long (u) and short (v) face axis, blocks; equal for round marks. */
	public final float halfU, halfV;
	/** Ticks the hot layer glows (0 = no hot layer). */
	public final int hot;
	/** Back face distance along the shot (blocks), or -1: no spall. */
	public final double exit;
	public final int spallSparks, spallChips, spallEmbers, spallSmoke;
	/** Half size of the flash at the back face (0 = no spall). */
	public final float spallFlash;

	private HitVfxMarks(int decal, float halfU, float halfV, int hot, double exit, int[] s, float spallFlash) {
		this.decal = decal;
		this.halfU = halfU;
		this.halfV = halfV;
		this.hot = hot;
		this.exit = exit;
		this.spallSparks = s[0];
		this.spallChips = s[1];
		this.spallEmbers = s[2];
		this.spallSmoke = s[3];
		this.spallFlash = spallFlash;
	}

	public boolean spall() {
		return spallFlash > 0;
	}

	/** Particles: the decal's two layers, the spall flash and its pieces. */
	public int total() {
		return (decal != DECAL_NONE ? 1 + (hot > 0 ? 1 : 0) : 0) + (spall() ? 1 : 0) + spallSparks + spallChips + spallEmbers + spallSmoke;
	}

	/**
	 * @param exit     back face distance from the server (-1 = none)
	 * @param distance camera distance; beyond {@link HitVfxPlan#FAR} nothing is left behind
	 */
	public static HitVfxMarks of(HitSfxKind kind, HitSfxMaterial material, HitSfxCaliber caliber, int count, double exit, double distance,
	                             int setting, double intensity) {
		if (kind == null || material == null || caliber == null || kind.flyby()) return NONE;
		if (!(distance >= 0) || distance > HitVfxPlan.FAR) return NONE;
		int decal;
		float u, v;
		int hot;
		boolean steel = material == HitSfxMaterial.STEEL;
		if (steel && kind == HitSfxKind.RICOCHET) {
			decal = DECAL_SCRAPE;
			u = HitVfxPlan.pick(caliber, 0.24, 0.40, 0.48);   // run 4: smaller ones barely showed on white iron
			v = HitVfxPlan.pick(caliber, 0.05, 0.09, 0.14);
			hot = 15;
		} else if (steel && kind == HitSfxKind.PENETRATE) {
			decal = DECAL_HOLE;
			u = v = HitVfxPlan.pick(caliber, 0.14, 0.24, 0.36);
			hot = 40;
		} else if (steel) {   // non-penetration, and a round landing on a steel deck (smaller)
			decal = DECAL_DENT;
			u = v = HitVfxPlan.pick(caliber, 0.12, 0.20, 0.30) * (kind == HitSfxKind.SURFACE ? 0.7f : 1f);
			hot = 25;
		} else if (material == HitSfxMaterial.CONCRETE) {
			decal = DECAL_CHIP;
			u = v = HitVfxPlan.pick(caliber, 0.10, 0.18, 0.28);
			hot = 0;
		} else if (material == HitSfxMaterial.WOOD) {
			decal = DECAL_SPLINTER;
			u = v = HitVfxPlan.pick(caliber, 0.08, 0.14, 0.22);
			hot = 0;
		} else {   // earth, water: nothing stays
			decal = DECAL_NONE;
			u = v = 0f;
			hot = 0;
		}
		int[] s = new int[4];
		float flash = 0f;
		double ex = -1;
		if (steel && kind == HitSfxKind.PENETRATE && exit >= 0 && Double.isFinite(exit)) {
			ex = exit;
			double inten = Math.max(0.25, Math.min(2.0, Double.isFinite(intensity) ? intensity : 1.0));
			double f = HitVfxPlan.lod(distance, caliber) * HitVfxPlan.settingFactor(setting) * inten
					* Math.sqrt(Math.max(1, Math.min(9, count)));
			s[0] = HitVfxPlan.n(HitVfxPlan.pick(caliber, 14, 30, 55), f);
			s[1] = HitVfxPlan.n(HitVfxPlan.pick(caliber, 3, 6, 12), f);
			s[2] = HitVfxPlan.n(HitVfxPlan.pick(caliber, 4, 8, 16), f);
			s[3] = HitVfxPlan.n(HitVfxPlan.pick(caliber, 1, 1, 2), f);
			flash = HitVfxPlan.pick(caliber, 0.3, 0.5, 0.8);
		}
		if (decal == DECAL_NONE && flash == 0f) return NONE;
		return new HitVfxMarks(decal, u, v, hot, ex, s, flash);
	}
}
