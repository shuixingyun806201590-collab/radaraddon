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

    private final boolean shipSpace;
    private long sampledAt = Long.MIN_VALUE;
    private int lastLight = -1;
    private BlockPos lastSample;

    public CranePartLighter(CranePartContraption contraption) {
        super(contraption);
        shipSpace = onShip(contraption);
        if (shipSpace) sampleWorld(true);
    }

    private void sampleWorld(boolean overwritten) {
        var entity = contraption.entity;
        if (entity == null || entity.isRemoved()) return;
        var level = entity.level();
        Vec3 center = entity.getAnchorVec().add(.5, .5, .5);
        var ship = com.yourname.radaraddon.vs2.VsPhysics.shipAt(level, BlockPos.containing(center));
        Vec3 point = ship == null ? null : com.yourname.radaraddon.vs2.VsPhysics.pointToWorld(ship, center, true);
        long now = level.getGameTime();
        if (point != null) {
            BlockPos at = BlockPos.containing(point).above();
            if (!overwritten && at.equals(lastSample) && now - sampledAt < 5) return;
            if (level.hasChunkAt(at)) {
                lastSample = at;
                sampledAt = now;
                int block = level.getBrightness(net.minecraft.world.level.LightLayer.BLOCK, at);
                int sky = level.getBrightness(net.minecraft.world.level.LightLayer.SKY, at);
                int light = block | (sky << 4);
                if (!overwritten && light == lastLight) return;
                lastLight = light;
            }
        }
        // Raw sky light is shaded once by the world's light map, including night and rain.
        if (lastLight < 0) lastLight = level.dimensionType().hasSkyLight() ? 0xf0 : 0;
        com.yourname.radaraddon.client.FlwLightVolumeFlat.fill(lightVolume, lastLight & 15, lastLight >>> 4);
    }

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
		if (shipSpace) sampleWorld(true);
	}

	@Override
	public void onLightPacket(int chunkX, int chunkZ) {
		super.onLightPacket(chunkX, chunkZ);
		if (shipSpace) sampleWorld(true);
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
            if (shipSpace) sampleWorld(false);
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
		if (shipSpace) sampleWorld(true);
		return true;
	}
}
