package com.yourname.radaraddon.bread.cannon;

import com.yourname.radaraddon.bread.block.entity.CountermeasurelauncherBlockEntity;
import com.yourname.radaraddon.vs2.VS2ReflectionHelper;
import com.yourname.radaraddon.world.ExistingBlockEntities;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.entity.BlockEntity;

import java.util.ArrayList;
import java.util.List;

/**
 * ESM/AI ESM 自动模式：打本舰（或近处）热诱弹发射器，不再由 ESM 自己喷实体。
 */
public final class ShipDecoyControl {

	private ShipDecoyControl() {}

	public static int ammoOnShip(ServerLevel sl, BlockPos esmPos) {
		int n = 0;
		for (BlockPos p : launchers(sl, esmPos)) {
			BlockEntity be = ExistingBlockEntities.get(sl, p);
			if (be instanceof CountermeasurelauncherBlockEntity cm) {
				n += cm.getAmmo();
			}
		}
		return n;
	}

	/** 打一发有弹的发射器；红石不是必须（ESM 当控制器）。 */
	public static boolean fireOne(ServerLevel sl, BlockPos esmPos) {
		if (sl == null || esmPos == null) {
			return false;
		}
		for (BlockPos p : launchers(sl, esmPos)) {
			if (CountermeasureLauncherOps.tryFireCommanded(sl, p)) {
				return true;
			}
		}
		return false;
	}

	public static List<BlockPos> launchers(ServerLevel sl, BlockPos esmPos) {
		List<BlockPos> out = new ArrayList<>();
		if (sl == null || esmPos == null) {
			return out;
		}
		long shipId = 0L;
		if (VS2ReflectionHelper.isVS2Present()) {
			Object ship = VS2ReflectionHelper.getShipManagingPos(sl, esmPos);
			if (ship != null) {
				shipId = VS2ReflectionHelper.getShipId(ship);
			}
		}
		for (BlockPos p : CountermeasurelauncherBlockEntity.indexed(sl)) {
			if (!sl.isLoaded(p)) {
				continue;
			}
			if (shipId != 0L) {
				Object at = VS2ReflectionHelper.getShipManagingPos(sl, p);
				if (at == null || VS2ReflectionHelper.getShipId(at) != shipId) {
					continue;
				}
			} else if (p.distSqr(esmPos) > 32 * 32) {
				continue;
			}
			out.add(p);
		}
		return out;
	}
}
