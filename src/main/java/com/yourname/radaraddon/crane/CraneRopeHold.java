package com.yourname.radaraddon.crane;

import net.minecraft.core.BlockPos;

import java.util.UUID;

/**
 * A sling rope a player has pulled from a crane hook and not hooked onto anything yet (LIFT-1, server memory only):
 * the primary turret (its block) and the hook level entity. Top-level class.
 */
public final class CraneRopeHold {

	public final BlockPos telPos;
	public final UUID hookId;

	public CraneRopeHold(BlockPos telPos, UUID hookId) {
		this.telPos = telPos.immutable();
		this.hookId = hookId;
	}
}
