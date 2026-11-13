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
			CompoundTag tag = info.nbt() == null ? null
					: NbtTree.toTag(MultiblockNbt.toTarget(NbtTree.of(info.nbt()), s0.getX(), s0.getY(), s0.getZ()));
			tag = ContraptionBlockEntitySwap.fit(info.pos(), state, tag);
			CreateKineticRedeploy.beforeLoad(be);
			chunk.addAndRegisterBlockEntity(be);
			if (tag != null) {
				CreateKineticRedeploy.sanitizeNbt(tag);
				tag.putInt("x", pos.getX());
				tag.putInt("y", pos.getY());
				tag.putInt("z", pos.getZ());
				be.load(tag);
			}
			CreateKineticRedeploy.afterLoad(be);
			if (storage != null) {
				storage.addStorageToWorld(info, be);
			}
			be.setChanged();
		}
		if (state.getBlock() instanceof ButtonBlock || state.getBlock() instanceof BasePressurePlateBlock) {
			// a powered button / plate is kept as it was; one block tick lets it release normally
			level.scheduleTick(pos, state.getBlock(), 1);
		}
		level.getChunkSource().blockChanged(pos);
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
