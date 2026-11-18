package com.yourname.radaraddon.limb;

/**
 * LIMB-3 R2 (user 11-17 「测试转向 爬坡 越过障碍 下坡 森林复杂地形」): a walking leg adapting to the walk's turn and to the
 * ground, one tick at a time. Frames: the walk frame is the body's horizontal plane, x along the walking direction, y to
 * its right; yaw rate + = turning right (clockwise seen from above, the hip yaw's sense).
 * <ul>
 *   <li>{@link #steer}: a turning body's ground moves past each foot at −(v + ω × r): the leg's hip yaw turns its foot's
 *       path toward that (clamped to ±{@link LimbKinematics#YAW_MAX}), its stride covers the part along the path (signed:
 *       a leg on the inside of a tight turn may push the other way). The yaw is never flipped by 180° to keep a stride
 *       positive (offline: a leg whose ground went past sideways flipped ±20° in a tick, the servos lagged 22°, the feet
 *       slipped 10–14 m/s); it only jumps where the ground runs straight backward. Straight (ω = 0): the plan's stride,
 *       no yaw.</li>
 *   <li>{@link #turnRate}: the yaw rate asked for plus a pull toward the heading the walk should have (heading hold:
 *       a straight walk stays straight, a turn turns by what was asked).</li>
 *   <li>{@link #height}: every leg reaches for the ground where its foot is (stance) or will land (swing): its height is
 *       the nominal one plus how much lower that ground is than the legs' average ground - the body rides level at the
 *       nominal height over the average ground (up a slope the front legs shorten, the hind ones lengthen), within
 *       [{@link #H_MIN}, {@link #H_MAX}] of the leg. The nominal height is {@link LimbGait#HEIGHT} of the leg, near its
 *       reach: where the lowest ground needs more, the whole body crouches (every leg as much) so that leg still reaches
 *       ({@link #REACH}; offline up a 1:3 hill without it the hind legs stood straight, the body tipped back with the
 *       slope, a hind foot swung into a step's riser and the walker rolled over).</li>
 *   <li>{@link #lift}: a swing clears the highest ground along its path by {@link #CLEAR} (a log, a step, a wall up to
 *       what the leg can fold to), reckoned from where the hip really is (a tilted or crouched body's hip is lower).</li>
 * </ul>
 * Pure (no game classes). Top-level class.
 */
public final class LimbAdapt {
	/**
	 * Leg height range (share of the leg length): folded / stretched. Folded is also never shorter than the knee allows
	 * ({@link LimbLeg#minReach}, plus {@link #FOLD_MARGIN}): offline the walker planned lifts down to 0.45 of the leg while its
	 * ±90° knee stops at 0.71 - the clamped knee threw the swinging foot forward into the next step.
	 */
	public static final double H_MIN = 0.35, H_MAX = 0.95, FOLD_MARGIN = 0.1;
	/** Levelling: share of a hip's height error (below the hips' centroid) its leg reaches out further. */
	public static final double LEVEL_GAIN = 0.5;
	/** The legs' reach before the body crouches (share of the leg length): room above it for levelling. */
	public static final double REACH = 0.92;
	/**
	 * Room (blocks) a leg keeps for lifting its foot over a step (a block and some clearance): a slope steeper than the legs
	 * can take up with that room left is followed by the body ({@link #plane}).
	 */
	public static final double LIFT_ROOM = 1.0;
	/** A leg reaches at most this far (blocks) past the ground under it: it pushes, it never punches through. */
	public static final double PRESS = 0.15;
	/** Clearance (blocks) of a swinging foot's sole over the highest ground on its path. */
	public static final double CLEAR = 0.4;
	/** Heading hold: deg/s of turn per degree of heading error; the most the hold adds (deg/s). */
	public static final double HEADING_GAIN = 0.5, HOLD_MAX = 8.0;
	/** The turn rate changes at most this much per tick (deg/s): a leg's yaw and stride follow a smooth turn. */
	public static final double TURN_SLEW = 1.0;
	/**
	 * R3d: up to this reach (blocks: the farthest foot from the hips' centroid, the test quadruped's 5.1) the turn rate
	 * changes {@link #TURN_SLEW} a tick; further out as (TURN_REACH / reach)^{@link #TURN_REACH_POW} of it.
	 */
	public static final double TURN_REACH = 5.2, TURN_REACH_POW = 1.0;
	/**
	 * Most a corner's ground may run off the walking direction (degrees) in a turn: the hip yaw takes {@link LimbKinematics#YAW_MAX}
	 * of it, the rest slips (offline at 1.5 m/s, 15°/s, corners ~50° off: tilt 7–14°, slip 6–9 m/s). Sets the tightest turn
	 * (radius about reachAlong / tan + reachSide): the walker turns while it walks, not on the spot.
	 */
	public static final double PATH_MAX = 30.0;
	/**
	 * R3 (user 11-17 「机动性肯定是还需要更敏捷的」): a walk at SPIN_SPEED m/s or more turns at least SPIN deg/s (slower
	 * walks, that much less): a tight turn - offline 0.5 m/s, 12 deg/s, about a 2.4-block radius, tilt 8°. Not on the spot:
	 * with the hips' ±20° of yaw the feet slide sideways, and at 0.05 m/s the walker rocked 33° and hardly turned.
	 */
	public static final double SPIN = 12.0, SPIN_SPEED = 0.5;
	/** The heading the walk should have stays at most this far (degrees) ahead of where it is (no turning on afterwards). */
	public static final double LEAD_MAX = 20.0;

