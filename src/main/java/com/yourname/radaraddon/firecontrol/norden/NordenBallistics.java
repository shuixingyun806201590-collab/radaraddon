package com.yourname.radaraddon.firecontrol.norden;

import com.yourname.radaraddon.munition.BombBallistics;
import com.yourname.radaraddon.munition.BombReleaseKinematics;

/**
 * Norden bombsight (NB-1) fall solver: where a rack bomb released this tick really lands. It replays the server's own schedule
 * for a dropped bomb, tick for tick, instead of a vacuum parabola or the CCRP basket (BombReleaseSolver is a gameplay gate):
 * <ol>
 * <li>Release ({@code BombDropSafe.finishDrop}): spawn at the rack drop point ({@code RackVsLaunch.resolveBombDrop}: 0.15 along the
 * facing, 0.55 under the rack, shipyard to world), velocity = {@link BombReleaseKinematics#releaseVelocity}.</li>
 * <li>Each entity tick (AbstractArrow + {@code BombAero}): move by the velocity the tick started with, then the velocity becomes one
 * {@link BombBallistics#step} at the new height (quadratic drag by class, 9.81 m/s^2, thinning air).</li>
 * <li>Level tick END ({@code BreadMissileVsSafety.tickLaunchNoclip}): {@link BombReleaseKinematics#NOCLIP_GRAVITY} more while the bomb
 * is younger than {@link BombReleaseKinematics#NOCLIP_TICKS}; from age 0 when released in a block-entity tick
 * ({@link #PHASE_BLOCK_ENTITY}, the bombsight's own release), from age 1 when added before the entity loop ({@link #PHASE_BEFORE_ENTITIES}).</li>
 * <li>Impact: the arrow clips its move segment against blocks, so the bomb lands where the segment crosses the target's top face.</li>
 * </ol>
 * Units: blocks, blocks/tick, ticks. No Minecraft types, no randomness, no allocation per call beyond the result. Top-level class.
 */
public final class NordenBallistics {
    /** Bomb added from a block-entity tick: gets the level-END no-clip gravity at age 0 already. */
    public static final int PHASE_BLOCK_ENTITY = 0;
    /** Bomb added before the entity loop (packet handler, scheduled block tick, redstone neighbour update): ticks the same tick. */
    public static final int PHASE_BEFORE_ENTITIES = 1;
    /** Longest fall followed (two minutes). */
    public static final int MAX_TICKS = 2400;

    private NordenBallistics() {}

    /**
     * Impact of a bomb released now: spawn (world, blocks), platform = aircraft point velocity at the spawn (blocks/tick), down =
     * ship down axis, hang = rack hang direction (units, world), k0 = drag class ({@code BombDrag.k0}), targetY = top face of the
     * target block. Null when it does not reach that height within {@link #MAX_TICKS} (released below it, or climbing away).
     */
    public static NordenImpact release(double[] spawn, double[] platform, double[] down, double[] hang, double k0, double targetY,
            int phase) {
        double[] v = new double[3];
        BombReleaseKinematics.releaseVelocity(platform, down, hang, v);
        return fall(spawn[0], spawn[1], spawn[2], v, k0, targetY, phase);
    }

    /** Fall from a spawn state with the release velocity v0 already built (blocks/tick). v0 is not modified. */
    public static NordenImpact fall(double x, double y, double z, double[] v0, double k0, double targetY, int phase) {
        double vx = v0[0], vy = v0[1], vz = v0[2];
        double[] v = {vx, vy, vz};
        if (phase == PHASE_BLOCK_ENTITY && BombReleaseKinematics.noclipGravityAt(0)) v[1] -= BombReleaseKinematics.NOCLIP_GRAVITY;
        for (int age = 1; age <= MAX_TICKS; age++) {
            double ny = y + v[1];
            if (ny <= targetY && v[1] < 0) {
                double f = Math.max(0, Math.min(1, (targetY - y) / v[1]));
                return new NordenImpact(x + v[0] * f, targetY, z + v[2] * f, age - 1 + f, v[0], v[1], v[2]);
            }
            x += v[0];
            y = ny;
            z += v[2];
            BombBallistics.step(v, y, k0);
            if (BombReleaseKinematics.noclipGravityAt(age)) v[1] -= BombReleaseKinematics.NOCLIP_GRAVITY;
        }
        return null;
    }
}
