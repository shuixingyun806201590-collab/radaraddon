package com.yourname.radaraddon.parachute;

import net.minecraft.world.phys.Vec3;

import javax.annotation.Nullable;
import java.util.UUID;

/**
 * PC-6 (user 11-14 "拉绳和包盖留在门外"): a used static line and its pack cover, left hanging from the cable out of the
 * door: when it was pulled ({@code start}, game time), where its snap rides on the cable ({@code snap}, the axis
 * coordinate) and the door sill it runs out over ({@code sill}, the cable's frame: shipyard on a ship). Gone after
 * StaticLineMath.TRAIL_TICKS or when reeled in. User 11-18: reeled back by itself once its jumper ({@code who}, server side
 * only) is under his canopy, over StaticLineMath.REEL_TICKS from {@code reelFrom} (synced). Synced, never saved. Top-level class.
 */
public final class StaticLineTrail {
	public final long start;
	public final double snap;
	public final Vec3 sill;
	/** PC-6 r3: the torn-off pack cover on its end - not when the line only armed the pack (the cover goes with him). */
	public final boolean cover;

	/** Whose line it was (the server's; null on a client). */
	@Nullable
	public final UUID who;
	/** Game time it started reeling back by itself, Long.MIN_VALUE not yet. */
	public long reelFrom = Long.MIN_VALUE;

	public StaticLineTrail(long start, double snap, Vec3 sill, boolean cover) {
		this(start, snap, sill, cover, null);
	}

	public StaticLineTrail(long start, double snap, Vec3 sill, boolean cover, @Nullable UUID who) {
		this.start = start;
		this.snap = snap;
		this.sill = sill;
		this.cover = cover;
		this.who = who;
	}
}
