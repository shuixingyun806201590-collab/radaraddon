package com.yourname.radaraddon.sensor;

/** How many clutter rays a query may cast, and where each ray samples. */
public final class ClutterRayPlan {
    public final int budget;
    public final int dwellBins;
    public final int full;
    public final int elSamples;
    public final int azStride;
    public final int rays;
    public final int stepBudget;
    public final int stepsPerRay;
    public final double baseStep;
    public final double growth;
    public final boolean decimated;
    public final int[] azimuths;
    /** Sample distances for steps 1..stepsPerRay, filled once when the plan is built. */
    public final double[] ranges;

    private ClutterRayPlan(int budget, int dwellBins, int full, int elSamples, int azStride, int rays,
                           int stepBudget, int stepsPerRay, double baseStep, double growth,
                           boolean decimated, int[] azimuths, double[] ranges) {
        this.budget = budget;
        this.dwellBins = dwellBins;
        this.full = full;
        this.elSamples = elSamples;
        this.azStride = azStride;
        this.rays = rays;
        this.stepBudget = stepBudget;
        this.stepsPerRay = stepsPerRay;
        this.baseStep = baseStep;
        this.growth = growth;
        this.decimated = decimated;
        this.azimuths = azimuths;
        this.ranges = ranges;
    }

    public static int stepBudgetOf(int rays, int budget) {
        if (rays <= 0 || budget <= 0) return 0;
        return rays * budget - rays * (rays + 1) / 2;
    }

    public static double sampleRange(int step, int steps, double base, double growth, double maxRange) {
        if (steps <= 0 || step <= 0 || maxRange <= 0) return 0;
        int k = step < steps ? step : steps;
        if (equalSteps(steps, base, growth, maxRange)) return maxRange * k / (double) steps;
        if (k == steps) return maxRange;
        return geomSum(k, base, growth);
    }

    public double rangeAt(int step, double maxRange) {
        if (ranges != null && step >= 1 && step <= ranges.length) return ranges[step - 1];
        return sampleRange(step, stepsPerRay, baseStep, growth, maxRange);
    }

    public int stepIndex(double hit, double maxRange) {
        if (ranges == null || ranges.length == 0 || maxRange <= 0) return 0;
        int lo = 0;
        int hi = ranges.length - 1;
        int found = ranges.length;
        while (lo <= hi) {
            int mid = (lo + hi) >>> 1;
            if (hit <= ranges[mid] + 1e-4) {
                found = mid + 1;
                hi = mid - 1;
            } else {
                lo = mid + 1;
            }
        }
        return found;
    }

    static ClutterRayPlan of(int budget, int elWanted, double base, double maxRange, int[] azimuths) {
        int dwell = azimuths.length;
        int full = dwell * elWanted;
        int elSamples;
        int azStride;
        if (full <= budget) {
            elSamples = elWanted;
            azStride = 1;
        } else if (dwell <= budget) {
            elSamples = 1;
            azStride = 1;
        } else {
            elSamples = 1;
            azStride = (dwell + budget - 1) / budget;
        }
        if (azStride < 1) azStride = 1;
        int groups = dwell == 0 ? 0 : (dwell + azStride - 1) / azStride;
        int rays = groups * elSamples;
        int stepBudget = stepBudgetOf(rays, budget);
        int steps = 0;
        double growth = 1.0;
        if (rays > 0 && base > 0 && maxRange > 0) {
            int cover = (int) Math.ceil(maxRange / base);
            if (cover < 1) cover = 1;
            steps = stepBudget / rays;
            if (steps > cover) steps = cover;
            if (steps < 1) steps = 1;
            if (steps <= 1 || steps * base >= maxRange) growth = 1.0;
            else growth = solveGrowth(steps, base, maxRange);
        }
        boolean decimated = elSamples < elWanted || azStride > 1;
        double[] ranges = new double[steps];
        for (int k = 1; k <= steps; k++) {
            ranges[k - 1] = sampleRange(k, steps, base, growth, maxRange);
        }
        return new ClutterRayPlan(budget, dwell, full, elSamples, azStride, rays, stepBudget, steps,
                base, growth, decimated, azimuths, ranges);
    }

    static double solveGrowth(int steps, double base, double maxRange) {
        double lo = 1.0;
        double hi = 2.0;
        while (geomSum(steps, base, hi) < maxRange && hi < 1.0e6) hi *= 2.0;
        for (int i = 0; i < 80; i++) {
            if (hi - lo < 1.0e-9) break;
            double mid = (lo + hi) * 0.5;
            if (geomSum(steps, base, mid) < maxRange) lo = mid;
            else hi = mid;
        }
        return (lo + hi) * 0.5;
    }

    private static boolean equalSteps(int steps, double base, double growth, double maxRange) {
        return steps <= 1 || growth == 1.0 || steps * base >= maxRange;
    }

    private static double geomSum(int steps, double base, double growth) {
        if (Math.abs(growth - 1.0) < 1.0e-15) return steps * base;
        return base * (Math.pow(growth, steps) - 1.0) / (growth - 1.0);
    }
}