	private LimbAdapt() {}

	/**
	 * {signed stride (blocks), hip yaw (degrees)} of a leg whose hip is {@code along} / {@code side} (walk frame) from the
	 * hips' centroid, the body going {@code v} m/s and turning {@code omegaDeg} deg/s, at this duty / cycle; the stride
	 * at most {@code strideMax} either way.
	 */
	public static double[] steer(double v, double omegaDeg, double along, double side, double duty, double cycleTicks, double strideMax) {
		return steer(v, omegaDeg, along, side, duty, cycleTicks, strideMax, Double.NaN);
	}

	/**
	 * R3c: the hip's yaw turns at most {@link #YAW_RATE} deg/s from {@code yawWas} (last tick's; NaN = free), the stride
	 * along the yaw it gets. A slow walk's turn is a few tenths of a degree a second either way (the heading hold), yet
	 * its ground runs past the corner feet 20° off the walk: the yaw flipped ±20° in a tick or two, a planted foot was
	 * swung sideways with it (offline 0.1 m/s: 2 m/s, the foot under the hip; pitched, the foot 1.3 out: 7 m/s, the body
	 * jolted 6° round).
	 */
	public static final double YAW_RATE = 90.0;

	public static double[] steer(double v, double omegaDeg, double along, double side, double duty, double cycleTicks, double strideMax,
			double yawWas) {
		double w = Math.toRadians(Double.isFinite(omegaDeg) ? omegaDeg : 0.0);
		double ux = v - w * side, uy = w * along;
		double phi = Math.toDegrees(Math.atan2(uy, ux));
		double yaw = LimbKinematics.clamp(phi, LimbKinematics.YAW_MAX);
		if (Double.isFinite(yawWas)) {
			yaw = yawWas + Math.max(-YAW_RATE / 20.0, Math.min(YAW_RATE / 20.0, yaw - yawWas));
		}
		double a = Math.toRadians(yaw);
		double along2 = ux * Math.cos(a) + uy * Math.sin(a);
		double stride = along2 * duty * cycleTicks / 20.0;
		if (!Double.isFinite(stride)) {
			stride = 0.0;
		}
		return new double[] {Math.max(-strideMax, Math.min(strideMax, stride)), yaw};
	}

	/**
	 * {body speed (m/s), turn rate (deg/s)} a turn leaves room for: the farthest hip ({@code reachAlong}, {@code reachSide})
	 * runs at most {@code uMax} over the ground - a sharp turn slows the walk (the outer legs' strides are the limit), a turn
	 * on the spot turns no faster than that.
	 */
	public static double[] fit(double v, double omegaDeg, double reachAlong, double reachSide, double uMax) {
		return fit(v, omegaDeg, reachAlong, reachSide, uMax, false);
	}

