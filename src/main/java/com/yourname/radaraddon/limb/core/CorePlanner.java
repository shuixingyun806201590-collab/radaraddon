package com.yourname.radaraddon.limb.core;

import com.yourname.radaraddon.crane.rig.CraneRigMath;

/**
 * LIMB-7a (PL-026): where the feet go. Every server tick, from the body a tick old, the driver's command and the ground:
 * <ul>
 *   <li>A planted foot stays on its world point. A gait clock (MIT Cheetah's gait scheduler) runs the two groups by
 *       place - a quadruped's diagonals, a hexapod's tripods, an octopod's alternates; neighbours never together - half
 *       a cycle apart. A group lifts at its exact phase crossing, planned up to a tick ahead; the physics step keeps that
 *       time (CoreTargets#footAt), so a stance lasts what the stride allows and no foot runs past the end of its stroke
 *       into its neighbour's (Walknet's posterior extreme position). A group lifts only if two feet of the others hold;
 *       a leg about to lose its foot pulls its group's lift forward.</li>
 *   <li>Each leg's stroke runs between its anterior and posterior extreme positions (Walknet's AEP / PEP): how far its
 *       foot goes forward and back along the walk with the leg clear of the hull and in reach. A stance is centred
 *       between them ({@link #home}); the stride ({@link #strideMax}) is what the tightest leg allows. Timing from the
 *       speed: a stance as long as the stride allows, duty from {@link #DUTY_SLOW} to {@link #DUTY_FAST}.</li>
 *   <li>Where it lands (Raibert): the hip's neutral point at touchdown, plus half the stance's travel, plus a correction
 *       for the velocity error; pulled in until the leg reaches it with no segment in the hull, the ground or a
 *       neighbour; on a column's top, off its edges.</li>
 *   <li>The swing rises before it moves, high enough over what lies between, and comes down onto the landing. When its
 *       time is up the foot reaches for its ground and the physics plants it where it touches (no touch: it keeps
 *       reaching; its group's next lift takes it on from there).</li>
 *   <li>The hull's targets: height over the plane of the planted feet, the up tilted part way to that plane
 *       ({@link #TILT_FOLLOW}), velocity along the walk direction (the driver seat's, not the legs': PL-026), yaw rate.</li>
 *   <li>Jump (U3: a full jump each press): crouch, push to the take-off speed for {@link #JUMP_RISE}, legs reach down in
 *       the air, landing feet plant where they touch, the hull brakes within the legs' stroke.</li>
 *   <li>A lost leg: the rest stand if they hold the mass; otherwise the walker lies down.</li>
 * </ul>
 * One per walker (server thread). Pure. Top-level class.
 */
public final class CorePlanner {
	public static final double DT = 0.05;
	/** Stance / swing times (s): least, most. */
	public static final double TS_MIN = 0.12, TS_MAX = 0.5, TW_MIN = 0.1, TW_MAX = 0.3;
	/** Duty slow and at {@link #FAST} m/s and over. */
	public static final double DUTY_SLOW = 0.65, DUTY_FAST = 0.55, FAST = 3.0;
	/** Raibert velocity-error gain (s): a share of the capture point's sqrt(h / g) (MIT Cheetah's foothold rule). */
	public static final double K_RAIBERT = 0.6;
	/** Command ramps: speed up / down (m/s²; U9: braking ~4, 20 m/s stops in ~5 s); turn (rad/s²); most sideways acceleration of a walking turn (m/s²); spin (rad/s). */
	public static final double ACCEL = 8.0, BRAKE = 8.0, TURN_ACC = Math.toRadians(360.0), LAT_MAX = 6.0, SPIN_MAX = Math.toRadians(90.0);
	/** U10 (user 11-18, 「动物级」): the hull leans into its acceleration (share of a / g): forward speeding up, back braking, in on a turn. */
	public static final double LEAN = 0.25;
	/** A jump asked for on the move stops first (hard, BRAKE) and steps its feet home (m/s it counts as stopped): a crouch
	 *  at speed left the planted feet behind, out of the push's reach (tried: braking to 1.5 m/s and holding the feet - 0.5
	 *  to 4.7 blocks, landing flips). */
	public static final double JUMP_RUN = 0.1;
	/** Back up at most (m/s). */
	public static final double BACK_MAX = 5.0;
	/** The stroke limit: a planted foot may run this far past its PEP before the hull waits for it to lift (blocks). */
	public static final double STROKE_SLACK = 0.2;
	/** Foothold candidates: rings around the Raibert point (blocks), 8 ways each. */
	static final double[] RINGS = {0.5, 1.0, 1.5};
	/** A planted foot stays within this share of its leg's reach (the hull goes no higher). */
	public static final double REACH_KEEP = 0.97;
	/** The hull's up turns this share of the way to the plane of the terrain under the feet. */
	public static final double TILT_FOLLOW = 0.3;
	/** Swing: least lift and clearance over what lies under its path (blocks). */
	public static final double LIFT_MIN = 0.4, CLEAR = 0.35;
	/** Standing, a foot this far off its neutral point steps back to it (blocks). */
	public static final double SETTLE = 0.6;
	/** Support margin a step needs (blocks): a lost leg's stand; a group's step (a trot rides its diagonals). */
	public static final double SUPPORT_SLOW = 0.2, SUPPORT_TROT = -0.6;
	/** Clear space between two neighbours' legs at the closest (blocks). */
	public static final double NEIGHBOUR_GAP = 0.4;
	/** A stroke's ends (AEP / PEP) hold with the foot this far off the line up, down or across (blocks): the hull's height,
	 *  tilt and sway while walking. */
	public static final double WORK_TOL = 0.15;
	/** Clipping a landing pose may have (blocks deep). */
	public static final double CLIP_OK = 0.02;
	/** Jump: rise of the centre of mass above its stand (blocks, U3 ≥ 10), crouch (share of the stand height), crouch time (s). */
	public static final double JUMP_RISE = 10.5, CROUCH_SHARE = 0.3, CROUCH_SECS = 0.35;
	/** A crouch waits at most this long past {@link #CROUCH_SECS} for the hull to come down to it (s). */
	public static final double CROUCH_WAIT = 0.6;
	public static final int JUMP_NONE = 0, JUMP_CROUCH = 1, JUMP_PUSH = 2, JUMP_AIR = 3, JUMP_LAND = 4;

