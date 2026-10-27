package com.yourname.radaraddon.ai.ship;

import com.yourname.radaraddon.ai.ship.nav.ShipNavCommand;
import com.yourname.radaraddon.ai.ship.nav.ShipNavBudget;
import com.yourname.radaraddon.ai.ship.nav.ShipNavContact;
import com.yourname.radaraddon.ai.ship.nav.ShipNavFollower;
import com.yourname.radaraddon.ai.ship.nav.ShipNavFormation;
import com.yourname.radaraddon.ai.ship.nav.ShipNavHull;
import com.yourname.radaraddon.ai.ship.nav.ShipNavMap;
import com.yourname.radaraddon.ai.ship.nav.ShipNavPlanner;
import com.yourname.radaraddon.ai.ship.nav.ShipNavSearch;
import com.yourname.radaraddon.ai.ship.nav.ShipNavSlot;
import com.yourname.radaraddon.ai.ship.nav.ShipNavState;
import com.yourname.radaraddon.ai.ship.nav.ShipRoute;

import java.util.List;

/**
 * One hull's navigation (SH-1 + SH-NAV): turns the tactics' {@link ShipCommand} into helm orders through the SH-NAV core. Pure; ShipPilot
 * and the tests share it.
 * <ul>
 * <li>Route goal (PATROL, CLOSE, RETREAT): an A* route to it (ShipNavPlanner, stepped on the shared budget), sailed by the follower
 * (pure pursuit, braking for bends, the guard's rules for land and ships). A new search starts when the goal has moved more than
 * REPLAN_MOVE of the remaining distance (at least REPLAN_MIN m), when the follower asks (blocked, off route, no progress), or REPLAN_RETRY
 * ticks after a route came back unusable. While a search runs the old route is kept; with none the hull heads straight for the goal at
 * up to SEARCH_SPEED through the guard (never blind: the guard keeps it off land and other ships).</li>
 * <li>Formation slot (FORM, a wingman with no target): the follower's station keeping on its slot, through the guard.</li>
 * <li>Hold (BROADSIDE, OPEN): the wanted heading and speed through the guard (unchanged when safe).</li>
 * </ul>
 * A flagship with wingmen keeps a ShipNavFormation along its own route ({@link #lead}): the wedge folds to a column where the water
 * narrows, and the flagship sails at its suggested speed so the escorts keep up. Top-level class.
 */
public final class ShipNavDrive {
	static final double REPLAN_MOVE = 0.15, REPLAN_MIN = 150, SEARCH_SPEED = 6;
	static final long REPLAN_RETRY = 200;

	public final ShipNavHull hull;
	public final ShipNavFollower follower;
	/** As flagship: the escorts' stations along this hull's route (null without wingmen or route). */
	public ShipNavFormation formation;
	private ShipNavSearch search;
	private double gx = Double.NaN, gz = Double.NaN;
	private long unusableAt = -1;
	private final ShipNavCommand out = new ShipNavCommand();
	/** What the navigation did this tick (for /radar_ai ship show): the rule and whether a search is running. */
	public String why = "";

	public ShipNavDrive(ShipNavHull hull) {
		this.hull = hull;
		this.follower = new ShipNavFollower(hull);
	}

	/** The navigation's view of a hull of this loadout: its radius, top speed as cruise, the planner's pivot, the loadout's draft and helm limits. */
	public static ShipNavHull hull(ShipLoadout lo, double radius) {
		ShipNavHull h = ShipNavHull.xgetl(radius);
		h.cruise = lo.maxSpeed;
		h.pivotMax = lo.maxPivot;
		h.draft = lo.draft;
		h.helm.maxAcc = lo.maxAcc;
		h.helm.maxAngAcc = lo.maxAngAcc;
		return h;
	}

	/** Helm orders for this tick; {@code slot} is the wingman's station (null when none), {@code speedCap} the flagship's formation speed. */
	public ShipNavCommand drive(ShipCommand c, ShipNavState s, List<ShipNavContact> contacts, ShipNavMap map, ShipNavBudget b, ShipNavSlot slot,
			double speedCap) {
		ShipNavCommand cmd;
		if (c.mode == ShipMode.FORM && slot != null) {
			cmd = follower.seek(s, slot, contacts, map, b);
			why = "编队站位 " + cmd.why;
		} else if (c.route) {
			cmd = route(c, s, contacts, map, b, speedCap);
		} else {
			cmd = follower.guard.filter(s, c.heading, c.speed, contacts, map, b, out);
			why = "保持 " + cmd.why;
		}
		return cmd;
	}

	private ShipNavCommand route(ShipCommand c, ShipNavState s, List<ShipNavContact> contacts, ShipNavMap map, ShipNavBudget b, double speedCap) {
		double dist = Math.hypot(c.goal.x - s.x, c.goal.z - s.z);
		boolean moved = Double.isNaN(gx) || Math.hypot(c.goal.x - gx, c.goal.z - gz) > Math.max(REPLAN_MIN, REPLAN_MOVE * dist);
		ShipRoute r = follower.route();
		boolean usable = r != null && r.usable();
		if (!usable && unusableAt >= 0 && b.tick - unusableAt >= REPLAN_RETRY) moved = true;
		if (moved && (search == null || Math.hypot(c.goal.x - search.askedX, c.goal.z - search.askedZ) > 1)) plan(c.goal.x, c.goal.z, s, map);
		if (search != null) {
			search.step(b);
			if (search.done()) {
				follower.setRoute(search.route());
				search = null;
				r = follower.route();
				usable = r != null && r.usable();
				unusableAt = usable ? -1 : b.tick;
			}
		}
		if (!usable) {
			double head = Math.atan2(c.goal.x - s.x, c.goal.z - s.z);
			ShipNavCommand cmd = follower.guard.filter(s, head, Math.min(c.speed, SEARCH_SPEED), contacts, map, b, out);
			why = (search != null ? "规划航线中，直航 " : "无可行航线，直航 ") + cmd.why;
			return cmd;
		}
		ShipNavCommand cmd = follower.follow(s, contacts, map, b, Math.min(c.speed, speedCap));
		why = "沿航线 " + Math.round(r.length() - follower.progress()) + " m " + cmd.why + (search != null ? "（重规划中）" : "");
		if (cmd.replan && search == null) plan(gx, gz, s, map);
		return cmd;
	}

	private void plan(double x, double z, ShipNavState s, ShipNavMap map) {
		search = ShipNavPlanner.plan(map, hull, s.x, s.z, x, z);
		gx = x;
		gz = z;
	}

	/**
	 * As flagship this tick: keeps the escorts' stations ({@code n} escorts at xs / zs) along the route it is sailing, null without one.
	 * {@code speed} is the flagship's speed now.
	 */
	public ShipNavFormation lead(int n, double escortRadius, double speed, double[] xs, double[] zs, ShipNavMap map, ShipNavBudget b) {
		ShipRoute r = follower.route();
		if (n <= 0 || r == null || !r.usable() || follower.arrived()) {
			formation = null;
			return null;
		}
		if (formation == null || formation.route != r || formation.count != Math.min(5, n)) {
			// a new route (each patrol leg, each replan) keeps the fold: starting a fresh wedge in narrow water would take 30 s to fold again
			ShipNavFormation f = new ShipNavFormation(r, n, escortRadius, hull.cruise);
			if (formation != null) {
				f.lambda = formation.lambda;
				f.lambdaTarget = formation.lambdaTarget;
			}
			formation = f;
		}
		formation.update(follower.progress(), speed, xs, zs, 0.05, map, b);
		return formation;
	}

	/** True while a route search is running. */
	public boolean searching() {
		return search != null;
	}
}
