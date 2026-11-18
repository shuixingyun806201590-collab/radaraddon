package com.yourname.radaraddon.turret;

import com.simibubi.create.content.contraptions.AssemblyException;
import com.simibubi.create.content.contraptions.Contraption;
import com.simibubi.create.content.contraptions.ContraptionType;
import com.yourname.radaraddon.bread.cannon.RadarAddonContraptionTypes;
import java.util.ArrayList;
import java.util.List;
import java.util.Queue;
import java.util.Set;
import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.Level;
import rbasamoyai.createbigcannons.cannons.CannonContraptionProviderBlock;

/**
 * PL-023 P2: Create's own structure search over a turret standing on a turret ring (glue, attachments and sticky blocks
 * as Create links them), used only to learn the block set - never removed, started or spawned. The ring is the anchoring
 * block. Cannon blocks (CBC's and its add-ons': every {@link CannonContraptionProviderBlock}) are passed over: they are
 * not part of the turning part - a {@link TurretTrunnionBlockEntity} makes them a CBC cannon of its own - and a pack may
 * forbid Create to move loose cannon blocks at all (TK-010: {@code unmovableBlock}). Top-level class.
 */
public class TurretSearchContraption extends Contraption {

	private final BlockPos base;
	private final List<BlockPos> cannonCells = new ArrayList<>();

	public TurretSearchContraption(BlockPos base) {
		this.base = base.immutable();
	}

	/** Search from the cell on the ring; Create's failures (unloaded chunk, unmovable block, too big) are thrown. */
	public boolean search(Level level) throws AssemblyException {
		return searchMovedStructure(level, base.above(), null);
	}

	/** Cells of the cannon blocks passed over (review L14: the ring checks afterwards that a trunnion took each). */
	public List<BlockPos> cannonCells() {
		return List.copyOf(cannonCells);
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
	protected boolean moveBlock(Level world, @Nullable Direction forcedDirection, Queue<BlockPos> frontier, Set<BlockPos> visited) throws AssemblyException {
		BlockPos pos = frontier.peek();
		if (pos != null && world.isLoaded(pos) && world.getBlockState(pos).getBlock() instanceof CannonContraptionProviderBlock) {
			frontier.poll();
			visited.add(pos);
			cannonCells.add(pos.immutable());
			return true;
		}
		return super.moveBlock(world, forcedDirection, frontier, visited);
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
