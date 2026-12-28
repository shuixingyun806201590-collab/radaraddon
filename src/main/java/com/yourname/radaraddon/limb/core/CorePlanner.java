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
	public static final double ACCEL = 8.0, BRAKE = 8.0, TURN_ACC = Math.toRadians(560.0), LAT_MAX = 6.0, SPIN_MAX = Math.toRadians(90.0);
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
	public static final double TILT_FOLLOW = 0.9;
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
	public static final double JUMP_RISE = 15.0, CROUCH_SHARE = .27, CROUCH_SECS = .60;
	public static final int JUMP_NONE = 0, JUMP_CROUCH = 1, JUMP_PUSH = 2, JUMP_AIR = 3, JUMP_LAND = 4;

	public final CoreLeg[] legs;
	public final int n;
    private final double[] origin;
    public double comForGait(int axis){return origin[axis];}
    public GaitProfile profile;
    public final FootOrders orders;
    private final double[] customDue;
    private double style(int k,double fallback){return profile==null?fallback:profile.style[k];}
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
	/** LIMB-9: the heading hold on a wall / ceiling (1/s). */
	public static final double K_HEAD_ON = 3.0;
	private double headRef = Double.NaN;
	/** The centre of mass over the ground standing (blocks). */
	public final double h0;
	public double phase, vCmd, wCmd, strideMax, vMax, crouch, jumpT, vTakeoff;
	public int jump;
	public boolean lying;
	private int missing;

	/** Return a repaired foot through the normal touchdown path, never plant it in mid-air. */
	public void restore(int i, CoreState s, CoreGround g) {
		if (mode[i] != CoreTargets.FOOT_LOST) return;
		missing--;
		pending[i] = noHold[i] = false;
		readyB[i] = home(i);
		double[] w = s.toWorld(readyB[i]);
		anchor[i] = snap(w[0], w[2], g, legs[i].footR);
		ground[i] = anchor[i][1] - legs[i].footR;
		readyN[i] = CoreForces.UP.clone();
		readyTol[i] = TOUCH_TOL;
		t1[i] = tickNow;
		mode[i] = CoreTargets.FOOT_READY;
	}

	/** Uneven support: lift one foot at a time, preferring feet that have waited longest. */
	private int waveFoot(CoreState s, CoreHull hull) {
		int best = -1;
		boolean tripod = damaged() && n - missing == 3;
		// The two remaining pads of an X can be on the same side. Limit this transfer to
		// two ticks, with all three feet confirmed again before starting another one.
		boolean shortStep = stalkerGait && tripod && hull != null && hull.lastUsed >= 3
				&& supported(s) >= 3 && grade < .2 && s.tilt() < 6 && Math.abs(s.v[1]) < .55;
		for (int i = 0; i < n; i++) {
			if (pending[i] || mode[i] == CoreTargets.FOOT_SWING) return -1;
			if (mode[i] != CoreTargets.FOOT_PLANTED && mode[i] != CoreTargets.FOOT_READY) continue;
			if (best >= 0 && t0[i]-Math.min(0.75,offNeutral(i,s)*0.4)
					>= t0[best]-Math.min(0.75,offNeutral(best,s)*0.4)) continue;
			double margin=supportMargin(s,i,-1);
			if (stalkerGait && tripod) {
				// The S50 rear pads sit over five blocks to each side even with the legs vertical.
				double span = s50 ? h0 : Math.min(5.5, h0*1.5);
				if (shortStep && margin >= -span
						|| mode[i] == CoreTargets.FOOT_READY && margin >= 0) best=i;
			} else if (margin>=0 || (brace==null && tripod && margin>=-Math.min(2.5,h0*.55)
					&& supported(s)>=3 && s.tilt()<14 && Math.abs(s.v[1])<1.5)) best=i;
		}
		return best;
	}
	private double[] dirB = {0.0, 0.0, -1.0};
	private double headErr;
	/** U15: a fall is detected after no planted foot reached for this long (s) while dropping faster than FALL_V (m/s) or tipped past FALL_TILT (deg). */
	public static final double FALL_SECS = 0.1, FALL_V = 3.0, FALL_TILT = 50.0;
	/** U15: how fast a falling hull is turned upright high in the air (rad/s). */
	public static final double RIGHT_FAST = 4.0;
	private double fallSince = Double.NaN;
	/** U15: the air phase is a fall, not a jump (bench / logs). */
	public boolean falling;
	/** U10: a jump asked for while walking - it starts once the feet in the air are down (no new step meanwhile). */
	private boolean jumpWanted;
	/** The command ramp's acceleration this tick (m/s², along the walk), for the lean. */
	private double aCmd, sideAccel, squat, grade, reserve=1;
	public double sideCmd;
	public double[] brace;
    public boolean impaired(){return damaged() && n-missing>=3;}
    public boolean needsGrip(){return impaired() || lgF!=null || surfN[1]<0.9 || grade>0.35;}
	private boolean manual, dash;
	private double pitchDeg, charged, chargeX, chargeZ;
	/** A healthy X-frame walks in diagonal pairs. Removing an entire base leaves no stub after a rebuild. */
	public boolean stalkerGait;
	public boolean charged() { return charged >= CROUCH_SECS - 1e-6; }
	public boolean aimingLow() { return s50 && stalkerGait && pitchDeg<-.1; }
	private boolean damaged() { return missing > 0 || stalkerGait && n == 3; }
	private double travelSpeed() {return Math.hypot(vCmd,sideCmd);}
	private double[] travelAxis() {
		double speed=travelSpeed();
		if (speed<1e-6) return dirB;
		return new double[]{(dirB[0]*vCmd-dirB[2]*sideCmd)/speed,0,(dirB[2]*vCmd+dirB[0]*sideCmd)/speed};
	}
	private int supported(CoreState s) {
		int count=0;
		for(int i=0;i<n;i++) if(mode[i]==CoreTargets.FOOT_PLANTED && !pending[i] && anchor[i]!=null) {
			double[] h=s.toWorld(legs[i].hip),p=anchor[i];
			if(sq3(h[0]-p[0],h[1]-p[1],h[2]-p[2])<=sq(legs[i].reachMax+CoreHull.REACH_SLACK)) count++;
		}
		return count;
	}
	private void evaluate(CoreCommand cmd,CoreState s,CoreHull hull,double dt) {
		manual=cmd.manual;
		dash=manual && cmd.dash && jump==JUMP_NONE && !lying && missing==0 && s.tilt()<20;
		if(!manual) { reserve=1; squat=pitchDeg=charged=0; return; }
		double weight=hull==null?1:hull.mobility;
		double contacts=Math.min(1,(supported(s)+0.5)/Math.max(2,n*0.5));
		double stability=Math.min(1,1.25-grade*0.6-Math.max(0,s.tilt()-18)*0.018);
		double stroke=Math.min(1,strideMax/2.1);
		reserve=toward(reserve,Math.max(0.38,Math.min(weight,Math.min(contacts,stability))*stroke),dt*2);
		double lower=cmd.low ? 0.8 : cmd.brake && travelSpeed()>0.35 ? 0.33 : cmd.dash ? 0.23 : Math.min(0.24,Math.abs(wCmd)*travelSpeed()*0.035);
		if(jump==JUMP_LAND) lower=0.55;
		boolean stance=s50 && stalkerGait && !lying && lgF==null && surfN[1]>.95;
		// Maintain extension reserve on the supporting diagonal when marching upright.
		if (stance && march(s) && !cmd.brake && Math.abs(cmd.speed) > .8 && !cmd.compress && cmd.flight == null)
			lower = Math.max(lower, .26);
		boolean compress=stance && cmd.compress;
		if (stance && jump==JUMP_LAND) lower=compress || tickNow-jumpT<.25 ? 1 : 0;
		double aim=stance && jump==JUMP_NONE && cmd.low && Double.isFinite(cmd.pitchDeg)
				? (compress && cmd.pitchDeg==0 ? -4 : Math.max(-16,Math.min(0,cmd.pitchDeg))) : 0;
		pitchDeg=toward(pitchDeg,aim,dt*42);
		squat=compress ? crouchDepth : toward(squat,lower*crouchDepth,dt*3);
		if (compress && cmd.pitchDeg==0 && jump==JUMP_NONE) {
			charged=Math.min(CROUCH_SECS,charged+dt);
			chargeX=cmd.chargeX;
			chargeZ=cmd.chargeZ;
		} else if (cmd.flight==null || !stance) charged=0;
	}
	private double last = Double.NaN, rFar, crouchDepth, legRise;
	public CorePose[] poses;
	/** Each leg's stance centre along the walk from its neutral point (blocks): midway between its AEP and PEP. */
	private final double[] mid;
	/** LIMB-9: each foot's surface normal planted (world unit) and the one its swing is going to. */
	private final double[][] nrmA, readyN;
	/** LIMB-9: a swing with nothing in reach to land on (it hangs, does not land). */
	private final boolean[] noHold;
	/** LIMB-9: how far the hull's up is off world up (0: upright, 1: on a wall or under a ceiling; bench / logs). */
	public double wallW;
	/** Each leg's half stroke (blocks): from its stance centre to its AEP / PEP. */
	private final double[] halfRange;
	/** The tick's time (s), for the stroke limit in #targets. */
	private double tickNow;
	private final boolean s50;
	private final S50Stride stride;
	private S50Flight flight;

	public CorePlanner(CoreLeg[] legs, double[] comB, double[][] hullBoxes) {
		this(legs, comB, hullBoxes, null);
	}

	public CorePlanner(CoreLeg[] legs, double[] comB, double[][] hullBoxes, double[] stalkerForward) {
		s50 = stalkerForward != null;
		stride = s50 && legs.length == 4 ? new S50Stride() : null;
        origin=comB.clone();
        orders=new FootOrders(legs.length);
        customDue=new double[legs.length];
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
		nrmA = new double[n][];
		readyN = new double[n][];
		noHold = new boolean[n];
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
		setDirection(comB, s50 ? stalkerForward : dirB);
	}

	/** The S50 hip rotates inside its own 2x2x2 socket. Keep checking the arm outside that cube's circumsphere. */
	double socketRadius(CoreLeg leg) {
		return s50 && leg.radius == 1 ? Math.sqrt(3) : .9;
	}

	/** The walk direction (body frame, horizontal): groups, stride and the top speed follow it. */
	public void setDirection(double[] comB, double[] d) {
		double len = Math.hypot(d[0], d[2]);
		if (!(len > 1e-6) || !Double.isFinite(len)) return;
		headRef = Double.NaN;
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
			StrideTrial winner = bestStroke(l, flat);
			l.standOut = winner.out;
			double aep = winner.a, pep = winner.b;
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

	private StrideTrial bestStroke(CoreLeg l, double flat) {
		// Search all nine stances one bisection level at a time. A short stroke can be
		// discarded as soon as its upper bound loses to a known feasible stroke.
		StrideTrial[] trials = new StrideTrial[9];
		for (int k = 0; k < trials.length; k++) {
			l.standOut = flat * (k + 1) / 10.0;
			trials[k] = new StrideTrial(l.standOut, l.neutral());
		}
		StrideTrial winner = null;
		double best = Double.NEGATIVE_INFINITY;
		for (int it = 0; it < 24; it++) {
			for (StrideTrial trial : trials) {
				if (trial.upper() < best) continue;
				l.standOut = trial.out;
				if (it == 0 && !reachClear(l, trial.neutral)) {
					trial.a = trial.b = trial.aHi = trial.bHi = -1.0;
				} else if (trial.a >= 0.0) {
					double a = (trial.a + trial.aHi) * 0.5;
					if (strokeClear(l, trial.neutral, a)) trial.a = a;
					else trial.aHi = a;
					if (trial.upper() < best) continue;
					double b = (trial.b + trial.bHi) * 0.5;
					if (strokeClear(l, trial.neutral, -b)) trial.b = b;
					else trial.bHi = b;
				}
				double score = trial.lower();
				// Equal final scores retain the original scan order (smaller offset first).
				if (winner == null || score > best || score == best && trial.out < winner.out) {
					best = score;
					winner = trial;
				}
			}
		}
		return winner;
	}

	private boolean strokeClear(CoreLeg leg, double[] nb, double distance) {
		// Try the endpoint first: an unreachable endpoint rejects the stroke on its own.
		for (int k = 4; k >= 1; k--) {
			double u = distance * k / 4.0;
			if (!reachClear(leg, new double[] {nb[0] + dirB[0] * u, nb[1], nb[2] + dirB[2] * u})) return false;
		}
		return true;
	}

	/** Leg {@code i}'s stance centre (body frame): its neutral point moved along the walk midway between AEP and PEP. */
	public double[] home(int i) {
		double[] nb = legs[i].neutral();
        if(profile!=null){
            double d=(profile.style[GaitProfile.WIDTH]-1)*legs[i].standOut+profile.spread[i]*legs[i].length;
            nb[0]+=d*legs[i].fwd[0]+dirB[0]*profile.offset[i]*strideMax;
            nb[2]+=d*legs[i].fwd[2]+dirB[2]*profile.offset[i]*strideMax;
        }
		return new double[] {nb[0] + dirB[0] * mid[i], nb[1], nb[2] + dirB[2] * mid[i]};
	}

	/** Leg {@code l} reaches body-frame point {@code tb} clear of the hull, and so it does with the foot {@link #WORK_TOL} off it up, down or across. */
	private boolean reachClear(CoreLeg l, double[] tb) {
		double ax = -dirB[2], az = dirB[0];
		double[][] at = {{0, 0, 0}, {0, WORK_TOL, 0}, {0, -WORK_TOL, 0}, {ax * WORK_TOL, 0, az * WORK_TOL}, {-ax * WORK_TOL, 0, -az * WORK_TOL}};
		for (double[] d : at) {
			CorePose p = l.solve(new double[] {tb[0] + d[0], tb[1] + d[1], tb[2] + d[2]});
			if (p.miss > 2.0 * CoreLeg.REACH_TOL || CoreClip.clipsHull(p.points, l.radius, hullBoxes, l.hip, socketRadius(l), CLIP_OK)) {
				return false;
			}
		}
		return true;
	}

	public double[] direction() {
		return dirB.clone();
	}

	/** LIMB-7b: lying, it gets up - every foot put down under its neutral point and the hull raised to its stand. */
	public void standUp(CoreState s, CoreGround g) {
		if (!lying) {
			return;
		}
		lying = false;
		jump = JUMP_NONE;
		falling = false;
		plantAll(s, g);
	}

	/** LIMB-7b: lie down where it stands (as CoreCommand#lie). */
	public void lie() {
		lying = true;
	}

	/** LIMB-7b: lying down (or lain). */
	public boolean lying() {
		return lying;
	}

	/** After losing a planted foot mid-stride the other pair may land after the protective stop.
	 * A navigator may ask once to resume, only after a stable, load-bearing tripod really exists. */
	public boolean recoverTripod(CoreState s, CoreGround g, CoreHull hull) {
		if (!lying || !impaired() || n - missing != 3 || hull == null || hull.lastUsed < 3
				|| s.tilt() > 8 || Math.abs(s.v[1]) > .2 || supported(s) < 3) return false;
		double pad = .5;
		for (int i = 0; i < n; i++) {
			if (mode[i] == CoreTargets.FOOT_LOST) continue;
			pad = Math.min(pad, legs[i].footR);
			double[] p = anchor[i];
			double floor = g.top((int)Math.floor(p[0]), (int)Math.floor(p[2]));
			if (!Double.isFinite(floor) || Math.abs(floor + legs[i].footR - p[1]) > TOUCH_TOL) return false;
		}
		if (supportMargin(s, -1, -1) < -pad) return false;
		// Rise on the three confirmed pads, without moving them to a guessed neutral position.
		lying = falling = false;
		jump = JUMP_NONE;
		return true;
	}

	/** Rebind a loaded S50 on a facade or soffit. Never invent support from the terrain height map. */
    public boolean restoreGrip(CoreState s,CoreGround g){
        if(!s50 || n!=4 || missing!=0 || lgF!=null || s.up()[1]>.2)return false;
        // A just-restored completely stationary hull may have run its fall detector before the blocks loaded.
        if(jump!=JUMP_NONE && !(jump==JUMP_AIR && falling && flight==null))return false;
        if(dot(s.v,s.v)>2.25 || dot(s.w,s.w)>.25)return false;
        double[] up=s.up(), down={-up[0],-up[1],-up[2]};
        double[][] pads=new double[n][];
        double[] normal=null;
        double plane=0;
        for(int i=0;i<n;i++){
            if(mode[i]==CoreTargets.FOOT_LOST)return false;
            double[] origin=s.toWorld(home(i));
            for(int k=0;k<3;k++)origin[k]+=up[k]*h0;
            double[] hit=g.cast(origin,down,h0+2);
            if(hit==null || hit[6]<hOn()-legs[i].footR-1)return false;
            double[] face={hit[3],hit[4],hit[5]};
            if(dot(face,up)<.97 || normal!=null && dot(face,normal)<.99)return false;
            normal=face;
            double offset=dot(hit,face);
            if(i==0)plane=offset;
            if(Math.abs(plane-offset)>.2)return false;
            double[] pad={hit[0]+face[0]*legs[i].footR,hit[1]+face[1]*legs[i].footR,hit[2]+face[2]*legs[i].footR};
            if(!legs[i].reaches(s.toBody(pad)))return false;
            pads[i]=pad;
        }
        surfN=normal;surfC=plane;surfHead=gripHold=null;
        for(int i=0;i<n;i++){
            anchor[i]=pads[i];nrmA[i]=normal.clone();
            pending[i]=noHold[i]=false;mode[i]=CoreTargets.FOOT_PLANTED;
        }
        jump=JUMP_NONE;jumpWanted=falling=lying=false;fallSince=Double.NaN;
        return true;
    }

    /** Every foot planted at its neutral point on the ground under it (the walker standing as built). */
	public void plantAll(CoreState s, CoreGround g) {
        if(restoreGrip(s,g))return;
		for (int i = 0; i < n; i++) {
			if (mode[i] == CoreTargets.FOOT_LOST) {
				continue;
			}
			double[] w = s.toWorld(home(i));
			anchor[i] = snap(w[0], w[2], g, legs[i].footR);
			nrmA[i] = CoreForces.UP.clone();
			noHold[i] = false;
			mode[i] = CoreTargets.FOOT_PLANTED;
		}
	}

	/** Where the heading hold wants the walk direction (radians, as CoreState#yawOf). */
	public double headRef() {
		return headRef;
	}

	/** Leg {@code i} is lost: it holds nothing from now on; the walker lies down unless the rest hold the mass. */
	public void lose(int i, CoreState s) {
		if (mode[i] == CoreTargets.FOOT_LOST) return;
		missing++;
		jumpWanted = false;
		mode[i] = CoreTargets.FOOT_LOST;
		pending[i] = false;
		if (flight != null && jump == JUMP_AIR) return; // judge the remaining support on touchdown
		double allowance=n-missing==3 && s.tilt()<18 ? -Math.min(2,h0*.45) : SUPPORT_SLOW;
        if (n - missing < 3 || supportMargin(s, -1, -1) < allowance) {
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
		tickDt = dt;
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
				if (at != null && jump == JUMP_NONE && readyN[i] != null && readyN[i][1] > 0.9) {
					// Physics projects the foot at its current XZ. The predicted column can now be a different stair.
					double top = g.top((int) Math.floor(at[0]), (int) Math.floor(at[2]));
					if (Double.isFinite(top) && top+legs[i].footR < at[1]-STEP_MAX && to[i]!=null
							&& Math.hypot(at[0]-to[i][0],at[2]-to[i][2])<1.0) {
						at=to[i].clone();
						top=g.top((int)Math.floor(at[0]),(int)Math.floor(at[2]));
					}
					if (!Double.isFinite(top) || Math.abs(top + legs[i].footR - at[1]) > STEP_MAX) {
						at = null;
					} else {
						at = snap(at[0], at[2], g, legs[i].footR);
					}
				}
				if (at != null) {
					anchor[i] = at;
					if (stride != null) stride.plant(i, now);
                    if(orders.player[i]!=null && orders.showUntil[i]>now) orders.reason[i]="已着地";
					nrmA[i] = readyN[i] != null && jump == JUMP_NONE ? readyN[i].clone() : CoreForces.UP.clone();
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
		evaluate(c,s,hull,dt);
		ramp(c, dt, s);
		double head = s.yawOf(dirB);
		headRef = Double.isFinite(headRef) ? headRef - wCmd * dt : head;
		headErr = wrap(headRef - head);
		if (lgF==null && surfN[1]>0.9 && jump==JUMP_NONE && !lying && Math.abs(headErr)>0.5) {
			headErr=Math.copySign(0.5,headErr);
		} else if (Math.abs(headErr) > 0.5) {
			headRef = head;   // knocked far round: hold the new heading, do not swing back
			headErr = 0.0;
		}
		stepJump(now, s, c, g, hull);
		if(jump!=JUMP_NONE || lying) {
            orders.cancelAll();
            java.util.Arrays.fill(orders.active,false);
        }
        if (jump == JUMP_NONE && !lying) {
            stepGait(now, dt, s, g, hull);
		}
		if (c.lie) {
			lying = true;
		}
		// poses for the bench / renderers
		for (int i = 0; i < n; i++) {
			double[] fw = footWorld(i, now, s);
			if (fw!=null && lgF==null && surfN[1]>0.9 && jump==JUMP_NONE && !lying) {
				double y=g.top((int)Math.floor(fw[0]),(int)Math.floor(fw[2]));
				if (Double.isFinite(y)) fw[1]=Math.max(fw[1],y+legs[i].footR);
			}
			poses[i] = fw == null ? null : legs[i].solve(s.toBody(fw));
            if(fw!=null && profile!=null && jump==JUMP_NONE && !lying){
                CoreLeg leg=legs[i];
                double[] bias=profile.sample(i,phase);
                CorePose custom=leg.solve(s.toBody(fw),bias,profile.shaped[i]);
                if(custom.miss<=Math.max(.07,poses[i].miss+(profile.shaped[i]?.025:0))
                    && CoreClip.hull(custom.points,leg.radius,hullBoxes,leg.hip,socketRadius(leg))<=CLIP_OK){
                    double depth=intrusion(custom,leg,s,g);
                    if(depth<=.035 || (profile.shaped[i] && lgF==null && surfN[1]>.9
                            && depth<=intrusion(poses[i],leg,s,g)+.001)) poses[i]=custom;
                }
            }
			if (fw!=null && lgF==null && surfN[1]>0.9 && !lying && jump!=JUMP_PUSH)
				poses[i]=clearPose(i,s,g,fw,poses[i]);
		}
		return targets(s, g);
	}

	/** Check actual IK, including the shank and the edges of the shoe against block columns. */
	private static double intrusion(CorePose pose, CoreLeg leg, CoreState s, CoreGround g) {
		// Cover motion between the sampled body and the following tick (VS and game clocks differ).
		double dt=Math.min(DT,1.0/Math.max(1,Math.hypot(s.v[0],s.v[2])));
		double moveX=dt*s.v[0],moveZ=dt*s.v[2];
		double worst=0;
		double[] b=s.toWorld(pose.foot);
		for (int j=pose.points.length-2;j>=0;j--) {
			double[] a=s.toWorld(pose.points[j]);
			double dx=a[0]-b[0],dy=a[1]-b[1],dz=a[2]-b[2];
			int steps=Math.max(1,(int)Math.ceil(Math.sqrt(dx*dx+dy*dy+dz*dz)*3));
			for (int i=0;i<=steps;i++) {
				double u=(double)i/steps,x=b[0]+u*dx,y=b[1]+u*dy,z=b[2]+u*dz;
				double r=i==0 && j==pose.points.length-2 ? leg.footR : leg.radius;
				for(int sample=0;sample<2;sample++) {
					if(sample==1) {
						if(Math.abs(moveX)+Math.abs(moveZ)<0.08) break;
						x+=moveX;z+=moveZ;y+=Math.min(0,dt*s.v[1]);
					}
					for(int cx=(int)Math.floor(x-r);cx<=Math.floor(x+r);cx++) {
						double ex=Math.max(0,Math.max(cx-x,x-cx-1));
						for(int cz=(int)Math.floor(z-r);cz<=Math.floor(z+r);cz++) {
							double ez=Math.max(0,Math.max(cz-z,z-cz-1));
							double rr=r*r-ex*ex-ez*ez;
							if(rr<=0) continue;
							double top=g.top(cx,cz);
							if(Double.isFinite(top)) worst=Math.max(worst,top-y+Math.sqrt(rr));
						}
					}
				}
			}
			b=a;
		}
		return worst;
	}

	private CorePose clearPose(int i, CoreState s, CoreGround g, double[] target, CorePose pose) {
		CoreLeg leg=legs[i];
		double depth=intrusion(pose,leg,s,g);
		if(depth<=0.035) return pose;
		double lift=0;
		for(int j=0;j<3 && depth>0.035;j++) {
			lift=Math.min(leg.length*0.45,lift+depth+0.04);
			double[] raised={target[0],target[1]+lift,target[2]};
			CorePose candidate=profile!=null && profile.shaped[i] && jump==JUMP_NONE ?
                    leg.solve(s.toBody(raised),profile.sample(i,phase),true):leg.solve(s.toBody(raised));
			double next=intrusion(candidate,leg,s,g);
			if(next>=depth || CoreClip.hull(candidate.points,leg.radius,hullBoxes,leg.hip,socketRadius(leg))>CLIP_OK) break;
			pose=candidate;
			depth=next;
		}
		return pose;
	}

	// ---- command ramps ----------------------------------------------------------------------------------------------

	private static final double V_BRAKE = 8.0;
	private double brakeAccel;
	private void ramp(CoreCommand c, double dt, CoreState s) {
		double want = Math.max(-BACK_MAX, Math.min(vMax, c.speed));
		double lateral=manual && !lying && !jumpWanted && missing==0 && lgF==null && surfN[1]>0.9 ? c.side : 0;
		if (manual) {
			double cap=Math.min(vMax,18)*reserve;
			double scale=Math.min(1,cap/Math.max(0.01,Math.hypot(want,lateral)));
			want*=scale;
			lateral*=scale;
		}
		if (damaged()) {
			double limit = n-missing>=4 ? Math.min(1.25,strideMax/n) : n-missing==3 && s.tilt()<15 ? Math.min(.85,strideMax*.3) : 0;
			want = Math.max(-limit, Math.min(limit, want));
		}
		if (lying) {
			want = 0.0;
		} else if (jump != JUMP_NONE) {
			want = vCmd;   // a jump keeps the little speed it took off with
		} else if (jumpWanted) {
			want = 0.0;   // U10: a jump on the move stops hard first
		}
		double rate = Math.abs(want) > Math.abs(vCmd) && Math.signum(want) == Math.signum(vCmd) || vCmd == 0.0 ? ACCEL : BRAKE;
		double before = vCmd;
		double prevSide=sideCmd;
		if (jump==JUMP_NONE) sideCmd=toward(sideCmd,lateral,dt*(dash?15:8)*reserve);
		if (manual && !c.brake) rate*=reserve*(dash?1.65:1);
		vCmd = toward(vCmd, want, rate * dt);
		aCmd = dt > 0.0 ? (vCmd - before) / dt : 0.0;
		// Keep stepping with the coasting body. The hull gets its own stop target.
		double actual=Math.hypot(s.v[0],s.v[2]);
		brakeAccel=0;
		double drift=s50 && stalkerGait && damaged() && supported(s)>=3 ? .65 : .35;
		if (want==0 && lateral==0 && jump==JUMP_NONE && !lying && lgF==null && surfN[1]>(manual && c.brake ? 0.65 : 0.9) && actual>drift) {
			brakeAccel=c.brake ? V_BRAKE : 5.0;
			double[] f=s.dirToWorld(dirB);
			double along=(s.v[0]*f[0]+s.v[2]*f[2])/Math.max(0.25,Math.hypot(f[0],f[2]));
			vCmd=Math.max(-vMax,Math.min(vMax,toward(along,0,brakeAccel*dt)));
			if(manual) sideCmd=toward((s.v[2]*f[0]-s.v[0]*f[2])/Math.max(0.25,Math.hypot(f[0],f[2])),0,brakeAccel*dt);
			aCmd=-Math.copySign(Math.min(brakeAccel,Math.abs(along)*3),along);
		}
		sideAccel=dt>0?Math.max(-10,Math.min(10,(sideCmd-prevSide)/dt)):0;
		double wMax = Math.min(SPIN_MAX,LAT_MAX/Math.max(0.1,travelSpeed()))*reserve;
		if(manual) wMax=Math.min(wMax,Math.max(0.16,(vMax-0.65*travelSpeed())/Math.max(1,rFar)));
		if (damaged()) wMax = n-missing>=4 ? Math.min(wMax,.25) : n-missing==3 && s.tilt()<12 ? Math.min(wMax,.12) : 0;
		double wWant = jump != JUMP_NONE || lying ? 0.0 : Math.max(-wMax, Math.min(wMax, Math.toRadians(c.turn)));
		wCmd = toward(wCmd, wWant, TURN_ACC * dt * (manual && c.brake ? 2 : 1));
	}

	static double toward(double from, double to, double step) {
		return Math.abs(to - from) <= step ? to : from + Math.copySign(step, to - from);
	}

	// ---- gait -------------------------------------------------------------------------------------------------------

	private boolean march(CoreState s) {
		if (stride == null || !stalkerGait || missing != 0 || profile != null || dash || lying || jumpWanted
				|| jump != JUMP_NONE || charged > 0 || pitchDeg != 0 || brakeAccel > 0 || lgF != null
				|| surfN[1] < .97 || grade > .24 || s.tilt() > 10 || Math.abs(vCmd) < .15
				|| Math.hypot(s.v[0], s.v[2]) < .84 * travelSpeed()) return false; // Short acceleration steps from rest.
		for (int i = 0; i < n; i++) if (orders.active[i] || orders.goal[i] != null) return false;
		return true;
	}

	private void stepGait(double now, double dt, CoreState s, CoreGround g, CoreHull hull) {
		double vEff = travelSpeed() + Math.abs(wCmd) * rFar;
		boolean moving = vEff > 0.05;
		double ts = Math.max(TS_MIN, Math.min(TS_MAX, 0.85 * strideMax * style(GaitProfile.STRIDE,1) / (style(GaitProfile.TEMPO,1)*Math.max(vEff, 0.3))));
		double a = Math.max(0.0, Math.min(1.0, vEff / FAST));
		double duty = DUTY_SLOW + (DUTY_FAST - DUTY_SLOW) * a;
		double tw = Math.min(ts, Math.max(TW_MIN, Math.min(TW_MAX, ts * (1.0 - duty) / duty)));
		double stance = Math.min(1.04, .70 * strideMax / Math.max(vEff, .3));
		boolean marching = stance >= .58 && march(s);
		if (marching) {
			ts = stance;
			tw = .72 * ts; // Double support between successive diagonal pairs.
		}
		// planned lifts that are due; swings that are up reach for their ground (the physics plants them where they touch:
		// CoreHull, READY); the ones in their first half are steered
		boolean busy = false;
		for (int i = 0; i < n; i++) {
			if (mode[i] == CoreTargets.FOOT_PLANTED && pending[i] && now >= t0[i] - 1.0e-9) {
				mode[i] = CoreTargets.FOOT_SWING;
				pending[i] = false;
			}
			if(orders.active[i] && mode[i]==CoreTargets.FOOT_PLANTED) orders.active[i]=false;
            if(orders.active[i] && mode[i]==CoreTargets.FOOT_SWING){
                if(orders.free[i] && now<orders.until[i] && orders.goal[i]!=null){
                    double[] dest=manualPoint(i,s,g);
                    if(dest!=null){
                        double[] current=swingAt(i,now,s);
                        from[i]=current; fromB[i]=s.toBody(current);
                        t0[i]=now;
                        manualAim(i,dest,s,true);
                    }
                    t1[i]=now+.14;
                    busy=true;
                    continue;
                }
                if(orders.free[i]){
                    orders.reason[i]="已松开 · 恢复支撑";
                    orders.active[i]=false;
                    from[i]=swingAt(i,now,s); fromB[i]=s.toBody(from[i]); t0[i]=now;
                    t1[i]=now+SETTLE_SWING;
                    aim(i,s,SETTLE_SWING,0,g);
                } else if(now>=t1[i]) {orders.active[i]=false;orders.reason[i]="等待着地";}
            }
            if (mode[i] == CoreTargets.FOOT_SWING) {
                if (now >= t1[i] - 1.0e-9) {
					mode[i] = CoreTargets.FOOT_READY;
				} else if (stride != null && stride.moving(i) && (now - t0[i]) >= .29 * (t1[i] - t0[i])) {
					// Lock the world aim through extension. Update the body-space request for the physics
					// controller as the hull rocks, without shifting a grounded pad.
					double tr = t1[i] - now;
					double[] b = to[i];
					readyB[i] = s.toBody(new double[]{b[0] - s.v[0]*tr, b[1] - s.v[1]*tr, b[2] - s.v[2]*tr});
				} else if (!orders.active[i] && (now - t0[i]) / (t1[i] - t0[i]) < 0.5) {
					aim(i, s, t1[i] - now, tsOf[i], g);
				}
			}
			// A missed landing must not keep the opposite group waiting indefinitely.
			if (mode[i] == CoreTargets.FOOT_READY && now - t1[i] >= 0.15 && lgF == null
					&& surfN[1] > 0.9 && (readyN[i] == null || readyN[i][1] > 0.9)) {
				lift(i, now, now, s, SETTLE_SWING, 0.0, g);
			}
			// A demolished facade must release its pads as soon as the backing block disappears.
            if(s50 && mode[i]==CoreTargets.FOOT_PLANTED && !pending[i] && nrmA[i]!=null && nrmA[i][1]<.9){
                double[] grip=anchor[i], normal=nrmA[i];
                double d=legs[i].footR+.05;
                if(!g.solid((int)Math.floor(grip[0]-d*normal[0]),(int)Math.floor(grip[1]-d*normal[1]),(int)Math.floor(grip[2]-d*normal[2]))){
                    mode[i]=CoreTargets.FOOT_READY;readyB[i]=s.toBody(grip);noHold[i]=true;
                    ground[i]=Double.NaN;readyN[i]=null;t1[i]=now;
                }
            }
            // A floor can disappear after touchdown. Do not retain support on air.
			if (mode[i] == CoreTargets.FOOT_PLANTED && !pending[i] && nrmA[i] != null && nrmA[i][1] > 0.9
					&& lgF == null && surfN[1] > 0.9) {
				double[] foot = anchor[i];
				double floor = g.top((int)Math.floor(foot[0]), (int)Math.floor(foot[2]));
				if (Double.isFinite(floor) && floor+legs[i].footR>foot[1]+0.02) {
					anchor[i]=snap(foot[0],foot[2],g,legs[i].footR);
				} else if (!Double.isFinite(floor) || floor < foot[1] - legs[i].footR - 0.2) {
					mode[i] = CoreTargets.FOOT_READY;
					readyB[i] = s.toBody(foot);
					ground[i] = Double.NaN;
					noHold[i] = true;
					t1[i] = now;
					readyN[i] = null;
				}
			}
			busy |= pending[i] || mode[i] == CoreTargets.FOOT_SWING;
		}
		if (charged>0 && supported(s)>=3) {
			period=Double.POSITIVE_INFINITY; // Pin planted pads during compression. A low hip is not a walking error.
			return;
		}
		if(lgF==null && surfN[1]>.9 && manualStep(now,s,g)) return;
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
		// Do not keep re-centring three planted feet around a moving support centroid.
		// Let the body shift onto the tripod once, without lifting its diagonal again.
		if (!moving && s50 && stalkerGait && damaged() && supported(s)>=3 && s.tilt()<8 && supportMargin(s,-1,-1)>=-.75)
			settle=false;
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
        if(profile!=null && moving && !damaged() && lgF==null && surfN[1]>.9 && urgent<0){
            int spare=supported(s)-Math.max(2,n/2);
            for(int i=0;i<n;i++){
                if(pending[i]) spare--;
                double delta=phase-profile.phase[i];
                delta-=Math.floor(delta);
                if(delta<DT/T+1e-6) customDue[i]=now+.45*T;
            }
            for(int i=0;i<n && spare>0;i++){
                if(customDue[i]<=now || mode[i]!=CoreTargets.FOOT_PLANTED || pending[i]) continue;
                if(s.tilt()>14 && supportMargin(s,i,-1)<0) continue;
                lift(i,now,now,s,sw,ts,g);
                customDue[i]=Double.NEGATIVE_INFINITY;
                spare--;
            }
            return;
        }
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
				if (group[j] == gi || mode[j] == CoreTargets.FOOT_LOST || mode[j] == CoreTargets.FOOT_READY && noHold[j]) {
					continue;   // lost, or with nothing to land on: not waited for
				}
				others++;
				boolean down = mode[j] == CoreTargets.FOOT_PLANTED && !(pending[j] && t0[j] <= tc)
						|| (mode[j] == CoreTargets.FOOT_SWING || pending[j]) && t1[j] <= tc
						|| mode[j] == CoreTargets.FOOT_READY && now - t1[j] < DT;
				if (marching) down = mode[j] == CoreTargets.FOOT_PLANTED && !pending[j];
				hold += down ? 1 : 0;
			}
			boolean wave = (damaged() || manual && !stalkerGait && n>=4 && moving && vEff<1.55 && supported(s)>=3 && !dash)
					&& lgF == null && surfN[1] >= 0.9;
			int next = wave ? waveFoot(s, hull) : -1;
			if (wave ? next < 0 : hold < Math.max(2, others - 1) || !moving && supportMargin(s, -1, gi) < SUPPORT_TROT) {
				owed[gi] = moving || urgent == gi;   // walking: it goes when they are down
				lastCross[gi] = tc;
				continue;
			}
			if (owed[gi]) {
				phase = off;   // the clock moves on from this late lift: the other group stays half a cycle off
				owed[gi] = false;
			}
			lastCross[gi] = tc;
			if (wave) {
				if (moving || urgent >= 0 || offNeutral(next, s) > 0.15) {
					double swing = damaged() && n-missing==3 ? Math.min(stalkerGait ? .10 : .165,sw) : sw;
					lift(next, now, tc, s, swing, moving ? ts : 0.0, g);
				}
				continue;
			}
			// LIMB-9: on a wall / ceiling / round a ledge the feet hold the weight by their grip alone - one foot of the group
			// steps at its turn (a wave gait, as climbing robots walk), the group's feet in turn (the one longest since its last
			// lift); the stroke and reach limits slow the hull to match
			boolean climbing = lgF != null || surfN[1] < 0.9;
			int outside=0;
			if (!climbing && n==4) {
				for (int j=0;j<n;j++) {
					if (group[j]==gi || mode[j]!=CoreTargets.FOOT_PLANTED || pending[j]) continue;
					double[] h=s.toWorld(legs[j].hip), pad=anchor[j];
					if (pad!=null && sq3(h[0]-pad[0],h[1]-pad[1],h[2]-pad[2])>sq(legs[j].reachMax+CoreHull.REACH_SLACK)) outside++;
				}
			}
			int only = -1;
			if (climbing || outside>0) {
				double oldest = Double.POSITIVE_INFINITY;
				for (int i = 0; i < n; i++) {
					boolean free = mode[i] == CoreTargets.FOOT_PLANTED && !pending[i] || mode[i] == CoreTargets.FOOT_READY;
					if (group[i] == gi && free && t0[i] < oldest) {
						oldest = t0[i];
						only = i;
					}
				}
			}
			for (int i = 0; i < n; i++) {
				boolean free = mode[i] == CoreTargets.FOOT_PLANTED && !pending[i] || mode[i] == CoreTargets.FOOT_READY;
				if (group[i] == gi && free && (moving || urgent == gi || offNeutral(i, s) > 0.15) && (only<0 || i == only)) {
					lift(i, now, tc, s, sw, moving ? ts : 0.0, g, marching);
				}
			}
		}
	}

	private double[] manualPoint(int i,CoreState s,CoreGround g){
        double[] req=orders.goal[i];
        for(int j=0;j<(orders.free[i]?1:9);j++){
            double angle=(j-1)*Math.PI/4;
            double x=req[0]+(j==0?0:.5*Math.cos(angle)),z=req[2]+(j==0?0:.5*Math.sin(angle));
            double floor=g.top((int)Math.floor(x),(int)Math.floor(z));
            if(!Double.isFinite(floor)) continue;
            double y=orders.free[i]?req[1]:floor+legs[i].footR;
            if(y<floor+legs[i].footR-.01 || !orders.free[i] && Math.abs(floor-req[1])>1) continue;
            double[] c={x,y,z};
            if(!clearPose(i,s,c,g)) continue;
            boolean clear=true;
            for(int k=0;k<n;k++) if(i!=k && mode[k]!=CoreTargets.FOOT_LOST){
                double[] a=(pending[k] || mode[k]==CoreTargets.FOOT_SWING)?to[k]:anchor[k];
                if(a!=null && sq3(a[0]-x,a[1]-y,a[2]-z)<sq(legs[i].footR+legs[k].footR+.1)){clear=false; break;}
            }
            if(clear){
                orders.reason[i]=j==0?"到位中":"小幅避让";
                return c;
            }
        }
        orders.reason[i]="路径受阻或关节到限";
        return null;
    }

    private void manualAim(int i,double[] target,CoreState s,boolean free){
        to[i]=target;
        toB[i]=s.toBody(target);
        readyB[i]=toB[i].clone();
        readyN[i]=new double[]{0,1,0};
        noHold[i]=free;
        ground[i]=free?Double.NaN:target[1]-legs[i].footR;
        if(free) lift[i]=0;
    }

    private boolean manualStep(double now,CoreState s,CoreGround g){
        boolean held=false;
        for(int i=0;i<n;i++){
            held|=orders.active[i];
            if(orders.goal[i]==null)continue;
            if(now>=orders.until[i] || mode[i]==CoreTargets.FOOT_LOST){orders.cancel(i);continue;}
            if(orders.active[i] || pending[i] || mode[i]!=CoreTargets.FOOT_PLANTED)continue;
            boolean shifting=false;
            for(int j=0;j<n;j++) if(j!=i && (pending[j] || mode[j]==CoreTargets.FOOT_SWING)){shifting=true;break;}
            if(shifting){orders.reason[i]="等待其他腿着地";continue;}
            int count=0;
            for(int j=0;j<n;j++)if(mode[j]==CoreTargets.FOOT_PLANTED && !pending[j])count++;
            if(count+(brace==null?0:1)<4 || supportMargin(s,i,-1)<-.04 || s.tilt()>18){
                orders.reason[i]="等待支撑";continue;
            }
            double[] dest=manualPoint(i,s,g);
            if(dest==null)continue;
            lift(i,now,now,s,SETTLE_SWING,0,g);
            pending[i]=false;
            mode[i]=CoreTargets.FOOT_SWING;
            manualAim(i,dest,s,orders.free[i]);
            if(!orders.free[i]){
                lift[i]=liftFor(i,from[i],dest,g);
                orders.cancel(i);
            }
            orders.active[i]=true;
            return true;
        }
        return held;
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
		lift(i, now, tc, s, tw, ts, g, false);
	}

	private void lift(int i, double now, double tc, CoreState s, double tw, double ts, CoreGround g, boolean marching) {
		CoreState at = s.copy();
		for (int c = 0; c < 3; c++) {
			at.p[c] += s.v[c] * (tc - now);
		}
		from[i] = mode[i] == CoreTargets.FOOT_READY ? s.toWorld(readyB[i]) : anchor[i].clone();
		fromB[i] = at.toBody(from[i]);
		t0[i] = tc;
		t1[i] = tc + tw;
		tsOf[i] = ts;
		if (stride != null) stride.start(i, group[i], tc, tw, marching);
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
		boolean flat = readyN[i] != null && readyN[i][1] > 0.9 && (nrmA[i] == null || nrmA[i][1] > 0.9);
		lift[i] = flat ? liftFor(i, from[i], to[i], g) : LIFT_MIN + 0.3;   // LIMB-9: off the ground, lifted off its surface
		if (flat && stride != null && stride.moving(i))
			lift[i] = Math.max(lift[i], Math.min(1.72, 2.5 * (t1[i] - t0[i])));
		if(profile!=null && flat){
            lift[i]=Math.max(lift[i],LIFT_MIN*profile.style[GaitProfile.LIFT]*profile.raise[i]);
        }
        readyB[i] = toB[i].clone();
		ground[i] = noHold[i] ? Double.NaN : to[i][1] - legs[i].footR;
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
		// the hull at touchdown (LIMB-9: in 3D - on a wall too): on by the mean of its velocity and the commanded one, turned
		// by its angular velocity
		double[] dwv = s.dirToWorld(travelAxis());
		CoreState at = s.copy();
		for (int c = 0; c < 3; c++) {
			at.p[c] += 0.5 * (s.v[c] + dwv[c] * travelSpeed()) * tr;
		}
		double[] dq = {0.0, s.w[0] * tr * 0.5, s.w[1] * tr * 0.5, s.w[2] * tr * 0.5};
		double[] qd = CraneRigMath.mul(dq, s.q);
		at.q = CraneRigMath.normalize(new double[] {s.q[0] + qd[0], s.q[1] + qd[1], s.q[2] + qd[2], s.q[3] + qd[3]});
		// Raibert in the body frame: half the stance's travel, the velocity error (capture point gain), the turn
		double[] vb = CraneRigMath.unrotate(s.q, s.v[0], s.v[1], s.v[2]);
		double[] lat = {-dirB[2], 0.0, dirB[0]};
		double vAl = vb[0] * dirB[0] + vb[2] * dirB[2], vLat = vb[0] * lat[0] + vb[2] * lat[2];
		double kr = K_RAIBERT * Math.sqrt(h0 / CoreHull.G), wy = -wCmd;
		double[] nb = home(i);
		double rx = nb[0] - s.comB[0], rz = nb[2] - s.comB[2];
		double al = vCmd * ts * 0.5 + kr * (vAl - vCmd), lt = sideCmd*ts*0.5 + kr * (vLat-sideCmd);
		if(profile!=null)al+=vCmd*ts*.5*(profile.stride[i]-1);
        double[] tb = {nb[0] + dirB[0] * al + lat[0] * lt + wy * rz * ts * 0.5, nb[1], nb[2] + dirB[2] * al + lat[2] * lt - wy * rx * ts * 0.5};
		// the foothold (ANYmal's online foothold choice, simplified): the Raibert point first, then candidates on rings around
		// it nearest first, each kept inside the leg's stroke and laid on the surface found by LIMB-9's rays; the first clear of
		// the hull, the ground and the neighbours at touchdown, mid-stance and the stance's end. None clear: the stance centre.
		double[] best = null;
		java.util.Set<Long> seen = new java.util.HashSet<>();
		double score = Double.POSITIVE_INFINITY;
		double[] ideal = at.toWorld(tb);
		// When a planned foothold falls in a narrow trench, prefer the far lip within reach.
		if(manual && lgF==null && surfN[1]>0.9 && travelSpeed()>0.5) {
			double y=g.top((int)Math.floor(ideal[0]),(int)Math.floor(ideal[2]));
			if(Double.isFinite(y) && y<at.p[1]-h0-STEP_MAX) {
				double[] axis=travelAxis();
				for(double step=0.5;step<=Math.min(3,strideMax);step+=0.5) {
					double[] trial=clampStroke(i,new double[]{tb[0]+axis[0]*step,tb[1],tb[2]+axis[2]*step});
					double[] w=at.toWorld(trial);
					double top=g.top((int)Math.floor(w[0]),(int)Math.floor(w[2]));
					if(Double.isFinite(top) && Math.abs(top-at.p[1]+h0)<STEP_MAX) {
						tb=trial; ideal=w; break;
					}
				}
			}
		}
		boolean walk = lgF == null && surfN[1] > 0.9 && jump == JUMP_NONE && !lying;
		for (int ring = -1; ring < RINGS.length && (best == null || walk && ring == 0 && score > 0.18); ring++) {
			for (int w = 0; w < (ring < 0 ? 1 : 8) && (walk || best == null); w++) {
				double cang = w * Math.PI / 4.0, rr = ring < 0 ? 0.0 : RINGS[ring];
				double ca = rr * Math.cos(cang), cl = rr * Math.sin(cang);
				double[] cb = clampStroke(i, new double[] {tb[0] + dirB[0] * ca + lat[0] * cl, tb[1], tb[2] + dirB[2] * ca + lat[2] * cl});
				double[] c = foothold(i, at, at.toWorld(cb), g);
				if (c == null || !seen.add(Math.round(c[0] * 20.0) * 1_000_003L + Math.round(c[1] * 20.0) * 7919L + Math.round(c[2] * 20.0))
						|| !clearLanding(i, at, c, g, travelSpeed() * ts)) {
					continue;
				}
				// Keep edge and reach reserve across the stance, even if the first IK solution clears.
				double cost=0;
				if (walk && (Math.abs(wCmd)>0.04 || travelSpeed()>7.0 || manual && travelSpeed()>5.0 && Math.abs(c[1]-ideal[1])>0.6 || Math.abs(sideCmd)>0.3)) {
					cost=0.55*Math.hypot(c[0]-ideal[0],c[2]-ideal[2])+0.12*Math.abs(c[1]-ideal[1]);
					double[] hip=at.toWorld(l.hip);
					double stretch=Math.sqrt(sq3(hip[0]-c[0],hip[1]-c[1],hip[2]-c[2]))/l.reachMax;
					cost+=Math.max(0,stretch-0.82)*3;
					for (int q=0;q<4;q++) {
						double edge=g.top((int)Math.floor(c[0]+(q==0?0.42:q==1?-0.42:0)),
								(int)Math.floor(c[2]+(q==2?0.42:q==3?-0.42:0)));
						if (!Double.isFinite(edge) || Math.abs(edge+l.footR-c[1])>0.51) cost+=0.5;
					}
				}
				if (manual && walk && c[4]>0.9 && travelSpeed()>0.5) {
					// A fence or a one-column gutter is a poor stance even at walking speed.
					int x=(int)Math.floor(c[0]), z=(int)Math.floor(c[2]);
					double y=c[1]-l.footR;
					if (isolated(y,g.top(x-1,z),g.top(x+1,z)) || isolated(y,g.top(x,z-1),g.top(x,z+1))) cost+=travelSpeed()>5 ? 0.85 : 1.35;
				}
				if(profile!=null){
                    double deviation=Math.hypot(c[0]-ideal[0],c[2]-ideal[2]);
                    cost+=deviation*(1-profile.style[GaitProfile.ADAPT])*3;
                }
                if (cost<score) {best=c; score=cost;}
			}
		}
		if (best == null) {
			best = foothold(i, at, at.toWorld(nb), g);
		}
		noHold[i] = best == null;
		if (best == null) {
			// nothing in reach to stand on (over a drop, past a wall's edge): the foot hangs at its stance centre and does not
			// land - no foot on the air - and steps again at its group's next turn
			double[] w0 = at.toWorld(nb);
			best = new double[] {w0[0], w0[1], w0[2], Double.NaN, Double.NaN, Double.NaN};
		}
		readyN[i] = noHold[i] ? null : new double[] {best[3], best[4], best[5]};
		double[] foot = {best[0], best[1], best[2]};
		toB[i] = at.toBody(foot);
		return foot;
	}

	/** LIMB-9: a step this high or lower is stepped onto (its top), a taller one climbed (its face), when the hull stands up. */
	public static final double STEP_MAX = 2.5;

	/**
	 * LIMB-9 (the procedural spider's rays): where foot {@code i} goes for target {@code tw} (world) with the hull at
	 * {@code at}: down the body from the hip's height over the target (the ground, a step's top); that inside a block (a wall
	 * in the way): from the hip to the target (floor to wall); nothing below: back along the walk from below it (round an edge: wall top to plateau, wall to
	 * ceiling). A top face - or the side of a low step under an upright hull - is stood on as the ground column (its edges
	 * kept off, LIMB-7a); any other face is gripped where hit. {foot centre x, y, z, normal x, y, z}; null: nothing in reach.
	 */
	double[] foothold(int i, CoreState at, double[] tw, CoreGround g) {
		CoreLeg l = legs[i];
		boolean onWall = lgF != null || surfN[1] < 0.9;
		// on the ground "down" is the world's (the column under the target, as before LIMB-9); on a wall the body's
		double[] h = at.toWorld(l.hip), up = onWall ? at.up() : CoreForces.UP;
		java.util.List<double[]> hits = new java.util.ArrayList<>(8);
		// down from the hip's height over the target: the ground (a step's top) under it
		double hh = (h[0] - tw[0]) * up[0] + (h[1] - tw[1]) * up[1] + (h[2] - tw[2]) * up[2];
		double[] o = {tw[0] + up[0] * hh, tw[1] + up[1] * hh, tw[2] + up[2] * hh};
		double[] hit = g.cast(o, new double[] {-up[0], -up[1], -up[2]}, hh + l.reachMax + 1.0);
		if (hit != null && hit[6] <= 0.0) {
			// that is inside a block (a wall in the way): from the hip to the target, the wall's face
			double[] d = {tw[0] - h[0], tw[1] - h[1], tw[2] - h[2]};
			double len = Math.sqrt(d[0] * d[0] + d[1] * d[1] + d[2] * d[2]);
			hit = len > 1.0e-6 ? g.cast(h, new double[] {d[0] / len, d[1] / len, d[2] / len}, len + l.footR + 0.5) : null;
		}
		if (hit != null) {
			hits.add(hit);
		}
		if (hit == null && onWall) {
			// nothing below: back along the walk from below the target (round an edge: wall top to plateau, wall to ceiling)
			double[] wd = at.dirToWorld(dirB);
			double wl = Math.sqrt(wd[0] * wd[0] + wd[1] * wd[1] + wd[2] * wd[2]);
			double sg = vCmd < 0 ? -1.0 : 1.0;
			double[] ob = {tw[0] - up[0] * 0.5 * l.standH, tw[1] - up[1] * 0.5 * l.standH, tw[2] - up[2] * 0.5 * l.standH};
			double[] hb = g.cast(ob, new double[] {-sg * wd[0] / wl, -sg * wd[1] / wl, -sg * wd[2] / wl}, l.reachMax);
			if (hb != null) {
				hits.add(hb);
			}
		}
		if (onWall) {
			// A ray through the projected target can miss both faces at a convex lip.
			if (lgF != null && Math.abs(dot(lgF,tw)-lgCF-lgH) < l.reachMax) {
				double[] lip = (n<=4 ? h : tw).clone();
				double inset = dot(lgT,lip)-lgCT + l.footR + 0.1;
				double lift = lgCF+lgH+1.0-dot(lgF,lip);
				for (int c=0;c<3;c++) lip[c] += lift*lgF[c]-inset*lgT[c];
				double[] top = g.cast(lip,neg(lgF),1.1);
				if (top!=null && top[6]>0) hits.add(top);
			}
			// on a wall / round a ledge: also the nearest face to the target along each axis (the procedural spider's fan)
			for (int ax = 0; ax < 6; ax++) {
				double[] dir = new double[3];
				dir[ax >> 1] = (ax & 1) == 0 ? 1.0 : -1.0;
				double[] ha = g.cast(tw, dir, l.reachMax);
				if (ha != null && ha[6] > 0.0) {
					hits.add(ha);
				}
			}
		}
		// the one the leg reaches at touchdown nearest the target, else the nearest the target
		double[] best = null, bestAny = null;
		double bd = Double.POSITIVE_INFINITY, ba = Double.POSITIVE_INFINITY, keep = REACH_KEEP * l.reachMax;
		for (double[] hc : hits) {
			double[] c = place(l, hc, up, g);
			double dt2 = sq3(c[0] - tw[0], c[1] - tw[1], c[2] - tw[2]);
			if (dt2 < ba) {
				ba = dt2;
				bestAny = c;
			}
			if (sq3(c[0] - h[0], c[1] - h[1], c[2] - h[2]) <= keep * keep && dt2 < bd) {
				bd = dt2;
				best = c;
			}
		}
		// on a wall / round a ledge a foothold out of reach is none (the foot would hold nothing there): it hangs instead
		return best != null ? best : onWall ? null : bestAny;
	}

	/** A ray's hit as a foothold: a top face - or the side of a low step under an upright hull - stood on as the ground column (its edges kept off, LIMB-7a); any other face gripped where hit. */
	private double[] place(CoreLeg l, double[] hit, double[] up, CoreGround g) {
		double nx = hit[3], ny = hit[4], nz = hit[5];
		int cx = (int) Math.floor(hit[0] - nx * 0.5), cz = (int) Math.floor(hit[2] - nz * 0.5);
		double colTop = g.top(cx, cz);
		// DDA hits the voxel lid. Fractional collision tops (paths, slabs, fences)
		// belong to that same cell. Never snap a cave floor to the roof above it.
		boolean top = ny > 0.9 && colTop > hit[1]-1.0 && colTop <= hit[1]+0.5;
		boolean lowStep = Math.abs(ny) < 0.1 && up[1] > 0.8 && Double.isFinite(colTop) && colTop - hit[1] <= STEP_MAX;
		if (top || lowStep) {
			double[] c = snap(hit[0] - nx * 0.5, hit[2] - nz * 0.5, g, l.footR);
			return new double[] {c[0], c[1], c[2], 0.0, 1.0, 0.0};
		}
		return new double[] {hit[0] + nx * l.footR, hit[1] + ny * l.footR, hit[2] + nz * l.footR, nx, ny, nz};
	}

	private static boolean isolated(double y, double a, double b) {
		return Math.abs(a-b)<=0.51 && (y>Math.max(a,b)+0.75 || y<Math.min(a,b)-0.75);
	}

	private static double sq3(double x, double y, double z) {
		return x * x + y * y + z * z;
	}

	/** Body point {@code tb} moved into leg {@code i}'s stroke: within half a stride of its stance centre along the walk, a block across. */
	private double[] clampStroke(int i, double[] tb) {
		double[] nbb = home(i);
		double dx = tb[0] - nbb[0], dz = tb[2] - nbb[2];
		double al = dx * dirB[0] + dz * dirB[2], lt = -dx * dirB[2] + dz * dirB[0];
		double half = 0.5 * 0.85 * strideMax;
		al = Math.max(-half, Math.min(half, al));
		lt = Math.max(-1.0, Math.min(1.0, lt));
		return new double[] {nbb[0] + dirB[0] * al - dirB[2] * lt, nbb[1], nbb[2] + dirB[2] * al + dirB[0] * lt};
	}

	private boolean clearLanding(int i, CoreState at, double[] c, CoreGround g, double travel) {
		if (!clearPose(i, at, c, g)) {
			return false;
		}
		if (travel <= 0.0) {
			return true;
		}
		// mid-stance and where the stance ends: the hull moved on by half and all of the stance's travel
		double[] dw = at.dirToWorld(travelAxis());
		double dl = Math.hypot(dw[0], dw[2]);
		for (double share : new double[] {0.5, 1.0}) {
			CoreState end = at.copy();
			end.p[0] += dw[0] / dl * travel * share;
			end.p[2] += dw[2] / dl * travel * share;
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
		if (CoreClip.clipsHull(p.points, l.radius, hullBoxes, l.hip, socketRadius(l), CLIP_OK)) {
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
		double need = profile==null?LIFT_MIN:Math.min(LIFT_MIN,LIFT_MIN*profile.style[GaitProfile.LIFT]*profile.raise[i]);
		double r = legs[i].footR;
		double pad = r * 0.95;
		for (int j = 0; j < k; j++) {
			double u = j / (double) (k - 1);
			double x = a[0] + (b[0] - a[0]) * u, z = a[2] + (b[2] - a[2]) * u, base = a[1] + (b[1] - a[1]) * u;
			for (int dx = -1; dx <= 1; dx++) {
				for (int dz = -1; dz <= 1; dz++) {
					double top = g.top((int) Math.floor(x + dx * pad), (int) Math.floor(z + dz * pad));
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
		if (lgF==null && surfN[1]>0.9 && jump==JUMP_NONE && !lying && from[i]!=null && to[i]!=null && !noHold[i]) {
			// Endpoints stay in world space. The old body interpolation dragged the shoe at hull velocity at contact.
			double[] a=from[i], b=to[i];
			if (stride != null && stride.moving(i))
				return stride.swing(a, b, u, lift[i], s.dirToWorld(legs[i].fwd));
			double t=smooth(u), arch=16*u*u*(1-u)*(1-u);
			double y=a[1]+(b[1]-a[1])*smooth(b[1]>a[1]?u*1.65:1-(1-u)*1.65);
			return new double[]{a[0]+(b[0]-a[0])*t,y+lift[i]*arch,a[2]+(b[2]-a[2])*t};
		}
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
		double[][] pts = new double[n+1][];
        int k = 0;
        if(brace!=null && impaired()) pts[k++]=new double[]{brace[0],brace[2]};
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

	/** Losing an entire base rebuilds the leg array. The surviving feet are still in the air. */
	public boolean resumeFlight(CorePlanner old,CoreState s,CoreGround ground) {
		if (!s50 || old==null || old.flight==null || old.jump!=JUMP_AIR) return false;
		flight=old.flight;
		jump=JUMP_AIR;
		jumpT=old.jumpT;
		for (int i=0;i<n;i++) mode[i]=CoreTargets.FOOT_READY;
		reachDown(s,ground);
		return true;
	}

	private void stepJump(double now, CoreState s, CoreCommand c, CoreGround g, CoreHull hull) {
		boolean continuing=jump==JUMP_AIR && !falling && flight!=null && c.flight!=null && c.flight.start()==flight.start();
		flight = s50 && stalkerGait && c.flight!=null && c.flight.valid(now)
				&& (continuing || jump==JUMP_NONE && charged()) ? c.flight : null;
		if (flight != null && !flight.glide() && now-flight.start() <= .15 && jump == JUMP_NONE
				&& !lying && lgF == null && surfN[1] > .95 && s.tilt() < 9 && Math.abs(s.v[1]) < 1
				&& hull != null && hull.lastUsed >= 3 && supported(s) >= 3) {
			jump = JUMP_AIR;
			jumpT = now;
			charged = 0;
			falling = jumpWanted = false;
			crouch = vCmd = sideCmd = wCmd = 0;
			for (int i=0; i<n; i++) if (mode[i] != CoreTargets.FOOT_LOST) {
				mode[i] = CoreTargets.FOOT_READY;
				pending[i] = noHold[i] = false;
				readyN[i] = null;
			}
			reachDown(s, g);
			return;
		}
		if (jump!=JUMP_AIR) flight=null;
		switch (jump) {
			case JUMP_NONE -> {
				// U15: a fall (off a wall, a ceiling, an edge, knocked over) - no planted foot in reach while dropping fast or
				// tipped far: the jump's air phase without its push (legs reach down, the hull rights itself, lands, stands)
				if (!lying) {
					int held = 0;
					for (int i = 0; i < n; i++) {
						if (mode[i] == CoreTargets.FOOT_PLANTED && anchor[i] != null) {
							double[] hw = s.toWorld(legs[i].hip);
							held += sq3(hw[0] - anchor[i][0], hw[1] - anchor[i][1], hw[2] - anchor[i][2]) <= sq(legs[i].reachMax + CoreHull.REACH_SLACK) ? 1 : 0;
						}
					}
					boolean dropping = s.v[1] < -FALL_V || s.tilt() > FALL_TILT;
					if (held > 0 || !dropping) {
						fallSince = Double.NaN;
					} else if (Double.isNaN(fallSince)) {
						fallSince = now;
					}
					if (Double.isFinite(fallSince) && now - fallSince >= FALL_SECS) {
                        if (s50 && restoreGrip(s,g)) return;
						fallSince = Double.NaN;
						falling = true;
						jump = JUMP_AIR;
						jumpT = now;
						jumpWanted = false;
						lgF = null;
						surfN = CoreForces.UP.clone();
						surfHead = null;
						cornerTh = Double.NaN;
						for (int i = 0; i < n; i++) {
							if (mode[i] != CoreTargets.FOOT_LOST) {
								mode[i] = CoreTargets.FOOT_READY;
								pending[i] = false;
								noHold[i] = false;
							}
						}
						reachDown(s, g);
						crouch = 0.0;
						return;
					}
				}
				boolean all = true;
				for (int i = 0; i < n; i++) {
					all &= mode[i] == CoreTargets.FOOT_PLANTED && !pending[i] || mode[i] == CoreTargets.FOOT_LOST;
				}
				// Finish the current stride, then compress on solid pads even for a running request.
				jumpWanted |= c.jump && !lying && missing == 0;
				boolean home = true;
				for (int i = 0; i < n && jumpWanted; i++) {
					home &= mode[i] != CoreTargets.FOOT_PLANTED || offNeutral(i, s) <= SETTLE;
				}
				if (jumpWanted && all && home && !lying && Math.abs(vCmd) <= JUMP_RUN && Math.hypot(s.v[0], s.v[2]) < 0.3 && s.tilt() < 10.0) {
					jumpWanted = false;
					jump = JUMP_CROUCH;
					jumpT = now;
					vTakeoff = Math.sqrt(2.0 * CoreHull.G * Math.max(0.5, JUMP_RISE - legRise));
				}
				crouch = 0.0;
			}
			case JUMP_CROUCH -> {
				double u = Math.min(1.0, (now - jumpT) / CROUCH_SECS);
				// Reach the target early enough for the damped body to follow before push.
				crouch = -crouchDepth*smooth(3*u);
				if (supported(s)==0) {
					crouch=0;
					jump=JUMP_NONE; // A lost floor must release the normal fall detector.
				} else if (u >= 1.0) {
					jump = JUMP_PUSH;
					jumpT = now;
				}
			}
			case JUMP_PUSH -> {
				crouch = -crouchDepth;
				if (hull != null && hull.launched() || s.v[1] >= vTakeoff || now - jumpT > .55) {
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
					if (flight!=null) squat=crouchDepth;
					if (flight != null && n - missing < 3) lying = true;
				}
				// a jump lands within 2.5 s; a fall stands once its feet are down (righted first if it landed on its back), or
				// half of them with the hull upright and still
				int down = 0, alive = 0;
				for (int i = 0; i < n; i++) {
					if (mode[i] != CoreTargets.FOOT_LOST) {
						alive++;
						down += mode[i] == CoreTargets.FOOT_PLANTED ? 1 : 0;
					}
				}
				boolean settled = all && Math.abs(s.v[1]) < 0.3;
				// Keep the shock absorbers engaged for the first five ticks even at the velocity zero crossing.
				if (s50 && stalkerGait && jump == JUMP_LAND) {
					settled = now - jumpT >= .25 && down >= 3 && Math.abs(s.v[1]) < 1 && s.tilt() < 10;
				}
				boolean done = falling ? settled || now - jumpT > 3.0 && s.tilt() < 30.0 && 2 * down >= alive && Math.abs(s.v[1]) < 0.3
						: settled || now - jumpT > 2.5;
				if (jump == JUMP_LAND && done) {
					jump = JUMP_NONE;
					falling = false;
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
			if (flight != null && jump == JUMP_AIR) {
				double gap = s.p[1] - flight.y();
				double age=tickNow-flight.start();
				double extended=1-smooth((age-S50Flight.PUSH)/.36);
				double push=smooth(age/S50Flight.PUSH)*extended;
				double open=flight.glide() ? smooth((S50Flight.APPROACH-gap)/3) : 0;
				double out=l.standOut * (.68 + .32*Math.max(open,extended));
				double stretch=Math.sqrt(Math.max(0,sq(.97*l.reachMax)-sq(out)));
				double extent=Math.min(stretch,l.standH*(.72+.28*open)+push*(stretch-.72*l.standH));
				readyB[i] = new double[]{l.hip[0] + out*l.fwd[0], l.hip[1] - extent, l.hip[2] + out*l.fwd[2]};
				readyTol[i] = LAND_TOL;
				double[] w = s.toWorld(readyB[i]);
				ground[i] = flight.glide() && gap <= S50Flight.APPROACH
						? g.top((int)Math.floor(w[0]), (int)Math.floor(w[2])) : Double.NaN;
				continue;
			}
			double down = Math.sqrt(Math.max(0.0, sq(0.9 * l.reachMax) - sq(l.standOut)));
			double tuck=jump==JUMP_AIR ? smooth(Math.min(1,Math.max(0,(fall-.18)/.47))) : 0;
            double spread=l.standOut*(1-.22*tuck);
            double lead=Math.min(.12*l.length,.05*travelSpeed())*(1-tuck)*Math.signum(vCmd);
            readyB[i] = new double[] {l.hip[0]+l.fwd[0]*spread+dirB[0]*lead,
                l.hip[1]-down*(1-.42*tuck),l.hip[2]+l.fwd[2]*spread+dirB[2]*lead};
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
		double[] dwl = s.dirToWorld(travelAxis());
		double dll = Math.hypot(dwl[0], dwl[2]);
		double lx = dll > 0 ? dwl[0] / dll * travelSpeed() * TERRAIN_LOOK : 0.0, lz = dll > 0 ? dwl[2] / dll * travelSpeed() * TERRAIN_LOOK : 0.0;
		double[][] pts = new double[n][];
		int k = 0;
		for (int i = 0; i < n; i++) {
			if (mode[i] == CoreTargets.FOOT_LOST) {
				continue;
			}
			double[] w = s.toWorld(home(i));
			double x = w[0] + lx, z = w[2] + lz;
			double top = g.top((int) Math.floor(x), (int) Math.floor(z));
			// A narrow trench does not change the body reference plane. Only the
			// attitude estimator bridges the two banks; contacts still need real ground.
			if (manual && lgF==null && surfN[1]>0.9 && dll>0.1 && travelSpeed()>0.5 && Double.isFinite(top)) {
				// Keep the attitude stable across a narrow ridge. Feet and belly see its real height.
				double ex=dwl[0]/dll, ez=dwl[2]/dll;
				double prev=g.top((int)Math.floor(x-ex),(int)Math.floor(z-ez));
				double next=g.top((int)Math.floor(x+ex),(int)Math.floor(z+ez));
				if (isolated(top,prev,next)) top=(prev+next)*0.5;
			}
			if (Double.isFinite(top) && top < s.p[1]-h0-STEP_MAX && dll > 0.1) {
				double ex = dwl[0]/dll, ez = dwl[2]/dll;
				double before = g.top((int)Math.floor(x-ex), (int)Math.floor(z-ez));
				double after = g.top((int)Math.floor(x+ex), (int)Math.floor(z+ez));
				if (Math.min(before,after) > top+STEP_MAX && Math.abs(before-after)<=1) top=(before+after)*0.5;
			}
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
		grade=Math.hypot(a,b);
		double yRef = c0 + h0 + crouch - (jump==JUMP_NONE || s50 && stalkerGait && jump==JUMP_LAND ? squat : 0);
		if (stride != null) {
			stride.suspension(tickNow, march(s) ? smooth(travelSpeed() / 1.1) : 0);
			yRef += stride.heave;
		}
        if(profile!=null && !lying && jump==JUMP_NONE){
            double bob=.06*profile.style[GaitProfile.BOB]*Math.sin(phase*4*Math.PI)*Math.min(1,travelSpeed());
            yRef+=h0*(.55*(profile.style[GaitProfile.HEIGHT]-1)+bob);
        }
		if (lying) {
			yRef = c0 + bellyHeight(s);
		} else if (jump == JUMP_NONE) {
			if (manual && lgF==null && surfN[1]>0.9 && dll>0.1 && travelSpeed()>0.5 && crouch>=0) {
				// Probe between the leg lanes too. Only ask for clearance over low steps,
				// before applying the stance reach cap; never chase a building roof.
				double belly=bellyHeight(s), ahead=Math.min(4,1+travelSpeed()*0.32);
				for (double d=0;d<=ahead;d+=0.75) {
					double x=d*dwl[0]/dll, z=d*dwl[2]/dll;
					double y=g.top((int)Math.floor(s.p[0]+x),(int)Math.floor(s.p[2]+z));
					if (Double.isFinite(y) && y-c0<=STEP_MAX)
						yRef=Math.max(yRef,Math.min(c0+h0+0.85,y+belly+0.24));
				}
			}
			// no higher than every planted foot is still in reach of its hip
			for (int i = 0; i < n; i++) {
				if (mode[i] != CoreTargets.FOOT_PLANTED) {
					continue;
				}
				double[] hw = s.toWorld(legs[i].hip);
				double dxz = Math.hypot(hw[0] - anchor[i][0], hw[2] - anchor[i][2]), r = REACH_KEEP * legs[i].reachMax;
				// A foot already beyond full extension cannot push the body down.
				// At running speed keep the stroke guard through the brief flight between steps.
				if (dxz < r && (Math.abs(vCmd) > FAST * 2 || Math.hypot(dxz, hw[1] - anchor[i][1]) <= legs[i].reachMax + CoreLeg.REACH_TOL)) {
					yRef = Math.min(yRef, anchor[i][1] + Math.sqrt(r * r - dxz * dxz) - (hw[1] - s.p[1]));
				}
			}
		}
		double fa = Math.max(-0.5, Math.min(0.5, a)) * TILT_FOLLOW, fb = Math.max(-0.5, Math.min(0.5, b)) * TILT_FOLLOW;
		double[] dw = s.dirToWorld(dirB);
		double dl = Math.hypot(dw[0], dw[2]);
		// U10 lean (as an animal's body leads its legs): the up tilts toward the commanded acceleration - the ramp's along the
		// walk, the turn's centripetal (yaw rate x velocity) - by LEAN of a / g, at most 0.15 (8.5 deg)
		double dux = dl > 0 ? dw[0] / dl : 0.0, duz = dl > 0 ? dw[2] / dl : 0.0, wy = -wCmd;
		double gx = dux * aCmd + wy * duz * vCmd, gz = duz * aCmd - wy * dux * vCmd;
		gx-=duz*sideAccel+wy*dux*sideCmd;
		gz+=dux*sideAccel-wy*duz*sideCmd;
		double qx = LEAN * gx / CoreHull.G, qz = LEAN * gz / CoreHull.G, ql = Math.hypot(qx, qz);
		if (ql > 0.15) {
			qx *= 0.15 / ql;
			qz *= 0.15 / ql;
		}
		if (jump != JUMP_NONE || lying) {
			qx = qz = 0.0;
		}
		double ex = -fa + qx, ez = -fb + qz;
		if (stride != null) {
			ex += dux * stride.pitch - duz * stride.roll;
			ez += duz * stride.pitch + dux * stride.roll;
		}
		if (s50 && stalkerGait && jump==JUMP_NONE && !lying && pitchDeg!=0) {
			double forward=Math.tan(Math.toRadians(-pitchDeg));
			boolean takeoff=charged>0 && Math.abs(Math.hypot(chargeX,chargeZ)-1)<.01;
			ex+=(takeoff ? chargeX : dux)*forward;
			ez+=(takeoff ? chargeZ : duz)*forward;
		}
		double nl = Math.sqrt(ex * ex + 1.0 + ez * ez);
		if(profile!=null && jump==JUMP_NONE && !lying){
            double pitchBias=Math.tan(Math.toRadians(profile.style[GaitProfile.PITCH]));
            ex+=dux*pitchBias;
            ez+=duz*pitchBias;
            nl=Math.sqrt(1+ex*ex+ez*ez);
        }
        double[] up = {ex / nl, 1.0 / nl, ez / nl};
		// the stroke limit (hexapod walkers since Walknet: the body goes no faster than the legs can follow): no planted foot
		// runs past its PEP before its lift - a lift held back (a neighbour not down yet) holds the hull back with it
		double vt = brakeAccel>0 ? 0 : vCmd;
		if (brakeAccel==0 && Math.abs(vCmd) > 0.05 && jump == JUMP_NONE && !lying) {
			double cap = Math.abs(vCmd), sign = Math.signum(vCmd);
			for (int i = 0; i < n; i++) {
				if (mode[i] != CoreTargets.FOOT_PLANTED || lgF != null || surfN[1]<0.9) {
					continue;
				}
				double[] fbb = s.toBody(anchor[i]), hm = home(i);
				double along = (fbb[0] - hm[0]) * dirB[0] + (fbb[2] - hm[2]) * dirB[2];
				double left = halfRange[i] + sign * along + STROKE_SLACK;
				cap = Math.min(cap, Math.max(0.0, left) / Math.max(DT, untilLift(i)));
			}
			vt = sign * cap;
		}
		double vsTarget=brakeAccel>0 || lying ? 0 : sideCmd;
		if(Math.abs(vsTarget)>.05 && jump==JUMP_NONE && lgF==null && surfN[1]>.9){
            double sign=Math.signum(vsTarget), cap=Math.abs(vsTarget);
            for(int i=0;i<n;i++){
                if(mode[i]!=CoreTargets.FOOT_PLANTED || anchor[i]==null) continue;
                double[] at=s.toBody(anchor[i]), rest=home(i);
                double left=(at[2]-rest[2])*dirB[0]-(at[0]-rest[0])*dirB[2];
                double reserve=Math.max(.6,Math.min(2.6,legs[i].length*.28))+sign*left+STROKE_SLACK;
                cap=Math.min(cap,Math.max(0,reserve)/Math.max(DT,untilLift(i)));
            }
            vsTarget=sign*cap;
        }
        if(profile!=null && jump==JUMP_NONE){
            double adaptationScale=1-(1-style(GaitProfile.ADAPT,1))*Math.min(.75,Math.abs(grade));
            vt*=adaptationScale; vsTarget*=adaptationScale;
        }
        double[] vT = {dux*vt-duz*vsTarget,0,duz*vt+dux*vsTarget};
        if(!lying && jump==JUMP_NONE && lgF==null && surfN[1]>.9){
            for(int i=0;i<n;i++){
                if(orders.active[i]){vT[0]*=.15;vT[2]*=.15;break;}
                if(orders.goal[i]==null || !"等待支撑".equals(orders.reason[i]))continue;
                double x=0,z=0; int supports=0;
                for(int j=0;j<n;j++)if(j!=i && mode[j]==CoreTargets.FOOT_PLANTED && anchor[j]!=null){
                    x+=anchor[j][0];z+=anchor[j][2];supports++;
                }
                if(supports>=3){
                    double dx=x/supports-s.p[0],dz=z/supports-s.p[2];
                    double gain=.42/Math.max(.42,Math.hypot(dx,dz));
                    vT[0]=dx*gain;vT[2]=dz*gain;
                }
                break;
            }
        }
        if(damaged() && !lying && jump==JUMP_NONE && lgF==null && surfN[1]>.9){
            double cx=0,cz=0; int feet=0;
            for(int j=0;j<n;j++)if(mode[j]==CoreTargets.FOOT_PLANTED && !pending[j] && anchor[j]!=null){
                cx+=anchor[j][0];cz+=anchor[j][2];feet++;
            }
            if(feet>=2){
                double dx=cx/feet-s.p[0], dz=cz/feet-s.p[2];
                double len=Math.hypot(dx,dz);
                if(len>.2 && supportMargin(s,-1,-1)<SUPPORT_SLOW){
                    double gain=Math.min(.48/len,.5);
                    vT[0]+=gain*dx;vT[2]+=gain*dz;
                }
            }
        }
		// Feed forward the bounded vertical component of actual travel. Damping against zero vertical
		// speed otherwise costs 0.4 blocks of clearance per m/s of climb.
		if (jump == JUMP_NONE && !lying && lgF == null && surfN[1] > 0.9) {
			vT[1] = Math.min(3.0, Math.max(-1.5, a * s.v[0] + b * s.v[2]));
		}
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
		// LIMB-9 (U13): on a wall / ceiling, or going round a corner onto one, the hull keeps to that surface (#surface): its
		// up, its height along the up, its velocity within it; no lean and no heading hold there
		double[] hN = null;
		double hD = 0.0;
		wallW = 0.0;
        boolean stationed=s50 && jump==JUMP_NONE && !lying && lgF==null && surfN[1]<.2
                && travelSpeed()<.01 && Math.abs(wCmd)<.01;
        if(!stationed)gripHold=null;
		if (jump == JUMP_NONE && !lying) {
			double[] fw = s.dirToWorld(dirB);
			double sg = vCmd < 0 ? -1.0 : 1.0;
			double[] sf = surface(s, g, new double[] {fw[0] * sg, fw[1] * sg, fw[2] * sg});
			if (sf != null) {
				up = new double[] {sf[0], sf[1], sf[2]};
				hN = up;
				hD = sf[3];
				wallW = Math.max(0.0, Math.min(1.0, 1.0 - up[1]));
				// the heading held within the surface (as on the ground): a reference walk direction in it, turned by the
				// command about its up, carried round a corner by projecting it onto the new surface each tick
				double[] fd = s.dirToWorld(dirB);
				double fdn = dot(fd, up);
				fd = new double[] {fd[0] - fdn * up[0], fd[1] - fdn * up[1], fd[2] - fdn * up[2]};
				double fdl = Math.sqrt(dot(fd, fd));
				double he = 0.0;
				if (fdl > 1.0e-6) {
					for (int c = 0; c < 3; c++) {
						fd[c] /= fdl;
					}
					if (surfHead != null) {
						double ang = -wCmd * tickDt, ca = Math.cos(ang), sa = Math.sin(ang);
						double[] kx = cross(up, surfHead);
						double kd = dot(up, surfHead);
						double[] r = new double[3];
						for (int c = 0; c < 3; c++) {
							r[c] = surfHead[c] * ca + kx[c] * sa + up[c] * kd * (1.0 - ca);
						}
						double rn = dot(r, up);
						r = new double[] {r[0] - rn * up[0], r[1] - rn * up[1], r[2] - rn * up[2]};
						double rl = Math.sqrt(dot(r, r));
						surfHead = rl > 1.0e-6 ? new double[] {r[0] / rl, r[1] / rl, r[2] / rl} : null;
					}
					if (surfHead == null) {
						surfHead = fd.clone();
					}
					he = Math.atan2(dot(cross(fd, surfHead), up), dot(fd, surfHead));
					if (Math.abs(he) > 0.5) {
						surfHead = fd.clone();   // knocked far round: hold the new heading
						he = 0.0;
					}
				}
				headErr = he * K_HEAD_ON / K_HEAD;   // held harder than on the ground: gravity turns a hull on a wall
				headRef = Double.NaN;
				double fn = fw[0] * up[0] + fw[1] * up[1] + fw[2] * up[2];
				double[] ft = {fw[0] - fn * up[0], fw[1] - fn * up[1], fw[2] - fn * up[2]};
				double fl = Math.sqrt(ft[0] * ft[0] + ft[1] * ft[1] + ft[2] * ft[2]);
				vT = fl > 1.0e-6 ? new double[] {ft[0] / fl * vt, ft[1] / fl * vt, ft[2] / fl * vt} : new double[3];
                if(stationed && lgF==null && up[1]<.2)holdTangent(s,up,vT);
				// the reach limit (as the stroke limit, for a hull turning round a ledge or moving off its feet across the
				// walk): no planted foot is left past its reach before its lift
				double vs = Math.sqrt(dot(vT, vT));
				if (vs>0.9) {
					for (int j=0;j<3;j++) vT[j]*=0.9/vs;
					vs=0.9;
				}
				if (vs > 1.0e-6) {
					double kcap = 1.0;
					for (int i = 0; i < n; i++) {
						if (mode[i] != CoreTargets.FOOT_PLANTED || anchor[i] == null) {
							continue;
						}
						double[] hw = s.toWorld(legs[i].hip);
						double[] d = {hw[0] - anchor[i][0], hw[1] - anchor[i][1], hw[2] - anchor[i][2]};
						double dd = Math.sqrt(dot(d, d));
						double away = dd > 1.0e-6 ? dot(d, vT) / (dd * vs) : 0.0;
						if (away <= 0.0 || dd > legs[i].reachMax) {   // a foot out of reach already holds nothing: it steps anew
							continue;
						}
						double left = REACH_KEEP * legs[i].reachMax - dd;
						kcap = Math.min(kcap, Math.max(0.0, left) / (away * vs * Math.max(DT, untilLift(i))));
					}
					for (int c = 0; c < 3; c++) {
						vT[c] *= kcap;
					}
				}
			}
		} else {
			lgF = null;
		}
		if (hN == null) {
			surfHead = null;
		}
		CoreTargets out = new CoreTargets(m, yRef, up, vT, -wCmd + K_HEAD * headErr, vTakeoff, landMin, foot, anc, hips, reach, ready, gr, tol, liftAt, readyAt);
		if (m == CoreTargets.AIR) out.flight = flight;
		out.compress=jump==JUMP_CROUCH || s50 && stalkerGait && !lying && (jump==JUMP_NONE && charged>0
				|| jump==JUMP_LAND && tickNow-jumpT<.25);
		out.brakeAccel=brakeAccel;
		out.dash=dash;
		out.crossSlope=Math.abs(a*duz-b*dux)>0.1;
        out.limp=impaired() && !lying;
		out.normal = new double[n][];
		out.surf = new double[n][];
		for (int i = 0; i < n; i++) {
			out.normal[i] = nrmA[i] == null ? null : nrmA[i].clone();
			boolean walkStep = jump == JUMP_NONE && readyN[i] != null && readyN[i][1] <= 0.9 && to[i] != null
					&& (mode[i] == CoreTargets.FOOT_SWING || mode[i] == CoreTargets.FOOT_READY || mode[i] == CoreTargets.FOOT_PLANTED && pending[i]);
			if (walkStep) {
				double fr = legs[i].footR;
				double[] nn = readyN[i];
				out.surf[i] = new double[] {to[i][0] - nn[0] * fr, to[i][1] - nn[1] * fr, to[i][2] - nn[2] * fr, nn[0], nn[1], nn[2]};
			}
		}
		out.hN = hN;
		out.hD = hD;
		out.right = falling;
		// U15: turned over quickly high in the air, rolled over slowly near the ground
		double gtop = g.top((int) Math.floor(s.p[0]), (int) Math.floor(s.p[2]));
		out.rightRate = Double.isFinite(gtop) && s.p[1] - gtop > h0 + 1.5 ? RIGHT_FAST : CoreHull.RIGHT_SLOW;
		return out;
	}

	/** How long until planted foot {@code i} lifts (s; +inf: the gait clock stopped). */
	private double untilLift(int i) {
		if (pending[i]) {
			return t0[i] - tickNow;
		} else if (owed[group[i]]) {
			return DT;
		} else if (Double.isFinite(period)) {
			double off = 0.5 * group[i];
			return (off - phase - Math.floor(off - phase)) * period;
		}
		return Double.POSITIVE_INFINITY;
	}

	// ---- LIMB-9: surfaces and ledges ---------------------------------------------------------------------------------

	/** LIMB-9: the surface the hull walks on - its normal (world up: the ground, as before) and offset (normal · x on it). */
	private double[] surfN = CoreForces.UP.clone();
    private double[] gripHold;
    private void holdTangent(CoreState s,double[] up,double[] v){
        int planted=0;
        for(int i=0;i<n;i++)if(mode[i]==CoreTargets.FOOT_PLANTED && nrmA[i]!=null && dot(nrmA[i],up)>.97)planted++;
        if(planted<3){gripHold=null;return;}
        if(gripHold==null)gripHold=s.p.clone();
        // The normal spring controls stand-off. Correct only slow slip parallel to the contact plane.
        double offset=dot(gripHold,up)-dot(s.p,up);
        for(int i=0;i<3;i++)
            v[i]=Math.max(-.35,Math.min(.35,1.4*(gripHold[i]-s.p[i]-offset*up[i])));
    }
	private double surfC;
	/**
	 * LIMB-9: the ledge being gone round (null: none) - a floor (normal, offset), a face across it (normal, offset; block
	 * faces: at right angles) standing {@link #lgH} over the floor with a top beyond (the floor's normal), the rolling
	 * radius of the closing.
	 */
	private double[] lgF, lgT;
	private double lgCF, lgCT, lgH, lgR;
	/** LIMB-9: the walk direction held on a wall / ceiling (world unit, in the surface; null: on the ground), the tick's length (s). */
	private double[] surfHead;
	private double tickDt = DT;
	/** LIMB-9: the hull's up from the ledge's floor normal (rad; NaN: no ledge; bench / logs). */
	public double cornerTh = Double.NaN;
	/** A face further than this over its floor counts as endless (blocks). */
	static final double LEDGE_MAX = 48.0;

	/** The surface's normal the hull walks on (world; up: the ground). */
	public double[] surfaceNormal() {
		return surfN.clone();
	}

	/**
	 * LIMB-9 (U13): the hull's up and its height along it {up x, y, z, height} on a wall or ceiling or round a ledge; null on
	 * the ground (#targets as before). The reference surface is the offset by h0 of the terrain closed by a ball of radius
	 * R (morphological closing: concave corners filled with a fillet of radius R, convex ones kept): the centre of mass keeps
	 * h0 from it, R - h0 from the nearest centre of a ball of radius R clear of the blocks, its up toward that centre - on the
	 * flat h0 over it, round a concave corner on an arc R - h0 from the fillet's centre (the hull's nose clears the wall, its
	 * tail the floor: #filletRadius), round a convex one on an arc h0 from the edge, one continuous path over a ledge as low
	 * as the walker is long. A ledge starts at a face across the walk taller than {@link #STEP_MAX} (floor to wall, wall to
	 * ceiling) or where the surface ends ahead (wall top: its face the surface, its floor the plateau beyond). {@code fw}:
	 * the walk direction (world unit).
	 */
	private double[] surface(CoreState s, CoreGround g, double[] fw) {
		double[] p = s.p;
		double sc = 0.0, ground = 0.0;
		int ks = 0, kp = 0;
		for (int i = 0; i < n; i++) {
			if (mode[i] != CoreTargets.FOOT_PLANTED || nrmA[i] == null || anchor[i] == null) {
				continue;
			}
			double fr = legs[i].footR;
			ground += anchor[i][1] - fr;
			kp++;
			if (dot(nrmA[i], surfN) > 0.9) {
				sc += dot(anchor[i], surfN) - fr;
				ks++;
			}
		}
		boolean onGround = surfN[1] > 0.9;
		if (lgF == null && !onGround) {
			if (ks > 0) {
				surfC = sc / ks;
			} else if (kp > 0) {
				surfN = CoreForces.UP.clone();   // no foot on it any more (fallen off): the ground
				onGround = true;
			}
		}
		if (lgF == null) {
			double fn = dot(fw, surfN);
			double[] f = {fw[0] - fn * surfN[0], fw[1] - fn * surfN[1], fw[2] - fn * surfN[2]};
			double fl = Math.sqrt(dot(f, f));
			if (fl > 0.3 && Math.abs(vCmd) > 0.05) {
				for (int c = 0; c < 3; c++) {
					f[c] /= fl;
				}
				double r = filletRadius(s.comB);
				double cFrom = onGround ? (kp > 0 ? ground / kp : p[1] - h0) : surfC;
				// a face across the walk - from the centre of mass, and low over the surface: floor to wall, wall to ceiling
				for (int ray = 0; ray < 2 && lgF == null; ray++) {
					double lift = ray == 0 ? 0.0 : -(h0 - 0.5);
					double[] o = {p[0] + surfN[0] * lift, p[1] + surfN[1] * lift, p[2] + surfN[2] * lift};
					double[] hit = g.cast(o, f, r + 1.0);
					if (hit == null || hit[6] <= 0.0) {
						continue;
					}
					double[] nh = {hit[3], hit[4], hit[5]};
					if (Math.abs(dot(nh, surfN)) > 0.1 || dot(nh, f) > -0.5) {
						continue;
					}
					double[] fh = faceHeight(g, hit, nh, surfN);
					if (fh[0] <= STEP_MAX) {
						continue;   // a step (a stair's riser): walked up as on the ground
					}
					ledge(surfN, cFrom, nh, dot(nh, hit), fh[1] - cFrom, r);
				}
				// the surface ends a block ahead (a wall's top): its face the surface, its floor the face beyond, far below
				if (lgF == null && !onGround) {
					double[] a = {p[0] + f[0], p[1] + f[1], p[2] + f[2]};
					if (g.cast(a, neg(surfN), h0 + 1.5) == null) {
						double[] b = {a[0] - surfN[0] * (h0 + 0.5), a[1] - surfN[1] * (h0 + 0.5), a[2] - surfN[2] * (h0 + 0.5)};
						double[] hit = g.cast(b, neg(f), 4.0);
						if (hit != null && hit[6] > 0.0) {
							double[] nh = {hit[3], hit[4], hit[5]};
							if (Math.abs(dot(nh, surfN)) < 0.1 && dot(nh, f) > 0.3) {
								double deep = 2.0 * r + 4.0;
								ledge(nh, dot(nh, hit) - deep, surfN.clone(), surfC, deep, r);
							}
						}
					}
				}
			}
		}
		if (lgF != null) {
			double u = dot(lgT, p) - lgCT, v = dot(lgF, p) - lgCF;
			double[] c = nearestFree(u, v, lgH, lgR);
			double du = c[0] - u, dv = c[1] - v, dl = Math.hypot(du, dv);
			double[] up = new double[3];
			for (int k = 0; k < 3; k++) {
				up[k] = dl > 1.0e-6 ? (lgT[k] * du + lgF[k] * dv) / dl : lgF[k];
			}
			// on the face, away from both arcs, the hull crouches to the wall (#hOn); back to h0 over the last two blocks to either
			double hh = h0;
			if ((int) c[2] == FREE_FACE) {
				hh = h0 - (h0 - hOn()) * smooth((v - lgR) / 2.0);
			} else if ((int)c[2] == FREE_EDGE || (int)c[2] == FREE_TOP) {
				hh = hOn() + (h0-hOn()) * smooth((1.0-u/h0)*0.5);
			}
			if (n<=4 && lgF[1]>0.9 && v>lgH-3 && u>0)
				hh -= Math.min(1.25,hh*0.4)*smooth((v-lgH+3)/2)*smooth(u/2);
			double hD = dot(up, p) + dl - (lgR - hh);
			cornerTh = Math.acos(Math.max(-1.0, Math.min(1.0, dot(up, lgF))));
			int region = (int) c[2];
			double[] nN = null;
			double nC = 0.0;
			if (region == FREE_TOP && u < -0.5) {
				nN = lgF;
				nC = lgCF + lgH;   // over the edge: on the top
			} else if (region == FREE_FACE && lgH - v > lgR + 2.0) {
				nN = lgT;
				nC = lgCT;   // up the face, its top far off: on it
			} else if (region == FREE_FLOOR && u > lgR + 1.5 || region == FREE_IN) {
				nN = lgF;
				nC = lgCF;   // backed away from it, or off it altogether
			}
			if (nN != null) {
				surfN = nN.clone();
				surfC = nC;
				lgF = null;
				cornerTh = Double.NaN;
				if (surfN[1] > 0.9) {
					return null;
				}
				return new double[] {surfN[0], surfN[1], surfN[2], surfC + hOn()};
			}
			return new double[] {up[0], up[1], up[2], hD};
		}
		if (surfN[1] > 0.9) {
			return null;
		}
		return new double[] {surfN[0], surfN[1], surfN[2], surfC + hOn()};
	}

	/**
	 * LIMB-9: the hull's height on a wall or ceiling: crouched as for a jump (a pose the legs reach), the centre of mass
	 * nearer the surface - the weight's lever peeling the upper feet off is that height (climbing robots hug the wall).
	 */
	double hOn() {
		return h0 - crouchDepth;
	}

	private void ledge(double[] nF, double cF, double[] nT, double cT, double hgt, double r) {
		lgF = nF.clone();
		lgCF = cF;
		lgT = nT.clone();
		lgCT = cT;
		lgH = hgt;
		lgR = r;
	}

	/** Which part of the free ball centres' boundary the nearest one is on (#nearestFree). */
	static final int FREE_IN = 0, FREE_FLOOR = 1, FREE_CORNER = 2, FREE_FACE = 3, FREE_EDGE = 4, FREE_TOP = 5;

	/**
	 * In a ledge's section - u out from its face, v up from its floor, the block {u ≤ 0, v ≤ h} on the floor {v ≤ 0} - the
	 * nearest point to (u, v) at least {@code r} from both (a ball of radius r there is clear): {cu, cv, part}. Pure.
	 */
	static double[] nearestFree(double u, double v, double h, double r) {
		if (free(u, v, h, r)) {
			return new double[] {u, v, FREE_IN};
		}
		double[][] cand = new double[6][];
		cand[0] = new double[] {u, r, FREE_FLOOR};
		cand[1] = new double[] {r, Math.max(r, Math.min(h, v)), FREE_FACE};
		double phi = Math.atan2(v - h, u);
		phi = Math.max(0.0, Math.min(0.5 * Math.PI, phi));
		cand[2] = new double[] {r * Math.cos(phi), h + r * Math.sin(phi), FREE_EDGE};
		cand[3] = new double[] {Math.min(u, 0.0), h + r, FREE_TOP};
		cand[4] = new double[] {r, r, FREE_CORNER};
		cand[5] = h < r ? new double[] {Math.sqrt(Math.max(0.0, r * r - (r - h) * (r - h))), r, FREE_CORNER} : null;
		double[] best = null;
		double bd = Double.POSITIVE_INFINITY;
		for (double[] c : cand) {
			if (c == null || !free(c[0], c[1], h, r)) {
				continue;
			}
			double d = Math.hypot(c[0] - u, c[1] - v);
			if (d < bd) {
				bd = d;
				best = c;
			}
		}
		return best != null ? best : new double[] {r, h + r, FREE_TOP};
	}

	/** Whether (u, v) of a ledge's section is at least r from its floor and its block. */
	static boolean free(double u, double v, double h, double r) {
		double tol = 1.0e-7;
		if (v < r - tol) {
			return false;
		}
		double d2;
		if (u <= 0.0) {
			return v - h >= r - tol;
		} else if (v <= h) {
			return u >= r - tol;
		} else {
			d2 = u * u + (v - h) * (v - h);
			return d2 >= (r - tol) * (r - tol);
		}
	}

	/**
	 * The face hit at {@code hit} (normal {@code nh}) across a surface of normal {@code nF}: {its exposed height - from the
	 * surface in front of it up to its top -, its top's offset along nF}; a face more than {@link #LEDGE_MAX} tall: endless.
	 */
	private static double[] faceHeight(CoreGround g, double[] hit, double[] nh, double[] nF) {
		double cx = hit[0] - nh[0] * 0.5, cy = hit[1] - nh[1] * 0.5, cz = hit[2] - nh[2] * 0.5;
		double fx = hit[0] + nh[0] * 0.5, fy = hit[1] + nh[1] * 0.5, fz = hit[2] + nh[2] * 0.5;
		double base = Math.floor(cx * nF[0] + cy * nF[1] + cz * nF[2]);
		double top = Double.POSITIVE_INFINITY, front = Double.NEGATIVE_INFINITY;
		for (int k = 1; k <= LEDGE_MAX; k++) {
			if (!g.solid((int) Math.floor(cx + nF[0] * k), (int) Math.floor(cy + nF[1] * k), (int) Math.floor(cz + nF[2] * k))) {
				top = base + k;
				break;
			}
		}
		for (int k = 1; k <= LEDGE_MAX; k++) {
			if (g.solid((int) Math.floor(fx - nF[0] * k), (int) Math.floor(fy - nF[1] * k), (int) Math.floor(fz - nF[2] * k))) {
				front = base + 1 - k;
				break;
			}
		}
		if (!Double.isFinite(top)) {
			return new double[] {1.0e9, 1.0e9};
		}
		return new double[] {Double.isFinite(front) ? top - front : 1.0e9, top};
	}

	/** Clearance kept round a concave corner between the hull and either surface (blocks). */
	public static final double CORNER_GAP = 0.5;

	/**
	 * The concave corner's fillet radius R: the hull - reaching {@code a} from the centre of mass along the walk (its boxes,
	 * else the hips) and {@code b} below it - turned by θ with its centre of mass on the arc (R - h0 from the fillet's
	 * centre) keeps its nose off the wall ahead, R - a cos θ - (R - h0 + b) sin θ ≥ gap for every θ (and its tail off the
	 * floor behind, the same by symmetry): R - sqrt(a² + (R - h0 + b)²) ≥ gap, R ≥ (a² + (h0 - b)² - gap²) / (2 (h0 - b - gap)).
	 */
	private double filletRadius(double[] comB) {
		double a = rFar, b = 0.0;
		if (hullBoxes != null) {
			for (double[] bx : hullBoxes) {
				for (int c = 0; c < 8; c++) {
					double x = (c & 1) == 0 ? bx[0] : bx[3], z = (c & 4) == 0 ? bx[2] : bx[5];
					a = Math.max(a, Math.abs((x - comB[0]) * dirB[0] + (z - comB[2]) * dirB[2]));
				}
				b = Math.max(b, comB[1] - bx[1]);
			}
		}
		double k = h0 - b - CORNER_GAP;
		if (k < 0.2) {
			return a + h0;
		}
		return Math.max(h0 + CORNER_GAP, (a * a + (h0 - b) * (h0 - b) - CORNER_GAP * CORNER_GAP) / (2.0 * k));
	}

	private static double dot(double[] a, double[] b) {
		return a[0] * b[0] + a[1] * b[1] + a[2] * b[2];
	}

	private static double[] cross(double[] a, double[] b) {
		return new double[] {a[1] * b[2] - a[2] * b[1], a[2] * b[0] - a[0] * b[2], a[0] * b[1] - a[1] * b[0]};
	}

	private static double[] neg(double[] a) {
		return new double[] {-a[0], -a[1], -a[2]};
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
