package com.yourname.radaraddon.vs2;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;

import javax.annotation.Nullable;

/** 射线落点。独立顶层 record，禁止塞回 {@link WorldShipRayClip}。 */
public record WorldShipRayHit(Vec3 location, WorldShipRayKind kind, long shipId, @Nullable BlockPos blockPos) {

	public boolean miss() {
		return kind == WorldShipRayKind.MISS;
	}

	public BlockHitResult toBlockHit() {
		if (kind == WorldShipRayKind.MISS) {
			Vec3 d = location;
			return BlockHitResult.miss(d, Direction.DOWN, BlockPos.containing(d));
		}
		BlockPos bp = blockPos != null ? blockPos : BlockPos.containing(location);
		return new BlockHitResult(location, Direction.UP, bp, false);
	}
}
