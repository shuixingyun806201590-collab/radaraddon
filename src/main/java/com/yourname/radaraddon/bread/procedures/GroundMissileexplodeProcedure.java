package com.yourname.radaraddon.bread.procedures;

import net.minecraftforge.registries.ForgeRegistries;

import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.Level;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.util.RandomSource;
import net.minecraft.util.Mth;
import net.minecraft.sounds.SoundSource;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.core.registries.Registries;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.SimpleParticleType;

import com.yourname.radaraddon.bread.init.MianbaosModernwarfareModParticleTypes;
import com.yourname.radaraddon.bread.network.MianbaosModernwarfareModVariables;
import com.yourname.radaraddon.munitions.TaovHeBlast;

import java.util.List;

/**
 * 垂发战斗部：TAOV/CBC HE（与 Hellfire 同路径），碰炸后按装甲吃方块。
 */
public class GroundMissileexplodeProcedure {
	private static final float POWER = TaovHeBlast.VLS_POWER;
	private static final float ENTITY_DAMAGE = 90.0F;
	private static final double ENTITY_RADIUS = 40.0;

	public static void execute(LevelAccessor world, double x, double y, double z, Entity immediatesourceentity) {
		if (immediatesourceentity == null) return;
		if (com.yourname.radaraddon.munitions.WeaponFxGate.skipForeign(immediatesourceentity)) return;
		if (!com.yourname.radaraddon.BreadMissileVsSafety.isArmed(immediatesourceentity)) {com.yourname.radaraddon.destruction.TerminalDiag.declined(immediatesourceentity,"unarmed:"+com.yourname.radaraddon.BreadMissileVsSafety.unarmedReason(immediatesourceentity),x,y,z);return;}
		if (com.yourname.radaraddon.BreadMissileVsSafety.isOwnShipBlast(immediatesourceentity, new Vec3(x, y, z))) {com.yourname.radaraddon.destruction.TerminalDiag.declined(immediatesourceentity,"own_ship_blast:"+com.yourname.radaraddon.BreadMissileVsSafety.ownShipBlastReason(immediatesourceentity,new Vec3(x,y,z)),x,y,z);return;}
		boolean sam = com.yourname.radaraddon.guidance.aam.AamKind.isVlsSamName(
				immediatesourceentity.getClass().getName());
		if (sam && !com.yourname.radaraddon.munition.MissileDetonateGate.claim(immediatesourceentity)) {
			com.yourname.radaraddon.destruction.TerminalDiag.declined(immediatesourceentity,"already_claimed",x,y,z);
			return;
		}
		if (!(world instanceof ServerLevel sl)) {
			if (!immediatesourceentity.level().isClientSide()) immediatesourceentity.discard();
			return;
		}
		if (!Double.isFinite(x) || !Double.isFinite(y) || !Double.isFinite(z)) {
			immediatesourceentity.discard();
			return;
		}
		if (!com.yourname.radaraddon.destruction.WeaponDestruction.beginTerminal(immediatesourceentity, new Vec3(x,y,z), POWER)) return;
		com.yourname.radaraddon.munitions.WeaponSpectacle.from(world, x, y, z, immediatesourceentity);

		Vec3 center = new Vec3(x, y, z);
		long shipId = AgmVsBlastHelper.targetShipId(immediatesourceentity);
		Vec3 impulse = immediatesourceentity.getDeltaMovement();
		if (impulse.lengthSqr() < 1.0e-6) impulse = new Vec3(0, -1, 0);

		float basePower = sam ? TaovHeBlast.VLS_SAM_POWER : POWER;
		float entityDamage = sam ? 45.0F : ENTITY_DAMAGE;
		double entityRadius = sam ? 10.0 : ENTITY_RADIUS;
		float power = TaovHeBlast.aiHePower(immediatesourceentity, basePower);
		playSounds(sl, x, y, z, immediatesourceentity);
		try {
			AgmVsBlastHelper.sphereBlast(sl, immediatesourceentity, center, power, shipId, impulse, sam);
			if (!sam) {
				com.yourname.radaraddon.munitions.AiCombatMass.onPercent(
						sl, x, y, z, immediatesourceentity, shipId,
						com.yourname.radaraddon.munitions.AiCombatMass.ORDINANCE_HE_FRACTION);
			}
		} catch (Throwable t) {
			com.yourname.radaraddon.RadarAddonLog.warn("[VlsExplode] blast failed: " + t.getMessage());
		}
		try {
			damageNearbyLiving(sl, immediatesourceentity, center, power / Math.max(1.0f, basePower), entityDamage, entityRadius);
		} catch (Throwable ignored) {}
		try {
			compactParticles(sl, center);
		} catch (Throwable ignored) {}

		if (!immediatesourceentity.level().isClientSide()) {
			immediatesourceentity.discard();
		}
	}

