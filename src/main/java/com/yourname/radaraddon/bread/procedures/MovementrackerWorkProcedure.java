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
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.core.particles.SimpleParticleType;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.network.chat.Component;
import net.minecraft.core.BlockPos;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.CommandSource;

import java.util.List;
import java.util.Comparator;
import com.yourname.radaraddon.bread.procedures.BlockPersistentNbt;
import com.yourname.radaraddon.bread.init.MianbaosModernwarfareModParticleTypes;

public class MovementrackerWorkProcedure {
	/**
	 * 原来每 tick 在 41³ 椭球里循环，对水平半径 [19.32, 20) 的环上每格按 y 层重复发 /particle（共 396 条，只有 60 个不同位置，且粒子 y 固定）。
	 * 预先算好这 60 个水平偏移，每格只发一次。
	 */
	private static final int[] RING_DX;
	private static final int[] RING_DZ;
	static {
		int horizontalRadiusSphere = 21 - 1;
		int n = 0;
		int[] dx = new int[(2 * horizontalRadiusSphere + 1) * (2 * horizontalRadiusSphere + 1)];
		int[] dz = new int[dx.length];
		for (int xi = -horizontalRadiusSphere; xi <= horizontalRadiusSphere; xi++) {
			for (int zi = -horizontalRadiusSphere; zi <= horizontalRadiusSphere; zi++) {
				double distanceSq = (xi * xi) / (double) (horizontalRadiusSphere * horizontalRadiusSphere)
						+ (zi * zi) / (double) (horizontalRadiusSphere * horizontalRadiusSphere);
				double flat = Math.sqrt(xi * xi + zi * zi);
				if (distanceSq <= 1.0 && flat >= 19.32 && flat < 20) {
					dx[n] = xi;
					dz[n] = zi;
					n++;
				}
			}
		}
		RING_DX = java.util.Arrays.copyOf(dx, n);
		RING_DZ = java.util.Arrays.copyOf(dz, n);
	}

	public static void execute(LevelAccessor world, double x, double y, double z) {
		double particleRadius = 0;
		double dis = 0;
		if (!world.isClientSide()) {
			BlockPos _bp = BlockPos.containing(x, y, z);
			BlockEntity _blockEntity = world.getBlockEntity(_bp);
			if (_blockEntity != null)
				_blockEntity.getPersistentData().putDouble("sound", (BlockPersistentNbt.getDouble(world, BlockPos.containing(x, y, z), "sound") + 1));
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
				if (_blockEntity != null)
					_blockEntity.getPersistentData().putDouble("sound", 0);
			}
		}
		{
			final Vec3 _center = new Vec3((x + 0.5), (y + 0.5), (z + 0.5));
			List<Entity> _entfound = world.getEntitiesOfClass(Entity.class, new AABB(_center, _center).inflate(51 / 2d), e -> true);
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
			if (world instanceof ServerLevel _level) {
				// 等价于 "particle radaraddon:laserpoint_5trail ~ ~ ~ 0 0 0 0 0 force"（发给本维度所有玩家）
				SimpleParticleType _type = MianbaosModernwarfareModParticleTypes.LASERPOINT_5TRAIL.get();
				List<ServerPlayer> _players = _level.players();
				for (int k = 0; k < RING_DX.length; k++) {
					double px = x + RING_DX[k] + 0.5;
					double py = y + 0.125;
					double pz = z + RING_DZ[k] + 0.5;
					for (int p = 0; p < _players.size(); p++) {
						_level.sendParticles(_players.get(p), _type, true, px, py, pz, 0, 0, 0, 0, 0);
					}
				}
			}
		}
	}
}
