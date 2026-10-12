package com.yourname.radaraddon.navalfc;

import com.yourname.radaraddon.vs2.VS2ReflectionHelper;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;

/**
 * 射击计算机<strong>正在执行</strong>的任务占用的弹芯：火控雷达清单里隐藏。
 * 挖掉计算机、只剩草稿任务、或仅选中该弹组，都不再藏。
 * 必须顶层类，禁止挂到 Screen / EventBus。
 */
public final class OrdinanceCicClaim {

	private OrdinanceCicClaim() {}

	public static boolean claimed(ServerLevel sl, BlockPos core) {
		if (sl == null || core == null || BlockPos.ZERO.equals(core)) {
			return false;
		}
		if (!VS2ReflectionHelper.isLiveMinecraftLevel(sl)) {
			return false;
		}
		Object ship = VS2ReflectionHelper.getShipManagingPos(sl, core);
		long sid = ship != null ? VS2ReflectionHelper.getShipId(ship) : 0L;
		if (sid == 0L) {
			return false;
		}
		if (!NavalFcSlewBridge.hasLiveConsole(sl, sid)) {
			return false;
		}
		NavalFcBoard board = NavalFcSavedData.get(sl).board(sid);
		if (board == null || board.missions.isEmpty()) {
			return false;
		}
		for (NavalFcMission m : board.missions) {
			if (m.status != NavalFcMission.ACTIVE) {
				continue;
			}
			if (m.usesBank(core)) {
				return true;
			}
		}
		return false;
	}
}
