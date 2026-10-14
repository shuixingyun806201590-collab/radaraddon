package com.yourname.radaraddon.ai;

import com.yourname.radaraddon.blueprint.BlueprintIO;
import com.yourname.radaraddon.compat.taov.TaovAllyIff;
import com.yourname.radaraddon.deadlystrike.DsMissileShipAirframe;
import com.yourname.radaraddon.munitions.AiCombatMass;
import com.yourname.radaraddon.vs2.VS2ReflectionHelper;
import com.yourname.radaraddon.vs2.VsShipCache;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.phys.Vec3;

/**
 * 导弹船索敌探针：把范围内每艘船的距离/合法/有人站船打成短 JSON。顶层类。
 */
public final class AiMissilePickDump {

	private AiMissilePickDump() {
	}

	public static String json(ServerLevel level, Vec3 origin, long myId, double min, double max) {
		if (level == null || origin == null) {
			return "{\"ships\":0,\"legal\":0,\"pick\":0}";
		}
		BlockPos hint = BlockPos.containing(origin.x, origin.y, origin.z);
		long pick = AiMissileTargeting.pickBvrShip(level, hint, myId, min, max);
		int ships = 0;
		int legal = 0;
		int occupied = 0;
		double nearest = -1.0;
		StringBuilder rows = new StringBuilder();
		for (VsShipCache.CachedShip ship : VsShipCache.all(level)) {
			if (ship == null || ship.id() <= 0L || ship.pos() == null) {
				continue;
			}
			ships++;
			double d = hypot(origin, ship.pos());
			if (nearest < 0.0 || d < nearest) {
				nearest = d;
			}
			boolean ok = ship.id() != myId
					&& AiMissileTargeting.stillLegalBvr(level, hint, myId, ship.id(), min, max);
			if (ok) {
				legal++;
			}
			Object vs = VS2ReflectionHelper.getShipById(level, ship.id());
			boolean occ = BlueprintIO.hasPlayerOnShip(level, vs);
			if (occ) {
				occupied++;
			}
			if (rows.length() > 0) {
				rows.append(';');
			}
			if (rows.length() < 280) {
				rows.append(ship.id()).append('@').append(Math.round(d))
						.append(ok ? "L" : "x")
						.append(occ ? "P" : "")
						.append(DsMissileShipAirframe.around(level, ship) ? "M" : "")
						.append(AiCombatMass.isTaovAi(ship.id()) ? "A" : "")
						.append(TaovAllyIff.isSameTeamOrAlly(level, myId, ship.id()) ? "F" : "");
			}
		}
		return "{\"ships\":" + ships + ",\"legal\":" + legal + ",\"occ\":" + occupied
				+ ",\"pick\":" + pick + ",\"near\":" + Math.round(nearest)
				+ ",\"my\":" + myId + ",\"rows\":\"" + esc(rows.toString()) + "\"}";
	}

	public static long playerShip(ServerLevel level, ServerPlayer player) {
		if (level == null || player == null) {
			return 0L;
		}
		Object at = VS2ReflectionHelper.getShipManagingPos(level,
				BlockPos.containing(player.getX(), player.getY() - 0.1, player.getZ()));
		if (at == null) {
			at = VS2ReflectionHelper.getShipManagingPos(level, BlockPos.containing(player.position()));
		}
		return at == null ? 0L : VS2ReflectionHelper.getShipId(at);
	}

	private static double hypot(Vec3 a, Vec3 b) {
		return Math.hypot(a.x - b.x, a.z - b.z);
	}

	private static String esc(String s) {
		if (s == null) {
			return "";
		}
		return s.replace("\\", "").replace("\"", "").replace("\n", " ");
	}
}
