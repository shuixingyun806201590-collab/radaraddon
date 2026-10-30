package com.yourname.radaraddon.vehicle.wheel;

/**
 * TR-6 F R3 方块列探针的结果缓存（主线程；一格一次采样一个，用完即扔，不跨 tick）。{@link WheelLevelProbe} 的结果只由
 * (方块列 x, z, ⌊yTop⌋, ⌊yBottom⌋) 定，同一采样里落在同一列的点（一格 4 个采样点、台阶边二分的 8 次、两侧剖面）只扫一次列。
 * 只能包按方块列取值的探针（{@link WheelLevelProbe}）；链条层（{@link TrackChainProbe}）按真实坐标变，包在它外面。顶层类、纯 Java。
 */
public final class WheelColumnMemo implements WheelHeightProbe {
	private static final int SIZE = 256;
	private final WheelHeightProbe base;
	private final int[] bx = new int[SIZE], bz = new int[SIZE], y0 = new int[SIZE], y1 = new int[SIZE];
	private final double[] val = new double[SIZE];
	private final boolean[] used = new boolean[SIZE];

	public WheelColumnMemo(WheelHeightProbe base) {
		this.base = base;
	}

	@Override
	public double top(double x, double z, double yTop, double yBottom) {
		int cx = (int) Math.floor(x), cz = (int) Math.floor(z), t = (int) Math.floor(yTop), b = (int) Math.floor(yBottom);
		long key = ((long) cx * 0x9E3779B1L) ^ ((long) cz * 0x85EBCA77L) ^ ((long) t * 0xC2B2AE3DL) ^ ((long) b * 0x27D4EB2FL);
		int i = (int) ((key * 0x9E3779B97F4A7C15L) >>> 56) & (SIZE - 1);
		if (used[i] && bx[i] == cx && bz[i] == cz && y0[i] == t && y1[i] == b) return val[i];
		double v = base.top(x, z, yTop, yBottom);
		used[i] = true;
		bx[i] = cx;
		bz[i] = cz;
		y0[i] = t;
		y1[i] = b;
		val[i] = v;
		return v;
	}
}
