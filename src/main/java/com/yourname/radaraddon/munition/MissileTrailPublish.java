package com.yourname.radaraddon.munition;

import com.yourname.radaraddon.ActiveMissileIndex;
import com.yourname.radaraddon.ActiveMissileSnap;
import com.yourname.radaraddon.deadlystrike.FoxGuideLog;
import com.yourname.radaraddon.flight.MunitionKinematics;
import com.yourname.radaraddon.munition.runtime.net.MunitionNetwork;
import com.yourname.radaraddon.munition.runtime.net.MunitionTrailHint;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.List;

/**
 * Publishes powered-missile positions on the munition channel so the client renderer
 * can draw exhaust outside loaded chunks. Does not adopt MunitionRuntime.
 */
public final class MissileTrailPublish {
	public static final double VIEW = 2000.0;
	private static long lastLog;

	private MissileTrailPublish() {}

	public static void tick(ServerLevel level) {
		if (level == null || level.getGameTime() % 2L != 0L) {
			return;
		}
		List<ServerPlayer> players = level.players();
		if (players.isEmpty()) {
			return;
		}
		int sent = 0;
		int far = 0;
		int skipped = 0;
		for (ServerPlayer player : players) {
			if (player == null) {
				continue;
			}
			Vec3 eye = player.position();
			List<ActiveMissileSnap> near = ActiveMissileIndex.query(level, eye, VIEW);
			if (near.isEmpty()) {
				continue;
			}
			List<MunitionTrailHint> hints = new ArrayList<>(Math.min(near.size(), 64));
			for (ActiveMissileSnap snap : near) {
				if (hints.size() >= 64) {
					break;
				}
				Entity e = ActiveMissileIndex.resolve(level, snap.id());
				if (!exhaustMissile(e)) {
					skipped++;
					continue;
				}
				Vec3 pos = MunitionKinematics.worldPos(e);
				double dist = eye.distanceTo(pos);
				if (dist > VIEW) {
					continue;
				}
				if (dist > 96.0) {
					far++;
				}
				hints.add(new MunitionTrailHint(e.getUUID(), pos.x, pos.y, pos.z, true));
			}
			if (hints.isEmpty()) {
				continue;
			}
			MunitionNetwork.sendTrails(player, level, hints);
			sent += hints.size();
		}
		// #region agent log
		long now = System.currentTimeMillis();
		if (sent > 0 && now - lastLog >= 1500L) {
			lastLog = now;
			FoxGuideLog.emit("H4", "MissileTrailPublish.tick", "sent",
					"{\"sent\":" + sent + ",\"far\":" + far + ",\"skip\":" + skipped + "}");
		}
		// #endregion
	}

	private static boolean exhaustMissile(Entity e) {
		if (e == null || !e.isAlive() || e.isRemoved()) {
			return false;
		}
		String n = e.getClass().getName().toLowerCase();
		if (n.contains("bomb") || n.contains("shell") || n.contains("shrapnel")
				|| n.contains("countermeasure") || n.contains("rocketstanshe")) {
			return false;
		}
		if (!(n.contains("missile") || n.contains("agm") || n.contains("cruise")
				|| n.contains("ordinance") || n.contains("antitank"))) {
			return false;
		}
		return MissileBurnout.showExhaust(e);
	}
}