	/** R3: as above; {@code asked}: a turn is asked (not only the heading hold) - it may turn as tight as {@link #SPIN}. */
	public static double[] fit(double v, double omegaDeg, double reachAlong, double reachSide, double uMax, boolean asked) {
		double w = Math.toRadians(Double.isFinite(omegaDeg) ? omegaDeg : 0.0);
		if (!(uMax > 0.0) || !(v >= 0.0)) {
			return new double[] {0.0, 0.0};
		}
		double tan = Math.tan(Math.toRadians(PATH_MAX));
		// R3: the tight-turn floor from the walk's asked speed (not as the turn slows it: the two fed each other, offline), for
		// an asked turn only (the heading hold turning harder cost the terrain variants: 128 of 140 through, 133 without)
		double spin = asked ? Math.toRadians(SPIN) * Math.min(1.0, v / SPIN_SPEED) : 0.0;
		for (int pass = 0; pass < 2; pass++) {
			// the turn: no corner's ground may run more than PATH_MAX off the walking direction (yaw ±20 + what slips)
			double wMax = Math.max(tan * v / Math.max(1.0e-6, reachAlong + tan * reachSide), spin);
			w = Math.max(-wMax, Math.min(wMax, w));
			// the speed: the outer legs' ground at most uMax
			double room = Math.sqrt(Math.max(0.0, uMax * uMax - w * reachAlong * w * reachAlong)) - Math.abs(w) * reachSide;
			v = Math.max(0.0, Math.min(v, room));
		}
		return new double[] {v, Math.toDegrees(w)};
	}

	/**
	 * R3d: how much the turn rate may change a tick (deg/s) on a walker whose farthest foot is {@code reach} blocks from the
	 * hips' centroid (NaN / unknown: {@link #TURN_SLEW}). A far foot's yaw follows the turn rate times its reach over the
	 * speed: offline a 0.5 m/s octopod crawl (reach 8.9) starting a 15 deg/s turn yawed its hind hips past YAW_RATE and slid
	 * its loaded feet 4.4 m/s (a hexapod 4.7); slewing as 5.2 / reach: 3.0 (2.8).
	 */
	public static double turnSlew(double reach) {
		return Double.isFinite(reach) && reach > TURN_REACH ? TURN_SLEW * Math.pow(TURN_REACH / reach, TURN_REACH_POW) : TURN_SLEW;
	}

	/** The target heading pulled back to at most {@link #LEAD_MAX} ahead of / behind {@code heading}: the correction (degrees). */
	public static double leadCorrection(double target, double heading) {
		double e = wrap(target - heading);
		return e > LEAD_MAX ? LEAD_MAX - e : e < -LEAD_MAX ? -LEAD_MAX - e : 0.0;
	}

	/** Turn rate (deg/s) toward {@code target} heading from {@code heading} (degrees) while {@code cmd} deg/s is asked. */
	public static double turnRate(double cmd, double target, double heading) {
		double hold = HEADING_GAIN * wrap(target - heading);
		return cmd + Math.max(-HOLD_MAX, Math.min(HOLD_MAX, Double.isFinite(hold) ? hold : 0.0));
	}

	/** Heading (degrees, north 0, east 90: + clockwise from above) of a horizontal world direction (dx, dz). */
	public static double heading(double dx, double dz) {
		return Math.toDegrees(Math.atan2(dx, -dz));
	}

	/** An angle in (−180, 180]. */
	public static double wrap(double deg) {
		double a = deg % 360.0;
		if (a > 180.0) {
			a -= 360.0;
		} else if (a <= -180.0) {
			a += 360.0;
		}
		return a;
	}

