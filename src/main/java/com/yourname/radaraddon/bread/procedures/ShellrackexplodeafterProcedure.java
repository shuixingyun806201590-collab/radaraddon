package com.yourname.radaraddon.bread.procedures;

import net.minecraft.core.BlockPos;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelAccessor;

import com.yourname.radaraddon.bread.MianbaosModernwarfareMod;

/**
 * 面包 2.5.0 药架殉爆余烬（主爆后再烧一阵）。无内部类。
 */
public final class ShellrackexplodeafterProcedure {
	private ShellrackexplodeafterProcedure() {}

	public static void execute(LevelAccessor world, double x, double y, double z) {
		if (world instanceof Level level && level.isClientSide()) {
			return;
		}
		emberLoop(world, x, y, z, 0, 200, 3);
		smokeLoop(world, x, y, z, 0, 60, 15);
	}

	private static void emberLoop(LevelAccessor world, double x, double y, double z, int i, int total, int ticks) {
		if (world instanceof Level level && !level.isClientSide()) {
			level.playSound(null, BlockPos.containing(x, y, z), SoundEvents.FIRE_AMBIENT,
					SoundSource.BLOCKS, 0.8f, (float) Mth.nextDouble(RandomSource.create(), 0.8, 1));
		}
		ShellRackExplodeFx.spawnEmbers(world, x, y, z);
		if (total > i + 1) {
			MianbaosModernwarfareMod.queueServerWork(ticks, () -> emberLoop(world, x, y, z, i + 1, total, ticks));
		}
	}

	private static void smokeLoop(LevelAccessor world, double x, double y, double z, int i, int total, int ticks) {
		ShellRackExplodeFx.spawnSmoke(world, x, y, z);
		if (total > i + 1) {
			MianbaosModernwarfareMod.queueServerWork(ticks, () -> smokeLoop(world, x, y, z, i + 1, total, ticks));
		}
	}
}
