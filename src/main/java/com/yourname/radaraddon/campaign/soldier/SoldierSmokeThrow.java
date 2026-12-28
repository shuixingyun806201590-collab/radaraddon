package com.yourname.radaraddon.campaign.soldier;

import java.util.ArrayList;
import java.util.List;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.phys.Vec3;

/** A single server-clock action. Membership is captured before windup, availability checked again on release. */
final class SoldierSmokeThrow {
    static final int FUSE = 36;
    final List<SoldierMob> members;
    private final List<SoldierMob> ready = new ArrayList<>();
    private final long release;
    private final int squad;

    SoldierSmokeThrow(ServerLevel level, List<SoldierMob> group) {
        members = List.copyOf(group);
        squad = group.get(0).squad();
        release = level.getGameTime() + SoldierGrenadePose.RELEASE;
    }

    private boolean available(ServerLevel level, SoldierMob actor) {
        return actor.level() == level && actor.isAlive() && !actor.isRemoved() && actor.squad() == squad
                && !actor.isPassenger() && !actor.smokeSpent && !actor.isInWater()
                && !actor.isNoAi() && actor.dazedUntil <= level.getGameTime() && !SoldierPose.flat(actor.pose());
    }

    int prepare(ServerLevel level,Vec3 threat) {
        for (SoldierMob actor : members) {
            if (!available(level, actor) || actor.grenadeThrowActive()) continue;
            Vec3 dir = Vec3.directionFromRotation(0, actor.yBodyRot);
            if(threat!=null)dir=new Vec3(threat.x-actor.getX(),0,threat.z-actor.getZ()).normalize();
            for (int distance : threat==null?new int[]{11,8,6}:new int[]{24,21,18,15,11,8,6}) {
                if(threat!=null && distance>actor.position().distanceTo(threat))continue;
                Vec3 target = actor.position().add(dir.scale(distance));
                var floor = SoldierGrenadeWorld.clip(level, target.add(0, 3, 0), target.add(0, -4, 0));
                if (floor == null || floor.miss()) continue;
                Vec3 aim = floor.location().add(0, .06, 0);
                if (SoldierGrenadeThrow.arc(level, actor, aim, true) == null) continue;
                actor.smokeStart(level.getGameTime(), aim);
                ready.add(actor);
                break;
            }
        }
        if (!ready.isEmpty()) for (SoldierMob actor : members) actor.smokeReserved = true;
        return ready.size();
    }

    boolean step(ServerLevel level) {
        if (level.getGameTime() < release) return false;
        boolean any = false;
        for (SoldierMob actor : ready) {
            boolean ok = available(level, actor) && actor.smoking() && actor.smokeAim != null
                    && actor.position().distanceToSqr(actor.smokeAim) >= 16
                    && SoldierGrenadeThrow.toss(level, actor,
                        SoldierGrenadeThrow.arc(level, actor, actor.smokeAim, true), true);
            actor.smokeEnd(ok);
            any |= ok;
        }
        for (SoldierMob actor : members) {
            actor.smokeReserved = false;
            if (any) actor.smokeSpent = true;
        }
        if (any) {
            for (SoldierMob actor : members) {
                if (actor.front != null) actor.front.spentSmoke(actor);
                if (actor.isRemoved() || actor.squad() != squad) continue;
                var group = actor.group().squad(actor);
                if (group != null) {group.smokeSpent = true; group.released(level.getGameTime());}
                // A reinforcement can join between windup and release.
                for (SoldierBody mate : actor.group().mates(actor)) {
                    if (mate.squad() == squad && mate.side() == actor.side() && mate.mob() instanceof SoldierMob other)
                        other.smokeSpent = true;
                }
                break;
            }
        }
        return true;
    }
}
