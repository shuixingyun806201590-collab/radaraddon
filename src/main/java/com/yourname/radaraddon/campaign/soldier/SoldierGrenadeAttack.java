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
    private Vec3 motion = Vec3.ZERO;
    /** Extrapolate only consecutive real sightings. Stop leading on interrupted vision or a teleport. */
    private Vec3 predicted(UUID target, Vec3 point, long seenAt, long now) {
        if (now - seenAt > 5 || target == null || !target.equals(observedTarget)) return point;
        Vec3 shift = motion.scale(Math.min(34, 14 + body.position().distanceTo(point) * .75 + now - seenAt));
        return point.add(shift.lengthSqr() > 16 ? shift.normalize().scale(4) : shift);
    }
    private long observedAt = -1, activeSeenAt = -1;
    private SoldierGrenadeGate reservation;
    private BuildingBreachCoordinator breach;
    private long bundleTarget;
    private boolean reloading;
    void reloading(boolean value){reloading=value;}

    public SoldierGrenadeAttack(SoldierMob body) { this.body = body; }

    /** Called only for an actual LOS observation, never the squad's shared memory or follow()'s hidden live position. */
    public void observe(UUID id, Vec3 point, long now) {
        if (id == null || !SoldierGrenadeWorld.finite(point) || now < observedAt) return;
        long elapsed = now - observedAt;
        if (!id.equals(observedTarget) || elapsed > 5) motion = Vec3.ZERO;
        else if (elapsed > 0) {
            Vec3 d = point.subtract(observed).multiply(1, 0, 1).scale(1.0 / elapsed);
            motion = d.lengthSqr() > .36 ? Vec3.ZERO : motion.lerp(d, .65);
        }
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
                LivingEntity enemy = breach!=null || bundleTarget!=0?null:SoldierGrenadeThrow.target(level, body, activeTarget);
                if ((bundleTarget!=0?!body.hasBundle():breach!=null?!breach.pending(body):enemy == null || !SoldierGrenadeRules.fresh(now, activeSeenAt))
                        || !reservation.owns(body.getUUID(), now)) { cancel(now); return; }
                if (state.due(now)) {
                    // The target and every arc / friendly check are redone on this release tick.
                    SoldierGrenadePlan plan;
                    if(bundleTarget!=0){
                        var fresh=SoldierBundleTarget.select(level,body,bundleTarget,reloading);
                        plan=fresh==null?null:fresh.plan();
                    }else plan = breach!=null?SoldierGrenadeThrow.room(level,body,activePoint):SoldierGrenadeThrow.plan(level, body, enemy, predicted(activeTarget, activePoint, activeSeenAt, now));
                    if (plan == null || !SoldierGrenadeThrow.toss(level, body, plan)) { cancel(now); return; }
                    if(breach!=null)breach.release(now);
                    state.commitRelease(now);
                    reservation.released(body.getUUID(), now);
                }
            }
            body.syncGrenadeState();
            return;
        }
        body.syncGrenadeState();
        if(body.kind()==SoldierKind.RPG){
            if(!permitted || smokeBusy || squad==null || !body.hasBundle() || !state.ready(now)
                    || Math.floorMod(now+body.getId(),SoldierGrenadeRules.CHECK_INTERVAL)!=0
                    || !SoldierPathBudget.cover(now) || !squad.grenades.reserve(body.getUUID(),now))return;
            reservation=squad.grenades;
            var target=SoldierBundleTarget.select(level,body,0,reloading);
            if(target==null || !state.begin(now)){clearReservation();return;}
            bundleTarget=target.ship();
            activePoint=target.plan().aim;
            body.syncGrenadeState();
            return;
        }
        if(squad!=null && SquadTactics.of(squad).clearing(body)){
            if(!permitted || smokeBusy || !body.onGround() || Math.floorMod(now+body.getId(),5)!=0)return;
            var entry=SquadTactics.of(squad).breach;
            Vec3 point=entry.order(body,SquadTactics.of(squad).mark,now);
            if(point==null || !SoldierPathBudget.cover(now) || !squad.grenades.reserve(body.getUUID(),now))return;
            reservation=squad.grenades;
            if(SoldierGrenadeThrow.room(level,body,point)==null || !state.begin(now)){
                clearReservation();return;
            }
            breach=entry;activePoint=point;entry.announce(body,point);body.syncGrenadeState();
            return;
        }
        if (!permitted || smokeBusy || squad == null || !body.hasGrenadeKit() || body.kind() != SoldierKind.RIFLE
                || body.grenadier() || !state.ready(now) || !SoldierGrenadeRules.fresh(now, observedAt)
                || Math.floorMod(now + body.getId(), SoldierGrenadeRules.CHECK_INTERVAL) != 0) return;
        LivingEntity enemy = SoldierGrenadeThrow.target(level, body, observedTarget);
        if (enemy == null || !squad.grenades.reserve(body.getUUID(), now)) return;
        reservation = squad.grenades;
        // Reuse the existing capped expensive-search allowance. Failed/deferred plans never cause unbounded tick work.
        if (!SoldierPathBudget.cover(now)) { clearReservation(); return; }
        SoldierGrenadePlan plan = SoldierGrenadeThrow.plan(level, body, enemy, predicted(observedTarget, observed, observedAt, now));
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
        if(breach!=null){breach.cancel(body);breach=null;}
        if (reservation != null) reservation.cancel(body.getUUID());
        reservation = null;
        bundleTarget = 0;
        activeTarget = null;
        activePoint = null;
        activeSeenAt = -1;
    }
}
