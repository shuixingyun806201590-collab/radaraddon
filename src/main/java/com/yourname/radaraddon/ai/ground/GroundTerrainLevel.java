package com.yourname.radaraddon.ai.ground;

import com.yourname.radaraddon.ai.ground.nav.GroundCell;
import com.yourname.radaraddon.ai.ground.nav.GroundTerrain;
import com.yourname.radaraddon.campaign.CampaignRoadQuery;
import com.yourname.radaraddon.vs2.VS2ReflectionHelper;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.level.block.AbstractGlassBlock;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.IronBarsBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.phys.shapes.VoxelShape;

import java.util.HashMap;
import java.util.Map;

/**
 * The game-side {@link GroundTerrain} of one world (GV-2; PL-007 invariant 3): reads only loaded chunks through
 * {@code getChunkNow} (never loads, never waits), answering UNKNOWN / NaN for everything else. Per column it takes the
 * MOTION_BLOCKING_NO_LEAVES heightmap top and reads a handful of block states around it:
 * <ul>
 * <li>water on top: class WATER, height = the floor's top face, depth = water blocks above it (lava / fire: LAVA);</li>
 * <li>a log column (trunk): TREE, height = the ground under the trunk; leaves or logs within the hull height above the top: TREE
 * (canopy too low to drive under); any other solid block within the hull height above the top: SOLID (overhang, roof);</li>
 * <li>fences, fence gates, walls, doors, trapdoors, glass, panes, bars: SOLID (the tracks cannot rest on them or they stand 1.5 high);</li>
 * <li>dirt path, gravel, cobblestone, stone bricks, bricks, smooth stone, planks: ROAD; sand, soul sand / soil, mud, snow (block or ≥ 4
 * layers), powder snow, slime, honey: SOFT; everything else: OPEN. The height is the top of the block's collision shape (slabs,
 * stairs, carpets, paths read correctly).</li>
 * <li>GV-INT: a column the campaign road builder has finished ({@link CampaignRoadQuery#builtClass} ROAD or BRIDGE, O(1) bit masks, no
 * chunk access) is ROAD whatever its block (sandstone roads, worn edges, coarse-dirt shoulders); bridge rails are stone brick walls and
 * read SOLID through the wall tag, which is what keeps the planner from leaving a bridge sideways (PL-007 §6 RD-1 convention).</li>
 * </ul>
 * {@link #version} is a per-chunk counter the integration bumps from its block-change hooks ({@link #onBlockChanged}); the nav map also
 * resamples chunks near every vehicle every few seconds, so craters the hooks miss still show up. One instance per world, held by the
 * game-side nav runtime (GV-5); {@link #of} returns null for a FakeLevel / non-live level. Server thread only.
 * <p>Status: written against the 1.20.1 official mappings used elsewhere in this mod; not compiled here (no Minecraft classpath in the
 * GV-2 session), see the card's section 5.
 */
public final class GroundTerrainLevel implements GroundTerrain {
	/** Blocks above the surface the hull needs free (the model's height rounded up). */
	public int hullHeight = 3;
	private final ServerLevel level;
	private final Map<Long, Integer> versions = new HashMap<>();
	private final BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
	private int lastX = Integer.MIN_VALUE, lastZ = Integer.MIN_VALUE, lastClass;
	private double lastHeight, lastDepth;

	private GroundTerrainLevel(ServerLevel level) {
		this.level = level;
	}

	/** The terrain for a live server level; null for a FakeLevel or anything VS does not consider a live Minecraft level. */
	public static GroundTerrainLevel of(ServerLevel level) {
		if (level == null || !VS2ReflectionHelper.isLiveMinecraftLevel(level)) return null;
		return new GroundTerrainLevel(level);
	}

	/** Block-change hook (break, place, explosion, crater): bumps the chunk's version so the nav map resamples it. */
	public void onBlockChanged(int x, int z) {
		long key = ((long) (x >> 4) << 32) ^ ((z >> 4) & 0xffffffffL);
		Integer v = versions.get(key);
		versions.put(key, v == null ? 1 : v + 1);
	}

	public void clear() {
		versions.clear();
		lastX = Integer.MIN_VALUE;
	}

	@Override
	public int version(int cx, int cz) {
		Integer v = versions.get(((long) cx << 32) ^ (cz & 0xffffffffL));
		return v == null ? 0 : v;
	}

	@Override
	public double height(int x, int z) {
		classify(x, z);
		return lastHeight;
	}

	@Override
	public int cellClass(int x, int z) {
		classify(x, z);
		return lastClass;
	}

	@Override
	public double waterDepth(int x, int z) {
		classify(x, z);
		return lastDepth;
	}

