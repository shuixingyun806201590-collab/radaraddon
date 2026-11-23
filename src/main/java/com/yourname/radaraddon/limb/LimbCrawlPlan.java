package com.yourname.radaraddon.limb;

/**
 * LIMB-12 (user 11-19 「vs实体上只有很多个这个机械触手 假如说是一个3x3x3的正方体 6个面都有一个触手 他能自己适应找到平衡感 比如说5个爪子
 * 抓地 最稳的平衡 也能3个爪子抓地三角形平衡 假如有天花板或者两侧有墙或者山 就能让另外的触手去抓住山体或者天花板移动 同时如果有空闲的触手
 * 的话也能进行攻击或者其他指令 …… 让他去准星处 而不是wasd操控」): a hull that crawls on its tentacles - the plan, pure (no game
 * types; the offline simulation runs it exactly as the game does).
 * <p>
 * Each tick, from where the hull is and each arm's state, the plan moves the hull's <i>target</i> (its centre, toward the
 * goal at {@link #SPEED}, kept {@link #HOVER} over the ground, climbing what is ahead) and decides the arms: a gripping arm
 * pulls its base toward where the target pose puts it ({@link #baseTarget}; the physics: LimbTentacleAnchor GRIP); one arm
 * at a time lets go when the hull has moved on from its hold and reaches for a new one ahead - only while at least
 * {@link #MIN_GRIPS} stay (a tripod) and the hull's centre stays over the ground holds left (or a wall / ceiling hold, which
 * can pull, is among them). At most {@link #MAX_CRAWL} arms take part (five: the steadiest); the others are left free for
 * other orders. Top-level class.
 */
public final class LimbCrawlPlan {
	/** Grips the hull needs to move: a tripod. */
	public static final int MIN_GRIPS = 3;
	/** Arms taking part at most (the rest stay free for other orders). */
	public static final int MAX_CRAWL = 5;
	/** The hull's target speed (blocks/s); how near the goal counts as there (blocks). */
	public static final double SPEED = 1.5, ARRIVE = 1.5;
	/**
	 * A new hold within REACH_USE of an arm's reach from its base now and from where it will be LOOK_AHEAD seconds on; a
	 * gripping arm steps once the target pose would stretch it past STEP_AT of its reach; the target waits while any hold
	 * would pass FOLLOW_MAX.
	 */
	public static final double REACH_USE = 0.8, STEP_AT = 0.72, FOLLOW_MAX = 0.9, LOOK_AHEAD = 1.0;
	/** A gripping arm steps once its hold is this much of its reach from its ideal point (the gait's stride). */
	public static final double STEP_DEV = 0.4;
	/**
	 * A step's new hold at least MIN_GAIN nearer the ideal point than the old (blocks); an arm with none better is not looked
	 * at again for NO_BETTER_TICKS.
	 */
	public static final double MIN_GAIN = 1.0;
	/** The target goes on level only while the hull is no more than this far below it (blocks; held, it sags about 0.12). */
	public static final double LAG_UP = 0.35;
	public static final int NO_BETTER_TICKS = 10;
	/** The hull's bottom this far over the ground under it (blocks); holds at least SPREAD apart (blocks). */
	public static final double HOVER = 1.0, SPREAD = 1.5;
	/** The centre of mass at least this far inside the ground holds' polygon (blocks) when only ground holds are left. */
	public static final double MARGIN = 0.25;
	/** A reaching arm gives up after this many ticks; arms are re-checked at most this often for a new hold (ticks). */
	public static final int REACH_TICKS = 140;
	/**
	 * A hold at least NEAR_USE of the reach from its base (real client run 3: the bottom arm, its base on the ground, took a
	 * hold 0.7 from it - folding back on itself, it never got there) and at most REACH_NOW of it from the base now; one
	 * missed is not picked again within MISS_AWAY (blocks).
	 */
	public static final double NEAR_USE = 0.3, REACH_NOW = 0.95, MISS_AWAY = 1.0;

	/** An arm's state. BUSY: doing something else (an order): not the plan's. */
	public static final int FREE = 0, REACHING = 1, GRIPPING = 2, BUSY = 3, SPARE = 4;
	/** Why the hull does not move (lang keys under message.radaraddon.limb_crawl.): none, too few arms, blocked, no holds. */
	public static final String OK = "", FEW_ARMS = "few_arms", BLOCKED = "blocked", NO_HOLDS = "no_holds";

	private final LimbCrawlArm[] arms;
	/** The hull's half height (world up) and half width (blocks): the hover and the climb look by them. */
	private final double halfH, halfW;
	/** The target pose: centre (world), turn (row-major world <- hull), held from the start. */
	private final double[] target, turn;
	private double[] goal;
	private String why = OK;
	private boolean arrived;
	/** This tick the target could not move on because a hold could not follow; what held it (traces). */
	private boolean held;
	private String heldBy = "";
	/** The hull's turn this tick (world <- hull): where each arm's ideal hold is. */
	private double[] rot = {1, 0, 0, 0, 1, 0, 0, 0, 1};

	public LimbCrawlPlan(LimbCrawlArm[] arms, double[] com, double[] turn, double halfH, double halfW) {
		this.arms = arms;
		this.target = com.clone();
		this.turn = turn.clone();
		this.halfH = halfH;
		this.halfW = halfW;
		chooseSpares(com);
	}

	public LimbCrawlArm[] arms() {
		return arms;
	}

	/** The goal (world; null: none). */
	public double[] goal() {
		return goal == null ? null : goal.clone();
	}

