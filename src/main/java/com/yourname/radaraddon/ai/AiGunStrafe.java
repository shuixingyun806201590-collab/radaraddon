package com.yourname.radaraddon.ai;

import com.yourname.radaraddon.ew.EwPodIndex;
import com.yourname.radaraddon.ew.GroundEwIndex;
import com.yourname.radaraddon.rcws.RcwsMountPose;
import com.yourname.radaraddon.rcws.RcwsStationBlockEntity;
import com.yourname.radaraddon.world.ExistingBlockEntities;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.Mth;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import java.util.function.Consumer;

/**
 * 本船机炮吊舱和重机炮站。炮口自己看目标，飞机不冲船体。
 * 顶层类，扫描只用已有方块实体。
 */
public final class AiGunStrafe implements Consumer<BlockEntity> {

	private final ServerLevel level;
	private final Vec3 target;

	private AiGunStrafe(ServerLevel level, Vec3 target) {
		this.level = level;
		this.target = target;
	}

	public static void fire(ServerLevel sl, AABB yard, Vec3 target) {
		if (sl == null || yard == null || target == null) return;
		ExistingBlockEntities.forEachBox(sl,
				Mth.floor(yard.minX), Mth.floor(yard.minY), Mth.floor(yard.minZ),
				Mth.floor(yard.maxX), Mth.floor(yard.maxY), Mth.floor(yard.maxZ),
				new AiGunStrafe(sl, target));
	}

	public static boolean missilesBlind(ServerLevel sl, Vec3 own, long myId, long targetShipId) {
		if (sl == null || own == null || myId == 0L) return false;
		if (GroundEwIndex.isAirJammed(sl, own, myId)) return true;
		return targetShipId != 0L && EwPodIndex.hasPowered(sl, targetShipId);
	}

	@Override
	public void accept(BlockEntity be) {
		if (!(be instanceof RcwsStationBlockEntity station)) return;
		if (!station.heavy()) return;
		Vec3 from = station.worldMuzzle();
		if (from == null) return;
		if (Math.abs(from.x) > 1_000_000.0 || Math.abs(from.z) > 1_000_000.0) return;
		double dx = target.x - from.x;
		double dy = target.y - from.y;
		double dz = target.z - from.z;
		double horiz = Math.hypot(dx, dz);
		if (horiz > 110.0 || horiz < 1.0) return;
		Vec3 local = RcwsMountPose.localDir(level, be.getBlockPos(), new Vec3(dx, dy, dz));
		if (local == null) return;
		float yaw = (float) (Mth.atan2(-local.x, local.z) * Mth.RAD_TO_DEG);
		float pitch = (float) (Mth.atan2(-local.y, Math.hypot(local.x, local.z)) * Mth.RAD_TO_DEG);
		if (pitch < station.pitchFloor()) pitch = station.pitchFloor();
		if (pitch > station.pitchCeil()) pitch = station.pitchCeil();
		station.aim(yaw, pitch);
		station.fireGun(level, null);
	}
}