	public final CoreLeg[] legs;
	public final int n;
	/** Hull boxes (body frame) for the clipping checks: {minX, minY, minZ, maxX, maxY, maxZ}. */
	public final double[][] hullBoxes;
	public final int[] mode, group;
	public final double[][] anchor, from, to, readyB;
	/** A walking touchdown counts within this of the ground (blocks); a jump's landing must touch. */
	public static final double TOUCH_TOL = 0.6, LAND_TOL = 0.02;
	private final double[] readyTol;
	/** A swing's ends in the body frame: where it lifted off, where it lands relative to the hull at touchdown. */
	private final double[][] fromB, toB;
	public final double[] t0, t1, lift, ground;
	/** A planted foot whose lift is planned (at {@link #t0}); the stance each swing was planned for (s). */
	private final boolean[] pending;
	private final double[] tsOf;
	/** Gait clock: the time {@link #phase} (cycles) was read at, its period (s; +inf: stopped); each group's last lift-off. */
	private double phaseT = Double.NaN, period = Double.POSITIVE_INFINITY;
	private final double[] lastCross = {Double.NEGATIVE_INFINITY, Double.NEGATIVE_INFINITY};
	/** A group whose lift came while the others were not yet down: it goes the tick they are. */
	private final boolean[] owed = new boolean[2];
	/** A standing re-settle step's swing (s). */
	public static final double SETTLE_SWING = 0.3;
	/** Heading hold (1/s): a straight walk keeps the heading it was given. */
	public static final double K_HEAD = 1.0;
	private double headRef = Double.NaN;
	/** The centre of mass over the ground standing (blocks). */
	public final double h0;
	public double phase, vCmd, wCmd, strideMax, vMax, crouch, jumpT, vTakeoff;
	public int jump;
	public boolean lying;
	private double[] dirB = {0.0, 0.0, -1.0};
	private double headErr;
	/** U10: a jump asked for while walking - it starts once the feet in the air are down (no new step meanwhile). */
	private boolean jumpWanted;
	/** The command ramp's acceleration this tick (m/s², along the walk), for the lean. */
	private double aCmd;
	private double last = Double.NaN, rFar, crouchDepth, legRise;
	/** The height target handed to the hull last tick (world y). */
	private double lastYRef = Double.NaN;
	public CorePose[] poses;
	/** Each leg's stance centre along the walk from its neutral point (blocks): midway between its AEP and PEP. */
	private final double[] mid;
	/** Each leg's half stroke (blocks): from its stance centre to its AEP / PEP. */
	private final double[] halfRange;
	/** The tick's time (s), for the stroke limit in #targets. */
	private double tickNow;

	public CorePlanner(CoreLeg[] legs, double[] comB, double[][] hullBoxes) {
		this.legs = legs;
		this.n = legs.length;
		this.hullBoxes = hullBoxes;
		mode = new int[n];
		group = new int[n];
		anchor = new double[n][];
		from = new double[n][];
		to = new double[n][];
		readyB = new double[n][];
		fromB = new double[n][];
		readyTol = new double[n];
		toB = new double[n][];
		t0 = new double[n];
		t1 = new double[n];
		lift = new double[n];
		ground = new double[n];
		pending = new boolean[n];
		tsOf = new double[n];
		poses = new CorePose[n];
		mid = new double[n];
		halfRange = new double[n];
		double h = 0.0, stand = Double.POSITIVE_INFINITY, rise = Double.POSITIVE_INFINITY;
		for (CoreLeg l : legs) {
			double[] nb = l.neutral();
			h += comB[1] - (nb[1] - l.footR);
			stand = Math.min(stand, l.standH);
			rise = Math.min(rise, Math.sqrt(Math.max(0.0, 0.97 * l.reachMax * 0.97 * l.reachMax - l.standOut * l.standOut)) - l.standH);
			rFar = Math.max(rFar, Math.hypot(l.hip[0] - comB[0], l.hip[2] - comB[2]));
		}
		h0 = h / n;
		crouchDepth = CROUCH_SHARE * stand;
		legRise = Math.max(0.0, rise);
		setDirection(comB, dirB);
	}

	/** The walk direction (body frame, horizontal): groups, stride and the top speed follow it. */
	public void setDirection(double[] comB, double[] d) {
		double len = Math.hypot(d[0], d[2]);
		dirB = new double[] {d[0] / len, 0.0, d[2] / len};
		double[] rt = {-dirB[2], 0.0, dirB[0]};
		// groups: each side sorted front to back, alternating; the right side starts the other way
		Integer[] order = new Integer[n];
		double[] along = new double[n], side = new double[n];
		for (int i = 0; i < n; i++) {
			order[i] = i;
			double dx = legs[i].hip[0] - comB[0], dz = legs[i].hip[2] - comB[2];
			along[i] = dx * dirB[0] + dz * dirB[2];
			side[i] = dx * rt[0] + dz * rt[2];
		}
		java.util.Arrays.sort(order, (a, b) -> Double.compare(along[b], along[a]));
		int left = 0, right = 1, mid0 = 0, mid1 = 0;
		for (int k = 0; k < n; k++) {
			int i = order[k];
			if (side[i] < -0.25) {
				group[i] = left;
				left ^= 1;
			} else if (side[i] > 0.25) {
				group[i] = right;
				right ^= 1;
			} else {
				group[i] = mid0 <= mid1 ? 0 : 1;
				if (group[i] == 0) {
					mid0++;
				} else {
					mid1++;
				}
			}
		}
		// each leg: out along its facing where its stroke along the walk (AEP to PEP) is longest (ties: further out, a
		// wider stance); its stance centred between the two; the stride is what the tightest leg allows
		double least = Double.POSITIVE_INFINITY;
		double rise = Double.POSITIVE_INFINITY;
		for (int i = 0; i < n; i++) {
			CoreLeg l = legs[i];
			double flat = Math.sqrt(Math.max(0.0, l.reachMax * l.reachMax - l.standH * l.standH));
			double bestOut = l.standOut, best = Double.NEGATIVE_INFINITY;
			for (int k = 1; k <= 9; k++) {
				l.standOut = flat * k / 10.0;
				double score = Math.min(reachAlong(l, 1.0), reachAlong(l, -1.0)) + 0.02 * l.standOut;
				if (score > best) {
					best = score;
					bestOut = l.standOut;
				}
			}
			l.standOut = bestOut;
			double aep = reachAlong(l, 1.0), pep = reachAlong(l, -1.0);
			mid[i] = aep >= 0.0 && pep >= 0.0 ? 0.5 * (aep - pep) : 0.0;
			halfRange[i] = aep >= 0.0 && pep >= 0.0 ? 0.5 * (aep + pep) : 0.0;
			least = Math.min(least, aep >= 0.0 && pep >= 0.0 ? 0.5 * (aep + pep) : 0.0);
			rise = Math.min(rise, Math.sqrt(Math.max(0.0, 0.97 * l.reachMax * 0.97 * l.reachMax - l.standOut * l.standOut)) - l.standH);
		}
		legRise = Math.max(0.0, rise);
		// two legs on one side whose feet run in one line pass each other's feet no closer than their spacing less the stride
		for (int i = 0; i < n; i++) {
			for (int j = i + 1; j < n; j++) {
				double[] a = home(i), b = home(j);
				double dAl = Math.abs((a[0] - b[0]) * dirB[0] + (a[2] - b[2]) * dirB[2]);
				double dLat = Math.abs((a[0] - b[0]) * rt[0] + (a[2] - b[2]) * rt[2]);
				double gap = legs[i].radius + legs[j].radius + NEIGHBOUR_GAP;
				if (dLat < gap + 1.0) {
					least = Math.min(least, 0.5 * Math.max(0.0, dAl - gap) / 0.85);
				}
			}
		}
		strideMax = 2.0 * 0.85 * least;
		vMax = strideMax / TS_MIN;
	}