	/**
	 * The slope the body follows, from the legs' grounds along the walk (least squares over the hips' places along the
	 * walking direction, {@code along}, walk frame): {ā, ḡ (the average), slope (per block forward), deepest}.
	 * <ul>
	 *   <li>Along the walk only: four feet fit with a plane in two directions took one foot on a log for a slope across
	 *       the body's diagonal, the body leaned that way and the opposite foot came off the ground (offline); a bump
	 *       under a foot is that leg's to take up.</li>
	 *   <li>The body stays level while the legs can take the slope up with {@link #LIFT_ROOM} to spare between their
	 *       reach ({@link #REACH}) and their fold ({@link #hMin}); steeper, it follows the part beyond that (offline: a
	 *       level body on 1:2 stairs had its front legs folded flat and its hind legs at full reach, no foot could
	 *       lift over the next step; a body following 0.6 of every slope leaned its weight back over the hind feet and
	 *       rolled off them).</li>
	 *   <li>deepest = the most any leg reaches past the nominal height with that followed (what the body crouches for,
	 *       {@link #crouch}).</li>
	 * </ul>
	 * Fewer than two places apart: flat. NaN grounds are left out; none: null.
	 */
	public static double[] plane(double[] along, double[] g, int n, LimbLeg leg) {
		return plane(along, g, n, leg, 0.0);
	}

	/**
	 * R3c: as {@link #plane(double[], double[], int, LimbLeg)} with the body pitched {@code pitch} (slope per block forward,
	 * + nose up, LimbPose#slope) on top of the slope it follows: the plane's slope is both (each leg's height takes up its
	 * share; the deepest leg's need with it), {@link #planeSlope} stays the followed slope alone (LimbPose#lean moves the
	 * feet for the pitch), {@link #planePitch} the pitch. {ā, ḡ, slope, deepest, pitch}.
	 */
	public static double[] plane(double[] along, double[] g, int n, LimbLeg leg, double pitch) {
		double sa = 0, sg = 0;
		int m = 0;
		for (int i = 0; i < n; i++) {
			if (Double.isFinite(g[i]) && Double.isFinite(along[i])) {
				sa += along[i];
				sg += g[i];
				m++;
			}
		}
		if (m == 0) {
			return null;
		}
		double ma = sa / m, mg = sg / m, aa = 0, ag = 0;
		for (int i = 0; i < n; i++) {
			if (Double.isFinite(g[i]) && Double.isFinite(along[i])) {
				aa += (along[i] - ma) * (along[i] - ma);
				ag += (along[i] - ma) * (g[i] - mg);
			}
		}
		double slope = aa > 1.0e-6 ? ag / aa : 0.0, lo = Double.POSITIVE_INFINITY, hi = Double.NEGATIVE_INFINITY;
		for (int i = 0; i < n; i++) {
			if (Double.isFinite(g[i]) && Double.isFinite(along[i])) {
				lo = Math.min(lo, along[i]);
				hi = Math.max(hi, along[i]);
			}
		}
		double span = Math.abs(slope) * (hi - lo), room = slopeRoom(leg, LIFT_ROOM);
		double follow = span > 1.0e-6 ? Math.max(0.0, Math.min(1.0, 1.0 - Math.max(0.0, room) / span)) : 0.0;
		double p = Double.isFinite(pitch) ? pitch : 0.0;
		double[] pl = {ma, mg, follow * slope + p, 0.0, p};
		double deep = Double.NEGATIVE_INFINITY;
		for (int i = 0; i < n; i++) {
			if (Double.isFinite(g[i]) && Double.isFinite(along[i])) {
				deep = Math.max(deep, (mg - g[i]) - (mg - planeAt(pl, along[i])));
			}
		}
		pl[3] = deep;
		return pl;
	}

	/** The followed slope's height at {@code along} (walk frame); null: NaN. */
	public static double planeAt(double[] pl, double along) {
		return pl == null ? Double.NaN : pl[1] + pl[2] * (along - pl[0]);
	}

