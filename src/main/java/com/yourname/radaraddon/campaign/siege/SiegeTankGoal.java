package com.yourname.radaraddon.campaign.siege;

/**
 * PL-016 S5 (user 11-12: "坦克在城区里面动弹不得 ... 就是不想动"): where a town's defending platoon drives. Its sector's seed was its
 * only goal: once there it stood still, and a T-72 only fights what it has seen - in a town a player is behind a house most of the
 * time (the planner's hunt for an unseen enemy was never built, GV-12d), so the defenders sat at their seeds for the whole siege.
 * Now a platoon goes for the nearest player on the ground in its town within {@link #REACT} of it (its route ends near him: the nav
 * snaps a goal inside a house to the street, and the fight takes over once he is seen); with none, it holds its sector's seed. The
 * goal follows its player only once he has moved {@link #RETARGET} from it, so a walking player does not cost a new route every
 * second. Pure Java, top-level.
 */
public final class SiegeTankGoal {
    /** A platoon goes for a player on the ground in its town this close to its lead (metres). */
    public static final double REACT = 160.0;
    /** The goal moves with its player only once he is this far from it (metres). */
    public static final double RETARGET = 12.0;

    private SiegeTankGoal() {
    }

    /** The player (index) the platoon at (lx, lz) goes for: the nearest of those it may hunt within {@link #REACT}; -1 none. */
    public static int hunt(double lx, double lz, double[] px, double[] pz, boolean[] may, int np) {
        int best = -1;
        double bd = REACT;
        for (int i = 0; i < np; i++) {
            if (may != null && !may[i]) continue;
            double d = Math.hypot(px[i] - lx, pz[i] - lz);
            if (d <= bd) {
                bd = d;
                best = i;
            }
        }
        return best;
    }

    /** Whether a goal at (oldX, oldZ) moves to (x, z): it had none, or its player went more than {@link #RETARGET} from it. */
    public static boolean retarget(double oldX, double oldZ, double x, double z) {
        return Double.isNaN(oldX) || Double.isNaN(oldZ) || Math.hypot(x - oldX, z - oldZ) > RETARGET;
    }
}
