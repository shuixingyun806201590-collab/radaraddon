package com.yourname.radaraddon.sensor;

import java.util.Random;

/** Plan-table and step-budget checks for the new clutter walker. */
public final class RadarK2Plan {
    private RadarK2Plan() {}

    public static void main(String[] args) {
        StringBuilder bad = new StringBuilder();
        examples(bad);
        bounds(bad);
        if (bad.length() == 0) {
            System.out.println("PASS plan");
        } else {
            System.out.println(bad);
            System.exit(1);
        }
    }

    private static void examples(StringBuilder bad) {
        RadarQuery full = pencil(48, 0, 180);
        expect(bad, "B48N48", RadarKernelWork.clutterPlan(full, 48), 48, 1128, 23, 1, false, 16);
        RadarQuery six = pencil(48, 0, 22.5);
        expect(bad, "B48N6", RadarKernelWork.clutterPlan(six, 48), 6, 267, 44, 1, false, 16);
        RadarQuery mid = fan(24, 0, 180);
        expect(bad, "B24N24", RadarKernelWork.clutterPlan(mid, 48), 24, 276, 11, 2, true, 16);
        RadarQuery one = pencil(8, 3.75, 3);
        expect(bad, "B8N1", RadarKernelWork.clutterPlan(one, 48), 1, 7, 7, 1, false, 16);

        RadarQuery tight = fan(48, 0, 12);
        ClutterRayPlan fullFit = RadarKernelWork.clutterPlan(tight, 48);
        if (fullFit.decimated || fullFit.elSamples != 3 || fullFit.azStride != 1 || fullFit.full > fullFit.budget) {
            bad.append("full<=B not clear ").append(describe(fullFit)).append('\n');
        }
        RadarQuery collapse = fan(48, 0, 75);
        ClutterRayPlan folded = RadarKernelWork.clutterPlan(collapse, 48);
        if (folded.dwellBins > folded.budget || folded.full <= folded.budget
                || folded.elSamples != 1 || folded.azStride != 1 || !folded.decimated) {
            bad.append("elevation collapse ").append(describe(folded)).append('\n');
        }
        RadarQuery thin = fan(8, 0, 180);
        ClutterRayPlan stride = RadarKernelWork.clutterPlan(thin, 48);
        if (stride.azStride != 6 || stride.rays != 8 || !stride.decimated || stride.elSamples != 1) {
            bad.append("azimuth decimation ").append(describe(stride)).append('\n');
        }

        ClutterRayPlan circle = RadarKernelWork.clutterPlan(full, 48);
        double first = -1;
        double nearest = 1e9;
        for (int k = 1; k <= circle.stepsPerRay; k++) {
            double r = circle.rangeAt(k, 8000);
            nearest = Math.min(nearest, Math.abs(r - 5000));
            if (first < 0 && r >= 5000 && r <= 7000) first = r;
        }
        System.out.println("g=" + circle.growth);
        System.out.println("r0=5000 nearestSample=" + nearest + " firstInRing=" + first);
        printFar(bad, "B24", RadarKernelWork.clutterPlan(mid, 48));
        printFar(bad, "B8", stride);
        if (nearest < 8) bad.append("r0 closer than half a base step\n");
        if (first < 5000) bad.append("no sample inside the ring\n");
    }