	/**
	 * How far the centre {@code com} is inside the polygon of the ground holds under the hull (blocks; below 0: outside;
	 * infinite: hanging from a hold beside or over it; minus infinite: fewer than MIN_GRIPS) - the station's view.
	 */
	public double supportMargin(double[] com) {
		return margin(-1, com, false);
	}

	/** For traces: each arm's state, how much it needs a new hold, its stretch, its hold; the target; held up or not. */
	public String describe() {
		StringBuilder b = new StringBuilder(String.format(java.util.Locale.ROOT, "target %.2f %.2f %.2f held %s %s", target[0], target[1], target[2], held, heldBy));
		for (int i = 0; i < arms.length; i++) {
			LimbCrawlArm a = arms[i];
			b.append(String.format(java.util.Locale.ROOT, " | %d:%d t%d", i, a.state, a.ticks));
			if (a.hold != null) {
				b.append(String.format(java.util.Locale.ROOT, " need %.2f str %.2f off %.2f can %s hold %.1f %.1f %.1f", need(i),
						dist(baseTarget(i), a.hold) / a.reach, off(i, a.hold, a.normal), stableWithout(i, target), a.hold[0], a.hold[1], a.hold[2]));
			}
		}
		return b.toString();
	}

	public double[] target() {
		return target.clone();
	}

	public double halfH() {
		return halfH;
	}

	public double halfW() {
		return halfW;
	}

	/** Metres from the target to the goal (NaN: no goal). */
	public double left() {
		return goal == null ? Double.NaN : dist(goal, target);
	}

	/** Arm {@code i}'s claw came off its hold (the game: it slipped): free again, it reaches anew. */
	public void lost(int i) {
		if (arms[i].state == GRIPPING || arms[i].state == REACHING) {
			drop(arms[i]);
		}
	}

	public String why() {
		return why;
	}

	public boolean arrived() {
		return arrived;
	}

	/** Go to {@code at} (world; the hull's centre); null: stay. */
	public void go(double[] at) {
		goal = at == null ? null : at.clone();
		arrived = false;
	}

	/** Arms able to take part (not busy with an order). */
	public int usable() {
		int n = 0;
		for (LimbCrawlArm a : arms) {
			n += a.state != BUSY ? 1 : 0;
		}
		return n;
	}

	public int grips() {
		int n = 0;
		for (LimbCrawlArm a : arms) {
			n += a.state == GRIPPING ? 1 : 0;
		}
		return n;
	}

	/** Where the target pose puts arm {@code i}'s base (world). */
	public double[] baseTarget(int i) {
		return add(target, mul(turn, arms[i].rel));
	}

	/** Arm {@code i}'s base now (world), for the hull at {@code com} turned {@code rot}. */
	public static double[] base(LimbCrawlArm a, double[] com, double[] rot) {
		return add(com, mul(rot, a.rel));
	}

	/**
	 * The arms beyond MAX_CRAWL stay out (SPARE): the ones whose base is furthest along the hull's up (a cube's top arm), so
	 * the low ones walk. Called at the start and whenever an arm comes back from an order.
	 */
	private void chooseSpares(double[] com) {
		int free = 0;
		for (LimbCrawlArm a : arms) {
			if (a.state == SPARE) {
				a.state = FREE;
			}
			free += a.state != BUSY ? 1 : 0;
		}
		for (int spare = free - MAX_CRAWL; spare > 0; spare--) {
			LimbCrawlArm top = null;
			for (LimbCrawlArm a : arms) {
				if ((a.state == FREE) && (top == null || mul(turn, a.rel)[1] > mul(turn, top.rel)[1])) {
					top = a;
				}
			}
			if (top == null) {
				break;
			}
			top.state = SPARE;
		}
	}

	/**
	 * A spare lower on the hull than an arm in the crawl (it came back from an order while the top one stood in for it -
	 * offline: the back arm, borrowed and given back, stayed out; nothing held behind the hull, the back side's last hold
	 * stretched to its end and could not go): the two swap once the higher one may let go.
	 */
	private void swapSpare(double[] com) {
		int spare = -1, top = -1;
		for (int i = 0; i < arms.length; i++) {
			if (arms[i].state == SPARE && (spare < 0 || up(i) < up(spare))) {
				spare = i;
			}
			if (arms[i].state == GRIPPING && (top < 0 || up(i) > up(top))) {
				top = i;
			}
		}
		if (spare >= 0 && top >= 0 && up(top) > up(spare) + 1.0e-6 && stableWithout(top, com)) {
			drop(arms[top]);
			arms[top].state = SPARE;
			arms[spare].state = FREE;
		}
	}

	/** How high arm {@code i}'s base is on the hull (along its up). */
	private double up(int i) {
		return mul(turn, arms[i].rel)[1];
	}

	/** An arm leaves for an order (BUSY) or comes back (FREE); the spares are chosen again. */
	public void busy(int i, boolean busy, double[] com) {
		LimbCrawlArm a = arms[i];
		if (busy) {
			a.state = BUSY;
			a.hold = null;
			a.normal = null;
		} else if (a.state == BUSY) {
			a.state = FREE;
		}
		chooseSpares(com);
	}

	/** Whether arm {@code i} may leave for an order now: free, spare, or gripping with enough holds left. */
	public boolean mayBorrow(int i, double[] com) {
		LimbCrawlArm a = arms[i];
		if (a.state == FREE || a.state == SPARE || a.state == REACHING) {
			return true;
		}
		return a.state == GRIPPING && stableWithout(i, com);
	}

