package com.yourname.radaraddon.crane.rig;

import com.jozufozu.flywheel.util.box.GridAlignedBB;
import com.simibubi.create.content.contraptions.AbstractContraptionEntity;
import com.simibubi.create.content.contraptions.render.NonStationaryLighter;
import com.simibubi.create.infrastructure.config.AllConfigs;
import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/**
 * RIG-7 (user 11-05: crane parts render dark): the light volume of one crane part, following it in its current pose
 * (CraneRigLightMath.box: the cells its blocks cover, padded, under half of Create's light volume limit). Create's default
 * for a contraption is a 1x1x1 EmptyLighter (the same dark tops the wingman had, WingmanContraptionLighter); a moving
 * NonStationaryLighter over the part's every-orientation cube is too big for a long boom and Create then never moves it.
 * Built only by the client renderer (CranePartContraption.makeLighter). Top-level class.
 */
public final class CranePartLighter extends NonStationaryLighter<CranePartContraption> {

	public CranePartLighter(CranePartContraption contraption) {
		super(contraption);
	}

	/** Called from ContraptionLighter's constructor too: uses only the contraption and its entity. */
	@Override
	public GridAlignedBB getContraptionBounds() {
		AbstractContraptionEntity e = contraption.entity;
		if (!(e instanceof CranePartEntity part) || contraption.getBlocks() == null || contraption.getBlocks().isEmpty()) {
			return super.getContraptionBounds();
		}
		int[] lo = {Integer.MAX_VALUE, Integer.MAX_VALUE, Integer.MAX_VALUE};
		int[] hi = {Integer.MIN_VALUE, Integer.MIN_VALUE, Integer.MIN_VALUE};
		for (BlockPos p : contraption.getBlocks().keySet()) {
			lo[0] = Math.min(lo[0], p.getX());
			lo[1] = Math.min(lo[1], p.getY());
			lo[2] = Math.min(lo[2], p.getZ());
			hi[0] = Math.max(hi[0], p.getX());
			hi[1] = Math.max(hi[1], p.getY());
			hi[2] = Math.max(hi[2], p.getZ());
		}
		Vec3 a = part.getAnchorVec();
		int[] b = CraneRigLightMath.box(lo, hi, part.rotation(), new double[] {a.x, a.y, a.z},
				AllConfigs.client().maxContraptionLightVolume.get());
		return GridAlignedBB.from(new AABB(b[0], b[1], b[2], b[3], b[4], b[5]));
	}

	/**
	 * As NonStationaryLighter, without its volume early-out (the box is kept under the limit above): the grown box is
	 * compared with the new one at Create's tolerance of 2 (RIG-7 review 1) and moved only when it changed.
	 */
	@Override
	public boolean tickLightListener() {
		GridAlignedBB next = getContraptionBounds();
		if (next == null || bounds.sameAs(next, 2)) {
			return false;
		}
		bounds.assign(next);
		growBoundsForEdgeData(bounds);
		lightVolume.move(bounds);
		return true;
	}
}
