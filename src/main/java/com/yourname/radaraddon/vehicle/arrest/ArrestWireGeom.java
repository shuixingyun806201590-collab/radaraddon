package com.yourname.radaraddon.vehicle.arrest;

import com.yourname.radaraddon.vehicle.wheel.WheelVec;
import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;

/**
 * 一根阻拦索的几何（顶层类，不可变）：主滑轮座（朝南 / 朝东，带方块实体）沿朝向找对面朝向相反的滑轮座。
 * 两滑轮座内侧面中线、甲板顶面上方 {@link ArrestTuning#WIRE_HEIGHT} = 钢索两端（甲板船坞坐标）。只读已加载格子。
 */
public final class ArrestWireGeom {
	public final BlockPos master, partner;
	public final Direction facing;
	public final int span;

	private ArrestWireGeom(BlockPos master, BlockPos partner, Direction facing, int span) {
		this.master = master;
		this.partner = partner;
		this.facing = facing;
		this.span = span;
	}

	/** 朝南 / 朝东的滑轮座是主机（带方块实体、算力、画钢索）。 */
	public static boolean isMaster(Direction facing) {
		return facing == Direction.SOUTH || facing == Direction.EAST;
	}

	/** 从主滑轮座配对；没找到 / 跨度不够返回 null。 */
	@Nullable
	public static ArrestWireGeom scan(Level level, BlockPos master) {
		BlockState st = level.getBlockState(master);
		if (!(st.getBlock() instanceof ArrestSheaveBlock)) return null;
		Direction f = st.getValue(ArrestSheaveBlock.FACING);
		if (!isMaster(f)) return null;
		for (int d = 1; d <= ArrestTuning.MAX_SPAN + 1; d++) {
			BlockPos p = master.relative(f, d);
			if (!level.isLoaded(p)) return null;
			BlockState s = level.getBlockState(p);
			if (!(s.getBlock() instanceof ArrestSheaveBlock)) continue;
			if (s.getValue(ArrestSheaveBlock.FACING) != f.getOpposite()) return null;  // 中间又一个同向的：不配
			int span = d - 1;
			return span >= ArrestTuning.MIN_SPAN ? new ArrestWireGeom(master, p, f, span) : null;
		}
		return null;
	}

	/** 主滑轮座找配对时用的反查：从任一滑轮座找主机（自己是主机就是自己）。 */
	@Nullable
	public static BlockPos masterOf(Level level, BlockPos pos) {
		BlockState st = level.getBlockState(pos);
		if (!(st.getBlock() instanceof ArrestSheaveBlock)) return null;
		Direction f = st.getValue(ArrestSheaveBlock.FACING);
		if (isMaster(f)) return pos;
		for (int d = 1; d <= ArrestTuning.MAX_SPAN + 1; d++) {
			BlockPos p = pos.relative(f, d);
			if (!level.isLoaded(p)) return null;
			BlockState s = level.getBlockState(p);
			if (s.getBlock() instanceof ArrestSheaveBlock) return s.getValue(ArrestSheaveBlock.FACING) == f.getOpposite() ? p : null;
		}
		return null;
	}

	/** 钢索一端（主滑轮座内侧面中线、钢索高度）。 */
	public static WheelVec endA(BlockPos master, Direction f) {
		return new WheelVec(master.getX() + 0.5 + f.getStepX() * 0.5, master.getY() + 1.0 + ArrestTuning.WIRE_HEIGHT,
				master.getZ() + 0.5 + f.getStepZ() * 0.5);
	}

	/** 钢索另一端（对面滑轮座内侧面）。 */
	public static WheelVec endB(BlockPos master, Direction f, int span) {
		return endA(master, f).add(new WheelVec(f.getStepX() * span, 0, f.getStepZ() * span));
	}

	public WheelVec a() { return endA(master, facing); }
	public WheelVec b() { return endB(master, facing, span); }

	@Override
	public boolean equals(Object o) {
		return o instanceof ArrestWireGeom g && g.master.equals(master) && g.partner.equals(partner) && g.facing == facing && g.span == span;
	}

	@Override
	public int hashCode() {
		return master.hashCode() * 31 + span;
	}
}