	/**
	 * One tick ({@code dt} s) with the hull at {@code com} turned {@code rot} (world): arms whose hold is out of reach drop
	 * it; the target moves on; one gripping arm may let go; free arms reach for holds.
	 */
	public void tick(double[] com, double[] rot, LimbCrawlProbe probe, double dt) {
		this.rot = rot.clone();
		for (int i = 0; i < arms.length; i++) {
			LimbCrawlArm a = arms[i];
			a.ticks++;
			if (a.sitOut > 0 && --a.sitOut == 0) {
				a.stalls = 0;
			}
			if ((a.state == GRIPPING || a.state == REACHING) && dist(base(a, com, rot), a.hold) > a.reach) {
				drop(a);   // torn away (or never got there): free again
			} else if (a.state == REACHING && a.ticks > REACH_TICKS) {
				a.missed = a.hold;   // never got there: another next time
				drop(a);
			}
		}
		int usable = usable() - spares();
		int grips = grips();
		why = OK;
		held = false;
		heldBy = "";
		// the target: on toward the goal while the holds can follow
		if (goal != null && !arrived) {
			if (usable < MIN_GRIPS + 1) {
				why = FEW_ARMS;   // a tripod and one to step at least
			} else if (grips >= MIN_GRIPS) {
				advance(com, probe, dt);
			}
		}
		heldTicks = held ? heldTicks + 1 : 0;
		sinceStep++;
		// a prop stays until the arm it was for has moved its hold (or given up), PROP_HOLD at most
		if (propArm >= 0 && (++propTicks > PROP_HOLD || arms[propStuck].hold == null || arms[propStuck].hold != propStuckHold
				|| arms[propArm].state == FREE)) {
			propArm = -1;
			propStuck = -1;
		}
		// one gripping arm moves its hold: of those whose hold has fallen furthest behind where it should be (need() past 1;
		// past a half while the target is held up) and that the rest can do without, the neediest that has a better hold to
		// go to - a stride nearer its ideal point (offline: one whose best hold was far from its ideal let go, took the same
		// hold and let go again every tick). Two looked at a tick at most (each look casts its rays). None: the weight shifts.
		if (!anyReaching()) {
			swapSpare(com);
		}
		if (!anyReaching() && grips > MIN_GRIPS - 1) {
			boolean moved = false;
			double floor = held ? 0.5 : 1.0;
			for (int look = 0; look < 2 && !moved; look++) {
				int worst = -1;
				double most = floor;
				for (int i = 0; i < arms.length; i++) {
					LimbCrawlArm a = arms[i];
					double s = a.state == GRIPPING && a.ticks >= 0 && i != propArm ? need(i) : 0.0;
					if (s > most && stableWithout(i, com)) {
						most = s;
						worst = i;
					}
				}
				if (worst < 0) {
					break;
				}
				LimbCrawlArm a = arms[worst];
				double[] h = pick(worst, com, rot, probe);
				// better: nearer its ideal point, or - stretched - nearer where its base is going (offline cliff: the back arm,
				// stretched up the cliff from the ground, found nothing "nearer its ideal" up in the air and held on)
				boolean nearer = h != null && off(worst, h, new double[] {h[3], h[4], h[5]}) < off(worst, a.hold, a.normal) - MIN_GAIN;
				boolean slacker = h != null && dist(ahead(worst), a.hold) > STEP_AT * a.reach
						&& dist(ahead(worst), h) < dist(ahead(worst), a.hold) - MIN_GAIN;
				if (nearer || slacker) {
					a.state = REACHING;
					sinceStep = 0;
					a.hold = new double[] {h[0], h[1], h[2]};
					a.normal = new double[] {h[3], h[4], h[5]};
					a.ticks = 0;
					moved = true;
				} else {
					a.ticks = -NO_BETTER_TICKS;   // nothing better now: not looked at again for a while (need() is skipped)
				}
			}
			if (!moved && held && !prop(com, rot, probe)) {
				shift(com, probe, dt);
			}
		}
		// free arms reach: all of them while under a tripod, else one at a time
		for (int i = 0; i < arms.length; i++) {
			LimbCrawlArm a = arms[i];
			if (a.state != FREE || (grips() >= MIN_GRIPS && anyReaching())) {
				continue;
			}
			double[] h = pick(i, com, rot, probe);
			if (h != null) {
				a.state = REACHING;
					sinceStep = 0;
				a.hold = new double[] {h[0], h[1], h[2]};
				a.normal = new double[] {h[3], h[4], h[5]};
				a.ticks = 0;
			} else if (grips() < MIN_GRIPS && goal != null) {
				why = NO_HOLDS;
			}
		}
	}

	/** Arm {@code i} got its claw shut on its hold (the game: the claw within reach of it). */
	public void gripped(int i) {
		LimbCrawlArm a = arms[i];
		if (a.state == REACHING) {
			a.state = GRIPPING;
			a.ticks = 0;
			a.missed = null;
			a.stalls = 0;
			a.bestMiss = Double.POSITIVE_INFINITY;
		}
	}

