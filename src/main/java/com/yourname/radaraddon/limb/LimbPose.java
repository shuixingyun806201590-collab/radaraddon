package com.yourname.radaraddon.limb;

/**
 * LIMB-3 R3c (user 11-17 「做跳跃和车身前俯后仰和前仰后俯」): the walker's body moves, as pure functions of the ticks since
 * the move was asked, so every leg of a ship works out the same move from the same game time.
 * <ul>
 *   <li><b>Pitch</b> (degrees, + nose up; the nose is the gait's forward - the walking direction, standing: the facing of
 *       the base the command came from): the legs' ground plane gets that slope on top of the slope it follows
 *       ({@link LimbAdapt#plane(double[], double[], int, LimbLeg, double)}): every leg's height takes up its share, the
 *       body crouches if the deepest leg needs it (LimbAdapt#crouch), and the feet move against the body's turn so they stay
 *       where they stand ({@link #lean}). At most {@link #pitchMax} - what the legs' range allows across the feet.</li>
 *   <li><b>Moves</b>: {@link #HOLD} goes to a pitch and stays there; {@link #ROCK_DOWN} (前俯后仰) nose down, a pause, nose up, a
 *       pause, back to where it was; {@link #ROCK_UP} (前仰后俯) nose up first. Every leg of the move is cosine-eased, at
 *       most {@link #PITCH_RATE} deg/s.</li>
 *   <li><b>Jump</b> ({@link #jumpPlan}): crouch (cosine, at most {@link #CROUCH_ACCEL} down), push (every leg extends at one
 *       constant acceleration to the take-off speed), air (the legs held stretched), landing (each leg gives way as its foot
 *       touches, LimbLegControl#jump) - the heights as an offset from each leg's own height when the jump was asked, so a
 *       pitched or uneven stand jumps as it stood.</li>
 * </ul>
 * Pure (no game classes). Top-level class.
 */
public final class LimbPose {
	public static final int NONE = 0, HOLD = 1, ROCK_DOWN = 2, ROCK_UP = 3;
	/** Peak pitch rate (deg/s) of a move; the pauses (s) at a rock's ends; a rock's default amplitude (deg). */
	public static final double PITCH_RATE = 30.0, ROCK_HOLD = 0.4, ROCK_DEFAULT = 12.0;
	/** The steepest pitch asked at all (deg); the room (blocks) a standing body's legs keep from their reach / fold. */
	public static final double PITCH_CAP = 20.0, PITCH_ROOM = 0.3;
	/**
	 * The steepest pitch while walking (deg): offline (three-link legs, 40 t) nose down 15° at 2 m/s rolled 12° (the
	 * hind legs at full reach, the front folded); ±8-10° walks 0.1-10 m/s within 1-3° of roll.
	 */
	public static final double PITCH_WALK_CAP = 10.0;
	/**
	 * During a pitch move a standing leg's band around its reach (LimbAdapt#stand: SLACK above / PRESS into its ground) is
	 * this much wider (blocks; LimbGround#reachBand): the legs move the body on purpose, by position, at most
	 * LimbAdapt#STANCE_RATE. The control reads the body a tick or two behind the physics and the hips of a pitching body rise
	 * and sink up to 1.8 blocks/s: by a stale reach the hind legs (rising) were pulled off the ground and the front ones
	 * (sinking) driven 4 times their load into it, by turns (real client: the body rocked fore and aft and slid 0.45-0.65 over
	 * a 24° move; offline with the control 6-9 physics steps behind a rock reached 5-8° of 12). Looking the reach ahead along
	 * the hip's speed instead ran away (0.1 s ahead with no lag: 31°) or did not help (0.05 s). Into the ground at most
	 * PRESS + this, under LimbFootContact#MAX_DEPTH; the load is capped at LimbFootContact#PEAK all the same.
	 */
	public static final double REACH_BAND = 0.35;
	/** Standing servos during a pitch move (deg/s; the stand's own 20 would lag the legs' heights). */
	public static final double PITCH_SERVO = 150.0;
	/**
	 * LIMB-5 R1: a driver's walk just ended, its joints back to the stand this fast (deg/s) for RETURN_TICKS: the 5 m/s
	 * trot's stance holds the ankle 31 deg off the stand's, at the stand's own 20 deg/s 1.6 s - a turn on the spot asked
	 * then waited for it (real game 1.85 s). A walk asked by command keeps the stand's speed.
	 */
	public static final double RETURN_SERVO = 60.0;
	public static final int RETURN_TICKS = 40;

