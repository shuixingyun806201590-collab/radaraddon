package com.yourname.radaraddon.strike;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;

/**
 * 主世界同时最多 1 个轰炸机编队。顶层类。
 */
public final class BomberRaidState {

	public double cx;
	public double cy;
	public double cz;
	public float yawDeg;
	public double flown;
	public boolean live;
	public long startTick;
	public long liveTick;
	public int drainSlot;
	public final BomberRaidPlane[] planes = new BomberRaidPlane[BomberRaidSnap.MAX];

	public BomberRaidState() {
		for (int i = 0; i < planes.length; i++) {
			planes[i] = new BomberRaidPlane();
			planes[i].slot = i;
		}
	}

	public CompoundTag save() {
		CompoundTag t = new CompoundTag();
		t.putDouble("CX", cx);
		t.putDouble("CY", cy);
		t.putDouble("CZ", cz);
		t.putFloat("YAW", yawDeg);
		t.putDouble("F", flown);
		t.putBoolean("LIVE", live);
		t.putLong("ST", startTick);
		t.putLong("LT", liveTick);
		t.putInt("DR", drainSlot);
		ListTag list = new ListTag();
		for (BomberRaidPlane p : planes) {
			if (p != null) {
				list.add(p.save());
			}
		}
		t.put("P", list);
		return t;
	}

	public static BomberRaidState load(CompoundTag t) {
		BomberRaidState s = new BomberRaidState();
		if (t == null) {
			return s;
		}
		s.cx = t.getDouble("CX");
		s.cy = t.getDouble("CY");
		s.cz = t.getDouble("CZ");
		s.yawDeg = t.getFloat("YAW");
		s.flown = t.getDouble("F");
		s.live = t.getBoolean("LIVE");
		s.startTick = t.getLong("ST");
		s.liveTick = t.getLong("LT");
		s.drainSlot = t.getInt("DR");
		if (t.contains("P", Tag.TAG_LIST)) {
			ListTag list = t.getList("P", Tag.TAG_COMPOUND);
			for (int i = 0; i < list.size() && i < s.planes.length; i++) {
				s.planes[i] = BomberRaidPlane.load(list.getCompound(i));
			}
		}
		return s;
	}

	public int aliveCount() {
		int n = 0;
		for (BomberRaidPlane p : planes) {
			if (p != null && p.alive) {
				n++;
			}
		}
		return n;
	}
}
