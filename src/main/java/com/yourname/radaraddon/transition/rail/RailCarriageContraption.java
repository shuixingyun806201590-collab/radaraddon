package com.yourname.radaraddon.transition.rail;

import com.simibubi.create.content.contraptions.AssemblyException;
import com.simibubi.create.content.contraptions.Contraption;
import com.simibubi.create.content.contraptions.ContraptionType;
import com.simibubi.create.content.contraptions.MountedFluidStorage;
import com.simibubi.create.content.contraptions.MountedStorage;
import com.yourname.radaraddon.bread.cannon.RadarAddonContraptionTypes;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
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

	static final String NBT_STORAGE_CELLS = "RailStorageCells";

	/**
	 * Local cells whose block entity Create could use as mounted storage when captured (gate-2 review M5): the ledger
	 * classifies by this, not by the storage map, which does not save storage that was never taken over.
	 */
	private final Set<BlockPos> storageCells = new HashSet<>();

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
		storageCells.clear();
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
				if (MountedStorage.canUseAsStorage(be) || MountedFluidStorage.canUseAsStorage(be)) {
					storageCells.add(at.subtract(this.anchor));
				}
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
		List<AABB> local = new ArrayList<>();
		for (AABB g : glueBoxes) {
			local.add(g.move(-anchor.getX(), -anchor.getY(), -anchor.getZ()));
		}
		// Create trims glue to the blocks it holds on removal and drops one-block boxes (Contraption.removeBlocksFromWorld,
		// RAIL-1 review M4): trim the same way now so the ledger and the carriage agree before and after the removal
		superglue.addAll(minimiseGlue(local, getBlocks().keySet()));
		bounds = rotationBounds(getBlocks().keySet());
		return true;
	}

	/**
	 * Create's glue minimisation (Contraption.removeBlocksFromWorld, 0.5.1.j): each box shrunk to the block positions
	 * whose centres it holds; empty boxes and boxes of average side &lt;= 1.01 (one block) dropped. Idempotent.
	 */
	public static List<AABB> minimiseGlue(List<AABB> boxes, Collection<BlockPos> blocks) {
		List<AABB> out = new ArrayList<>();
		for (AABB box : boxes) {
			int x0 = Integer.MAX_VALUE, y0 = Integer.MAX_VALUE, z0 = Integer.MAX_VALUE;
			int x1 = Integer.MIN_VALUE, y1 = Integer.MIN_VALUE, z1 = Integer.MIN_VALUE;
			boolean any = false;
			for (BlockPos p : blocks) {
				if (!box.contains(p.getX() + 0.5, p.getY() + 0.5, p.getZ() + 0.5)) {
					continue;
				}
				any = true;
				x0 = Math.min(x0, p.getX());
				y0 = Math.min(y0, p.getY());
				z0 = Math.min(z0, p.getZ());
				x1 = Math.max(x1, p.getX());
				y1 = Math.max(y1, p.getY());
				z1 = Math.max(z1, p.getZ());
			}
			if (!any) {
				continue;
			}
			AABB bb = new AABB(x0, y0, z0, x1 + 1, y1 + 1, z1 + 1);
			if (bb.getSize() > 1.01) {
				out.add(bb);
			}
		}
		return out;
	}

	/** Was local cell {@code local} usable as mounted storage when captured (M5)? */
	public boolean isStorageCell(BlockPos local) {
		return storageCells.contains(local);
	}

	public Set<BlockPos> storageCells() {
		return Collections.unmodifiableSet(storageCells);
	}

	/** Glue boxes in contraption-local coordinates (read only use). */
	public List<AABB> glueBoxes() {
		return superglue;
	}

	/**
	 * Empty everything (blocks, storage, glue): nothing left that could be placed again. Each mounted handler is emptied
	 * directly - Create's own {@code clear()} goes through the combined inventory, which does not exist before an entity
	 * was made (gate-2 review: NPE on the rollback path that never spawned).
	 */
	public void clearAll() {
		getBlocks().clear();
		presentBlockEntities.clear();
		superglue.clear();
		railStorage().emptyAll();
		storageCells.clear();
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
	public CompoundTag writeNBT(boolean spawnPacket) {
		CompoundTag nbt = super.writeNBT(spawnPacket);
		if (!spawnPacket) {
			long[] cells = new long[storageCells.size()];
			int i = 0;
			for (BlockPos p : storageCells) {
				cells[i++] = p.asLong();
			}
			nbt.putLongArray(NBT_STORAGE_CELLS, cells);
		}
		return nbt;
	}

	@Override
	public void readNBT(Level world, CompoundTag nbt, boolean spawnData) {
		super.readNBT(world, nbt, spawnData);
		bounds = rotationBounds(getBlocks().keySet());
		storageCells.clear();
		if (!spawnData) {
			for (long l : nbt.getLongArray(NBT_STORAGE_CELLS)) {
				storageCells.add(BlockPos.of(l));
			}
		}
	}

	@Override
	public com.simibubi.create.content.contraptions.render.ContraptionLighter<?> makeLighter() {
		return new RailCarriageLighter(this);
	}
}
