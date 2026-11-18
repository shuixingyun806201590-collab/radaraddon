package com.yourname.radaraddon.limb.damage;

/**
 * LIMB-4 (docs/ai/tasks/2026-11-17-limb4-walker-art-damage.md §3.1): one leg's damage, pure (no game classes; the offline test
 * runs exactly this). Rules as the tracks' TR-4 (user 11-17: 沿用 TR-4): only big-gun AP, autocannon AP and HEAT jets hurt; the
 * numbers are {@code TrackDamage}'s.
 * <ul>
 *   <li>Every moving part (segment j = part entity j, the one hinge j turns) has {@link #FULL} points.</li>
 *   <li>A part at 0 breaks the leg there: {@link #broken()} = the lowest broken part; it and every part after it are gone
 *       (they fall off), the leg is not {@link #usable()} until repaired.</li>
 *   <li>Repair: {@link #REPAIR_TICKS} of wrench use, a pause longer than {@link #REPAIR_GAP} starts it over; then all full.</li>
 * </ul>
 * Top-level class.
 */
public final class LimbDamageCore {
	public static final double FULL = 100.0;
	/** Round kinds, the same codes as TrackDamage (BIG_AP / AUTO_AP / HEAT). */
	public static final int BIG_AP = 0, AUTO_AP = 1, HEAT = 2;
	public static final double DMG_BIG = 120.0, DMG_HEAT = 120.0, DMG_AUTO = 38.0, DMG_AUTO_FAST = 45.0;
	/** Wrench time for a repair (ticks) and the longest pause that keeps the progress. */
	public static final int REPAIR_TICKS = 160, REPAIR_GAP = 20;
	/** Damaged look: smoke under this, sparks under that (points). */
	public static final double SMOKE_BELOW = 60.0, SPARK_BELOW = 30.0;

	private double[] hp = new double[0];
	private int broken = -1;
	private int repairTicks;
	private long repairLast = Long.MIN_VALUE;

	/** Damage of one round (points); unknown kinds 0. */
	public static double damage(int round, boolean fast) {
		if (round == BIG_AP) return DMG_BIG;
		if (round == HEAT) return DMG_HEAT;
		if (round == AUTO_AP) return fast ? DMG_AUTO_FAST : DMG_AUTO;
		return 0.0;
	}

	/** Number of moving parts; a new part starts full, a leg rebuilt shorter drops the extra entries. */
	public void size(int n) {
		n = Math.max(0, n);
		if (n == hp.length) return;
		double[] h = new double[n];
		for (int i = 0; i < n; i++) h[i] = i < hp.length ? hp[i] : FULL;
		hp = h;
		if (broken >= n) broken = -1;
	}

	public int size() {
		return hp.length;
	}

	public double hp(int part) {
		return part >= 0 && part < hp.length ? hp[part] : FULL;
	}

	/** The lowest broken part (−1: whole). */
	public int broken() {
		return broken;
	}

	public boolean usable() {
		return broken < 0;
	}

	/** Anything to save / repair. */
	public boolean damaged() {
		if (broken >= 0) return true;
		for (double h : hp) if (h < FULL) return true;
		return false;
	}

	/** Whether part {@code part} is still on the leg (not past the break). */
	public boolean present(int part) {
		return part >= 0 && part < hp.length && (broken < 0 || part < broken);
	}

	/**
	 * One round on part {@code part}. Returns the part the leg now breaks at when this hit broke it (or broke it nearer the
	 * base), else −1. A part already gone takes nothing.
	 */
	public int hit(int part, int round, boolean fast) {
		if (!present(part)) return -1;
		double d = damage(round, fast);
		if (d <= 0.0) return -1;
		hp[part] = Math.max(0.0, hp[part] - d);
		if (hp[part] > 0.0) return -1;
		broken = part;
		return part;
	}

	/** Wrench use at game time {@code now} worth {@code ticks}; returns the progress (ticks). */
	public int repairStep(long now, int ticks) {
		if (repairLast == Long.MIN_VALUE || now - repairLast > REPAIR_GAP) repairTicks = 0;
		repairLast = now;
		repairTicks = Math.min(REPAIR_TICKS, repairTicks + Math.max(0, ticks));
		return repairTicks;
	}

	public boolean repairDone() {
		return repairTicks >= REPAIR_TICKS;
	}

	public void repairAll() {
		for (int i = 0; i < hp.length; i++) hp[i] = FULL;
		broken = -1;
		repairTicks = 0;
		repairLast = Long.MIN_VALUE;
	}

	/** Saved form: the points per part (copy). */
	public double[] hpArray() {
		return hp.clone();
	}

	/** From the saved form; out-of-range values clamped, a break past the parts dropped. */
	public void load(double[] points, int brokenAt) {
		hp = new double[points == null ? 0 : points.length];
		for (int i = 0; i < hp.length; i++) {
			double v = points[i];
			hp[i] = Double.isFinite(v) ? Math.max(0.0, Math.min(FULL, v)) : FULL;
		}
		broken = brokenAt >= 0 && brokenAt < hp.length ? brokenAt : -1;
		repairTicks = 0;
		repairLast = Long.MIN_VALUE;
	}

	/** Undamaged, no parts known (an old save without the key). */
	public void clear() {
		hp = new double[0];
		broken = -1;
		repairTicks = 0;
		repairLast = Long.MIN_VALUE;
	}
}
