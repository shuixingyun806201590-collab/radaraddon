package com.yourname.radaraddon.wingman;

import com.yourname.radaraddon.block.entity.LaserTargetingPodBlockEntity;
import com.yourname.radaraddon.network.NetworkGuards;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.block.entity.BlockEntity;
import org.jetbrains.annotations.Nullable;

import java.util.UUID;

/**
 * 光电包：世界吊舱或僚机组装件内吊舱。认站距离，不要求靠近天上的方块。
 */
public final class WingmanLaserBridge {

	private WingmanLaserBridge() {}

	@Nullable
	public static LaserTargetingPodBlockEntity require(ServerPlayer player, BlockPos pos) {
		LaserTargetingPodBlockEntity pod = resolve(player, pos);
		if (pod == null || !allow(player, pos, pod)) return null;
		return pod;
	}

	@Nullable
	public static LaserTargetingPodBlockEntity resolve(ServerPlayer player, BlockPos pos) {
		if (player == null || pos == null || !(player.level() instanceof ServerLevel sl)) return null;
		BlockEntity world = sl.getBlockEntity(pos);
		if (world instanceof LaserTargetingPodBlockEntity pod) return pod;
		if (world instanceof DroneStationBlockEntity || WingmanOps.isStationBlock(sl, pos)) {
			LoyalWingmanEntity wm = DroneStationIndex.findWingman(sl, pos);
			BlockPos local = WingmanPilotIndex.localPodOf(player.getUUID());
			if (wm != null && local != null) return podOn(wm, local);
			if (wm != null) {
				BlockPos first = wm.firstLocalPod();
				return first != null ? podOn(wm, first) : null;
			}
		}
		UUID wmId = WingmanPilotIndex.wingmanOf(player.getUUID());
		if (wmId != null) {
			var e = sl.getEntity(wmId);
			if (e instanceof LoyalWingmanEntity wm) {
				BlockPos local = WingmanPilotIndex.localPodOf(player.getUUID());
				if (local == null) local = wm.firstLocalPod();
				return local != null ? podOn(wm, local) : null;
			}
		}
		return null;
	}

	@Nullable
	public static LaserTargetingPodBlockEntity podOn(LoyalWingmanEntity wm, BlockPos local) {
		if (wm == null || local == null || wm.getContraption() == null) return null;
		BlockEntity be = wm.getContraption().presentBlockEntities.get(local);
		return be instanceof LaserTargetingPodBlockEntity pod ? pod : null;
	}

	public static boolean allow(ServerPlayer player, BlockPos pktPos, LaserTargetingPodBlockEntity pod) {
		if (player == null || pod == null || pktPos == null) return false;
		boolean stationPkt = WingmanOps.isStationBlock(player.level(), pktPos);
		BlockPos station = WingmanPilotIndex.stationOf(player.getUUID());
		if (stationPkt || (station != null && station.equals(pktPos))) {
			BlockPos near = stationPkt ? pktPos : station;
			return NetworkGuards.requireNearBlock(player, near, NetworkGuards.DEFAULT_BLOCK_RANGE)
					&& (pod.getUser() == null || player.getUUID().equals(pod.getUser()));
		}
		return player.getUUID().equals(pod.getUser())
				&& NetworkGuards.requireNearBlock(player, pktPos, LaserTargetingPodBlockEntity.MAX_USE_DIST_SAME_SHIP);
	}

	public static void clearUser(ServerPlayer player, BlockPos pos) {
		LaserTargetingPodBlockEntity pod = resolve(player, pos);
		if (pod != null && player.getUUID().equals(pod.getUser())) {
			pod.setUser(null);
		}
		WingmanPilotIndex.exitEo(player.getUUID());
	}
}
