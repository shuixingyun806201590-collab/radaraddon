package com.yourname.radaraddon.munitions;

import com.yourname.radaraddon.BreadMissileVsSafety;
import com.yourname.radaraddon.vs2.VS2ReflectionHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraftforge.fml.ModList;

import javax.annotation.Nullable;
import java.lang.reflect.Method;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * TAOV 0.7.21 的 HUD 跳字和任务贡献走 {@code ProjectileTracker}，
 * 只认带 {@code source_ship_id} 的弹。本模组爆炸多数是 {@code explode(null)}，
 * 等效质量扣了血条也不会进贡献。命中 AI 时按这次扣掉的质量补记。
 */
public final class TaovHitCredit {

	private static volatile boolean resolved;
	private static volatile boolean present;
	private static Method notifyDamage;
	private static Method dragBy;
	private static Method addContribution;
	private static Method playerKey;
	private static Method trackerGet;
	private static Method trackerUpdate;
	private static Method timeNow;
	private static Method infoOf;

	private TaovHitCredit() {}

	public static void note(ServerLevel level, long victimShipId, @Nullable Entity source, double mass) {
		if (level == null || level.isClientSide() || victimShipId <= 0L) return;
        if(com.yourname.radaraddon.campaign.CampaignBodies.member(level,victimShipId))return;
		try {
			com.yourname.radaraddon.strike.BomberRaidOps.noteHit(level, victimShipId, source);
		} catch (Throwable ignored) {
		}
		if (mass < 1.0) return;
		if (!VS2ReflectionHelper.isLiveMinecraftLevel(level)) return;
		if (!ensure()) return;
		try {
			ServerPlayer owner = ownerOf(source);
			long attackerShip = attackerShip(source, owner, victimShipId);
			@SuppressWarnings("unchecked")
			List<ServerPlayer> crew = attackerShip > 0L
					? (List<ServerPlayer>) dragBy.invoke(null, attackerShip, level)
					: List.of();
			if (crew == null) crew = List.of();
			if (attackerShip > 0L && !crew.isEmpty()) {
				notifyDamage.invoke(null, level, attackerShip, mass);
			} else if (owner != null) {
				Object tracker = trackerGet.invoke(null, owner.getUUID());
				if (tracker != null) {
					trackerUpdate.invoke(tracker, mass, (long) timeNow.invoke(null));
				}
				crew = List.of(owner);
			}
			if (crew.isEmpty()) return;
			Object ship = VS2ReflectionHelper.getLoadedShipById(level, victimShipId);
			if (ship == null) ship = VS2ReflectionHelper.getShipById(level, victimShipId);
			if (ship == null) return;
			double each = mass / crew.size();
			Map<String, Double> contrib = new HashMap<>();
			for (ServerPlayer player : crew) {
				if (player == null) continue;
				Object key = playerKey.invoke(null, player);
				if (!(key instanceof String s) || s.isBlank() || "none".equals(s)) continue;
				contrib.merge(s, each, Double::sum);
			}
			if (!contrib.isEmpty()) {
				addContribution.invoke(null, ship, contrib);
			}
		} catch (Throwable ignored) {
		}
	}

	private static long attackerShip(@Nullable Entity source, @Nullable ServerPlayer owner, long victimShipId) {
		long id = 0L;
		if (source != null) {
			id = BreadMissileVsSafety.launchShipId(source);
			if (id <= 0L) id = source.getPersistentData().getLong("launch_ship");
		}
		if ((id <= 0L || id == victimShipId) && owner != null && infoOf != null) {
			try {
				Object raw = infoOf.invoke(null, owner);
				if (raw instanceof Number n) id = n.longValue();
			} catch (Throwable ignored) {
			}
		}
		if (id == victimShipId) return 0L;
		return id;
	}

	@Nullable
	private static ServerPlayer ownerOf(@Nullable Entity source) {
		if (source instanceof ServerPlayer player) return player;
		if (source instanceof Projectile projectile && projectile.getOwner() instanceof ServerPlayer player) {
			return player;
		}
		if (source == null) return null;
		try {
			Method m = source.getClass().getMethod("getOwner");
			Object owner = m.invoke(source);
			if (owner instanceof ServerPlayer player) return player;
		} catch (Throwable ignored) {
		}
		return null;
	}

	private static boolean ensure() {
		if (resolved) return present;
		synchronized (TaovHitCredit.class) {
			if (resolved) return present;
			resolved = true;
			try {
				if (ModList.get() == null || !ModList.get().isLoaded("taov_core")) return false;
				Class<?> tracker = Class.forName("com.verr1.taov.misc.track.ProjectileTracker");
				notifyDamage = tracker.getMethod("notifyDamageNumbers", net.minecraft.world.level.Level.class, long.class, double.class);
				dragBy = tracker.getMethod("dragBy", long.class, ServerLevel.class);
				addContribution = tracker.getMethod("addContribution",
						org.valkyrienskies.core.api.ships.ServerShip.class, Map.class);
				try {
					infoOf = tracker.getMethod("info", Entity.class);
				} catch (Throwable ignored) {
				}
				Class<?> server = Class.forName("com.verr1.taov.misc.track.ProjectileTrackerServer");
				trackerGet = server.getMethod("getTracker", java.util.UUID.class);
				trackerUpdate = server.getMethod("update", double.class, long.class);
				Class<?> teams = Class.forName("com.verr1.taov.util.TaovTeamUtils");
				playerKey = teams.getMethod("getPlayerDataKey", ServerPlayer.class);
				Class<?> clock = Class.forName("com.verr1.taov.workers.TimeCache");
				timeNow = clock.getMethod("time");
				present = true;
			} catch (Throwable ignored) {
				present = false;
			}
			return present;
		}
	}
}
