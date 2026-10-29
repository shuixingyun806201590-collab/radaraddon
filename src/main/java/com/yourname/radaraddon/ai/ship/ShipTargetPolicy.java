package com.yourname.radaraddon.ai.ship;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.phys.Vec3;

/**
 * Who a flown hull may shoot at (SH-3): the campaign's rule for its warships ({@link ShipCampaignPolicy}), the owner's IFF rule for a
 * player-placed core ({@link ShipOwnerPolicy}). ShipSense asks it for every candidate; ShipGuns asks it before every shot. Top-level
 * interface, implemented only by top-level classes (no lambdas on the tick path).
 */
public interface ShipTargetPolicy {
	/** The VS hull {@code target} is a legal target of hull {@code sid} now. */
	boolean legalShip(ServerLevel l, long sid, long target);

	/** The player on foot / swimming is a legal target of hull {@code sid} now. */
	boolean legalPlayer(ServerLevel l, long sid, ServerPlayer p);

	/** A hull this policy protects sits near the line from {@code muzzle} to {@code aim} (the target {@code target} excepted): hold fire. */
	boolean friendInLine(ServerLevel l, long sid, Vec3 muzzle, Vec3 aim, long target);

	/** The rules of engagement let the hull fire now (the campaign: always). */
	boolean mayFire(ServerLevel l, long sid);
}
