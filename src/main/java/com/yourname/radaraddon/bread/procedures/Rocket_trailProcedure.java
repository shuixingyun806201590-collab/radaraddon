package com.yourname.radaraddon.bread.procedures;

import com.yourname.radaraddon.bread.cannon.RocketpodOps;
import com.yourname.radaraddon.bread.init.MianbaosModernwarfareModParticleTypes;
import com.yourname.radaraddon.debug.AirCombatProbe;
import com.yourname.radaraddon.munition.MissileSmokeBudget;
import com.yourname.radaraddon.world.FlightFramePressure;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.SimpleParticleType;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.phys.Vec3;

/**
 * 机载火箭巢弹道：短燃加速、燃尽后轻阻/轻坠。不再每 tick 冻 Vx/Vz 再猛扣 Vy，也不 forceload。
 */
public class Rocket_trailProcedure {
	private static final int MOTOR_TICKS = 14;
	private static final int LIFE_TICKS = 250;
	private static final double MOTOR_BOOST = 0.10;
	private static final double CRUISE_DRAG = 0.998;
	private static final double CRUISE_GRAVITY = 0.005;

	public static void execute(LevelAccessor world, double x, double y, double z, Entity rocket) {
		if (rocket == null || world == null) {
			return;
		}
		rocket.setNoGravity(true);
		int age = rocket.tickCount;
		if (!rocket.level().isClientSide()) {
			com.yourname.radaraddon.combat.MunitionFlightBudget.rememberLaunch(rocket);
			if (age >= LIFE_TICKS
					|| com.yourname.radaraddon.munition.MissileBurnout.overRange(rocket, 1400)) {
				rocket.discard();
				return;
			}
		}
		Vec3 v = rocket.getDeltaMovement();
		double spd = v.length();
		if (spd > 1.0E-6) {
			Vec3 dir = v.scale(1.0 / spd);
			float cap = rocket.getPersistentData().getFloat(RocketpodOps.NBT_MOTOR_CAP);
			if (cap < 1.0F) {
				cap = RocketpodOps.LIGHT_MOTOR_CAP;
			}
			if (age <= MOTOR_TICKS) {
				double next = Math.min(spd / 0.99 + MOTOR_BOOST, cap);
				v = dir.scale(next);
			} else {
				double next = Math.min(spd / 0.99 * CRUISE_DRAG, cap);
				v = new Vec3(dir.x * next, dir.y * next - CRUISE_GRAVITY, dir.z * next);
			}
			com.yourname.radaraddon.munition.ServerVel.set(rocket, v);
		}
		if (world.isClientSide()) {
			visual(world, x, y, z, rocket);
		}
	}

	/** 原型接管后的尾迹。不改速度、不丢弃、不关重力。 */
	public static void visual(LevelAccessor world, double x, double y, double z, Entity rocket) {
		visual(world, x, y, z, rocket, null);
	}

	/** Logical effects retain UUID identity across near/far representation changes. */
	public static void visual(LevelAccessor world, double x, double y, double z, Entity rocket, java.util.UUID logicalId) {
		if (rocket == null || world == null || !world.isClientSide()) return;
		BlockPos pos = BlockPos.containing(x, y, z);
		if (rocket.level().hasChunkAt(pos) && !world.getFluidState(pos).isEmpty()) return;
		int age = rocket.tickCount;
		long tick = rocket.level().getGameTime();
		if (!MissileSmokeBudget.beginPlume(rocket.level(), tick, logicalId == null ? rocket.getUUID() : logicalId)) {
			AirCombatProbe.plume(2 - (age & 1), 0);
			return;
		}
		int pressure = FlightFramePressure.local();
		int mask = RocketPlumeBudget.mask(tick, age, logicalId == null ? rocket.getId() : logicalId.hashCode(),
				pressure == 0 ? 0 : MissileSmokeBudget.cameraDistanceSquared(rocket.level(), x, y, z), pressure);
		int emitted = 0;
		if ((mask & RocketPlumeBudget.CORE) != 0) {
			world.addParticle((SimpleParticleType) MianbaosModernwarfareModParticleTypes.ROCKETMISSILETRAIL_3SMALL.get(),
					x, y, z, 0, 0, 0);
			emitted++;
		}
		if ((mask & RocketPlumeBudget.SMOKE) != 0) {
			boolean admitted = logicalId == null
					? MissileSmokeBudget.tryReserve(rocket.level(), tick, rocket.getId(), x, y, z, 1,
							MissileSmokeBudget.NEWSMOKE2_LIFETIME)
					: MissileSmokeBudget.tryReserve(rocket.level(), tick, logicalId, x, y, z, 1,
							MissileSmokeBudget.NEWSMOKE2_LIFETIME);
			if (admitted) {
				var rng = world.getRandom();
				world.addParticle((SimpleParticleType) MianbaosModernwarfareModParticleTypes.NEWSMOKE_2.get(),
						x, y, z,
						Mth.nextDouble(rng, -0.25, 0.25),
						Mth.nextDouble(rng, -0.25, 0.25),
						Mth.nextDouble(rng, -0.25, 0.25));
				emitted++;
			}
		}
		AirCombatProbe.plume(2 - (age & 1), emitted);
	}
}