	/**
	 * How far leg {@code l}'s foot goes from its neutral point along the walk ({@code sign} +1: forward, to its AEP; -1:
	 * back, to its PEP) with the leg in reach and clear of the hull (blocks; -1: not even at the neutral point).
	 */
	private double reachAlong(CoreLeg l, double sign) {
		double[] nb = l.neutral();
		if (!reachClear(l, nb)) {
			return -1.0;
		}
		double lo = 0.0, hi = 4.0;
		for (int it = 0; it < 24; it++) {
			double t = 0.5 * (lo + hi);
			// every point on the way is clear (the stroke passes through them all)
			boolean ok = true;
			for (int k = 1; k <= 4 && ok; k++) {
				double u = sign * t * k / 4.0;
				ok = reachClear(l, new double[] {nb[0] + dirB[0] * u, nb[1], nb[2] + dirB[2] * u});
			}
			if (ok) {
				lo = t;
			} else {
				hi = t;
			}
		}
		return lo;
	}

	/** Leg {@code i}'s stance centre (body frame): its neutral point moved along the walk midway between AEP and PEP. */
	public double[] home(int i) {
		double[] nb = legs[i].neutral();
		return new double[] {nb[0] + dirB[0] * mid[i], nb[1], nb[2] + dirB[2] * mid[i]};
	}

	/** Leg {@code l} reaches body-frame point {@code tb} clear of the hull, and so it does with the foot {@link #WORK_TOL} off it up, down or across. */
	private boolean reachClear(CoreLeg l, double[] tb) {
		double ax = -dirB[2], az = dirB[0];
		double[][] at = {{0, 0, 0}, {0, WORK_TOL, 0}, {0, -WORK_TOL, 0}, {ax * WORK_TOL, 0, az * WORK_TOL}, {-ax * WORK_TOL, 0, -az * WORK_TOL}};
		for (double[] d : at) {
			CorePose p = l.solve(new double[] {tb[0] + d[0], tb[1] + d[1], tb[2] + d[2]});
			if (p.miss > 2.0 * CoreLeg.REACH_TOL || CoreClip.hull(p.points, l.radius, hullBoxes, l.hip, 0.9) > CLIP_OK) {
				return false;
			}
		}
		return true;
	}

	public double[] direction() {
		return dirB.clone();
	}

	/** Every foot planted at its neutral point on the ground under it (the walker standing as built). */
	public void plantAll(CoreState s, CoreGround g) {
		for (int i = 0; i < n; i++) {
			if (mode[i] == CoreTargets.FOOT_LOST) {
				continue;
			}
			double[] w = s.toWorld(home(i));
			anchor[i] = snap(w[0], w[2], g, legs[i].footR);
			mode[i] = CoreTargets.FOOT_PLANTED;
		}
	}

	/** Where the heading hold wants the walk direction (radians, as CoreState#yawOf). */
	public double headRef() {
		return headRef;
	}

	/** Leg {@code i} is lost: it holds nothing from now on; the walker lies down unless the rest hold the mass. */
	public void lose(int i, CoreState s) {
		mode[i] = CoreTargets.FOOT_LOST;
		pending[i] = false;
		if (supportMargin(s, -1, -1) < SUPPORT_SLOW) {
			lying = true;
		}
	}

	/** Where foot {@code i} is now (world). */
	public double[] footWorld(int i, double now, CoreState s) {
		return switch (mode[i]) {
			case CoreTargets.FOOT_PLANTED -> anchor[i].clone();
			case CoreTargets.FOOT_SWING -> swingAt(i, now, s);
			case CoreTargets.FOOT_READY -> s.toWorld(readyB[i]);
			default -> null;
		};
	}

	/** One server tick; {@code s} the body as the server sees it, {@code hull} for the feet that landed in the physics. */
	public CoreTargets tick(double now, CoreState s, CoreCommand c, CoreGround g, CoreHull hull) {
		tickNow = now;
		double dt = Double.isFinite(last) ? Math.max(0.0, Math.min(0.25, now - last)) : DT;
		last = now;
		if (c.dir != null && (Math.abs(c.dir[0] - dirB[0]) > 1.0e-6 || Math.abs(c.dir[2] - dirB[2]) > 1.0e-6)) {
			setDirection(s.comB, c.dir);
		}
		// feet the physics planted (READY ones, and swings whose time is up: the physics step is ahead of this tick)
		for (int i = 0; i < n; i++) {
			boolean due = mode[i] == CoreTargets.FOOT_READY || mode[i] == CoreTargets.FOOT_SWING && now >= t1[i] - 1.0e-9
					|| mode[i] == CoreTargets.FOOT_PLANTED && pending[i] && now >= t1[i] - 1.0e-9;
			if (due && hull != null) {
				double[] at = hull.landedAt(i);
				if (at != null) {
					anchor[i] = at;
					mode[i] = CoreTargets.FOOT_PLANTED;
					pending[i] = false;
				}
			}
		}
		// the gait clock runs on in real time; it stops in a jump or lying
		if (Double.isFinite(phaseT) && Double.isFinite(period)) {
			phase += (now - phaseT) / period;
			phase -= Math.floor(phase);
		}
		phaseT = now;
		if (jump != JUMP_NONE || lying) {
			period = Double.POSITIVE_INFINITY;
		}
		ramp(c, dt);
		double head = s.yawOf(dirB);
		headRef = Double.isFinite(headRef) ? headRef - wCmd * dt : head;
		headErr = wrap(headRef - head);
		if (Math.abs(headErr) > 0.5) {
			headRef = head;   // knocked far round: hold the new heading, do not swing back
			headErr = 0.0;
		}
		stepJump(now, s, c, g, hull);
		if (jump == JUMP_NONE && !lying) {
			stepGait(now, dt, s, g);
		}
		if (c.lie) {
			lying = true;
		}
		// poses for the bench / renderers
		for (int i = 0; i < n; i++) {
			double[] fw = footWorld(i, now, s);
			poses[i] = fw == null ? null : legs[i].solve(s.toBody(fw));
		}
		return targets(s, g);
	}

	// ---- command ramps ----------------------------------------------------------------------------------------------

	private void ramp(CoreCommand c, double dt) {
		double want = Math.max(-BACK_MAX, Math.min(vMax, c.speed));
		if (lying) {
			want = 0.0;
		} else if (jump != JUMP_NONE) {
			want = vCmd;   // a jump keeps the little speed it took off with
		} else if (jumpWanted) {
			want = 0.0;   // U10: a jump on the move stops hard first
		}
		double rate = Math.abs(want) > Math.abs(vCmd) && Math.signum(want) == Math.signum(vCmd) || vCmd == 0.0 ? ACCEL : BRAKE;
		double before = vCmd;
		vCmd = toward(vCmd, want, rate * dt);
		aCmd = dt > 0.0 ? (vCmd - before) / dt : 0.0;
		double wMax = Math.min(SPIN_MAX, Math.abs(vCmd) > 0.1 ? LAT_MAX / Math.abs(vCmd) : SPIN_MAX);
		double wWant = jump != JUMP_NONE || lying ? 0.0 : Math.max(-wMax, Math.min(wMax, Math.toRadians(c.turn)));
		wCmd = toward(wCmd, wWant, TURN_ACC * dt);
	}

