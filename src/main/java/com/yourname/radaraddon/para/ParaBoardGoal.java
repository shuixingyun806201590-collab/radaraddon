package com.yourname.radaraddon.para;

import com.yourname.radaraddon.crew.CrewSeats;
import com.yourname.radaraddon.hullwalk.HullDetour;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.level.pathfinder.Path;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import java.util.EnumSet;

/**
 * PA-1 (card 3.2, K2): the world leg of a boarding order - to the trooper's queue point / outside station. Around the hull by
 * its widened box's corners ({@link HullDetour}), near the hull steered straight (vanilla pathfinding beside a VS hull is
 * unreliable, TK-019), far away vanilla paths for the terrain. Only walks: getting on the carrier is decided at tick END by
 * {@link ParaBoarding}. Top-level.
 */
public final class ParaBoardGoal extends Goal {
    private final ParatrooperEntity mob;
    private int repath;

    public ParaBoardGoal(ParatrooperEntity mob) {
        this.mob = mob;
        setFlags(EnumSet.of(Flag.MOVE, Flag.LOOK, Flag.JUMP));
    }

    private ParaOrder order() {
        ParaOrder o = ParaBoarding.get(mob.getUUID());
        return o != null && !o.exit && o.phase == ParaOrder.WORLD && !mob.isPassenger() ? o : null;
    }

    @Override
    public boolean canUse() {
        return order() != null;
    }

    @Override
    public boolean canContinueToUse() {
        return order() != null;
    }

    @Override
    public void start() {
        repath = 0;
    }

    @Override
    public void stop() {
        mob.getNavigation().stop();
    }

    @Override
    public boolean requiresUpdateEveryTick() {
        return true;
    }

    @Override
    public void tick() {
        ParaOrder o = order();
        if (o == null || !(mob.level() instanceof ServerLevel level)) return;
        if (o.fileHold) {                                                    // single file (user 11-18): the one ahead is too close
            mob.getNavigation().stop();
            mob.getMoveControl().setWantedPosition(mob.getX(), mob.getY(), mob.getZ(), 0);
            if (o.ahead != null && level.getEntity(o.ahead) != null) mob.getLookControl().setLookAt(level.getEntity(o.ahead), 30, 30);
            return;
        }
        Vec3 goal = ParaBoarding.walkTarget(level, o);
        if (goal == null) return;
        Vec3 g = CrewSeats.stand(level, goal.x, goal.y + 0.5, goal.z);
        if (g != null && Math.abs(g.y - goal.y) <= 1.5) goal = g;
        Vec3 me = mob.position();
        double d = Math.hypot(goal.x - me.x, goal.z - me.z);
        mob.getLookControl().setLookAt(goal.x, goal.y + 1.5, goal.z);
        if (d <= 0.3) {
            mob.getNavigation().stop();
            return;
        }
        double speed = d > 4 ? 1.3 : 1.0;
        Vec3 aim = goal;
        AABB box = ParaBoarding.shipBox(level, o);
        double nearHull = Double.POSITIVE_INFINITY;
        if (box != null) {
            box = box.inflate(0.3, 0, 0.3);                                  // half a body: a line grazing the hull still rubs it
            if (!box.contains(goal.x, box.minY + 0.1, goal.z)) {
                double[][] way = HullDetour.around(new double[]{box.minX, box.minY, box.minZ}, new double[]{box.maxX, box.maxY, box.maxZ},
                        ParaRules.DETOUR_MARGIN, new double[]{me.x, me.y, me.z}, new double[]{goal.x, goal.y, goal.z});
                for (double[] w : way) {
                    if (Math.hypot(w[0] - me.x, w[1] - me.z) <= 1.0) continue;
                    Vec3 corner = CrewSeats.stand(level, w[0], box.minY, w[1]);
                    if (corner != null) aim = corner;
                    break;
                }
            }
            nearHull = Math.hypot(Math.max(0, Math.max(box.minX - me.x, me.x - box.maxX)), Math.max(0, Math.max(box.minZ - me.z, me.z - box.maxZ)));
        }
        if (nearHull < 12 || d < 5) {
            mob.getNavigation().stop();
            mob.getMoveControl().setWantedPosition(aim.x, aim.y, aim.z, speed);
            return;
        }
        if (--repath > 0 && !mob.getNavigation().isDone()) return;
        repath = 20;
        Path path = mob.getNavigation().createPath(BlockPos.containing(aim), 0);
        if (path != null) mob.getNavigation().moveTo(path, speed);
    }
}
