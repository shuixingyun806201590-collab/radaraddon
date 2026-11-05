package com.yourname.radaraddon.vehicle.wheel;

import java.util.concurrent.ConcurrentHashMap;

/**
 * TR-6 H 端轮打掉以后那一头的履带（纯 Java，顶层类；仿真 / 渲染 / 物理接地外形同一份）：诱导轮（车头格）/ 主动轮（车尾格）掉在地上
 * （{@link ThrownWheelEntity}），环带不再绕那只轮子——那头的端轮圆换成一个贴地的<b>松垂折回圆</b>：履带上段从端格接地圆顶斜着垂到地上，
 * 下段贴地往排外伸，两段在地上折回（中心线半径 {@link #foldRho}）。折回圆离端格格中心 {@link #reach} px：按静载环长与原来绕端轮时
 * 同长取（块数不变、节距不挤），夹在 [{@link #REACH_MIN}, {@link #REACH_MAX}]。
 * <p>
 * 物理接地外形（{@link #shoe}）用同一个折回圆（外表面半径 = ρ + 半个板厚，底与接地圆同高）：画出来的履带与物理接地同形，下段不穿地
 * （同 TR-5 的 drawPen 门）。负重轮 / 中间格不变；单独一格 → 原式（主动轮没了整圈没东西绕，交给标志处理）。
 * 预览没有这一份 JS：演示用仿真帧里 Java 摆好的板。
 */
public final class TrackSlackEnd {
	/** 折回圆离端格格中心 px 的上限：最多出格一格（1.5 格）。下限见 {@link #reachMin}。 */
	public static final double REACH_MAX = 24.0;
	/** 求 {@link #reach} 用的参考排：3 格、另一头端轮默认位置、各格减震 0。 */
	private static final int REF_CELLS = 3;
	private static final ConcurrentHashMap<Integer, Double> REACH = new ConcurrentHashMap<>();

	private TrackSlackEnd() {}

	/** 折回圆履带中心线半径 px：接地圆的一半（轻 3 / 重 4.25），履带在地上折回的最小弯。 */
	public static double foldRho(WheelKind kind) {
		return TrackPose.contactR(kind) * 0.5;
	}

	/** 折回圆心比端格轮心低多少 px（底与接地圆同高 = 压在地面上）。 */
	public static double foldDrop(WheelKind kind) {
		return TrackPose.contactR(kind) - foldRho(kind);
	}

	/**
	 * 折回圆离端格格中心往排外的下限 px：= 圆心低下去的量 + 1，折回圆前沿至少露出端格负重轮 / 接地圆 1 px（再往里就整个缩进那个圆里，
	 * 环带退化——端轮挪开后端格画负重轮的外形最容易碰上）。
	 */
	public static double reachMin(WheelKind kind) {
		return foldDrop(kind) + 1.0;
	}

	/**
	 * 折回圆离端格格中心往排外 px（车头格往前、车尾格往后）：参考排静载环长与原来绕端轮（含扳手 dy / dz）时一样长；够不着 / 太短夹到范围。
	 * 按 (种类, 哪头, dy, dz) 记住（只算一次，二分 40 步）。TU-1 A 负重轮下移时 dy 是环带系里的（{@link TrackPose#loopDy}）；下移很大时缺端轮那头
	 * 够不着同长（夹在 {@link #REACH_MAX}），松垂那截板挤在一起。
	 */
	public static double reach(WheelKind kind, boolean front, int dy, int dz) {
		// TU-1 A dy = 环带系里的端轮 dy（扳手 dy + 负重轮下移，TrackPose.loopDy）：夹在扳手范围 + 下移上限；扳手范围内与原来同值
		int y = TrackPose.clampLoopDy(dy), z = TrackPose.clampDz(dz);
		int ny = TrackPose.END_DY_MAX + TrackPose.DROP_MAX - TrackPose.END_DY_MIN + 1, nz = TrackPose.END_DZ_MAX - TrackPose.END_DZ_MIN + 1;
		int key = ((kind.ordinal() * 2 + (front ? 1 : 0)) * ny + (y - TrackPose.END_DY_MIN)) * nz + (z - TrackPose.END_DZ_MIN);
		Double v = REACH.get(key);
		if (v != null) return v;
		double d = solveReach(kind, front, y, z);
		REACH.put(key, d);
		return d;
	}