	static double toward(double from, double to, double step) {
		return Math.abs(to - from) <= step ? to : from + Math.copySign(step, to - from);
	}

	// ---- gait -------------------------------------------------------------------------------------------------------

	private void stepGait(double now, double dt, CoreState s, CoreGround g) {
		double vEff = Math.abs(vCmd) + Math.abs(wCmd) * rFar;
		boolean moving = vEff > 0.05;
		double ts = Math.max(TS_MIN, Math.min(TS_MAX, 0.85 * strideMax / Math.max(vEff, 0.3)));
		double a = Math.max(0.0, Math.min(1.0, vEff / FAST));
		double duty = DUTY_SLOW + (DUTY_FAST - DUTY_SLOW) * a;
		double tw = Math.min(ts, Math.max(TW_MIN, Math.min(TW_MAX, ts * (1.0 - duty) / duty)));
		// planned lifts that are due; swings that are up reach for their ground (the physics plants them where they touch:
		// CoreHull, READY); the ones in their first half are steered
		boolean busy = false;
		for (int i = 0; i < n; i++) {
			if (mode[i] == CoreTargets.FOOT_PLANTED && pending[i] && now >= t0[i] - 1.0e-9) {
				mode[i] = CoreTargets.FOOT_SWING;
				pending[i] = false;
			}
			if (mode[i] == CoreTargets.FOOT_SWING) {
				if (now >= t1[i] - 1.0e-9) {
					mode[i] = CoreTargets.FOOT_READY;
				} else if ((now - t0[i]) / (t1[i] - t0[i]) < 0.5) {
					aim(i, s, t1[i] - now, tsOf[i], g);
				}
			}
			busy |= pending[i] || mode[i] == CoreTargets.FOOT_SWING;
		}
		// a leg about to lose its foot, or (standing) a foot far off its neutral point
		boolean settle = false;
		int urgent = -1;
		for (int i = 0; i < n; i++) {
			if (mode[i] != CoreTargets.FOOT_PLANTED || pending[i]) {
				continue;
			}
			if (legs[i].solve(s.toBody(anchor[i])).miss > 2.0 * CoreLeg.REACH_TOL) {
				urgent = group[i];
			}
			settle |= offNeutral(i, s) > SETTLE;
		}
		boolean ready = false;
		for (int i = 0; i < n; i++) {
			ready |= mode[i] == CoreTargets.FOOT_READY;
		}
		if (!moving && urgent < 0 && !settle && !busy && !ready) {
			period = Double.POSITIVE_INFINITY;   // standing: the clock stops
			return;
		}
		double sw = moving ? tw : SETTLE_SWING;
		double T = moving ? ts + tw : SETTLE_SWING / (1.0 - DUTY_SLOW);
		if (!Double.isFinite(period) && (moving || urgent >= 0 || settle)) {
			phase = 0.0;   // U10: from standing the first group steps now, not up to a cycle later
			lastCross[0] = Double.NEGATIVE_INFINITY;
		}
		period = T;
		// the leg about to lose its foot: its group lifts now if the others stand (Walknet: a leg at its posterior extreme
		// position lifts)
		if (urgent >= 0) {
			boolean othersDown = true;
			for (int j = 0; j < n; j++) {
				if (group[j] != urgent && mode[j] != CoreTargets.FOOT_LOST) {
					othersDown &= mode[j] == CoreTargets.FOOT_PLANTED && !pending[j];
				}
			}
			double off = 0.5 * urgent;
			double d = off - phase - Math.floor(off - phase);
			if (othersDown && d * T >= DT && now - lastCross[urgent] > sw) {
				phase = off;
			}
		}
		for (int gi = 0; gi < 2; gi++) {
			double off = 0.5 * gi;
			double d = off - phase - Math.floor(off - phase);
			if (d > 1.0 - 1.0e-9) {
				d = 0.0;
			}
			double tc = now + d * T;
			if (owed[gi]) {
				tc = now;   // its turn came while the others were not down
			} else if (tc >= now + DT - 1.0e-9 || tc - lastCross[gi] < 0.5 * T) {
				continue;   // after the next tick (planned then), or planned already
			}
			// the others hold at lift-off - all of a pair, all but one of three or more: planted and not lifting by then, or
			// landing by then on the clock (MIT: the schedule's touchdown); a foot still reaching for its ground a tick after
			// its swing ended is late, and the lift waits for it (Walknet's first rule: no lift until the neighbours stand)
			int hold = 0, others = 0;
			for (int j = 0; j < n; j++) {
				if (group[j] == gi || mode[j] == CoreTargets.FOOT_LOST) {
					continue;
				}
				others++;
				boolean down = mode[j] == CoreTargets.FOOT_PLANTED && !(pending[j] && t0[j] <= tc)
						|| (mode[j] == CoreTargets.FOOT_SWING || pending[j]) && t1[j] <= tc
						|| mode[j] == CoreTargets.FOOT_READY && now - t1[j] < DT;
				hold += down ? 1 : 0;
			}
			if (hold < Math.max(2, others - 1) || !moving && supportMargin(s, -1, gi) < SUPPORT_TROT) {
				owed[gi] = moving || urgent == gi;   // walking: it goes when they are down
				lastCross[gi] = tc;
				continue;
			}
			if (owed[gi]) {
				phase = off;   // the clock moves on from this late lift: the other group stays half a cycle off
				owed[gi] = false;
			}
			lastCross[gi] = tc;
			for (int i = 0; i < n; i++) {
				boolean free = mode[i] == CoreTargets.FOOT_PLANTED && !pending[i] || mode[i] == CoreTargets.FOOT_READY;
				if (group[i] == gi && free && (moving || urgent == gi || offNeutral(i, s) > 0.15)) {
					lift(i, now, tc, s, sw, moving ? ts : 0.0, g);
				}
			}
		}
	}

	static boolean crossed(double prev, double now, double at) {
		return prev <= now ? prev < at && at <= now || prev == 0.0 && at == 0.0 : at > prev || at <= now;
	}

	static boolean within(double ph, double start, double len) {
		double d = (ph - start + 1.0) % 1.0;
		return d < len;
	}

	/** Plans foot {@code i}'s step: it lifts at {@code tc} (now or before the next tick), swings {@code tw}, stands {@code ts}. */
	private void lift(int i, double now, double tc, CoreState s, double tw, double ts, CoreGround g) {
		CoreState at = s.copy();
		for (int c = 0; c < 3; c++) {
			at.p[c] += s.v[c] * (tc - now);
		}
		from[i] = mode[i] == CoreTargets.FOOT_READY ? s.toWorld(readyB[i]) : anchor[i].clone();
		fromB[i] = at.toBody(from[i]);
		t0[i] = tc;
		t1[i] = tc + tw;
		tsOf[i] = ts;
		aim(i, s, t1[i] - now, ts, g);
		if (mode[i] == CoreTargets.FOOT_READY) {
			mode[i] = CoreTargets.FOOT_SWING;
		} else {
			pending[i] = true;
		}
	}

