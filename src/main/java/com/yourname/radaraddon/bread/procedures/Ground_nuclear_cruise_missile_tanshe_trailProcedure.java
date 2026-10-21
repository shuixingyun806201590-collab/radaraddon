package com.yourname.radaraddon.bread.procedures;

import net.minecraftforge.registries.ForgeRegistries;

import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.Vec2;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.Level;
import net.minecraft.world.entity.Entity;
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

public class Ground_nuclear_cruise_missile_tanshe_trailProcedure {
	public static void execute(LevelAccessor world, double x, double y, double z, Entity immediatesourceentity) {
		if (immediatesourceentity == null)
			return;
		double particleRadius = 0;
		double dis_x = 0;
		double angle = 0;
		double particleAmount = 0;
		double dis_y = 0;
		double dis_z = 0;
		double velocity = 0;
		double dis = 0;
		// 跨区飞行由 WeaponFlightChunkSupport 的临时票维护。
		immediatesourceentity.setNoGravity(!com.yourname.radaraddon.munition.MissileBurnout.wantsGravity(immediatesourceentity));
		if (com.yourname.radaraddon.munition.MissileBurnout.allowSubmergedAscentBoost(immediatesourceentity)) {
			immediatesourceentity.push(0, 0.25, 0);
		} else if (!immediatesourceentity.isUnderWater()) {
			immediatesourceentity.getPersistentData().putDouble("fadongji1", (immediatesourceentity.getPersistentData().getDouble("fadongji1") + 1));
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
				&& immediatesourceentity.getPersistentData().getDouble("fadongji1") >= 10 && immediatesourceentity.getPersistentData().getDouble("fadongji1") <= 50) {
			com.yourname.radaraddon.munition.ServerVel.set(immediatesourceentity, 
					new Vec3((immediatesourceentity.getDeltaMovement().x() * com.yourname.radaraddon.flight.MissileTuning.boost(immediatesourceentity, Math.pow(10, 0.025))), (immediatesourceentity.getDeltaMovement().y() * com.yourname.radaraddon.flight.MissileTuning.boost(immediatesourceentity, Math.pow(10, 0.025))), (immediatesourceentity.getDeltaMovement().z() * com.yourname.radaraddon.flight.MissileTuning.boost(immediatesourceentity, Math.pow(10, 0.025)))));
		}
		com.yourname.radaraddon.guidance.GroundChannelLock.refresh(world, immediatesourceentity); // channel lock feeds the coordinate branch
		if (immediatesourceentity.getPersistentData().getBoolean("\u5750\u6807\u6A21\u5F0F")) {
			dis_x = immediatesourceentity.getPersistentData().getDouble("x_target") - immediatesourceentity.getX();
			dis_y = immediatesourceentity.getPersistentData().getDouble("y_target") - immediatesourceentity.getY();
			dis_z = immediatesourceentity.getPersistentData().getDouble("z_target") - immediatesourceentity.getZ();
			dis = Math.sqrt(Math.pow(dis_x, 2) + Math.pow(dis_y, 2) + Math.pow(dis_z, 2));
			velocity = Math.sqrt(Math.pow(immediatesourceentity.getDeltaMovement().x(), 2) + Math.pow(immediatesourceentity.getDeltaMovement().y(), 2) + Math.pow(immediatesourceentity.getDeltaMovement().z(), 2));
			angle = Math.toDegrees(Math.acos((dis_x * immediatesourceentity.getDeltaMovement().x() + dis_y * immediatesourceentity.getDeltaMovement().y() + dis_z * immediatesourceentity.getDeltaMovement().z()) / (dis * velocity)));
			if (!com.yourname.radaraddon.guidance.GuidanceAuthority.shouldSkipBreadHoming(immediatesourceentity)
					&& immediatesourceentity.getPersistentData().getDouble("fadongji1") >= 50
					&& immediatesourceentity.getPersistentData().getDouble("fadongji1") <= 620) {
				double horiz = Math.sqrt(Math.pow(dis_x, 2) + Math.pow(dis_z, 2));
				Vec3 aim = new Vec3(
						immediatesourceentity.getPersistentData().getDouble("x_target"),
						immediatesourceentity.getPersistentData().getDouble("y_target"),
						immediatesourceentity.getPersistentData().getDouble("z_target"));
				if (horiz > 150) {
					com.yourname.radaraddon.guidance.BreadPnSteer.toward(immediatesourceentity, aim, false, 10.0, true);
				}
				if (horiz <= 150) {
					com.yourname.radaraddon.guidance.BreadPnSteer.toward(immediatesourceentity, aim, true, 10.0, false);
				}
			}
			if (dis <= 1 && com.yourname.radaraddon.BreadMissileVsSafety.isArmed(immediatesourceentity)
					&& !com.yourname.radaraddon.BreadMissileVsSafety.isOwnShipBlast(immediatesourceentity, new Vec3(x, y, z))) {
				Nuke_dynamite_explodeProcedure.execute(world, x, y, z, immediatesourceentity);
				com.yourname.radaraddon.munitions.TaovNukeStrike.onNuclearBomb(world, x, y, z, immediatesourceentity);
				if (!immediatesourceentity.level().isClientSide())
					immediatesourceentity.discard();
			}
		}
		com.yourname.radaraddon.munition.VlsFlight.unstickIfStalled(immediatesourceentity);
		com.yourname.radaraddon.munition.VlsFlight.puffFar(immediatesourceentity);
		if (com.yourname.radaraddon.munition.VlsFlight.consumeIfSpent(immediatesourceentity)) {
			return;
		}
		if (immediatesourceentity.getPersistentData().getDouble("fadongji1") >= 1200) {
			Nuke_dynamite_explodeProcedure.execute(world, x, y, z, immediatesourceentity);
			com.yourname.radaraddon.munitions.TaovNukeStrike.onNuclearBomb(world, x, y, z, immediatesourceentity);
			if (!immediatesourceentity.level().isClientSide())
				immediatesourceentity.discard();
		}
	}
}
