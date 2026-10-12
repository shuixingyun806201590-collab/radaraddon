package com.yourname.radaraddon.bread.procedures;

import net.minecraftforge.registries.ForgeRegistries;

import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.Level;
import net.minecraft.world.entity.Entity;
import net.minecraft.util.RandomSource;
import net.minecraft.util.Mth;
import net.minecraft.sounds.SoundSource;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.core.BlockPos;

public class Shrapnel_fireProcedure {
	public static void execute(LevelAccessor world, double x, double y, double z, Entity immediatesourceentity) {
		if (immediatesourceentity == null)
			return;
		double dis_x = 0;
		double dis_y = 0;
		double dis_z = 0;
		double dis = 0;
		double fromX = 0;
		double fromY = 0;
		double fromZ = 0;
		BlockState fire_block = Blocks.AIR.defaultBlockState();
		if (world instanceof Level _level) {
			if (!_level.isClientSide()) {
				_level.playSound(null, BlockPos.containing(x, y, z), ForgeRegistries.SOUND_EVENTS.getValue(new ResourceLocation("block.fire.extinguish")), SoundSource.NEUTRAL, 1, (float) Mth.nextDouble(RandomSource.create(), 0.8, 1));
			} else {
				_level.playLocalSound(x, y, z, ForgeRegistries.SOUND_EVENTS.getValue(new ResourceLocation("block.fire.extinguish")), SoundSource.NEUTRAL, 1, (float) Mth.nextDouble(RandomSource.create(), 0.8, 1), false);
			}
		}
		dis_x = immediatesourceentity.getX() - (x + 0.5);
		dis_y = immediatesourceentity.getY() - (y + 0.5);
		dis_z = immediatesourceentity.getZ() - (z + 0.5);
		dis = Math.sqrt(Math.pow(dis_x, 2) + Math.pow(dis_y, 2) + Math.pow(dis_z, 2));
		fromX = Math.round(x + 0.5 + (dis_x / dis) * 1);
		fromY = Math.round(y + 0.5 + (dis_y / dis) * 1);
		fromZ = Math.round(z + 0.5 + (dis_z / dis) * 1);
		fire_block = (world.getBlockState(BlockPos.containing(fromX, fromY, fromZ)));
		if ((fire_block == Blocks.AIR.defaultBlockState() || fire_block == Blocks.VOID_AIR.defaultBlockState() || fire_block == Blocks.CAVE_AIR.defaultBlockState())
				&& Blocks.FIRE.defaultBlockState().canSurvive(world, BlockPos.containing(fromX, fromY, fromZ)) && Math.random() < 0.7) {
			world.setBlock(BlockPos.containing(fromX, fromY, fromZ), Blocks.FIRE.defaultBlockState(), 3);
		}
		if (!immediatesourceentity.level().isClientSide())
			immediatesourceentity.discard();
	}
}
