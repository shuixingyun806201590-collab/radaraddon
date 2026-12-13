package com.yourname.radaraddon.campaign.soldier;

import com.yourname.radaraddon.radionet.MiluStrikeCatalog;
import com.yourname.radaraddon.radionet.MiluStrikeJob;
import com.yourname.radaraddon.radionet.MiluStrikeOps;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;

import java.util.UUID;

/** One transient request. Already launched native rounds are tracked separately and survive this request. */
public final class MotorArtilleryMission {
    static final int ROUND_GAP = 8;
    static final int RETRY_WINDOW = 20 * 15;
    final UUID id, caller;
    final int town, squad;
    final MiluStrikeJob job;
    final long deadline;

    MotorArtilleryMission(UUID caller, int town, int squad, ResourceKey<Level> dimension,
                          Vec3 origin, Vec3 aim, boolean grief, long now) {
        this.id = UUID.randomUUID();
        this.caller = caller;
        this.town = town;
        this.squad = squad;
        long first = now + 20L * MiluStrikeOps.INBOUND_SECONDS;
        this.job = new MiluStrikeJob(id, dimension, BlockPos.ZERO, MiluStrikeCatalog.KIND_CANNON,
                MiluStrikeCatalog.AMMO_CBC_HE, 1, grief, origin, aim, 0,
                MiluStrikeCatalog.scatterMeters(MiluStrikeCatalog.SCATTER_HUGE), 0.0, first,
                MiluStrikeCatalog.roundsPerVolley(MiluStrikeCatalog.KIND_CANNON), false, 0);
        this.deadline = first + RETRY_WINDOW;
    }

    boolean due(long now) { return job.roundsLeft > 0 && now >= job.nextTick; }
    boolean expired(long now) { return now >= deadline; }
    void retry(long now) { job.nextTick = now + ROUND_GAP; }
    void fired(long now) { job.roundsLeft--; retry(now); }
}
