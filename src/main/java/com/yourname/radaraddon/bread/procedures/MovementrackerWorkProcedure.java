package com.yourname.radaraddon.bread.procedures;

import net.minecraftforge.registries.ForgeRegistries;

import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.Vec2;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.LiquidBlock;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.Level;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.util.RandomSource;
import net.minecraft.util.Mth;
import net.minecraft.sounds.SoundSource;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.network.chat.Component;
import net.minecraft.core.BlockPos;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.CommandSource;

import java.util.List;
import java.util.Comparator;
import com.yourname.radaraddon.bread.procedures.BlockPersistentNbt;

public class MovementrackerWorkProcedure {
	public static void execute(LevelAccessor world, double x, double y, double z) {
		double particleRadius = 0;
		double dis = 0;
		if (!world.isClientSide()) {
			BlockPos _bp = BlockPos.containing(x, y, z);
			BlockEntity _blockEntity = world.getBlockEntity(_bp);
			BlockState _bs = world.getBlockState(_bp);
			if (_blockEntity != null)
				_blockEntity.getPersistentData().putDouble("sound", (BlockPersistentNbt.getDouble(world, BlockPos.containing(x, y, z), "sound") + 1));
			if (world instanceof Level _level)
				_level.sendBlockUpdated(_bp, _bs, _bs, 3);
		}
		if (BlockPersistentNbt.getDouble(world, BlockPos.containing(x, y, z), "sound") == 60) {
			if (world instanceof Level _level) {
				if (!_level.isClientSide()) {
					_level.playSound(null, BlockPos.containing(x, y, z), ForgeRegistries.SOUND_EVENTS.getValue(new ResourceLocation("radaraddon:aps_on")), SoundSource.BLOCKS, 2, (float) 1.5);
				} else {
					_level.playLocalSound(x, y, z, ForgeRegistries.SOUND_EVENTS.getValue(new ResourceLocation("radaraddon:aps_on")), SoundSource.BLOCKS, 2, (float) 1.5, false);
				}
			}
			if (!world.isClientSide()) {
				BlockPos _bp = BlockPos.containing(x, y, z);
				BlockEntity _blockEntity = world.getBlockEntity(_bp);
				BlockState _bs = world.getBlockState(_bp);
				if (_blockEntity != null)
					_blockEntity.getPersistentData().putDouble("sound", 0);
				if (world instanceof Level _level)
					_level.sendBlockUpdated(_bp, _bs, _bs, 3);
			}
		}
		{
			final Vec3 _center = new Vec3((x + 0.5), (y + 0.5), (z + 0.5));
			List<Entity> _entfound = world.getEntitiesOfClass(Entity.class, new AABB(_center, _center).inflate(51 / 2d), e -> true).stream().sorted(Comparator.comparingDouble(_entcnd -> _entcnd.distanceToSqr(_center))).toList();
			for (Entity entityiterator : _entfound) {
				if (entityiterator instanceof LivingEntity && !entityiterator.isShiftKeyDown() && entityiterator.position().distanceToSqr(entityiterator.xOld, entityiterator.yOld, entityiterator.zOld) > 0.0
						&& (!(world.getBlockState(BlockPos.containing(entityiterator.getX(), entityiterator.getY() + entityiterator.getEyeHeight(), entityiterator.getZ()))).getFluidState().isSource()
								|| !(world.getBlockState(BlockPos.containing(entityiterator.getX(), entityiterator.getY(), entityiterator.getZ()))).getFluidState().isSource())
						&& (!((world.getBlockState(BlockPos.containing(entityiterator.getX(), entityiterator.getY() + entityiterator.getEyeHeight(), entityiterator.getZ()))).getBlock() instanceof LiquidBlock)
								|| !((world.getBlockState(BlockPos.containing(entityiterator.getX(), entityiterator.getY(), entityiterator.getZ()))).getBlock() instanceof LiquidBlock))) {
					dis = Math.sqrt(Math.pow(entityiterator.getX() - (x + 0.5), 2) + Math.pow(entityiterator.getY() - (y + 0.5), 2) + Math.pow(entityiterator.getZ() - (z + 0.5), 2));
					if (dis <= 20) {
						if (entityiterator instanceof LivingEntity _entity && !_entity.level().isClientSide())
							_entity.addEffect(new MobEffectInstance(MobEffects.GLOWING, 5, 1, false, false));
					}
				}
			}
		}
		if (BlockPersistentNbt.getDouble(world, BlockPos.containing(x, y, z), "partical") == 0) {
			int horizontalRadiusSphere = (int) 21 - 1;
			int verticalRadiusSphere = (int) 21 - 1;
			int yIterationsSphere = verticalRadiusSphere;
			for (int i = -yIterationsSphere; i <= yIterationsSphere; i++) {
				for (int xi = -horizontalRadiusSphere; xi <= horizontalRadiusSphere; xi++) {
					for (int zi = -horizontalRadiusSphere; zi <= horizontalRadiusSphere; zi++) {
						double distanceSq = (xi * xi) / (double) (horizontalRadiusSphere * horizontalRadiusSphere) + (i * i) / (double) (verticalRadiusSphere * verticalRadiusSphere)
								+ (zi * zi) / (double) (horizontalRadiusSphere * horizontalRadiusSphere);
						if (distanceSq <= 1.0) {
							if (Math.sqrt(Math.pow((x + xi + 0.5) - (x + 0.5), 2) + Math.pow((z + zi + 0.5) - (z + 0.5), 2)) >= 19.32 && Math.sqrt(Math.pow((x + xi + 0.5) - (x + 0.5), 2) + Math.pow((z + zi + 0.5) - (z + 0.5), 2)) < 20) {
								if (world instanceof ServerLevel _level)
									_level.getServer().getCommands()
											.performPrefixedCommand(new CommandSourceStack(CommandSource.NULL,
													new Vec3((x + xi + 0.5 + Mth.nextInt(RandomSource.create(), -1, 1) * particleRadius), (y + 0.125), (z + zi + 0.5 + Mth.nextInt(RandomSource.create(), -1, 1) * particleRadius)), Vec2.ZERO, _level, 4,
													"", Component.literal(""), _level.getServer(), null).withSuppressedOutput(), "particle radaraddon:laserpoint_5trail ~ ~ ~ 0 0 0 0 0 force");
							}
						}
					}
				}
			}
		}
	}
}
