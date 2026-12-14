package com.yourname.radaraddon.ai.ground;

import com.yourname.radaraddon.ai.ground.nav.GroundContact;
import com.yourname.radaraddon.ai.ground.nav.GroundNavBudget;
import com.yourname.radaraddon.ai.ground.nav.GroundNavPilot;
import com.yourname.radaraddon.ai.ground.nav.GroundNavState;
import com.yourname.radaraddon.ai.ground.nav.GroundRoute;
import com.yourname.radaraddon.ai.ground.tac.GroundNavPort;

/**
 * GV-4 游戏侧：战术层 → 导航（GV-2 {@link GroundNavPilot}）→ 驾驶员（GV-1，经 {@link GroundNavLink}）的每拍接线，按船号。
 * {@link #drive} 每拍调一次（GV-5 的单位 tick 里，在 {@code GroundNavLink.feed} 之后）：导航一拍 → 限速 → 车停着且战术层要求转向时下发
 * {@link GroundNavLink#face}，否则下发导航意图；换路后 {@link GroundNavLink#replanned}。顶层类，无 lambda。
 */
public final class GroundTacNav implements GroundNavPort {
	public final long shipId;
	public final GroundNavPilot pilot;
	private double face = Double.NaN, cap = Double.NaN, backX = Double.NaN, backZ = Double.NaN, backSpeed;
	private GroundRoute lastRoute;
	private com.yourname.radaraddon.ai.ground.nav.GroundDriveIntent lastIntent;

	public GroundTacNav(long shipId, GroundNavPilot pilot) {
		this.shipId = shipId;
		this.pilot = pilot;
	}

	@Override
	public void goTo(double x, double z) {
		pilot.goTo(x, z);
		GroundNavLink.replanned(shipId);
	}

	@Override
	public void halt() {
		pilot.halt();
	}

	@Override
	public void face(double navHeading) {
		face = navHeading;
	}

	@Override
	public void cap(double speed) {
		cap = speed;
	}

	@Override
	public boolean arrived() {
		return pilot.arrived();
	}

	@Override
	public boolean failed() {
		return pilot.failed();
	}

	@Override
	public boolean driving() {
		return pilot.mode == GroundNavPilot.PLANNING || pilot.mode == GroundNavPilot.FOLLOWING || pilot.mode == GroundNavPilot.SEEKING;
	}

	/** GV-11: a danger disc on this pilot's map (the zone's map: every tank of its team routes round it — GV-18: not the other team's). */
	@Override
	public void avoid(double x, double z, double radius, double cost, int ttl) {
		if (Double.isNaN(x) || radius <= 0.0 || cost <= 0.0) return;
		pilot.map.penalize(x, z, radius, cost, pilot.map.tick() + ttl, pilot.team);
	}

	@Override
	public void back(double x, double z, double speed) {
		backX = x;
		backZ = z;
		backSpeed = speed;
	}

	public double faceHeading() {
		return face;
	}

	/** The nav intent of the last {@link #drive} (debug). */
	public com.yourname.radaraddon.ai.ground.nav.GroundDriveIntent lastIntent() {
		return lastIntent;
	}

	/** One tick: nav → (cap) → driver. {@code own} was filled by {@code GroundNavLink.feed} this tick. */
	public void drive(GroundNavState own, GroundContact[] contacts, int nContacts, GroundNavBudget budget, long gameTime, boolean marching) {
		pilot.roadBase = marching ? cap : Double.NaN;
		if (GroundNavLink.driverBusy(shipId)) pilot.follower.touchProgress(budget.tick);
		com.yourname.radaraddon.ai.ground.nav.GroundDriveIntent in = pilot.tick(own, contacts, nContacts, budget);
		if (!marching) GroundNavBridge.cap(in, cap);
		lastIntent = in;
		GroundRoute r = pilot.route();
		if (r != lastRoute) {
			lastRoute = r;
			GroundNavLink.replanned(shipId);
		}
		boolean standing = pilot.mode == GroundNavPilot.IDLE || pilot.mode == GroundNavPilot.ARRIVED || pilot.mode == GroundNavPilot.FAILED;
		if (!Double.isNaN(backX) && standing) {
			GroundNavLink.back(shipId, backX, backZ, backSpeed, gameTime);   // GV-11: backing out, front to the threat
		} else if (!Double.isNaN(face) && standing && pilot.local.canPivotTo(own, face, pilot.map)) {
			// GV-13: only when the hull corners clear the walls all the way round (bench tac_duel_urban: the 30° angled stance pivoted an
			// 8 × 5 m hull into the corner houses of a 12 m street and wedged it for the rest of the fight)
			GroundNavLink.face(shipId, face, gameTime);
		} else {
			GroundNavLink.post(shipId, in, own, pilot.arrived(), gameTime);
		}
	}
}
