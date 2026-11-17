package com.yourname.radaraddon.crew;

import com.yourname.radaraddon.vs2.VsPhysics;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.phys.Vec3;

import java.util.EnumSet;

/**
 * CREW-P1 card 3.2-2: our crew member follows its owner. Owner offline, in another dimension, dead, or on a ship (their position
 * is a shipyard point - TK-004; never path towards it, r2 review 5) -> IDLE: stay put. Too far (> FOLLOW_TELEPORT) while the
 * owner stands on the ground -> teleport to a standable point beside the owner. Top-level.
 */
public class CrewFollowGoal extends Goal {
    private final CrewMember mob;
    private int nextPath;

    public CrewFollowGoal(CrewMember mob) {
        this.mob = mob;
        setFlags(EnumSet.of(Flag.MOVE, Flag.LOOK));
    }

    private ServerPlayer owner() {
        if (mob.owner() == null || !(mob.level() instanceof ServerLevel level)) return null;
        ServerPlayer p = level.getServer().getPlayerList().getPlayer(mob.owner());
        return p != null && p.isAlive() && p.level() == level ? p : null;
    }

    /** The owner sits in a shipyard position or stands on a ship (8h); shared with the boarding goal. */
    static boolean onShip(ServerPlayer p) {
        return !CrewRules.inWorld(p.getX(), p.getZ()) || VsPhysics.shipAt(p.level(), p.blockPosition()) != null;
    }

    @Override
    public boolean canUse() {
        if (mob.isPassenger() || CrewOrders.has(mob.getUUID())) return false;
        ServerPlayer p = owner();
        int rest = CrewBoardState.restState(p != null, p != null && onShip(p));
        mob.setCrewState(rest);
        if (rest != CrewBoardState.FOLLOW) return false;
        return mob.distanceTo(p) > CrewRules.FOLLOW_START;
    }

    @Override
    public boolean canContinueToUse() {
        if (mob.isPassenger() || CrewOrders.has(mob.getUUID())) return false;
        ServerPlayer p = owner();
        return p != null && !onShip(p) && mob.distanceTo(p) > CrewRules.FOLLOW_STOP;
    }

    @Override
    public void tick() {
        ServerPlayer p = owner();
        if (p == null || !(mob.level() instanceof ServerLevel level)) return;
        mob.getLookControl().setLookAt(p, 10.0F, mob.getMaxHeadXRot());
        if (mob.distanceTo(p) > CrewRules.FOLLOW_TELEPORT && p.onGround()) {
            Vec3 at = CrewSeats.stand(level, p.getX() + 1.5, p.getY(), p.getZ() + 1.5);
            if (at != null) {
                mob.getNavigation().stop();
                mob.teleportTo(at.x, at.y, at.z);
                return;
            }
        }
        if (--nextPath <= 0) {
            nextPath = 10;
            mob.getNavigation().moveTo(p, 1.1);
        }
    }

    @Override
    public void stop() {
        mob.getNavigation().stop();
    }
}
