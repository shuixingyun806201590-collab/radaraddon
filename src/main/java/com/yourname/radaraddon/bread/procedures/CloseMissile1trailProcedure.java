package com.yourname.radaraddon.bread.procedures;

import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.Vec2;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.level.block.LiquidBlock;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.Level;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.monster.Monster;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.util.RandomSource;
import net.minecraft.util.Mth;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.network.chat.Component;
import net.minecraft.core.particles.SimpleParticleType;
import net.minecraft.core.BlockPos;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.CommandSource;

import com.yourname.radaraddon.MissileGuidanceSystem;
import com.yourname.radaraddon.combat.CombatRangeConfig;
import com.yourname.radaraddon.combat.MunitionFlightBudget;
import com.yourname.radaraddon.guidance.LivingAamGuidance;
import com.yourname.radaraddon.guidance.aam.AamProfile;
import com.yourname.radaraddon.guidance.aam.AamSeekerOutcome;
import com.yourname.radaraddon.bread.init.MianbaosModernwarfareModParticleTypes;
import com.yourname.radaraddon.bread.init.MianbaosModernwarfareModMobEffects;
import com.yourname.radaraddon.bread.entity.CountermeasureEntity;

import java.util.List;
import java.util.Comparator;

public class CloseMissile1trailProcedure {
	public static void execute(LevelAccessor world, double x, double y, double z, Entity immediatesourceentity) {
		if (immediatesourceentity == null)
			return;
		if (com.yourname.radaraddon.AamDropSafe.tickSuppressFlight(immediatesourceentity))
			return;
		Entity target = null;
		double dis = 0;
		double dis_x = 0;
		double dis_y = 0;
		double dis_z = 0;
		double velocity = 0;
		double angle = 0;
		double dis_x2 = 0;
		double dis_y2 = 0;
		double dis_z2 = 0;
		double dis2 = 0;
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
		// 跨区飞行由 WeaponFlightChunkSupport 的临时票维护。
		immediatesourceentity.getPersistentData().putDouble("fadongji1", (immediatesourceentity.getPersistentData().getDouble("fadongji1") + 1));
		immediatesourceentity.setNoGravity(!com.yourname.radaraddon.munition.MissileBurnout.wantsGravity(immediatesourceentity));
		if (com.yourname.radaraddon.munition.MissileBurnout.showExhaust(immediatesourceentity)) {
			world.addParticle((SimpleParticleType) (MianbaosModernwarfareModParticleTypes.ROCKETMISSILETRAIL_3.get()), x, y, z, 0, 0, 0);
			world.addParticle((SimpleParticleType) (MianbaosModernwarfareModParticleTypes.NEWSMOKE_2.get()), x, y, z, (Mth.nextDouble(RandomSource.create(), -0.5, 0.5)), (Mth.nextDouble(RandomSource.create(), -0.5, 0.5)),
					(Mth.nextDouble(RandomSource.create(), -0.5, 0.5)));
			world.addParticle((SimpleParticleType) (MianbaosModernwarfareModParticleTypes.NEWSMOKE_2.get()), x, y, z, (Mth.nextDouble(RandomSource.create(), -0.5, 0.5)), (Mth.nextDouble(RandomSource.create(), -0.5, 0.5)),
					(Mth.nextDouble(RandomSource.create(), -0.5, 0.5)));
		}
		if (immediatesourceentity.getPersistentData().getDouble("fadongji1") <= 10
				&& !com.yourname.radaraddon.guidance.GuidanceAuthority.shouldSkipBreadHoming(immediatesourceentity)) {
			immediatesourceentity
					.setDeltaMovement(new Vec3((immediatesourceentity.getDeltaMovement().x() * com.yourname.radaraddon.flight.MissileTuning.boost(immediatesourceentity, Math.pow(5, 0.1))), (immediatesourceentity.getDeltaMovement().y() * com.yourname.radaraddon.flight.MissileTuning.boost(immediatesourceentity, Math.pow(5, 0.1))), (immediatesourceentity.getDeltaMovement().z() * com.yourname.radaraddon.flight.MissileTuning.boost(immediatesourceentity, Math.pow(5, 0.1)))));
		}
		velocity = Math.sqrt(immediatesourceentity.getDeltaMovement().x() * immediatesourceentity.getDeltaMovement().x() + immediatesourceentity.getDeltaMovement().y() * immediatesourceentity.getDeltaMovement().y()
				+ immediatesourceentity.getDeltaMovement().z() * immediatesourceentity.getDeltaMovement().z());
		// 近距红外：仅锥内按热源自主截获，不锁 LivingEntity、trail 不 90° 必偏
		var kind = com.yourname.radaraddon.guidance.aam.AamKind.fromEntity(immediatesourceentity);
		boolean irOnly = kind.isIrOnly();
		if (immediatesourceentity.getPersistentData().getDouble("fadongji1") >= 8
				&& !MissileGuidanceSystem.isRadarGuided(immediatesourceentity)) {
			if (irOnly) {
				var prof = com.yourname.radaraddon.guidance.aam.AamProfile.of(kind);
				MissileGuidanceSystem.tryAcquireNearestShip(immediatesourceentity,
						Math.min(CombatRangeConfig.CLOSE_AAM_LOCK, prof.seekerRange()),
						com.yourname.radaraddon.guidance.aam.IrUncage.liveHalfCone(immediatesourceentity, prof));
			}
		}
		boolean radarGuided = MissileGuidanceSystem.isRadarGuided(immediatesourceentity);
		if (!irOnly && !radarGuided
				&& !immediatesourceentity.getPersistentData().getBoolean(LivingAamGuidance.NBT_LOST)
				&& !world.getEntitiesOfClass(LivingEntity.class, AABB.ofSize(new Vec3(x, y, z), 200, 200, 200), e -> true).isEmpty() && !immediatesourceentity.getPersistentData().getBoolean("jamed") && !(McreatorEntityUuid.fromString(immediatesourceentity.getPersistentData().getString("\u6240\u5C5E"), world instanceof Level _lv ? _lv : null) == null)) {
			{
				final Vec3 _center = new Vec3(x, y, z);
				List<Entity> _entfound = world.getEntitiesOfClass(Entity.class, new AABB(_center, _center).inflate(200 / 2d), e -> true).stream().sorted(Comparator.comparingDouble(_entcnd -> _entcnd.distanceToSqr(_center))).toList();
				for (Entity entityiterator : _entfound) {
					if ((entityiterator instanceof LivingEntity && !(entityiterator instanceof PathfinderMob) && !(entityiterator instanceof Player) && !(entityiterator instanceof ServerPlayer) || entityiterator instanceof Monster
							|| entityiterator instanceof Player
									&& !((entityiterator instanceof LivingEntity _teamEnt && _teamEnt.level().getScoreboard().getPlayersTeam(_teamEnt instanceof Player _pl ? _pl.getGameProfile().getName() : _teamEnt.getStringUUID()) != null
											? _teamEnt.level().getScoreboard().getPlayersTeam(_teamEnt instanceof Player _pl ? _pl.getGameProfile().getName() : _teamEnt.getStringUUID()).getName()
											: "").equals(McreatorEntityUuid.fromString(immediatesourceentity.getPersistentData().getString("\u6240\u5C5E"), world instanceof Level _lv ? _lv : null) instanceof LivingEntity _teamEnt
													&& _teamEnt.level().getScoreboard().getPlayersTeam(_teamEnt instanceof Player _pl ? _pl.getGameProfile().getName() : _teamEnt.getStringUUID()) != null
															? _teamEnt.level().getScoreboard().getPlayersTeam(_teamEnt instanceof Player _pl ? _pl.getGameProfile().getName() : _teamEnt.getStringUUID()).getName()
															: ""))
									&& (entityiterator.isPassenger() || entityiterator instanceof Player player && player.getAbilities().flying)
							|| entityiterator instanceof ServerPlayer
									&& !((entityiterator instanceof LivingEntity _teamEnt && _teamEnt.level().getScoreboard().getPlayersTeam(_teamEnt instanceof Player _pl ? _pl.getGameProfile().getName() : _teamEnt.getStringUUID()) != null
											? _teamEnt.level().getScoreboard().getPlayersTeam(_teamEnt instanceof Player _pl ? _pl.getGameProfile().getName() : _teamEnt.getStringUUID()).getName()
											: "").equals(McreatorEntityUuid.fromString(immediatesourceentity.getPersistentData().getString("\u6240\u5C5E"), world instanceof Level _lv ? _lv : null) instanceof LivingEntity _teamEnt
													&& _teamEnt.level().getScoreboard().getPlayersTeam(_teamEnt instanceof Player _pl ? _pl.getGameProfile().getName() : _teamEnt.getStringUUID()) != null
															? _teamEnt.level().getScoreboard().getPlayersTeam(_teamEnt instanceof Player _pl ? _pl.getGameProfile().getName() : _teamEnt.getStringUUID()).getName()
															: ""))
									&& (entityiterator.isPassenger() || entityiterator instanceof Player player && player.getAbilities().flying))
							&& !entityiterator.isInWaterOrBubble() && !((world.getBlockState(BlockPos.containing(entityiterator.getX(), entityiterator.getY(), entityiterator.getZ()))).getBlock() instanceof LiquidBlock)
							&& !(world.getBlockState(BlockPos.containing(entityiterator.getX(), entityiterator.getY(), entityiterator.getZ()))).getFluidState().isSource() && !entityiterator.onGround()
							&& !(entityiterator instanceof LivingEntity _livEnt61 && _livEnt61.hasEffect(MianbaosModernwarfareModMobEffects.JAMED.get()))) {
						target = entityiterator;
						if (entityiterator instanceof LivingEntity _entity && !_entity.level().isClientSide())
							_entity.addEffect(new MobEffectInstance(MianbaosModernwarfareModMobEffects.LOCKON_2.get(), 5, 1, false, false));
						if (entityiterator instanceof LivingEntity _entity && !_entity.level().isClientSide())
							_entity.addEffect(new MobEffectInstance(MobEffects.GLOWING, 5, 1, false, false));
						if (entityiterator instanceof Player _player && !_player.level().isClientSide())
							_player.displayClientMessage(Component.literal("\u5BFC\u5F39\u6765\u88AD\uFF01\uFF01\uFF01"), true);
						break;
					}
				}
			}
		}
		if (!radarGuided && target != null && world instanceof ServerLevel sl
				&& immediatesourceentity.getPersistentData().getDouble("fadongji1") >= 10
				&& immediatesourceentity.getPersistentData().getDouble("fadongji1") <= 2000) {
			AamProfile profile = AamProfile.of(kind);
			AamSeekerOutcome outcome = LivingAamGuidance.guide(sl, immediatesourceentity, target, profile);
			if (outcome == AamSeekerOutcome.AIRBURST
					|| immediatesourceentity.position().distanceTo(target.position()) <= 10.0) {
				CloseMissileexplodeProcedure.execute(world, x, y, z, immediatesourceentity);
			}
		}
		MunitionFlightBudget.rememberLaunch(immediatesourceentity);
		if (com.yourname.radaraddon.munition.MissileBurnout.shouldExpire(immediatesourceentity, CombatRangeConfig.CLOSE_AAM_FLY)) {
			CloseMissileexplodeProcedure.execute(world, x, y, z, immediatesourceentity);
		}
	}
}
