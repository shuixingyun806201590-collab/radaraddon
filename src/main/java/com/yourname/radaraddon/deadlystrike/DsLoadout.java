package com.yourname.radaraddon.deadlystrike;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * 一艘船扫到的真实武器。
 */
public final class DsLoadout {

	public final long shipId;
	public final long scannedAt;
	public final boolean hasAirBrain;
	public final List<DsWeaponSlot> slots;

	public DsLoadout(long shipId, long scannedAt, boolean hasAirBrain, List<DsWeaponSlot> slots) {
		this.shipId = shipId;
		this.scannedAt = scannedAt;
		this.hasAirBrain = hasAirBrain;
		this.slots = slots == null ? List.of() : Collections.unmodifiableList(new ArrayList<>(slots));
	}

	public static DsLoadout empty(long shipId, long time) {
		return new DsLoadout(shipId, time, false, List.of());
	}

	public int rackCount() {
		int n = 0;
		for (DsWeaponSlot s : slots) {
			if (s.channel == DsWeaponChannel.RACK) {
				n++;
			}
		}
		return n;
	}

	/** Loaded air-to-air racks (FOX-2 / FOX-1 / FOX-3). */
	public int aamCount() {
		int n = 0;
		for (DsWeaponSlot s : slots) {
			if (s != null && s.loaded && s.airToAir()) {
				n++;
			}
		}
		return n;
	}

	public int ordinanceCount() {
		int n = 0;
		for (DsWeaponSlot s : slots) {
			if (s.channel == DsWeaponChannel.ORDINANCE) {
				n++;
			}
		}
		return n;
	}
}
