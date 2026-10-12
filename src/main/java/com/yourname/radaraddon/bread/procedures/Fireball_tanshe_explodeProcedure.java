package com.yourname.radaraddon.bread.procedures;

import com.yourname.radaraddon.bread.init.MianbaosModernwarfareModBlocks;
import com.yourname.radaraddon.fire.FireSpreadHandler;
import com.yourname.radaraddon.munitions.AiCombatMass;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.BlockTags;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

public class Fireball_tanshe_explodeProcedure {
	public static void execute(LevelAccessor world, double x, double y, double z, Entity immediatesourceentity) {
		execute(world, x, y, z, immediatesourceentity, Direction.UP);
	}

	public static void execute(LevelAccessor world, double x, double y, double z, Entity immediatesourceentity,
			@Nullable Direction hitFace) {
		if (com.yourname.radaraddon.munitions.WeaponFxGate.skipForeign(immediatesourceentity)) return;
		if (immediatesourceentity == null) {
			return;
		}
		BlockPos hitPos = BlockPos.containing(x, y, z);
		if (world instanceof Level _level) {
			float pitch = (float) Mth.nextDouble(RandomSource.create(), 0.8, 1);
			if (!_level.isClientSide()) {
				_level.playSound(null, hitPos, SoundEvents.FIRE_EXTINGUISH, SoundSource.NEUTRAL, 1, pitch);
			} else {
				_level.playLocalSound(x, y, z, SoundEvents.FIRE_EXTINGUISH, SoundSource.NEUTRAL, 1, pitch, false);
			}
		}
		AiCombatMass.onSustainedHeat(world, x, y, z, immediatesourceentity);
		try {
			Level lvl = world instanceof Level l ? l : immediatesourceentity.level();
			long skip = com.yourname.radaraddon.BreadMissileVsSafety.launchShipId(immediatesourceentity);
			boolean lit = FireSpreadHandler.chunkReady(lvl, hitPos)
					&& FireSpreadHandler.igniteOrFeed(lvl, hitPos, hitFace);
			if (!lit) {
				Vec3 at = immediatesourceentity.position();
				FireSpreadHandler.igniteAtWorld(lvl, at, immediatesourceentity.getDeltaMovement(), skip);
			}
		} catch (Throwable ignored) {
		}

		if (world instanceof net.minecraft.server.level.ServerLevel sl
				&& FireSpreadHandler.chunkReady(sl, hitPos)) {
			BlockState hit_block = sl.getBlockState(hitPos);
			if ((hit_block.is(BlockTags.LOGS) || hit_block.is(BlockTags.PLANKS) || hit_block.is(BlockTags.MINEABLE_WITH_AXE)
					|| hit_block.is(BlockTags.LEAVES) || hit_block.is(BlockTags.MINEABLE_WITH_HOE))
					&& Blocks.FIRE.defaultBlockState().canSurvive(sl, hitPos)) {
				sl.destroyBlock(hitPos, false);
				sl.setBlock(hitPos, Blocks.FIRE.defaultBlockState(), 3);
			}
			if (hit_block.is(BlockTags.DIRT)) {
				if (Math.random() < 0.78) {
					sl.destroyBlock(hitPos, false);
				} else {
					BlockState scorched = Math.random() < 0.5
							? MianbaosModernwarfareModBlocks.SCORCHEDLAND.get().defaultBlockState()
							: MianbaosModernwarfareModBlocks.SCORCHEDLAND_2.get().defaultBlockState();
					sl.setBlock(hitPos, scorched, 3);
				}
			}
		}
		if (!immediatesourceentity.level().isClientSide()) {
			immediatesourceentity.discard();
		}
	}
}