	private static void damageNearbyLiving(ServerLevel world, Entity missile, Vec3 center, float scale,
			float entityDamage, double entityRadius) {
		final Vec3 _world = com.yourname.radaraddon.destruction.BlastWorldPoint.worldOrNull(world, center);
		final Vec3 _at = _world != null ? _world : center;
		final Vec3 _ray = com.yourname.radaraddon.destruction.LegacyBlastShield.center(world, missile, center.x, center.y, center.z);
		AABB box = new AABB(_at, _at).inflate(entityRadius);
		List<LivingEntity> found = world.getEntitiesOfClass(LivingEntity.class, box, LivingEntity::isAlive);
		float dmg = entityDamage * Math.max(0.25F, scale);
		for (LivingEntity ent : found) {
			double dist = ent.position().distanceTo(_at);
			if (dist > entityRadius) continue;
			float falloff = (float) (1.0 - dist / entityRadius);
			float applied = dmg * (0.35F + 0.65F * falloff);
			float s = 0f;
			if (_world != null && _ray != null) s = com.yourname.radaraddon.destruction.LegacyBlastShield.seen(world, _ray, ent);
			if (s > 0f) {
				com.yourname.radaraddon.deadlystrike.DsHurtReceipts.hurtWithSource(missile, ent, new DamageSource(world.registryAccess().registryOrThrow(Registries.DAMAGE_TYPE)
								.getHolderOrThrow(DamageTypes.EXPLOSION)),
						(float) com.yourname.radaraddon.destruction.LegacyBlastShield.scale(applied, s));
			}
			if (ent instanceof Player || ent instanceof ServerPlayer) {
				ent.getCapability(MianbaosModernwarfareModVariables.PLAYER_VARIABLES_CAPABILITY, null).ifPresent(capability -> {
					capability.camera_shake = true;
					capability.camera_shake_time = 80;
					capability.syncPlayerVariables(ent);
				});
			}
		}
	}

	private static void compactParticles(ServerLevel level, Vec3 center) {
		SimpleParticleType large = MianbaosModernwarfareModParticleTypes.EXPLOSIONLARGE.get();
		SimpleParticleType small = MianbaosModernwarfareModParticleTypes.EXPLOSIONSMALL.get();
		for (ServerPlayer player : level.players()) {
			if (player.distanceToSqr(center) > 256 * 256) continue;
			level.sendParticles(player, large, true, center.x, center.y, center.z, 8, 1.4, 1.0, 1.4, 0.1);
			level.sendParticles(player, small, true, center.x, center.y, center.z, 14, 2.0, 1.4, 2.0, 0.12);
		}
	}

	private static void playSounds(Level level, double x, double y, double z, Entity src) {
		if (level.isClientSide()) return;
		if (src instanceof com.yourname.radaraddon.ordnance.OrdinanceMissileEntity && level instanceof ServerLevel sl) {
			com.yourname.radaraddon.ordnance.OrdinanceFlightAudio.playDetonate(sl, x, y, z);
			return;
		}
		var a = ForgeRegistries.SOUND_EVENTS.getValue(new ResourceLocation("radaraddon", "bomb_explode_3"));
		var b = ForgeRegistries.SOUND_EVENTS.getValue(new ResourceLocation("radaraddon", "explode_far_sound4"));
		if (a != null) {
			level.playSound(null, BlockPos.containing(x, y, z), a, SoundSource.NEUTRAL, 16,
					(float) Mth.nextDouble(RandomSource.create(), 0.8, 1));
		}
		if (b != null) {
			level.playSound(null, BlockPos.containing(x, y, z), b, SoundSource.NEUTRAL, 32,
					(float) Mth.nextDouble(RandomSource.create(), 0.7, 1));
		}
	}
}
