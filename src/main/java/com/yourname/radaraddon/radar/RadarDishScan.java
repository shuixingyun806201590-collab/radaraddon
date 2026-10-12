package com.yourname.radaraddon.radar;

import com.simibubi.create.content.contraptions.Contraption;
import com.simibubi.create.content.contraptions.glue.SuperGlueEntity;
import com.yourname.radaraddon.vs2.VS2ReflectionHelper;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayDeque;
import java.util.HashSet;
import java.util.Set;

/**
 * 口径 = 雷达天线朝向上那坨机械动力强力胶结构的方块数。
 * 已组装用 Contraption 块表；未组装从轴承朝向格 BFS 胶面。禁止内部类。
 */
public final class RadarDishScan {

	private RadarDishScan() {}

	public static int count(@Nullable Level level, @Nullable BlockPos antenna, @Nullable Direction facing,
			@Nullable Contraption assembled) {
		if (assembled != null && assembled.getBlocks() != null && !assembled.getBlocks().isEmpty()) {
			return RadarAperture.clampA(assembled.getBlocks().size());
		}
		return countGlued(level, antenna, facing);
	}

	private static int countGlued(@Nullable Level level, @Nullable BlockPos antenna, @Nullable Direction facing) {
		if (level == null || antenna == null || facing == null) {
			return 1;
		}
		if (!VS2ReflectionHelper.isLiveMinecraftLevel(level)) {
			return 1;
		}
		BlockPos start = antenna.relative(facing);
		if (!solid(level, start)) {
			return 1;
		}
		ArrayDeque<BlockPos> q = new ArrayDeque<>();
		Set<BlockPos> seen = new HashSet<>();
		Set<SuperGlueEntity> glue = new HashSet<>();
		q.add(start);
		seen.add(start);
		int n = 0;
		while (!q.isEmpty() && n < RadarAperture.A_MAX) {
			BlockPos cur = q.poll();
			n++;
			for (Direction d : Direction.values()) {
				BlockPos nxt = cur.relative(d);
				if (nxt.equals(antenna) || !seen.add(nxt)) {
					continue;
				}
				if (along(antenna, nxt, facing) <= 0) {
					continue;
				}
				if (!solid(level, nxt)) {
					continue;
				}
				boolean glued = false;
				try {
					glued = SuperGlueEntity.isGlued(level, cur, d, glue);
				} catch (Throwable ignored) {
				}
				if (!glued) {
					continue;
				}
				q.add(nxt);
			}
		}
		return RadarAperture.clampA(Math.max(1, n));
	}

	private static int along(BlockPos antenna, BlockPos p, Direction facing) {
		return (p.getX() - antenna.getX()) * facing.getStepX()
				+ (p.getY() - antenna.getY()) * facing.getStepY()
				+ (p.getZ() - antenna.getZ()) * facing.getStepZ();
	}

	private static boolean solid(Level level, BlockPos p) {
		if (!level.isLoaded(p)) {
			return false;
		}
		BlockState st = level.getBlockState(p);
		return st != null && !st.isAir();
	}
}
