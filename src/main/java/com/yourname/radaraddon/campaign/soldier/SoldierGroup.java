package com.yourname.radaraddon.campaign.soldier;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.phys.Vec3;

import java.util.Collection;
import java.util.UUID;

/**
 * SOLDIER-4D1 (PL-022): what a soldier's brain asks of the group it belongs to - the campaign town for its soldiers (SiegeGroup),
 * the player for theirs (SOLDIER-4D2). Server thread. Top-level (project rule).
 */
public interface SoldierGroup {
    SoldierSquad squad(SoldierBody b);

    /** The group's soldiers (a live view, the asker included; callers filter by squad). */
    Collection<? extends SoldierBody> mates(SoldierBody b);

    /** A step out of a campaign tank's way, or null. */
    double[] aside(SoldierBody b);

    Vec3 searchSpot(SoldierBody b, long now);

    void visited(SoldierBody b);

    /** The group's search memory, read only (never created here); null if none. */
    SoldierSearch searchOf(SoldierBody b);

    /** A look found aim (person: the player's UUID, or null; ship: the hull id, or 0): memory and shared vision as the group keeps them. */
    void sighted(SoldierBody b, Vec3 aim, UUID person, long ship, ServerLevel l, long now);

    boolean relocate(ServerLevel l, SoldierBody b);

    /** One of ours stands within a metre of the line from eye to aim, short of it. */
    boolean friendInLine(SoldierBody b, Vec3 eye, Vec3 aim);

    /** Distance that sets how often the soldier thinks (sleep, look and re-path cadence). */
    double referenceDistance(SoldierBody b, ServerLevel l);

    /** SOLDIER-4E: false while the soldier sits in a vehicle (its brain yields). */
    default boolean mayThink(SoldierBody b) {
        return true;
    }
}
