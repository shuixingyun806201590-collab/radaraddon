package com.yourname.radaraddon.strike;

/**
 * 拦截排队刷机。顶层类，禁止塞进 EventBus / Screen。
 */
public final class StrikeInterceptJob {

	public int zoneId;
	public boolean air;
	public boolean missile;
	public int slot;
	public long targetShipId;
	public double px;
	public double py;
	public double pz;
	public double zx;
	public double zz;
}
