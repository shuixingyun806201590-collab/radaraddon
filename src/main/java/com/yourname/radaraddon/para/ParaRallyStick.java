package com.yourname.radaraddon.para;

import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * PA-3 (card 3.1): one stick's gather - the paratroopers out of one plane in one pass (or one K4 pull), the owners, the rally
 * point once known. Memory only. Top-level (tick data).
 */
final class ParaRallyStick {
    final long id;
    final ResourceKey<Level> dim;
    final long shipId;
    final long firstExitAt;
    /** Ground track at the first exit (radians, MC yaw sense): slot 0 is behind the rally point along it. */
    final double trackYaw;
    final Map<UUID, ParaRallyMember> members = new LinkedHashMap<>();
    final Set<UUID> owners = new LinkedHashSet<>();
    /** Owners whose canopy came down (tick) and where (flat or not), as rally candidates. */
    final Map<UUID, Long> ownerLandedAt = new LinkedHashMap<>();
    final Map<UUID, Vec3> ownerLandedPos = new LinkedHashMap<>();
    final Map<UUID, Boolean> ownerLandedFlat = new LinkedHashMap<>();
    /** Paratroopers in the plane's stick (the slots round the rally point are laid out for all of them), and the next free slot. */
    int expected = 1, ring = 1, nextSlot;
    @Nullable Vec3 rally;
    @Nullable UUID rallyBy;
    /**
     * User 11-18: the owner who jumped with this stick (first seen under a canopy / down after the first exit), else null; the
     * rally point is then his point ({@link ParaRallyRules#RALLY_OWNER}). His steady ticks, ticks gone, his point fixed.
     */
    @Nullable UUID ownerJumped;
    int ownerSteady, ownerGone, ownerUnsteady;
    boolean ownerRally;
    long doneAt = -1;
    long lastTicked = Long.MIN_VALUE;

    ParaRallyStick(long id, ResourceKey<Level> dim, long shipId, long firstExitAt, double trackYaw) {
        this.id = id;
        this.dim = dim;
        this.shipId = shipId;
        this.firstExitAt = firstExitAt;
        this.trackYaw = trackYaw;
    }

    int[] phases() {
        int[] p = new int[members.size()];
        int i = 0;
        for (ParaRallyMember m : members.values()) p[i++] = m.phase;
        return p;
    }

    @Override
    public String toString() {
        int[] n = new int[8];
        for (ParaRallyMember m : members.values()) n[m.phase]++;
        return "gather " + id + " of " + members.size() + ": air " + n[ParaRallyRules.AIR] + " roll/gather " + (n[ParaRallyRules.ROLL] + n[ParaRallyRules.GATHER])
                + " moving " + n[ParaRallyRules.MOVE] + " at " + n[ParaRallyRules.AT] + " lost " + n[ParaRallyRules.LOST] + " dead " + n[ParaRallyRules.DEAD]
                + " gone " + n[ParaRallyRules.GONE] + (rally == null ? ", no rally point yet" : String.format(java.util.Locale.ROOT, ", rally (%.0f, %.0f, %.0f)", rally.x, rally.y, rally.z))
                + (ownerJumped == null ? "" : ownerRally ? ", at the owner's point" : ", waiting for the owner to stand steady")
                + (doneAt >= 0 ? ", closed" : "");
    }
}
