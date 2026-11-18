package com.yourname.radaraddon.para;

import com.yourname.radaraddon.crew.CrewSeats;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.phys.Vec3;

import java.util.EnumSet;

/**
 * PA-1 (card 3.2-0): a paratrooper follows the player who ordered it (FOLLOW) or stands (IDLE). Never while boarding / seated /
 * on a carrier (R17). The owner's position is taken as a world point ({@link CrewSeats#worldPos}, K10): an owner sitting in a
 * shipyard seat or out of this dimension is not followed. Far away on the ground → set down beside him. PA-2: not while out of
 * the door and not landed ({@link ParaJumps#jumping}). Top-level.
 */
public class ParaFollowGoal extends Goal {
    static final double START = 6, STOP = 3, TELEPORT = 32;
    private final ParatrooperEntity mob;
    private int nextPath;

    public ParaFollowGoal(ParatrooperEntity mob) {
        this.mob = mob;
        setFlags(EnumSet.of(Flag.MOVE, Flag.LOOK));
    }

    private ServerPlayer owner() {
        if (mob.owner() == null || !(mob.level() instanceof ServerLevel level)) return null;
        ServerPlayer p = level.getServer().getPlayerList().getPlayer(mob.owner());
        return p != null && p.isAlive() && p.level() == level ? p : null;
    }

    private double dist(ServerPlayer p) {
        Vec3 w = CrewSeats.worldPos(p);
        return w == null || !ParaRules.inWorld(w.x, w.z) ? Double.NaN : w.distanceTo(mob.position());
    }

    @Override
    public boolean canUse() {
        if (mob.isPassenger() || ParaBoarding.has(mob.getUUID()) || ParaJumps.jumping(mob.getUUID()) || mob.paraState() != ParatrooperEntity.FOLLOW) return false;
        ServerPlayer p = owner();
        double d = p == null ? Double.NaN : dist(p);
        return d > START;
    }

    @Override
    public boolean canContinueToUse() {
        if (mob.isPassenger() || ParaBoarding.has(mob.getUUID()) || ParaJumps.jumping(mob.getUUID())) return false;
        ServerPlayer p = owner();
        double d = p == null ? Double.NaN : dist(p);
        return d > STOP;
    }

    @Override
    public void tick() {
        ServerPlayer p = owner();
        if (p == null || !(mob.level() instanceof ServerLevel level)) return;
        mob.getLookControl().setLookAt(p, 10.0F, mob.getMaxHeadXRot());
        if (dist(p) > TELEPORT && p.onGround()) {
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
