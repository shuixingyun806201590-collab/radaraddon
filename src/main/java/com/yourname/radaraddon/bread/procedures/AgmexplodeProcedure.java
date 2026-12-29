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
 * AGM-1 碰炸：TAOV/CBC HE（Hellfire 同路径），不再手拆船坞。
 */
public class AgmexplodeProcedure {
	private static final float POWER = TaovHeBlast.AGM1_POWER;
	private static final float ENTITY_DAMAGE = 42.0F;

	public static void execute(LevelAccessor world, double x, double y, double z, Entity immediatesourceentity) {
		if (immediatesourceentity == null) return;
		if(immediatesourceentity instanceof com.yourname.radaraddon.fleet.SpikeTvguidedEntity){
			com.yourname.radaraddon.fleet.SpikeWarhead.explode(immediatesourceentity,new Vec3(x,y,z));return;
		}
		if (com.yourname.radaraddon.munitions.WeaponFxGate.skipForeign(immediatesourceentity)) return;
		if (!com.yourname.radaraddon.BreadMissileVsSafety.isArmed(immediatesourceentity)) {com.yourname.radaraddon.destruction.TerminalDiag.declined(immediatesourceentity,"unarmed:"+com.yourname.radaraddon.BreadMissileVsSafety.unarmedReason(immediatesourceentity),x,y,z);return;}
		if (!(world instanceof ServerLevel sl)) {
			if (!immediatesourceentity.level().isClientSide()) immediatesourceentity.discard();
			return;
		}
		Vec3 center = new Vec3(x, y, z);
		if (!Double.isFinite(x) || !Double.isFinite(y) || !Double.isFinite(z)) {
			com.yourname.radaraddon.MissileChaseChunkSupport.notifyDestroyed(sl, immediatesourceentity.getId());
			immediatesourceentity.discard();
			return;
		}
		float basePower = immediatesourceentity instanceof com.yourname.radaraddon.bread.entity.Lmur305TvguidedtansheEntity
				? TaovHeBlast.LMUR_POWER : POWER;
		if (!com.yourname.radaraddon.destruction.WeaponDestruction.beginTerminal(immediatesourceentity, center, basePower)) return;
		com.yourname.radaraddon.munitions.WeaponSpectacle.from(world, x, y, z, immediatesourceentity);

		long shipId = AgmVsBlastHelper.targetShipId(immediatesourceentity);
		playSounds(sl, x, y, z);

		Vec3 impulse = immediatesourceentity.getDeltaMovement();
		if (impulse.lengthSqr() < 1.0e-6) impulse = new Vec3(0, -1, 0);

		float power = TaovHeBlast.aiHePower(immediatesourceentity, basePower);
		try {
			AgmVsBlastHelper.sphereBlast(sl, immediatesourceentity, center, power, shipId, impulse);
		} catch (Throwable t) {
			com.yourname.radaraddon.RadarAddonLog.warn("[Agmexplode] sphereBlast failed: " + t.getMessage());
		}

		try {
			damageNearbyLiving(sl, immediatesourceentity, center, power / POWER);
		} catch (Throwable ignored) {}
		try {
			compactParticles(sl, center);
		} catch (Throwable ignored) {}

		com.yourname.radaraddon.MissileChaseChunkSupport.notifyDestroyed(sl, immediatesourceentity.getId());
		if (!immediatesourceentity.level().isClientSide()) {
			immediatesourceentity.discard();
		}
	}

	/** 只伤生物，小盒；禁止 Entity.class + 大 inflate（VS2 会膨胀 AABB） */
	private static void damageNearbyLiving(ServerLevel world, Entity source, Vec3 center, float scale) {
		final Vec3 _world = com.yourname.radaraddon.destruction.BlastWorldPoint.worldOrNull(world, center);
		final Vec3 _at = _world != null ? _world : center;
		final Vec3 _ray = com.yourname.radaraddon.destruction.LegacyBlastShield.center(world, source, center.x, center.y, center.z);
		double r = Math.min(AgmVsBlastHelper.MAX_RADIUS, 12.0);
		AABB box = new AABB(_at, _at).inflate(r);
		List<LivingEntity> found = world.getEntitiesOfClass(LivingEntity.class, box, LivingEntity::isAlive);
		float dmg = ENTITY_DAMAGE * Math.max(0.25F, scale);
		for (LivingEntity ent : found) {
			double dist = ent.position().distanceTo(_at);
			if (dist > r) continue;
			float falloff = (float) (1.0 - dist / r);
			float s = 0f;
			if (_world != null && _ray != null) s = com.yourname.radaraddon.destruction.LegacyBlastShield.seen(world, _ray, ent);
			if (s > 0f) ent.hurt(new DamageSource(world.registryAccess().registryOrThrow(Registries.DAMAGE_TYPE)
							.getHolderOrThrow(DamageTypes.EXPLOSION)),
					(float) com.yourname.radaraddon.destruction.LegacyBlastShield.scale(dmg * (0.35F + 0.65F * falloff), s));
			if (ent instanceof Player || ent instanceof ServerPlayer) {
				ent.getCapability(MianbaosModernwarfareModVariables.PLAYER_VARIABLES_CAPABILITY, null).ifPresent(capability -> {
					capability.camera_shake = true;
					capability.camera_shake_time = 40;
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
			level.sendParticles(player, large, true, center.x, center.y, center.z, 4, 0.8, 0.6, 0.8, 0.08);
			level.sendParticles(player, small, true, center.x, center.y, center.z, 8, 1.2, 1.0, 1.2, 0.1);
		}
	}

	private static void playSounds(Level level, double x, double y, double z) {
		if (level.isClientSide()) return;
		var a = ForgeRegistries.SOUND_EVENTS.getValue(new ResourceLocation("radaraddon", "missile_explode"));
		var b = ForgeRegistries.SOUND_EVENTS.getValue(new ResourceLocation("radaraddon", "explode_far_sound3"));
		if (a != null) {
			level.playSound(null, BlockPos.containing(x, y, z), a, SoundSource.NEUTRAL, 8,
					(float) Mth.nextDouble(RandomSource.create(), 0.85, 1.05));
		}
		if (b != null) {
			level.playSound(null, BlockPos.containing(x, y, z), b, SoundSource.NEUTRAL, 16,
					(float) Mth.nextDouble(RandomSource.create(), 0.8, 1));
		}
	}
}
