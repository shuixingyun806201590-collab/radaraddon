package com.yourname.radaraddon.ai.ground.core;

import com.yourname.radaraddon.vs2.VsPhysics;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;

/**
 * 地面 AI 核心在哪（GV-1，同 SH-2 {@code ShipCores}）：方块实体加载时报到、拆掉 / 卸载时注销；{@link #nearest} 给调试指令找最近的车。
 * 服务端线程。顶层类；{@link GroundCoreSpot} 是它的顶层数据类。
 */
public final class GroundCores {
	private static final List<GroundCoreSpot> SPOTS = new ArrayList<>();

	private GroundCores() {
	}

	static void loaded(Level level, BlockPos pos) {
		for (GroundCoreSpot s : SPOTS) if (s.level == level && s.pos.equals(pos)) return;
		SPOTS.add(new GroundCoreSpot(level, pos.immutable()));
	}

	static void removed(Level level, BlockPos pos) {
		for (Iterator<GroundCoreSpot> it = SPOTS.iterator(); it.hasNext(); ) {
			GroundCoreSpot s = it.next();
			if (s.level == level && s.pos.equals(pos)) it.remove();
		}
	}

	/** 本维度离 {@code from} 最近、装在 VS 船上的核心：{船 id, 船坞 x, y, z, 世界距离}；没有 = null。 */
	@Nullable
	public static double[] nearest(Level level, Vec3 from) {
		double[] best = null;
		for (GroundCoreSpot s : SPOTS) {
			if (s.level != level || !(level.getBlockState(s.pos).getBlock() instanceof GroundCoreBlock)) continue;
			Object ship = VsPhysics.shipAt(level, s.pos);
			long sid = VsPhysics.shipId(ship);
			if (sid <= 0) continue;
			Vec3 w = VsPhysics.pointToWorld(ship, Vec3.atCenterOf(s.pos), false);
			if (w == null) continue;
			double d = w.distanceTo(from);
			if (best == null || d < best[4]) best = new double[]{sid, s.pos.getX(), s.pos.getY(), s.pos.getZ(), d};
		}
		return best;
	}

	public static int count() {
		return SPOTS.size();
	}

	public static void clear() {
		SPOTS.clear();
	}
}
