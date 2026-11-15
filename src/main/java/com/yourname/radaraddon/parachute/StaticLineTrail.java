package com.yourname.radaraddon.parachute;

import net.minecraft.world.phys.Vec3;

/**
 * PC-6 (user 11-14 "拉绳和包盖留在门外"): a used static line and its pack cover, left hanging from the cable out of the
 * door: when it was pulled ({@code start}, game time), where its snap rides on the cable ({@code snap}, the axis
 * coordinate) and the door sill it runs out over ({@code sill}, the cable's frame: shipyard on a ship). Gone after
 * StaticLineMath.TRAIL_TICKS or when reeled in. Synced, never saved. Top-level class.
 */
public final class StaticLineTrail {
	public final long start;
	public final double snap;
	public final Vec3 sill;
	/** PC-6 r3: the torn-off pack cover on its end - not when the line only armed the pack (the cover goes with him). */
	public final boolean cover;

	public StaticLineTrail(long start, double snap, Vec3 sill, boolean cover) {
		this.start = start;
		this.snap = snap;
		this.sill = sill;
		this.cover = cover;
	}
}
