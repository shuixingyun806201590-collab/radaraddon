package com.yourname.radaraddon.turret;

import com.yourname.radaraddon.crane.rig.CranePartContraption;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplate.StructureBlockInfo;
import net.minecraft.world.phys.AABB;
import org.apache.commons.lang3.tuple.Pair;

/**
 * PL-023 P1b: the turret part while it is being put together. Only adds what the crane part cannot do from outside:
 * a stand-in entry for a block that stays in the world (a "live" block, {@link TurretFrames}) - same state, no block
 * entity data - added through Create's own addBlock, so its interaction behaviour is listed as for a captured block.
 * Saved and read back as a plain crane part (same structure type; Create rebuilds the behaviours from the states).
 * Top-level class.
 */
public class TurretContraption extends CranePartContraption {

	/** A stand-in for the live block at {@code worldPos} (after the part took and removed its own blocks). */
	public void addStandIn(BlockPos worldPos, BlockState state) {
		addBlock(worldPos.immutable(), Pair.of(new StructureBlockInfo(worldPos.immutable(), state, null), null));
	}

	/**
	 * Bounds again after stand-ins were added: a cube around the pivot centre that holds every block however the part
	 * is turned (as CranePartContraption.rotationBounds; Create clicks, collides and finds entities by the entity box).
	 */
	public void fitBounds() {
		double r = 0.5;
		for (BlockPos p : getBlocks().keySet()) {
			for (int c = 0; c < 8; c++) {
				double dx = p.getX() + ((c & 1) == 0 ? 0.0 : 1.0) - 0.5;
				double dy = p.getY() + ((c & 2) == 0 ? 0.0 : 1.0) - 0.5;
				double dz = p.getZ() + ((c & 4) == 0 ? 0.0 : 1.0) - 0.5;
				r = Math.max(r, Math.sqrt(dx * dx + dy * dy + dz * dz));
			}
		}
		bounds = new AABB(0.5 - r, 0.5 - r, 0.5 - r, 0.5 + r, 0.5 + r, 0.5 + r);
	}
}
