package com.yourname.radaraddon.transition.rail;

import com.yourname.radaraddon.vs2.VS2ReflectionHelper;
import com.yourname.radaraddon.vs2.VsPhysics;
import com.yourname.radaraddon.world.LoadedBlocks;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;

/**
 * CVBG-RAIL-2 §3.3: re-shapes the slide rails around a placed or removed rail. Reads the line {@link RampWindow#HALF}
 * nodes each way through loaded chunks only ({@link RailPathScan#walk}: the same line the physics follows), asks
 * {@link RampWindow} which rails to write and writes only changed {@link SlideRailBlock#SLOPE} values with
 * {@code UPDATE_CLIENTS | UPDATE_KNOWN_SHAPE} - no neighbour updates, so nothing chains. Server only; top-level class.
 */
public final class RampShaper {

	private RampShaper() {}

	/** {@link SlideRailBlock#onPlace}: a rail placed (or turned into another rail block / axis) re-shapes its line. */
	public static void onPlaced(BlockState state, Level level, BlockPos pos, BlockState old, boolean isMoving) {
		if (mayShape(level, pos, isMoving) && !sameRail(old, state)) {
			reshapeAround((ServerLevel) level, pos);
			reshapeNear((ServerLevel) level, pos, state.getValue(SlideRailBlock.AXIS));
		}
	}

	/** {@link SlideRailBlock#onRemove}: a rail removed (or replaced by anything but itself on its axis) re-shapes around it. */
	public static void onRemoved(BlockState state, Level level, BlockPos pos, BlockState newState, boolean isMoving) {
		if (mayShape(level, pos, isMoving) && !sameRail(state, newState)) {
			reshapeNear((ServerLevel) level, pos, state.getValue(SlideRailBlock.AXIS));
		}
	}

	/**
	 * Guards 1 and 2 (card review H2), in the card's order: a live server level (FakeLevel first); not a move (the shipyard
	 * writer, Create assembly, release and rollback pass isMoving = true) and not at shipyard coordinates (rails on ships
	 * never shape). Guard 3 ({@link #sameRail}) follows.
	 */
	static boolean mayShape(Level level, BlockPos pos, boolean isMoving) {
		return level instanceof ServerLevel sl && VS2ReflectionHelper.isLiveMinecraftLevel(sl) && !isMoving
				&& !VsPhysics.isShipyardBlock(level, pos);
	}

	/** Guard 3: the same rail block on the same axis - a SLOPE write (ours) or a buffer toggle does not re-shape. */
	static boolean sameRail(BlockState a, BlockState b) {
		return a.getBlock() == b.getBlock() && a.getBlock() instanceof SlideRailBlock
				&& a.getValue(SlideRailBlock.AXIS) == b.getValue(SlideRailBlock.AXIS);
	}

	/**
	 * Every line a rail placed or removed at {@code pos} may have re-linked (RAIL-2 step-2 review): a link is between
	 * neighbouring columns and both ends must pick each other ({@link RailPathScan#walk}), so the rails on {@code axis} in
	 * the two neighbouring columns within one block of {@code pos}'s height, and those in its own column one above and up to
	 * two below (a neighbour one below {@code pos} prefers it to a rail two below; one two above is preferred to it), are
	 * re-shaped (their windows cover every shape a changed link can reach).
	 */
	static void reshapeNear(ServerLevel level, BlockPos pos, Direction.Axis axis) {
		Direction fwd = axis == Direction.Axis.X ? Direction.EAST : Direction.SOUTH;
		for (Direction d : new Direction[] {fwd, fwd.getOpposite()}) {
			for (int dy : new int[] {0, 1, -1}) {
				reshapeIfRail(level, pos.relative(d).above(dy), axis);
			}
		}
		for (int dy : new int[] {1, -1, -2}) {
			reshapeIfRail(level, pos.above(dy), axis);
		}
	}

	private static void reshapeIfRail(ServerLevel level, BlockPos c, Direction.Axis axis) {
		BlockState st = LoadedBlocks.state(level, c);
		if (st != null && st.getBlock() instanceof SlideRailBlock && st.getValue(SlideRailBlock.AXIS) == axis) {
			reshapeAround(level, c);
		}
	}

	/** Re-shape the rails whose shape a change at {@code pos} may have changed. */
	public static void reshapeAround(ServerLevel level, BlockPos pos) {
		BlockState s0 = LoadedBlocks.state(level, pos);
		if (s0 == null || !(s0.getBlock() instanceof SlideRailBlock) || VsPhysics.isShipyardBlock(level, pos)) {
			return;
		}
		Direction.Axis axis = s0.getValue(SlideRailBlock.AXIS);
		Direction fwd = axis == Direction.Axis.X ? Direction.EAST : Direction.SOUTH;
		Deque<BlockPos> line = new ArrayDeque<>();
		line.add(pos.immutable());
		// per side: 0 = stopped at the window limit, 1 = the line's real end, 2 = an unloaded cell (RailPathScan.walk)
		int[] endFwd = new int[1], endBack = new int[1];
		RailPathScan.walk(level, fwd, axis, line, true, RampWindow.HALF, endFwd);
		int before = line.size();
		RailPathScan.walk(level, fwd.getOpposite(), axis, line, false, RampWindow.HALF, endBack);
		int trigger = line.size() - before;
		List<BlockPos> nodes = new ArrayList<>(line);
		int[] heights = new int[nodes.size()];
		for (int i = 0; i < heights.length; i++) {
			heights[i] = nodes.get(i).getY();
		}
		int[] w = RampWindow.writes(heights, trigger, endBack[0] != 1, endFwd[0] != 1);
		for (int i = 0; i < w.length; i++) {
			if (w[i] < 0) {
				continue;
			}
			BlockPos p = nodes.get(i);
			BlockState cur = LoadedBlocks.state(level, p);
			if (cur != null && cur.getBlock() instanceof SlideRailBlock && cur.getValue(SlideRailBlock.SLOPE) != w[i]) {
				level.setBlock(p, cur.setValue(SlideRailBlock.SLOPE, w[i]), Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE);
			}
		}
	}
}
