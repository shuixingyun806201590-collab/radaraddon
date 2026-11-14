package com.yourname.radaraddon.transition.rail;

import com.jozufozu.flywheel.util.box.GridAlignedBB;
import com.simibubi.create.content.contraptions.AbstractContraptionEntity;
import com.simibubi.create.content.contraptions.render.NonStationaryLighter;
import com.simibubi.create.infrastructure.config.AllConfigs;
import com.yourname.radaraddon.crane.rig.CraneRigLightMath;
import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/**
 * CVBG-RAIL-1: the light volume of a rail carriage, following it in its current pose - the same rules as
 * CranePartLighter (RIG-7, RIG-S1): the cells its blocks cover under half of Create's light volume limit, clamped to
 * the chunks this client has. Built only by the client renderer (RailCarriageContraption.makeLighter). Top-level class.
 */
public final class RailCarriageLighter extends NonStationaryLighter<RailCarriageContraption> {

	static final int EDGE = 2;

	public RailCarriageLighter(RailCarriageContraption contraption) {
		super(contraption);
	}

	@Override
	public GridAlignedBB getContraptionBounds() {
		AbstractContraptionEntity e = contraption.entity;
		if (!(e instanceof RailCarriageEntity car) || contraption.getBlocks() == null || contraption.getBlocks().isEmpty()) {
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
		Vec3 a = car.getAnchorVec();
		int[] b = CraneRigLightMath.box(lo, hi, car.rotation(), new double[] {a.x, a.y, a.z},
				AllConfigs.client().maxContraptionLightVolume.get());
		net.minecraft.world.level.Level lv = car.level();
		BlockPos base = BlockPos.containing(a.x + 0.5, a.y + 0.5, a.z + 0.5);
		if (lv != null) {
			b = CraneRigLightMath.clampToLoaded(b, EDGE, lv::hasChunk, new int[] {base.getX(), base.getY(), base.getZ()});
		}
		return GridAlignedBB.from(new AABB(b[0], b[1], b[2], b[3], b[4], b[5]));
	}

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