	/**
	 * R3c: the plane's height at the hip of a leg whose foot is at {@code along} and whose hip is {@code hipAlong} from the
	 * hips' centroid (walk frame): the followed slope at the foot, the body's pitch at the hip - where the levelling wants
	 * the hip ({@link #height}: the hips turn with the body; the legs' heights take the pitch up at the feet, which stay
	 * where they stand - LimbPose#lean). Offline with the pitch at the feet for both a 12° pitch made 12.7° (peak 14°, the
	 * feet 8.2 apart, the hips 7), at the hips for both 10.8°.
	 */
	public static double planeAt(double[] pl, double along, double hipAlong) {
		if (pl == null) {
			return Double.NaN;
		}
		double p = planePitch(pl);
		return pl[1] + (pl[2] - p) * (along - pl[0]) + p * (Double.isFinite(hipAlong) ? hipAlong : along - pl[0]);
	}

	/** The slope's average ground (NaN = none). */
	public static double planeRef(double[] pl) {
		return pl == null ? Double.NaN : pl[1];
	}

	/** The deepest leg's need (NaN = none). */
	public static double planeDeep(double[] pl) {
		return pl == null ? Double.NaN : pl[3];
	}

	/**
	 * A leg's height (hip to foot centre) over ground {@code g} (NaN grounds = flat):
	 * <ul>
	 *   <li>the body rides {@code hNom} over the legs' average ground {@code ref}, along the slope it follows
	 *       ({@code plane}: that slope's height at this leg, {@link #plane}), crouched as the deepest leg needs ({@code deep},
	 *       {@link #crouch}); the leg takes up the rest: how much lower its ground is than that;</li>
	 *   <li>levelling: {@code below} = how far this hip is below the hips' centroid (world height) less how far it should
	 *       be (the slope followed) - the leg reaches {@link #LEVEL_GAIN} of that further;</li>
	 *   <li>at most {@link #PRESS} past {@code reach} (from the hip along the leg to where the foot would touch the ground,
	 *       measured with the body as it is; NaN = unknown): a leg whose body hangs lower than planned pushes it up (a
	 *       foot load of up to {@link LimbFootContact#PEAK} times its share) rather than driving the foot into the ground
	 *       past {@link LimbFootContact#MAX_DEPTH} (offline up a hill: hind feet came down a block and a half into a
	 *       step, held nothing, the walker rolled over);</li>
	 *   <li>within [{@link #H_MIN}, {@link #H_MAX}] of the leg.</li>
	 * </ul>
	 */
	public static double height(double hNom, double ref, double plane, double deep, double g, LimbLeg leg, double below, double reach) {
		return height(hNom, ref, plane, Double.NaN, deep, g, leg, below, reach);
	}

	/**
	 * R3c: as above with the plane at the hip ({@code planeHip}, {@link #planeAt(double[], double, double)}; NaN = {@code plane})
	 * for the levelling: the leg takes the plane up at its foot, the hip is held to the plane at the hip.
	 */
	public static double height(double hNom, double ref, double plane, double planeHip, double deep, double g, LimbLeg leg, double below,
			double reach) {
		boolean known = Double.isFinite(ref);
		double tilt = known && Double.isFinite(plane) ? ref - plane : 0.0;
		double tiltHip = known && Double.isFinite(planeHip) ? ref - planeHip : tilt;
		double h = hNom - crouch(hNom, deep, leg) + (known && Double.isFinite(g) ? ref - g : 0.0) - tilt
				+ (Double.isFinite(below) ? LEVEL_GAIN * (below - tiltHip) : 0.0);
		return press(h, reach, leg);
	}

	/** {@code h} at most {@link #PRESS} past {@code reach} (NaN = unknown), within [{@link #H_MIN}, {@link #H_MAX}] of the leg. */
	public static double press(double h, double reach, LimbLeg leg) {
		if (Double.isFinite(reach)) {
			h = Math.min(h, reach + PRESS);
		}
		return Math.max(hMin(leg), Math.min(hMax(leg), h));
	}

	/**
	 * The leg's shortest height: {@link #H_MIN} of it, never more folded than its knee allows (R3e: nor an arched leg
	 * above its band, LimbLeg#foldLimit).
	 */
	public static double hMin(LimbLeg leg) {
		if (leg.arch()) {
			// R3e: H_MIN of the size it walks as, within its own band (minReach is knee and ankle bent alike, not how it folds)
			return Math.max(H_MIN * leg.size(), leg.foldLimit());
		}
		return Math.max(H_MIN * leg.length(), leg.minReach() + FOLD_MARGIN);
	}

