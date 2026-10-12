package com.yourname.radaraddon.strike;

/**
 * 轰炸机编队地图快照。顶层类，禁止塞进 EventBus / Screen。
 */
public final class BomberRaidSnap {

	public static final int MAX = 4;

	public boolean active;
	public boolean live;
	public int count;
	public float heading;
	public final double[] x = new double[MAX];
	public final double[] y = new double[MAX];
	public final double[] z = new double[MAX];

	public BomberRaidSnap() {
	}

	public static BomberRaidSnap inactive() {
		return new BomberRaidSnap();
	}
}