	private LimbPose() {}

	/**
	 * A standing leg's joints follow small target steps faster than this (deg) only: a pitch move's targets change a few degrees
	 * a tick; a leg still standing up (from lying, from a walk's last stride) is far off its stand and keeps the stand's
	 * speed (LIMB-3: rising at 45 deg/s flung the body up). A jump starts only from a leg this close to its stand.
	 */
	public static final double SETTLED_GAP = 15.0;

	/**
	 * A standing leg's servo speed (deg/s): a jump's legs as fast as a sprint's, a pitch move's {@link #PITCH_SERVO} while its
	 * joints are within {@link #SETTLED_GAP} of their targets ({@code gap}, the largest), else the stand's.
	 */
	/**
	 * R3g: legs left too few to stand lie the body down by their heights (LimbWalk#legLost): every leg from where it stands
	 * down to its fold (LimbAdapt#hMin) at this rate (blocks/s), all over the same time ({@link #lieTicks}), feet under the
	 * hips; then the feet come off together and the joints go back to 0. Offline: left standing, a quadruped on three legs
	 * tipped toward the lost corner and rolled onto its back (the legs kept their height and pushed it over); every joint
	 * straight back to 0 instead, an arched leg first lifted the body, then left its feet in the air - it fell 50° onto the
	 * lost corner (rolled over, trotting). Lying down by height at this average rate, easing out ({@link #lieHeight}): it
	 * leant 6° standing, 9-11° trotting, 19° crawling (a leg up when the other went) and came down softly; at 2 15-19°;
	 * at 4 the servos cannot follow and the belly lands harder.
	 */
	public static final double LIE_RATE = 3.0;

	/** R3g: ticks a leg takes from height {@code from} down to {@code to} at {@link #LIE_RATE} (at least 1). */
	public static double lieTicks(double from, double to) {
		double t = (from - to) / LIE_RATE * 20.0;
		return Double.isFinite(t) ? Math.max(1.0, t) : 1.0;
	}

	/**
	 * R3g: the height {@code t} ticks into lying down from {@code from} to {@code to} over {@code ticks} (then {@code to}):
	 * fast at first (the body tips toward a lost corner while it is high), at rest when it gets there (the feet then come off).
	 */
	public static double lieHeight(double from, double to, double ticks, double t) {
		double s = ticks > 0.0 ? Math.max(0.0, Math.min(1.0, t / ticks)) : 1.0;
		return from + (to - from) * (1.0 - (1.0 - s) * (1.0 - s));
	}

	/**
	 * R3i (user 11-18 「尽量站着 如果不能保持平衡就趴下」): ticks the body takes to move over the feet a lost leg left
	 * (LimbWalkPlan#standShift), fast at first and at rest at the end (1 − (1 − s)², the servos as a jump's meanwhile). Offline
	 * (a quadruped down to three, its mass 5 up): the far leg's spring, no longer matched by the lost one, lifts its foot off in
	 * 0.2 s and the body tips toward the lost corner from then - eased in (cosine, 0.6-2 s) the move came too late and it
	 * rolled over every time; at once and slowing, 0.6 s: 5° at most, standing on three.
	 */
	public static final double HOLD_TICKS = 12.0;

	/** R3i: how far (0..1) into its move over the feet left the body is, {@code t} ticks after it began (negative: 1). */
	public static double holdShare(double t) {
		double s = t < 0.0 ? 1.0 : Math.min(1.0, t / HOLD_TICKS);
		return 1.0 - (1.0 - s) * (1.0 - s);
	}

	public static double standServo(boolean jumping, boolean moving, double gap) {
		return jumping ? LimbJoints.SERVO_SPRINT : moving && gap < SETTLED_GAP ? PITCH_SERVO : LimbGait.STAND_SPEED;
	}

	/**
	 * R3e: standing up, an arched leg folds its ankle first: while the ankle is more than this (deg) from its target, hip
	 * and knee hold where they are ({@link #foldFirst}).
	 */
	public static final double ARCH_FOLD_FIRST = 40.0;