	/** Foot {@code i}'s landing {@code tr} seconds from now, and what the physics reaches for when its swing is up. */
	private void aim(int i, CoreState s, double tr, double ts, CoreGround g) {
		to[i] = landing(i, s, tr, ts, g);
		lift[i] = liftFor(i, from[i], to[i], g);
		readyB[i] = toB[i].clone();
		ground[i] = to[i][1] - legs[i].footR;
		readyTol[i] = TOUCH_TOL;
	}

	/** How far foot {@code i} stands off its neutral point (horizontal, blocks). */
	private double offNeutral(int i, CoreState s) {
		double[] w = s.toWorld(home(i));
		return Math.hypot(anchor[i][0] - w[0], anchor[i][2] - w[2]);
	}

	/** Where foot {@code i} lands, {@code tr} seconds from now, for a stance {@code ts} long (world). */
	double[] landing(int i, CoreState s, double tr, double ts, CoreGround g) {
		CoreLeg l = legs[i];
		double[] dw = s.dirToWorld(dirB);
		double dl = Math.hypot(dw[0], dw[2]);
		double vtx = dl > 0 ? dw[0] / dl * vCmd : 0.0, vtz = dl > 0 ? dw[2] / dl * vCmd : 0.0;
		double wy = -wCmd;
		double px = s.p[0] + 0.5 * (s.v[0] + vtx) * tr, pz = s.p[2] + 0.5 * (s.v[2] + vtz) * tr;
		double[] nb = home(i);
		double[] r = s.dirToWorld(new double[] {nb[0] - s.comB[0], 0.0, nb[2] - s.comB[2]});
		double ang = s.w[1] * tr, ca = Math.cos(ang), sa = Math.sin(ang);
		double rx = r[0] * ca + r[2] * sa, rz = -r[0] * sa + r[2] * ca;
		double nx = px + rx, nz = pz + rz;
		double kr = K_RAIBERT * Math.sqrt(h0 / CoreHull.G);
		double tx = nx + vtx * ts * 0.5 + kr * (s.v[0] - vtx) + wy * rz * ts * 0.5;
		double tz = nz + vtz * ts * 0.5 + kr * (s.v[2] - vtz) - wy * rx * ts * 0.5;
		// pull in toward the neutral point until the leg reaches it clear of the hull and its neighbours
		CoreState at = s.copy();
		at.p[0] = px;
		at.p[2] = pz;
		// no further from the neutral point than half a stride along the walk (a neighbour's foot is a stride's gap away) and
		// a block across
		{
			double[] tb = at.toBody(new double[] {tx, 0.0, tz}), nbb = home(i);
			double dx = tb[0] - nbb[0], dz = tb[2] - nbb[2];
			double al = dx * dirB[0] + dz * dirB[2], lt = -dx * dirB[2] + dz * dirB[0];
			double half = 0.5 * 0.85 * strideMax;
			al = Math.max(-half, Math.min(half, al));
			lt = Math.max(-1.0, Math.min(1.0, lt));
			double[] cw = at.toWorld(new double[] {nbb[0] + dirB[0] * al - dirB[2] * lt, nbb[1], nbb[2] + dirB[2] * al + dirB[0] * lt});
			tx = cw[0];
			tz = cw[2];
		}
		// the foothold (ANYmal's online foothold choice, simplified): the Raibert point first, then candidates on rings around
		// it nearest first, each kept inside the leg's stroke; the first clear of the hull, the ground and the neighbours at
		// touchdown, mid-stance and the stance's end. None clear: the stance centre.
		double[] best = null;
		java.util.Set<Long> seen = new java.util.HashSet<>();
		for (int ring = -1; ring < RINGS.length && best == null; ring++) {
			for (int w = 0; w < (ring < 0 ? 1 : 8) && best == null; w++) {
				double cang = w * Math.PI / 4.0, rr = ring < 0 ? 0.0 : RINGS[ring];
				double[] cw = clampStroke(i, at, tx + rr * Math.cos(cang), tz + rr * Math.sin(cang));
				double[] c = snap(cw[0], cw[1], g, l.footR);
				if (!seen.add(Math.round(c[0] * 20.0) * 1_000_003L + Math.round(c[2] * 20.0)) || !clearLanding(i, at, c, g, Math.abs(vCmd) * ts)) {
					continue;
				}
				best = c;
			}
		}
		if (best == null) {
			best = snap(nx, nz, g, l.footR);
		}
		toB[i] = at.toBody(best);
		return best;
	}

	/** World (x, z) moved into leg {@code i}'s stroke: within half a stride of its stance centre along the walk, a block across. */
	private double[] clampStroke(int i, CoreState at, double x, double z) {
		double[] tb = at.toBody(new double[] {x, 0.0, z}), nbb = home(i);
		double dx = tb[0] - nbb[0], dz = tb[2] - nbb[2];
		double al = dx * dirB[0] + dz * dirB[2], lt = -dx * dirB[2] + dz * dirB[0];
		double half = 0.5 * 0.85 * strideMax;
		al = Math.max(-half, Math.min(half, al));
		lt = Math.max(-1.0, Math.min(1.0, lt));
		double[] cw = at.toWorld(new double[] {nbb[0] + dirB[0] * al - dirB[2] * lt, nbb[1], nbb[2] + dirB[2] * al + dirB[0] * lt});
		return new double[] {cw[0], cw[2]};
	}

	private boolean clearLanding(int i, CoreState at, double[] c, CoreGround g, double travel) {
		if (!clearPose(i, at, c, g)) {
			return false;
		}
		if (travel <= 0.0) {
			return true;
		}
		// mid-stance and where the stance ends: the hull moved on by half and all of the stance's travel
		double[] dw = at.dirToWorld(dirB);
		double dl = Math.hypot(dw[0], dw[2]);
		for (double share : new double[] {0.5, 1.0}) {
			CoreState end = at.copy();
			end.p[0] += dw[0] / dl * travel * share * Math.signum(vCmd);
			end.p[2] += dw[2] / dl * travel * share * Math.signum(vCmd);
			if (!clearPose(i, end, c, g)) {
				return false;
			}
		}
		return true;
	}

