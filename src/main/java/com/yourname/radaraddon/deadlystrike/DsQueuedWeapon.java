package com.yourname.radaraddon.deadlystrike;

import com.yourname.radaraddon.deadlystrike.learn.*;
import java.util.LinkedHashMap;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;

/** One queued physical actuator, fenced to its originating live world/lease. No detached ammunition. */
public final class DsQueuedWeapon {
    private final ServerLevel world;
    private final Object epoch;
    private final DsLearnLease lease;
    private final long host, requested, episode;
    private final String action;
    private boolean finished;

    public DsQueuedWeapon(ServerLevel world, long host, String action) {
        this.world = world; this.host = host; this.requested = world.getGameTime();
        this.epoch = DsLearnPilot.worldEpoch(world);
        DsLearnLease found = DsLearnPilot.lease(world, host);
        this.lease = found == null ? DsLearnPilot.attach(world, host, requested) : found;
        this.episode = DsLearnTrace.beginEpisode(lease);
        String name = action == null || action.isBlank() ? "mine-rail" : action;
        this.action = name.length() <= 128 ? name : name.substring(0, 128);
    }

    public boolean current(ServerLevel level) {
        return !finished && level == world && epoch != null && DsLearnPilot.worldEpoch(world) == epoch
                && com.yourname.radaraddon.vs2.VS2ReflectionHelper.getLoadedShipById(world, host) != null
                && level.getGameTime() >= requested && level.getGameTime() - requested <= 600
                && (lease == null || DsLearnPilot.owns(lease, world, host)
                    && DsLearnTrace.of(lease) != null && DsLearnTrace.of(lease).id == episode
                    && !DsLearnTrace.of(lease).sealed)
                && !com.yourname.radaraddon.bench.BenchAcmGate.holdWeapons(host);
    }

    public void fired(Entity entity) {
        if (!current(world) || entity == null) return;
        DsLaunchContext.begin(0L, false, host);
        long shot;
        try {
            shot = DsShotReceipts.admitted(world, host, 0, entity.getUUID(), "mine-rail");
            DsLearnHits.stamp(entity, shot);
        } finally { DsLaunchContext.end(); }
        DsFireGate.markFired(world, host, DsPolicyStore.policy(host));
        finish("FIRED", "physical mine admitted", shot, 1);
    }

    public void cancel(String reason) { if (!finished) finish("FAILED", reason, 0, 0); }

    private void finish(String receipt, String reason, long shot, int consumed) {
        finished = true;
        if (lease == null || !DsLearnPilot.owns(lease, world, host)) return;
        var facts = new LinkedHashMap<String, String>();
        facts.put("action", "MINE_DROP"); facts.put("receipt", receipt);
        facts.put("consumed", Integer.toString(consumed)); facts.put("reason", reason);
        facts.put("shots", shot > 0 ? Long.toString(shot) : "NONE_ADMITTED");
        facts.put("expected", "PHYSICAL_MINE_ADMITTED"); facts.put("termination", "ASYNC_ACTUATOR_TERMINAL");
        facts.put("observationSource", "PHYSICAL_ACTUATOR"); facts.put("observedAt", Long.toString(world.getGameTime()));
        if (!DsLearnTrace.audit(lease, new DsDecisionEvidence(world.getGameTime(), action, facts))) DsLearnTrace.auditDrop(lease);
    }
}
