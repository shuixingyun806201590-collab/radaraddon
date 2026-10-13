package com.yourname.radaraddon.bread.procedures;

import net.minecraftforge.registries.ForgeRegistries;

import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.Vec2;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.Level;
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

import java.util.List;
import java.util.Comparator;

public class LittleBombexplodeProcedure {
	public static void explodeBlock(LevelAccessor world, double x, double y, double z) {
		execute(world, x, y, z, null);
	}

	public static void execute(LevelAccessor world, double x, double y, double z, Entity immediatesourceentity) {
		if (com.yourname.radaraddon.munitions.WeaponFxGate.skipForeign(immediatesourceentity)) return;
		if (immediatesourceentity != null && !com.yourname.radaraddon.destruction.WeaponDestruction.beginTerminal(immediatesourceentity, new Vec3(x,y,z), com.yourname.radaraddon.munitions.TaovHeBlast.LITTLE_BOMB_POWER)) return;
		com.yourname.radaraddon.munitions.WeaponSpectacle.from(world, x, y, z, immediatesourceentity);
		float he = com.yourname.radaraddon.munitions.TaovHeBlast.LITTLE_BOMB_POWER;
		com.yourname.radaraddon.munitions.AiCombatMass.onBurst(world, x, y, z, he, immediatesourceentity);
		double explosion_radius = 0;
		double particleRadius = 0;
		double particleAmount = 0;
		if (world instanceof Level _level) {
			if (!_level.isClientSide()) {
				_level.playSound(null, BlockPos.containing(x, y, z), ForgeRegistries.SOUND_EVENTS.getValue(new ResourceLocation("radaraddon:new_little_bomb_explode")), SoundSource.NEUTRAL, 12,
						(float) Mth.nextDouble(RandomSource.create(), 0.8, 1));
			} else {
				_level.playLocalSound(x, y, z, ForgeRegistries.SOUND_EVENTS.getValue(new ResourceLocation("radaraddon:new_little_bomb_explode")), SoundSource.NEUTRAL, 12, (float) Mth.nextDouble(RandomSource.create(), 0.8, 1), false);
			}
		}
		if (world instanceof Level _level) {
			if (!_level.isClientSide()) {
				_level.playSound(null, BlockPos.containing(x, y, z), ForgeRegistries.SOUND_EVENTS.getValue(new ResourceLocation("radaraddon:explode_far_sound")), SoundSource.NEUTRAL, 32,
						(float) Mth.nextDouble(RandomSource.create(), 0.7, 1));
			} else {
				_level.playLocalSound(x, y, z, ForgeRegistries.SOUND_EVENTS.getValue(new ResourceLocation("radaraddon:explode_far_sound")), SoundSource.NEUTRAL, 32, (float) Mth.nextDouble(RandomSource.create(), 0.7, 1), false);
			}
		}
		if (world instanceof Level _level && !_level.isClientSide())
			com.yourname.radaraddon.destruction.WeaponDestruction.highExplosive(world, immediatesourceentity, x, y, z, he);

		{
			final Vec3 _center = new Vec3((x + 0.5), (y + 0.5), (z + 0.5));
			List<Entity> _entfound = world.getEntitiesOfClass(Entity.class, new AABB(_center, _center).inflate(
					com.yourname.radaraddon.munitions.TaovHeBlast.bombHurtRadius(he)), e -> true).stream().sorted(Comparator.comparingDouble(_entcnd -> _entcnd.distanceToSqr(_center))).toList();
			for (Entity entityiterator : _entfound) {
				entityiterator.hurt(new DamageSource(world.registryAccess().registryOrThrow(Registries.DAMAGE_TYPE).getHolderOrThrow(DamageTypes.EXPLOSION)),
						com.yourname.radaraddon.munitions.TaovHeBlast.bombHurt(he));
				if (entityiterator instanceof Player || entityiterator instanceof ServerPlayer) {
					{
						boolean _setval = true;
						entityiterator.getCapability(MianbaosModernwarfareModVariables.PLAYER_VARIABLES_CAPABILITY, null).ifPresent(capability -> {
							capability.camera_shake = _setval;
							capability.syncPlayerVariables(entityiterator);
						});
					}
					{
						double _setval = 60;
						entityiterator.getCapability(MianbaosModernwarfareModVariables.PLAYER_VARIABLES_CAPABILITY, null).ifPresent(capability -> {
							capability.camera_shake_time = _setval;
							capability.syncPlayerVariables(entityiterator);
						});
					}
				}
			}
		}
		com.yourname.radaraddon.bread.BreadShockRing.at(world, x, y, z, immediatesourceentity, true);
		if (immediatesourceentity != null && !immediatesourceentity.level().isClientSide())
			immediatesourceentity.discard();
	}
}
