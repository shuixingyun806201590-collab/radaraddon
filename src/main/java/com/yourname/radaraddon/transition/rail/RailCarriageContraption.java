package com.yourname.radaraddon.transition.rail;

import com.simibubi.create.content.contraptions.AssemblyException;
import com.simibubi.create.content.contraptions.Contraption;
import com.simibubi.create.content.contraptions.ContraptionType;
import com.yourname.radaraddon.bread.cannon.RadarAddonContraptionTypes;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplate.StructureBlockInfo;
import net.minecraft.world.phys.AABB;
import org.apache.commons.lang3.tuple.Pair;

/**
 * CVBG-RAIL-1: the blocks of one ship riding a slide rail. Filled from the ship's shipyard cells by
 * {@link #fillFromShipyard} - NOT through Create's {@code capture} (which rewrites powered shafts, buttons, sliding
 * doors...; review B2): each cell's raw block state and its block entity's full NBT (without x/y/z) go in as they are,
 * then Create's {@code addBlock} registers mounted storage and multiblock controllers. Local (0,0,0) = the ship's slide
 * rail block (the anchor). The bounds hold every orientation (as CranePartContraption). Mounted storage is a
 * {@link RailStorageManager} so the ledger can read each cell's live handler. Its own ContraptionType so a saved
 * carriage reads back. Top-level class.
 */
public class RailCarriageContraption extends Contraption {

	public RailCarriageContraption() {
		super();
		storage = new RailStorageManager();
	}

	@Override
	public boolean assemble(Level level, BlockPos pos) throws AssemblyException {
		return false;
	}

	@Override
	public boolean canBeStabilized(Direction facing, BlockPos localPos) {
		return false;
	}

	@Override
	public ContraptionType getType() {
		return RadarAddonContraptionTypes.RAIL_CARRIAGE;
	}

	public RailStorageManager railStorage() {
		return (RailStorageManager) storage;
	}

	/**
	 * Take the cells {@code positions} (shipyard block positions in {@code level}), anchor = the ship's slide rail at
	 * {@code anchor}; {@code glueBoxes} (shipyard AABBs of the ship's glue) become the structure's glue. The world is not
	 * changed. False if nothing was taken.
	 */
	public boolean fillFromShipyard(Level level, BlockPos anchor, Iterable<BlockPos> positions, List<AABB> glueBoxes) {
		this.anchor = anchor.immutable();
		getBlocks().clear();
		presentBlockEntities.clear();
		superglue.clear();
		// Create leaves bounds null until its own search sets it; addBlock grows it (CranePartContraption, 11-04 crash)
		bounds = new AABB(BlockPos.ZERO);
		for (BlockPos p : positions) {
			BlockPos at = p.immutable();
			BlockState state = level.getBlockState(at);
			if (state.isAir()) {
				continue;
			}
			BlockEntity be = level.getBlockEntity(at);
			CompoundTag nbt = null;
			if (be != null) {
				nbt = be.saveWithFullMetadata();
				nbt.remove("x");
				nbt.remove("y");
				nbt.remove("z");
			}
			addBlock(at, Pair.of(new StructureBlockInfo(at, state, nbt), be));
		}
		if (getBlocks().isEmpty()) {
			return false;
		}
		for (AABB g : glueBoxes) {
			superglue.add(g.move(-anchor.getX(), -anchor.getY(), -anchor.getZ()));
		}
		bounds = rotationBounds(getBlocks().keySet());
		return true;
	}

	/** Glue boxes in contraption-local coordinates (read only use). */
	public List<AABB> glueBoxes() {
		return superglue;
	}

	/** Empty everything (blocks, storage, glue): nothing left that could be placed again. */
	public void clearAll() {
		getBlocks().clear();
		presentBlockEntities.clear();
		superglue.clear();
		storage.clear();
	}

	/** A cube around the anchor centre holding the blocks in any orientation (as CranePartContraption). */
	static AABB rotationBounds(Iterable<BlockPos> locals) {
		double r = 0.5;
		for (BlockPos p : locals) {
			for (int c = 0; c < 8; c++) {
				double dx = p.getX() + ((c & 1) == 0 ? 0.0 : 1.0) - 0.5;
				double dy = p.getY() + ((c & 2) == 0 ? 0.0 : 1.0) - 0.5;
				double dz = p.getZ() + ((c & 4) == 0 ? 0.0 : 1.0) - 0.5;
				r = Math.max(r, Math.sqrt(dx * dx + dy * dy + dz * dz));
			}
		}
		return new AABB(0.5 - r, 0.5 - r, 0.5 - r, 0.5 + r, 0.5 + r, 0.5 + r);
	}

	@Override
	public void readNBT(Level world, CompoundTag nbt, boolean spawnData) {
		super.readNBT(world, nbt, spawnData);
		bounds = rotationBounds(getBlocks().keySet());
	}

	@Override
	public com.simibubi.create.content.contraptions.render.ContraptionLighter<?> makeLighter() {
		return new RailCarriageLighter(this);
	}
}
