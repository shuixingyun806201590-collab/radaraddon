package com.yourname.radaraddon.limb;

import com.yourname.radaraddon.limb.core.CoreLeg;
import com.yourname.radaraddon.limb.core.CorePose;
import java.util.Arrays;

/** No game or blueprint required. Compare the planner, IK, capsule and carried cells
 * against an independent rigid yaw of the old, cardinal assembly about the base centre. */
public final class LimbMountTest {
    private static final float[] ANGLES = {0, 45, -45, 135, -135, 90, -90, -180, 180, 13.625f, -72.875f};
    private static int checks;
    private static double maxError, maxIK;

    private static void check(boolean valid, String reason) {
        checks++;
        if (!valid) throw new AssertionError(reason);
    }

    private static void near(double actual, double expected, String what) {
        double error = Math.abs(actual - expected);
        maxError = Math.max(error, maxError);
        check(error < 1e-7, what + " got " + actual + " expected " + expected);
    }

    private static void vector(double[] actual, double[] expected, String what) {
        for (int i = 0; i < 3; i++) near(actual[i], expected[i], what);
    }

    private static double[] rotate(double[] v, double angle, double centre) {
        double r = Math.toRadians(angle), a = v[0] - centre, b = v[2] - centre;
        return new double[]{centre + a * Math.cos(r) - b * Math.sin(r), v[1],
                centre + a * Math.sin(r) + b * Math.cos(r)};
    }

    private static double[] carry(int f, int[][] h, double[][] pose, int j, double[] cell) {
        return LimbKinematics.carry(pose, h, f, j, cell[0], cell[1], cell[2]);
    }

    private static LimbSlide extension(int n, boolean extend) {
        LimbSlide slide = new LimbSlide();
        byte[] groups = new byte[n - 1];
        int[] mm = new int[n - 1];
        Arrays.fill(groups, (byte) 1);
        for (int j = 0; j < mm.length; j++) mm[j] = extend ? 385 + 113 * j : 0;
        slide.configure(groups);
        slide.apply(mm);
        return slide;
    }

    private static void arm(int f, float angle, boolean extend) {
        int[][] raw = {{1,0,0,1,2}, {4,1,0,2,1}, {9,-1,1,3}, {15,0,-1,5}};
        int[] claw = {22, 1, 1};
        double[] q = {22,13, -37,-12, 35,9, -46,-9};
        int n = raw.length, last = n - 1;
        LimbSlide slide = extension(n, extend);
        int[][] mounted = LimbKinematics.mounted(raw, angle);
        int[][] cardinal = slide.geometry(raw), h = slide.geometry(mounted);
        near(LimbKinematics.mountYaw(h), angle, "offset survived extension");
        check(raw[0].length == 5 && raw[0][4] == LimbKinematics.WIDE_UP, "original row preserved");
        check(Arrays.deepEquals(LimbKinematics.rest(f, mounted), LimbKinematics.rest(f, raw)), "disassembly cells");
        double[][] pose = LimbKinematics.solve(f, h, q);
        double[][] plain = LimbKinematics.solve(f, cardinal, q);
        if (angle == 0) check(Arrays.deepEquals(pose, plain) && mounted == raw, "zero keeps original path");
        check(Arrays.deepEquals(LimbKinematics.solve(f, LimbKinematics.mounted(h, 0), q), plain), "undo yaw");
        double[] grip = LimbTentacleIK.gripRest(f, claw), axis = LimbKinematics.forward(f);
        double[] centre = grip.clone(), extended = grip.clone();
        for (int k = 0; k < 3; k++) {
            centre[k] -= axis[k] * LimbTentacleIK.GRIP_AHEAD;
            extended[k] += axis[k] * slide.extension();
        }
        double[][] w = new double[n][], up = new double[n][], right = new double[n][];
        double[] tip = LimbTentacleIK.axes(f, h, q, extended, w, up, right, null);
        double[] actual = carry(f, h, pose, last, grip);
        vector(actual, rotate(carry(f, cardinal, plain, last, grip), angle, .5), "base-centred rotation");
        vector(tip, actual, "IK grip follows rendered cell");
        LimbCapsulePose capsule = new LimbCapsulePose(n);
        capsule.geometry(f, h, extended);
        capsule.solve(q);
        vector(capsule.point[n], carry(f, h, pose, last, centre), "capsule ends at claw centre");
        for (int j = 0; j < n; j++) {
            vector(w[j], carry(f, h, pose, j, LimbKinematics.pivot(f, raw[j])), "rendered hinge");
            vector(capsule.point[j], w[j], "capsule hinge");
            vector(capsule.axes[2 * j], right[j], "pitch axis");
            for (int k = 0; k < 3; k++) near(capsule.axes[2 * j + 1][k], -up[j][k], "yaw axis");
        }
        double[] r = capsule.axes[2 * last], u = capsule.axes[2 * last + 1];
        double pitch = Math.toRadians(q[2 * last]);
        for (int k = 0; k < 3; k++) {
            int a = (k + 1) % 3, b = (k + 2) % 3;
            double facing = (r[a] * u[b] - r[b] * u[a]) * Math.cos(pitch) - u[k] * Math.sin(pitch);
            near(facing, tip[k + 3], "capsule tool orientation");
            near(actual[k] - capsule.point[n][k], facing * LimbTentacleIK.GRIP_AHEAD, "physical claw direction");
        }
        double[] direction = Arrays.copyOfRange(tip, 3, 6);
        for (boolean second : new boolean[]{false, true}) {
            double[] seek = q.clone();
            seek[0] -= 4;
            seek[3] += 3;
            double error = second ? new LimbTentacleIK2().motion(f, h, extended, seek, actual, direction,
                    null, null, null, null, true, false, false, true)
                    : LimbTentacleIK.solve(f, h, extended, seek, actual, direction);
            maxIK = Math.max(maxIK, error);
            check(error < .005, "IK reacquires rotated grip " + error);
        }
    }

