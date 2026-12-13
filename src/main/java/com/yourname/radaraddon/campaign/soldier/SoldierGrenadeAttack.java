package com.yourname.radaraddon.campaign.soldier;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;
import java.util.UUID;

/** Per-body grenade action, driven by the soldier's existing goal. All world work is on its server thread. */
public final class SoldierGrenadeAttack {
    private final SoldierMob body;
    private UUID observedTarget, activeTarget;
    private Vec3 observed, activePoint;
    private long observedAt = -1, activeSeenAt = -1;
    private SoldierGrenadeGate reservation;

    public SoldierGrenadeAttack(SoldierMob body) { this.body = body; }

    /** Called only for an actual LOS observation, never the squad's shared memory or follow()'s hidden live position. */
    public void observe(UUID id, Vec3 point, long now) {
        if (id == null || !SoldierGrenadeWorld.finite(point) || now < observedAt) return;
        observedTarget = id;
        observed = point;
        observedAt = now;
        if (id.equals(activeTarget)) { activePoint = point; activeSeenAt = now; }
    }

    public Vec3 facing() { return activePoint; }

    public void tick(ServerLevel level, SoldierSquad squad, long now, boolean permitted, boolean smokeBusy) {
        SoldierGrenadeState state = body.grenadeState();
        if (state.finish(now)) clearReservation();
        if (state.active()) {
            if (!permitted || (!body.hasGrenadeKit() && !state.released()) || squad == null
                    || reservation != squad.grenades || smokeBusy) { cancel(now); return; }
            if (!state.released()) {
                LivingEntity enemy = SoldierGrenadeThrow.target(level, body, activeTarget);
                if (enemy == null || !SoldierGrenadeRules.fresh(now, activeSeenAt)
                        || !reservation.owns(body.getUUID(), now)) { cancel(now); return; }
                if (state.due(now)) {
                    // The target and every arc / friendly check are redone on this release tick.
                    SoldierGrenadePlan plan = SoldierGrenadeThrow.plan(level, body, enemy, activePoint);
                    if (plan == null || !SoldierGrenadeThrow.toss(level, body, plan)) { cancel(now); return; }
                    state.commitRelease(now);
                    reservation.released(body.getUUID(), now);
                }
            }
            body.syncGrenadeState();
            return;
        }
        body.syncGrenadeState();
        if (!permitted || smokeBusy || squad == null || !body.hasGrenadeKit() || body.kind() != SoldierKind.RIFLE
                || body.grenadier() || !state.ready(now) || !SoldierGrenadeRules.fresh(now, observedAt)
                || Math.floorMod(now + body.getId(), SoldierGrenadeRules.CHECK_INTERVAL) != 0) return;
        LivingEntity enemy = SoldierGrenadeThrow.target(level, body, observedTarget);
        if (enemy == null || !squad.grenades.reserve(body.getUUID(), now)) return;
        reservation = squad.grenades;
        // Reuse the existing capped expensive-search allowance. Failed/deferred plans never cause unbounded tick work.
        if (!SoldierPathBudget.cover(now)) { clearReservation(); return; }
        SoldierGrenadePlan plan = SoldierGrenadeThrow.plan(level, body, enemy, observed);
        if (plan == null || !state.begin(now)) {
            state.retry(now);
            clearReservation();
            return;
        }
        activeTarget = observedTarget;
        activePoint = observed;
        activeSeenAt = observedAt;
        body.syncGrenadeState();
    }

    public void cancel(long now) {
        body.grenadeState().cancel(now);
        clearReservation();
        body.syncGrenadeState();
    }

    private void clearReservation() {
        if (reservation != null) reservation.cancel(body.getUUID());
        reservation = null;
        activeTarget = null;
        activePoint = null;
        activeSeenAt = -1;
    }
}
