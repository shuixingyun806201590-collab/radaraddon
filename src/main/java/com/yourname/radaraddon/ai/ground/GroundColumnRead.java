package com.yourname.radaraddon.ai.ground;

import com.yourname.radaraddon.ai.ground.nav.GroundColumnFloor;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.level.block.IronBarsBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.phys.shapes.VoxelShape;

/**
 * GV-16: game side of {@link GroundColumnFloor} — reads one loaded chunk column from the heightmap top down and answers the surface a
 * vehicle drives / an eye stands on, below a thin thing hanging over it (the town tram's chain wires, bars, lanterns, slabs). Used by the
 * nav terrain ({@link GroundTerrainLevel}) and the tactical sight ({@link GroundTacSight}). Reads only the chunk it is given (no loading).
 * One instance per reader (scratch array and position). Server thread. Top-level class.
 */
public final class GroundColumnRead {
	private final ServerLevel level;
	private final int[] kinds = new int[GroundColumnFloor.SCAN];
	private final BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();

	public GroundColumnRead(ServerLevel level) {
		this.level = level;
	}

	/** Block y of the surface at (x, z) given the heightmap {@code top} there: {@code top} itself unless it is a thin overhang with headroom. */
	public int surface(LevelChunk chunk, int x, int z, int top, int headroom) {
		int minY = level.getMinBuildHeight();
		// [rule layer]
		if (top < minY || layerKind(chunk.getBlockState(pos.set(x, top, z))) != GroundColumnFloor.THIN) return top;   // the usual column: one read
		int n = 0;
		boolean pastThin = false;
		for (int y = top; y >= minY && n < kinds.length; y--) {
			BlockState st = chunk.getBlockState(pos.set(x, y, z));
			int k = pastThin ? kind(st) : layerKind(st);
			kinds[n++] = k;
			if (!pastThin && k == GroundColumnFloor.THIN) continue;
			pastThin = true;
			if (k != GroundColumnFloor.AIR) break;   // the floor, or whatever ends the gap: enough to decide (a slab road: two reads)
		}
		return top - GroundColumnFloor.depth(kinds, n, headroom, GroundColumnFloor.THIN_MAX);
	}

	/**
	 * GV-20: {@link #kind} of a block in the hanging layer at the top of a column: a fence, wall or fence gate counts as THIN there — the
	 * town's balcony rails and the fence + chain brackets 20 m up a façade over its pavement read as walls on the street (台架：城镇人行道
	 * 上读出 SOLID). On the ground (no headroom under it: a garden fence, a bridge rail on its deck) it stays the surface and SOLID.
	 */
	int layerKind(BlockState s) {
		int k = kind(s);
		if (k == GroundColumnFloor.SOLID && (s.is(BlockTags.FENCES) || s.is(BlockTags.WALLS) || s.is(BlockTags.FENCE_GATES))
				&& !s.isCollisionShapeFullBlock(level, pos)) return GroundColumnFloor.THIN;
		return k;
	}

	/** AIR (no collision, no fluid), FLUID, THIN (thin in height or in footprint, not a fence / wall / gate / door) or SOLID. */
	int kind(BlockState s) {
		// [kind fluid]
		if (!s.getFluidState().isEmpty()) return GroundColumnFloor.FLUID;
		VoxelShape shape = s.getCollisionShape(level, pos);
		// [kind air]
		if (shape.isEmpty()) return GroundColumnFloor.AIR;
		// [kind solid]
		if (s.is(BlockTags.FENCES) || s.is(BlockTags.WALLS) || s.is(BlockTags.FENCE_GATES) || s.is(BlockTags.DOORS)
				|| s.is(BlockTags.LOGS) || s.is(BlockTags.LEAVES) || s.isCollisionShapeFullBlock(level, pos)) {
			return GroundColumnFloor.SOLID;
		}
		// [kind bars]
		if (s.getBlock() instanceof IronBarsBlock) return GroundColumnFloor.THIN;
		// [kind thin]
		double h = shape.max(Direction.Axis.Y) - shape.min(Direction.Axis.Y);
		double w = shape.max(Direction.Axis.X) - shape.min(Direction.Axis.X), d = shape.max(Direction.Axis.Z) - shape.min(Direction.Axis.Z);
		return h <= 0.5 + 1.0e-6 || (w <= 0.5 + 1.0e-6 && d <= 0.5 + 1.0e-6) ? GroundColumnFloor.THIN : GroundColumnFloor.SOLID;
	}
}
