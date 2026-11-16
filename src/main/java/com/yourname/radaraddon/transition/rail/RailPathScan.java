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
		// a window balanced around the start (§3.12): each side up to half, then the rest to whichever side still goes on
		int half = (RailPath.MAX_NODES - 1) / 2;
		// per side: 0 = stopped at the node limit, 1 = the line's real end, 2 = an unloaded cell
		int[] endFwd = new int[1], endBack = new int[1];
		walk(level, fwd, axis, line, true, half, endFwd);
		walk(level, fwd.getOpposite(), axis, line, false, RailPath.MAX_NODES - line.size(), endBack);
		if (endFwd[0] == 0 && line.size() < RailPath.MAX_NODES) {
			walk(level, fwd, axis, line, true, RailPath.MAX_NODES - line.size(), endFwd);
		}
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
		// RAIL-2 §3.2 (card review M3): the rail top jumps at a single-cell peak - keep the piece holding the start, its cut
		// ends act as buffers (truncated, not unloaded)
		int si = Math.min(keep - 1, indexOf(line, start));
		int[] sp = RampShape.span(heights, si);
		int lo = sp[0], hi = sp[1];
		boolean cutS = lo > 0, cutE = hi < keep - 1;
		if (cutS || cutE) {
			heights = java.util.Arrays.copyOfRange(heights, lo, hi + 1);
			drives = java.util.Arrays.copyOfRange(drives, lo, hi + 1);
			java.util.List<BlockPos> nodes = new java.util.ArrayList<>(line);
			first = nodes.get(lo);
			last = nodes.get(hi);
		}
		boolean stopStart = endStop(level, first), stopEnd = endStop(level, last);
		int a0 = axis == Direction.Axis.X ? first.getX() : first.getZ();
		int lateral = axis == Direction.Axis.X ? first.getZ() : first.getX();
		// an end the walk did not truly reach (node limit, unloaded chunk) is truncated: the carriage stops there
		boolean truncStart = endBack[0] != 1 || cutS, truncEnd = endFwd[0] != 1 || keep < n || cutE;
		return new RailPath(axis == Direction.Axis.X ? 0 : 2, lateral, a0, heights, drives, stopStart && !truncStart, stopEnd && !truncEnd,
				truncStart, truncEnd, endBack[0] == 2 && !cutS, endFwd[0] == 2 && keep == n && !cutE);
	}

	/** Index of {@code p} in the walked line (0 if absent). */
	private static int indexOf(Deque<BlockPos> line, BlockPos p) {
		int i = 0;
		for (BlockPos q : line) {
			if (q.equals(p)) {
				return i;
			}
			i++;
		}
		return 0;
	}

	/**
	 * Walk from the line's current end in {@code dir} adding at most {@code limit} nodes. {@code realEnd[0]}: 1 when it
	 * stopped because the next cell (same height, one up, one down) is loaded and none is a rail on this axis; 2 at an
	 * unloaded cell; 0 at the limit.
	 */
	private static void walk(ServerLevel level, Direction dir, Direction.Axis axis, Deque<BlockPos> line, boolean forward, int limit,
			int[] realEnd) {
		BlockPos at = forward ? line.peekLast() : line.peekFirst();
		realEnd[0] = 0;
		for (int added = 0; added < limit; added++) {
			BlockPos next = null;
			boolean unknown = false;
			for (int dy : new int[] {0, 1, -1}) {
				BlockPos c = at.relative(dir).above(dy);
				BlockState st = LoadedBlocks.state(level, c);
				if (st == null) {
					unknown = true;
					continue;
				}
				if (st.getBlock() instanceof SlideRailBlock && st.getValue(SlideRailBlock.AXIS) == axis) {
					next = c.immutable();
					break;
				}
			}
			if (next == null) {
				realEnd[0] = unknown ? 2 : 1;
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
