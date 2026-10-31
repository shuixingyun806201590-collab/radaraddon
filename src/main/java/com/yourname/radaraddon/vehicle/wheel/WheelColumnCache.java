package com.yourname.radaraddon.vehicle.wheel;

import java.util.Arrays;

/**
 * WP-1 P1 整船地形列缓存（服务端主线程；一艘船一份，挂在 {@code VsWheelInducer}，物理线程不碰）。{@link WheelLevelProbe} 的结果同 tick 内只由
 * (⌊x⌋, ⌊z⌋, ⌊yTop⌋, ⌊yBottom⌋) 定（含 NaN），所以整船所有车轮 / 履带格每 tick 的采样共用一张表，同一方块列整船只扫一次；
 * 比起每格每次采样一份的 {@link WheelColumnMemo}，一排 10 格履带从各扫各的 112 列降到共用 19 列。
 * <p>
 * 开放寻址（线性探测），容量 {@link #CAPACITY}，装载达 3/4 整表清空再插；清空 = 代次加一（{@code stamp[i] != gen} 即空），不 {@code Arrays.fill}。
 * 换 tick / 换地形代次 / 换世界由持有者调 {@link #nextGeneration()}（或换新实例）。
 * 只能包按方块列取值的探针（{@link WheelLevelProbe}）；链条层（{@link TrackChainProbe}）按真实坐标变，包在它外面。
 * 非线程安全。顶层类、纯 Java。
 */
public final class WheelColumnCache implements WheelHeightProbe {
	/** 表容量（2 的幂，≥ 2048）。 */
	public static final int CAPACITY = 2048;
	private static final int MASK = CAPACITY - 1;
	private static final int LOAD_LIMIT = CAPACITY / 4 * 3;

	private final WheelHeightProbe base;
	private final int[] bx = new int[CAPACITY], bz = new int[CAPACITY], y0 = new int[CAPACITY], y1 = new int[CAPACITY];
	private final double[] val = new double[CAPACITY];
	private final int[] stamp = new int[CAPACITY];
	private int gen = 1;
	private int size;
	private long scans;
	private long hits;

	public WheelColumnCache(WheelHeightProbe base) {
		this.base = base;
	}

	@Override
	public double top(double x, double z, double yTop, double yBottom) {
		int cx = (int) Math.floor(x), cz = (int) Math.floor(z), t = (int) Math.floor(yTop), b = (int) Math.floor(yBottom);
		int i = slot(cx, cz, t, b);
		while (stamp[i] == gen) {
			if (bx[i] == cx && bz[i] == cz && y0[i] == t && y1[i] == b) {
				hits++;
				return val[i];
			}
			i = (i + 1) & MASK;
		}
		double v = base.top(x, z, yTop, yBottom);
		scans++;
		if (size >= LOAD_LIMIT) {
			nextGeneration();
			i = slot(cx, cz, t, b);
			while (stamp[i] == gen) i = (i + 1) & MASK;
		}
		stamp[i] = gen;
		bx[i] = cx;
		bz[i] = cz;
		y0[i] = t;
		y1[i] = b;
		val[i] = v;
		size++;
		return v;
	}

	private static int slot(int cx, int cz, int t, int b) {
		long key = ((long) cx * 0x9E3779B1L) ^ ((long) cz * 0x85EBCA77L) ^ ((long) t * 0xC2B2AE3DL) ^ ((long) b * 0x27D4EB2FL);
		return (int) ((key * 0x9E3779B97F4A7C15L) >>> 40) & MASK;
	}

	/** 整表清空（代次戳，O(1)）；只有代次回绕到 0 时才真填一次。 */
	public void nextGeneration() {
		size = 0;
		gen++;
		if (gen == 0) {
			Arrays.fill(stamp, 0);
			gen = 1;
		}
	}

	/** 已存条数（诊断 / 单测用）。 */
	public int size() {
		return size;
	}

	/** 实际调到底层探针的次数（= 列扫描数；诊断 / 回归计数用）。 */
	public long scans() {
		return scans;
	}

	/** 命中缓存的次数（诊断用）。 */
	public long hits() {
		return hits;
	}
}
