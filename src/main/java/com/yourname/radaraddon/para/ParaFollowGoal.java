package com.yourname.radaraddon.para;

import com.yourname.radaraddon.crew.CrewSeats;
import com.yourname.radaraddon.world.LoadedBlocks;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec3;

import java.util.EnumSet;

/**
 * PA-1 (card 3.2-0): a paratrooper follows the player who ordered it (FOLLOW) or stands (IDLE). Never while boarding / seated /
 * on a carrier (R17). The owner's position is taken as a world point ({@link CrewSeats#worldPos}, K10): an owner sitting in a
 * shipyard seat or out of this dimension is not followed. PA-2: not while out of the door and not landed ({@link
 * ParaJumps#jumping}). PA-3 (card 3.8, user 11-18): never while gathering ({@link ParaRally#busy}) or climbing; and he is
 * never teleported - far away he walks in legs of {@link ParaRallyRules#LEG}, climbs walls 2..4 high ({@link ParaClimb}), and
 * where there is no way he stops and tells his owner (at most every {@link #TELL_EVERY} ticks). Top-level.
 */
public class ParaFollowGoal extends Goal {
    static final double START = 6, STOP = 3;
    static final long TELL_EVERY = 400;
    private final ParatrooperEntity mob;
    private int nextPath;
    private double best = Double.MAX_VALUE;
    private long sinceProgress, toldAt = Long.MIN_VALUE / 2;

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

    private boolean off() {
        return mob.isPassenger() || ParaBoarding.has(mob.getUUID()) || ParaJumps.jumping(mob.getUUID()) || ParaRally.busy(mob.getUUID())
                || ParaClimb.climbing(mob.getUUID());
    }

    @Override
    public boolean canUse() {
        if (off() || mob.paraState() != ParatrooperEntity.FOLLOW) return false;
        ServerPlayer p = owner();
        double d = p == null ? Double.NaN : dist(p);
        return d > START;
    }

    @Override
    public boolean canContinueToUse() {
        if (off()) return false;
        ServerPlayer p = owner();
        double d = p == null ? Double.NaN : dist(p);
        return d > STOP;
    }

    @Override
    public void start() {
        best = Double.MAX_VALUE;
        sinceProgress = 0;
        nextPath = 0;
    }

    @Override
    public void tick() {
        ServerPlayer p = owner();
        if (p == null || !(mob.level() instanceof ServerLevel level)) return;
        mob.getLookControl().setLookAt(p, 10.0F, mob.getMaxHeadXRot());
        Vec3 w = CrewSeats.worldPos(p);
        if (w == null || !level.isPositionEntityTicking(mob.blockPosition())) return;
        double d = w.distanceTo(mob.position());
        if (ParaRallyRules.improved(best, d)) {
            best = d;
            sinceProgress = 0;
        } else {
            sinceProgress++;
        }
        // code review 8.4 L3: a climb that ended while following is not looked at here (a failed one leaves him stuck: the
        // stuck path below stops him and tells the owner) - taken so it does not stay in ParaClimb's table
        ParaClimb.takeResult(mob.getUUID());
        if (sinceProgress >= ParaRallyRules.CLIMB_AFTER) {
            if (sinceProgress % 10 == 0 && ParaClimb.tryStart(level, mob, w.x, w.z)) return;
            if (!ParaRallyRules.stuck(sinceProgress) && ParaClimb.swimTo(mob, w.x, w.z)) return;
        }
        if (ParaRallyRules.stuck(sinceProgress)) {
            mob.getNavigation().stop();
            long now = level.getGameTime();
            if (now - toldAt >= TELL_EVERY) {
                toldAt = now;
                ParaBoarding.tell(level, p.getUUID(), "para.radaraddon.follow.stuck", mob.getDisplayName());
                ParaJumps.log("%s cannot find a way to his owner (%.0f blocks) - stopped, owner told", mob.getStringUUID(), d);
            }
            if (sinceProgress > ParaRallyRules.STUCK_TICKS + TELL_EVERY) {               // try again later
                best = Double.MAX_VALUE;
                sinceProgress = 0;
            }
            return;
        }
        if (--nextPath > 0) return;
        nextPath = 10;
        if (d > ParaRallyRules.LEG) {
            double[] l = ParaRallyRules.leg(mob.getX(), mob.getZ(), w.x, w.z);
            int y = LoadedBlocks.height(level, Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, (int) Math.floor(l[0]), (int) Math.floor(l[1]));
            mob.getNavigation().moveTo(l[0], y == LoadedBlocks.NOT_LOADED ? mob.getY() : y, l[1], ParaRallyRules.JOG);
        } else {
            mob.getNavigation().moveTo(p, 1.1);
        }
    }

    @Override
    public void stop() {
        mob.getNavigation().stop();
    }
}
