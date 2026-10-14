package com.yourname.radaraddon.bread.procedures;

import com.yourname.radaraddon.AamDropSafe;
import com.yourname.radaraddon.bread.init.MianbaosModernwarfareModParticleTypes;
import com.yourname.radaraddon.guidance.LaserSpotGuidance;
import com.yourname.radaraddon.munition.MissileBurnout;
import com.yourname.radaraddon.vs2.VS2ReflectionHelper;
import com.yourname.radaraddon.vs2.VsShipCache;
import net.minecraft.core.particles.SimpleParticleType;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

/**
 * 反坦克导弹制导：激光（手持 / 光电 / 指示方块）优先，否则跟光电 F 锁舰。
 * 攻顶弹先抬升再俯冲；普通弹直接跟点。不跑 /forceload。
 */
public final class AtgmLaserGuide {

	private AtgmLaserGuide() {}

	public static void execute(LevelAccessor world, double x, double y, double z, Entity missile, boolean topAttack) {
		if (missile == null) {
			return;
		}
		if (AamDropSafe.tickSuppressFlight(missile)) {
			return;
		}
		CompoundTag data = missile.getPersistentData();
		String clock = topAttack ? "fadongji2" : "fadongji1";
		double age = data.getDouble(clock) + 1;
		data.putDouble(clock, age);
		missile.setNoGravity(!MissileBurnout.wantsGravity(missile));
		if (MissileBurnout.showExhaust(missile)) {
			world.addParticle((SimpleParticleType) MianbaosModernwarfareModParticleTypes.ROCKETMISSILETRAIL_3.get(), x, y, z, 0, 0, 0);
			world.addParticle((SimpleParticleType) MianbaosModernwarfareModParticleTypes.NEWSMOKE_2.get(), x, y, z,
					Mth.nextDouble(RandomSource.create(), -0.5, 0.5),
					Mth.nextDouble(RandomSource.create(), -0.5, 0.5),
					Mth.nextDouble(RandomSource.create(), -0.5, 0.5));
			world.addParticle((SimpleParticleType) MianbaosModernwarfareModParticleTypes.COUNTERMEASURETRAIL_1.get(), x, y, z, 0, 0, 0);
		}
		if (com.yourname.radaraddon.eo.OpticalWeaponService.guide(missile)) {
			if (MissileBurnout.shouldExpire(missile, 1200) && !missile.level().isClientSide()) missile.discard();
			return;
		}
		if (age <= 10) {
			double k = Math.pow(7, 0.1);
			Vec3 v = missile.getDeltaMovement();
			missile.setDeltaMovement(v.x * k, v.y * k, v.z * k);
		}
		if (data.getBoolean(LaserSpotGuidance.NBT_MANUAL)) {
			LaserSpotGuidance.tryMitlGuide(world, missile, 7.0, 10.0);
		} else {
			Vec3 laser = LaserSpotGuidance.resolveLaserPoint(world, missile);
			Vec3 aim = laser != null ? laser : shipAim(world, missile);
			if (aim != null && age > 10) {
				if (laser != null) {
					LaserSpotGuidance.applyIllum(missile, aim);
				}
				if (topAttack) {
					steerTop(missile, aim, age);
				} else {
					steerDirect(missile, aim);
				}
			} else if (aim == null) {
				LaserSpotGuidance.clearIllum(missile);
			}
		}
		if (MissileBurnout.shouldExpire(missile, 1200) && !missile.level().isClientSide()) {
			missile.discard();
		}
	}

	@Nullable
	private static Vec3 shipAim(LevelAccessor world, Entity missile) {
		if (!(world instanceof ServerLevel sl) || missile == null) {
			return null;
		}
		if (!VS2ReflectionHelper.isLiveMinecraftLevel(sl)) {
			return null;
		}
		long sid = missile.getPersistentData().getLong("target_ship");
		if (sid == 0L) {
			sid = missile.getPersistentData().getLong("ai_target_ship");
		}
		if (sid == 0L) {
			return null;
		}
		Vec3 cached = VsShipCache.get(sl, sid).map(c -> c.predictedPos(sl.getGameTime())).orElse(null);
		if (cached != null) {
			return cached;
		}
		Object ship = VS2ReflectionHelper.getShipById(sl, sid);
		return ship != null ? VS2ReflectionHelper.getShipPos(ship) : null;
	}

	private static void steerDirect(Entity missile, Vec3 aim) {
		Vec3 vel = missile.getDeltaMovement();
		double speed = vel.length();
		if (speed < 1.0E-4) {
			return;
		}
		double dx = aim.x - missile.getX();
		double dy = aim.y - missile.getY();
		double dz = aim.z - missile.getZ();
		double dist = Math.sqrt(dx * dx + dy * dy + dz * dz);
		if (dist < 1.0E-4) {
			return;
		}
		double angle = angleDeg(vel, dx, dy, dz, dist, speed);
		double lag = Math.min(900.0 / Math.max(angle, 1.0), 5.0);
		missile.setDeltaMovement(
				vel.x + (7.0 * (dx / dist) - vel.x) / lag,
				vel.y + (7.0 * (dy / dist) - vel.y) / lag,
				vel.z + (7.0 * (dz / dist) - vel.z) / lag);
	}

	private static void steerTop(Entity missile, Vec3 aim, double age) {
		Vec3 vel = missile.getDeltaMovement();
		double speed = vel.length();
		if (speed < 1.0E-4) {
			return;
		}
		double dx = aim.x - missile.getX();
		double dy = aim.y - missile.getY();
		double dz = aim.z - missile.getZ();
		double dist = Math.sqrt(dx * dx + dy * dy + dz * dz);
		if (dist < 1.0E-4) {
			return;
		}
		double angle = angleDeg(vel, dx, dy, dz, dist, speed);
		double lag = Math.min(1800.0 / Math.max(angle, 1.0), 10.0);
		double horiz = Math.sqrt(dx * dx + dz * dz);
		if (age <= 30) {
			missile.setDeltaMovement(
					vel.x + (7.0 * (dx / dist) - vel.x) / lag,
					vel.y + 0.2,
					vel.z + (7.0 * (dz / dist) - vel.z) / lag);
			return;
		}
		double vy = horiz > 50.0 ? (0.0 * (dy / dist) - vel.y) / lag : (7.0 * (dy / dist) - vel.y) / lag;
		missile.setDeltaMovement(
				vel.x + (7.0 * (dx / dist) - vel.x) / lag,
				vel.y + vy,
				vel.z + (7.0 * (dz / dist) - vel.z) / lag);
	}

	private static double angleDeg(Vec3 vel, double dx, double dy, double dz, double dist, double speed) {
		double cos = (dx * vel.x + dy * vel.y + dz * vel.z) / (dist * speed);
		return Math.toDegrees(Math.acos(Mth.clamp(cos, -1.0, 1.0)));
	}
}
