package com.yourname.radaraddon.torpedo;

/**
 * 在途鱼雷声学快照。顶层类：禁止塞进 EventBus / Screen / tick 内部类型。
 */
public final class TorpedoWakeSnap {
	public final int entityId;
	public final long launchShip;
	public final double x;
	public final double y;
	public final double z;
	public final long tick;

	public TorpedoWakeSnap(int entityId, long launchShip, double x, double y, double z, long tick) {
		this.entityId = entityId;
		this.launchShip = launchShip;
		this.x = x;
		this.y = y;
		this.z = z;
		this.tick = tick;
	}
}