	/** The leg's longest height (R3e: an arched leg's no deeper than its band, LimbLeg#reachLimit). */
	public static double hMax(LimbLeg leg) {
		return Math.min(H_MAX * leg.length(), leg.reachLimit());
	}

	/**
	 * R3e: the height (blocks) between its farthest-apart feet the legs take up while the body stays level, {@code room}
	 * kept: from the deepest reach ({@link #reachMax}) to the fold ({@link #hMin}); a leg standing nearer its fold than its
	 * reach takes the slope about where it stands - the body crouches but never rises - so at most twice its fold room
	 * (offline an arched 2/3/5 leg, standing 2.3 over its fold and 3.1 under its reach, stayed level up a 27° slope, its
	 * front legs folded flat with no lift left, and stalled at the third step).
	 */
	public static double slopeRoom(LimbLeg leg, double room) {
		double lo = hMin(leg), hi = reachMax(leg), h = leg.standHeight(), r = hi - lo - room;
		return h - lo < hi - h ? Math.min(r, 2.0 * (h - lo - room)) : r;
	}

	/** R3e: the deepest a leg reaches before the body crouches: {@link #REACH} of its length, an arched leg's band at most. */
	public static double reachMax(LimbLeg leg) {
		return Math.min(REACH * leg.length(), leg.reachLimit());
	}

	/**
	 * A standing leg's height changes at most this fast (blocks/s): the body's height and attitude follow the legs' ground
	 * smoothly (offline: the ground plane of four feet on block steps jumps by half a block as one foot lands; the body
	 * heaved at 1 m/s). Above a 1:3 slope's climb at 5 m/s.
	 */
	public static final double STANCE_RATE = 2.5;
	/** A standing foot stays within this much (blocks) above the ground it stands on ({@link #stand}). */
	public static final double SLACK = 0.1;

	/**
	 * A standing leg's height: {@code h} kept within [{@code reach} − {@link #SLACK}, {@code reach} + {@link #PRESS}] -
	 * the foot never more than a little above its ground nor more than a little into it; the body's height and attitude
	 * get there through the contact, a little each tick. The legs hold positions and the ground is stiff (a twentieth of a
	 * block per share of the weight): offline, heights worked out from the blocks' tops a few tenths off left a foot of
	 * four in the air and the body rocking onto it (hill, logs). NaN reach = {@link #press} only.
	 */
	public static double stand(double h, double reach, LimbLeg leg) {
		if (Double.isFinite(reach)) {
			h = Math.max(h, reach - SLACK);
		}
		return press(h, reach, leg);
	}

	/** R3c: as above with the band {@code band} (blocks, ≥ 0) wider each way: [reach − SLACK − band, reach + PRESS + band]. */
	public static double stand(double h, double reach, double band, LimbLeg leg) {
		double b = Double.isFinite(band) && band > 0.0 ? band : 0.0;
		if (b == 0.0) {
			return stand(h, reach, leg);
		}
		if (Double.isFinite(reach)) {
			h = Math.max(h, reach - SLACK - b);
			h = Math.min(h, reach + PRESS + b);
		}
		return Math.max(hMin(leg), Math.min(hMax(leg), h));
	}

	/** How much (blocks) the body rides below its nominal height so the deepest leg ({@code deep} past it) still reaches. */
	public static double crouch(double hNom, double deep, LimbLeg leg) {
		if (!Double.isFinite(deep)) {
			return 0.0;
		}
		return Math.max(0.0, Math.min(hMax(leg) - hMin(leg), hNom + deep - reachMax(leg)));
	}

	/** Ground samples along a swing's path, between its lift-off and its landing (fractions k / (n + 1), k = 1..n). */
	public static final int PATH_SAMPLES = 7;

	/** Fraction of the way from lift-off to landing of path sample k (0-based) of {@link #PATH_SAMPLES}. */
	public static double pathAt(int k) {
		return (k + 1.0) / (PATH_SAMPLES + 1.0);
	}