	private boolean clearPose(int i, CoreState at, double[] c, CoreGround g) {
		CoreLeg l = legs[i];
		CorePose p = l.solve(at.toBody(c));
		if (p.miss > 2.0 * CoreLeg.REACH_TOL) {
			return false;
		}
		if (CoreClip.hull(p.points, l.radius, hullBoxes, l.hip, 0.9) > CLIP_OK) {
			return false;
		}
		double[][] wp = new double[p.points.length][];
		for (int k = 0; k < wp.length; k++) {
			wp[k] = at.toWorld(p.points[k]);
		}
		if (CoreClip.ground(wp, l.radius, l.footR + 0.05, g) > CLIP_OK) {
			return false;
		}
		for (int j = 0; j < n; j++) {
			if (j != i && poses[j] != null && CoreClip.legs(p.points, l.radius, poses[j].points, legs[j].radius) > CLIP_OK) {
				return false;
			}
		}
		return true;
	}

	/** On the ground at column (x, z): its top plus the foot's radius; a point near an edge with a step moves in off it. */
	static double[] snap(double x, double z, CoreGround g, double footR) {
		int bx = (int) Math.floor(x), bz = (int) Math.floor(z);
		double top = g.top(bx, bz);
		double fx = x - bx, fz = z - bz, edge = 0.3;
		if (Double.isFinite(top)) {
			if (fx < edge && Math.abs(g.top(bx - 1, bz) - top) >= 0.5) x = bx + edge;
			if (fx > 1 - edge && Math.abs(g.top(bx + 1, bz) - top) >= 0.5) x = bx + 1 - edge;
			if (fz < edge && Math.abs(g.top(bx, bz - 1) - top) >= 0.5) z = bz + edge;
			if (fz > 1 - edge && Math.abs(g.top(bx, bz + 1) - top) >= 0.5) z = bz + 1 - edge;
		}
		return new double[] {x, (Double.isFinite(top) ? top : 0.0) + footR, z};
	}

	/** How high a swing from {@code a} to {@code b} rises over the straight line between them (blocks). */
	double liftFor(int i, double[] a, double[] b, CoreGround g) {
		double len = Math.hypot(b[0] - a[0], b[2] - a[2]);
		int k = Math.max(2, (int) Math.ceil(len * 4.0) + 1);
		double need = LIFT_MIN;
		double r = legs[i].footR;
		for (int j = 0; j < k; j++) {
			double u = j / (double) (k - 1);
			double x = a[0] + (b[0] - a[0]) * u, z = a[2] + (b[2] - a[2]) * u, base = a[1] + (b[1] - a[1]) * u;
			for (int dx = -1; dx <= 1; dx++) {
				for (int dz = -1; dz <= 1; dz++) {
					double top = g.top((int) Math.floor(x + dx * 0.4), (int) Math.floor(z + dz * 0.4));
					if (Double.isFinite(top)) {
						need = Math.max(need, top + r + CLEAR - base);
					}
				}
			}
		}
		return need;
	}

	/**
	 * A swinging foot's place at {@code now} (world): across in the body frame (the hull runs on under it - at 20 m/s a
	 * swing drawn in the world fell behind the hull into the leg behind), up first and down onto the landing.
	 */
	double[] swingAt(int i, double now, CoreState s) {
		double u = Math.max(0.0, Math.min(1.0, (now - t0[i]) / Math.max(1.0e-6, t1[i] - t0[i])));
		double hu = smooth((u - 0.15) / 0.7);
		double up = smooth(Math.min(1.0, Math.min(u / 0.25, (1.0 - u) / 0.25)));
		double[] a = fromB[i], b = toB[i];
		return s.toWorld(new double[] {a[0] + (b[0] - a[0]) * hu, a[1] + (b[1] - a[1]) * hu + lift[i] * up, a[2] + (b[2] - a[2]) * hu});
	}

	static double smooth(double x) {
		double t = Math.max(0.0, Math.min(1.0, x));
		return t * t * (3.0 - 2.0 * t);
	}

	// ---- support ----------------------------------------------------------------------------------------------------

	/**
	 * How far inside the planted feet's support the centre of mass stands (blocks, horizontal; negative: outside), with
	 * foot {@code skip} and group {@code skipGroup} lifted (-1: none).
	 */
	public double supportMargin(CoreState s, int skip, int skipGroup) {
		double[][] pts = new double[n][];
		int k = 0;
		for (int i = 0; i < n; i++) {
			if (i == skip || mode[i] != CoreTargets.FOOT_PLANTED || skipGroup >= 0 && group[i] == skipGroup) {
				continue;
			}
			pts[k++] = new double[] {anchor[i][0], anchor[i][2]};
		}
		return margin(pts, k, s.p[0], s.p[2]);
	}

	/** Signed distance of (x, z) into the convex hull of {@code pts[0..k)} (negative: outside). */
	static double margin(double[][] pts, int k, double x, double z) {
		if (k == 0) {
			return Double.NEGATIVE_INFINITY;
		}
		if (k == 1) {
			return -Math.hypot(pts[0][0] - x, pts[0][1] - z);
		}
		double[][] h = hull(pts, k);
		if (h.length < 3) {
			return -segPoint(h[0], h[h.length - 1], x, z);
		}
		double in = Double.POSITIVE_INFINITY;
		boolean inside = true;
		for (int a = 0; a < h.length; a++) {
			double[] p = h[a], q = h[(a + 1) % h.length];
			double ex = q[0] - p[0], ez = q[1] - p[1], len = Math.hypot(ex, ez);
			double cr = (ex * (z - p[1]) - ez * (x - p[0])) / Math.max(1.0e-9, len);   // > 0: left of the edge (inside, CCW)
			inside &= cr >= 0.0;
			in = Math.min(in, cr);
		}
		if (inside) {
			return in;
		}
		double out = Double.POSITIVE_INFINITY;
		for (int a = 0; a < h.length; a++) {
			out = Math.min(out, segPoint(h[a], h[(a + 1) % h.length], x, z));
		}
		return -out;
	}

	static double segPoint(double[] a, double[] b, double x, double z) {
		double ex = b[0] - a[0], ez = b[1] - a[1], l2 = ex * ex + ez * ez;
		double t = l2 > 0 ? Math.max(0.0, Math.min(1.0, ((x - a[0]) * ex + (z - a[1]) * ez) / l2)) : 0.0;
		return Math.hypot(a[0] + ex * t - x, a[1] + ez * t - z);
	}

	/** Convex hull, counter-clockwise (x right, z ... as a plane: the sign is only used consistently). */
	static double[][] hull(double[][] pts, int k) {
		double[][] p = java.util.Arrays.copyOf(pts, k);
		java.util.Arrays.sort(p, (a, b) -> a[0] != b[0] ? Double.compare(a[0], b[0]) : Double.compare(a[1], b[1]));
		double[][] h = new double[2 * k][];
		int m = 0;
		for (int i = 0; i < k; i++) {
			while (m >= 2 && cross(h[m - 2], h[m - 1], p[i]) <= 0) m--;
			h[m++] = p[i];
		}
		for (int i = k - 2, t = m + 1; i >= 0; i--) {
			while (m >= t && cross(h[m - 2], h[m - 1], p[i]) <= 0) m--;
			h[m++] = p[i];
		}
		return java.util.Arrays.copyOf(h, Math.max(1, m - 1));
	}

	static double cross(double[] o, double[] a, double[] b) {
		return (a[0] - o[0]) * (b[1] - o[1]) - (a[1] - o[1]) * (b[0] - o[0]);
	}

