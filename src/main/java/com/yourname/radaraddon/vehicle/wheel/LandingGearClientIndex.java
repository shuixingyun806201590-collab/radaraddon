package com.yourname.radaraddon.vehicle.wheel;

import java.util.Collections;
import java.util.Set;
import java.util.WeakHashMap;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;

/**
 * 客户端已加载的可收放起落架（只在客户端线程用；弱引用，方块卸载自动消失）。顶层类，无客户端专有类型。
 * 机载雷达 HUD 的起落架钮/按键据此显示本机起落架状态：VS 船的方块都在各自船坞区里，
 * 和雷达控制台同一艘船的起落架必在 {@link #SAME_SHIP_RANGE} 格内，别的船离得远（船坞分区）。
 */
public final class LandingGearClientIndex {
	public static final int NONE = 0, DOWN = 1, UP = 2, MOVING_DOWN = 3, MOVING_UP = 4;
	private static final double SAME_SHIP_RANGE = 128.0;
	private static final Set<WheelBlockEntityBase> GEARS = Collections.newSetFromMap(new WeakHashMap<>());

	private LandingGearClientIndex() {}

	static void add(WheelBlockEntityBase be) { GEARS.add(be); }

	static void remove(WheelBlockEntityBase be) { GEARS.remove(be); }

	/** 雷达控制台所在飞机的起落架总状态：NONE 没有可收放起落架；DOWN/UP 全部放好/收好；否则按手柄方向算"正在放/收"。 */
	public static int state(Level level, BlockPos radarPos) {
		if (level == null || radarPos == null) return NONE;
		int n = 0, down = 0, up = 0, wantDown = 0;
		for (WheelBlockEntityBase be : GEARS) {
			if (be.isRemoved() || be.getLevel() != level || !be.kind().retractable) continue;
			if (be.getBlockPos().distSqr(radarPos) > SAME_SHIP_RANGE * SAME_SHIP_RANGE) continue;
			n++;
			if (be.renderGear() >= 1.0 && be.leverDown()) down++;
			if (be.renderGear() <= 0.0 && be.renderDoor() <= 0.0) up++;
			if (be.leverDown()) wantDown++;
		}
		if (n == 0) return NONE;
		if (down == n) return DOWN;
		if (up == n) return UP;
		return wantDown * 2 >= n ? MOVING_DOWN : MOVING_UP;
	}

	/** EM-1 P2：雷达控制台所在飞机的前起落架是否挂在弹射器上（弹射杆放下）。 */
	public static boolean catapultHooked(Level level, BlockPos radarPos) {
		if (level == null || radarPos == null) return false;
		for (WheelBlockEntityBase be : GEARS) {
			if (be.isRemoved() || be.getLevel() != level || be.kind() != WheelKind.NOSE_GEAR) continue;
			if (be.getBlockPos().distSqr(radarPos) > SAME_SHIP_RANGE * SAME_SHIP_RANGE) continue;
			if (be.renderLaunchBar(1f) > 0.5) return true;
		}
		return false;
	}
}
