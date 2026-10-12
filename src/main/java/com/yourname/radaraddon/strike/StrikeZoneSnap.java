package com.yourname.radaraddon.strike;

/**
 * 炸战区地图快照。顶层类，禁止塞进 EventBus / Screen。
 */
public final class StrikeZoneSnap {

	public boolean active;
	public int id;
	public double x;
	public double y = 64.0;
	public double z;
	public float radius;
	public float hp;
	public float maxHp;
	public int remainSec;

	public StrikeZoneSnap() {}

	public StrikeZoneSnap(boolean active, int id, double x, double y, double z, float radius, float hp, float maxHp, int remainSec) {
		this.active = active;
		this.id = id;
		this.x = x;
		this.y = y;
		this.z = z;
		this.radius = radius;
		this.hp = hp;
		this.maxHp = maxHp;
		this.remainSec = remainSec;
	}

	public static StrikeZoneSnap inactive() {
		return new StrikeZoneSnap();
	}
}