	/** Reads one column (the three queries of a column arrive back to back, so the last column is cached). */
	private void classify(int x, int z) {
		if (x == lastX && z == lastZ) return;
		lastX = x;
		lastZ = z;
		lastDepth = 0.0;
		LevelChunk chunk = level.getChunkSource().getChunkNow(x >> 4, z >> 4);
		if (chunk == null) {
			lastClass = GroundCell.UNKNOWN;
			lastHeight = Double.NaN;
			return;
		}
		int top = chunk.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x & 15, z & 15);
		int minY = level.getMinBuildHeight();
		if (top < minY) {
			lastClass = GroundCell.UNKNOWN;
			lastHeight = Double.NaN;
			return;
		}
		BlockState state = chunk.getBlockState(pos.set(x, top, z));
		FluidState fluid = state.getFluidState();
		if (!fluid.isEmpty()) {
			if (fluid.is(FluidTags.LAVA)) {
				lastClass = GroundCell.LAVA;
				lastHeight = top + 1.0;
				return;
			}
			// water: walk down to the floor
			int y = top;
			while (y > minY && !chunk.getBlockState(pos.set(x, y, z)).getFluidState().isEmpty()) y--;
			lastClass = GroundCell.WATER;
			lastHeight = y + 1.0;
			lastDepth = top - y;
			return;
		}
		if (state.is(Blocks.FIRE) || state.is(Blocks.SOUL_FIRE) || state.is(Blocks.MAGMA_BLOCK)) {
			lastClass = GroundCell.LAVA;
			lastHeight = top + 1.0;
			return;
		}
		if (state.is(BlockTags.LOGS)) {
			// trunk: the ground is under it
			int y = top;
			while (y > minY && chunk.getBlockState(pos.set(x, y, z)).is(BlockTags.LOGS)) y--;
			lastClass = GroundCell.TREE;
			lastHeight = y + 1.0;
			return;
		}
		// what stands above the surface within the hull height
		for (int dy = 1; dy <= hullHeight; dy++) {
			BlockState above = chunk.getBlockState(pos.set(x, top + dy, z));
			if (above.isAir()) continue;
			if (above.is(BlockTags.LEAVES) || above.is(BlockTags.LOGS)) {
				lastClass = GroundCell.TREE;
				lastHeight = top + 1.0;
				return;
			}
			if (!above.getCollisionShape(level, pos).isEmpty()) {
				lastClass = GroundCell.SOLID;
				lastHeight = top + 1.0;
				return;
			}
		}
		if (state.is(BlockTags.FENCES) || state.is(BlockTags.FENCE_GATES) || state.is(BlockTags.WALLS) || state.is(BlockTags.DOORS)
				|| state.is(BlockTags.TRAPDOORS) || state.getBlock() instanceof AbstractGlassBlock || state.getBlock() instanceof IronBarsBlock
				|| state.is(Blocks.POWDER_SNOW) || state.is(Blocks.CACTUS) || state.is(Blocks.BAMBOO)) {
			lastClass = GroundCell.SOLID;
			lastHeight = top + 1.0;
			return;
		}
		VoxelShape shape = state.getCollisionShape(level, pos.set(x, top, z));
		double surface = shape.isEmpty() ? top + 1.0 : top + shape.max(Direction.Axis.Y);
		if (!shape.isEmpty() && shape.max(Direction.Axis.Y) > 1.0) {
			// anything taller than a block that is not a fence / wall by tag (mod blocks): treat as hard
			lastClass = GroundCell.SOLID;
			lastHeight = surface;
			return;
		}
		lastHeight = surface;
		if (CampaignRoadQuery.builtClass(level, x, z) != CampaignRoadQuery.NONE) {
			lastClass = GroundCell.ROAD;
		} else if (state.is(Blocks.DIRT_PATH) || state.is(Blocks.GRAVEL) || state.is(Blocks.COBBLESTONE) || state.is(Blocks.MOSSY_COBBLESTONE)
				|| state.is(BlockTags.STONE_BRICKS) || state.is(Blocks.BRICKS) || state.is(Blocks.SMOOTH_STONE) || state.is(BlockTags.PLANKS)
				|| state.is(Blocks.STONE_BRICK_SLAB) || state.is(Blocks.COBBLESTONE_SLAB)) {
			lastClass = GroundCell.ROAD;
		} else if (state.is(BlockTags.SAND) || state.is(Blocks.SOUL_SAND) || state.is(Blocks.SOUL_SOIL) || state.is(Blocks.MUD)
				|| state.is(Blocks.SNOW_BLOCK) || state.is(Blocks.SLIME_BLOCK) || state.is(Blocks.HONEY_BLOCK)
				|| (state.is(Blocks.SNOW) && shape.max(Direction.Axis.Y) >= 0.5)) {
			lastClass = GroundCell.SOFT;
		} else {
			lastClass = GroundCell.OPEN;
		}
	}
}
