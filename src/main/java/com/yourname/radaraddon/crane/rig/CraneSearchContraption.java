package com.yourname.radaraddon.crane.rig;

import com.simibubi.create.content.contraptions.AssemblyException;
import com.simibubi.create.content.contraptions.Contraption;
import com.simibubi.create.content.contraptions.ContraptionType;
import com.yourname.radaraddon.bread.cannon.RadarAddonContraptionTypes;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.Level;

import java.util.ArrayList;
import java.util.List;

/**
 * RIG-1: Create's own structure search over a whole crane standing on a crane base - glue, attachments and sticky blocks
 * exactly as Create links them, glue across joint faces included. Used only to learn which blocks belong to the crane:
 * it is never removed from the world, never started, never spawned (the parts capture and remove their own blocks).
 * The base is the anchoring block (as BearingContraption does for its bearing), so the search stops there instead of
 * running on into the ground or the ship's hull. Top-level class.
 */
public class CraneSearchContraption extends Contraption {

	private final BlockPos base;

	public CraneSearchContraption(BlockPos base) {
		this.base = base.immutable();
	}

	/** Search from the cell in front of the base; Create's failures (unloaded chunk, unmovable block, too big) are thrown. */
	public boolean search(Level level, Direction facing) throws AssemblyException {
		// no forced direction: that is piston semantics (pulls the front cell without glue, throws on unmovable)
		return searchMovedStructure(level, base.relative(facing), null);
	}

	/** World (or shipyard) positions of every block found. */
	public List<BlockPos> worldPositions() {
		List<BlockPos> out = new ArrayList<>(getBlocks().size());
		for (BlockPos local : getBlocks().keySet()) {
			out.add(anchor.offset(local));
		}
		return out;
	}

	@Override
	protected boolean isAnchoringBlockAt(BlockPos pos) {
		return pos.equals(base);
	}

	@Override
	public boolean assemble(Level level, BlockPos pos) {
		return false;
	}

	@Override
	public boolean canBeStabilized(Direction facing, BlockPos localPos) {
		return false;
	}

	@Override
	public ContraptionType getType() {
		// never saved: only a search
		return RadarAddonContraptionTypes.CRANE_PART;
	}
}
