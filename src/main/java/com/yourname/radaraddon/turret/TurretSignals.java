package com.yourname.radaraddon.turret;

import com.yourname.radaraddon.crane.rig.CranePartEntity;
import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.LeverBlock;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplate.StructureBlockInfo;

/** Whether a heavy machine gun has a redstone signal, including a lever carried inside its turret. */
public final class TurretSignals {
	private TurretSignals() {}

	public static boolean powered(@Nullable Level level, @Nullable BlockPos pos) {
		if (level == null || pos == null) return false;
		if (level.hasNeighborSignal(pos)) return true;
		TurretRingBlockEntity ring = TurretFrames.ringAt(level, pos);
		if (ring == null) return false;
		CranePartEntity part = ring.part();
		if (part == null || part.getContraption() == null) return false;
		BlockPos pivot = TurretAssembler.pivot(ring.getBlockPos());
		for (Direction d : Direction.values()) {
			BlockPos local = pos.relative(d).subtract(pivot);
			StructureBlockInfo info = part.getContraption().getBlocks().get(local);
			if (info != null && info.state().getBlock() instanceof LeverBlock && info.state().getValue(LeverBlock.POWERED)) {
				return true;
			}
		}
		return false;
	}
}