    private static void leg(int f, float angle, int n, boolean extend) {
        int[] joints = new int[n], foot = {1 + 3 * n, 0, 0};
        for (int i = 0; i < n; i++) joints[i] = 1 + 3 * i;
        int[][] raw = LimbKinematics.lineHinges(joints);
        int[][] mount = LimbKinematics.mounted(raw, angle), h = extension(n, extend).geometry(mount);
        double[] base = {34, 64, -12};
        CoreLeg leg = new CoreLeg(base, f, h, foot, false);
        double[] expectedForward = rotate(new double[]{0, 0, 1}, 90 * f + angle, 0);
        vector(leg.fwd, expectedForward, "core facing");
        vector(leg.hip, translated(base, rotate(LimbKinematics.pivot(f, raw[0]), angle, .5)), "core hip");
        // footNow reads the unextended assembly cell. The carried pose accounts for all upstream travel.
        double[] cell = LimbLeg.of(f, mount, foot).foot;
        for (double yaw : new double[]{0, -13, 13}) {
            double[] t = leg.neutral();
            double[] along = rotate(expectedForward, yaw, 0);
            t[0] = leg.hip[0] + along[0] * leg.standOut;
            t[2] = leg.hip[2] + along[2] * leg.standOut;
            CorePose solution = leg.solve(t);
            near(solution.yaw, yaw, "relative hip yaw");
            double[] q = new double[2 * n];
            q[1] = solution.yaw;
            for (int j = 0; j < n; j++) q[2 * j] = solution.pitch[j];
            double[][] pose = LimbKinematics.solve(f, h, q);
            vector(translated(base, carry(f, h, pose, n - 1, cell)), solution.foot, "core / rendered contact");
            for (int j = 0; j < n; j++) {
                double[] joint = carry(f, h, pose, j, LimbKinematics.pivot(f, raw[j]));
                vector(translated(base, joint), solution.points[j], "core / rendered knee");
            }
        }
    }

    private static double[] translated(double[] a, double[] b) {
        return new double[]{a[0] + b[0], a[1] + b[1], a[2] + b[2]};
    }

