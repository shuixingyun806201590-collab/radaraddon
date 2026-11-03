package com.yourname.radaraddon.crane;

import net.minecraft.util.StringRepresentable;

/**
 * What a turret drive block (KD-1 传动控制座) drives in the turret tree. Positive shaft speed = up / out / haul in /
 * forward; negative = the other way; 0 = hold. Top-level type (block state property).
 */
public enum CraneDriveChannel implements StringRepresentable {
	/** Boom luff hinges: positive raises. */
	LUFF("luff"),
	/** Telescopic booms: positive extends. */
	BOOM("boom"),
	/** Crane hooks: positive hauls in (raises the hook). */
	HOIST("hoist"),
	/** Turrets riding the structure (second level and up): positive toward their upper limit. */
	TURRET("turret");

	private final String name;

	CraneDriveChannel(String name) {
		this.name = name;
	}

	@Override
	public String getSerializedName() {
		return name;
	}

	/** The next channel (wrench). */
	public CraneDriveChannel next() {
		CraneDriveChannel[] all = values();
		return all[(ordinal() + 1) % all.length];
	}
}
