package com.yourname.radaraddon.bread.procedures;

import net.minecraftforge.registries.ForgeRegistries;

import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.Vec2;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.Level;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.util.RandomSource;
import net.minecraft.util.Mth;
import net.minecraft.sounds.SoundSource;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.network.chat.Component;
import net.minecraft.core.particles.SimpleParticleType;
import net.minecraft.core.BlockPos;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.CommandSource;

import com.yourname.radaraddon.bread.init.MianbaosModernwarfareModParticleTypes;
import com.yourname.radaraddon.bread.init.MianbaosModernwarfareModMobEffects;
import com.yourname.radaraddon.bread.entity.CountermeasureEntity;

import java.util.List;
import java.util.Comparator;

public class GroundMissile1trailProcedure {
	public static void execute(LevelAccessor world, double x, double y, double z, Entity immediatesourceentity) {
		if (immediatesourceentity == null)
			return;
		Entity target = null;
		String channel = "";
		double dis = 0;
		double dis_x = 0;
		double dis_y = 0;
		double dis_z = 0;
		double velocity = 0;
		double velocity2 = 0;
		double angle = 0;
		double disx2 = 0;
		double disy2 = 0;
		double disz2 = 0;
		double dis2 = 0;
		double angle2 = 0;
		double particleRadius = 0;
		double particleAmount = 0;
		double fX = 0;
		double fY = 0;
		double fZ = 0;
		double fvY = 0;
		double fvX = 0;
		double ftY = 0;
		double fvZ = 0;
		double ftX = 0;
		double ftZ = 0;
		double ft = 0;
		// 跨区飞行由 WeaponFlightChunkSupport 的临时票维护。
		if (com.yourname.radaraddon.munition.MissileBurnout.allowSubmergedAscentBoost(immediatesourceentity)) {
			immediatesourceentity.push(0, 0.25, 0);
		} else if (!immediatesourceentity.isUnderWater()) {
			immediatesourceentity.getPersistentData().putDouble("fadongji1", (immediatesourceentity.getPersistentData().getDouble("fadongji1") + 1));
		}
		immediatesourceentity.setNoGravity(!com.yourname.radaraddon.munition.MissileBurnout.wantsGravity(immediatesourceentity));
		if (immediatesourceentity.getPersistentData().getDouble("fadongji1") >= 2
				&& immediatesourceentity.getPersistentData().getDouble("fadongji1") < 10) {
			world.addParticle((SimpleParticleType) (MianbaosModernwarfareModParticleTypes.NEWSMOKE_4.get()), x, y, z, 0, 0.15, 0);
		}
		if (immediatesourceentity.getPersistentData().getDouble("fadongji1") >= 10 && immediatesourceentity.getPersistentData().getDouble("fadongji1") <= 20) {
			particleAmount = 5;
			particleRadius = Mth.nextInt(RandomSource.create(), 3, 6);
			for (int index0 = 0; index0 < (int) particleAmount; index0++) {
				world.addParticle((SimpleParticleType) (MianbaosModernwarfareModParticleTypes.NEWSMOKE_4.get()), x, y, z, (Mth.nextDouble(RandomSource.create(), -1, 1) * particleRadius),
						(Mth.nextDouble(RandomSource.create(), -0.75, 0) * particleRadius), (Mth.nextDouble(RandomSource.create(), -1, 1) * particleRadius));
			}
		}
		if (com.yourname.radaraddon.munition.MissileBurnout.showExhaust(immediatesourceentity)
				&& immediatesourceentity.getPersistentData().getDouble("fadongji1") >= 10) {
			world.addParticle((SimpleParticleType) (MianbaosModernwarfareModParticleTypes.ROCKETMISSILETRAIL_4.get()), x, y, z, 0, 0, 0);
			world.addParticle((SimpleParticleType) (MianbaosModernwarfareModParticleTypes.NEWSMOKE_3.get()), x, y, z, (Mth.nextDouble(RandomSource.create(), -1, 1)), (Mth.nextDouble(RandomSource.create(), -1, 1)),
					(Mth.nextDouble(RandomSource.create(), -1, 1)));
			world.addParticle((SimpleParticleType) (MianbaosModernwarfareModParticleTypes.NEWSMOKE_3.get()), x, y, z, (Mth.nextDouble(RandomSource.create(), -1, 1)), (Mth.nextDouble(RandomSource.create(), -1, 1)),
					(Mth.nextDouble(RandomSource.create(), -1, 1)));
		}
		if (immediatesourceentity.getPersistentData().getDouble("fadongji1") == 10) {
			if (world instanceof Level _level) {
				if (!_level.isClientSide()) {
					_level.playSound(null, BlockPos.containing(x, y, z), ForgeRegistries.SOUND_EVENTS.getValue(new ResourceLocation("radaraddon:missile_launcher")), SoundSource.NEUTRAL, 8, (float) 0.8);
				} else {
					_level.playLocalSound(x, y, z, ForgeRegistries.SOUND_EVENTS.getValue(new ResourceLocation("radaraddon:missile_launcher")), SoundSource.NEUTRAL, 8, (float) 0.8, false);
				}
			}
		}
		if (com.yourname.radaraddon.munition.MissileBurnout.engineOn(immediatesourceentity)
				&& immediatesourceentity.getPersistentData().getDouble("fadongji1") >= 10 && immediatesourceentity.getPersistentData().getDouble("fadongji1") <= 50
				&& immediatesourceentity.getPersistentData().getLong("target_ship") == 0L
				&& !immediatesourceentity.getPersistentData().getBoolean("radaraddon_guided")) {
			com.yourname.radaraddon.munition.ServerVel.set(immediatesourceentity, 
					new Vec3((immediatesourceentity.getDeltaMovement().x() * com.yourname.radaraddon.flight.MissileTuning.boost(immediatesourceentity, Math.pow(10, 0.025))), (immediatesourceentity.getDeltaMovement().y() * com.yourname.radaraddon.flight.MissileTuning.boost(immediatesourceentity, Math.pow(10, 0.025))), (immediatesourceentity.getDeltaMovement().z() * com.yourname.radaraddon.flight.MissileTuning.boost(immediatesourceentity, Math.pow(10, 0.025)))));
		}
		velocity = Math.sqrt(Math.pow(immediatesourceentity.getDeltaMovement().x(), 2) + Math.pow(immediatesourceentity.getDeltaMovement().y(), 2) + Math.pow(immediatesourceentity.getDeltaMovement().z(), 2));
		com.yourname.radaraddon.guidance.GroundChannelLock.refresh(world, immediatesourceentity); // channel lock feeds the coordinate branch
		if (immediatesourceentity.getPersistentData().getBoolean("\u5750\u6807\u6A21\u5F0F")) {
			dis_x = immediatesourceentity.getPersistentData().getDouble("x_target") - immediatesourceentity.getX();
			dis_y = immediatesourceentity.getPersistentData().getDouble("y_target") - immediatesourceentity.getY();
			dis_z = immediatesourceentity.getPersistentData().getDouble("z_target") - immediatesourceentity.getZ();
			dis = Math.max(Math.sqrt(Math.pow(dis_x, 2) + Math.pow(dis_y, 2) + Math.pow(dis_z, 2)), 1);
			velocity = Math.sqrt(Math.pow(immediatesourceentity.getDeltaMovement().x(), 2) + Math.pow(immediatesourceentity.getDeltaMovement().y(), 2) + Math.pow(immediatesourceentity.getDeltaMovement().z(), 2));
			double _den = Math.max(dis * Math.max(velocity, 1.0e-6), 1.0e-6);
			double _cos = (dis_x * immediatesourceentity.getDeltaMovement().x() + dis_y * immediatesourceentity.getDeltaMovement().y() + dis_z * immediatesourceentity.getDeltaMovement().z()) / _den;
			_cos = Math.max(-1.0, Math.min(1.0, _cos));
			angle = Math.max(Math.toDegrees(Math.acos(_cos)), 1.0);
			if (Double.isNaN(angle) || Double.isInfinite(angle))
				angle = 1.0;
			boolean radarGuided = com.yourname.radaraddon.guidance.GuidanceAuthority.shouldSkipBreadHoming(immediatesourceentity);
			if (!radarGuided && immediatesourceentity.getPersistentData().getDouble("fadongji1") >= 50
					&& com.yourname.radaraddon.munition.VlsFlight.inBoostWindow(immediatesourceentity)) {
				com.yourname.radaraddon.guidance.BreadPnSteer.toward(immediatesourceentity, new Vec3(
						immediatesourceentity.getPersistentData().getDouble("x_target"),
						immediatesourceentity.getPersistentData().getDouble("y_target"),
						immediatesourceentity.getPersistentData().getDouble("z_target")),
						dis <= 80.0, 10.0, false);
			}
		}
		com.yourname.radaraddon.munition.VlsFlight.unstickIfStalled(immediatesourceentity);
		com.yourname.radaraddon.munition.VlsFlight.puffFar(immediatesourceentity);
		com.yourname.radaraddon.munition.VlsFlight.consumeIfSpent(immediatesourceentity);
	}
}
