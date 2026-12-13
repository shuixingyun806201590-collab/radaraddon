package com.yourname.radaraddon.ai.ground;

import com.yourname.radaraddon.ai.ground.nav.GroundRoute;
import com.yourname.radaraddon.ai.ground.tac.GroundMemory;
import com.yourname.radaraddon.ai.ground.tac.GroundTacStatusLine;
import com.yourname.radaraddon.debug.WorldTelemetry;

/**
 * GV-21 P4 (user 11-14: "坦克在城市里面机动还是很拉跨", and latest.log said nothing about what the tanks did): after each AI ground unit's
 * tick, one {@link GroundTacStatusLine} into the world telemetry ({@code saves/<world>/radaraddon/telemetry}, never latest.log) every
 * {@link #PERIOD} ticks per hull (staggered by ship id), and at once when its mode changes, it fires a round or takes a hit. Server
 * thread; top-level; nothing when the telemetry is off.
 */
public final class GroundTacTelemetry {
	/** Ticks between the periodic lines of one hull (2 s). */
	public static final int PERIOD = 40;

	private GroundTacTelemetry() {
	}

	public static void sample(GroundTacUnit u, long gameTime) {
		if (!WorldTelemetry.enabled()) return;
		GroundMemory m = u.tac.memory;
		long shots = u.tac.shots + u.tac.missiles;
		long hit = u.picture.hitTick;
		String ev = null;
		if (m.mode != u.telMode) ev = "mode";
		else if (shots != u.telShots) ev = "shot";
		else if (hit != u.telHit && hit != Long.MIN_VALUE) ev = "hit";
		else if (Math.floorMod(gameTime + u.shipId, PERIOD) == 0) ev = "tick";
		u.telMode = m.mode;
		u.telShots = shots;
		u.telHit = hit;
		if (ev == null) return;
		GroundRoute r = u.pilot.route();
		boolean rcws = u.rcws != null;
		int ammo = rcws ? u.rcws.ammo() : u.gun.ammo();
		String state = u.driverOnly() ? "driver-only" : rcws ? u.rcws.blockReason() : u.gun.blockReason();
		String line = GroundTacStatusLine.json(ev, u.shipId, u.label, u.picture, m, u.tac.order, u.tac.rules, gameTime, u.pilot.mode,
				r == null ? -1 : r.status, r == null ? Double.NaN : r.length(), u.pilot.follower.progress, u.pilot.partial, u.pilot.stuckEventsTotal,
				ammo, state, (int) shots);
		WorldTelemetry.appendWorldLine(line);
	}
}