	/**
	 * R3e: an arched leg standing ({@code values} / {@code targets}: {pitch, yaw, ...} per joint) folds its ankle before its
	 * hip and knee move: every joint at the stand's speed, the hip and knee were there long before the ankle (132° of it
	 * from straight), the leg half folded reached past the stand and threw the body up (offline from lying 6.12 for a 5.13
	 * stand, real client 6.03; joints arriving together 5.97 - straight in joint space the foot still passes 6.0 under the
	 * hip; hip and knee from the ankle within 40°: 5.25, standing in 5 s; within 20°: 5.18 but the body sank back to 3.6
	 * while the ankle folded on, 9 s; within 60°: 5.81). Other legs (and a jump) as ever.
	 */
	public static void foldFirst(LimbLeg leg, double[] values, double[] targets) {
		if (leg == null || !leg.arch() || values == null || targets == null || values.length < 5 || targets.length < 5) {
			return;
		}
		if (Math.abs(targets[4] - values[4]) > ARCH_FOLD_FIRST) {
			targets[0] = values[0];
			targets[2] = values[2];
		}
	}

	/** The largest gap (deg) between {@code values} and {@code targets} (as many as both have). */
	public static double gap(double[] values, double[] targets) {
		double g = 0.0;
		for (int i = 0; i < values.length && i < targets.length; i++) {
			g = Math.max(g, Math.abs(targets[i] - values[i]));
		}
		return g;
	}

	/** Ticks a pitch move from {@code a} to {@code b} (deg) takes: cosine-eased, peak rate {@link #PITCH_RATE}. */
	public static double moveTicks(double a, double b) {
		return 20.0 * 0.5 * Math.PI * Math.abs(b - a) / PITCH_RATE;
	}

	/** {@code a} to {@code b} over {@code span} ticks, {@code t} ticks in (cosine ease; past the end: b). */
	public static double ease(double a, double b, double t, double span) {
		if (!(span > 0.0) || t >= span) {
			return b;
		}
		if (t <= 0.0) {
			return a;
		}
		return a + (b - a) * 0.5 * (1.0 - Math.cos(Math.PI * t / span));
	}

	/** The points and spans of a move: {points (n + 1), spans (n)}. */
	private static double[][] legs(int kind, double from, double amp) {
		double a = Math.abs(amp), s = kind == ROCK_UP ? 1.0 : -1.0, hold = 20.0 * ROCK_HOLD;
		if (kind == HOLD) {
			return new double[][] {{from, amp}, {moveTicks(from, amp)}};
		}
		if (kind == ROCK_DOWN || kind == ROCK_UP) {
			double p = s * a, q = -s * a;
			return new double[][] {{from, p, p, q, q, from}, {moveTicks(from, p), hold, moveTicks(p, q), hold, moveTicks(q, from)}};
		}
		return new double[][] {{from}, {}};
	}

	/**
	 * The body's pitch (deg, + nose up) {@code ticks} after a move of {@code kind} started from pitch {@code from}:
	 * HOLD to {@code amp}; a rock {@code amp} each way (ROCK_DOWN nose down first) and back to {@code from}.
	 */
	public static double pitch(int kind, double ticks, double from, double amp) {
		double[][] m = legs(kind, from, amp);
		double t = ticks;
		for (int k = 0; k < m[1].length; k++) {
			if (t < m[1][k]) {
				return ease(m[0][k], m[0][k + 1], t, m[1][k]);
			}
			t -= m[1][k];
		}
		return m[0][m[0].length - 1];
	}

	/** Ticks the move lasts (0: none). */
	public static double moveLength(int kind, double from, double amp) {
		double sum = 0.0;
		for (double d : legs(kind, from, amp)[1]) {
			sum += d;
		}
		return sum;
	}

	/** The pitch the body holds after the move: HOLD's target, a rock's start. */
	public static double held(int kind, double from, double amp) {
		return kind == HOLD ? amp : from;
	}

	/** Pitch (deg) as a slope (tan, per block forward): the feet's lean ({@link #lean}) and a walking foot's path. */
	public static double slope(double pitchDeg) {
		return Double.isFinite(pitchDeg) ? Math.tan(Math.toRadians(Math.max(-PITCH_CAP, Math.min(PITCH_CAP, pitchDeg)))) : 0.0;
	}

	/**
	 * The legs' plane's slope for a pitch given as {@link #slope} (sin of the angle): a pitched body with its feet where they
	 * stood has its legs' heights apart by sin per block along the feet, and its hips by sin per block along the hips (the
	 * legs measured along the body's down, their feet moved against the pitch, {@link #lean}). Offline with tan: 12° made
	 * 12.5°, 20° 22.3°.
	 */
	public static double planeSlope(double slope) {
		return Double.isFinite(slope) ? slope / Math.sqrt(1.0 + slope * slope) : 0.0;
	}

