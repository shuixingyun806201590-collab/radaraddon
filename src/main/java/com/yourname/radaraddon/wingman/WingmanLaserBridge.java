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
		BlockEntity world = sl.hasChunkAt(pos) ? sl.getExistingBlockEntity(pos) : null;
		if (world instanceof LaserTargetingPodBlockEntity pod) return pod;
        return com.yourname.radaraddon.eo.EoWingmanStations.resolve(player,pos);
	}

	@Nullable
	public static LaserTargetingPodBlockEntity podOn(LoyalWingmanEntity wm, BlockPos local) {
        return com.yourname.radaraddon.eo.EoWingmanStations.podOn(wm,local);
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