	// ---- jump -------------------------------------------------------------------------------------------------------

	private void stepJump(double now, CoreState s, CoreCommand c, CoreGround g, CoreHull hull) {
		switch (jump) {
			case JUMP_NONE -> {
				boolean all = true;
				for (int i = 0; i < n; i++) {
					all &= mode[i] == CoreTargets.FOOT_PLANTED && !pending[i] || mode[i] == CoreTargets.FOOT_LOST;
				}
				jumpWanted |= c.jump && !lying;
				boolean home = true;
				for (int i = 0; i < n && jumpWanted; i++) {
					home &= mode[i] != CoreTargets.FOOT_PLANTED || offNeutral(i, s) <= SETTLE;
				}
				if (jumpWanted && all && home && !lying && Math.abs(vCmd) <= JUMP_RUN && Math.hypot(s.v[0], s.v[2]) < 0.3 && s.tilt() < 3.0) {
					jumpWanted = false;
					jump = JUMP_CROUCH;
					jumpT = now;
					vTakeoff = Math.sqrt(2.0 * CoreHull.G * Math.max(0.5, JUMP_RISE - crouchDepth * 0 - legRise));
				}
				crouch = 0.0;
			}
			case JUMP_CROUCH -> {
				double u = Math.min(1.0, (now - jumpT) / CROUCH_SECS);
				crouch = -crouchDepth * 0.5 * (1.0 - Math.cos(Math.PI * u));
				// push from the bottom of the crouch (the whole stroke: crouch plus the legs' rise), not where the hull got to
				// in the crouch time (it lags the height target: 0.3 of 1.35 blocks down)
				boolean down = Double.isFinite(lastYRef) && s.p[1] <= lastYRef + 0.15 && Math.abs(s.v[1]) < 0.5;
				if (u >= 1.0 && (down || now - jumpT > CROUCH_SECS + CROUCH_WAIT)) {
					jump = JUMP_PUSH;
					jumpT = now;
				}
			}
			case JUMP_PUSH -> {
				crouch = -crouchDepth;
				if (hull != null && hull.launched() || s.v[1] >= vTakeoff || now - jumpT > 1.5) {
					jump = JUMP_AIR;
					jumpT = now;
					for (int i = 0; i < n; i++) {
						if (mode[i] != CoreTargets.FOOT_LOST) {
							mode[i] = CoreTargets.FOOT_READY;
						}
					}
					reachDown(s, g);
				}
			}
			case JUMP_AIR, JUMP_LAND -> {
				crouch = 0.0;
				reachDown(s, g);
				boolean any = false, all = true;
				for (int i = 0; i < n; i++) {
					if (mode[i] != CoreTargets.FOOT_LOST) {
						any |= mode[i] == CoreTargets.FOOT_PLANTED;
						all &= mode[i] == CoreTargets.FOOT_PLANTED;
					}
				}
				if (jump == JUMP_AIR && any) {
					jump = JUMP_LAND;
					jumpT = now;
				}
				if (jump == JUMP_LAND && (all && Math.abs(s.v[1]) < 0.3 || now - jumpT > 2.5)) {
					jump = JUMP_NONE;
					for (int i = 0; i < n; i++) {
						if (mode[i] == CoreTargets.FOOT_READY) {
							double[] w = s.toWorld(readyB[i]);
							anchor[i] = snap(w[0], w[2], g, legs[i].footR);
							mode[i] = CoreTargets.FOOT_PLANTED;
						}
					}
				}
			}
			default -> {
			}
		}
	}

	/** In the air: the legs reach down under their neutral points; each one's ground where the body will come down. */
	private void reachDown(CoreState s, CoreGround g) {
		double fall = fallTime(s, g);
		for (int i = 0; i < n; i++) {
			if (mode[i] == CoreTargets.FOOT_LOST) {
				continue;
			}
			CoreLeg l = legs[i];
			double down = Math.sqrt(Math.max(0.0, sq(0.9 * l.reachMax) - sq(l.standOut)));
			readyB[i] = new double[] {l.hip[0] + l.fwd[0] * l.standOut, l.hip[1] - down, l.hip[2] + l.fwd[2] * l.standOut};
			readyTol[i] = LAND_TOL;
			double[] w = s.toWorld(readyB[i]);
			double gx = w[0] + s.v[0] * fall, gz = w[2] + s.v[2] * fall;
			ground[i] = g.top((int) Math.floor(gx), (int) Math.floor(gz));
		}
	}

	private double fallTime(CoreState s, CoreGround g) {
		double top = g.top((int) Math.floor(s.p[0]), (int) Math.floor(s.p[2]));
		double v = s.v[1], h = Double.isFinite(top) ? Math.max(0.0, s.p[1] - (top + h0)) : 0.0;
		double t = (v + Math.sqrt(v * v + 2.0 * CoreHull.G * Math.max(0.0, h))) / CoreHull.G;
		return Math.max(0.0, Math.min(3.0, t));
	}

	// ---- hull targets -----------------------------------------------------------------------------------------------

	/** How far ahead the terrain the hull's height and tilt follow is read (s of the commanded speed). */
	public static final double TERRAIN_LOOK = 0.4;

	/** Least-squares plane y = c0 + a x + b z through {@code pts[0..k)} ({x, y, z}); {c0, a, b} (a flat c0 under 3 points). */
	static double[] plane(double[][] pts, int k) {
		double sx = 0, sz = 0, sy = 0, sxx = 0, szz = 0, sxz = 0, sxy = 0, szy = 0;
		for (int i = 0; i < k; i++) {
			double x = pts[i][0], y = pts[i][1], z = pts[i][2];
			sx += x;
			sz += z;
			sy += y;
			sxx += x * x;
			szz += z * z;
			sxz += x * z;
			sxy += x * y;
			szy += z * y;
		}
		double c0 = sy / Math.max(1, k), a = 0.0, b = 0.0;
		if (k >= 3) {
			double mx = sx / k, mz = sz / k, my = sy / k;
			double vxx = sxx - k * mx * mx, vzz = szz - k * mz * mz, vxz = sxz - k * mx * mz, vxy = sxy - k * mx * my, vzy = szy - k * mz * my;
			double det = vxx * vzz - vxz * vxz;
			if (Math.abs(det) > 1.0e-6) {
				a = (vxy * vzz - vzy * vxz) / det;
				b = (vzy * vxx - vxy * vxz) / det;
				c0 = my - a * mx - b * mz;
			}
		}
		return new double[] {c0, a, b};
	}

