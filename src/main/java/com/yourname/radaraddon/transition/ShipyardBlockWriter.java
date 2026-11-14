package com.yourname.radaraddon.transition;

import com.yourname.radaraddon.compat.create.CreateKineticRedeploy;
import com.yourname.radaraddon.contraption.ContraptionBlockEntitySwap;
import com.yourname.radaraddon.transition.rail.RailStorageManager;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.BasePressurePlateBlock;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.ButtonBlock;
import net.minecraft.world.level.block.EntityBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplate.StructureBlockInfo;

/**
 * CVBG-RAIL-1 §3.6 (TK-016 8e; review H3, N1): our own silent writer for shipyard cells - not Create's lossy
 * {@code addBlocksToWorld} (RAIL-1 §2.1 C4). A cell is written exactly: {@code LevelChunk.setBlockState(.., moved =
 * true)} (VS still records mass and voxels, §2.1 V5; onPlace runs with isMoving = true, as Create and pistons move
 * blocks), then the block entity from the captured NBT - multiblock Controller back to S0 + local
 * ({@link MultiblockNbt#toTarget}), BE id checked ({@link ContraptionBlockEntitySwap#fit}), kinetic identity stripped
 * and re-attached ({@link CreateKineticRedeploy}) - then the cell's mounted storage copied in
 * ({@code MountedStorageManager.addStorageToWorld}, a copy: the carriage keeps its items until the caller commits).
 * Every cell is sent to clients ({@code blockChanged}); {@link #relight} after a batch. Any failure THROWS so the
 * transaction rolls back. The only cells it creates chunks for are a new ship's own claim and a rolled-back ship's own
 * cells (TK-016 4, the one exception, review M2). Server side; top-level class.
 */
public final class ShipyardBlockWriter {

	private ShipyardBlockWriter() {}

	/** Write one carriage cell (contraption-local {@code info}) at {@code pos} = {@code s0} + info.pos(), in full. */
	public static void write(ServerLevel level, BlockPos pos, BlockPos s0, StructureBlockInfo info, RailStorageManager storage) {
		BlockState state = info.state();
		if (level.isOutsideBuildHeight(pos)) {
			throw new IllegalStateException("cell outside build height " + pos);
		}
		LevelChunk chunk = level.getChunkAt(pos);
		chunk.removeBlockEntity(pos);
		chunk.setBlockState(pos, state, true);
		if (state.hasBlockEntity() && state.getBlock() instanceof EntityBlock eb) {
			chunk.removeBlockEntity(pos);
			BlockEntity be = eb.newBlockEntity(pos, state);
			if (be == null) {
				throw new IllegalStateException("no block entity for " + state + " at " + pos);
			}
			CompoundTag tag = prepareTag(info, s0, pos);
			CreateKineticRedeploy.beforeLoad(be);
			chunk.addAndRegisterBlockEntity(be);
			if (tag != null) {
				be.load(tag);
			}
			CreateKineticRedeploy.afterLoad(be);
			if (storage != null) {
				storage.addStorageToWorld(info, be);
			}
			be.setChanged();
		}
		if (needsReleaseTick(state)) {
			// kept as it was mid-pulse; one block tick lets it release normally (round 3 N4)
			level.scheduleTick(pos, state.getBlock(), 1);
		}
		level.getChunkSource().blockChanged(pos);
	}

	/**
	 * The NBT a cell's new block entity loads at {@code pos} (= {@code s0} + info.pos()): multiblock references from
	 * contraption-local to {@code s0}-based, the contraption swap fitted, kinetic identity stripped, x/y/z set. Null if
	 * the cell has no NBT. Shared with {@link BlockEntityRoundTrip} so the self-check is the writer's own path.
	 */
	static CompoundTag prepareTag(StructureBlockInfo info, BlockPos s0, BlockPos pos) {
		CompoundTag tag = info.nbt() == null ? null
				: NbtTree.toTag(MultiblockNbt.toTarget(NbtTree.of(info.nbt()), s0.getX(), s0.getY(), s0.getZ()));
		tag = ContraptionBlockEntitySwap.fit(info.pos(), info.state(), tag);
		if (tag != null) {
			CreateKineticRedeploy.sanitizeNbt(tag);
			tag.putInt("x", pos.getX());
			tag.putInt("y", pos.getY());
			tag.putInt("z", pos.getZ());
		}
		return tag;
	}

