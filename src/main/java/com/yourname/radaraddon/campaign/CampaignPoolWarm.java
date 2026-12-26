package com.yourname.radaraddon.campaign;

import com.yourname.radaraddon.RadarAddonMod;
import com.yourname.radaraddon.arena.TaovAiBridge;
import net.minecraft.server.level.ServerLevel;

/**
 * Single coalescing producer per world. Only the server thread enters TAOV.
 * No ship ID is held while a unit is virtual; the pool remains shared with TAOV.
 */
final class CampaignPoolWarm {
    private static final int SPARE = 3;
    private static final long QUIET = 600;
    private final CampaignBlankPreparation preparation = new CampaignBlankPreparation();
    private CampaignUnit waiting;
    private boolean wing, optional;
    private long expires = -1, joined = -1, next, since;
    private int goal;
    private long groundUntil = -1;

    // The ground builder calls once per tick before its first TAOV step.
    boolean groundWait(ServerLevel level, long now) {
        if (joined == now) return true;
        if (TaovAiBridge.availableInDimension(level) != 0) return false;
        groundUntil = now + 3;
        plan(now, 1);
        return true;
    }

    boolean joinedAt(long now) { return joined == now; }

    void demand(long now) { plan(now, 2); }

    private void plan(long now, int count) {
        if (goal == 0) since = now;
        optional = false;
        goal = Math.max(goal, Math.min(count, SPARE));
        expires = now + 120;
    }

    void request(CampaignUnit unit, long clock, boolean mate) {
        if (waiting == null || !waiting.alive() || waiting.assemblyUntil < clock || waiting == unit) {
            waiting = unit;
            wing = mate;
        }
        plan(clock, 1);
    }

    void forecast(ServerLevel level, CampaignSavedData data) {
        long now = data.clock;
        if (now < next || com.yourname.radaraddon.dhground.DhGroundMemoryGuard.emergency()) return;
        // Look ahead to committed groups even before the first wing reaches
        // the entity radius. No ticket for the aircraft's flight path.
        int due = 0;
        for (CampaignUnit u : data.units.values()) {
            if (!u.alive() || !u.kind.mobile() || !"VIRTUAL".equals(u.representation)
                    || !CampaignRuntime.committed(u) || u.spawnRetryAt > now + 60) continue;
            double gap=CampaignRuntime.near(level,u.pos)-CampaignShell.spawnRange(data,u.kind);
            if (gap<=2400) data.airframes.staging.forecast(u,now);
            if (gap<=900 && ++due==SPARE) break;
        }
        if (due > 0) plan(now, due);
        else if (goal == 0 && now % 200 == 0 && quiet(data) && safeIdle(level)) { plan(now, SPARE); optional = true; }
    }

    private static boolean safeIdle(ServerLevel level) {
        return level.getServer().getAverageTickTime() <= 35f && CampaignAssemblyWindow.canWarm(
                com.yourname.radaraddon.world.FlightWorkPressure.active(),
                com.yourname.radaraddon.world.FlightWorkPressure.level());
    }

    void tick(ServerLevel level, CampaignSavedData data) {
        long now = data.clock;
        if (waiting != null && (!waiting.alive() || data.units.get(waiting.id) != waiting
                || !"VIRTUAL".equals(waiting.representation) || waiting.shipId != 0
                || !CampaignAssembly.WAIT.equals(waiting.diagnostic))) waiting = null;
        if (now > expires) {
            waiting = null;
            if (goal != 0) { goal = 0; preparation.clear(); }
            return;
        }
        if (now < next || joined == now || (goal == 0 && waiting == null)) return;
        int free = TaovAiBridge.availableInDimension(level);
        if (free < 0) { next = now + 20; return; }
        // A shared slot may have been used by a different TAOV caller
        // while we were cooling down. Restore demand without extending its TTL.
        if (waiting != null && free == 0 && goal == 0) { goal = 1; since = now; }
        if (goal > 0 && free >= goal) {
            // An external join or the previous tick's blank satisfied demand.
            // Do this before the retry can consume it and make the pool look
            // empty again. Otherwise a third, unrequested assembly follows.
            goal = 0;
            preparation.clear();
        }
        if (free > 0 && waiting != null) {
            if (now % 20 == 0 || !CampaignBudget.fresh()) return;
            CampaignUnit u = waiting;
            if (data.airframes.staging.preparing(u)) return;
            boolean mate = wing && CampaignBodies.formationMate(data, u);
            // A resumed mate is starting on a NEW tick. Keep its place through
            // the original heavy-spawn cooldown, then recheck all conditions.
            if (now < data.spawnPace.coolUntil() || (!mate && now < data.nextSpawn)
                    || now < u.spawnRetryAt) return;
            waiting = null;
            // Re-run normal admission, never bind a stale slot directly.
            CampaignBodies.schedule(level, data, u, mate);
            if (u.shipId > 0 && u.group != 0 && CampaignBodies.formationMate(data,u)) {
                // A cold RAID lead just consumed its slot. Resume only its own
                // remaining formation across ticks, not unrelated candidates.
                for (CampaignUnit x : data.units.values()) {
                    if (x != u && x.group == u.group && x.alive() && x.shipId == 0
                            && "VIRTUAL".equals(x.representation) && x.spawnRetryAt <= now + 1
                            && CampaignBodies.formationMate(data, x)) {
                        x.diagnostic = CampaignAssembly.WAIT;
                        x.assemblyUntil = now + 100;
                        x.spawnHoldUntil = x.assemblyUntil;
                        request(x,now,true);
                        break;
                    }
                }
            }
            return;
        }
        if (free >= goal) return;
        boolean essential = waiting != null || now <= groundUntil;
        if (!essential && com.yourname.radaraddon.dhground.DhGroundMemoryGuard.emergency()) {
            // Do not park speculative VS bodies while native physics is short of memory.
            goal = 0;
            preparation.clear();
            return;
        }
        if (now % 20 == 0 || !CampaignBudget.fresh() || (!CampaignBudget.idle() && now - since < 10)) return;
        if (optional && (!safeIdle(level) || !quiet(data))) { goal = 0; preparation.clear(); return; }
        if (!preparation.ready(level, essential)) return;
        // Once the chunk is ready check admission again, independently of the
        // potentially stale estimate before scheduling. Give rare busy worlds
        // one opportunity after ten ticks.
        if (!CampaignBudget.take()) return;
        long started = System.nanoTime();
        boolean ok = TaovAiBridge.joinBlank(level);
        int after = TaovAiBridge.availableInDimension(level);
        long elapsed = System.nanoTime() - started;
        joined = now;
        preparation.clear();
        boolean made = ok && after > free;
        next = now + (made ? 1 : 40);
        if (elapsed >= 40_000_000L) CampaignBudget.spike((int)Math.min(20, 1 + elapsed / 50_000_000L));
        RadarAddonMod.LOGGER.info("[Hull84] blank {} -> {} preview={} waited={} ticks joinUs={} clock={}",
                free, after, preparation.compatible(), now - since, elapsed / 1000, now);
        since = now;
        if (after >= goal) goal = 0;
    }

    /** No node fighting, no campaign unit hit in the last QUIET ticks. */
    static boolean quiet(CampaignSavedData d) {
        for (CampaignNode n : d.nodes.values()) if (n.battleStart >= 0) return false;
        for (CampaignUnit u : d.units.values()) if (u.alive() && d.clock - u.lastHit < QUIET) return false;
        return true;
    }
}
