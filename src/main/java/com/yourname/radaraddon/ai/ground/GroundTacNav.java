package com.yourname.radaraddon.ai.ground;

import com.yourname.radaraddon.ai.ground.nav.GroundContact;
import com.yourname.radaraddon.ai.ground.nav.GroundNavBudget;
import com.yourname.radaraddon.ai.ground.nav.GroundNavPilot;
import com.yourname.radaraddon.ai.ground.nav.GroundNavState;
import com.yourname.radaraddon.ai.ground.nav.GroundRoute;
import com.yourname.radaraddon.ai.ground.nav.GroundSpacing;
import com.yourname.radaraddon.ai.ground.tac.GroundObs;
import com.yourname.radaraddon.ai.ground.tac.GroundTrack;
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
	private boolean approaching;
	private double approachSpeed, resumeX = Double.NaN, resumeZ;
	private final GroundSpacing spacing = new GroundSpacing();
	private GroundContact[] traffic = new GroundContact[0], nearby = new GroundContact[0];
	private com.yourname.radaraddon.ai.ground.nav.GroundDriveIntent lastIntent;

	public GroundTacNav(long shipId, GroundNavPilot pilot) {
		this.shipId = shipId;
		this.pilot = pilot;
	}

	/** Keep just one navigator and one reservation. Orders from the platoon are
	 * remembered while a vehicle closes, then resumed when contact is lost. */
	public void approach(boolean active, boolean newLeg, double x, double z, double speed) {
		if (!active) {
			if (!approaching) return;
			approaching = false;
			if (Double.isFinite(resumeX)) goTo(resumeX, resumeZ);
			else pilot.halt();
			return;
		}
		if (!approaching) {
			resumeX = driving() ? pilot.goalX : Double.NaN;
			resumeZ = pilot.goalZ;
		}
		if (speed == 0 && (!approaching || approachSpeed != 0)) {
			pilot.halt();
			GroundNavLink.replanned(shipId);
		} else if (newLeg && speed > 0) {
			pilot.goTo(x, z);
			GroundNavLink.replanned(shipId);
		}
		approachSpeed = speed;
		approaching = true;
	}

	@Override
	public void goTo(double x, double z) {
		if (approaching) {
			resumeX = x;
			resumeZ = z;
			return;
		}
		pilot.goTo(x, z);
		GroundNavLink.replanned(shipId);
	}

	@Override
	public void halt() {
		if (approaching) {
			resumeX = Double.NaN;
			return;
		}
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

	/** Use nearby game objects as physical obstacles even for a driver-only model. */
	boolean giveSpace(GroundNavState own, GroundContact[] friends, int n, GroundObs[] obs, int count,
			GroundNavBudget budget, long now, boolean immobile) {
		if (immobile || approaching && approachSpeed == 0 || Double.isFinite(backX) || GroundNavLink.driverBusy(shipId)) {
			spacing.reset();
			return false;
		}
		int used = 0;
		for (int i = 0; i < count; i++) {
			GroundObs o = obs[i];
			if (o.kind != GroundTrack.FOOT && o.kind != GroundTrack.VEHICLE) continue;
			if (o.kind == GroundTrack.VEHICLE && o.id == shipId) continue;
			if (Math.abs(o.y - own.y) > 4.0 + o.height * 0.5 || Math.abs(o.x - own.x) > 36 || Math.abs(o.z - own.z) > 36) continue;
			if (nearby.length < count) {
				nearby = new GroundContact[count];
				for (int j = 0; j < count; j++) nearby[j] = new GroundContact();
			}
			GroundContact c = nearby[used++];
			c.kind = GroundContact.OTHER;
			c.x = o.x;
			c.z = o.z;
			c.vx = o.vx;
			c.vz = o.vz;
			c.radius = o.radius;
		}
		if (used == 0) {
			spacing.reset();
			return false;
		}
		if (traffic.length < used + n) traffic = new GroundContact[nearby.length + friends.length];
		System.arraycopy(nearby, 0, traffic, 0, used);
		System.arraycopy(friends, 0, traffic, used, n);
		var move = spacing.step(pilot, own, traffic, used + n, budget, now);
		if (move == null) return false;
		lastIntent = move;
		GroundNavLink.post(shipId, move, own, false, now);
		return true;
	}

	/** One tick: nav → (cap) → driver. {@code own} was filled by {@code GroundNavLink.feed} this tick. */
	public void drive(GroundNavState own, GroundContact[] contacts, int nContacts, GroundNavBudget budget, long gameTime, boolean marching) {
		if (approaching && approachSpeed == 0) {
			GroundPilots.post(shipId, GroundDriveIntent.STOP, gameTime);
			return;
		}
		pilot.roadBase = marching && !approaching ? cap : Double.NaN;
		if (GroundNavLink.driverBusy(shipId)) pilot.follower.touchProgress(budget.tick);
		com.yourname.radaraddon.ai.ground.nav.GroundDriveIntent in = pilot.tick(own, contacts, nContacts, budget);
		if (approaching) GroundNavBridge.cap(in, approachSpeed);
		else if (!marching) GroundNavBridge.cap(in, cap);
		lastIntent = in;
		GroundRoute r = pilot.route();
		if (r != lastRoute) {
			lastRoute = r;
			GroundNavLink.replanned(shipId);
		}
		boolean standing = pilot.mode == GroundNavPilot.IDLE || pilot.mode == GroundNavPilot.ARRIVED || pilot.mode == GroundNavPilot.FAILED;
		if (!approaching && !Double.isNaN(backX) && standing) {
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
