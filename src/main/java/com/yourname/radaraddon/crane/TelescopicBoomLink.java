package com.yourname.radaraddon.crane;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;

/**
 * Where a boom level hangs in its host (PL-011): the tip block (host-local), the extension direction and the number of
 * sections. Used by the turret tree tick and the boom renderer, so a top-level class.
 */
public final class TelescopicBoomLink {
	public final BlockPos tip;
	public final Direction travel;
	public final int sections;

	public TelescopicBoomLink(BlockPos tip, Direction travel, int sections) {
		this.tip = tip.immutable();
		this.travel = travel;
		this.sections = sections;
	}
}