	/**
	 * LIMB-CRAWL-FIX (real client L 11-23: a reaching arm sat 1.66 off its hold, its IK stuck against the ground; the bottom
	 * arm under the hull held back by blocks for the whole REACH_TICKS - 7 s an attempt): how far arm {@code i}'s claw is from
	 * the hold it reaches for now (the game's, each tick). No {@link #STALL_GAIN} nearer for {@link #STALL_TICKS}: given up
	 * (missed, free again); {@link #STALL_SITOUT} ticks out of the plan after {@link #STALL_LIMIT} in a row.
	 */
	public void reachProgress(int i, double miss) {
		LimbCrawlArm a = arms[i];
		if (a.state != REACHING || !Double.isFinite(miss)) {
			return;
		}
		if (a.ticks <= 1 || miss < a.bestMiss - STALL_GAIN) {
			a.bestMiss = a.ticks <= 1 ? miss : Math.min(a.bestMiss, miss);
			a.sinceBetter = 0;
			return;
		}
		if (++a.sinceBetter >= STALL_TICKS) {
			a.missed = a.hold;
			a.stalls++;
			a.sitOut = a.stalls >= STALL_LIMIT ? STALL_SITOUT : 0;
			a.bestMiss = Double.POSITIVE_INFINITY;
			a.sinceBetter = 0;
			drop(a);
		}
	}

	public static final int STALL_TICKS = 30, STALL_LIMIT = 2, STALL_SITOUT = 100;
	public static final double STALL_GAIN = 0.2;

	private int spares() {
		int n = 0;
		for (LimbCrawlArm a : arms) {
			n += a.state == SPARE ? 1 : 0;
		}
		return n;
	}

	private boolean anyReaching() {
		for (LimbCrawlArm a : arms) {
			if (a.state == REACHING) {
				return true;
			}
		}
		return false;
	}

	private static void drop(LimbCrawlArm a) {
		a.state = FREE;
		a.hold = null;
		a.normal = null;
		a.ticks = 0;
	}

	/** Arm {@code i}'s base a LOOK_AHEAD on (world): where the target is heading. */
	private double[] ahead(int i) {
		double[] b = baseTarget(i);
		double[] d = heading();
		return d == null ? b : add(b, scale(d, SPEED * LOOK_AHEAD));
	}

	/** The way the target goes (unit; null: staying). */
	private double[] heading() {
		if (goal == null || arrived) {
			return null;
		}
		double[] d = sub(goal, target);
		double l = len(d);
		return l < 1.0e-6 ? null : scale(d, 1.0 / l);
	}

	/**
	 * The target on toward the goal: straight, but over the ground by HOVER, up and over what blocks the way, waiting while
	 * a hold could not follow.
	 */
	private void advance(double[] com, LimbCrawlProbe probe, double dt) {
		double[] d = sub(goal, target);
		double l = len(d);
		if (l < ARRIVE) {
			arrived = true;
			return;
		}
		double step = Math.min(SPEED * dt, l);
		double[] dir = scale(d, 1.0 / l);
		double[] flat = new double[] {dir[0], 0.0, dir[2]};
		double fl = len(flat);
		double[] next = add(target, scale(dir, step));
		if (fl > 1.0e-6) {
			flat = scale(flat, 1.0 / fl);
			// something ahead of the hull's front (at its bottom, middle and top, its sides and middle): climb instead, until
			// the bottom clears it (a probe from the middle only went on over the edge with the lower half still below it,
			// caught it and tipped the hull over)
			if (blockedAhead(probe, flat)) {
				double[] up = probe.cast(target, new double[] {0, 1, 0}, halfH + 1.0);
				if (up != null) {
					why = BLOCKED;
					return;
				}
				next = new double[] {target[0], target[1] + step, target[2]};
			} else if (target[1] - com[1] > LAG_UP) {
				// the hull still below where the target climbed to: on only once it is up (offline cliff: the target went on
				// over the edge with the hull 0.6 lower, its bottom caught the edge and it pitched over 56 degrees)
				held = true;
				heldBy = "lag";
				return;
			} else {
				// keep HOVER over the ground under the next point (when there is ground within reach of the arms)
				double[] down = probe.cast(next, new double[] {0, -1, 0}, halfH + HOVER + 6.0);
				if (down != null) {
					double want = down[1] + halfH + HOVER;
					next[1] = target[1] + Math.max(-step, Math.min(step, want - target[1] + (next[1] - target[1])));
				}
			}
		}
		double[] save = target.clone();
		int w = neediest(), far = stretchiest();
		System.arraycopy(next, 0, target, 0, 3);
		if (overstretched(save, FOLLOW_MAX, -1)) {
			System.arraycopy(save, 0, target, 0, 3);   // a hold could not follow: wait for the step
			held = true;
			heldBy = "follow";
			return;
		}
		// not past where the arm to step next, nor the one the hull will next be held up by (the most stretched), could still
		// let go (offline, holds picked round each arm's ideal point: the hull went on to the front of its holds' polygon, no
		// arm could let go and it stood there for good; four arms: the back one stretched to the limit, held the target up,
		// and could not go)
		// - counting the holds being reached for (offline: the hull stood still through every reach); a move that does not
		// take that away (one it could not let go of here may be able to further on: the back arm, once the centre is past
		// the side holds) goes on - and never off the holds it has now (-1: none left out)
		if (worse(w, save, next) || worse(far, save, next) || !stableWithout(-1, next)) {
			System.arraycopy(save, 0, target, 0, 3);
			held = true;
			heldBy = "gate";
		}
	}

