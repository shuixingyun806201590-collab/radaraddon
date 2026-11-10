package com.yourname.radaraddon.rappel;

import com.yourname.radaraddon.crane.CraneRopeClimb;
import com.yourname.radaraddon.crane.CraneRopeClimbMath;
import com.yourname.radaraddon.crane.CraneRopeSeg;
import com.yourname.radaraddon.vs2.VS2ReflectionHelper;
import com.yourname.radaraddon.vs2.VsPhysics;
import com.yourname.radaraddon.vs2.WorldShipRayClip;
import com.yourname.radaraddon.vs2.WorldShipRayHit;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.DistExecutor;

import javax.annotation.Nullable;

/**
 * RP-1: the rope of one rappel anchor, worked out the same way on both sides every tick (no saved state, no packets: the
 * deployed flag is the block state). Its top is under the anchor's bottom face, in the world (through the anchor's ship
 * when it has one, simulation transform - as the crane ropes); it hangs straight down to the first ground / deck under it
 * ({@link WorldShipRayClip}: terrain and every ship, its own too - an anchor placed over its own floor gets a short rope),
 * re-cast every {@link RappelMath#RECAST_TICKS} or when it moved. While it has a rope it is a climbable rope
 * ({@link CraneRopeClimb#trackRappel}); on the client the local player holding it is carried with it (RappelClient).
 * Top-level class.
 */
public class RappelAnchorBlockEntity extends BlockEntity {

	private double length;
	private int recast;
	@Nullable
	private Vec3 top;
	private double heading;

	public RappelAnchorBlockEntity(BlockPos pos, BlockState state) {
		super(RappelRegistry.ANCHOR_BE.get(), pos, state);
	}

	public static void tick(Level level, BlockPos pos, BlockState state, RappelAnchorBlockEntity be) {
		be.tick(level, state);
	}

	private void tick(Level level, BlockState state) {
		if (!VS2ReflectionHelper.isLiveMinecraftLevel(level) || !state.getValue(RappelAnchorBlock.DEPLOYED)) {
			length = 0.0;
			top = null;
			return;
		}
		Object ship = VsPhysics.shipAt(level, worldPosition);
		Vec3 local = new Vec3(worldPosition.getX() + 0.5, worldPosition.getY() - RappelMath.START_DOWN, worldPosition.getZ() + 0.5);
		Vec3 t = ship == null ? local : VsPhysics.pointToWorld(ship, local, false);
		if (t == null) {
			length = 0.0;
			top = null;
			return;
		}
		if (--recast <= 0 || top == null || t.distanceToSqr(top) > 0.25) {
			recast = RappelMath.RECAST_TICKS;
			length = RappelMath.length(cast(level, t));
		}
		top = t;
		Vec3 x = ship == null ? null : VsPhysics.directionToWorld(ship, new Vec3(1.0, 0.0, 0.0), false);
		heading = x == null ? 0.0 : CraneRopeClimbMath.yawOf(x.x, x.z);
		if (length > 0.0) {
			CraneRopeClimb.trackRappel(this);
			if (level.isClientSide()) {
				DistExecutor.unsafeRunWhenOn(Dist.CLIENT, () -> () -> com.yourname.radaraddon.client.RappelClient.posed(this));
			}
		}
	}

	/** Distance down from {@code from} to the first ground / deck within the longest rope (NaN: none). */
	private static double cast(Level level, Vec3 from) {
		WorldShipRayHit hit = WorldShipRayClip.clip(level, from, from.add(0.0, -RappelMath.MAX_LENGTH, 0.0), -1L);
		return hit == null || hit.miss() ? Double.NaN : from.y - hit.location().y;
	}

	/** This tick's rope as a climbable segment (world), or null (stowed, nothing under it, no level). */
	@Nullable
	public CraneRopeSeg seg() {
		Vec3 t = top;
		if (t == null || length <= 0.0 || isRemoved()) {
			return null;
		}
		return new CraneRopeSeg(worldPosition.asLong(), CraneRopeSeg.RAPPEL_ROW, -1, t, t.add(0.0, -length, 0.0), heading);
	}

	/** The rope's length this tick (0: none). */
	public double length() {
		return length;
	}

	/** The rope hangs far under the block: never culled by the block's own box. */
	@Override
	public AABB getRenderBoundingBox() {
		return INFINITE_EXTENT_AABB;
	}
}
