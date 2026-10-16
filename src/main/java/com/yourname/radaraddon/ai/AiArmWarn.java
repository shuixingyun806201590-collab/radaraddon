package com.yourname.radaraddon.ai;

import com.yourname.radaraddon.ActiveMissileIndex;
import com.yourname.radaraddon.munitions.AiCombatMass;
import com.yourname.radaraddon.vs2.VsPhysics;
import com.yourname.radaraddon.vs2.VsShipCache;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * PL004-W5 D 段：玩家所在的船（非 AI 船）被反辐射弹盯上时，给该玩家一条动作栏"反辐射弹来袭 · 扇区 N"。
 * 去重按玩家存：同一枚弹只提示一次；弹消失或 60 秒后清，玩家下线清。不改 RWR 编码。
 */
public final class AiArmWarn {
	public static final int EVERY = 10;
	public static final long FORGET_TICKS = 20L * 60L;
	/** 站在甲板上：舰体世界盒外扩这么多格仍算在船上。 */
	private static final double DECK_MARGIN = 4.0;

	/** 玩家 → (导弹 → 提示拍)。 */
	private static final ConcurrentHashMap<UUID, ConcurrentHashMap<UUID, Long>> SHOWN = new ConcurrentHashMap<>();

	private AiArmWarn() {
	}

	public static void tickPlayers(ServerLevel level, long now) {
		if (level == null) return;
		for (ServerPlayer player : level.players()) {
			if (player == null || player.isRemoved()) continue;
			prune(level, player.getUUID(), now);
			long shipId = shipOf(level, player);
			if (shipId <= 0L || AiCombatMass.isTaovAi(shipId)) continue;
			VsShipCache.CachedShip ship = VsShipCache.get(level, shipId).orElse(null);
			if (ship == null) continue;
			ArmThreat threat = AiArmThreat.scan(level, shipId, ship.pos(), ship.vel(), now);
			if (threat == null) continue;
			if (!firstTime(player.getUUID(), threat.missileUuid(), now)) continue;
			player.displayClientMessage(Component.literal(text(threat)), true);
		}
	}

	public static String text(ArmThreat threat) {
		return "反辐射弹来袭 · 扇区 " + threat.sector8();
	}

	/** @return true 表示这枚弹对这个玩家是第一次提示（并记下）。 */
	public static boolean firstTime(UUID player, UUID missile, long now) {
		if (player == null || missile == null) return false;
		ConcurrentHashMap<UUID, Long> seen = SHOWN.computeIfAbsent(player, k -> new ConcurrentHashMap<>());
		return seen.putIfAbsent(missile, now) == null;
	}

	private static void prune(ServerLevel level, UUID player, long now) {
		ConcurrentHashMap<UUID, Long> seen = SHOWN.get(player);
		if (seen == null || seen.isEmpty()) return;
		for (Map.Entry<UUID, Long> e : seen.entrySet()) {
			long at = e.getValue();
			if (now - at >= FORGET_TICKS || now < at || ActiveMissileIndex.resolve(level, e.getKey()) == null) {
				seen.remove(e.getKey());
			}
		}
		if (seen.isEmpty()) SHOWN.remove(player, seen);
	}

	/** 乘坐（座椅在船上）或站在船上（脚下格属于船 / 在舰体世界盒内）。 */
	static long shipOf(ServerLevel level, ServerPlayer player) {
		Entity vehicle = player.getVehicle();
		if (vehicle != null) {
			long id = VsPhysics.shipId(VsPhysics.shipAt(level, vehicle.blockPosition()));
			if (id > 0L) return id;
		}
		long id = VsPhysics.shipId(VsPhysics.shipAt(level, player.blockPosition()));
		if (id > 0L) return id;
		Vec3 at = player.position();
		long best = 0L;
		double bestD = Double.MAX_VALUE;
		for (VsShipCache.CachedShip ship : VsShipCache.all(level)) {
			if (ship == null || ship.pos() == null) continue;
			Vec3 c = ship.pos();
			if (Math.abs(at.x - c.x) > ship.dx() / 2.0 + DECK_MARGIN) continue;
			if (Math.abs(at.y - c.y) > ship.dy() / 2.0 + DECK_MARGIN) continue;
			if (Math.abs(at.z - c.z) > ship.dz() / 2.0 + DECK_MARGIN) continue;
			double d = at.distanceToSqr(c);
			if (d < bestD) {
				bestD = d;
				best = ship.id();
			}
		}
		return best;
	}

	public static void forget(UUID player) {
		if (player != null) SHOWN.remove(player);
	}

	public static void clearAll() {
		SHOWN.clear();
	}
}