    private static void cross(int facing, int n, float diagonal, boolean mixed) {
        float[] angles = {diagonal, -diagonal, 180 - diagonal, diagonal - 180};
        int[] facings = {facing, facing, facing, facing};
        int[][][] mounts = new int[4][][];
        LimbLeg[] legs = new LimbLeg[4];
        double[][] hips = new double[4][];
        for (int i = 0; i < 4; i++) {
            int quarter = mixed ? (i % 2 == 0 ? 1 : -1) : 0;
            facings[i] = Math.floorMod(facing + quarter, 4);
            float offset = angles[i] - quarter * 90;
            int[][] h = LimbKinematics.mounted(LimbKinematics.lineHinges(n == 2 ? new int[]{1,4} : new int[]{1,4,7}), offset);
            mounts[i] = h;
            legs[i] = LimbLeg.of(facings[i], h, new int[]{1 + 3 * n,0,0});
            hips[i] = legs[i].hip;
            double[] along = rotate(new double[]{0,0,1}, 90 * facing + angles[i], 0);
            double[] hold = LimbWalkPlan.holdOffset(facings[i], new double[]{along[0], along[2]}, offset);
            near(hold[0], -1, "mounted hold longitudinal");
            near(hold[1], 0, "mounted hold lateral");
        }
        double[] com = {.5, .5};
        check(LimbWalkPlan.standMargin(facings, hips, legs, com) > 0, "stable X");
        LimbWalkPlan plan = LimbWalkPlan.of(LimbGait.TROT, 2, facing, facings, hips, legs, com);
        check(plan.ok(), "walkable X");
        check(Arrays.equals(plan.dir, new int[]{1,1,-1,-1}), "two legs point rearward");
        LimbWalkPlan spin = LimbWalkPlan.spin(LimbGait.TROT, facing, facings, hips, legs, new double[]{.55, .43}, 12);
        check(spin.ok(), "spin X");
        LimbWalkPlan fast = LimbWalkPlan.of(LimbGait.TROT, 5, facing, facings, hips, legs, com);
        check(fast.ok(), "fast walk X");
        for (int i = 0; i < 4; i++) {
            LimbGaitParams g = plan.params(i);
            double expectedTurn = Math.IEEEremainder(angles[i], 180);
            near(g.copy().mountTurn(), expectedTurn, "copy preserves angle");
            near(LimbWalkPlan.framed(new LimbGaitParams(), g).mountTurn(), expectedTurn, "stand uses same frame");
            double a = Math.toRadians(angles[i]), cf = Math.cos(a), sr = Math.sin(a);
            near(LimbLegControl.footAlong(g), g.along + cf * g.out, "pitch plane");
            double[] o = LimbLegControl.outAt(g, 1, legs[i]);
            near(o[0], cf * g.out, "forward offset");
            near(o[1], sr * g.out, "lateral offset");
            check(g.stride > 0 && g.stride <= g.strideMax, "reachable stride");
            LimbGaitParams sprint = fast.params(i);
            double[] prev = null;
            double cap = LimbGait.jointTickMax(5, legs[i].size());
            for (double dt = 0; dt < sprint.cycleTicks + .25; dt += .25) {
                double[] q = LimbGait.targets(sprint, 12 * sprint.cycleTicks + dt, -1, legs[i], n);
                if (prev != null) {
                    for (int j = 0; j < q.length; j++) {
                        check(4 * Math.abs(q[j] - prev[j]) <= cap + 1e-7, "fast gait within servo rate");
                    }
                }
                prev = q;
            }
            for (double path : new double[]{0, 11, -11, 20, -20}) {
                g.yaw = path;
                for (double t : new double[]{.02, .25, .5, .75, .98}) {
                    double clock = (12 + t * g.duty - g.phase) * g.cycleTicks;
                    double[] q = LimbGait.targets(g, clock, -1, legs[i], n);
                    double[][] pose = LimbKinematics.solve(facings[i], mounts[i], q);
                    double[] actual = carry(facings[i], mounts[i], pose, n - 1, legs[i].foot);
                    double step = (.5 - t) * g.stride, yaw = Math.toRadians(path);
                    double[] expect = rotate(new double[]{-o[1] - step * Math.sin(yaw), -g.height,
                            o[0] + step * Math.cos(yaw)}, 90 * facing, 0);
                    vector(actual, translated(hips[i], expect), "legacy stance FK " + diagonal + " n=" + n + " step=" + step
                            + " path=" + path + " q=" + Arrays.toString(q));
                }
            }
            LimbGaitParams p = spin.params(i);
            double x = p.out + p.spinOut;
            double[] pivot = LimbGait.spinFromPivot(p, p.spinOut);
            near(pivot[0], p.along + cf * x - p.spinAlong, "spin forward radius");
            near(pivot[1], p.side + sr * x - p.spinSide, "spin lateral radius");
            for (double rate : new double[]{-5, 5}) {
                p.spin = rate;
                double th = .5 * Math.toRadians(rate) * p.cycleTicks * p.duty / 20;
                double[] landing = LimbGait.spinLanding(p, 1);
                near(landing[0], p.spinAlong - p.along + pivot[0] * Math.cos(th) - pivot[1] * Math.sin(th), "spin forward");
                near(landing[1], p.spinSide - p.side + pivot[1] * Math.cos(th) + pivot[0] * Math.sin(th), "spin lateral");
                double[] q = LimbGait.targets(p, (12 - p.phase) * p.cycleTicks, -1, legs[i], n);
                double[][] pose = LimbKinematics.solve(facings[i], mounts[i], q);
                double[] expect = rotate(new double[]{-landing[1], -p.height, landing[0]}, 90 * facing, 0);
                vector(carry(facings[i], mounts[i], pose, n - 1, legs[i].foot), translated(hips[i], expect), "spin FK");
            }
        }
    }

    public static void main(String[] args) {
        check(LimbKinematics.validMount(Float.NaN) == 0 && LimbKinematics.validMount(Float.POSITIVE_INFINITY) == 0,
                "invalid mount");
        check(LimbKinematics.validMount(-999) == -180 && LimbKinematics.validMount(999) == 180, "mount bounds");
        for (int f = 0; f < 4; f++) {
            for (int n = 2; n <= 3; n++) {
                cross(f, n, 45, false);
                cross(f, n, 13.625f, true);
                cross(f, n, 72.875f, true);
            }
            for (float angle : ANGLES) {
                for (boolean extend : new boolean[]{false, true}) {
                    arm(f, angle, extend);
                    for (int n = 2; n <= 4; n++) leg(f, angle, n, extend);
                }
            }
        }
        System.out.println("LimbMountTest OK " + checks + " max FK error " + maxError + " max IK error " + maxIK);
    }
}
