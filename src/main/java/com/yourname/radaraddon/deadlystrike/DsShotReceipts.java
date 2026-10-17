package com.yourname.radaraddon.deadlystrike;

import com.yourname.radaraddon.deadlystrike.learn.*;
import java.util.UUID;
import net.minecraft.server.level.ServerLevel;

/** Admission hook shared by mounted entities and logical rounds; never called for an intention. */
public final class DsShotReceipts {
    private DsShotReceipts() {}

    public static long admitted(ServerLevel level, long host, long target, UUID body, String weapon) {
        if (level == null || host <= 0 || body == null) return 0;
        long existing = DsLearnTrace.shot(body);
        if (existing > 0) return DsLearnTrace.belongs(level, existing) ? existing : 0;
        long shot = DsLearnTrace.bind(body, weapon, DsLearnGuide.NONE);
        if (shot > 0) return shot;
        DsLearnLease lease = DsLearnPilot.lease(level, host);
        if (lease == null && DsLaunchContext.aiHost() != host) return 0;
        if (lease == null) lease = DsLearnPilot.attach(level, host, level.getGameTime());
        shot = DsLearnTrace.reserve(lease, level.getGameTime(), DsLearnGuide.NONE,
                Math.max(0, target), weapon, host, Double.NaN);
        if (shot > 0 && DsLearnTrace.confirm(shot, body)) return shot;
        DsLearnTrace.abandon(shot);
        return 0;
    }
}
