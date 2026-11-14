package com.yourname.radaraddon.transition.rail;

import com.yourname.radaraddon.vs2.VsPhysics;
import com.yourname.radaraddon.world.LoadedBlocks;
import java.util.ArrayDeque;
import java.util.Deque;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.state.BlockState;
import org.jetbrains.annotations.Nullable;

/**
 * CVBG-RAIL-1 §3.2: the straight line of slide rails a clicked rail belongs to. From {@code start} it walks both ways
 * along the rail's axis, one block per step, the next rail at the same height, one up or one down (same axis only),
 * reading loaded chunks only ({@link LoadedBlocks}; an unloaded chunk ends the line), at most
 * {@link RailPath#MAX_NODES} nodes. The ends' {@code END_STOP} become the path's buffers; drive blocks are marked.
 * Null if {@code start} is not a ground slide rail. Server side; top-level class.
 */
public final class RailPathScan {

	private RailPathScan() {}

	@Nullable
	public static RailPath scan(ServerLevel level, BlockPos start) {
		BlockState s0 = LoadedBlocks.state(level, start);
		if (s0 == null || !(s0.getBlock() instanceof SlideRailBlock) || VsPhysics.isShipyardBlock(level, start)) {
			return null;
		}
		Direction.Axis axis = s0.getValue(SlideRailBlock.AXIS);
		Direction fwd = axis == Direction.Axis.X ? Direction.EAST : Direction.SOUTH;
		Deque<BlockPos> line = new ArrayDeque<>();
		line.add(start.immutable());
		walk(level, start, fwd, axis, line, true);
		walk(level, start, fwd.getOpposite(), axis, line, false);
		int n = line.size();
		int[] heights = new int[n];
		boolean[] drives = new boolean[n];
		int i = 0;
		BlockPos first = line.peekFirst(), last = line.peekLast();
		for (BlockPos p : line) {
			heights[i] = p.getY();
			BlockState st = LoadedBlocks.state(level, p);
			drives[i] = st != null && st.getBlock() instanceof SlideRailDriveBlock;
			i++;
		}
		int keep = RailPath.validPrefix(heights);
		if (keep < n) {
			// cannot happen with the walk's one-block rule; kept as a guard
			heights = java.util.Arrays.copyOf(heights, keep);
			drives = java.util.Arrays.copyOf(drives, keep);
		}
		boolean stopStart = endStop(level, first), stopEnd = endStop(level, last);
		int a0 = axis == Direction.Axis.X ? first.getX() : first.getZ();
		int lateral = axis == Direction.Axis.X ? first.getZ() : first.getX();
		return new RailPath(axis == Direction.Axis.X ? 0 : 2, lateral, a0, heights, drives, stopStart, stopEnd);
	}

	private static void walk(ServerLevel level, BlockPos from, Direction dir, Direction.Axis axis, Deque<BlockPos> line, boolean forward) {
		BlockPos at = from;
		while (line.size() < RailPath.MAX_NODES) {
			BlockPos next = null;
			for (int dy : new int[] {0, 1, -1}) {
				BlockPos c = at.relative(dir).above(dy);
				BlockState st = LoadedBlocks.state(level, c);
				if (st != null && st.getBlock() instanceof SlideRailBlock && st.getValue(SlideRailBlock.AXIS) == axis) {
					next = c.immutable();
					break;
				}
			}
			if (next == null) {
				return;
			}
			if (forward) {
				line.addLast(next);
			} else {
				line.addFirst(next);
			}
			at = next;
		}
	}

	private static boolean endStop(ServerLevel level, BlockPos p) {
		BlockState st = LoadedBlocks.state(level, p);
		return st != null && st.getBlock() instanceof SlideRailBlock && st.getValue(SlideRailBlock.END_STOP);
	}

	/** World block position of path node {@code i}. */
	public static BlockPos node(RailPath path, int i) {
		int along = path.a0 + i;
		return path.axis == 0 ? new BlockPos(along, path.height(i), path.lateral) : new BlockPos(path.lateral, path.height(i), along);
	}
}