	/**
	 * Swing phase (0..1) at which the foot is a {@code fraction} of the way across: it rises in place for
	 * {@link LimbGait#HOLD}, crosses, comes down in place for {@link LimbGait#HOLD_LAND} (in the ground's frame).
	 */
	public static double swingAt(double fraction) {
		return LimbGait.HOLD + (1.0 - LimbGait.HOLD - LimbGait.HOLD_LAND) * Math.max(0.0, Math.min(1.0, fraction));
	}

	/**
	 * Lift a swing with profile sin<sup>{@code power}</sup> needs so that over every path sample ({@code path}: reaches
	 * from the hip along the leg to where the foot would touch the ground there, NaN = skipped) the foot is at least
	 * {@link #CLEAR}·profile above it: the clearance grows to CLEAR mid-swing, a plain swing over flat ground needs CLEAR.
	 * The foot's way down is measured on the ground's line from where it lifted off ({@code rFrom}) to where it lands
	 * ({@code rLand}, reaches as the path's): a body hanging a little low (it presses on its feet, it sags as it sets off)
	 * makes every reach a little shorter than the legs' heights, and that, over the start of a swing where the profile is
	 * near 0, read as a block-high obstacle (offline at 5 m/s: every start swung the feet high and late, one came down
	 * at 5 m/s of slip). {@code hFrom} / {@code h}: the leg's heights, only where the line is unknown.
	 */
	public static double liftNeed(double hFrom, double h, double rFrom, double rLand, double[] path, double power) {
		boolean line = Double.isFinite(rFrom) && Double.isFinite(rLand);
		double need = 0.0;
		for (int k = 0; path != null && k < path.length; k++) {
			if (!Double.isFinite(path[k])) {
				continue;
			}
			double s = swingAt(pathAt(k)), ease = s * s * (3.0 - 2.0 * s);
			double up = Math.pow(Math.sin(Math.PI * s), power);
			double base = line ? rFrom + (rLand - rFrom) * ease : hFrom + (h - hFrom) * ease;
			need = Math.max(need, (base - path[k]) / Math.max(1.0e-3, up) + CLEAR);
		}
		return need;
	}

	/**
	 * A swing's {lift, profile power}: the plain profile ({@link LimbGait#LIFT_POWER}) and at least {@code baseLift} where
	 * that clears the path ({@link #liftNeed}); else the obstacle profile ({@link LimbGait#LIFT_POWER_OBSTACLE}: up
	 * sooner, down later) with what it needs (offline: a foot swinging over a log scuffed its top - a sin² swing is at
	 * half its lift a quarter of the way across - and shoved the body up). Never folding the leg past {@link #hMin}.
	 * {@code hFrom} / {@code h}: the leg's height at lift-off / landing; {@code rFrom} / {@code rLand}: the reaches there.
	 */
	public static double[] lift(double baseLift, double hFrom, double h, double rFrom, double rLand, double[] path, LimbLeg leg) {
		double most = Math.max(0.0, 0.5 * (hFrom + h) - hMin(leg));
		double plain = liftNeed(hFrom, h, rFrom, rLand, path, LimbGait.LIFT_POWER);
		if (plain <= baseLift) {
			// the plan's own swing, as R1 walks it (a two-link leg's fast lift is more than its knee folds: the knee stops and
			// the foot swings a little further forward; capping it here scuffed a foot at 5 m/s, offline)
			return new double[] {baseLift, LimbGait.LIFT_POWER};
		}
		double over = liftNeed(hFrom, h, rFrom, rLand, path, LimbGait.LIFT_POWER_OBSTACLE);
		return new double[] {Math.min(most, Math.max(baseLift, over)), LimbGait.LIFT_POWER_OBSTACLE};
	}

	/** Foothold: ground samples along the foot's path around where it lands, {@link #HOLD_STEP} apart, the landing in the middle. */
	public static final int HOLD_SAMPLES = 13;
	public static final double HOLD_STEP = 0.25;
	/** R3f: a turning-on-the-spot foot's foothold - flat this many samples either side (its radius). */
	public static final int SPIN_HOLD_STEPS = 2;
	/** Footholds tried (blocks along the path from the plain landing), nearest first. */
	private static final double[] HOLD_SHIFTS = {0.0, 0.25, -0.25, 0.5, -0.5, 0.75, -0.75};
	/** The highest step a foothold may be above the ground the foot leaves (higher: a trunk, a wall - not a step). */
	public static final double STEP_MAX = 2.0;

