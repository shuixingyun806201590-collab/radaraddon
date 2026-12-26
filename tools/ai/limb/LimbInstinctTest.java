package com.yourname.radaraddon.limb;

import java.util.Arrays;

/** Pure Java checks for the production attention, windup clock and impact envelope. */
public final class LimbInstinctTest {
    private static int checks;

    private static void check(boolean valid, String label) {
        checks++;
        if (!valid) throw new AssertionError(label);
    }

    private static void group() {
        LimbInstinctWatch watch = new LimbInstinctWatch();
        int samples = 0, sampled = 0;
        for (long tick = 0; tick < 100; tick++) {
            int count = 0;
            for (long arm = 0; arm < 8; arm++) {
                if (watch.sample(tick)) {
                    samples++;
                    sampled |= 1 << arm;
                }
                if (watch.claim(arm, tick) >= 0) count++;
            }
            check(count == 2, "two responders");
        }
        check(samples == 20, "one search per hull per five ticks");
        check(sampled == 255, "rotate across all arms after misses");
        check(watch.claim(7, 100) < 0, "retain slots despite reversed tick order");
        check(watch.claim(1, 100) == 1, "slot stable");
        check(watch.claim(7, 101) == 0, "replace arm now busy");
        check(watch.claim(0, 0) == 0, "reset leases after clock rollback");
    }

    private static void look() {
        for (int slot = 0; slot < 2; slot++) {
            for (int seed = -15; seed <= 15; seed++) {
                LimbInstinctMotion arm = new LimbInstinctMotion();
                int delay = 0;
                while (delay < 11 && !arm.notice(15, slot, seed, delay)) delay++;
                check(slot == 0 ? delay >= 4 && delay <= 6 : delay >= 7 && delay <= 10, "notice delay");
                check(arm.breath() > 0 && arm.breath() <= 0.11F, "gentle flex");
                check(!arm.notice(16, slot, seed, delay + 1), "changing subject restarts delay");
                check(!arm.notice(16, slot, seed, delay + 7), "new idle period restarts delay");
                arm.ignore();
                check(arm.breath() == 0, "unfocused claw");
            }
        }
        for (int facing = 0; facing < 4; facing++) {
            for (float angle : new float[]{-180, -80.5F, 0, 30, 90, 149, 180}) {
                LimbInstinctMotion arm = new LimbInstinctMotion();
                for (int tick = 0; tick < 20; tick++) arm.notice(5, 1, 7, tick);
                int[][] h = LimbKinematics.mounted(new int[][]{{1,0,0,1},{3,0,0,1},{5,0,0,1,LimbKinematics.WIDE_DOWN}}, angle);
                for (double turn : new double[]{0, -15, 15, 179, -179}) {
                    double[] v = LimbKinematics.rotateYaw(LimbKinematics.forward(facing), angle + turn);
                    double[] intent = new double[6];
                    arm.glance(facing, LimbKinematics.mountYaw(h), h, intent, v[0], 1, v[2]);
                    double sum = intent[1] + intent[3] + intent[5];
                    check(Math.abs(sum - (Math.abs(turn) > 160 ? 30 : turn)) < 1.0e-5, "installation yaw and rear hysteresis");
                    check(intent[0] > 0 && intent[4] == 0, "honour one-way hinge");
                }
            }
        }
    }

    private static void swing() {
        LimbInstinctMotion arm = new LimbInstinctMotion();
        for (int seed = -30; seed < 30; seed++) {
            int clock = -LimbInstinctMotion.windupTicks(seed);
            int elapsed = 0;
            while (arm.anticipate(++clock)) elapsed++;
            check(elapsed >= 3 && elapsed <= 5 && clock == 1 && !arm.charging(), "windup guards strike clock");
        }
        for (int sign : new int[]{-1, 1}) {
            for (int n : new int[]{2, 6, 16, 40}) {
                double[] measured = new double[n], request = new double[n];
                arm.pose(measured, request, 0);
                measured[n - 2] = sign * 5;
                arm.impact(1);
                for (int t = 0; t <= 6; t++) {
                    Arrays.fill(request, 0);
                    arm.pose(measured, request, t + 1);
                    double extra = (request[n - 2] - measured[n - 2]) * sign;
                    if (t < 3) check(extra >= 4 && extra <= 8, "short, signed follow-through");
                    if (t == 4) check(extra < 0, "rebound");
                    if (t == 6) check(!arm.rebounding() && request[n - 2] == 0, "hand back to IK");
                    check(measured[n - 2] == sign * 5, "doesn't overwrite servo");
                }
            }
        }
        double[] still = {0, 0}, request = {14, 0};
        arm.pose(still, request, 30);
        arm.impact(31);
        arm.pose(still, request, 31);
        check(!arm.rebounding() && request[0] == 14, "no fictitious impact if blocked");
        arm.impact(32);
        arm.anticipate(-2);
        arm.cancel();
        check(!arm.rebounding() && !arm.charging(), "new task clears reflexes");
    }

    private static void spring() {
        for (double speed : new double[]{150, 540, 745}) {
            for (int sign : new int[]{-1, 1}) {
                int[][] h = {{1, 0, 0, 1}};
                LimbJointMotion solver = new LimbJointMotion(1);
                LimbInstinctMotion arm = new LimbInstinctMotion();
                solver.pose.geometry(0, h, new double[]{0.5, 0.5, 2.95});
                double[] current = {-75 * sign, 0};
                double peak = 0, contact = 0;
                for (int t = 0; t < 10; t++) {
                    if (t == 2) {
                        contact = current[0];
                        arm.impact(t);
                    }
                    solver.desired[0] = t < 2 ? 75 * sign : contact;
                    arm.pose(current, solver.desired, t);
                    int mode = arm.rebounding() ? LimbJointMotion.REBOUND : LimbJointMotion.STRIKE;
                    current = solver.step(t, h, current, mode, speed, 1, 1, (a,b,r,m,o) -> o[0] = m, null);
                    if (t >= 2) peak = Math.max(peak, sign * (current[0] - contact));
                }
                check(peak >= 4 && peak <= 8, "actual spring overshoot at " + speed);
                check(Math.abs(current[0] - contact) < 0.2, "actual spring recovery at " + speed);
            }
        }
    }

    public static void main(String[] args) {
        group();
        look();
        swing();
        spring();
        System.out.println("LimbInstinctTest OK " + checks);
    }
}