	private static double solveReach(WheelKind kind, boolean front, int dy, int dz) {
		double[] us = new double[REF_CELLS];
		int dyF = front ? dy : 0, dzF = front ? dz : 0, dyR = front ? 0 : dy, dzR = front ? 0 : dz;
		double want = TrackLoop.of(kind, us, dyF, dzF, dyR, dzR).length;
		double lo = reachMin(kind), hi = REACH_MAX;
		if (slackLength(kind, us, dyF, dzF, dyR, dzR, front, hi) <= want) return hi;
		if (slackLength(kind, us, dyF, dzF, dyR, dzR, front, lo) >= want) return lo;
		for (int it = 0; it < 40; it++) {
			double mid = (lo + hi) / 2.0;
			if (slackLength(kind, us, dyF, dzF, dyR, dzR, front, mid) < want) lo = mid;
			else hi = mid;
		}
		return (lo + hi) / 2.0;
	}

	private static double slackLength(WheelKind kind, double[] us, int dyF, int dzF, int dyR, int dzR, boolean front, double d) {
		TrackLoop lp = TrackLoop.slack(kind, us, dyF, dzF, dyR, dzR, 0.0, 0.0, null, front ? d : Double.NaN, front ? Double.NaN : d);
		return lp == null ? 0.0 : lp.length;
	}

	/**
	 * 端格物理接地外形（{@link TrackPose#shoe} 同格式：{前后 s, 上下 y, 半径 r} × k，m，相对本格轮心，按 s 从后到前），端轮那个圆换成
	 * 折回圆；中间格 / 单独一格照原式。
	 */
	public static double[] shoe(WheelKind kind, int type, int dy, int dz) {
		if (type != TrackPose.FRONT_END && type != TrackPose.REAR_END) return TrackPose.shoe(kind, type, dy, dz);
		boolean front = type == TrackPose.FRONT_END;
		double r = kind.radius, l = TrackPose.FLAT_HALF / 16.0, rho = foldRho(kind);
		double s = (front ? 1.0 : -1.0) * reach(kind, front, dy, dz) / 16.0, y = -foldDrop(kind) / 16.0;
		double rf = (rho + TrackPose.beltPx(kind) / 2.0) / 16.0;
		boolean road = TrackPose.endRoad(kind, front, dy, dz);
		if (front) return road ? new double[]{-l, 0.0, r, 0.0, 0.0, r, s, y, rf} : new double[]{-l, 0.0, r, s, y, rf};
		return road ? new double[]{s, y, rf, 0.0, 0.0, r, l, 0.0, r} : new double[]{s, y, rf, l, 0.0, r};
	}

	/** 与 {@link #shoe} 一一对应的最大压缩（{@link TrackPose#shoeCaps} 口径）：折回圆贴地、同接地圆按负重轮上限。 */
	public static double[] shoeCaps(WheelKind kind, int type, int dy, int dz, boolean skirt) {
		if (type != TrackPose.FRONT_END && type != TrackPose.REAR_END) return TrackPose.shoeCaps(kind, type, dy, dz, skirt);
		double road = kind.sag * kind.travel + TrackPose.suspMax(kind) / 16.0;
		return TrackPose.endRoad(kind, type == TrackPose.FRONT_END, dy, dz) ? new double[]{road, road, road} : new double[]{road, road};
	}

	/**
	 * 本格还有没有轮子着地（端轮打掉以后）：单独一格（整圈只有主动轮）没了 = 没有；端格履带甩掉 / 断带铺链（光负重轮）时没有端格负重轮
	 * （{@link TrackPose#endRoad}）也没有。没有 → 这格按 {@link WheelCommand#TRACK_LOST} 不接地。
	 */
	public static boolean wheelless(WheelKind kind, int type, int dy, int dz, boolean bare) {
		if (type == TrackPose.SINGLE) return true;
		if (type == TrackPose.MID) return false;
		return bare && !TrackPose.endRoad(kind, type == TrackPose.FRONT_END, dy, dz);
	}
}