	/** Along-path distance of foothold sample k from the plain landing. */
	public static double holdAt(int k) {
		return (k - (HOLD_SAMPLES - 1) / 2) * HOLD_STEP;
	}

	/**
	 * Where along its path (blocks from the plain landing, + forward) a foot should come down: the nearest foothold whose
	 * foot ({@link LimbLeg#RADIUS}, the samples a step either side) stands on one height - not across a step's edge
	 * (offline: a foot landed a tenth of a block past a step's riser, slid back off it in its stance and the walker rolled
	 * over) - and not more than {@link #STEP_MAX} above {@code from} (the ground the foot leaves). {@code ground}: the
	 * column tops at {@link #holdAt}(k) (NaN = unknown). None fits: the flattest of them; nothing known: 0.
	 */
	public static double foothold(double[] ground, double from) {
		return foothold(ground, from, 1);
	}

	/**
	 * R3f: as {@link #foothold(double[], double)}, the foot standing on one height {@code steps} samples either side
	 * ({@link #HOLD_STEP} apart; the walk's 1). A turn on the spot takes 2 - the foot's radius: its feet come down beside
	 * edges that run along their arcs, and a foot whose centre stood a quarter of a block in from a terrace's edge slid off it
	 * (offline, the body rolled 36°).
	 */
	public static double foothold(double[] ground, double from, int steps) {
		if (ground == null || ground.length < HOLD_SAMPLES) {
			return 0.0;
		}
		int mid = (HOLD_SAMPLES - 1) / 2, w = Math.max(1, steps);
		double best = 0.0, bestSpread = Double.POSITIVE_INFINITY;
		for (double s : HOLD_SHIFTS) {
			int k = mid + (int) Math.round(s / HOLD_STEP);
			if (k - w < 0 || k + w >= HOLD_SAMPLES || !Double.isFinite(ground[k])) {
				continue;
			}
			double lo = ground[k], hi = ground[k];
			for (int d = -w; d <= w; d++) {
				double gk = ground[k + d];
				lo = Math.min(lo, Double.isFinite(gk) ? gk : Double.NEGATIVE_INFINITY);
				hi = Math.max(hi, Double.isFinite(gk) ? gk : Double.POSITIVE_INFINITY);
			}
			double spread = hi - lo;
			if (Double.isFinite(from) && ground[k] - from > STEP_MAX) {
				spread = Math.max(spread, 1.0e3 + ground[k] - from);
			}
			if (spread < 0.05) {
				return s;
			}
			if (spread < bestSpread) {
				bestSpread = spread;
				best = s;
			}
		}
		return best;
	}

	/** The lean changes at most this fast (blocks/s). */
	public static final double LEAN_RATE = 1.0, LEAN_GAIN = 0.5, LEAN_MAX = 1.5;

	/**
	 * How far every foot moves along the walk (blocks, + forward) so the centre of mass stays over the feet: a body
	 * following a slope ({@code slope} per block, + up ahead) {@code hNom} over its feet has them h·tan ahead of it
	 * (uphill) - they move back by that.
	 */
	public static double lean(double hNom, double slope) {
		double l = -LEAN_GAIN * hNom * (Double.isFinite(slope) ? slope : 0.0);
		return Math.max(-LEAN_MAX, Math.min(LEAN_MAX, l));
	}

	/** The followed slope of a plane (per block forward; null: 0) - R3c: without the body's pitch. */
	public static double planeSlope(double[] pl) {
		return pl == null ? 0.0 : pl[2] - planePitch(pl);
	}

	/** R3c: the body's pitch in a plane (slope per block forward; null / none: 0). */
	public static double planePitch(double[] pl) {
		return pl == null || pl.length < 5 ? 0.0 : pl[4];
	}
}