	private CoreTargets targets(CoreState s, CoreGround g) {
		// the hull's height and tilt follow the terrain where the feet are going (quad-sdk / OCS2 legged_control / ANYmal:
		// body reference from the height map under the footholds, not the plane of the feet still down - on a descent those
		// stand on the crest and held the hull up there, the front feet hanging short of the ground below): the ground under
		// each leg's stance centre, ahead by TERRAIN_LOOK of the commanded speed
		double[] dwl = s.dirToWorld(dirB);
		double dll = Math.hypot(dwl[0], dwl[2]);
		double lx = dll > 0 ? dwl[0] / dll * vCmd * TERRAIN_LOOK : 0.0, lz = dll > 0 ? dwl[2] / dll * vCmd * TERRAIN_LOOK : 0.0;
		double[][] pts = new double[n][];
		int k = 0;
		for (int i = 0; i < n; i++) {
			if (mode[i] == CoreTargets.FOOT_LOST) {
				continue;
			}
			double[] w = s.toWorld(home(i));
			double x = w[0] + lx, z = w[2] + lz;
			double top = g.top((int) Math.floor(x), (int) Math.floor(z));
			if (Double.isFinite(top)) {
				pts[k++] = new double[] {x - s.p[0], top, z - s.p[2]};
			}
		}
		double c0, a = 0.0, b = 0.0;
		if (k == 0) {
			double top = g.top((int) Math.floor(s.p[0]), (int) Math.floor(s.p[2]));
			c0 = Double.isFinite(top) ? top : s.p[1] - h0;
		} else {
			double[] pl = plane(pts, k);
			c0 = pl[0];
			a = pl[1];
			b = pl[2];
		}
		double yRef = c0 + h0 + crouch;
		if (lying) {
			yRef = c0 + bellyHeight(s);
		} else if (jump == JUMP_NONE) {
			// no higher than every planted foot is still in reach of its hip
			for (int i = 0; i < n; i++) {
				if (mode[i] != CoreTargets.FOOT_PLANTED) {
					continue;
				}
				double[] hw = s.toWorld(legs[i].hip);
				double dxz = Math.hypot(hw[0] - anchor[i][0], hw[2] - anchor[i][2]), r = REACH_KEEP * legs[i].reachMax;
				if (dxz < r) {
					yRef = Math.min(yRef, anchor[i][1] + Math.sqrt(r * r - dxz * dxz) - (hw[1] - s.p[1]));
				}
			}
		}
		lastYRef = yRef;
		double fa = Math.max(-0.5, Math.min(0.5, a)) * TILT_FOLLOW, fb = Math.max(-0.5, Math.min(0.5, b)) * TILT_FOLLOW;
		double[] dw = s.dirToWorld(dirB);
		double dl = Math.hypot(dw[0], dw[2]);
		// U10 lean (as an animal's body leads its legs): the up tilts toward the commanded acceleration - the ramp's along the
		// walk, the turn's centripetal (yaw rate x velocity) - by LEAN of a / g, at most 0.15 (8.5 deg)
		double dux = dl > 0 ? dw[0] / dl : 0.0, duz = dl > 0 ? dw[2] / dl : 0.0, wy = -wCmd;
		double gx = dux * aCmd + wy * duz * vCmd, gz = duz * aCmd - wy * dux * vCmd;
		double qx = LEAN * gx / CoreHull.G, qz = LEAN * gz / CoreHull.G, ql = Math.hypot(qx, qz);
		if (ql > 0.15) {
			qx *= 0.15 / ql;
			qz *= 0.15 / ql;
		}
		if (jump != JUMP_NONE || lying) {
			qx = qz = 0.0;
		}
		double ex = -fa + qx, ez = -fb + qz;
		double nl = Math.sqrt(ex * ex + 1.0 + ez * ez);
		double[] up = {ex / nl, 1.0 / nl, ez / nl};
		// the stroke limit (hexapod walkers since Walknet: the body goes no faster than the legs can follow): no planted foot
		// runs past its PEP before its lift - a lift held back (a neighbour not down yet) holds the hull back with it
		double vt = vCmd;
		if (Math.abs(vCmd) > 0.05 && jump == JUMP_NONE && !lying) {
			double cap = Math.abs(vCmd), sign = Math.signum(vCmd);
			for (int i = 0; i < n; i++) {
				if (mode[i] != CoreTargets.FOOT_PLANTED) {
					continue;
				}
				double[] fbb = s.toBody(anchor[i]), hm = home(i);
				double along = (fbb[0] - hm[0]) * dirB[0] + (fbb[2] - hm[2]) * dirB[2];
				double left = halfRange[i] + sign * along + STROKE_SLACK;
				double until;
				if (pending[i]) {
					until = t0[i] - tickNow;
				} else if (owed[group[i]]) {
					until = DT;
				} else if (Double.isFinite(period)) {
					double off = 0.5 * group[i];
					until = (off - phase - Math.floor(off - phase)) * period;
				} else {
					until = Double.POSITIVE_INFINITY;
				}
				cap = Math.min(cap, Math.max(0.0, left) / Math.max(DT, until));
			}
			vt = sign * cap;
		}
		double[] vT = {dl > 0 ? dw[0] / dl * vt : 0.0, 0.0, dl > 0 ? dw[2] / dl * vt : 0.0};
		int m = switch (jump) {
			case JUMP_PUSH -> CoreTargets.PUSH;
			case JUMP_AIR -> CoreTargets.AIR;
			case JUMP_LAND -> CoreTargets.LAND;
			default -> lying ? CoreTargets.LIE : CoreTargets.NORMAL;
		};
		double[][] anc = new double[n][], hips = new double[n][], ready = new double[n][];
		double[] reach = new double[n], gr = new double[n], tol = readyTol.clone(), liftAt = new double[n], readyAt = new double[n];
		int[] foot = new int[n];
		for (int i = 0; i < n; i++) {
			foot[i] = mode[i];
			anc[i] = anchor[i] == null ? null : anchor[i].clone();
			hips[i] = legs[i].hip.clone();
			ready[i] = readyB[i] == null ? null : readyB[i].clone();
			reach[i] = legs[i].reachMax;
			gr[i] = ground[i];
			boolean step = mode[i] == CoreTargets.FOOT_SWING || mode[i] == CoreTargets.FOOT_PLANTED && pending[i];
			liftAt[i] = step ? t0[i] : Double.POSITIVE_INFINITY;
			readyAt[i] = step ? t1[i] : Double.POSITIVE_INFINITY;
		}
		double landMin = c0 + h0 - 1.5 * crouchDepth;
		return new CoreTargets(m, yRef, up, vT, -wCmd + K_HEAD * headErr, vTakeoff, landMin, foot, anc, hips, reach, ready, gr, tol, liftAt, readyAt);
	}

	/** The centre of mass over the ground with the hull's bottom on it. */
	private double bellyHeight(CoreState s) {
		double low = Double.POSITIVE_INFINITY;
		for (double[] b : hullBoxes) {
			low = Math.min(low, b[1]);
		}
		return s.comB[1] - low + 0.05;
	}

	static double sq(double v) {
		return v * v;
	}

	static double wrap(double a) {
		return Math.atan2(Math.sin(a), Math.cos(a));
	}

	/** Yaw (radians) of the walk direction in the world. */
	public double heading(CoreState s) {
		return s.yawOf(dirB);
	}

	static double[] q(double[] q) {
		return CraneRigMath.normalize(q);
	}
}
