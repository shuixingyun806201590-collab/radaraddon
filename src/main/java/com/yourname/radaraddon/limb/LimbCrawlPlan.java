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
	public static final double SPEED = 3.6, ARRIVE = 1.5;
	/**
	 * A new hold within REACH_USE of an arm's reach from its base now and from where it will be LOOK_AHEAD seconds on; a
	 * gripping arm steps once the target pose would stretch it past STEP_AT of its reach; the target waits while any hold
	 * would pass FOLLOW_MAX.
	 */
	public static final double REACH_USE = 0.8, STEP_AT = 0.72, FOLLOW_MAX = 0.9, LOOK_AHEAD = 1.5 / SPEED;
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
	/** No two claws launch together, even while acquiring the initial tripod. Failed searches are time-sliced. */
	public static final int PHASE_GAP = 3, RETRY = 6, MAX_PICKS = 2;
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
	private final double[][] support;
	private final int[] polygon;
	private final double[] rayStart = new double[3], rayDir = new double[3];
	private int nextFree, phaseGap, stalled, nextBrace;
	private int unloadFirst = -1;
	private double compression;
	private boolean stepAhead;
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
		support = new double[arms.length][];
		polygon = new int[arms.length + 1];
		this.target = com.clone();
		this.turn = turn.clone();
		this.halfH = halfH;
		this.halfW = halfW;
		chooseSpares(com);
	}

	public LimbCrawlArm[] arms() {
		return arms;
	}

	/** Re-plan a remounted claw, preserving the remaining tripod and the current hull target. */
	public void remount(int i, double x, double y, double z) {
		LimbCrawlArm a = arms[i];
		a.face[0] = x;
		a.face[1] = y;
		a.face[2] = z;
		a.retry = 0;
		a.missed = null;
		if (a.state == REACHING) drop(a);
		// A grip that still holds is allowed to transfer weight before lifting (need + stableWithout).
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

	/** Only confirmed grips can pull. Ease into the moving target and dip the support group slightly on release. */
	public double[] pullTarget(int i, double[] com, double[] rot) {
		LimbCrawlArm a = arms[i];
		if (a.state != GRIPPING) return null;
		double[] p = baseTarget(i);
		p[1] -= compression;
		if (a.ticks < LimbCrawlArm.PULL) {
			double[] b = base(a, com, rot);
			double w = LimbCrawlArm.ease((a.ticks + 1.0) / LimbCrawlArm.PULL);
			for (int j = 0; j < 3; j++) p[j] = b[j] + (p[j] - b[j]) * w;
		}
		return p;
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
			drop(a);
			a.state = BUSY;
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
		System.arraycopy(rot, 0, this.rot, 0, 9);
		if (phaseGap > 0) phaseGap--;
		int picks = 0;
		for (int i = 0; i < arms.length; i++) {
			LimbCrawlArm a = arms[i];
			a.ticks++;
			if (a.retry > 0) a.retry--;
			if ((a.state == GRIPPING || a.state == REACHING) && (dist(base(a, com, rot), a.hold) > a.reach
					|| !probe.supports(a.hold, a.normal, rayStart, rayDir))) {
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
		stepAhead = false;
		heldBy = "";
		// the target: on toward the goal while the holds can follow
		if (goal != null && !arrived) {
			if (usable < MIN_GRIPS + 1) {
				why = FEW_ARMS;   // a tripod and one to step at least
			} else if (grips >= MIN_GRIPS) {
				advance(com, probe, dt);
			}
		}
		// one gripping arm moves its hold: of those whose hold has fallen furthest behind where it should be (need() past 1;
		// past a half while the target is held up) and that the rest can do without, the neediest that has a better hold to
		// go to - a stride nearer its ideal point (offline: one whose best hold was far from its ideal let go, took the same
		// hold and let go again every tick). Two looked at a tick at most (each look casts its rays). None: the weight shifts.
		if (!anyReaching()) {
			swapSpare(com);
		}
		stalled = held && !anyReaching() ? stalled + 1 : 0;
		if (phaseGap == 0 && !anyReaching() && grips > MIN_GRIPS - 1) {
			// At a lip all the other claws can end up on the far side. A lateral hand can then
			// brace behind the centre to unload the stretched rear claw without breaking the tripod.
			boolean moved = false;
			if (stalled >= RETRY && stalled % RETRY == 0) {
				picks++;
				moved = brace(com, rot, probe);
			}
			double floor = held ? 0.5 : stepAhead ? .72 : 1.0;
			while (picks < MAX_PICKS && !moved) {
				int worst = -1;
				double most = floor;
				for (int i = 0; i < arms.length; i++) {
					LimbCrawlArm a = arms[i];
					double s = a.state == GRIPPING && a.retry == 0 ? need(i) : 0.0;
					if (i == unloadFirst && s > floor) s += 10;
					if (s > most && stableWithout(i, com)) {
						most = s;
						worst = i;
					}
				}
				if (worst < 0) {
					break;
				}
				LimbCrawlArm a = arms[worst];
				picks++;
				double[] h = pick(worst, com, rot, probe);
				// better: nearer its ideal point, or - stretched - nearer where its base is going (offline cliff: the back arm,
				// stretched up the cliff from the ground, found nothing "nearer its ideal" up in the air and held on)
				boolean nearer = h != null && off(worst, h, new double[] {h[3], h[4], h[5]}) < off(worst, a.hold, a.normal) - MIN_GAIN;
				boolean slacker = h != null && dist(ahead(worst), a.hold) > STEP_AT * a.reach
						&& dist(ahead(worst), h) < dist(ahead(worst), a.hold) - MIN_GAIN;
				if (nearer || slacker) {
					a.reachFor(h, base(a, com, rot), probe);
					unloadFirst = -1;
					phaseGap = PHASE_GAP;
					moved = true;
				} else {
					a.retry = NO_BETTER_TICKS;
				}
			}
			if (!moved && held) {
				shift(com, probe, dt);
			}
		}
		// Build the initial tripod in waves. Once supported, wait for a real grip before handing over.
		for (int k = 0; phaseGap == 0 && picks < MAX_PICKS && k < arms.length; k++) {
			int i = nextFree++;
			if (nextFree >= arms.length) nextFree = 0;
			LimbCrawlArm a = arms[i];
			if (a.state != FREE || a.retry != 0 || (grips() >= MIN_GRIPS && anyReaching())) {
				continue;
			}
			picks++;
			double[] h = pick(i, com, rot, probe);
			if (h != null) {
				a.reachFor(h, base(a, com, rot), probe);
				phaseGap = PHASE_GAP;
			} else {
				a.retry = RETRY;
			}
		}
		if (grips() < MIN_GRIPS && goal != null && !anyReaching() && why.equals(OK)) why = NO_HOLDS;
		compression = 0;
		for (LimbCrawlArm a : arms) compression = Math.max(compression, a.crouch());
	}

	/** Arm {@code i} got its claw shut on its hold (the game: the claw within reach of it). */
	public void gripped(int i) {
		LimbCrawlArm a = arms[i];
		if (a.state == REACHING && !a.extending()) {
			a.state = GRIPPING;
			a.ticks = 0;
			// The swing itself already separated these contacts. The next claw may start on the next tick.
			phaseGap = Math.max(phaseGap, 1);
			a.missed = null;
		}
	}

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
		a.ticks = a.retry = 0;
	}

	private boolean brace(double[] com, double[] rot, LimbCrawlProbe probe) {
		int loaded = stretchiest();
		if (loaded < 0 || stableWithout(loaded, com)) return false;
		for (int k = 0; k < arms.length; k++) {
			int i = nextBrace++;
			if (nextBrace >= arms.length) nextBrace = 0;
			LimbCrawlArm a = arms[i];
			if (i == loaded || a.state != GRIPPING || !stableWithout(i, com)) continue;
			double[] h = pick(i, com, rot, probe, loaded);
			if (h == null) return false;
			a.reachFor(h, base(a, com, rot), probe);
			// The helper's backward plant is deliberately far from its usual ideal. Do not
			// immediately move it forward again before the loaded claw gets a turn.
			unloadFirst = loaded;
			arms[loaded].retry = 0;
			phaseGap = PHASE_GAP;
			return true;
		}
		return false;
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
		// Keep the original shift, climb and re-grip cadence. Cruise only on settled contacts.
		double cruise=grips()>=4 && supportMargin(com)>Math.max(0.75,halfH*0.55) && Math.abs(d[1])<0.12 && halfH<2.4 && dist(target,com)<0.65 ? SPEED : 1.5;
		double step = Math.min(cruise * dt, l);
		double[] dir = scale(d, 1.0 / l);
		double[] flat = new double[] {dir[0], 0.0, dir[2]};
		double fl = len(flat);
		double[] next = add(target, scale(dir, step));
		if (fl > 1.0e-6) {
			flat = scale(flat, 1.0 / fl);
			// Look beyond the hull gate while the leading claws still have a stride in reserve.
			rayStart[0] = target[0];
			rayStart[1] = target[1] - halfH + .1;
			rayStart[2] = target[2];
			stepAhead = LimbCrawlProbe.stable(probe.cast(rayStart, flat, halfW + SPEED * LOOK_AHEAD + 1.0));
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
				if (LimbCrawlProbe.stable(down)) {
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
		// If the last short stride fits the existing grips we no longer need room for another handover.
		boolean finishing = l <= ARRIVE + SPEED * LOOK_AHEAD && canFinish(save, dir, l);
		if (!stableWithout(-1, next) || !finishing && (worse(w, save, next) || worse(far, save, next))) {
			System.arraycopy(save, 0, target, 0, 3);
			held = true;
			heldBy = "gate";
		}
	}

	private boolean canFinish(double[] from, double[] dir, double remaining) {
		double[] stop = add(from, scale(dir, remaining - ARRIVE + .08));
		if (!stableWithout(-1, stop)) return false;
		for (LimbCrawlArm a : arms) {
			if (a.state == GRIPPING && dist(base(a, stop, turn), a.hold) > FOLLOW_MAX * a.reach) return false;
		}
		return true;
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
		double step = Math.min(d, 1.5 * dt);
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
		return margin(i, com, reaching, -1, null);
	}

	private double margin(int i, double[] com, boolean reaching, int replacement, double[] hit) {
		int n = 0;
		boolean pull = false;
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
			double[] p = j == replacement ? hit : a.hold;
			if ((j == replacement ? hit[4] > .5 : a.ground()) && p[1] < com[1] - halfH) {
				support[m++] = p;
			} else {
				pull = true;
			}
		}
		if (n < MIN_GRIPS) {
			return Double.NEGATIVE_INFINITY;
		}
		return pull ? Double.POSITIVE_INFINITY : depth(support, m, com[0], com[2], polygon);
	}

	/** Point (x, z) at least {@code margin} inside the convex hull of the first {@code m} points' (x, z). */
	public static boolean inside(double[][] pts, int m, double x, double z, double margin) {
		return depth(pts, m, x, z) >= margin;
	}

	/** How far point (x, z) is inside the convex hull of the first {@code m} points' (x, z) (below 0: outside; fewer than 3: minus infinite). */
	public static double depth(double[][] pts, int m, double x, double z) {
		return depth(pts, m, x, z, new int[m + 1]);
	}

	private static double depth(double[][] pts, int m, double x, double z, int[] hull) {
		if (m < 3) {
			return Double.NEGATIVE_INFINITY;
		}
		// the hull by gift wrapping (few points)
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
		return pick(i, com, rot, probe, -1);
	}

	private double[] pick(int i, double[] com, double[] rot, LimbCrawlProbe probe, int unload) {
		LimbCrawlArm a = arms[i];
		double[] from = base(a, com, rot), later = ahead(i), ideal = ideal(i);
		if (unload >= 0) {
			double[] p = arms[unload].hold;
			double dx = p[0] - com[0], dz = p[2] - com[2];
			double radius = Math.min(3, a.reach * .4) / Math.max(.01, Math.sqrt(dx * dx + dz * dz));
			ideal[0] = com[0] + radius * dx;
			ideal[2] = com[2] + radius * dz;
		}
		double max = REACH_USE * a.reach;
		double[] best = null;
		double bestScore = Double.NEGATIVE_INFINITY;
		double hx = goal == null || arrived ? 0 : goal[0] - target[0], hz = goal == null || arrived ? 0 : goal[2] - target[2];
		double length = Math.sqrt(hx * hx + hz * hz);
		boolean forward = length > .001;
		if (forward) {
			hx /= length;
			hz /= length;
		}
		// rays from the base (walls, a slope), straight down onto the ground round the ideal point (real client run 3: from a
		// base near the ground every ray from it hits within a block) and straight up to a ceiling over it (offline: from the
		// base only the ray straight up reached a ceiling 4.6 over it, a reach out from where the arm should hold)
		double top = Math.max(ideal[1], from[1]) + 1.0, low = Math.min(ideal[1], from[1]);
		// Nine heading-relative rays, including both shoulders. On a wall, look down just beyond
		// the lip to find a horizontal purchase. Keep the cube fan for lateral and rear support.
		int regular = FAN.length + DROP.length + (forward ? 9 : DROP.length);
		double[] wall = null;
		for (int r = forward ? -12 : 0; r < regular; r++) {
			double[] hit, start;
			if (r < 0) {
				int lane = (r + 12) / 4, slope = (r + 12) % 4;
				start = from;
				if (slope == 0) wall = null;
				if (slope == 3) {
					if (wall == null) continue;
					rayStart[0] = wall[0] - .45 * wall[3];
					rayStart[1] = from[1] + max;
					rayStart[2] = wall[2] - .45 * wall[5];
					hit = probe.cast(rayStart, DOWN, rayStart[1] - wall[1] + .15);
					if (!LimbCrawlProbe.stable(hit) || hit[4] < .5 || rayStart[1] - hit[1] < .1) continue;
				} else {
					double side = (lane - 1) * .6, pitch = slope == 0 ? -.32 : slope == 1 ? .18 : .76;
					double inv = 1 / Math.sqrt(1 + side * side + pitch * pitch);
					rayDir[0] = (hx - hz * side) * inv;
					rayDir[1] = pitch * inv;
					rayDir[2] = (hz + hx * side) * inv;
					hit = probe.cast(from, rayDir, max);
					if (LimbCrawlProbe.stable(hit) && Math.abs(hit[4]) < .5 && hit[1] >= from[1] - .8) wall = hit;
				}
			} else if (r < FAN.length) {
				start = from;
				hit = probe.cast(from, FAN[r], max);
			} else {
				boolean down = r < FAN.length + DROP.length;
				double[] o = DROP[(r - FAN.length) % DROP.length];
				start = rayStart;
				start[0] = ideal[0] + o[0];
				start[1] = down ? top : low;
				start[2] = ideal[2] + o[1];
				hit = probe.cast(start, down ? DOWN : UP, a.reach + (down ? top - ideal[1] : 0.0));
			}
			if (hit != null && r >= FAN.length && Math.abs(hit[1] - start[1]) < 0.05) {
				hit = null;   // began inside a block: no face there
			}
			if (!LimbCrawlProbe.stable(hit) || dist(later, hit) > max) {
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
			if (unload >= 0 && margin(unload, com, false, i, hit) < MARGIN) continue;
			double score = -dist(hit, ideal) + 0.3 * near;
			double rise = hit[1] - from[1], advance = (hit[0] - from[0]) * hx + (hit[2] - from[2]) * hz;
			if (forward && advance > .5 && hit[4] >= 0 && (stepAhead || rise > .15)) {
				score += Math.min(1.3, Math.max(0, rise) * .65) + (hit[4] > .5 ? .55 : .2);
			}
			if (score > bestScore) {
				bestScore = score;
				best = hit;
			}
		}
		return best;
	}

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
		double x = a[0] - b[0], y = a[1] - b[1], z = a[2] - b[2];
		return Math.sqrt(x * x + y * y + z * z);
	}

	public static double[] mul(double[] m, double[] v) {
		return new double[] {m[0] * v[0] + m[1] * v[1] + m[2] * v[2], m[3] * v[0] + m[4] * v[1] + m[5] * v[2],
				m[6] * v[0] + m[7] * v[1] + m[8] * v[2]};
	}
}
