package com.yourname.radaraddon.turret;

import com.simibubi.create.content.contraptions.AssemblyException;
import com.simibubi.create.content.contraptions.Contraption;
import com.simibubi.create.content.contraptions.ContraptionType;
import com.simibubi.create.content.contraptions.glue.SuperGlueEntity;
import com.yourname.radaraddon.bread.cannon.RadarAddonContraptionTypes;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Queue;
import java.util.Set;
import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplate.StructureBlockInfo;

/**
 * Create structure search over a turret standing on a single- or multi-block turret ring.
 * Anchors on every cell of the ring's footprint and seeds from every cell directly above the ring,
 * allowing CBC cannons and mod CBC-assemblable weapons anywhere on the glued structure to join directly.
 */
public class TurretSearchContraption extends Contraption {

	private final BlockPos base;
	private final Set<BlockPos> anchors;
	private final boolean includeAnchor;
	private final List<BlockPos> weaponCells = new ArrayList<>();

	public TurretSearchContraption(BlockPos base) {
		this(base, List.of(base), false);
	}

	public TurretSearchContraption(BlockPos base, List<BlockPos> footprint) {
		this(base, footprint, false);
	}

	public TurretSearchContraption(BlockPos base, List<BlockPos> footprint, boolean includeAnchor) {
		this.base = base.immutable();
		this.includeAnchor = includeAnchor;
		Set<BlockPos> set = new HashSet<>();
		set.add(this.base);
		if (footprint != null) {
			for (BlockPos p : footprint) {
				if (p != null) {
					set.add(p.immutable());
				}
			}
		}
		this.anchors = Set.copyOf(set);
	}

	/** Search from every block sitting directly on top of the ring/rotor footprint. */
	public boolean search(Level level) throws AssemblyException {
		this.anchor = includeAnchor ? base : base.above();
		// Create resets anchor on each search. Seed all contacts in one traversal.
		if (!searchMovedStructure(level, anchor, null) || blocks.isEmpty()) {
			return false;
		}
		if (includeAnchor) {
			BlockState state = level.getBlockState(base);
			BlockEntity be = level.getBlockEntity(base);
			blocks.put(BlockPos.ZERO, new StructureBlockInfo(BlockPos.ZERO, state, be == null ? null : be.saveWithFullMetadata()));
		}
		return true;
	}

	@Override
	protected boolean addToInitialFrontier(Level level, BlockPos origin, @Nullable Direction direction, Queue<BlockPos> frontier) {
		frontier.clear();
		for (BlockPos cell : anchors) {
			BlockPos start = cell.above();
			if (level.isLoaded(start) && !level.getBlockState(start).isAir()) {
				frontier.add(start);
			}
		}
		return !frontier.isEmpty();
	}

	/** Cells of CBC cannons / mod CBC-assemblable weapons captured into the turret. */
	public List<BlockPos> cannonCells() {
		return List.copyOf(weaponCells);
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
		if (pos != null && world.isLoaded(pos)) {
			BlockState state = world.getBlockState(pos);
			if (TurretRingWeaponCheck.isCbcCannonBlock(state)) {
				// Traverse CBC cannon blocks and record them for CBC's own live PitchOrientedContraptionEntity assembly
				// (so they rotate AND load/fire natively on the horizontal turret ring), while still following glued neighbors.
				frontier.poll();
				visited.add(pos);
				weaponCells.add(pos.immutable());
				for (Direction d : Direction.values()) {
					BlockPos next = pos.relative(d);
					if (visited.contains(next) || isAnchoringBlockAt(next)) {
						continue;
					}
					if (!world.isLoaded(next) || world.getBlockState(next).isAir()) {
						continue;
					}
					if (SuperGlueEntity.isGlued(world, pos, d, null)
							|| TurretRingWeaponCheck.isCbcCannonBlock(world.getBlockState(next))) {
						frontier.add(next);
					}
				}
				return true;
			}
			if (TurretRingWeaponCheck.isModWeaponBlock(state)) {
				// Capture CBC-assemblable mod weapons directly instead of letting Create reject them as unmovable.
				frontier.poll();
				visited.add(pos);
				BlockPos local = pos.subtract(anchor);
				BlockEntity be = world.getBlockEntity(pos);
				CompoundTag nbt = be == null ? null : be.saveWithFullMetadata();
				blocks.put(local, new StructureBlockInfo(local, state, nbt));
				for (Direction d : Direction.values()) {
					BlockPos next = pos.relative(d);
					if (visited.contains(next) || isAnchoringBlockAt(next)) {
						continue;
					}
					if (!world.isLoaded(next) || world.getBlockState(next).isAir()) {
						continue;
					}
					if (SuperGlueEntity.isGlued(world, pos, d, null)
							|| TurretRingWeaponCheck.isModWeaponBlock(world.getBlockState(next))) {
						frontier.add(next);
					}
				}
				return true;
			}
		}
		return super.moveBlock(world, forcedDirection, frontier, visited);
	}

	@Override
	protected boolean isAnchoringBlockAt(BlockPos pos) {
		return anchors.contains(pos);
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
		return RadarAddonContraptionTypes.CRANE_PART;
	}
}
