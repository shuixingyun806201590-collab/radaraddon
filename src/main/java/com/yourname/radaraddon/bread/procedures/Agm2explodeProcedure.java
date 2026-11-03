package com.yourname.radaraddon.bread.procedures;

import net.minecraftforge.registries.ForgeRegistries;

import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.Vec2;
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
import net.minecraft.network.chat.Component;
import net.minecraft.core.registries.Registries;
import net.minecraft.core.BlockPos;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.CommandSource;

import com.yourname.radaraddon.bread.network.MianbaosModernwarfareModVariables;
import com.yourname.radaraddon.munitions.TaovHeBlast;
import com.yourname.radaraddon.vs2.VsShipCache;

import java.util.List;
import java.util.Comparator;

/**
 * AGM-2：碰炸后沿速度/目标方向打 TAOV HE 射流。
 */
public class Agm2explodeProcedure {
	private static final double CONE_LENGTH = 12.0;
	private static final double HALF_ANGLE_DEG = 24.0;
	private static final float CORE_POWER = TaovHeBlast.AGM2_POWER;
	private static final float CORE_DAMAGE = 52.0F;
	private static final float EDGE_DAMAGE = 22.0F;
	private static long nextConeFailLogMs;

	public static void execute(LevelAccessor world, double x, double y, double z, Entity immediatesourceentity) {
		if (immediatesourceentity == null)
			return;
		if (com.yourname.radaraddon.munitions.WeaponFxGate.skipForeign(immediatesourceentity)) return;
		if (!com.yourname.radaraddon.BreadMissileVsSafety.isArmed(immediatesourceentity))
			{com.yourname.radaraddon.destruction.TerminalDiag.declined(immediatesourceentity,"unarmed:"+com.yourname.radaraddon.BreadMissileVsSafety.unarmedReason(immediatesourceentity),x,y,z);return;}
		if (!com.yourname.radaraddon.destruction.WeaponDestruction.beginTerminal(immediatesourceentity, new Vec3(x,y,z), TaovHeBlast.AGM2_POWER)) return;
		com.yourname.radaraddon.munitions.WeaponSpectacle.from(world, x, y, z, immediatesourceentity);

		Vec3 origin = new Vec3(x, y, z);
		Vec3 jetDir = resolveJetDirection(world, immediatesourceentity, origin);
		if (jetDir.lengthSqr() < 1.0e-8) jetDir = new Vec3(0, -1, 0);
		else jetDir = jetDir.normalize();

		long shipId = AgmVsBlastHelper.targetShipId(immediatesourceentity);

		if (world instanceof ServerLevel sl) {
			// 禁止 forceload remove all
			playSounds(sl, x, y, z);
			try {
				float power = TaovHeBlast.aiHePower(immediatesourceentity, CORE_POWER);
				AgmVsBlastHelper.coneBlast(sl, immediatesourceentity, origin, jetDir, CONE_LENGTH, power, shipId);
			} catch (Throwable t) {
				long now = System.currentTimeMillis();
				if (now >= nextConeFailLogMs) {
					nextConeFailLogMs = now + 10_000L;
					com.yourname.radaraddon.RadarAddonLog.warn("[Agm2explode] coneBlast failed; further failures muted 10s", t);
				}
			}
			try {
				damageConeEntities(sl, immediatesourceentity, origin, jetDir);
			} catch (Throwable t) {
				long now = System.currentTimeMillis();
				if (now >= nextConeFailLogMs) {
					nextConeFailLogMs = now + 10_000L;
					com.yourname.radaraddon.RadarAddonLog.warn("[Agm2explode] cone entity damage failed; further failures muted 10s", t);
				}
			}
		}

		if (world instanceof ServerLevel sl) {
			com.yourname.radaraddon.MissileChaseChunkSupport.notifyDestroyed(sl, immediatesourceentity.getId());
		}
		if (!immediatesourceentity.level().isClientSide())
			immediatesourceentity.discard();
	}

