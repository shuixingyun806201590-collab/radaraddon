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
import net.minecraft.tags.BlockTags;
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

public class Antitankmissile1explodeProcedure {
	public static void execute(LevelAccessor world, double x, double y, double z, Entity immediatesourceentity) {
		if (immediatesourceentity == null)
			return;
		if (com.yourname.radaraddon.munitions.WeaponFxGate.skipForeign(immediatesourceentity)) return;
		com.yourname.radaraddon.munitions.WeaponSpectacle.from(world, x, y, z, immediatesourceentity);
		double velocity = 0;
		double t = 0;
		if (!immediatesourceentity.level().isClientSide())
			immediatesourceentity.discard();
		// 临时飞行票随实体移除自动释放；禁止清掉全维强加载。
		velocity = Math.sqrt(Math.pow(immediatesourceentity.getDeltaMovement().x(), 2) + Math.pow(immediatesourceentity.getDeltaMovement().y(), 2) + Math.pow(immediatesourceentity.getDeltaMovement().z(), 2));
		if (world instanceof Level _level) {
			if (!_level.isClientSide()) {
				_level.playSound(null, BlockPos.containing(x, y, z), ForgeRegistries.SOUND_EVENTS.getValue(new ResourceLocation("radaraddon:missile_explode")), SoundSource.NEUTRAL, 8,
						(float) Mth.nextDouble(RandomSource.create(), 0.8, 1));
			} else {
				_level.playLocalSound(x, y, z, ForgeRegistries.SOUND_EVENTS.getValue(new ResourceLocation("radaraddon:missile_explode")), SoundSource.NEUTRAL, 8, (float) Mth.nextDouble(RandomSource.create(), 0.8, 1), false);
			}
		}
		if (world instanceof Level _level) {
			if (!_level.isClientSide()) {
				_level.playSound(null, BlockPos.containing(x, y, z), ForgeRegistries.SOUND_EVENTS.getValue(new ResourceLocation("radaraddon:explode_far_sound3")), SoundSource.NEUTRAL, 32,
						(float) Mth.nextDouble(RandomSource.create(), 0.7, 1));
			} else {
				_level.playLocalSound(x, y, z, ForgeRegistries.SOUND_EVENTS.getValue(new ResourceLocation("radaraddon:explode_far_sound3")), SoundSource.NEUTRAL, 32, (float) Mth.nextDouble(RandomSource.create(), 0.7, 1), false);
			}
		}
		if (velocity > 1.0E-6) {
		while (!(world.getBlockState(BlockPos.containing(x, y, z))).is(BlockTags.create(new ResourceLocation("radaraddon:era")))
				&& !(world.getBlockState(BlockPos.containing(x, y, z))).is(BlockTags.create(new ResourceLocation("radaraddon:fencearmor")))
				&& world.getBlockState(BlockPos.containing(x + 0.5 + (immediatesourceentity.getDeltaMovement().x() / velocity) * t, y + 0.5 + (immediatesourceentity.getDeltaMovement().y() / velocity) * t,
						z + 0.5 + (immediatesourceentity.getDeltaMovement().z() / velocity) * t))
						.getDestroySpeed(world, BlockPos.containing(x + 0.5 + (immediatesourceentity.getDeltaMovement().x() / velocity) * t, y + 0.5 + (immediatesourceentity.getDeltaMovement().y() / velocity) * t,
								z + 0.5 + (immediatesourceentity.getDeltaMovement().z() / velocity) * t)) > 0
				&& t < 2) {
			world.destroyBlock(BlockPos.containing(x + 0.5 + (immediatesourceentity.getDeltaMovement().x() / velocity) * t, y + 0.5 + (immediatesourceentity.getDeltaMovement().y() / velocity) * t,
					z + 0.5 + (immediatesourceentity.getDeltaMovement().z() / velocity) * t), false);
			t = t + 1;
		}
		}
		boolean rcws = immediatesourceentity.getPersistentData().getBoolean("radaraddon_rcws_heat");
		float boom = rcws ? 3.2F : 2.0F;
		com.yourname.radaraddon.munitions.TaovHeBlast.strike(world, immediatesourceentity, x, y, z, boom, true);
		int horizontalRadiusSphere = (int) (rcws ? 3 : 2) - 1;
		int verticalRadiusSphere = (int) (rcws ? 3 : 2) - 1;
		int yIterationsSphere = verticalRadiusSphere;
		for (int i = -yIterationsSphere; i <= yIterationsSphere; i++) {
			for (int xi = -horizontalRadiusSphere; xi <= horizontalRadiusSphere; xi++) {
				for (int zi = -horizontalRadiusSphere; zi <= horizontalRadiusSphere; zi++) {
					double distanceSq = (xi * xi) / (double) (horizontalRadiusSphere * horizontalRadiusSphere) + (i * i) / (double) (verticalRadiusSphere * verticalRadiusSphere)
							+ (zi * zi) / (double) (horizontalRadiusSphere * horizontalRadiusSphere);
					if (distanceSq <= 1.0) {
						if (!(ForgeRegistries.BLOCKS.getKey((world.getBlockState(BlockPos.containing(x, y, z))).getBlock()).toString()).contains("era")
								&& !(ForgeRegistries.BLOCKS.getKey((world.getBlockState(BlockPos.containing(x, y, z))).getBlock()).toString()).contains("glassarmor")
								&& world.getBlockState(BlockPos.containing(x + xi, y + i, z + zi)).getDestroySpeed(world, BlockPos.containing(x + xi, y + i, z + zi)) > 0) {
							world.destroyBlock(BlockPos.containing(x + xi, y + i, z + zi), false);
						}
					}
				}
			}
		}
		
		Explosionshrapnel2Procedure.execute(world, x, y, z);
		{
			final Vec3 _center = new Vec3((x + 0.5), (y + 0.5), (z + 0.5));
			List<Entity> _entfound = world.getEntitiesOfClass(Entity.class, new AABB(_center, _center).inflate(17 / 2d), e -> true).stream().sorted(Comparator.comparingDouble(_entcnd -> _entcnd.distanceToSqr(_center))).toList();
			for (Entity entityiterator : _entfound) {
				entityiterator.hurt(new DamageSource(world.registryAccess().registryOrThrow(Registries.DAMAGE_TYPE).getHolderOrThrow(DamageTypes.EXPLOSION)), rcws ? 48 : 35);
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
		if ((world.getBlockState(BlockPos.containing(x, y, z))).is(BlockTags.create(new ResourceLocation("radaraddon:era")))) {
			world.destroyBlock(BlockPos.containing(x, y, z), false);
		}
	}
}
