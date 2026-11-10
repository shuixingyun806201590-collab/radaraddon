package com.yourname.radaraddon.crane;

import net.minecraft.world.phys.Vec3;

/**
 * RIG-9: one climbable crane rope this tick, in world coordinates - the hoist rope (leg -1: guide sheave under the boom
 * head down to the hook's top) or a taut sling (leg k: hook eye down to the k-th attach point) of the hook in row
 * {@code row} of the crane base at {@code base} (BlockPos.asLong). {@code heading}: the MC yaw of the hook's local +X (the
 * crane's slew, with its ship's turn). Top-level class (tick data).
 */
public final class CraneRopeSeg {
	/** RP-1: the row of a rappel anchor's rope ({@code base} = the anchor's BlockPos.asLong; crane rows are >= 0). */
	public static final int RAPPEL_ROW = -1;

	public final long base;
	public final int row;
	public final int leg;
	public final Vec3 top;
	public final Vec3 bottom;
	public final double heading;

	public CraneRopeSeg(long base, int row, int leg, Vec3 top, Vec3 bottom, double heading) {
		this.base = base;
		this.row = row;
		this.leg = leg;
		this.top = top;
		this.bottom = bottom;
		this.heading = heading;
	}

	public boolean hoist() {
		return leg < 0;
	}

	/** RP-1: a rappel anchor's rope (RappelMath: kept from its top, slid down fast). */
	public boolean rappel() {
		return row == RAPPEL_ROW;
	}

	public boolean same(long base, int row, int leg) {
		return this.base == base && this.row == row && this.leg == leg;
	}
}
