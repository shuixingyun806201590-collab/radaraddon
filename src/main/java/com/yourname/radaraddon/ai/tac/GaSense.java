package com.yourname.radaraddon.ai.tac;

import com.yourname.radaraddon.ai.AiMissileTargeting;
import com.yourname.radaraddon.arena.ArenaAiTargeting;
import com.yourname.radaraddon.campaign.CampaignAiPilots;
import com.yourname.radaraddon.campaign.CampaignIntel;
import com.yourname.radaraddon.combat.TargetIff;
import com.yourname.radaraddon.compat.taov.TaovAllyIff;
import com.yourname.radaraddon.vs2.VsPhysics;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Ground / sea targets of the ground-attack AI (GA-1), nearest first, within SCAN m: VS hulls whose centre is under GROUND_AGL m above
 * the ground or the sea (the same legality as the old AI's missiles: AiMissileTargeting.stillLegalBvr - IFF, team, pool, jamming) and
 * players on foot or swimming there (stillLegalBvrPlayer: creative players count, user 10-25 "包括创造模式"; spectators, fake players and
 * friends do not). A player riding something is left to the hull. A campaign hull (CZ-1, CampaignAiPilots) takes the campaign's rule
 * instead of the IFF one: only players who are not exempt, and their VS vehicles, near its stronghold; never the campaign's own units.
 * Top-level class.
 */
final class GaSense {
	static final double SCAN = 5000, GROUND_AGL = 25, FOOT_AGL = 6, MIN_SPAN = CampaignIntel.MIN_TARGET_SPAN, MIN_RANGE = 50;
	/** Player velocity estimate (playerVel): smoothing a tick, fastest believable motion (m/s), ticks after which a sighting is stale. */
	static final double PLAYER_SMOOTH = 0.5, PLAYER_JUMP = 60;
	static final long PLAYER_FORGET = 100;
	/** UUID -> {game tick, x, y, z, vx, vy, vz} (m, m/s), server thread only. */
	private static final Map<UUID, double[]> PLAYER_TRACK = new HashMap<>();

	private GaSense() {
	}

	static List<GaTarget> scan(ServerLevel l, Object ship, long sid, Vec3 own) {
		List<GaTarget> out = new ArrayList<>();
		BlockPos brain = TacSense.brainPos(ship);
		if (brain == null || own == null) return out;
		boolean campaign = CampaignAiPilots.flies(sid);
		for (Object other : VsPhysics.allShips(l)) {
			long oid = VsPhysics.shipId(other);
			if (oid == sid || oid <= 0L || !VsPhysics.isShipInDimension(l, other)) continue;
			AABB box = VsPhysics.localBounds(other);
			if (box == null || Math.max(box.getXsize(), Math.max(box.getYsize(), box.getZsize())) < MIN_SPAN) continue;
			Vec3 op = VsPhysics.worldPos(other);
			if (op == null) continue;
			double d = op.distanceTo(own);
			if (d > SCAN || op.y - TacSense.ground(l, op.x, op.z) > GROUND_AGL) continue;
			if (campaign ? d < MIN_RANGE || !CampaignAiPilots.legalShip(l, sid, oid) : !AiMissileTargeting.stillLegalBvr(l, brain, sid, oid, MIN_RANGE, SCAN)) continue;
			out.add(new GaTarget(oid, null, op, VsPhysics.pointVelocity(other, op), d));
		}
		players(l, ship, brain, sid, own, out, campaign, false);
		out.sort(Comparator.comparingDouble(g -> g.dist));
		return out;
	}

	/** Helicopters scan AI hulls separately. Include occupied vehicles here without admitting neutral platforms. */
	static void players(ServerLevel l, Object ship, BlockPos brain, long sid, Vec3 own, List<GaTarget> out, boolean campaign, boolean heli) {
		List<?> players = ArenaAiTargeting.shouldOverride(sid, ship)
				? ArenaAiTargeting.collectEnemyPlayers(l, sid, ship, null, SCAN) : l.players();
		for (Object candidate : players) {
			if (!(candidate instanceof ServerPlayer pl) || !pl.isAlive() || pl.isSpectator()
					|| pl instanceof net.minecraftforge.common.util.FakePlayer || com.yourname.radaraddon.campaign.FilmMode.hidden(pl)) continue;
			if (heli && pl.isCreative() && !CampaignIntel.engageCreative(l)) continue;
			Vec3 pp = CampaignIntel.playerPos(pl);
			double d = pp.distanceTo(own);
			if (!Double.isFinite(d) || d > SCAN) continue;
			long id = CampaignIntel.playerShip(pl);
			boolean deck = false;
			if (id > 0) {
				if ((heli ? CampaignIntel.heliTargetShip(l, pl) : CampaignIntel.airTargetShip(l, pl)) == 0) {
					out.removeIf(g -> g.shipId == id);
					deck = CampaignIntel.deckPlayer(l, pl);
					if (!deck) continue;
				}
				if (new TargetIff(sid, 0).friendly(l, id)) continue;
				if (!deck) {
					if (heli && d <= HeliSense.AIR_SCAN && !HeliContacts.protectedCrew(l, sid, id)
							&& out.stream().noneMatch(g -> g.shipId == id)
							&& AiMissileTargeting.stillLegalBvr(l, brain, sid, id, MIN_RANGE, HeliSense.AIR_SCAN)) {
						Object hull = VsPhysics.loadedShipById(l, id);
						Vec3 at = hull == null ? null : VsPhysics.worldPos(hull);
						if (at != null) out.add(new GaTarget(id, null, at, VsPhysics.pointVelocity(hull, at), at.distanceTo(own)));
					}
					continue;
				}
			}
			if (pl.getVehicle() != null || !deck && !pl.isInWater() && pp.y - TacSense.ground(l, pp.x, pp.z) > FOOT_AGL) continue;
			if (campaign ? d < MIN_RANGE || !CampaignAiPilots.legalPlayer(l, sid, pl) : !AiMissileTargeting.stillLegalBvrPlayer(l, brain, sid, pl, MIN_RANGE, SCAN)) continue;
			out.add(new GaTarget(0L, pl.getUUID(), pp, playerVel(pl, l.getGameTime()), d));
		}
	}

	static final double CORRIDOR = 300, CORRIDOR_STEP = 20, CORRIDOR_RISE = 40, LOS_STEP = 10, LOS_SHORT = 15, BREAK_LOOK = 300;

	/** Least clearance over the ground along the next GaPlanner.DIVE_LOOK s of flight, every 0.5 s (TacSense.ground: loaded heights). */
	static double aglNear(ServerLevel l, TacV pos, TacV vel) {
		double least = pos.y - TacSense.ground(l, pos.x, pos.z);
		for (double s = 0.5; s <= GaPlanner.DIVE_LOOK + 1e-9; s += 0.5) {
			TacV at = pos.add(vel.scale(s));
			least = Math.min(least, at.y - TacSense.ground(l, at.x, at.z));
		}
		return least;
	}

	/**
	 * Terrain or a building in front (user 10-25 "前面有没有地形或者建筑遮挡"), from loaded MOTION_BLOCKING heights only (TacSense.ground):
	 * the line from us to the target dips under the ground short of the target, or the fly-over corridor beyond the target along
	 * heading (atan2(x, z)) rises more than CORRIDOR_RISE m above the target's ground within CORRIDOR m.
	 */
	static boolean blocked(ServerLevel l, Vec3 own, Vec3 tgt, double heading) {
		if (!clear(l, own, tgt)) return true;
		double base = TacSense.ground(l, tgt.x, tgt.z), sx = Math.sin(heading), sz = Math.cos(heading);
		for (double s = CORRIDOR_STEP; s <= CORRIDOR; s += CORRIDOR_STEP) {
			if (TacSense.ground(l, tgt.x + sx * s, tgt.z + sz * s) > base + CORRIDOR_RISE) return true;
		}
		return false;
	}

	/** The line from own to tgt stays over the loaded ground (MOTION_BLOCKING heights, every LOS_STEP m, the last LOS_SHORT m not checked). */
	static boolean clear(ServerLevel l, Vec3 own, Vec3 tgt) {
		double dx = tgt.x - own.x, dz = tgt.z - own.z, h = Math.hypot(dx, dz);
		int steps = Math.max(4, (int) (h / LOS_STEP));
		for (int i = 1; i < steps; i++) {
			double t = i / (double) steps;
			if (h * (1 - t) < LOS_SHORT) break;
			double x = own.x + dx * t, z = own.z + dz * t, y = own.y + (tgt.y - own.y) * t;
			if (TacSense.ground(l, x, z) > y) return false;
		}
		return true;
	}

	/** Side to break to off a blocked pass: +1 = heading + SIDE_BREAK, -1 = heading - SIDE_BREAK, whichever has the lower highest point. */
	static int breakSide(ServerLevel l, Vec3 at, double heading) {
		double[] high = new double[2];
		for (int k = 0; k < 2; k++) {
			double hd = heading + (k == 0 ? 1 : -1) * GaPlanner.SIDE_BREAK, sx = Math.sin(hd), sz = Math.cos(hd);
			high[k] = -1e9;
			for (double s = CORRIDOR_STEP; s <= BREAK_LOOK; s += CORRIDOR_STEP) high[k] = Math.max(high[k], TacSense.ground(l, at.x + sx * s, at.z + sz * s));
		}
		return high[1] < high[0] ? -1 : 1;
	}

	/** The target where it is now (positions in the scan are up to GaPilot.SCAN_EVERY ticks old); null when gone. */
	static GaTarget now(ServerLevel l, GaTarget g, Vec3 own) {
		if (g == null || own == null) return null;
		if (g.point) return GaTarget.point(g.pos, g.pos.distanceTo(own));
		if (g.shipId > 0) {
			Object s = VsPhysics.shipById(l, g.shipId);
			Vec3 p = s == null ? null : VsPhysics.worldPos(s);
			return p == null ? null : new GaTarget(g.shipId, null, p, VsPhysics.pointVelocity(s, p), p.distanceTo(own));
		}
		ServerPlayer pl = g.player == null ? null : (ServerPlayer) l.getPlayerByUUID(g.player);
		if (pl == null || !pl.isAlive() || pl.isSpectator() || com.yourname.radaraddon.campaign.FilmMode.hidden(pl)) return null;
		if (pl.isPassenger() || CampaignIntel.playerShip(pl) > 0 && !CampaignIntel.deckPlayer(l, pl)) return null;
		Vec3 at = CampaignIntel.playerPos(pl);
		return new GaTarget(0L, g.player, at, playerVel(pl, l.getGameTime()), at.distanceTo(own));
	}

	/**
	 * JH-1: a player's velocity (m/s) from where the server has seen them, not their deltaMovement: the client moves a player, so on the
	 * server a walking player's deltaMovement has no horizontal part and a standing one reads (0, -0.0784, 0) b/t, which led every round
	 * 1.6 m/s x its flight under the ground. Each new sighting moves the estimate PLAYER_SMOOTH of the way (per tick) to the measured motion;
	 * a jump faster than PLAYER_JUMP m/s (teleport, respawn) or a gap over PLAYER_FORGET ticks starts again from rest; on the ground no
	 * vertical motion.
	 */
	static Vec3 playerVel(ServerPlayer pl, long now) {
		Vec3 p = CampaignIntel.playerPos(pl);
		double[] t = PLAYER_TRACK.get(pl.getUUID());
		if (t == null || now - t[0] > PLAYER_FORGET || now < t[0]) {
			PLAYER_TRACK.put(pl.getUUID(), new double[]{now, p.x, p.y, p.z, 0, 0, 0});
			return Vec3.ZERO;
		}
		long dt = now - (long) t[0];
		if (dt > 0) {
			double vx = (p.x - t[1]) * 20.0 / dt, vy = (p.y - t[2]) * 20.0 / dt, vz = (p.z - t[3]) * 20.0 / dt;
			if (vx * vx + vy * vy + vz * vz > PLAYER_JUMP * PLAYER_JUMP) {
				t[4] = t[5] = t[6] = 0;
			} else {
				double k = 1 - Math.pow(1 - PLAYER_SMOOTH, dt);
				t[4] += (vx - t[4]) * k;
				t[5] += (vy - t[5]) * k;
				t[6] += (vz - t[6]) * k;
			}
			t[0] = now;
			t[1] = p.x;
			t[2] = p.y;
			t[3] = p.z;
		}
		if (pl.onGround()) t[5] = 0;
		if (PLAYER_TRACK.size() > 256) PLAYER_TRACK.values().removeIf(r -> now - r[0] > PLAYER_FORGET);
		return new Vec3(t[4], t[5], t[6]);
	}

	/** Server stop: no sightings carried into the next world. */
	static void forgetPlayers() {
		PLAYER_TRACK.clear();
	}
}
