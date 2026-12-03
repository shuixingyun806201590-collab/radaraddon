package com.yourname.radaraddon.munitions;

import com.yourname.radaraddon.network.NukeSpectaclePacket;
import com.yourname.radaraddon.network.RadarAddonNetwork;
import com.yourname.radaraddon.BreadMissileVsSafety;
import com.yourname.radaraddon.munition.runtime.net.MunitionNetwork;
import com.yourname.radaraddon.munition.runtime.net.MunitionSyncPolicy;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.phys.Vec3;

import javax.annotation.Nullable;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 常规弹药远距演出：与核弹同一条 S2C 包（kind 区分），客户端自绘+无衰减爆音。
 */
public final class WeaponSpectacle {

	public static final byte NUKE = 0;
	public static final byte LARGE = 1;
	public static final byte MEDIUM = 2;
	public static final byte SMALL = 3;
	/** 激光炸弹。爆音只用 jdam_explode_near / jdam_explode_far，不走导弹爆音。 */
	public static final byte JDAM = 4;
	/** 普通航弹。近/远爆与激光炸弹同一对音效，火球仍按大炸弹。 */
	public static final byte HANGDAN = 5;

	private static final ConcurrentHashMap<Long, Long> DEDUPE = new ConcurrentHashMap<>();
	private static boolean blastLogged;

	private WeaponSpectacle() {}

	public static void from(LevelAccessor world, double x, double y, double z, @Nullable Entity src) {
		if (src != null && !WeaponFxGate.isOurWeapon(src)) {
			return;
		}
		if (src != null) {
			try {
				com.yourname.radaraddon.FcrStrikeTracker.notifyImpact(src, new Vec3(x, y, z));
			} catch (Throwable ignored) {
			}
		}
		byte kind = kindOf(src);
		broadcastFrom(world, x, y, z, kind, powerOf(src, kind), true, src);
	}

	public static void fromClass(LevelAccessor world, double x, double y, double z, @Nullable String className) {
		if (className == null || !className.contains("com.yourname.radaraddon")) {
			return;
		}
		byte kind = kindOfName(className);
		broadcast(world, x, y, z, kind, powerOfName(className, kind));
	}

	public static void broadcast(LevelAccessor world, double x, double y, double z, byte kind) {
		broadcast(world, x, y, z, kind, powerOfKind(kind));
	}

	public static void broadcast(LevelAccessor world, double x, double y, double z, byte kind, float power) {
		broadcast(world, x, y, z, kind, power, true);
	}

	/** A weapon-specific sound can replace the two generic audio layers without changing effects. */
	public static void broadcast(LevelAccessor world, double x, double y, double z, byte kind, float power,
			boolean playAudio) {
		broadcastFrom(world, x, y, z, kind, power, playAudio, null);
	}

	private static void broadcastFrom(LevelAccessor world, double x, double y, double z, byte kind, float power,
			boolean playAudio, @Nullable Entity source) {
		if (!(world instanceof ServerLevel sl) || sl.isClientSide()) return;
		if (!Double.isFinite(x) || !Double.isFinite(y) || !Double.isFinite(z)) return;
		long tick = sl.getGameTime();
		long key = BlockPos.asLong((int) Math.floor(x), (int) Math.floor(y), (int) Math.floor(z));
		Long prev = DEDUPE.put(key, tick);
		if (prev != null && tick - prev <= 4L) return;
		if (DEDUPE.size() > 256) {
			DEDUPE.entrySet().removeIf(e -> tick - e.getValue() > 4L);
		}
		if (kind == NUKE) com.yourname.radaraddon.weather.server.RegionalWeatherServer.nuclear(sl, x, y, z, power);
		double range = rangeOf(kind);
		double r2 = range * range;
		Vec3 at = new Vec3(x, y, z);
		NukeSpectaclePacket pkt = new NukeSpectaclePacket(x, y, z, kind, playAudio);
		long carrier = source == null ? 0 : BreadMissileVsSafety.launchShipId(source);
		for (ServerPlayer p : sl.players()) {
			double distance = com.yourname.radaraddon.vs2.VsPhysics.viewerPosition(p).distanceToSqr(at);
			if (distance <= r2) {
				RadarAddonNetwork.sendToClient(p, pkt);
			} else if (kind != NUKE && source != null && MunitionSyncPolicy.interval(distance, true) != 0
					&& ((source instanceof net.minecraft.world.entity.projectile.Projectile round && round.getOwner() == p)
					|| (carrier > 0 && MunitionNetwork.mountedShip(p) == carrier))) {
				RadarAddonNetwork.sendToClient(p, new NukeSpectaclePacket(x, y, z, kind, false));
			}
		}
		// SMALL（空空/火箭等）只走 spectacle 火球。Warium 冲击环+破片会在齐射后把客户端粒子堆满十几秒。
		if (kind != NUKE && kind != SMALL) {
			try {
				WariumBlastFx.trigger(sl, x, y, z, power, range, playAudio && kind != JDAM);
			} catch (Throwable t) {
				if (!blastLogged) {
					blastLogged = true;
					com.yourname.radaraddon.RadarAddonMod.LOGGER.error("[radaraddon] blast fx skipped", t);
				}
			}
		}
	}