	/**
	 * Cells in write order: carved pumpkins first (round 3 N2: no golem from a pattern already complete), then the
	 * non-brittle cells, brittle last (re-review R1, Create's BlockMovementChecks.isBrittle).
	 */
	public static java.util.List<StructureBlockInfo> placementOrder(java.util.Collection<StructureBlockInfo> cells) {
		return WriteOrder.byRank(cells, i -> i.state().getBlock() instanceof net.minecraft.world.level.block.CarvedPumpkinBlock ? 0
				: com.simibubi.create.content.contraptions.BlockMovementChecks.isBrittle(i.state()) ? 2 : 1);
	}

	/**
	 * Round 3 N4: a block saved mid-pulse (pressed button / plate, powered observer or lightning rod, target with output,
	 * active sculk sensor) gets one block tick so it releases as it would have; an idle one gets none (an observer
	 * ticked while unpowered would fire).
	 */
	static boolean needsReleaseTick(BlockState state) {
		net.minecraft.world.level.block.Block b = state.getBlock();
		if (b instanceof ButtonBlock || b instanceof BasePressurePlateBlock) {
			return true;
		}
		if (b instanceof net.minecraft.world.level.block.ObserverBlock || b instanceof net.minecraft.world.level.block.LightningRodBlock) {
			return state.getValue(net.minecraft.world.level.block.state.properties.BlockStateProperties.POWERED);
		}
		if (b instanceof net.minecraft.world.level.block.TargetBlock) {
			return state.getValue(net.minecraft.world.level.block.state.properties.BlockStateProperties.POWER) > 0;
		}
		if (b instanceof net.minecraft.world.level.block.SculkSensorBlock) {
			return state.getValue(net.minecraft.world.level.block.state.properties.BlockStateProperties.SCULK_SENSOR_PHASE)
					!= net.minecraft.world.level.block.state.properties.SculkSensorPhase.INACTIVE;
		}
		return false;
	}

	/**
	 * Second pass after every cell of a structure is written (gate-2 review H2): a cell whose state an earlier write's
	 * {@code onPlace} changed (redstone wire written before its power source, rail shape, hopper ENABLED...) gets its
	 * captured state again - a same-block replacement, which those {@code onPlace}s ignore; the block entity is kept.
	 * Cells now holding another block are left for the ledger to report. Returns how many cells were restored.
	 */
	public static int restoreStates(ServerLevel level, java.util.Map<BlockPos, BlockState> wanted) {
		int n = 0;
		for (java.util.Map.Entry<BlockPos, BlockState> e : wanted.entrySet()) {
			BlockPos pos = e.getKey();
			BlockState want = e.getValue();
			BlockState now = level.getBlockState(pos);
			if (now == want || now.getBlock() != want.getBlock()) {
				continue;
			}
			level.getChunkAt(pos).setBlockState(pos, want, true);
			if (needsReleaseTick(want) && !level.getBlockTicks().hasScheduledTick(pos, want.getBlock())) {
				level.scheduleTick(pos, want.getBlock(), 1);      // an onPlace reset it; the restored pulse must end (N4)
			}
			level.getChunkSource().blockChanged(pos);
			n++;
		}
		return n;
	}

	/** A cell that is still there: only its mounted storage is copied back (InstallPort.writeBack contract). */
	public static void writeStorageOnly(ServerLevel level, BlockPos pos, StructureBlockInfo info, RailStorageManager storage) {
		BlockEntity be = level.getBlockEntity(pos);
		if (be == null) {
			throw new IllegalStateException("cell " + pos + " has no block entity to take its storage back");
		}
		storage.addStorageToWorld(info, be);
		be.setChanged();
		level.getChunkSource().blockChanged(pos);
	}

	/** Clear one cell silently (no drops, no neighbour updates). */
	public static void clear(ServerLevel level, BlockPos pos) {
		LevelChunk chunk = level.getChunkAt(pos);
		chunk.removeBlockEntity(pos);
		chunk.setBlockState(pos, Blocks.AIR.defaultBlockState(), true);
		level.getChunkSource().blockChanged(pos);
	}

	/** Recompute light for written / cleared cells. */
	public static void relight(ServerLevel level, Iterable<BlockPos> cells) {
		for (BlockPos p : cells) {
			level.getLightEngine().checkBlock(p);
		}
	}
}
