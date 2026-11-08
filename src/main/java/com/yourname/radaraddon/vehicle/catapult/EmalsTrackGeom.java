package com.yourname.radaraddon.vehicle.catapult;

import com.yourname.radaraddon.vehicle.wheel.WheelVec;
import com.yourname.radaraddon.world.LoadedBlocks;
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

	/**
	 * 从起点段向前数到末端；{@code start} 不是轨道返回 null。PERF-4：只读已加载区块（{@link LoadedBlocks#state}），
	 * 未加载的格当作轨道结束，起点未加载返回 null，不为数轨道去加载区块。
	 */
	@Nullable
	public static EmalsTrackGeom fromStart(BlockGetter level, BlockPos start) {
		BlockState s = LoadedBlocks.state(level, start);
		if (s == null || !(s.getBlock() instanceof EmalsTrackBlock)) return null;
		Direction facing = s.getValue(EmalsTrackBlock.FACING);
		int n = 1;
		while (n < SCAN_LIMIT && isTrack(level, start.relative(facing, n), facing)) n++;
		return new EmalsTrackGeom(start.immutable(), facing, n);
	}

	/** 已加载且是同向同轨的一段；未加载 = 不是。 */
	private static boolean isTrack(BlockGetter level, BlockPos p, Direction facing) {
		BlockState s = LoadedBlocks.state(level, p);
		return s != null && EmalsTrackBlock.sameTrack(s, facing);
	}

	/** 轨道任一段 → 它的起点段（沿 FACING 反方向走到头）；不是轨道返回 null。 */
	@Nullable
	public static BlockPos startOf(BlockGetter level, BlockPos any) {
		BlockState s = LoadedBlocks.state(level, any);
		if (s == null || !(s.getBlock() instanceof EmalsTrackBlock)) return null;
		Direction facing = s.getValue(EmalsTrackBlock.FACING);
		BlockPos start = any;
		for (int i = 0; i < SCAN_LIMIT && isTrack(level, start.relative(facing.getOpposite()), facing); i++) {
			start = start.relative(facing.getOpposite());
		}
		return start.immutable();
	}

	/** 控制台没绑定时：六个邻格里第一段轨道的起点段；没有返回 null。 */
	@Nullable
	public static BlockPos adjacentStart(BlockGetter level, BlockPos controller) {
		for (Direction d : Direction.values()) {
			BlockPos p = startOf(level, controller.relative(d));
			if (p != null) return p;
		}
		return null;
	}
}
