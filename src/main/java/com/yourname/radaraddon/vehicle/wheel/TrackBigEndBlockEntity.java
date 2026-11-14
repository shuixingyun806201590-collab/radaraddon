package com.yourname.radaraddon.vehicle.wheel;

import java.util.List;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import org.jetbrains.annotations.Nullable;
import software.bernie.geckolib.animatable.GeoBlockEntity;
import software.bernie.geckolib.core.animatable.instance.AnimatableInstanceCache;
import software.bernie.geckolib.core.animation.AnimatableManager;
import software.bernie.geckolib.util.GeckoLibUtil;

/**
 * BE-1 大诱导轮 / 大主动轮方块实体（只给渲染器用，不存盘）：找挂着的那一排端格（{@link #attached}），画面姿态按那一格的扳手 dy / dz、减震、
 * 下移、行驶距离（{@code client.TrackBigEndRenderer} → {@link TrackBigEnd}）。
 */
public class TrackBigEndBlockEntity extends BlockEntity implements GeoBlockEntity {
	private final AnimatableInstanceCache cache = GeckoLibUtil.createInstanceCache(this);

	public TrackBigEndBlockEntity(BlockEntityType<?> type, BlockPos pos, BlockState state) {
		super(type, pos, state);
	}

	/** {@link TrackBigEnd#IDLER} / {@link TrackBigEnd#SPROCKET}。 */
	public int code() {
		return getBlockState().getBlock() instanceof TrackBigEndBlock b ? b.code() : TrackBigEnd.NONE;
	}

	public boolean rightSide() {
		BlockState s = getBlockState();
		return !s.hasProperty(CarTireBlock.SIDE) || s.getValue(CarTireBlock.SIDE) == TireSide.RIGHT;
	}

	public Direction facing() {
		BlockState s = getBlockState();
		return s.hasProperty(TrackBigEndBlock.FACING) ? s.getValue(TrackBigEndBlock.FACING) : Direction.NORTH;
	}

	/** 挂着的端格（车头格在本块后面一格 / 车尾格在本块前面一格，同朝向同侧、重型）；没挂上 → null。 */
	@Nullable
	public TrackBlockEntity attached() {
		return level == null ? null : attached(level, worldPosition, getBlockState());
	}

	/** 本块装在车头格前面（排在本块后面）。 */
	public boolean frontAttached() {
		TrackBlockEntity t = attached();
		return t == null || t.cellType() == TrackPose.FRONT_END;
	}

	@Nullable
	static TrackBlockEntity attached(Level level, BlockPos pos, BlockState s) {
		if (!(s.getBlock() instanceof TrackBigEndBlock)) return null;
		Direction f = s.getValue(TrackBigEndBlock.FACING);
		TireSide side = s.getValue(CarTireBlock.SIDE);
		for (Direction d : new Direction[]{f.getOpposite(), f}) {
			BlockPos p = pos.relative(d);
			BlockState t = level.getBlockState(p);
			if (!(t.getBlock() instanceof TrackBlock tb) || tb.kind() != WheelKind.TRACK_HEAVY) continue;
			if (t.getValue(TrackBlock.FACING) != f || t.getValue(CarTireBlock.SIDE) != side) continue;
			// 在车头格前面：那一格前面没有同排（FRONT = false）、后面有（BACK）；在车尾格后面反过来
			boolean frontCell = d == f.getOpposite() && !t.getValue(TrackBlock.FRONT) && t.getValue(TrackBlock.BACK);
			boolean rearCell = d == f && t.getValue(TrackBlock.FRONT) && !t.getValue(TrackBlock.BACK);
			if ((frontCell || rearCell) && level.getBlockEntity(p) instanceof TrackBlockEntity be) return be;
		}
		return null;
	}

	/** 服务端：大端轮放下 / 拆掉，挂着的那一排拆侧裙（大轮高过挡泥板，放下时）并唤醒（物理接地外形、环带跟着换）。 */
	static void notifyRow(Level level, BlockPos pos, BlockState s, boolean placed) {
		TrackBlockEntity t = attached(level, pos, s);
		if (t == null) return;
		if (placed) {
			List<BlockPos> row = TrackAdjust.row(level, t.getBlockPos());
			TrackAdjust.setRowSkirt(level, row, false);
		}
		t.bigEndChanged();
	}

	@Override
	public void registerControllers(AnimatableManager.ControllerRegistrar controllers) {
	}

	@Override
	public AnimatableInstanceCache getAnimatableInstanceCache() {
		return cache;
	}
}
