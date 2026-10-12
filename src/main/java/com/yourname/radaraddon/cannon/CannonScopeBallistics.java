package com.yourname.radaraddon.cannon;

import com.yourname.radaraddon.firecontrol.FireControlSolver;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
import com.yourname.radaraddon.firecontrol.FireControlSolution;

/**
 * 炮镜零位弹道：水平射程（格）→ 所需仰角密位（NATO 6400）。
 * 同高目标、CBC 同构求解。
 */
public final class CannonScopeBallistics {

    /** 固定密位档：0 / 50 / … / 400 / 500 格 */
    public static final int[] RANGE_STEPS = {
            0, 50, 100, 150, 200, 250, 300, 350, 400, 500
    };

    public static final int RANGE_MIN = 0;
    public static final int RANGE_MAX = 500;

    private CannonScopeBallistics() {}

    public static int[] rangeSteps() {
        return RANGE_STEPS.clone();
    }

    public static int stepCount() {
        return RANGE_STEPS.length;
    }

    public static int rangeAtIndex(int index) {
        int i = Mth.clamp(index, 0, RANGE_STEPS.length - 1);
        return RANGE_STEPS[i];
    }

    public static int indexOfRange(int range) {
        int best = 0;
        int bestD = Integer.MAX_VALUE;
        for (int i = 0; i < RANGE_STEPS.length; i++) {
            int d = Math.abs(RANGE_STEPS[i] - range);
            if (d < bestD) {
                bestD = d;
                best = i;
            }
        }
        return best;
    }

    public static int clampRange(int range) {
        return RANGE_STEPS[indexOfRange(range)];
    }

    /** dir &gt; 0 升档，&lt; 0 降档 */
    public static int stepRange(int current, int dir) {
        int i = indexOfRange(current) + (dir > 0 ? 1 : dir < 0 ? -1 : 0);
        return rangeAtIndex(i);
    }

    public static double degToMil(double pitchDeg) {
        return pitchDeg * (6400.0 / 360.0);
    }

    public static double elevationDeg(double charge, double gravity, double drag, boolean quadratic, int range) {
        int r = clampRange(range);
        if (r <= 0) return 0;
        Vec3 gun = Vec3.ZERO;
        Vec3 tgt = new Vec3(0, 0, r);
        FireControlSolution sol = FireControlSolver.solveCbc(
                gun, Vec3.ZERO, tgt, Vec3.ZERO, charge, gravity, drag, quadratic);
        if (sol == null || !sol.ok()) return 0;
        return sol.pitchDeg();
    }

    public static double elevationMil(double charge, double gravity, double drag, boolean quadratic, int range) {
        return degToMil(elevationDeg(charge, gravity, drag, quadratic, range));
    }

    public static float[] buildMilTable(double charge, double gravity, double drag, boolean quadratic) {
        float[] mils = new float[RANGE_STEPS.length];
        for (int i = 0; i < RANGE_STEPS.length; i++) {
            mils[i] = (float) elevationMil(charge, gravity, drag, quadratic, RANGE_STEPS[i]);
        }
        return mils;
    }

    public static float milAt(float[] table, int range) {
        if (table == null || table.length == 0) return 0f;
        int idx = indexOfRange(range);
        if (idx >= table.length) idx = table.length - 1;
        return table[idx];
    }

    public static float pxPerMil(int screenHeight, float verticalFovDeg) {
        float fov = Mth.clamp(verticalFovDeg, 5f, 170f);
        double tanHalf = Math.tan(Math.toRadians(fov * 0.5));
        if (tanHalf < 1e-4) tanHalf = 1e-4;
        return (float) (Math.max(1, screenHeight) * Math.PI / (6400.0 * tanHalf));
    }

    public static int aimOffsetPx(float mil, int screenHeight, float verticalFovDeg) {
        return Math.round(mil * pxPerMil(screenHeight, verticalFovDeg));
    }
}
