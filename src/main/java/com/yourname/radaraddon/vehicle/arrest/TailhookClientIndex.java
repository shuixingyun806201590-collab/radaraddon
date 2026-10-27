package com.yourname.radaraddon.vehicle.arrest;

import java.util.Collections;
import java.util.Set;
import java.util.WeakHashMap;
import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;

/**
 * 客户端已加载的尾钩（顶层类，只在客户端主线程用）：机载雷达 HUD 找本机尾钩（和雷达控制台同一艘船的尾钩必在
 * {@link #SAME_SHIP_RANGE} 格内，别的船离得远——船坞分区），菲涅尔透镜找"你飞机的尾钩"。弱引用，方块实体卸载自动掉。
 */
public final class TailhookClientIndex {
	private static final double SAME_SHIP_RANGE = 128.0;
	private static final Set<TailhookBlockEntity> HOOKS = Collections.newSetFromMap(new WeakHashMap<>());

	private TailhookClientIndex() {}

	static void add(TailhookBlockEntity be) { HOOKS.add(be); }

	static void remove(TailhookBlockEntity be) { HOOKS.remove(be); }

	/** 雷达控制台（船坞坐标）所在飞机的尾钩；没有返回 null。 */
	@Nullable
	public static TailhookBlockEntity forRadar(Level level, BlockPos radarPos) {
		if (level == null || radarPos == null) return null;
		TailhookBlockEntity best = null;
		double bestD = SAME_SHIP_RANGE * SAME_SHIP_RANGE;
		for (TailhookBlockEntity be : HOOKS) {
			if (be.isRemoved() || be.getLevel() != level) continue;
			double d = be.getBlockPos().distSqr(radarPos);
			if (d <= bestD) {
				bestD = d;
				best = be;
			}
		}
		return best;
	}

	/** 离世界坐标 worldPos 最近（range 内）的尾钩：尾钩在船上按 VS 渲染变换换到世界比（坐在飞机里的玩家找自己的尾钩）。 */
	@Nullable
	public static TailhookBlockEntity nearestWorld(Level level, Vec3 worldPos, double range) {
		if (level == null || worldPos == null) return null;
		TailhookBlockEntity best = null;
		double bestD = range * range;
		for (TailhookBlockEntity be : HOOKS) {
			if (be.isRemoved() || be.getLevel() != level) continue;
			Vec3 c = Vec3.atCenterOf(be.getBlockPos());
			Object ship = com.yourname.radaraddon.vs2.VsPhysics.shipAt(level, be.getBlockPos());
			if (ship != null) {
				Vec3 w = com.yourname.radaraddon.vs2.VsPhysics.pointToWorld(ship, c, true);
				if (w == null) continue;
				c = w;
			}
			double d = c.distanceToSqr(worldPos);
			if (d <= bestD) {
				bestD = d;
				best = be;
			}
		}
		return best;
	}
}
