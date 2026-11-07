package com.yourname.radaraddon.ai.acm;

/**
 * Detection model of the ACM virtual nose radar (aircraft without a powered airborne radar block). Pure.
 * <ul>
 *   <li>Target with a baked X-band echo ring: the ring's detection range (BvrRadarGate rMax), capped at
 *   {@link #MAX_RANGE}.</li>
 *   <li>Otherwise RCS proxy from the target hull AABB: mean projected area of a box = surface / 4; radar
 *   equation R ~ sigma^(1/4), anchored at {@link #REF_RANGE} for a {@link #REF_X}x{@link #REF_Y}x{@link #REF_Z}
 *   fighter, clamped to [{@link #MIN_RANGE}, {@link #MAX_RANGE}].</li>
 *   <li>Own radar inside a jamming cover: only burn-through range {@link #JAM_BURN_RANGE}.</li>
 *   <li>Gimbal +-{@link #GIMBAL_DEG} off the nose; line of sight is checked by the adapter (AcmRadar).</li>
 * </ul>
 * MAX_RANGE stays well inside what a real airborne radar block searches (8000 search / 7000 lock), so a
 * player aircraft with a real radar still out-sees the virtual one.
 * 待 GPT 6 Astra 复核：REF_RANGE / MIN_RANGE / MAX_RANGE / JAM_BURN_RANGE / REF_X/Y/Z.
 */
public final class AcmRadarModel {
	/** 待 GPT 6 Astra 复核. Fighter-vs-fighter reference detection range, blocks. */
	public static final double REF_RANGE = 3000.0;
	/** 待 GPT 6 Astra 复核. Reference fighter hull (length x height x span), blocks. */
	public static final double REF_X = 14.0;
	public static final double REF_Y = 4.0;
	public static final double REF_Z = 12.0;
	/** 待 GPT 6 Astra 复核. */
	public static final double MIN_RANGE = 600.0;
	/** 待 GPT 6 Astra 复核. Also the virtual radar's query radius. */
	public static final double MAX_RANGE = 3500.0;
	/** 待 GPT 6 Astra 复核. */
	public static final double JAM_BURN_RANGE = 600.0;
	public static final double GIMBAL_DEG = 60.0;
	/**
	 * 待 GPT 6 Astra 复核. ALT-1 altitude bonus (sensor.RadarAltitudeGain): boosted range cap. The bonus may lift a
	 * range past {@link #MAX_RANGE} (a virtual-radar tuning cap, not a physical one) up to this, which stays inside
	 * the airborne radar block's 8000 search range, so a player with a real radar still out-sees the virtual one.
	 */
	public static final double ALT_MAX_RANGE = 7000.0;

	private AcmRadarModel() {
	}

	/** Mean projected area of a box (Cauchy: surface / 4), blocks^2. */
	public static double meanArea(double sx, double sy, double sz) {
		double x = Math.max(0.0, finite(sx));
		double y = Math.max(0.0, finite(sy));
		double z = Math.max(0.0, finite(sz));
		return (x * y + y * z + x * z) / 2.0;
	}

	public static double refArea() {
		return meanArea(REF_X, REF_Y, REF_Z);
	}

	/** Hull-size model only (no ring, no jamming). */
	public static double sizeRange(double sx, double sy, double sz) {
		double a = meanArea(sx, sy, sz);
		if (!(a > 0.0)) return MIN_RANGE;
		double r = REF_RANGE * Math.pow(a / refArea(), 0.25);
		return Math.max(MIN_RANGE, Math.min(MAX_RANGE, r));
	}

	/**
	 * Detection range for one aircraft target.
	 *
	 * @param ringRange echo-ring range (blocks) or NaN / &lt;= 0 when the target has no complete radar ring
	 * @param jammed    own radar position is inside an active jamming cover
	 */
	public static double detectRange(double sx, double sy, double sz, double ringRange, boolean jammed) {
		return detectRange(sx, sy, sz, ringRange, jammed, 1.0);
	}

	/**
	 * ALT-1: as above, with the pair altitude multiplier (max of observer / target curve) applied to the base
	 * range, capped at {@link #ALT_MAX_RANGE}. The jamming burn-through cap still applies after the bonus.
	 * altMul &lt;= 1 is exactly the old model.
	 */
	public static double detectRange(double sx, double sy, double sz, double ringRange, boolean jammed, double altMul) {
		double r = ringRange > 0.0 && Double.isFinite(ringRange) ? Math.min(MAX_RANGE, ringRange) : sizeRange(sx, sy, sz);
		if (altMul > 1.0) r = Math.min(Math.max(r, ALT_MAX_RANGE), r * altMul);
		if (jammed) r = Math.min(r, JAM_BURN_RANGE);
		return r;
	}

	/** Virtual radar query radius with the altitude bonus: MAX_RANGE x the curve's top multiplier, capped. */
	public static double queryRange(double maxMul) {
		double m = maxMul > 1.0 ? maxMul : 1.0;
		return Math.min(ALT_MAX_RANGE, MAX_RANGE * m);
	}

	/** Target direction (dx,dy,dz from own radar) inside the +-GIMBAL_DEG cone around the nose. */
	public static boolean inGimbal(double dx, double dy, double dz, double nx, double ny, double nz) {
		double dl = Math.sqrt(dx * dx + dy * dy + dz * dz);
		double nl = Math.sqrt(nx * nx + ny * ny + nz * nz);
		if (!(dl > 1.0e-3) || !(nl > 1.0e-4)) return false;
		return (dx * nx + dy * ny + dz * nz) / (dl * nl) >= Math.cos(Math.toRadians(GIMBAL_DEG));
	}

	private static double finite(double v) {
		return Double.isFinite(v) ? v : 0.0;
	}
}
