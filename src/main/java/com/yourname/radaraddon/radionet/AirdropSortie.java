package com.yourname.radaraddon.radionet;

import com.yourname.radaraddon.para.ParaZone;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * PA-4: one transport sortie, memory only (cleared when the server stops). {@code campaignSite} -1 is a
 * player's order. Top-level.
 */
public final class AirdropSortie {
    public static final int SEAT = 0, FLY = 1, DONE = 2;

    public final long id;
    public final UUID owner;
    public final String ownerName;
    public final ResourceKey<Level> dim;
    public final int iff;
    public final String team;
    public final Vec3 point;
    public final double headingDeg;
    public final int seats;
    final com.yourname.radaraddon.logistics.AirliftStock load;
    boolean transportLost;
    public final long startTick;
    public final int campaignSite;
    public long shipId;
    public final List<UUID> troops = new ArrayList<>();
    public ParaZone zone;
    public int phase = SEAT;
    public long seatedAt = -1;
    /** Game time the stick was all off the aircraft, for the campaign's 1200-tick conversion. */
    public long offShipAt = -1;
    long nextAlign, nextReport, lastMotion;
    double routeHeight;
    Vec3 motionAnchor;
    int lastPhase = -1;
    String failure = "未进入投放区";
    public boolean armor() { return seats == 0 && campaignSite < 0 && owner != null; }

    public AirdropSortie(long id, UUID owner, String ownerName, ResourceKey<Level> dim, int iff, String team,
                         Vec3 point, double headingDeg, int seats, com.yourname.radaraddon.logistics.AirliftStock load, long startTick, int campaignSite) {
        this.id = id;
        this.owner = owner;
        this.ownerName = ownerName == null ? "" : ownerName;
        this.dim = dim;
        this.iff = iff;
        this.team = team == null ? "" : team;
        this.point = point;
        this.headingDeg = headingDeg;
        this.seats = seats;
        this.load = load;
        this.startTick = startTick;
        this.campaignSite = campaignSite;
    }

    public boolean campaign() {
        return campaignSite >= 0;
    }
}
