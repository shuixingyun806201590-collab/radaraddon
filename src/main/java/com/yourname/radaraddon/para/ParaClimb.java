package com.yourname.radaraddon.para;

import com.yourname.radaraddon.world.LoadedBlocks;
import net.minecraft.core.BlockPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.block.state.BlockState;

import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;
import java.util.UUID;

/**
 * PA-3 (card 3.8, user 11-18 8.2-2): a paratrooper climbs a wall 2..4 blocks high that vanilla pathing will not take - out of
 * the water onto a bank, or over a wall on land. Straight up by velocity ({@code setDeltaMovement}, about 3 blocks / s, fall
 * distance cleared), a step onto the top, never a teleport, never {@code setNoGravity} (it would be saved); only loaded chunks
 * are read; his path is stopped meanwhile. Given up after {@link ParaRallyRules#climbTimeout} ticked ticks. The synced act is
 * {@link ParaJumpAct#CLIMB} while he climbs. Server thread. Top-level.
 */
public final class ParaClimb {
    public static final int NONE = -1, DONE = 0, FAILED = 1;
    private static final Map<UUID, ParaClimbState> CLIMBS = new HashMap<>();
    private static final Map<UUID, Integer> RESULTS = new HashMap<>();

    private ParaClimb() {}

    public static boolean climbing(UUID id) {
        return CLIMBS.containsKey(id);
    }

    /** How his last climb ended (DONE / FAILED), once; NONE if none ended since the last ask. */
    public static int takeResult(UUID id) {
        Integer r = RESULTS.remove(id);
        return r == null ? NONE : r;
    }

    static boolean clear(ServerLevel level, BlockPos p) {
        BlockState s = LoadedBlocks.state(level, p);
        return s != null && s.getCollisionShape(level, p).isEmpty() && s.getFluidState().isEmpty();
    }

    /**
     * Looks at the wall one block ahead toward (tx, tz) - along the main axis of the way, then along the other one if the way
     * has some of it (container 11-18: a bank across the corner) - and starts the climb when it is 2..4 high with a top he can
     * stand on.
     */
    public static boolean tryStart(ServerLevel level, ParatrooperEntity t, double tx, double tz) {
        if (climbing(t.getUUID())) return true;
        double dx = tx - t.getX(), dz = tz - t.getZ();
        if (dx * dx + dz * dz < 0.25) return false;
        boolean xMain = Math.abs(dx) >= Math.abs(dz);
        if (tryAxis(level, t, xMain ? (int) Math.signum(dx) : 0, xMain ? 0 : (int) Math.signum(dz), tx, tz)) return true;
        double minor = xMain ? dz : dx;
        return Math.abs(minor) >= 0.5 && tryAxis(level, t, xMain ? 0 : (int) Math.signum(dx), xMain ? (int) Math.signum(dz) : 0, tx, tz);
    }

    /**
     * In water with no bank right ahead: straight at (tx, tz) this tick. A swimming path stops a block or two short of a
     * bank too high to step on (container 11-18: 1 block of water between him and the bank, never climbed, LOST). Only in
     * water - on land a straight walk could take him over an edge; there the path itself ends at the wall.
     */
    public static boolean swimTo(ParatrooperEntity t, double tx, double tz) {
        if (!t.isInWater() || climbing(t.getUUID())) return false;
        double dx = tx - t.getX(), dz = tz - t.getZ(), d = Math.hypot(dx, dz);
        if (d < 0.5) return false;
        t.getNavigation().stop();
        t.getMoveControl().setWantedPosition(t.getX() + dx / d * 2, t.getY(), t.getZ() + dz / d * 2, ParaRallyRules.JOG);
        return true;
    }

    private static boolean tryAxis(ServerLevel level, ParatrooperEntity t, int sx, int sz, double tx, double tz) {
        if (sx == 0 && sz == 0) return false;
        BlockPos feet = t.blockPosition(), ahead = feet.offset(sx, 0, sz);
        int h = 0;
        for (int y = 0; y <= ParaRallyRules.MAX_CLIMB; y++) {
            BlockState s = LoadedBlocks.state(level, ahead.above(y));
            if (s == null) return false;
            if (s.getCollisionShape(level, ahead.above(y)).isEmpty()) break;
            h = y + 1;
        }
        boolean top = h > 0 && clear(level, ahead.above(h)) && clear(level, ahead.above(h + 1));
        for (int y = 2; top && y <= h + 1; y++) {                             // head room above him (water is fine)
            BlockState s = LoadedBlocks.state(level, feet.above(y));
            top = s != null && s.getCollisionShape(level, feet.above(y)).isEmpty();
        }
        if (!ParaRallyRules.climbable(h, top)) return false;
        CLIMBS.put(t.getUUID(), new ParaClimbState(level.dimension(), sx, sz, feet.getY() + h, ParaRallyRules.climbTimeout(h)));
        RESULTS.remove(t.getUUID());
        t.getNavigation().stop();
        t.setJumpAct(ParaJumpAct.CLIMB);
        ParaJumps.log("%s climbs a wall %d high at %s toward (%.1f, %.1f)", t.getStringUUID(), h, ahead.toShortString(), tx, tz);
        return true;
    }

    /** Every tick (END): drives each climber - up the wall, the step onto it, or given up. Ticked ticks only. */
    public static void tickAll(MinecraftServer server) {
        for (Iterator<Map.Entry<UUID, ParaClimbState>> it = CLIMBS.entrySet().iterator(); it.hasNext(); ) {
            Map.Entry<UUID, ParaClimbState> en = it.next();
            ParaClimbState st = en.getValue();
            ServerLevel level = server.getLevel(st.dim);
            Entity e = level == null ? null : level.getEntity(en.getKey());
            if (level != null && e == null) continue;                          // not loaded: paused
            if (!(e instanceof ParatrooperEntity t) || !t.isAlive() || t.isPassenger()) {
                it.remove();
                RESULTS.put(en.getKey(), FAILED);
                if (e instanceof ParatrooperEntity t2) t2.setJumpAct(ParaJumpAct.NONE);
                continue;
            }
            if (!level.isPositionEntityTicking(t.blockPosition())) continue;
            st.ticked++;
            t.getNavigation().stop();
            t.fallDistance = 0;
            if (t.getY() >= st.topY + 0.1) {
                t.setDeltaMovement(st.dirX * ParaRallyRules.CLIMB_STEP, 0.05, st.dirZ * ParaRallyRules.CLIMB_STEP);
                it.remove();
                RESULTS.put(en.getKey(), DONE);
                t.setJumpAct(ParaJumpAct.NONE);
                ParaJumps.log("%s over the wall (top %d) in %d t", t.getStringUUID(), st.topY, st.ticked);
                continue;
            }
            if (st.ticked > st.timeout) {
                it.remove();
                RESULTS.put(en.getKey(), FAILED);
                t.setJumpAct(ParaJumpAct.NONE);
                ParaJumps.log("%s gave the climb up after %d t (at y %.2f, top %d)", t.getStringUUID(), st.ticked, t.getY(), st.topY);
                continue;
            }
            t.setDeltaMovement(st.dirX * ParaRallyRules.CLIMB_IN, ParaRallyRules.CLIMB_UP, st.dirZ * ParaRallyRules.CLIMB_IN);
        }
    }

    public static void forget(UUID id) {
        CLIMBS.remove(id);
        RESULTS.remove(id);
    }

    public static void clear() {
        CLIMBS.clear();
        RESULTS.clear();
    }
}
