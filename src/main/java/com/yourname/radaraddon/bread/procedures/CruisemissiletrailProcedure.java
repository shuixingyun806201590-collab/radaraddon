package com.yourname.radaraddon.bread.procedures;

import com.yourname.radaraddon.BombDropSafe;
import com.yourname.radaraddon.combat.CombatRangeConfig;
import com.yourname.radaraddon.combat.MunitionFlightBudget;

import net.minecraftforge.registries.ForgeRegistries;

import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.Vec2;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.Level;
import net.minecraft.world.entity.Entity;
import net.minecraft.util.RandomSource;
import net.minecraft.util.Mth;
import net.minecraft.sounds.SoundSource;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.network.chat.Component;
import net.minecraft.core.BlockPos;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.CommandSource;

import com.yourname.radaraddon.guidance.LaserSpotGuidance;
import com.yourname.radaraddon.guidance.aam.CountermeasureCloud;
import com.yourname.radaraddon.guidance.aam.DecoyCloudIndex;

public class CruisemissiletrailProcedure {
	public static void execute(LevelAccessor world, double x, double y, double z, Entity immediatesourceentity) {
		if (immediatesourceentity == null)
			return;
		double dis = 0;
		double dis_x = 0;
		double dis_y = 0;
		double dis_z = 0;
		double velocity = 0;
		double velocity2 = 0;
		double angle = 0;
		double dis2 = 0;
		double anglex = 0;
		double angley = 0;
		double anglez = 0;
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
		immediatesourceentity.getPersistentData().putDouble("fadongji", (immediatesourceentity.getPersistentData().getDouble("fadongji") + 1));

		// 离架落体段：保持重力，不点火/不制导
		if (BombDropSafe.suppressGuidance(immediatesourceentity)) {
			immediatesourceentity.setNoGravity(false);
			return;
		}

		// 吊舱 MITL：只跟光斑/手动，跳过坐标锁
		if (immediatesourceentity.getPersistentData().getDouble("fadongji") >= BombDropSafe.CRUISE_MOTOR_TICKS
				&& LaserSpotGuidance.tryMitlGuide(world, immediatesourceentity, 5.0, CombatRangeConfig.CRUISE_MITL_TURN)) {
			immediatesourceentity.setNoGravity(!com.yourname.radaraddon.munition.MissileBurnout.wantsGravity(immediatesourceentity));
			MunitionFlightBudget.rememberLaunch(immediatesourceentity);
		if (com.yourname.radaraddon.munition.MissileBurnout.shouldExpire(immediatesourceentity, com.yourname.radaraddon.munition.MissileBurnout.envelope(immediatesourceentity))) {
				BombexplodeProcedure.execute(world, x, y, z, immediatesourceentity);
			}
			return;
		}

		if (immediatesourceentity.getPersistentData().getBoolean("\u5750\u6807\u6A21\u5F0F") == true) {
			velocity = Math.sqrt(Math.pow(immediatesourceentity.getDeltaMovement().x(), 2) + Math.pow(immediatesourceentity.getDeltaMovement().y(), 2) + Math.pow(immediatesourceentity.getDeltaMovement().z(), 2));
			dis_x = immediatesourceentity.getPersistentData().getDouble("target_x") - immediatesourceentity.getX();
			dis_y = immediatesourceentity.getPersistentData().getDouble("target_y") - immediatesourceentity.getY();
			dis_z = immediatesourceentity.getPersistentData().getDouble("target_z") - immediatesourceentity.getZ();
			dis = Math.sqrt(Math.pow(dis_x, 2) + Math.pow(dis_y, 2) + Math.pow(dis_z, 2));
			angle = Math.toDegrees(Math.acos((dis_x * immediatesourceentity.getDeltaMovement().x() + dis_y * immediatesourceentity.getDeltaMovement().y() + dis_z * immediatesourceentity.getDeltaMovement().z()) / (dis * velocity)));
			if (immediatesourceentity.getPersistentData().getDouble("fadongji") == BombDropSafe.CRUISE_MOTOR_TICKS) {
				if (world instanceof Level _level) {
					if (!_level.isClientSide()) {
						_level.playSound(null, BlockPos.containing(x, y, z), ForgeRegistries.SOUND_EVENTS.getValue(new ResourceLocation("radaraddon:missile_launcher")), SoundSource.NEUTRAL, 2, 1);
					} else {
						_level.playLocalSound(x, y, z, ForgeRegistries.SOUND_EVENTS.getValue(new ResourceLocation("radaraddon:missile_launcher")), SoundSource.NEUTRAL, 2, 1, false);
					}
				}
			}
			if (immediatesourceentity.getPersistentData().getDouble("fadongji") >= BombDropSafe.CRUISE_MOTOR_TICKS) {
				immediatesourceentity.setNoGravity(!com.yourname.radaraddon.munition.MissileBurnout.wantsGravity(immediatesourceentity));
			}
			if (com.yourname.radaraddon.fleet.FleetRound.of(immediatesourceentity) == null && com.yourname.radaraddon.munition.MissileBurnout.showExhaust(immediatesourceentity)) {
				if (world instanceof ServerLevel _level)
					_level.getServer().getCommands().performPrefixedCommand(new CommandSourceStack(CommandSource.NULL, new Vec3(x, y, z), Vec2.ZERO, _level, 4, "", Component.literal(""), _level.getServer(), null).withSuppressedOutput(),
							"particle radaraddon:rocketmissiletrail_3 ~ ~ ~ 0 0 0 0 1 force");
				if (world instanceof ServerLevel _level)
					_level.getServer().getCommands().performPrefixedCommand(new CommandSourceStack(CommandSource.NULL, new Vec3(x, y, z), Vec2.ZERO, _level, 4, "", Component.literal(""), _level.getServer(), null).withSuppressedOutput(),
							"particle radaraddon:newsmoke_2 ~ ~ ~ -0.3 -0.3 -0.3 0.1 1 force");
				if (world instanceof ServerLevel _level)
					_level.getServer().getCommands().performPrefixedCommand(new CommandSourceStack(CommandSource.NULL, new Vec3(x, y, z), Vec2.ZERO, _level, 4, "", Component.literal(""), _level.getServer(), null).withSuppressedOutput(),
							"particle radaraddon:newsmoke_2 ~ ~ ~ 0.3 0.3 0.3 0.1 1 force");
			}
			if (!com.yourname.radaraddon.guidance.GuidanceAuthority.shouldSkipBreadHoming(immediatesourceentity)
					&& immediatesourceentity.getPersistentData().getDouble("fadongji") > BombDropSafe.CRUISE_MOTOR_TICKS
					&& angle <= 180 && angle != 0) {
				double horiz = Math.sqrt(Math.pow(dis_x, 2) + Math.pow(dis_z, 2));
				double turnFar = Math.min(2700 / angle, CombatRangeConfig.CRUISE_TURN_FAR);
				double turnNear = Math.min(1800 / angle, CombatRangeConfig.CRUISE_TURN_NEAR);
				Vec3 aim = new Vec3(
						immediatesourceentity.getPersistentData().getDouble("target_x"),
						immediatesourceentity.getPersistentData().getDouble("target_y"),
						immediatesourceentity.getPersistentData().getDouble("target_z"));
				if (horiz > 150) {
					com.yourname.radaraddon.guidance.BreadPnSteer.toward(immediatesourceentity, aim, false, 5.0, true);
				}
				if (horiz <= 150) {
					com.yourname.radaraddon.guidance.BreadPnSteer.toward(immediatesourceentity, aim, true, 5.0, false);
				}
				// #region agent log
				com.yourname.radaraddon.client.AgentDebugLog.emit("B", "CruisemissiletrailProcedure", "steerCruise",
						"{\"phase\":\"" + (horiz > 150 ? "far" : "near") + "\",\"turn\":"
								+ String.format(java.util.Locale.ROOT, "%.1f", horiz > 150 ? turnFar : turnNear)
								+ ",\"ang\":" + String.format(java.util.Locale.ROOT, "%.1f", angle) + "}", false);
				// #endregion
				if (immediatesourceentity.getPersistentData().getBoolean("locked") == true) {
					if (world instanceof Level _level) {
						if (!_level.isClientSide()) {
							_level.playSound(null, BlockPos.containing(x, y, z), ForgeRegistries.SOUND_EVENTS.getValue(new ResourceLocation("radaraddon:countermeasure_launcher")), SoundSource.NEUTRAL, 4, (float) 0.8);
						} else {
							_level.playLocalSound(x, y, z, ForgeRegistries.SOUND_EVENTS.getValue(new ResourceLocation("radaraddon:countermeasure_launcher")), SoundSource.NEUTRAL, 4, (float) 0.8, false);
						}
					}
					if (world instanceof ServerLevel projectileLevel) {
						Vec3 kick = new Vec3(
								Mth.nextDouble(RandomSource.create(), -1, 1),
								-1.0,
								Mth.nextDouble(RandomSource.create(), -1, 1));
						Vec3 dv = DecoyCloudIndex.shootVel(projectileLevel, kick, 1.0F, 5.0F);
						DecoyCloudIndex.spawn(projectileLevel, new Vec3(x, y, z), dv,
								CountermeasureCloud.TYPE_BOTH, 0L);
					}
				}
				if ((world.getBlockState(BlockPos.containing(immediatesourceentity.getPersistentData().getDouble("target_x"), immediatesourceentity.getPersistentData().getDouble("target_y"),
						immediatesourceentity.getPersistentData().getDouble("target_z")))) == Blocks.AIR.defaultBlockState() && dis <= 1) {
					BombexplodeProcedure.execute(world, x, y, z, immediatesourceentity);
				}
			}
		}
		MunitionFlightBudget.rememberLaunch(immediatesourceentity);
		if (com.yourname.radaraddon.munition.MissileBurnout.shouldExpire(immediatesourceentity, com.yourname.radaraddon.munition.MissileBurnout.envelope(immediatesourceentity))) {
			BombexplodeProcedure.execute(world, x, y, z, immediatesourceentity);
		}
	}
}
