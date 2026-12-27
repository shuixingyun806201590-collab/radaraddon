package com.yourname.radaraddon.vehicle.wheel;

import com.yourname.radaraddon.world.LoadedBlocks;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.phys.shapes.VoxelShape;

/**
 * 游戏里的地形高度探针：主线程、只读已加载区块（getChunkNow），未加载返回 NaN（视为没地）。顶层类。
 * <p>
 * 只查世界方块（船在船坞里，不会扫到自己）；流体无碰撞 → 车会落水，交给 VS 浮力。
 */
public final class WheelLevelProbe implements WheelHeightProbe {
	private final Level level;
	private int chunkX, chunkZ;
	private LevelChunk lastChunk;
	private final BlockPos.MutableBlockPos cursor = new BlockPos.MutableBlockPos();

	public WheelLevelProbe(Level level) {
		this.level = level;
	}

	@Override
	public double top(double x, double z, double yTop, double yBottom) {
		int bx = (int) Math.floor(x), bz = (int) Math.floor(z);
		// PERF-4: getChunkNow, not hasChunk (a chunk still loading passed hasChunk and getBlockState then waited in getChunkBlocking)
		LevelChunk chunk = LoadedBlocks.chunk(level, bx >> 4, bz >> 4);
		if (chunk == null) return Double.NaN;
		return scan(chunk, bx, bz, (int) Math.floor(yTop), Math.max(level.getMinBuildHeight(), (int) Math.floor(yBottom)));
	}

	// Client-only, synchronous simulation pass. The owner clears the reference before returning.
	LevelChunk batchChunk(int bx, int bz) {
		int cx = bx >> 4, cz = bz >> 4;
		if (lastChunk == null || cx != chunkX || cz != chunkZ) {
			lastChunk = LoadedBlocks.chunk(level, cx, cz);
			chunkX = cx;
			chunkZ = cz;
		}
		return lastChunk;
	}

	void endBatch() {
		lastChunk = null;
	}

	double scan(LevelChunk chunk, int bx, int bz, int y0, int y1) {
		for (int y = y0; y >= y1; y--) {
			cursor.set(bx, y, bz);
			BlockState state = level.isOutsideBuildHeight(cursor) ? Blocks.VOID_AIR.defaultBlockState() : chunk.getBlockState(cursor);
			if (state.isAir()) continue;
			VoxelShape shape = state.getCollisionShape(level, cursor);
			if (shape.isEmpty()) continue;
			return y + shape.max(Direction.Axis.Y);
		}
		return Double.NaN;
	}
}