	/**
	 * How much gripping arm {@code i} needs a new hold: how far its hold is from its ideal point (which moves with the target)
	 * along its face (the ideal is off the face: a ground hold's below it, a ceiling's above - offline: measured straight,
	 * a downward arm's ground hold was always a stride "off" and let go every tick) over STEP_DEV of its reach; or, once the
	 * target pose stretches it past STEP_AT, that stretch over STEP_AT (offline: counted below STEP_AT too, a side arm's hold
	 * at its very ideal point read 0.83 and let go again every tick while the target was held up).
	 */
	double need(int i) {
		LimbCrawlArm a = arms[i];
		if (a.hold == null) {
			return 0.0;
		}
		double stretch = dist(ahead(i), a.hold) / (STEP_AT * a.reach);
		return Math.max(off(i, a.hold, a.normal) / (STEP_DEV * a.reach), stretch > 1.0 ? stretch : 0.0);
	}

	/** How far hold {@code h} (face normal {@code n}) is from arm {@code i}'s ideal point, along the face (blocks). */
	private double off(int i, double[] h, double[] n) {
		double[] d = sub(ideal(i), h);
		if (n != null) {
			d = sub(d, scale(n, dot(d, n)));
		}
		return len(d);
	}

	/**
	 * Whether the target moved from {@code from} to where it is now stretches a gripping arm past {@code limit} of its reach
	 * ({@code loose}: that one up to its full reach) further than it was - a move that eases an arm already past it is fine
	 * (real client scene L, run 10: going back, the leading arm's fresh hold lay 0.93 of its reach out and down from its base;
	 * every step toward it counted as "a hold that cannot follow" and the hull never moved).
	 */
	private boolean overstretched(double[] from, double limit, int loose) {
		double[] now = target.clone();
		for (int i = 0; i < arms.length; i++) {
			LimbCrawlArm a = arms[i];
			if (a.state != GRIPPING) {
				continue;
			}
			double d = dist(baseTarget(i), a.hold);
			if (d <= (i == loose ? 1.0 : limit) * a.reach) {
				continue;
			}
			System.arraycopy(from, 0, target, 0, 3);
			double before = dist(baseTarget(i), a.hold);
			System.arraycopy(now, 0, target, 0, 3);
			if (d > before + 1.0e-9) {
				return true;
			}
		}
		return false;
	}

	/** The gripping arm the target pose stretches most (-1: none grips). */
	private int stretchiest() {
		int w = -1;
		double most = -1.0;
		for (int i = 0; i < arms.length; i++) {
			if (arms[i].state == GRIPPING) {
				double s = dist(baseTarget(i), arms[i].hold) / arms[i].reach;
				if (s > most) {
					most = s;
					w = i;
				}
			}
		}
		return w;
	}

	/** The gripping arm that needs a new hold most (-1: none grips). */
	private int neediest() {
		int w = -1;
		double most = -1.0;
		for (int i = 0; i < arms.length; i++) {
			if (arms[i].state == GRIPPING) {
				double s = need(i);
				if (s > most) {
					most = s;
					w = i;
				}
			}
		}
		return w;
	}

	/**
	 * Where arm {@code i} would best hold (world): out the way it points from its base (a cube's side arm to its side; the
	 * arms on the top and the bottom lie along them - real client run 3: "out from the centre" sent the bottom one under its
	 * own base), half a reach out from where its base will be, half a stride ahead - the holds spread round the hull.
	 */
	double[] ideal(int i) {
		LimbCrawlArm a = arms[i];
		double[] ideal = add(ahead(i), scale(mul(rot, a.face), 0.5 * a.reach));
		double[] head = heading();
		return head == null ? ideal : add(ideal, scale(head, 0.5 * SPEED * LOOK_AHEAD));
	}

	/**
	 * Held up and no hold may go: the weight shifts - the target moves level toward the middle of the other holds of the
	 * most stretched one, until letting that one go leaves the centre over them (as an animal leans before lifting a foot).
	 */
	private void shift(double[] com, LimbCrawlProbe probe, double dt) {
		int worst = neediest();
		if (worst < 0) {
			return;
		}
		double cx = 0, cz = 0;
		int n = 0;
		for (int j = 0; j < arms.length; j++) {
			LimbCrawlArm a = arms[j];
			if (j != worst && a.state == GRIPPING) {
				cx += a.hold[0];
				cz += a.hold[2];
				n++;
			}
		}
		if (n < MIN_GRIPS) {
			return;
		}
		double dx = cx / n - target[0], dz = cz / n - target[2], d = Math.sqrt(dx * dx + dz * dz);
		if (d < 1.0e-3) {
			return;
		}
		if (blockedAhead(probe, new double[] {dx / d, 0.0, dz / d})) {
			return;   // not into what is in the way (offline cliff: the lean took the hull into the cliff's face, 56 degrees over)
		}
		double step = Math.min(d, SPEED * dt);
		double[] save = target.clone();
		target[0] += dx / d * step;
		target[2] += dz / d * step;
		if (overstretched(save, FOLLOW_MAX, worst)) {
			System.arraycopy(save, 0, target, 0, 3);
		}
	}

	/** Something within a block ahead of the hull's front face: probes at its bottom, middle and top, left, middle, right. */
	private boolean blockedAhead(LimbCrawlProbe probe, double[] flat) {
		double[] side = {-flat[2], 0.0, flat[0]};
		for (double up : new double[] {-halfH - 0.5, -halfH + 0.15, 0.0, halfH - 0.15}) {
			for (double across : new double[] {-halfW * 0.8, 0.0, halfW * 0.8}) {
				double[] from = {target[0] + side[0] * across, target[1] + up, target[2] + side[2] * across};
				if (probe.cast(from, flat, halfW + 1.0) != null) {
					return true;
				}
			}
		}
		return false;
	}