	/**
	 * How far every foot moves along the walk (blocks, + forward) so it stays where it stands as the body pitches by
	 * {@code slope}: a leg {@code h} long hanging from a body pitched nose up puts its foot h·tan ahead - it moves back by
	 * that (the whole of it: LimbAdapt#lean takes half for a slope the body follows, where the ground turns with it).
	 */
	public static double lean(double h, double slope) {
		return Double.isFinite(h) && Double.isFinite(slope) ? -h * slope : 0.0;
	}

	/**
	 * The steepest pitch (deg) the legs allow: the farthest feet apart along the walk ({@code footAlong}, LimbLegControl#footAlong)
	 * take up the slope between the deepest leg's reach ({@link LimbAdapt#REACH}) and the shortest's fold
	 * ({@link LimbAdapt#hMin}), less room ({@link #PITCH_ROOM} standing, {@link LimbAdapt#LIFT_ROOM} walking: a swing
	 * lifts); at most {@link #PITCH_CAP} ({@link #PITCH_WALK_CAP} walking). 0 when the feet are not apart along the walk.
	 */
	public static double pitchMax(double[] footAlong, LimbLeg[] legs, boolean walking) {
		double lo = Double.POSITIVE_INFINITY, hi = Double.NEGATIVE_INFINITY, range = Double.POSITIVE_INFINITY;
		double room = walking ? LimbAdapt.LIFT_ROOM : PITCH_ROOM;
		for (int i = 0; i < footAlong.length && i < legs.length; i++) {
			if (!Double.isFinite(footAlong[i]) || legs[i] == null) {
				continue;
			}
			lo = Math.min(lo, footAlong[i]);
			hi = Math.max(hi, footAlong[i]);
			range = Math.min(range, LimbAdapt.slopeRoom(legs[i], room));   // R3e: about where it stands
		}
		double span = hi - lo;
		if (!(span > 2.0 * LimbWalkPlan.MIDDLE) || !Double.isFinite(range)) {
			return 0.0;
		}
		return Math.min(walking ? PITCH_WALK_CAP : PITCH_CAP, Math.toDegrees(Math.atan(Math.max(0.0, range) / span)));
	}

	// ---- jump ------------------------------------------------------------------------------------------------------------

	/** Phases of a jump. */
	public static final int CROUCH = 1, PUSH = 2, AIR = 3;
	/** The rise (blocks: the body above its stand at the top) asked by default, at least, at most. */
	public static final double JUMP_DEFAULT = 1.5, JUMP_MIN = 0.3, JUMP_MAX = 2.0;
	/**
	 * R3e: the push stretches the legs at most this share of the rise asked, the rest is flight: a leg with room to spare
	 * stretched all of it and hardly left the ground (offline an arched 2/3/5 leg, 4.1 from its stand to its reach: asked
	 * 1.5, it rose 4.1, 0.15 s in the air, and stood on at the top). A plain leg's reach is under it (a 6-block leg: 0.52
	 * of 1.0 - 2.0 asked).
	 */
	public static final double JUMP_UP_SHARE = 0.55;
	/**
	 * The push's acceleration (m/s²): planned, at most (a short stroke pushes harder, up to this - every foot's share then
	 * stays under LimbFootContact#PEAK); the crouch's at most (down, cosine: the feet stay loaded); how far above its fold a
	 * leg crouches at most (blocks); the slowest take-off (m/s).
	 */
	public static final double JUMP_ACCEL = 6.0, JUMP_ACCEL_MAX = 9.81, CROUCH_ACCEL = 5.0, CROUCH_MARGIN = 0.4, V_MIN = 1.0;
	/**
	 * Landing: a leg presses at most this far (blocks) past where its foot touches while the body comes down (its share of
	 * the body's weight times LimbFootContact#PEAK at the most, as LimbAdapt#PRESS); the landing is over once the body comes
	 * down no faster than SETTLE_VY (m/s) after it fell at FALL_SHARE of the take-off speed; a jump ends at the latest
	 * LAND_TIMEOUT (s) after its predicted touch-down.
	 */
	public static final double PRESS_LAND = 0.15, SETTLE_VY = 0.3, FALL_SHARE = 0.5, LAND_TIMEOUT = 3.0;
	/**
	 * Landing: the reach is looked ahead this far (s) along the body's fall - the foot the leg sets this tick is where the
	 * body will be over the tick (the physics moves the foot from last tick's to this tick's over the next 0.05 s).
	 */
	public static final double LAND_LEAD = 0.05;
	static final double G = 9.81;
	/** Indices into a {@link #jumpPlan}. */
	public static final int J_CROUCH = 0, J_UP = 1, J_V = 2, J_A = 3, J_CROUCH_T = 4, J_PUSH_T = 5, J_AIR_T = 6, J_RISE = 7;

