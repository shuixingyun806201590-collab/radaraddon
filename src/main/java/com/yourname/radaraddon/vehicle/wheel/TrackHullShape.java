package com.yourname.radaraddon.vehicle.wheel;

import java.util.ArrayList;
import java.util.List;
import java.util.TreeMap;

/**
 * TR-6 G R2 车体正面 / 背面（用户 10-30「他履带两侧能推倒中间没履带的部分推不倒那就没意义了」）：船上每一条沿车头方向的方块线
 * （同一横向位置、同一高度）最前那一块的前面、最后那一块的后面，各取 2 × 2 个采样点（面内 0.2 / 0.8 处：船和世界方块格不对齐时
 * 每个面也盖住它前面的每一格）。履带方块自己也在里面（整格碰撞箱比默认轻型诱导轮靠前）。顶层类，纯 Java，不可变。
 * <p>
 * 主线程 {@link TrackHullSampler} 隔一阵扫一遍本船的方块（船坞坐标、只读已加载区块）调 {@link #of}；物理线程只读它的点。
 */
public final class TrackHullShape {
	/** 面内采样位置（横 × 竖）。 */
	public static final double[] SAMPLE = {0.2, 0.8};
	/** 每个采样点代表它那块面上下各这么多 m（0.2 / 0.8 两行合起来正好盖住整块面 [0, 1]，留一点不碰到上下邻格）。 */
	public static final double SPAN = 0.19;
	/** 船坞坐标里最多扫多少格（再大的船不做车体碾压，履带照碾；不限制船本身大小）。 */
	public static final int SCAN_MAX = 32768;

	/** 车头方向（船坞坐标，轴向单位：一个 ±1 一个 0）。 */
	public final int fx, fz;
	/** 车头面 / 车尾面采样点（船坞坐标，x y z 三个一组）。 */
	public final double[] front, rear;
	/** 扫的船坞方块范围 {minX, minY, minZ, maxX, maxY, maxZ}（含两端；变了就重扫）。 */
	public final int[] bounds;
	/** 扫的那个服务端 tick。 */
	public final long tick;
	/** GT-1 R3 本船有碰撞箱的方块实际范围 {minX, minY, minZ, maxX, maxY, maxZ}（船坞坐标，含两端；{@link TrackFoliage} 用）。 */
	public final int[] extent;

	private TrackHullShape(int fx, int fz, double[] front, double[] rear, int[] bounds, long tick, int[] extent) {
		this.fx = fx;
		this.fz = fz;
		this.front = front;
		this.rear = rear;
		this.bounds = bounds;
		this.tick = tick;
		this.extent = extent;
	}

	/**
	 * 由本船有碰撞箱的方块（船坞坐标 x y z 三个一组）建。车头 {fx, fz} 不是轴向单位 / 没有方块 → null。
	 */
	public static TrackHullShape of(int[] blocks, int fx, int fz, int[] bounds, long tick) {
		if (blocks == null || blocks.length < 3 || Math.abs(fx) + Math.abs(fz) != 1) return null;
		boolean alongX = fx != 0;
		int sign = alongX ? fx : fz;
		// (横向, 高度) → {最前那块沿车头的坐标, 最后那块}（按 sign × 坐标比）
		TreeMap<Long, int[]> lines = new TreeMap<>();
		int[] ext = {Integer.MAX_VALUE, Integer.MAX_VALUE, Integer.MAX_VALUE, Integer.MIN_VALUE, Integer.MIN_VALUE, Integer.MIN_VALUE};
		for (int i = 0; i + 2 < blocks.length; i += 3) {
			for (int k = 0; k < 3; k++) {
				ext[k] = Math.min(ext[k], blocks[i + k]);
				ext[k + 3] = Math.max(ext[k + 3], blocks[i + k]);
			}
			int a = alongX ? blocks[i] : blocks[i + 2], lat = alongX ? blocks[i + 2] : blocks[i], y = blocks[i + 1];
			long key = ((long) lat << 32) ^ (y & 0xFFFFFFFFL);
			int[] e = lines.get(key);
			if (e == null) lines.put(key, new int[]{a, a, lat, y});
			else {
				if (sign * a > sign * e[0]) e[0] = a;
				if (sign * a < sign * e[1]) e[1] = a;
			}
		}
		List<double[]> fr = new ArrayList<>(), re = new ArrayList<>();
		for (int[] e : lines.values()) {
			// 前面：沿车头那一侧的方块面；后面：另一侧
			double faceF = sign > 0 ? e[0] + 1.0 : e[0], faceR = sign > 0 ? e[1] : e[1] + 1.0;
			for (double s : SAMPLE) for (double t : SAMPLE) {
				double lat = e[2] + s, y = e[3] + t;
				fr.add(alongX ? new double[]{faceF, y, lat} : new double[]{lat, y, faceF});
				re.add(alongX ? new double[]{faceR, y, lat} : new double[]{lat, y, faceR});
			}
		}
		return new TrackHullShape(fx, fz, flat(fr), flat(re), bounds == null ? new int[0] : bounds.clone(), tick, ext);
	}

	private static double[] flat(List<double[]> pts) {
		double[] out = new double[pts.size() * 3];
		for (int i = 0; i < pts.size(); i++) System.arraycopy(pts.get(i), 0, out, 3 * i, 3);
		return out;
	}

	/** 车头（true）/ 车尾面采样点按 pose 变到世界系（x y z 三个一组）。 */
	public double[] world(WheelBodyState pose, boolean frontFace) {
		double[] src = frontFace ? front : rear, out = new double[src.length];
		for (int i = 0; i + 2 < src.length; i += 3) {
			WheelVec p = pose.toWorld(new WheelVec(src[i], src[i + 1], src[i + 2]));
			out[i] = p.x;
			out[i + 1] = p.y;
			out[i + 2] = p.z;
		}
		return out;
	}

	/** 世界系水平车头方向（单位；frontFace = false 时反过来）。 */
	public WheelVec heading(WheelBodyState pose, boolean frontFace) {
		WheelVec f = pose.rot().apply(new WheelVec(fx, 0, fz));
		WheelVec h = new WheelVec(f.x, 0, f.z).normalize(new WheelVec(fx, 0, fz));
		return frontFace ? h : h.mul(-1);
	}
}
