package com.yourname.radaraddon.parachute;

import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;

import java.util.List;

/**
 * PC-6: the server's note of one hooked jumper (StaticLineHooks): the cable's level and block, when he hooked up, and
 * what only the server needs - the last deck he stood on (the cable's frame), how long he has been off it, the jump
 * lights found round the cable and when, the last command shown. Never synced or saved. Top-level class.
 */
public final class StaticLineRef {
	public final ResourceKey<Level> dim;
	public final BlockPos cable;
	public final long hookedAt;
	public Vec3 deck;
	public int airborne;
	public int unloaded;
	public List<BlockPos> lights = List.of();
	public long lightScan = Long.MIN_VALUE / 2;
	public int lastCmd = Integer.MIN_VALUE;
	public long lastCmdAt;
	/** PC-7, an NPC's: the last game tick he stood on the cable's ship (NpcJumpRules.onCableShip). */
	public long onShipAt = Long.MIN_VALUE / 2;
	/** PC-7, an NPC's: he has left the aircraft - VS's drag cleared and its speed taken, once (NpcJumpRules.leftAircraft). */
	public boolean exited;
	/** PC-7, an NPC's: hooked again in the air when read back - his deck unknown, taken as above him (NpcJumpRules.belowDeck). */
	public boolean resumedInAir;
	/**
	 * PA-2 / PC-6 dive (11-18): his world height when first seen out of the aircraft, NaN until then and back on a deck
	 * (NpcJumpRules.belowAfterExit) - an NPC's set by NpcParachutes.deckAfterExit, a player's by StaticLineHooks.tick.
	 */
	public double exitY = Double.NaN;

	public StaticLineRef(ResourceKey<Level> dim, BlockPos cable, long hookedAt) {
		this.dim = dim;
		this.cable = cable.immutable();
		this.hookedAt = hookedAt;
	}
}
