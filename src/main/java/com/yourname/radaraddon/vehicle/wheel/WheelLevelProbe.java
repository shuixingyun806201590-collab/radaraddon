package com.yourname.radaraddon.vehicle.wheel;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.shapes.VoxelShape;

/**
 * 游戏里的地形高度探针：主线程、只读已加载区块，未加载返回 NaN（视为没地）。顶层类。
 * <p>
 * 只查世界方块（船在船坞里，不会扫到自己）；流体无碰撞 → 车会落水，交给 VS 浮力。
 */
public final class WheelLevelProbe implements WheelHeightProbe {
	private final Level level;
	private final BlockPos.MutableBlockPos cursor = new BlockPos.MutableBlockPos();

	public WheelLevelProbe(Level level) {
		this.level = level;
	}

	@Override
	public double top(double x, double z, double yTop, double yBottom) {
		int bx = (int) Math.floor(x), bz = (int) Math.floor(z);
		if (!level.hasChunk(bx >> 4, bz >> 4)) return Double.NaN;
		int y0 = (int) Math.floor(yTop), y1 = Math.max(level.getMinBuildHeight(), (int) Math.floor(yBottom));
		for (int y = y0; y >= y1; y--) {
			cursor.set(bx, y, bz);
			BlockState state = level.getBlockState(cursor);
			if (state.isAir()) continue;
			VoxelShape shape = state.getCollisionShape(level, cursor);
			if (shape.isEmpty()) continue;
			return y + shape.max(Direction.Axis.Y);
		}
		return Double.NaN;
	}
}
