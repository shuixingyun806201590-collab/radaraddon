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

	/** What Create's growBoundsForEdgeData grows the box by before the volume reads light (Create 0.5.1: grow(2)). */
	static final int EDGE = 2;

	/**
	 * SH-1 (user 11-18: the walker's legs dark in patches while it turned): the part is on a VS ship, whose shader lookup
	 * of the volume is right only while the ship is not turned - its volume is kept one light all through
	 * (FlwLightVolumeFlat) after every fill: here, each move, each light update.
	 */
	private final boolean flat;

	public CranePartLighter(CranePartContraption contraption) {
		super(contraption);
		flat = onShip(contraption);
		if (flat) {
			com.yourname.radaraddon.client.FlwLightVolumeFlat.flatten(lightVolume);
		}
	}

	/** The part's pivot cell in a VS shipyard chunk (false without VS). */
	private static boolean onShip(CranePartContraption contraption) {
		AbstractContraptionEntity e = contraption.entity;
		net.minecraft.world.level.Level lv = e == null ? null : e.level();
		if (lv == null) {
			return false;
		}
		Vec3 a = e instanceof CranePartEntity part ? part.getAnchorVec() : e.position();
		BlockPos p = BlockPos.containing(a.x + 0.5, a.y + 0.5, a.z + 0.5);
		return com.yourname.radaraddon.vs2.VS2ReflectionHelper.isOfficialShipyardChunk(lv, p.getX() >> 4, p.getZ() >> 4);
	}

	@Override
	public void onLightUpdate(net.minecraft.world.level.LightLayer type, com.jozufozu.flywheel.util.box.ImmutableBox changed) {
		super.onLightUpdate(type, changed);
		if (flat) {
			com.yourname.radaraddon.client.FlwLightVolumeFlat.flatten(lightVolume);
		}
	}

	@Override
	public void onLightPacket(int chunkX, int chunkZ) {
		super.onLightPacket(chunkX, chunkZ);
		if (flat) {
			com.yourname.radaraddon.client.FlwLightVolumeFlat.flatten(lightVolume);
		}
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
		// RIG-S1 (user 11-06: black patches on a crane on a VS ship): only where this client has chunks, also after the
		// grow(2) below - past the hull there is no light at all; a part entirely out there is lit like the base
		net.minecraft.world.level.Level lv = part.level();
		BlockPos base = part.owner() != null ? part.owner().above() : BlockPos.containing(a.x + 0.5, a.y + 0.5, a.z + 0.5);
		if (lv != null) {
			b = CraneRigLightMath.clampToLoaded(b, EDGE, lv::hasChunk, new int[] {base.getX(), base.getY(), base.getZ()});
		}
		return GridAlignedBB.from(new AABB(b[0], b[1], b[2], b[3], b[4], b[5]));
	}

	/**
	 * As NonStationaryLighter, without its volume early-out (the box is kept under the limit above): the grown box is
	 * compared with the new one at Create's tolerance of 2 (RIG-7 review 1) and moved only when it changed. This box
	 * changes size with the pose (and the loaded-chunk cut), which Flywheel's volume cannot follow by itself: the move is
	 * wrapped in FlwLightVolumeMove, which re-allocates the texture when the size changed (LIMB-1 real-game run: parts
	 * went black with a GL_INVALID_VALUE every frame).
	 */
	@Override
	public boolean tickLightListener() {
		GridAlignedBB next = getContraptionBounds();
		if (next == null || bounds.sameAs(next, 2)) {
			return false;
		}
		bounds.assign(next);
		growBoundsForEdgeData(bounds);
		int[] was = com.yourname.radaraddon.client.FlwLightVolumeMove.bind(lightVolume);
		try {
			lightVolume.move(bounds);
			com.yourname.radaraddon.client.FlwLightVolumeMove.fit(lightVolume, was);
		} finally {
			com.yourname.radaraddon.client.FlwLightVolumeMove.unbind(lightVolume, was);
		}
		if (flat) {
			com.yourname.radaraddon.client.FlwLightVolumeFlat.flatten(lightVolume);
		}
		return true;
	}
}