	/**
	 * Whether the hull stays held without arm {@code i}'s grip: MIN_GRIPS others gripping, and - when they are all ground
	 * holds (pushing, not pulling) - the centre of mass over their polygon by MARGIN.
	 */
	boolean stableWithout(int i, double[] com) {
		return stable(i, com, false);
	}

	/**
	 * Whether moving the centre from {@code from} to {@code to} leaves arm {@code i} (-1: none) less able to let go than it
	 * was, short of MARGIN - the reaching arms counted as holding where they reach (they are on their way there).
	 */
	private boolean worse(int i, double[] from, double[] to) {
		if (i < 0) {
			return false;
		}
		// the move's level part only: which holds are feet (under the hull) and which hang it is judged at the height it is
		// at (offline, the game's cube rising off the ground: at the height where the ground holds turned from hanging to
		// feet the margin fell from infinite to below zero, and the hull stayed lying there)
		double now = margin(i, from, true), next = margin(i, new double[] {to[0], from[1], to[2]}, true);
		return next < MARGIN && next < now - 1.0e-9;
	}

	private boolean stable(int i, double[] com, boolean reaching) {
		return margin(i, com, reaching) >= MARGIN;
	}

	/**
	 * How far the centre {@code com} is inside the polygon of the holds but arm {@code i}'s (blocks, below 0: outside; the
	 * reaching arms' too when {@code reaching}): infinite with a wall / ceiling hold among them (it pulls), minus infinite
	 * with fewer than MIN_GRIPS.
	 */
	private double margin(int i, double[] com, boolean reaching) {
		int n = 0;
		boolean pull = false;
		double[][] pts = new double[arms.length][];
		int m = 0;
		for (int j = 0; j < arms.length; j++) {
			LimbCrawlArm a = arms[j];
			if (j == i || !(a.state == GRIPPING || reaching && a.state == REACHING && a.hold != null)) {
				continue;
			}
			n++;
			// a ground hold under the hull holds it up as a foot does (the polygon); one beside or over the hull - up a cliff,
			// on a wall, a ceiling - hangs it from the claw (offline cliff: the holds on its top, beside the hull, counted as
			// feet ahead of it, and the back arm could never let go)
			if (a.ground() && a.hold[1] < com[1] - halfH) {
				pts[m++] = a.hold;
			} else {
				pull = true;
			}
		}
		if (n < MIN_GRIPS) {
			return Double.NEGATIVE_INFINITY;
		}
		return pull ? Double.POSITIVE_INFINITY : depth(pts, m, com[0], com[2]);
	}

	/** Point (x, z) at least {@code margin} inside the convex hull of the first {@code m} points' (x, z). */
	public static boolean inside(double[][] pts, int m, double x, double z, double margin) {
		return depth(pts, m, x, z) >= margin;
	}

	/** How far point (x, z) is inside the convex hull of the first {@code m} points' (x, z) (below 0: outside; fewer than 3: minus infinite). */
	public static double depth(double[][] pts, int m, double x, double z) {
		if (m < 3) {
			return Double.NEGATIVE_INFINITY;
		}
		// the hull by gift wrapping (few points)
		int[] hull = new int[m + 1];
		int h = 0, start = 0;
		for (int k = 1; k < m; k++) {
			if (pts[k][0] < pts[start][0] || pts[k][0] == pts[start][0] && pts[k][2] < pts[start][2]) {
				start = k;
			}
		}
		int p = start;
		do {
			hull[h++] = p;
			int q = (p + 1) % m;
			for (int r = 0; r < m; r++) {
				double cr = (pts[q][0] - pts[p][0]) * (pts[r][2] - pts[p][2]) - (pts[q][2] - pts[p][2]) * (pts[r][0] - pts[p][0]);
				if (cr < 0) {
					q = r;
				}
			}
			p = q;
		} while (p != start && h <= m);
		if (h < 3) {
			return Double.NEGATIVE_INFINITY;
		}
		// counter-clockwise in (x, z): how far left of every edge
		double least = Double.POSITIVE_INFINITY;
		for (int k = 0; k < h; k++) {
			double[] a = pts[hull[k]], b = pts[hull[(k + 1) % h]];
			double ex = b[0] - a[0], ez = b[2] - a[2], el = Math.sqrt(ex * ex + ez * ez);
			if (el < 1.0e-9) {
				continue;
			}
			least = Math.min(least, (ex * (z - a[2]) - ez * (x - a[0])) / el);
		}
		return least;
	}

