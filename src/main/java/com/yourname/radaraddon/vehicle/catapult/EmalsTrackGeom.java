package com.yourname.radaraddon.vehicle.catapult;

import com.yourname.radaraddon.vehicle.wheel.WheelVec;
import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.state.BlockState;

/**
 * 一条弹射轨道的几何（方块坐标；在船上就是船坞坐标）。顶层 record。
 *
 * @param start  起点段（最后面那段）
 * @param facing 弹射方向
 * @param length 段数
 */
public record EmalsTrackGeom(BlockPos start, Direction facing, int length) {
	/** 沿轨道最多走多少段（超过上限的部分不算，避免超长轨道每次扫描都走到底）。 */
	private static final int SCAN_LIMIT = CatapultTuning.MAX_TRACK + 1;

	/** 行程 m：从起点段后缘到制动段之前。 */
	public double stroke() {
		return length - CatapultTuning.BRAKE_ZONE;
	}

	public boolean valid() {
		return length >= CatapultTuning.MIN_TRACK && length <= CatapultTuning.MAX_TRACK;
	}

	/** 轨道起点（起点段后缘中线、顶面高度）。 */
	public WheelVec startLocal() {
		return new WheelVec(start.getX() + 0.5 - facing.getStepX() * 0.5, start.getY() + 1.0,
				start.getZ() + 0.5 - facing.getStepZ() * 0.5);
	}

	public WheelVec dirLocal() {
		return new WheelVec(facing.getStepX(), 0, facing.getStepZ());
	}

	public BlockPos end() {
		return start.relative(facing, length - 1);
	}

	public boolean contains(BlockPos p) {
		BlockPos d = p.subtract(start);
		int along = d.getX() * facing.getStepX() + d.getZ() * facing.getStepZ();
		int side = d.getX() * facing.getStepZ() - d.getZ() * facing.getStepX();
		return d.getY() == 0 && side == 0 && along >= 0 && along < length;
	}

	/** 控制台贴着的轨道：六个邻格里找第一段，向后走到起点、向前数到末端；没有返回 null。 */
	@Nullable
	public static EmalsTrackGeom scan(BlockGetter level, BlockPos controller) {
		for (Direction d : Direction.values()) {
			BlockPos p = controller.relative(d);
			BlockState s = level.getBlockState(p);
			if (!(s.getBlock() instanceof EmalsTrackBlock)) continue;
			Direction facing = s.getValue(EmalsTrackBlock.FACING);
			BlockPos start = p;
			for (int i = 0; i < SCAN_LIMIT && EmalsTrackBlock.sameTrack(level.getBlockState(start.relative(facing.getOpposite())), facing); i++) {
				start = start.relative(facing.getOpposite());
			}
			int n = 1;
			while (n < SCAN_LIMIT && EmalsTrackBlock.sameTrack(level.getBlockState(start.relative(facing, n)), facing)) n++;
			return new EmalsTrackGeom(start.immutable(), facing, n);
		}
		return null;
	}
}
