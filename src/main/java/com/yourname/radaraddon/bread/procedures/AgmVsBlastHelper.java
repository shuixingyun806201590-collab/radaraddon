package com.yourname.radaraddon.bread.procedures;

import com.yourname.radaraddon.RadarAddonLog;
import com.yourname.radaraddon.munitions.AiCombatMass;
import com.yourname.radaraddon.munitions.TaovHeBlast;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;

/**
 * AGM / 垂发对 VS 的爆破入口。破坏交给 TAOV 爆炸判定，不再手拆船坞方块。
 */
public final class AgmVsBlastHelper {
	public static final double MAX_RADIUS = 40.0;

	private AgmVsBlastHelper() {}

	public static void sphereBlast(ServerLevel level, Entity source, Vec3 center, float power, long targetShipId, Vec3 impulseDir) {
		sphereBlast(level, source, center, power, targetShipId, impulseDir, true);
	}

	public static void sphereBlast(ServerLevel level, Entity source, Vec3 center, float power, long targetShipId,
			Vec3 impulseDir, boolean debitAi) {
		if (level == null || center == null) return;
		if (com.yourname.radaraddon.munitions.WeaponFxGate.skipForeign(source)) return;
		long shipId = targetShipId != 0L ? targetShipId : TaovHeBlast.nearestShipId(level, center, MAX_RADIUS);
		Vec3 impulse = impulseDir;
		if (impulse == null || impulse.lengthSqr() < 1.0e-8) impulse = new Vec3(0, -1, 0);
		if (debitAi) {
			AiCombatMass.onBurst(level, center.x, center.y, center.z, power, source, shipId);
		}
		TaovHeBlast.detonate(level, source, center, power);
		TaovHeBlast.splashNearbyShips(level, source, center, power, impulse, debitAi);
		TaovHeBlast.punchShip(level, shipId, impulse, impulseFor(power));
	}

	public static void coneBlast(ServerLevel level, Entity source, Vec3 origin, Vec3 jetDir, double length,
								 float corePower, long targetShipId) {
		if (level == null || origin == null) return;
		if (com.yourname.radaraddon.munitions.WeaponFxGate.skipForeign(source)) return;
		Vec3 dir = jetDir == null || jetDir.lengthSqr() < 1.0e-8 ? new Vec3(0, -1, 0) : jetDir.normalize();
		double len = Math.min(Math.max(length, 4.0), MAX_RADIUS);
		long shipId = targetShipId != 0L ? targetShipId : TaovHeBlast.nearestShipId(level, origin, MAX_RADIUS);
		AiCombatMass.onBurst(level, origin.x, origin.y, origin.z, corePower, source, shipId);
		TaovHeBlast.detonate(level, source, origin, Math.max(8.0F, corePower * 0.75F));
		TaovHeBlast.detonate(level, source, origin.add(dir.scale(len * 0.45)), corePower);
		TaovHeBlast.detonate(level, source, origin.add(dir.scale(len * 0.85)), Math.max(8.0F, corePower * 0.7F));
		TaovHeBlast.splashNearbyShips(level, source, origin, corePower, dir);
		TaovHeBlast.punchShip(level, shipId, dir, impulseFor(corePower));
	}

	public static long targetShipId(Entity missile) {
		if (missile == null) return 0L;
		long id = missile.getPersistentData().getLong("target_ship");
		if (id == 0L) id = missile.getPersistentData().getLong("ai_target_ship");
		return id;
	}

	private static float impulseFor(float power) {
		if (power >= 28.0F) return TaovHeBlast.PENETRATOR_IMPULSE;
		if (power >= 15.0F) return TaovHeBlast.VLS_IMPULSE;
		if (power >= 13.0F) return TaovHeBlast.AGM2_IMPULSE;
		return TaovHeBlast.AGM1_IMPULSE;
	}

	/** @deprecated use {@link #sphereBlast(ServerLevel, Entity, Vec3, float, long, Vec3)} */
	@Deprecated
	public static void sphereBlast(ServerLevel level, Vec3 center, float power, long targetShipId, Vec3 impulseDir) {
		try {
			sphereBlast(level, null, center, power, targetShipId, impulseDir);
		} catch (Throwable t) {
			RadarAddonLog.warn("[AgmVsBlast] sphereBlast failed: " + t.getClass().getSimpleName());
		}
	}
}
