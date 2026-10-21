package com.yourname.radaraddon.bread.procedures;

import net.minecraftforge.registries.ForgeRegistries;

import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.Vec2;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.GameType;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.util.RandomSource;
import net.minecraft.util.Mth;
import net.minecraft.tags.BlockTags;
import net.minecraft.sounds.SoundSource;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.network.chat.Component;
import net.minecraft.core.registries.Registries;
import net.minecraft.core.particles.SimpleParticleType;
import net.minecraft.core.BlockPos;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.CommandSource;
import net.minecraft.client.Minecraft;

import com.yourname.radaraddon.bread.init.MianbaosModernwarfareModParticleTypes;

import java.util.List;
import java.util.Comparator;

public class MortarairbursttrailProcedure {
	public static void execute(LevelAccessor world, double x, double y, double z, Entity immediatesourceentity) {
		if (immediatesourceentity == null)
			return;
		double t = 0;
		double Y_block = 0;
		double Z_block = 0;
		double X_block = 0;
		double velocity = 0;
		double dis = 0;
		double Vx = 0;
		double Vy = 0;
		double Vz = 0;
		immediatesourceentity.setNoGravity(true);
		world.addParticle((SimpleParticleType) (MianbaosModernwarfareModParticleTypes.MORTARTRAIL.get()), x, y, z, 0, 0, 0);
		immediatesourceentity.getPersistentData().putDouble("shijian", (immediatesourceentity.getPersistentData().getDouble("shijian") + 1));
		if (immediatesourceentity.getPersistentData().getDouble("shijian") == 1) {
			immediatesourceentity.getPersistentData().putDouble("Vx", (immediatesourceentity.getDeltaMovement().x()));
			immediatesourceentity.getPersistentData().putDouble("Vy", (immediatesourceentity.getDeltaMovement().y()));
			immediatesourceentity.getPersistentData().putDouble("Vz", (immediatesourceentity.getDeltaMovement().z()));
		}
		if (immediatesourceentity.getPersistentData().getDouble("shijian") > 1) {
			immediatesourceentity.getPersistentData().putDouble("Vy", (immediatesourceentity.getPersistentData().getDouble("Vy") - 0.05));
		}
		Vx = immediatesourceentity.getPersistentData().getDouble("Vx");
		Vy = immediatesourceentity.getPersistentData().getDouble("Vy");
		Vz = immediatesourceentity.getPersistentData().getDouble("Vz");
		com.yourname.radaraddon.munition.ServerVel.set(immediatesourceentity, new Vec3(Vx, Vy, Vz));
		velocity = Math.sqrt(Math.pow(immediatesourceentity.getDeltaMovement().x(), 2) + Math.pow(immediatesourceentity.getDeltaMovement().y(), 2) + Math.pow(immediatesourceentity.getDeltaMovement().z(), 2));
		while (t <= Mth.nextInt(RandomSource.create(), 50, 100)) {
			X_block = x + (Vx / velocity) * (t / 10);
			Y_block = y + (Vy / velocity) * (t / 10);
			Z_block = z + (Vz / velocity) * (t / 10);
			if ((world.getBlockState(BlockPos.containing(X_block, Y_block, Z_block))).is(BlockTags.create(new ResourceLocation("minecraft:air"))) && immediatesourceentity.getDeltaMovement().y() < 0) {
				if (!com.yourname.radaraddon.destruction.WeaponDestruction.beginTerminal(immediatesourceentity, new Vec3(x,y,z), 4)) return;
		com.yourname.radaraddon.munitions.WeaponSpectacle.from(world, x, y, z, immediatesourceentity);
					com.yourname.radaraddon.munitions.AiCombatMass.onBurst(world, x, y, z, 6, immediatesourceentity);
					if (world instanceof Level _level && !_level.isClientSide())
					com.yourname.radaraddon.destruction.WeaponDestruction.highExplosive(world, immediatesourceentity, x, y, z, 4);
				if (world instanceof Level _level) {
					if (!_level.isClientSide()) {
						_level.playSound(null, BlockPos.containing(x, y, z), ForgeRegistries.SOUND_EVENTS.getValue(new ResourceLocation("radaraddon:new_mortar_explode2")), SoundSource.NEUTRAL, 8,
								(float) Mth.nextDouble(RandomSource.create(), 0.8, 1));
					} else {
						_level.playLocalSound(x, y, z, ForgeRegistries.SOUND_EVENTS.getValue(new ResourceLocation("radaraddon:new_mortar_explode2")), SoundSource.NEUTRAL, 8, (float) Mth.nextDouble(RandomSource.create(), 0.8, 1), false);
					}
				}
				if (world instanceof Level _level) {
					if (!_level.isClientSide()) {
						_level.playSound(null, BlockPos.containing(x, y, z), ForgeRegistries.SOUND_EVENTS.getValue(new ResourceLocation("radaraddon:explode_far_sound")), SoundSource.NEUTRAL, 10,
								(float) Mth.nextDouble(RandomSource.create(), 0.7, 1));
					} else {
						_level.playLocalSound(x, y, z, ForgeRegistries.SOUND_EVENTS.getValue(new ResourceLocation("radaraddon:explode_far_sound")), SoundSource.NEUTRAL, 10, (float) Mth.nextDouble(RandomSource.create(), 0.7, 1), false);
					}
				}
				
				Explosionshrapnel2Procedure.execute(world, x, y, z);
				{
					final Vec3 _local = new Vec3(x, y, z);
					final Vec3 _world = world instanceof Level _fxLvl ? com.yourname.radaraddon.destruction.BlastWorldPoint.worldOrNull(_fxLvl, new Vec3(x, y, z)) : null;
					final Vec3 _center = _world != null ? _world : _local;
					final Vec3 _ray = world instanceof ServerLevel _fxSl ? com.yourname.radaraddon.destruction.LegacyBlastShield.center(_fxSl, immediatesourceentity, x, y, z) : null;
					List<Entity> _entfound = world.getEntitiesOfClass(Entity.class, new AABB(_center, _center).inflate(24 / 2d), e -> true).stream().sorted(Comparator.comparingDouble(_entcnd -> _entcnd.distanceToSqr(_center))).toList();
					for (Entity entityiterator : _entfound) {
						if (!(McreatorGamemode.isCreative(entityiterator))) {
							float s = 0f;
							if (_world != null && _ray != null && world instanceof ServerLevel _fxSeen) s = com.yourname.radaraddon.destruction.LegacyBlastShield.seen(_fxSeen, _ray, entityiterator);
							if (s > 0f) {
								if (entityiterator instanceof LivingEntity _entity && !_entity.level().isClientSide())
									_entity.addEffect(new MobEffectInstance(MobEffects.BLINDNESS, 60, 1, false, false));
								if (entityiterator instanceof LivingEntity _entity && !_entity.level().isClientSide())
									_entity.addEffect(new MobEffectInstance(MobEffects.HUNGER, 60, 1, false, false));
								entityiterator.setAirSupply(0);
								entityiterator.hurt(new DamageSource(world.registryAccess().registryOrThrow(Registries.DAMAGE_TYPE).getHolderOrThrow(DamageTypes.EXPLOSION)), (float) com.yourname.radaraddon.destruction.LegacyBlastShield.scale(30, s));
							}
						}
					}
				}
				if (!immediatesourceentity.level().isClientSide())
					immediatesourceentity.discard();
			}
			t = t + 10;
		}
	}
}
