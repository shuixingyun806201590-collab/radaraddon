package com.yourname.radaraddon.strike;

import net.minecraft.nbt.CompoundTag;

import java.util.UUID;

/**
 * 编队里的一架：虚拟坐标或已刷出的 VS 船。顶层类，禁止塞进 EventBus。
 */
public final class BomberRaidPlane {

	public int slot;
	public double along;
	public double lat;
	public double x;
	public double y;
	public double z;
	public long shipId;
	public boolean alive = true;
	public boolean paid;
	public boolean chaffed;
	public UUID lastHit;
	public long bornTick;
	public int miss;

	public CompoundTag save() {
		CompoundTag t = new CompoundTag();
		t.putInt("S", slot);
		t.putDouble("A", along);
		t.putDouble("L", lat);
		t.putDouble("X", x);
		t.putDouble("Y", y);
		t.putDouble("Z", z);
		t.putLong("ID", shipId);
		t.putBoolean("OK", alive);
		t.putBoolean("P", paid);
		t.putBoolean("CM", chaffed);
		t.putLong("B", bornTick);
		if (lastHit != null) {
			t.putUUID("H", lastHit);
		}
		return t;
	}

	public static BomberRaidPlane load(CompoundTag t) {
		BomberRaidPlane p = new BomberRaidPlane();
		if (t == null) {
			return p;
		}
		p.slot = t.getInt("S");
		p.along = t.getDouble("A");
		p.lat = t.getDouble("L");
		p.x = t.getDouble("X");
		p.y = t.getDouble("Y");
		p.z = t.getDouble("Z");
		p.shipId = t.getLong("ID");
		p.alive = !t.contains("OK") || t.getBoolean("OK");
		p.paid = t.getBoolean("P");
		p.chaffed = t.getBoolean("CM");
		p.bornTick = t.getLong("B");
		if (t.hasUUID("H")) {
			p.lastHit = t.getUUID("H");
		}
		return p;
	}
}