	/**
	 * A hold for arm {@code i}: the probe's hits along a fan of rays from its base, within REACH_USE of its reach from the
	 * base now and from where it will be, SPREAD from the other holds; the best ahead (along the heading) and spread out.
	 */
	double[] pick(int i, double[] com, double[] rot, LimbCrawlProbe probe) {
		LimbCrawlArm a = arms[i];
		if (a.sitOut > 0) {
			return null;   // LIMB-CRAWL-FIX: given up reaching twice in a row - the others step a while
		}
		double[] from = base(a, com, rot), later = ahead(i), ideal = ideal(i);
		double max = REACH_USE * a.reach;
		java.util.List<Object[]> cand = new java.util.ArrayList<>();
		// rays from the base (walls, a slope), straight down onto the ground round the ideal point (real client run 3: from a
		// base near the ground every ray from it hits within a block) and straight up to a ceiling over it (offline: from the
		// base only the ray straight up reached a ceiling 4.6 over it, a reach out from where the arm should hold)
		double top = Math.max(ideal[1], from[1]) + 1.0, low = Math.min(ideal[1], from[1]);
		for (int r = 0; r < FAN.length + 2 * DROP.length; r++) {
			double[] hit, start;
			if (r < FAN.length) {
				start = from;
				hit = probe.cast(from, FAN[r], max);
			} else {
				boolean down = r < FAN.length + DROP.length;
				double[] o = DROP[(r - FAN.length) % DROP.length];
				start = new double[] {ideal[0] + o[0], down ? top : low, ideal[2] + o[1]};
				hit = probe.cast(start, down ? DOWN : UP, a.reach + (down ? top - ideal[1] : 0.0));
			}
			if (hit != null && r >= FAN.length && Math.abs(hit[1] - start[1]) < 0.05) {
				hit = null;   // began inside a block: no face there
			}
			if (hit == null || hit.length > 6 && hit[6] > 0.5 || dist(later, hit) > max) {
				continue;
			}
			double d = dist(from, hit);
			if (d < NEAR_USE * a.reach || d > REACH_NOW * a.reach || a.missed != null && dist(a.missed, hit) < MISS_AWAY) {
				continue;
			}
			double near = 4.0;
			boolean crowded = false;
			for (int j = 0; j < arms.length; j++) {
				LimbCrawlArm o = arms[j];
				if (j == i || o.hold == null) {
					continue;
				}
				double dd = dist(o.hold, hit);
				crowded |= dd < SPREAD;
				near = Math.min(near, dd);
			}
			if (crowded) {
				continue;
			}
			double score = -dist(hit, ideal) + 0.3 * near;
			cand.add(new Object[] {score, hit});
		}
		// LIMB-CRAWL-FIX: the best few that the arm can really get to (the game's IK; offline every one)
		cand.sort((x, y) -> Double.compare((Double) y[0], (Double) x[0]));
		for (int c = 0; c < cand.size() && c < REACH_CHECKS; c++) {
			double[] h = (double[]) cand.get(c)[1];
			if (probe.reachable(i, new double[] {h[0], h[1], h[2]}, new double[] {h[3], h[4], h[5]})) {
				return h;
			}
		}
		return null;
	}

	/** Holds asked of the game's IK at most, a pick. */
	public static final int REACH_CHECKS = 4;

	/**
	 * LIMB-crawl-fix (real client L 11-23, legacy and ik2 alike; offline CrawlSimTest 9: the way back with an arm busy on an
	 * order, 14 of 24 stood still): the trailing arm, stretched to its reach and needing a step, is the only hold behind the
	 * centre of mass - it cannot let go (the hull would tip back), the hull cannot go on (it would tear that arm off), and
	 * every other arm sees no hold better than its own ahead. Here one of those others props the hull first: a ground hold
	 * between the centre and the trailing arm's hold, taken by the arm that can let go and leaves the most margin once it
	 * holds there without the trailing arm. Then the trailing arm can step as usual. True: a prop was started.
	 */
	private boolean prop(double[] com, double[] rot, LimbCrawlProbe probe) {
		if (heldTicks < PROP_AFTER || sinceStep < PROP_AFTER || propArm >= 0) {
			return false;   // stuck for good only: the target held up and no arm has stepped for a while (a slow way out keeps stepping)
		}
		int stuck = -1;
		double most = 1.0;
		for (int i = 0; i < arms.length; i++) {
			LimbCrawlArm a = arms[i];
			if (a.state == GRIPPING && a.hold != null && !stableWithout(i, com) && need(i) >= most) {
				most = need(i);
				stuck = i;
			}
		}
		if (stuck < 0) {
			return false;
		}
		// a spare arm (the sixth, left out of the gait) comes in first: one more hold breaks the stand-off by itself
		for (int i = 0; i < arms.length; i++) {
			if (arms[i].state == SPARE) {
				arms[i].state = FREE;
				arms[i].ticks = 0;
				propArm = i;
				propStuck = stuck;
				propStuckHold = arms[stuck].hold;
				propTicks = 0;
				sinceStep = 0;
				return true;
			}
		}
		double[] sh = arms[stuck].hold;
		double[] mid = {com[0] + PROP_AT * (sh[0] - com[0]), com[2] + PROP_AT * (sh[2] - com[2])};
		int bestArm = -1;
		double[] best = null;
		java.util.List<Object[]> props = new java.util.ArrayList<>();
		for (int j = 0; j < arms.length; j++) {
			LimbCrawlArm a = arms[j];
			if (j == stuck || a.state != GRIPPING || !stableWithout(j, com)) {
				continue;
			}
			double[] from = base(a, com, rot);
			if (from[1] < com[1] - 0.5) {
				continue;   // not the arm under the hull (real client L: its base a block over the ground, held back by it the whole reach)
			}
			// only an arm on that side of the hull (real client L: the west arm sent 7 blocks east, under its own hull, never got there)
			double side = (from[0] - com[0]) * (mid[0] - com[0]) + (from[2] - com[2]) * (mid[1] - com[2]);
			double sl = Math.hypot(from[0] - com[0], from[2] - com[2]) * Math.hypot(mid[0] - com[0], mid[1] - com[2]);
			if (sl > 1.0e-9 && side < -0.1 * sl) {   // that side or across it (container L: the north / south arms are the ones that can)
				continue;
			}
			double[] old = a.hold, oldN = a.normal;
			for (double[] o : DROP) {
				double[] start = {mid[0] + o[0], com[1], mid[1] + o[1]};
				double[] hit = probe.cast(start, DOWN, a.reach + halfH + HOVER + 2.0);
				if (hit == null || hit.length > 6 && hit[6] > 0.5 || hit[4] < 0.7) {
					continue;   // not a ground face, or another ship's
				}
				double d = dist(from, hit);
				if (d < NEAR_USE * a.reach || d > REACH_USE * a.reach || a.missed != null && dist(a.missed, hit) < MISS_AWAY) {
					continue;   // well within reach: a prop that is never got to props nothing
				}
				if (Math.hypot(hit[0] - from[0], hit[2] - from[2]) < PROP_OUT) {
					continue;   // out from under the base (real client L: 0.6 out, 3.2 down - it could not curl that tight, its claw stuck in the ground)
				}
				boolean crowded = false;
				for (int k = 0; k < arms.length; k++) {
					crowded |= k != j && arms[k].hold != null && dist(arms[k].hold, hit) < SPREAD;
				}
				if (crowded) {
					continue;
				}
				a.hold = new double[] {hit[0], hit[1], hit[2]};
				a.normal = new double[] {hit[3], hit[4], hit[5]};
				double m = margin(stuck, com, false);   // held there, the trailing arm let go
				a.hold = old;
				a.normal = oldN;
				double score = m >= MARGIN ? m - PROP_NEAR * d / a.reach : Double.NEGATIVE_INFINITY;   // enough margin, the nearer the better
				if (score > Double.NEGATIVE_INFINITY) {
					props.add(new Object[] {score, j, hit});
				}
			}
		}
		props.sort((x, y) -> Double.compare((Double) y[0], (Double) x[0]));
		for (int c = 0; c < props.size() && c < REACH_CHECKS && bestArm < 0; c++) {
			double[] h = (double[]) props.get(c)[2];
			int j = (Integer) props.get(c)[1];
			// no IK check here: the prop goes over the hull's edge (LimbTentacle via point) - its path, not its end, was the trouble
			bestArm = j;
			best = h;
		}
		if (bestArm < 0) {
			return false;
		}
		propArm = bestArm;
		propStuck = stuck;
		propStuckHold = arms[stuck].hold;
		propTicks = 0;
		LimbCrawlArm a = arms[bestArm];
		a.state = REACHING;
					sinceStep = 0;
		a.hold = new double[] {best[0], best[1], best[2]};
		a.normal = new double[] {best[3], best[4], best[5]};
		a.ticks = 0;
		return true;
	}

