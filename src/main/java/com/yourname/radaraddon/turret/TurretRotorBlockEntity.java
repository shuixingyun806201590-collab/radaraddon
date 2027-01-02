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
    float turretSlewDps;

	public TurretRotorBlockEntity(BlockPos pos, BlockState state) {
		super(TurretRegistry.ROTOR_BE.get(), pos, state);
	}

	java.util.List<PitchGroup> groups=java.util.List.of();

    @Override protected void saveAdditional(net.minecraft.nbt.CompoundTag n){
        super.saveAdditional(n);
        n.putFloat("TurretSlewDps",turretSlewDps);
        n.put("PitchGroups",PitchGroup.save(groups,false));
    }
    @Override public void load(net.minecraft.nbt.CompoundTag n){
        super.load(n);
        turretSlewDps=PitchGroup.yawSpeed(n.getFloat("TurretSlewDps"));
        groups=PitchGroup.read(n,net.minecraft.world.level.block.Rotation.NONE);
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
