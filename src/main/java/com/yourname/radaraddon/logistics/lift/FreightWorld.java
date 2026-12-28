package com.yourname.radaraddon.logistics.lift;

import com.yourname.radaraddon.campaign.CampaignIntel;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** Per-level, server-thread-only index. Shipyard conversion is shared by all jobs in one tick. */
final class FreightWorld {
    final Map<Long, FreightTrack> jobs = new HashMap<>();
    final Set<String> registered = new HashSet<>();
    private final List<Vec3> observers = new ArrayList<>();
    private long sampled = Long.MIN_VALUE;

    double distanceSquared(ServerLevel level, Vec3 pos) {
        if (sampled != level.getGameTime()) {
            observers.clear();
            for (var p : level.players()) observers.add(CampaignIntel.playerPos(p));
            sampled = level.getGameTime();
        }
        double nearest = Double.POSITIVE_INFINITY;
        for (Vec3 point : observers) nearest = Math.min(nearest, point.distanceToSqr(pos));
        return nearest;
    }
}