	/** Where a prop is looked for: this share of the way from the centre to the trailing arm's hold. */
	public static final double PROP_AT = 0.5, PROP_NEAR = 1.0, PROP_OUT = 2.0;
	/** Ticks the target has been held up before a prop is looked for. */
	public static final int PROP_AFTER = Integer.getInteger("limb.prop", 40);
	/** A prop holds (its arm does not step) until the trailing arm has stepped, at most this long (ticks). */
	public static final int PROP_HOLD = 200;
	private int propArm = -1, propStuck = -1, propTicks;
	private double[] propStuckHold;
	private int heldTicks, sinceStep;

	private static final double[] DOWN = {0, -1, 0}, UP = {0, 1, 0};
	/** Where the downward rays start round an arm's ideal point (x, z offsets, blocks): it, a ring at 1, a ring at 2. */
	static final double[][] DROP;

	static {
		DROP = new double[17][];
		DROP[0] = new double[] {0, 0};
		for (int k = 0; k < 8; k++) {
			double t = Math.PI / 4.0 * k;
			DROP[1 + k] = new double[] {Math.cos(t), Math.sin(t)};
			DROP[9 + k] = new double[] {2.0 * Math.cos(t + Math.PI / 8.0), 2.0 * Math.sin(t + Math.PI / 8.0)};
		}
	}

	/** The rays an arm looks along: the 26 directions to a cube's neighbours. */
	static final double[][] FAN;

	static {
		FAN = new double[26][];
		int k = 0;
		for (int x = -1; x <= 1; x++) {
			for (int y = -1; y <= 1; y++) {
				for (int z = -1; z <= 1; z++) {
					if (x == 0 && y == 0 && z == 0) {
						continue;
					}
					double l = Math.sqrt(x * x + y * y + z * z);
					FAN[k++] = new double[] {x / l, y / l, z / l};
				}
			}
		}
	}

	// small vector helpers (double[3]; turn: row-major 3x3)
	public static double[] add(double[] a, double[] b) {
		return new double[] {a[0] + b[0], a[1] + b[1], a[2] + b[2]};
	}

	public static double[] sub(double[] a, double[] b) {
		return new double[] {a[0] - b[0], a[1] - b[1], a[2] - b[2]};
	}

	public static double[] scale(double[] a, double k) {
		return new double[] {a[0] * k, a[1] * k, a[2] * k};
	}

	public static double dot(double[] a, double[] b) {
		return a[0] * b[0] + a[1] * b[1] + a[2] * b[2];
	}

	public static double len(double[] a) {
		return Math.sqrt(dot(a, a));
	}

	public static double dist(double[] a, double[] b) {
		return len(sub(a, b));
	}

	public static double[] mul(double[] m, double[] v) {
		return new double[] {m[0] * v[0] + m[1] * v[1] + m[2] * v[2], m[3] * v[0] + m[4] * v[1] + m[5] * v[2],
				m[6] * v[0] + m[7] * v[1] + m[8] * v[2]};
	}
}