	/** 纯演出（火球 + 远距爆音 + 冲击环）：不伤人、不击退、不破块，不去重。战役部件殉爆用。 */
	public static void visualOnly(ServerLevel sl, double x, double y, double z, byte kind, float power) {
		if (sl == null || !Double.isFinite(x) || !Double.isFinite(y) || !Double.isFinite(z)) return;
		if (kind == NUKE) com.yourname.radaraddon.weather.server.RegionalWeatherServer.nuclear(sl, x, y, z, power);
		double range = rangeOf(kind);
		Vec3 at = new Vec3(x, y, z);
		NukeSpectaclePacket pkt = new NukeSpectaclePacket(x, y, z, kind);
		for (ServerPlayer p : sl.players()) {
			if (com.yourname.radaraddon.vs2.VsPhysics.viewerPosition(p).distanceToSqr(at) > range * range) continue;
			RadarAddonNetwork.sendToClient(p, pkt);
		}
		if (kind != NUKE && kind != SMALL) WariumBlastFx.sendFx(sl, x, y, z, power, range);
	}

	public static float powerOf(@Nullable Entity src, byte kind) {
		if (src != null) {
			try {
				float ai = TaovHeBlast.aiHePower(src, -1.0F);
				if (ai > 0.0F) return ai;
			} catch (Throwable ignored) {
			}
			if (src instanceof com.yourname.radaraddon.bread.entity.Kh101CruisemissileEntity)
				return com.yourname.radaraddon.bread.entity.Kh101CruisemissileEntity.HE_POWER;
			return powerOfName(src.getClass().getName(), kind);
		}
		return powerOfKind(kind);
	}

	public static float powerOfName(@Nullable String n, byte kind) {
		if (n == null) return powerOfKind(kind);
		n = n.toLowerCase();
		if (n.contains("penetrator") || n.contains("earthpenetrator")) return TaovHeBlast.PENETRATOR_POWER;
		if (n.contains("jdam2")) return TaovHeBlast.JDAM2_POWER;
		if (n.contains("jdam")) return TaovHeBlast.JDAM1_POWER;
		if (n.contains("highresistance")) return TaovHeBlast.HIGHRES_POWER;
		if (n.contains("cluster")) return TaovHeBlast.CLUSTER_POWER;
		if (n.contains("navalhe") || n.contains("naval_he")) {
			return TaovHeBlast.NAVAL_HE_POWER;
		}
		if (n.contains("navalap") || n.contains("naval_ap")) {
			return TaovHeBlast.VLS_POWER;
		}
		if (n.contains("groundmissile") || n.contains("ordinance") || n.contains("cruisemissile") || n.contains("vls")) return TaovHeBlast.VLS_POWER;
		if (n.contains("torpedo")) return TaovHeBlast.TORPEDO_POWER;
		if (n.contains("farmissile")) return 18.0F;
		if (n.contains("closemissile")) return 16.0F;
		if (n.contains("mediumbomb") || n.contains("medium_bomb")) return TaovHeBlast.MEDIUM_BOMB_POWER;
		if (n.contains("agm2")) return TaovHeBlast.AGM2_POWER;
		if (n.contains("cannonmissile")) return TaovHeBlast.AGM2_POWER;
		if (n.contains("agm") || n.contains("guidedshell")) return TaovHeBlast.AGM1_POWER;
		if (n.contains("glide") || n.contains("heavyrocket")) return 10.0F;
		if (n.contains("little")) return TaovHeBlast.LITTLE_BOMB_POWER;
		if (n.contains("bomb")) return TaovHeBlast.HEAVY_BOMB_POWER;
		if (n.contains("rocket")) return 6.0F;
		return powerOfKind(kind);
	}

	public static float powerOfKind(byte kind) {
		return switch (kind) {
			case NUKE -> 36.0F;
			case LARGE -> 22.0F;
			case MEDIUM -> 14.0F;
			case HANGDAN -> 22.0F;
			default -> 8.0F;
		};
	}

	public static double rangeOf(byte kind) {
		return switch (kind) {
			case NUKE -> 4000.0;
			case LARGE -> 3200.0;
			case MEDIUM -> 2600.0;
			case JDAM -> 2600.0;
			case HANGDAN -> 3200.0;
			default -> 2000.0;
		};
	}

	public static byte kindOf(@Nullable Entity src) {
		if (src == null) return MEDIUM;
		if (src instanceof com.yourname.radaraddon.fleet.FleetCruisemissileEntity fleet
				&& fleet.round() == com.yourname.radaraddon.fleet.FleetRound.KH58) {
			return HANGDAN;
		}
		return kindOfName(src.getClass().getName());
	}

	public static byte kindOfName(@Nullable String n) {
		if (n == null) return MEDIUM;
		n = n.toLowerCase();
		if (n.contains("nuclear") || n.contains("nuke")) return NUKE;
		if (n.contains("jdam")) return JDAM;
		if (n.contains("cruise") || n.contains("cluster") || n.contains("firebomb")
				|| n.contains("groundmissile") || n.contains("ordinance")
				|| n.contains("navalhe") || n.contains("naval_he")
				|| n.contains("navalap") || n.contains("naval_ap")
				|| (n.contains("bomb") && !n.contains("little") && !n.contains("jdam"))) {
			return LARGE;
		}
		if (n.contains("heavyrocket") || n.contains("cannonmissile") || n.contains("guidedshell")) {
			return MEDIUM;
		}
		if (n.contains("closemissile") || n.contains("farmissile") || n.contains("antiair")
				|| n.contains("antimissile")
				|| (n.contains("missile2") && !n.contains("groundmissile"))
				|| n.contains("mediummissile")
				|| n.contains("rocket") || n.contains("little") || n.contains("shrapnel")
				|| n.contains("antitank") || n.contains("mortar")) {
			return SMALL;
		}
		return MEDIUM;
	}
}
