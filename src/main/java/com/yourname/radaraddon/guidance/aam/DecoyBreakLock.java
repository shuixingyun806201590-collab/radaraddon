package com.yourname.radaraddon.guidance.aam;

import com.yourname.radaraddon.vs2.VS2ReflectionHelper;
import com.yourname.radaraddon.vs2.VsShipCache;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

/**
 * 抛洒诱饵（箔条+热焰合一）对火控锁 / 非空空制导弹的脱锁。
 * 空空红外/雷达仍走 {@link AamSeekerLogic}。
 */
public final class DecoyBreakLock {

	public static final double RADIUS = 56.0;
	/** 火控/机载每 tick 首枚诱饵基础脱锁率；机载 5tick 刷新时按间隔放大。 */
	public static final double FCR_BASE = 0.016;
	/** 非空空雷达弹（巡航/AGM 等）每 tick 箔条脱锁。 */
	public static final double MISSILE_RADAR_BASE = 0.022;
	static final double MISSILE_CHAFF_RADIUS = 40.0;

	private DecoyBreakLock() {}

	public static int countNear(ServerLevel level, Vec3 center) {
		return CountermeasureCloud.query(level, center, RADIUS, null).size();
	}

	public static boolean tryBreakRadar(ServerLevel level, @Nullable Vec3 targetWorld, int intervalTicks) {
		if (level == null || targetWorld == null) return false;
		int n = countNear(level, targetWorld);
		if (n <= 0) return false;
		int iv = Math.max(1, Math.min(8, intervalTicks));
		double p = StackedSeduceChance.stacked(FCR_BASE * iv, n);
		return level.random.nextDouble() < p;
	}

	public static boolean tryBreakRadarShip(ServerLevel level, long shipId, int intervalTicks) {
		return tryBreakRadar(level, worldOf(level, shipId), intervalTicks);
	}

	/** 非空空雷达弹：箔条按导引头波长诱偏，瑞利区不掷骰子。 */
	public static boolean tryBreakMissileRadar(ServerLevel level, Entity missile, @Nullable Vec3 targetWorld) {
		if (level == null || missile == null || targetWorld == null) return false;
		return tryBreakMissileRadar(level, missile, missile.getPersistentData().getLong("target_ship"), targetWorld, null);
	}

	/** 原有雷达弹只看目标周围。炮射弹另传弹体世界坐标，两端重叠的云只参与一次抽签。 */
	public static boolean tryBreakMissileRadar(ServerLevel level, Entity missile, long shipId,
			Vec3 targetWorld, @Nullable Vec3 seekerWorld) {
		if (level == null || missile == null || targetWorld == null) return false;
		int n = DecoyCloudIndex.countNearEither(level, targetWorld, seekerWorld, MISSILE_CHAFF_RADIUS,
				CountermeasureCloud.TYPE_CHAFF);
		if (n <= 0) return false;
		double ghz = ChaffDipole.seekerGhz(level, missile, AamKind.NONE, shipId);
		double dipole = ChaffDipole.response(ghz);
		if (!ChaffDipole.worthRolling(dipole)) return false;
		float sigma = ChaffDipole.echoSigma(level, shipId,
				seekerWorld != null ? seekerWorld : com.yourname.radaraddon.flight.MunitionKinematics.worldPos(missile), ghz);
		double scale = dipole * ChaffDipole.contest(dipole, sigma);
		double p = StackedSeduceChance.stacked(MISSILE_RADAR_BASE * scale, n);
		return p > 0 && level.random.nextDouble() < p;
	}

	@Nullable
	public static Vec3 worldOf(ServerLevel level, long shipId) {
		if (level == null || shipId == 0L) return null;
		var cached = VsShipCache.get(level, shipId);
		if (cached.isPresent()) {
			return cached.get().predictedPos(level.getGameTime());
		}
		Object ship = VS2ReflectionHelper.getShipById(level, shipId);
		return ship != null ? VS2ReflectionHelper.getShipPos(ship) : null;
	}
}