	/**
	 * A jump rising {@code rise} blocks above the stand (at its top): {crouch (offset from every leg's own height, ≤ 0), push end
	 * (offset, ≥ 0), take-off speed (m/s), push acceleration (m/s²), crouch ticks, push ticks, predicted air ticks, the rise
	 * it makes}. {@code lo} / {@code hi}: how far every leg may go below / above its own height now (the tightest leg's).
	 * The push ends with every leg stretched as far as {@code hi} allows - R3e: at most {@link #JUMP_UP_SHARE} of the rise;
	 * the take-off speed makes up the rest of the rise (at least {@link #V_MIN}); the crouch is as deep as the push needs at {@link #JUMP_ACCEL} (no deeper than {@code lo};
	 * a shorter stroke pushes harder, up to {@link #JUMP_ACCEL_MAX}, then the jump is lower).
	 */
	public static double[] jumpPlan(double rise, double lo, double hi) {
		double r = Math.max(JUMP_MIN, Math.min(JUMP_MAX, Double.isFinite(rise) ? rise : JUMP_DEFAULT));
		double up = Math.max(0.0, Math.min(JUMP_UP_SHARE * r, Double.isFinite(hi) ? hi : 0.0)), down = Math.min(0.0, Double.isFinite(lo) ? lo : 0.0);
		double v = Math.max(V_MIN, Math.sqrt(2.0 * G * Math.max(0.0, r - up))), stroke = up - down;
		double a = JUMP_ACCEL, s = v * v / (2.0 * a);
		if (s > stroke) {
			s = stroke;
			a = v * v / (2.0 * Math.max(1.0e-6, s));
			if (a > JUMP_ACCEL_MAX) {
				a = JUMP_ACCEL_MAX;
				v = Math.sqrt(2.0 * a * s);
			}
		} else if (s < up) {
			// the push runs from the stand itself: no crouch, gentler
			s = up;
			a = v * v / (2.0 * Math.max(1.0e-6, s));
		}
		double crouch = Math.min(0.0, up - s);
		double crouchT = Math.max(4.0, 20.0 * Math.PI * Math.sqrt(Math.abs(crouch) / (2.0 * CROUCH_ACCEL)));
		return new double[] {crouch, up, v, a, crouchT, 20.0 * v / a, 20.0 * 2.0 * v / G, up + v * v / (2.0 * G)};
	}

	/** A jump's phase {@code ticks} after it started ({@link #CROUCH}, {@link #PUSH}, then {@link #AIR}). */
	public static int jumpPhase(double[] p, double ticks) {
		return ticks < p[J_CROUCH_T] ? CROUCH : ticks < p[J_CROUCH_T] + p[J_PUSH_T] ? PUSH : AIR;
	}

	/** Every leg's height offset {@code ticks} after the jump started: crouching, pushing, then held at the push's end. */
	public static double jumpOffset(double[] p, double ticks) {
		double cT = p[J_CROUCH_T], pT = p[J_PUSH_T];
		if (ticks < cT) {
			return ease(0.0, p[J_CROUCH], ticks, cT);
		}
		if (ticks < cT + pT) {
			double tau = (ticks - cT) / 20.0;
			return Math.min(p[J_UP], p[J_CROUCH] + 0.5 * p[J_A] * tau * tau);
		}
		return p[J_UP];
	}

	/** Ticks after which a jump is over whatever happened: its predicted touch-down plus {@link #LAND_TIMEOUT}. */
	public static double jumpEnd(double[] p) {
		return p[J_CROUCH_T] + p[J_PUSH_T] + 2.0 * p[J_AIR_T] + 20.0 * LAND_TIMEOUT;
	}

	/** A plan read back (saved / sent): 8 finite numbers, positive times; else null. */
	public static double[] jumpPlanOf(double[] p) {
		if (p == null || p.length != 8) {
			return null;
		}
		for (double d : p) {
			if (!Double.isFinite(d)) {
				return null;
			}
		}
		return p[J_CROUCH_T] > 0.0 && p[J_PUSH_T] > 0.0 && p[J_A] > 0.0 ? p.clone() : null;
	}
}
