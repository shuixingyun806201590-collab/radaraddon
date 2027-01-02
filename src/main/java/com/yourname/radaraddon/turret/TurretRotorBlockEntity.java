package com.yourname.radaraddon.turret;

import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;

/**
 * Lightweight block entity for {@link TurretRotorBlock} (inner rotating turret ring).
 * Allows outer {@link TurretRingBlockEntity} hull bases to discover nearby prefabricated glued turrets for snap-docking.
 */
public class TurretRotorBlockEntity extends BlockEntity {

	public TurretRotorBlockEntity(BlockPos pos, BlockState state) {
		super(TurretRegistry.ROTOR_BE.get(), pos, state);
	}

	public int ringSize() {
		BlockState st = getBlockState();
		return st.getBlock() instanceof TurretRotorBlock blk ? blk.ringSize() : 2;
	}

	public Direction rotorFacing() {
		BlockState st = getBlockState();
		return st.getBlock() instanceof TurretRotorBlock blk ? blk.facingOf(st) : Direction.NORTH;
	}

	public List<BlockPos> footprint() {
		return TurretRingSpec.footprint(worldPosition, ringSize(), rotorFacing());
	}
}