    private static void bounds(StringBuilder bad) {
        SensorSnapshot sea = SensorSnapshot.empty(0);
        Random rnd = new Random(20261015L);
        int[] budgets = {8, 24, 48};
        double[] ranges = {1500, 4000, 8000};
        for (int n = 0; n < 2000; n++) {
            RadarQuery q = new RadarQuery();
            q.rayBudget = budgets[rnd.nextInt(budgets.length)];
            q.elPattern = rnd.nextBoolean() ? RadarQuery.EL_FAN : RadarQuery.EL_PENCIL;
            q.dwellPaint = rnd.nextBoolean();
            q.halfAzDeg = 4.0 + rnd.nextDouble() * 176.0;
            q.maxRange = ranges[rnd.nextInt(ranges.length)];
            q.oy = 80;
            q.seaLevel = 63;
            q.pitchDeg = 0;
            q.lookDown = false;
            ClutterRayPlan plan = RadarKernelWork.clutterPlan(q, 48);
            RadarFrame frame = RadarKernelWork.query(sea, q);
            SensorQuality u = frame.quality;
            int cap = plan.budget * (plan.budget - 1) / 2;
            if (u.stepsUsed > u.stepBudget || u.stepBudget != plan.stepBudget || u.stepBudget > cap) {
                bad.append("steps ").append(u.stepsUsed).append(" budget ").append(u.stepBudget).append('\n');
                return;
            }
            if (u.raysUsed > plan.budget || u.raysUsed != plan.rays) {
                bad.append("rays ").append(u.raysUsed).append(" N ").append(plan.rays).append('\n');
                return;
            }
            double base = q.dwellPaint ? 8.0 : 16.0;
            if (plan.baseStep != base) {
                bad.append("base ").append(plan.baseStep).append('\n');
                return;
            }
            if (plan.ranges == null || plan.ranges.length != plan.stepsPerRay) {
                bad.append("ranges length\n");
                return;
            }
            if (plan.stepsPerRay > 0) {
                for (int k = 1; k <= plan.stepsPerRay; k++) {
                    double stored = plan.ranges[k - 1];
                    double fresh = ClutterRayPlan.sampleRange(k, plan.stepsPerRay, plan.baseStep, plan.growth, q.maxRange);
                    if (stored != fresh || plan.rangeAt(k, q.maxRange) != stored) {
                        bad.append("ranges ").append(k).append('\n');
                        return;
                    }
                }
                double last = plan.rangeAt(plan.stepsPerRay, q.maxRange);
                if (Math.abs(last - q.maxRange) > 1e-6 * q.maxRange) {
                    bad.append("last ").append(last).append('\n');
                    return;
                }
                if (plan.rays > 0 && u.stepsUsed > plan.rays * plan.stepsPerRay) {
                    bad.append("walked ").append(u.stepsUsed).append('\n');
                    return;
                }
            }
        }
    }

    private static void printFar(StringBuilder bad, String name, ClutterRayPlan plan) {
        double beforeEnd = 0;
        double inside = -1;
        for (int k = 1; k <= plan.stepsPerRay; k++) {
            double r = plan.rangeAt(k, 8000);
            if (k < plan.stepsPerRay) beforeEnd = r;
            if (inside < 0 && r >= 5000 && r < 8000) inside = r;
        }
        System.out.println(name + " s=" + plan.stepsPerRay + " g=" + plan.growth
                + " beforeEnd=" + beforeEnd + " inRing=" + inside);
        if (bad == null) return;
    }

    private static void expect(StringBuilder bad, String name, ClutterRayPlan plan,
                               int rays, int budget, int steps, int stride, boolean thin, double base) {
        if (plan.rays != rays || plan.stepBudget != budget || plan.stepsPerRay != steps
                || plan.azStride != stride || plan.decimated != thin || plan.baseStep != base) {
            bad.append(name).append(' ').append(describe(plan)).append('\n');
            return;
        }
        if (Math.abs(plan.rangeAt(1, 8000) - base) > 1e-6 && plan.growth != 1.0) {
            bad.append(name).append(" L1 ").append(plan.rangeAt(1, 8000)).append('\n');
        }
        if (Math.abs(plan.rangeAt(steps, 8000) - 8000) > 1e-6 * 8000) {
            bad.append(name).append(" last ").append(plan.rangeAt(steps, 8000)).append('\n');
        }
        if (plan.rays * plan.stepsPerRay > plan.stepBudget) {
            bad.append(name).append(" Ns above S\n");
        }
    }

    private static String describe(ClutterRayPlan p) {
        return "N=" + p.rays + " S=" + p.stepBudget + " s=" + p.stepsPerRay
                + " stride=" + p.azStride + " thin=" + p.decimated
                + " el=" + p.elSamples + " dwell=" + p.dwellBins + " full=" + p.full
                + " base=" + p.baseStep + " g=" + p.growth;
    }

    private static RadarQuery pencil(int budget, double heading, double half) {
        RadarQuery q = base(budget, heading, half);
        q.elPattern = RadarQuery.EL_PENCIL;
        return q;
    }

    private static RadarQuery fan(int budget, double heading, double half) {
        RadarQuery q = base(budget, heading, half);
        q.elPattern = RadarQuery.EL_FAN;
        return q;
    }

    private static RadarQuery base(int budget, double heading, double half) {
        RadarQuery q = new RadarQuery();
        q.rayBudget = budget;
        q.headingDeg = heading;
        q.halfAzDeg = half;
        q.maxRange = 8000;
        q.dwellPaint = false;
        q.oy = 80;
        q.seaLevel = 63;
        q.pitchDeg = 0;
        return q;
    }
}