	private static Vec3 resolveJetDirection(LevelAccessor world, Entity missile, Vec3 origin) {
		long shipId = missile.getPersistentData().getLong("target_ship");
		if (shipId != 0L && world instanceof ServerLevel sl) {
			return VsShipCache.get(sl, shipId)
					.map(s -> s.pos().subtract(origin))
					.filter(v -> v.lengthSqr() > 1.0e-4)
					.orElseGet(() -> fallbackDir(missile, origin));
		}
		return fallbackDir(missile, origin);
	}

	private static Vec3 fallbackDir(Entity missile, Vec3 origin) {
		Vec3 vel = missile.getDeltaMovement();
		if (vel.lengthSqr() > 1.0e-6) return vel;
		double tx = missile.getPersistentData().getDouble("x_target");
		double ty = missile.getPersistentData().getDouble("y_target");
		double tz = missile.getPersistentData().getDouble("z_target");
		if (tx != 0 || ty != 0 || tz != 0) {
			Vec3 to = new Vec3(tx, ty, tz).subtract(origin);
			if (to.lengthSqr() > 1.0e-4) return to;
		}
		return new Vec3(0, -1, 0);
	}

	private static void damageConeEntities(ServerLevel world, Entity source, Vec3 origin, Vec3 jetDir) {
		final Vec3 _world = com.yourname.radaraddon.destruction.BlastWorldPoint.worldOrNull(world, origin);
		final Vec3 _at = _world != null ? _world : origin;
		final Vec3 _ray = com.yourname.radaraddon.destruction.LegacyBlastShield.center(world, source, origin.x, origin.y, origin.z);
		double cosHalf = Math.cos(Math.toRadians(HALF_ANGLE_DEG));
		List<LivingEntity> found = world.getEntitiesOfClass(LivingEntity.class,
				new AABB(_at, _at).inflate(CONE_LENGTH + 1.0), LivingEntity::isAlive);
		for (LivingEntity ent : found) {
			Vec3 ep = ent.position().add(0, ent.getBbHeight() * 0.45, 0);
			Vec3 from = ep.subtract(_at);
			double dist = from.length();
			if (dist < 0.15 || dist > CONE_LENGTH) continue;
			double align = jetDir.dot(from.scale(1.0 / dist));
			if (align < cosHalf) continue;
			float t = (float) (1.0 - dist / CONE_LENGTH);
			float dmg = EDGE_DAMAGE + (CORE_DAMAGE - EDGE_DAMAGE) * t * (float) align;
			float s = 0f;
			if (_world != null && _ray != null) s = com.yourname.radaraddon.destruction.LegacyBlastShield.seen(world, _ray, ent);
			if (s > 0f) ent.hurt(new DamageSource(world.registryAccess().registryOrThrow(Registries.DAMAGE_TYPE).getHolderOrThrow(DamageTypes.EXPLOSION)), (float) com.yourname.radaraddon.destruction.LegacyBlastShield.scale(dmg, s));
			if (ent instanceof Player || ent instanceof ServerPlayer) {
				ent.getCapability(MianbaosModernwarfareModVariables.PLAYER_VARIABLES_CAPABILITY, null).ifPresent(capability -> {
					capability.camera_shake = true;
					capability.camera_shake_time = 45;
					capability.syncPlayerVariables(ent);
				});
			}
		}
	}

	private static void playSounds(Level level, double x, double y, double z) {
		if (!level.isClientSide()) {
			level.playSound(null, BlockPos.containing(x, y, z), ForgeRegistries.SOUND_EVENTS.getValue(new ResourceLocation("radaraddon:missile_explode")), SoundSource.NEUTRAL, 8,
					(float) Mth.nextDouble(RandomSource.create(), 0.85, 1.05));
			level.playSound(null, BlockPos.containing(x, y, z), ForgeRegistries.SOUND_EVENTS.getValue(new ResourceLocation("radaraddon:explode_far_sound3")), SoundSource.NEUTRAL, 16,
					(float) Mth.nextDouble(RandomSource.create(), 0.8, 1));
		}
	}
}
