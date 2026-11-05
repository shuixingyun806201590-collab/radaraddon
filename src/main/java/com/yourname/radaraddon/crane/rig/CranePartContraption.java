package com.yourname.radaraddon.crane.rig;

import com.simibubi.create.content.contraptions.AssemblyException;
import com.simibubi.create.content.contraptions.Contraption;
import com.simibubi.create.content.contraptions.ContraptionType;
import com.yourname.radaraddon.bread.cannon.RadarAddonContraptionTypes;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplate.StructureBlockInfo;
import net.minecraft.world.phys.AABB;
import org.apache.commons.lang3.tuple.Pair;

/**
 * RIG-0: the blocks of one crane part. Not assembled by Create's search (the crane's own assembler fills it, RIG-1;
 * the spike fills a box). Its anchor is the pivot block; its bounds are a cube around the pivot centre that holds the
 * blocks in any orientation (Create clicks, collides and finds entities by the entity box, TK-005). Registered as its own
 * ContraptionType so a saved part reads back. Top-level class.
 */
public class CranePartContraption extends Contraption {

	/** Most blocks one spike part takes. */
	public static final int MAX_BLOCKS = 4096;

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
		return RadarAddonContraptionTypes.CRANE_PART;
	}

	/** RIG-7: a light volume that follows the part in its pose (Create's default is a 1x1x1 EmptyLighter: dark parts). */
	@Override
	public com.simibubi.create.content.contraptions.render.ContraptionLighter<?> makeLighter() {
		return new CranePartLighter(this);
	}

	/**
	 * Spike: take every non-air block of the box [min, max] (block coordinates of {@code level}: a ship's blocks by their
	 * shipyard positions), anchor = {@code pivot}. The caller removes them from the world. False if nothing was taken.
	 */
	public boolean fillBox(Level level, BlockPos pivot, BlockPos min, BlockPos max) {
		this.anchor = pivot.immutable();
		getBlocks().clear();
		presentBlockEntities.clear();
		// Create's Contraption constructor leaves bounds null; its own search sets it before the first addBlock, which
		// grows it (Contraption.addBlock:644) - without this the first block threw (11-04 crash, redstone assembly)
		bounds = new AABB(BlockPos.ZERO);
		for (BlockPos p : BlockPos.betweenClosed(min, max)) {
			if (getBlocks().size() >= MAX_BLOCKS) {
				break;
			}
			BlockState st = level.getBlockState(p);
			if (st.isAir()) {
				continue;
			}
			BlockPos at = p.immutable();
			Pair<StructureBlockInfo, BlockEntity> captured = capture(level, at);
			if (captured == null || captured.getLeft() == null) {
				continue;
			}
			addBlock(at, captured);
		}
		if (getBlocks().isEmpty()) {
			return false;
		}
		bounds = rotationBounds(getBlocks().keySet());
		try {
			startMoving(level);
		} catch (Throwable t) {
			CraneRigSpike.warnOnce("crane part startMoving: " + t);
		}
		return true;
	}

	/**
	 * RIG-1: take the blocks at {@code worldPositions} (block coordinates of {@code level}; a ship's by their shipyard
	 * positions), anchor = {@code anchor} (the part's pivot; the hinge for a luff part). Each block is captured by this
	 * part itself (Create rewrites multiblock controller references to this anchor). The caller removes the blocks from
	 * the world only after every part captured its own. False if nothing was taken.
	 */
	public boolean fillFromWorld(Level level, BlockPos anchor, Iterable<BlockPos> worldPositions) {
		this.anchor = anchor.immutable();
		getBlocks().clear();
		presentBlockEntities.clear();
		// Create's Contraption constructor leaves bounds null; its own search sets it before the first addBlock, which
		// grows it (Contraption.addBlock:644) - without this the first block threw (11-04 crash, redstone assembly)
		bounds = new AABB(BlockPos.ZERO);
		for (BlockPos p : worldPositions) {
			BlockPos at = p.immutable();
			if (level.getBlockState(at).isAir()) {
				continue;
			}
			Pair<StructureBlockInfo, BlockEntity> captured = capture(level, at);
			if (captured == null || captured.getLeft() == null) {
				continue;
			}
			addBlock(at, captured);
		}
		if (getBlocks().isEmpty()) {
			return false;
		}
		bounds = rotationBounds(getBlocks().keySet());
		try {
			startMoving(level);
		} catch (Throwable t) {
			CraneRigSpike.warnOnce("crane part startMoving: " + t);
		}
		return true;
	}

	/**
	 * A cube around the pivot centre (0.5, 0.5, 0.5) whose half side is the farthest block corner from it: it holds the
	 * part however it is turned.
	 */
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
	public void readNBT(Level world, net.minecraft.nbt.CompoundTag nbt, boolean spawnData) {
		super.readNBT(world, nbt, spawnData);
		bounds = rotationBounds(getBlocks().keySet());
	}
}
