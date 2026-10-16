package com.yourname.radaraddon.bread.procedures;

import net.minecraftforge.registries.ForgeRegistries;

import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.Vec2;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.GameType;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.InteractionHand;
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
import net.minecraft.client.Minecraft;

import com.yourname.radaraddon.bread.network.MianbaosModernwarfareModVariables;

import java.util.List;
import java.util.Comparator;

public class MortarfireammoexplodeProcedure {
	public static void execute(LevelAccessor world, double x, double y, double z, Entity immediatesourceentity) {
		if (immediatesourceentity == null)
			return;
		if (com.yourname.radaraddon.munitions.WeaponFxGate.skipForeign(immediatesourceentity)) return;
		if (!com.yourname.radaraddon.destruction.WeaponDestruction.beginTerminal(immediatesourceentity, new Vec3(x,y,z), 4)) return;
		com.yourname.radaraddon.munitions.WeaponSpectacle.from(world, x, y, z, immediatesourceentity);
		com.yourname.radaraddon.munitions.AiCombatMass.onBurst(world, x, y, z, 4, immediatesourceentity);
		if (world instanceof Level _level && !_level.isClientSide())
			com.yourname.radaraddon.destruction.WeaponDestruction.highExplosive(world, immediatesourceentity, x, y, z, 4);
		if (world instanceof Level _level) {
			if (!_level.isClientSide()) {
				_level.playSound(null, BlockPos.containing(x, y, z), ForgeRegistries.SOUND_EVENTS.getValue(new ResourceLocation("radaraddon:new_mortar_explode2")), SoundSource.NEUTRAL, 12,
						(float) Mth.nextDouble(RandomSource.create(), 0.8, 1));
			} else {
				_level.playLocalSound(x, y, z, ForgeRegistries.SOUND_EVENTS.getValue(new ResourceLocation("radaraddon:new_mortar_explode2")), SoundSource.NEUTRAL, 12, (float) Mth.nextDouble(RandomSource.create(), 0.8, 1), false);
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
		
		{
			final Vec3 _local = new Vec3((x + 0.5), (y + 0.5), (z + 0.5));
			final Vec3 _world = world instanceof Level _fxLvl ? com.yourname.radaraddon.destruction.BlastWorldPoint.worldOrNull(_fxLvl, new Vec3((x + 0.5), (y + 0.5), (z + 0.5))) : null;
			final Vec3 _center = _world != null ? _world : _local;
			final Vec3 _ray = world instanceof ServerLevel _fxSl ? com.yourname.radaraddon.destruction.LegacyBlastShield.center(_fxSl, immediatesourceentity, x, y, z) : null;
			List<Entity> _entfound = world.getEntitiesOfClass(Entity.class, new AABB(_center, _center).inflate(15 / 2d), e -> true).stream().sorted(Comparator.comparingDouble(_entcnd -> _entcnd.distanceToSqr(_center))).toList();
			for (Entity entityiterator : _entfound) {
				if (!(McreatorGamemode.isCreative(entityiterator))) {
					float s = 0f;
					if (_world != null && _ray != null && world instanceof ServerLevel _fxSeen) s = com.yourname.radaraddon.destruction.LegacyBlastShield.seen(_fxSeen, _ray, entityiterator);
					if (s > 0f) {
						entityiterator.hurt(new DamageSource(world.registryAccess().registryOrThrow(Registries.DAMAGE_TYPE).getHolderOrThrow(DamageTypes.EXPLOSION)), (float) com.yourname.radaraddon.destruction.LegacyBlastShield.scale(20, s));
						entityiterator.setSecondsOnFire(15);
					}
					if (entityiterator instanceof LivingEntity _entity)
						_entity.swing(InteractionHand.MAIN_HAND, true);
					if (entityiterator instanceof LivingEntity _entity)
						_entity.swing(InteractionHand.OFF_HAND, true);
				}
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
		int horizontalRadiusSphere = (int) 6 - 1;
		int verticalRadiusSphere = (int) 6 - 1;
		int yIterationsSphere = verticalRadiusSphere;
		for (int i = -yIterationsSphere; i <= yIterationsSphere; i++) {
			for (int xi = -horizontalRadiusSphere; xi <= horizontalRadiusSphere; xi++) {
				for (int zi = -horizontalRadiusSphere; zi <= horizontalRadiusSphere; zi++) {
					double distanceSq = (xi * xi) / (double) (horizontalRadiusSphere * horizontalRadiusSphere) + (i * i) / (double) (verticalRadiusSphere * verticalRadiusSphere)
							+ (zi * zi) / (double) (horizontalRadiusSphere * horizontalRadiusSphere);
					if (distanceSq <= 1.0) {
						if ((world.getBlockState(BlockPos.containing(x + xi, y + i, z + zi))) == Blocks.AIR.defaultBlockState() && Blocks.FIRE.defaultBlockState().canSurvive(world, BlockPos.containing(x + xi, y + i, z + zi))) {
							world.setBlock(BlockPos.containing(x + xi, y + i, z + zi), Blocks.FIRE.defaultBlockState(), 3);
						}
					}
				}
			}
		}
		if (!immediatesourceentity.level().isClientSide())
			immediatesourceentity.discard();
	}
}
