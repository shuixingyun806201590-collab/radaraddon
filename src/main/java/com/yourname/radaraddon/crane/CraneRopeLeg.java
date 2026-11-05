package com.yourname.radaraddon.crane;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.List;

/**
 * One sling rope from a crane hook to a VS craft (LIFT): the point it is hooked onto, in that ship's shipyard
 * coordinates (so it rides the ship however it moves), the rope's length, and the ship's id (checks / diagnostics; the
 * ship is found from the shipyard point). Saved with the hook level (TelHookLegs) and synced in the turret packet.
 * Top-level class.
 */
public final class CraneRopeLeg {

	public final Vec3 attach;
	public final double length;
	public final long shipId;

	public CraneRopeLeg(Vec3 attach, double length, long shipId) {
		this.attach = attach;
		this.length = length;
		this.shipId = shipId;
	}

	public CompoundTag save() {
		CompoundTag t = new CompoundTag();
		t.putDouble("X", attach.x);
		t.putDouble("Y", attach.y);
		t.putDouble("Z", attach.z);
		t.putDouble("L", length);
		t.putLong("Ship", shipId);
		return t;
	}

	public static CraneRopeLeg load(CompoundTag t) {
		return new CraneRopeLeg(new Vec3(t.getDouble("X"), t.getDouble("Y"), t.getDouble("Z")), t.getDouble("L"),
				t.getLong("Ship"));
	}

	public static ListTag saveAll(List<CraneRopeLeg> legs) {
		ListTag l = new ListTag();
		for (CraneRopeLeg leg : legs) {
			l.add(leg.save());
		}
		return l;
	}

	public static List<CraneRopeLeg> loadAll(ListTag l) {
		List<CraneRopeLeg> out = new ArrayList<>();
		for (int i = 0; i < l.size() && out.size() < CraneRopeOps.MAX_LEGS; i++) {
			CompoundTag t = l.getCompound(i);
			if (t.contains("L", Tag.TAG_DOUBLE)) {
				out.add(load(t));
			}
		}
		return out;
	}
}
