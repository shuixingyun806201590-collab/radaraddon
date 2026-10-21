package com.yourname.radaraddon.bread.procedures;

import com.yourname.radaraddon.combat.CombatRangeConfig;
import com.yourname.radaraddon.combat.MunitionFlightBudget;

import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.Vec2;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.util.RandomSource;
import net.minecraft.util.Mth;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.network.chat.Component;
import net.minecraft.core.particles.SimpleParticleType;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.CommandSource;

import com.yourname.radaraddon.bread.init.MianbaosModernwarfareModParticleTypes;
import com.yourname.radaraddon.bread.init.MianbaosModernwarfareModMobEffects;
import com.yourname.radaraddon.bread.entity.CountermeasureEntity;

import java.util.List;
import java.util.Comparator;

public class TvguidedtrailProcedure {
	public static void execute(LevelAccessor world, double x, double y, double z, Entity immediatesourceentity) {
		if (immediatesourceentity == null)
			return;
		if (com.yourname.radaraddon.AamDropSafe.tickSuppressFlight(immediatesourceentity))
			return;
		Entity target = null;
		String channel = "";
		double dis = 0;
		double dis_x = 0;
		double dis_y = 0;
		double dis_z = 0;
		double velocity = 0;
		double angle = 0;
		double dis2 = 0;
		double disz2 = 0;
		double disy2 = 0;
		double disx2 = 0;
		double angle2 = 0;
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
		// 禁止每 tick /forceload —— 永久占块 + 拖死服务器；临时加载由 WeaponFlight / MissileChaseChunkSupport 负责
		immediatesourceentity.getPersistentData().putDouble("fadongji", (immediatesourceentity.getPersistentData().getDouble("fadongji") + 1));
		immediatesourceentity.setNoGravity(!com.yourname.radaraddon.munition.MissileBurnout.wantsGravity(immediatesourceentity));
		boolean radarGuided = com.yourname.radaraddon.guidance.GuidanceAuthority.shouldSkipBreadHoming(immediatesourceentity);
		velocity = Math.sqrt(immediatesourceentity.getDeltaMovement().x() * immediatesourceentity.getDeltaMovement().x() + immediatesourceentity.getDeltaMovement().y() * immediatesourceentity.getDeltaMovement().y()
				+ immediatesourceentity.getDeltaMovement().z() * immediatesourceentity.getDeltaMovement().z());
		if (com.yourname.radaraddon.fleet.FleetRound.of(immediatesourceentity) == null && com.yourname.radaraddon.munition.MissileBurnout.showExhaust(immediatesourceentity)) {
			world.addParticle((SimpleParticleType) (MianbaosModernwarfareModParticleTypes.ROCKETMISSILETRAIL_3.get()), x, y, z, 0, 0, 0);
			world.addParticle((SimpleParticleType) (MianbaosModernwarfareModParticleTypes.NEWSMOKE_2.get()), x, y, z, (Mth.nextDouble(RandomSource.create(), -0.5, 0.5)), (Mth.nextDouble(RandomSource.create(), -0.5, 0.5)),
					(Mth.nextDouble(RandomSource.create(), -0.5, 0.5)));
			world.addParticle((SimpleParticleType) (MianbaosModernwarfareModParticleTypes.NEWSMOKE_2.get()), x, y, z, (Mth.nextDouble(RandomSource.create(), -0.5, 0.5)), (Mth.nextDouble(RandomSource.create(), -0.5, 0.5)),
					(Mth.nextDouble(RandomSource.create(), -0.5, 0.5)));
		}
		if (com.yourname.radaraddon.eo.OpticalWeaponService.guide(immediatesourceentity)) {
			if (com.yourname.radaraddon.munition.MissileBurnout.shouldExpire(immediatesourceentity,
					com.yourname.radaraddon.munition.MissileBurnout.envelope(immediatesourceentity))) {
				AgmexplodeProcedure.execute(world, x, y, z, immediatesourceentity);
			}
			return;
		}
		if (immediatesourceentity.getPersistentData().getDouble("fadongji") <= 10) {
			com.yourname.radaraddon.munition.ServerVel.set(immediatesourceentity, 
					new Vec3((immediatesourceentity.getDeltaMovement().x() * com.yourname.radaraddon.flight.MissileTuning.boost(immediatesourceentity, Math.pow(4.5, 0.1))), (immediatesourceentity.getDeltaMovement().y() * com.yourname.radaraddon.flight.MissileTuning.boost(immediatesourceentity, Math.pow(4.5, 0.1))), (immediatesourceentity.getDeltaMovement().z() * com.yourname.radaraddon.flight.MissileTuning.boost(immediatesourceentity, Math.pow(4.5, 0.1)))));
		}
		if (immediatesourceentity.getPersistentData().getDouble("fadongji") > 10
				&& com.yourname.radaraddon.guidance.LaserSpotGuidance.tryMitlGuide(world, immediatesourceentity, 9.0, 5.0)) {
			if (com.yourname.radaraddon.munition.MissileBurnout.shouldExpire(immediatesourceentity, com.yourname.radaraddon.munition.MissileBurnout.envelope(immediatesourceentity))) {
				AgmexplodeProcedure.execute(world, x, y, z, immediatesourceentity);
			}
			return;
		}
		if (!radarGuided && immediatesourceentity.getPersistentData().getBoolean("\u9501\u5B9A\u6A21\u5F0F") == true && immediatesourceentity.getPersistentData().getBoolean("\u5750\u6807\u6A21\u5F0F") == false) {
			channel = immediatesourceentity.getPersistentData().getString("\u9891\u9053");
			// 禁止 600 格全实体扫描：VS2 会膨胀 AABB 并拖死服务器；火控制导已接管
			if (false && !world.getEntitiesOfClass(LivingEntity.class, AABB.ofSize(new Vec3(x, y, z), 600, 600, 600), e -> true).isEmpty() && !immediatesourceentity.getPersistentData().getBoolean("jamed")) {
				{
					final Vec3 _center = new Vec3(x, y, z);
					List<Entity> _entfound = world.getEntitiesOfClass(Entity.class, new AABB(_center, _center).inflate(600 / 2d), e -> true).stream().sorted(Comparator.comparingDouble(_entcnd -> _entcnd.distanceToSqr(_center))).toList();
					for (Entity entityiterator : _entfound) {
						if (!(entityiterator == immediatesourceentity) && !(entityiterator instanceof LivingEntity _livEnt31 && _livEnt31.hasEffect(MianbaosModernwarfareModMobEffects.JAMED.get()))
								&& (entityiterator.getPersistentData().getString("channel")).equals(channel)) {
							target = entityiterator;
							if (entityiterator instanceof LivingEntity _entity && !_entity.level().isClientSide())
								_entity.addEffect(new MobEffectInstance(MobEffects.GLOWING, 5, 1, false, false));
							if (entityiterator instanceof LivingEntity _entity && !_entity.level().isClientSide())
								_entity.addEffect(new MobEffectInstance(MianbaosModernwarfareModMobEffects.LOCKON_2.get(), 5, 1, false, false));
							break;
						}
					}
				}
			}
			if (false && !world.getEntitiesOfClass(CountermeasureEntity.class, AABB.ofSize(new Vec3(x, y, z), 600, 600, 600), e -> true).isEmpty()) {
				{
					final Vec3 _center = new Vec3(x, y, z);
					List<Entity> _entfound = world.getEntitiesOfClass(Entity.class, new AABB(_center, _center).inflate(600 / 2d), e -> true).stream().sorted(Comparator.comparingDouble(_entcnd -> _entcnd.distanceToSqr(_center))).toList();
					for (Entity entityiterator : _entfound) {
						if (entityiterator instanceof CountermeasureEntity && !(entityiterator instanceof LivingEntity)) {
							disx2 = entityiterator.getX() - immediatesourceentity.getX();
							disy2 = entityiterator.getY() - immediatesourceentity.getY();
							disz2 = entityiterator.getZ() - immediatesourceentity.getZ();
							dis2 = Math.sqrt(Math.pow(disx2, 2) + Math.pow(disy2, 2) + Math.pow(disz2, 2));
							angle2 = Math.toDegrees(Math.acos((disx2 * immediatesourceentity.getDeltaMovement().x() + disy2 * immediatesourceentity.getDeltaMovement().y() + disz2 * immediatesourceentity.getDeltaMovement().z()) / (dis2 * velocity)));
							if (Math.random() < 0.3 && angle2 <= 90) {
								immediatesourceentity.getPersistentData().putBoolean("jamed", true);
								target = entityiterator;
								break;
							}
						}
					}
				}
			}
			if (!(target == null)) {
				dis_x = target.getX() - immediatesourceentity.getX();
				dis_y = target.getY() - immediatesourceentity.getY();
				dis_z = target.getZ() - immediatesourceentity.getZ();
				dis = Math.sqrt(Math.pow(dis_x, 2) + Math.pow(dis_y, 2) + Math.pow(dis_z, 2));
				angle = Math.toDegrees(Math.acos((dis_x * immediatesourceentity.getDeltaMovement().x() + dis_y * immediatesourceentity.getDeltaMovement().y() + dis_z * immediatesourceentity.getDeltaMovement().z()) / (dis * velocity)));
				MunitionFlightBudget.rememberLaunch(immediatesourceentity);
		if (MunitionFlightBudget.exceeded(immediatesourceentity, com.yourname.radaraddon.munition.MissileBurnout.envelope(immediatesourceentity))
				|| immediatesourceentity.getPersistentData().getDouble("fadongji") > 3000) {
					if (angle <= 90 && target != null) {
						com.yourname.radaraddon.guidance.BreadPnSteer.toward(immediatesourceentity, target.position(), dis <= 80.0, 9.0, false);
					}
				}
			}
		}
		if (!radarGuided && immediatesourceentity.getPersistentData().getBoolean("\u9501\u5B9A\u6A21\u5F0F") == false && immediatesourceentity.getPersistentData().getBoolean("\u5750\u6807\u6A21\u5F0F") == true) {
			dis_x = immediatesourceentity.getPersistentData().getDouble("target_x") - immediatesourceentity.getX();
			dis_y = immediatesourceentity.getPersistentData().getDouble("target_y") - immediatesourceentity.getY();
			dis_z = immediatesourceentity.getPersistentData().getDouble("target_z") - immediatesourceentity.getZ();
			dis = Math.sqrt(Math.pow(dis_x, 2) + Math.pow(dis_y, 2) + Math.pow(dis_z, 2));
			angle = Math.toDegrees(Math.acos((dis_x * immediatesourceentity.getDeltaMovement().x() + dis_y * immediatesourceentity.getDeltaMovement().y() + dis_z * immediatesourceentity.getDeltaMovement().z()) / (dis * velocity)));
			MunitionFlightBudget.rememberLaunch(immediatesourceentity);
			double horiz = Math.sqrt(dis_x * dis_x + dis_z * dis_z);
			if (com.yourname.radaraddon.BreadMissileVsSafety.isArmed(immediatesourceentity)
					&& (dis <= 5.0 || (horiz <= 6.0 && Math.abs(dis_y) <= 12.0))) {
				AgmexplodeProcedure.execute(world, x, y, z, immediatesourceentity);
				return;
			}
			if (!MunitionFlightBudget.exceeded(immediatesourceentity, com.yourname.radaraddon.munition.MissileBurnout.envelope(immediatesourceentity))
					&& immediatesourceentity.getPersistentData().getDouble("fadongji") <= 3000
					&& dis > 5.0 && velocity > 0.05) {
				com.yourname.radaraddon.guidance.BreadPnSteer.toward(immediatesourceentity, new Vec3(
						immediatesourceentity.getPersistentData().getDouble("target_x"),
						immediatesourceentity.getPersistentData().getDouble("target_y"),
						immediatesourceentity.getPersistentData().getDouble("target_z")),
						dis <= 80.0, 9.0, false);
			}
		}
		boolean gpsHome = !radarGuided && immediatesourceentity.getPersistentData().getBoolean("\u9501\u5B9A\u6A21\u5F0F") == false
				&& immediatesourceentity.getPersistentData().getBoolean("\u5750\u6807\u6A21\u5F0F") == true;
		double fd = immediatesourceentity.getPersistentData().getDouble("fadongji");
		if (com.yourname.radaraddon.munition.MissileBurnout.shouldExpire(immediatesourceentity, com.yourname.radaraddon.munition.MissileBurnout.envelope(immediatesourceentity))) {
			AgmexplodeProcedure.execute(world, x, y, z, immediatesourceentity);
		}
	}
}
