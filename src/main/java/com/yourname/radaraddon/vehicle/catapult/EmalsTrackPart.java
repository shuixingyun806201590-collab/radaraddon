package com.yourname.radaraddon.vehicle.catapult;

import net.minecraft.util.StringRepresentable;

/** 弹射轨道段的位置（由前后相邻段自动判定）：起点（梭车停放 + 牵制杆座）、中段、末端（梭车制动段）。顶层枚举。 */
public enum EmalsTrackPart implements StringRepresentable {
	START("start"),
	MID("mid"),
	END("end");

	private final String id;

	EmalsTrackPart(String id) {
		this.id = id;
	}

	@Override
	public String getSerializedName() {
		return id;
	}
}
