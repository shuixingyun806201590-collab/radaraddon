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

public class Agm2trailProcedure {
	public static void execute(LevelAccessor world, double x, double y, double z, Entity immediatesourceentity) {
		if (immediatesourceentity == null)
			return;
		if (com.yourname.radaraddon.AamDropSafe.tickSuppressFlight(immediatesourceentity))
			return;
		String channel = "";
		Entity target_entity = null;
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
		// 禁止每 tick /forceload —— 永久占块 + 拖死服务器
		velocity = Math.sqrt(Math.pow(immediatesourceentity.getDeltaMovement().x(), 2) + Math.pow(immediatesourceentity.getDeltaMovement().y(), 2) + Math.pow(immediatesourceentity.getDeltaMovement().z(), 2));
		immediatesourceentity.getPersistentData().putDouble("fadongji", (immediatesourceentity.getPersistentData().getDouble("fadongji") + 1));
		immediatesourceentity.setNoGravity(!com.yourname.radaraddon.munition.MissileBurnout.wantsGravity(immediatesourceentity));
		var opticalContext = com.yourname.radaraddon.eo.OpticalWeaponService.flightContext(immediatesourceentity);
		if (opticalContext != null && opticalContext.mode() == com.yourname.radaraddon.eo.WeaponSeekerMode.GPS
				&& opticalContext.aim() != null && com.yourname.radaraddon.BreadMissileVsSafety.isArmed(immediatesourceentity)) {
			Vec3 gpsDelta = opticalContext.aim().subtract(immediatesourceentity.position());
			double gpsHorizontal = Math.hypot(gpsDelta.x, gpsDelta.z);
			if ((gpsDelta.lengthSqr() <= 25 || (gpsHorizontal <= 6 && Math.abs(gpsDelta.y) <= 12))) {
				Agm2explodeProcedure.execute(world, x, y, z, immediatesourceentity); return;
			}
		}
		boolean opticalGuided = com.yourname.radaraddon.eo.OpticalWeaponService.guide(immediatesourceentity);
		boolean radarGuided = opticalGuided || com.yourname.radaraddon.guidance.GuidanceAuthority.shouldSkipBreadHoming(immediatesourceentity);
		if (com.yourname.radaraddon.munition.MissileBurnout.showExhaust(immediatesourceentity)) {
			world.addParticle((SimpleParticleType) (MianbaosModernwarfareModParticleTypes.ROCKETMISSILETRAIL_3.get()), x, y, z, 0, 0, 0);
			world.addParticle((SimpleParticleType) (MianbaosModernwarfareModParticleTypes.NEWSMOKE_2.get()), x, y, z, (Mth.nextDouble(RandomSource.create(), -0.5, 0.5)), (Mth.nextDouble(RandomSource.create(), -0.5, 0.5)),
					(Mth.nextDouble(RandomSource.create(), -0.5, 0.5)));
			world.addParticle((SimpleParticleType) (MianbaosModernwarfareModParticleTypes.NEWSMOKE_2.get()), x, y, z, (Mth.nextDouble(RandomSource.create(), -0.5, 0.5)), (Mth.nextDouble(RandomSource.create(), -0.5, 0.5)),
					(Mth.nextDouble(RandomSource.create(), -0.5, 0.5)));
		}
		if (!radarGuided && immediatesourceentity.getPersistentData().getBoolean("\u9501\u5B9A\u6A21\u5F0F") == true && immediatesourceentity.getPersistentData().getBoolean("\u5750\u6807\u6A21\u5F0F") == false) {
			if (false && !world.getEntitiesOfClass(LivingEntity.class, AABB.ofSize(new Vec3(x, y, z), 600, 600, 600), e -> true).isEmpty() && !immediatesourceentity.getPersistentData().getBoolean("jamed")) {
				{
					final Vec3 _center = new Vec3(x, y, z);
					List<Entity> _entfound = world.getEntitiesOfClass(Entity.class, new AABB(_center, _center).inflate(600 / 2d), e -> true).stream().sorted(Comparator.comparingDouble(_entcnd -> _entcnd.distanceToSqr(_center))).toList();
					for (Entity entityiterator : _entfound) {
						if (!(immediatesourceentity == entityiterator) && !(entityiterator instanceof LivingEntity _livEnt27 && _livEnt27.hasEffect(MianbaosModernwarfareModMobEffects.JAMED.get()))
								&& (entityiterator.getPersistentData().getString("channel")).equals(immediatesourceentity.getPersistentData().getString("\u9891\u9053"))) {
							target_entity = entityiterator;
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
								target_entity = entityiterator;
								break;
							}
						}
					}
				}
			}
			if (!(target_entity == null)) {
				dis_x = target_entity.getX() - immediatesourceentity.getX();
				dis_y = target_entity.getY() - immediatesourceentity.getY();
				dis_z = target_entity.getZ() - immediatesourceentity.getZ();
				dis = Math.sqrt(Math.pow(dis_x, 2) + Math.pow(dis_y, 2) + Math.pow(dis_z, 2));
				angle = Math.toDegrees(Math.acos((dis_x * immediatesourceentity.getDeltaMovement().x() + dis_y * immediatesourceentity.getDeltaMovement().y() + dis_z * immediatesourceentity.getDeltaMovement().z()) / (dis * velocity)));
				immediatesourceentity.getPersistentData().putDouble("fadongji2", (immediatesourceentity.getPersistentData().getDouble("fadongji2") + 1));
				if (target_entity != null && immediatesourceentity.getPersistentData().getDouble("fadongji2") >= 11 && immediatesourceentity.getPersistentData().getDouble("fadongji2") <= 30) {
					com.yourname.radaraddon.guidance.BreadPnSteer.toward(immediatesourceentity, target_entity.position(), false, 0.0, true, 0.5);
				}
				if (target_entity != null && immediatesourceentity.getPersistentData().getDouble("fadongji2") > 30) {
					double horizLock = Math.sqrt(Math.pow(dis_x, 2) + Math.pow(dis_z, 2));
					if (horizLock > 100) {
						com.yourname.radaraddon.guidance.BreadPnSteer.toward(immediatesourceentity, target_entity.position(), false, 0.0, true);
					}
					if (horizLock <= 100) {
						com.yourname.radaraddon.guidance.BreadPnSteer.toward(immediatesourceentity, target_entity.position(), true, 0.0, false);
					}
				}
			}
		}
		if (!radarGuided && immediatesourceentity.getPersistentData().getBoolean("\u9501\u5B9A\u6A21\u5F0F") == false && immediatesourceentity.getPersistentData().getBoolean("\u5750\u6807\u6A21\u5F0F") == true) {
			velocity = Math.sqrt(immediatesourceentity.getDeltaMovement().x() * immediatesourceentity.getDeltaMovement().x() + immediatesourceentity.getDeltaMovement().y() * immediatesourceentity.getDeltaMovement().y()
					+ immediatesourceentity.getDeltaMovement().z() * immediatesourceentity.getDeltaMovement().z());
			dis_x = immediatesourceentity.getPersistentData().getDouble("target_x") - immediatesourceentity.getX();
			dis_y = immediatesourceentity.getPersistentData().getDouble("target_y") - immediatesourceentity.getY();
			dis_z = immediatesourceentity.getPersistentData().getDouble("target_z") - immediatesourceentity.getZ();
			dis = Math.sqrt(Math.pow(dis_x, 2) + Math.pow(dis_y, 2) + Math.pow(dis_z, 2));
			angle = Math.toDegrees(Math.acos((dis_x * immediatesourceentity.getDeltaMovement().x() + dis_y * immediatesourceentity.getDeltaMovement().y() + dis_z * immediatesourceentity.getDeltaMovement().z()) / (dis * velocity)));
			MunitionFlightBudget.rememberLaunch(immediatesourceentity);
			double horiz = Math.sqrt(dis_x * dis_x + dis_z * dis_z);
			if (com.yourname.radaraddon.BreadMissileVsSafety.isArmed(immediatesourceentity)
					&& (dis <= 5.0 || (horiz <= 6.0 && Math.abs(dis_y) <= 12.0))) {
				Agm2explodeProcedure.execute(world, x, y, z, immediatesourceentity);
				return;
			}
			if (dis > 5.0 && velocity > 0.05) {
				Vec3 aim = new Vec3(
						immediatesourceentity.getPersistentData().getDouble("target_x"),
						immediatesourceentity.getPersistentData().getDouble("target_y"),
						immediatesourceentity.getPersistentData().getDouble("target_z"));
				double fadongji = immediatesourceentity.getPersistentData().getDouble("fadongji");
				if (fadongji < 10) {
					com.yourname.radaraddon.guidance.BreadPnSteer.toward(immediatesourceentity, aim, false, 0.0, true);
				} else if (fadongji >= 10 && fadongji <= 30) {
					com.yourname.radaraddon.guidance.BreadPnSteer.toward(immediatesourceentity, aim, false, 0.0, true, 0.5);
				} else if (!MunitionFlightBudget.exceeded(immediatesourceentity, CombatRangeConfig.AGM_FLY)
						&& fadongji <= 3000) {
					if (horiz > 100) {
						com.yourname.radaraddon.guidance.BreadPnSteer.toward(immediatesourceentity, aim, false, 0.0, true);
					} else {
						com.yourname.radaraddon.guidance.BreadPnSteer.toward(immediatesourceentity, aim, true, 0.0, false);
					}
				}
			}
		}
		boolean gpsHome = !radarGuided && immediatesourceentity.getPersistentData().getBoolean("\u9501\u5B9A\u6A21\u5F0F") == false
				&& immediatesourceentity.getPersistentData().getBoolean("\u5750\u6807\u6A21\u5F0F") == true;
		double fd = immediatesourceentity.getPersistentData().getDouble("fadongji");
		if (com.yourname.radaraddon.munition.MissileBurnout.shouldExpire(immediatesourceentity, CombatRangeConfig.AGM_FLY)) {
			Agm2explodeProcedure.execute(world, x, y, z, immediatesourceentity);
		}
	}
}
