package com.yourname.radaraddon.sensor;

import java.lang.reflect.Method;
import java.util.Arrays;

/** Ring, near-hit, and timing probes. Compiles against either kernel. */
public final class RadarK2Ring {
    private RadarK2Ring() {}

    public static void main(String[] args) throws Exception {
        String mode = args.length == 0 ? "ring" : args[0];
        if ("ring".equals(mode)) {
            String msg = ringReport();
            System.out.println(msg);
            if (!msg.startsWith("PASS 2a") || !msg.contains("\nPASS 2b")) System.exit(1);
        } else if ("steps".equals(mode)) {
            System.out.println(stepTable());
        } else if ("near".equals(mode)) {
            System.out.println(near());
        } else if ("time".equals(mode)) {
            System.out.println(time());
        } else {
            System.out.println("unknown " + mode);
            System.exit(2);
        }
    }

    public static String ringReport() {
        SensorSnapshot snap = ring(5000.0, 7000.0);
        String a = check("fan48", RadarKernelWork.query(snap, query(48, true)));
        String b = check("pencil48", RadarKernelWork.query(snap, query(48, false)));
        StringBuilder notes = new StringBuilder();
        String c = thick(notes, "fan24", 24, 8000.0, 3350.0, Place.FARTHEST);
        String e = thick(notes, "fan8r2000", 8, 2000.0, 0.0, Place.FARTHEST);
        StringBuilder out = new StringBuilder();
        if (a != null || b != null) {
            out.append("FAIL 2a\n");
            if (a != null) out.append(a).append('\n');
            if (b != null) out.append(b).append('\n');
        } else {
            out.append("PASS 2a\n");
        }
        out.append(notes);
        if (c != null || e != null) {
            out.append("FAIL 2b\n");
            if (c != null) out.append(c).append('\n');
            if (e != null) out.append(e).append('\n');
        } else {
            out.append("PASS 2b\n");
        }
        return out.toString().stripTrailing();
    }

    /** Where the revised 2b mountain sits relative to the plan samples. */
    private enum Place { FARTHEST, PROPORTIONAL }

    /**
     * Thickness is at least this budget's max plan step. B=24 at 8000 also keeps the 3350 floor.
     * The inner radius stays at least half a base step from the nearest sample.
     * Returns null when all 48 bins share the bin of the first sample inside the mountain.
     */
    private static String thick(StringBuilder notes, String name, int budget, double maxRange,
                                double minThick, Place place) {
        RadarQuery q = query(budget, true, maxRange);
        ClutterRayPlan plan = planOf(q);
        double[] kept = new double[Math.max(1, plan.stepsPerRay)];
        int nKept = 0;
        double prev = 0;
        double maxStep = 0;
        for (int k = 1; k <= plan.stepsPerRay; k++) {
            double r = plan.rangeAt(k, maxRange);
            double gap = r - prev;
            if (gap > maxStep) maxStep = gap;
            if (r < maxRange - 1e-4) kept[nKept++] = r;
            prev = r;
        }
        double base = plan.baseStep;
        double thick = Math.max(minThick, maxStep + base);
        double picked = pick(kept, nKept, maxRange, place);
        boolean haveTarget = !Double.isNaN(picked);
        double anchor = haveTarget ? picked : (place == Place.PROPORTIONAL ? maxRange * 5000.0 / 8000.0 : 2000.0);
        double halfStep = base * 0.5;
        double inner = haveTarget ? anchor - halfStep : anchor;
        inner = separate(inner, kept, nKept, halfStep);
        if (inner < 0) inner = 0;
        double outer = inner + thick;
        int expect = -1;
        double expectRange = -1;
        if (haveTarget) {
            for (int i = 0; i < nKept; i++) {
                if (kept[i] + 1e-9 < inner || kept[i] > outer + 1e-9) continue;
                expectRange = kept[i];
                expect = (int) (kept[i] / maxRange * 24.0);
                if (expect < 0) expect = 0;
                if (expect > 23) expect = 23;
                break;
            }
        }
        notes.append(name)
                .append(" N=").append(plan.rays)
                .append(" s=").append(plan.stepsPerRay)
                .append(" g=").append(plan.growth)
                .append(" maxStep=").append(maxStep)
                .append(" thick=").append(thick)
                .append(" inner=").append(inner)
                .append(" outer=").append(outer)
                .append(" target=").append(haveTarget ? String.valueOf(anchor) : "none")
                .append(" expectBin=").append(expect)
                .append(" expectRange=").append(expectRange)
                .append(" kept=");
        for (int i = 0; i < nKept; i++) {
            if (i > 0) notes.append(',');
            notes.append(kept[i]);
        }
        notes.append('\n');
        int halfCells = (int) Math.ceil(Math.max(outer, maxRange) / 8.0) + 2;
        SensorSnapshot hill = ring(inner, outer, halfCells);
        if (thick + 1e-6 < maxStep) return name + " thick " + thick + " < maxStep " + maxStep;
        if (!haveTarget || expect < 0) return name + " no kept sample inside the mountain";
        return checkBin(name, RadarKernelWork.query(hill, q), expect);
    }

    private static double pick(double[] kept, int n, double maxRange, Place place) {
        if (n <= 0) return Double.NaN;
        if (place == Place.FARTHEST) {
            double best = kept[0];
            for (int i = 1; i < n; i++) if (kept[i] > best) best = kept[i];
            return best;
        }
        double want = maxRange * 5000.0 / 8000.0;
        double best = kept[0];
        double dist = Math.abs(kept[0] - want);
        for (int i = 1; i < n; i++) {
            double d = Math.abs(kept[i] - want);
            if (d < dist) {
                dist = d;
                best = kept[i];
            }
        }
        return best;
    }

    /** Slide the inner radius inward until it is at least half a base step from every sample. */
    private static double separate(double inner, double[] kept, int n, double halfStep) {
        for (int guard = 0; guard < 8; guard++) {
            double nearest = Double.POSITIVE_INFINITY;
            for (int i = 0; i < n; i++) nearest = Math.min(nearest, Math.abs(kept[i] - inner));
            if (nearest + 1e-6 >= halfStep) return inner;
            inner -= halfStep - nearest;
        }
        return inner;
    }

    public static String stepTable() {
        StringBuilder out = new StringBuilder();
        double[] ranges = {1500, 2000, 4000, 8000};
        int[] budgets = {8, 24, 48};
        for (int b : budgets) {
            for (double maxRange : ranges) {
                out.append(stepLine("full", query(b, true, maxRange)));
            }
        }
        for (double maxRange : ranges) {
            RadarQuery one = query(8, false, maxRange);
            one.headingDeg = 3.75;
            one.halfAzDeg = 3.0;
            out.append(stepLine("n1", one));
        }
        return out.toString().stripTrailing();
    }

    private static String stepLine(String kind, RadarQuery q) {
        ClutterRayPlan plan = planOf(q);
        double prev = 0;
        double maxStep = 0;
        double lastKept = 0;
        for (int k = 1; k <= plan.stepsPerRay; k++) {
            double r = plan.rangeAt(k, q.maxRange);
            double gap = r - prev;
            if (gap > maxStep) maxStep = gap;
            if (r < q.maxRange - 1e-4) lastKept = r;
            prev = r;
        }
        int bin = q.maxRange <= 0 ? -1 : (int) (lastKept / q.maxRange * 24.0);
        return kind + " B=" + q.rayBudget + " R=" + q.maxRange
                + " N=" + plan.rays + " s=" + plan.stepsPerRay
                + " maxStep=" + maxStep + " lastKept=" + lastKept + " bin=" + bin + "\n";
    }

    private static ClutterRayPlan planOf(RadarQuery q) {
        try {
            Method m = RadarKernelWork.class.getMethod("clutterPlan", RadarQuery.class, int.class);
            return (ClutterRayPlan) m.invoke(null, q, 48);
        } catch (NoSuchMethodException ex) {
            return planBuilt(q);
        } catch (ReflectiveOperationException ex) {
            throw new IllegalStateException(ex);
        }
    }

    /** Same dwell list as {@code RadarKernelWork.clutterPlan}, for the pre-plan kernel. */
    private static ClutterRayPlan planBuilt(RadarQuery q) {
        int bins = 48;
        int[] found = new int[bins];
        int n = 0;
        for (int i = 0; i < bins; i++) {
            double az = (i + 0.5) * (360.0 / bins);
            if (!SensorMath.inDwell(az, q)) continue;
            found[n++] = i;
        }
        int[] azimuths = new int[n];
        for (int i = 0; i < n; i++) azimuths[i] = found[i];
        int budget = Math.max(8, q.rayBudget);
        int elWanted = q.elPattern == RadarQuery.EL_FAN ? 3 : 1;
        double base = q.dwellPaint ? 8.0 : 16.0;
        return ClutterRayPlan.of(budget, elWanted, base, q.maxRange, azimuths);
    }

    public static String near() throws Exception {
        SensorSnapshot snap = nearMountain();
        RadarQuery q = query(48, false);
        q.headingDeg = 3.75;
        q.halfAzDeg = 3.0;
        Method grown = find("firstHit", 7);
        Method equal = find("firstHit", 6);
        double hit;
        if (grown != null) {
            Method planM = RadarKernelWork.class.getMethod("clutterPlan", RadarQuery.class, int.class);
            Object plan = planM.invoke(null, q, 48);
            int steps = plan.getClass().getField("stepsPerRay").getInt(plan);
            double base = plan.getClass().getField("baseStep").getDouble(plan);
            double growth = plan.getClass().getField("growth").getDouble(plan);
            grown.setAccessible(true);
            hit = (double) grown.invoke(null, snap, q, 3.75, 0.0, steps, base, growth);
        } else {
            equal.setAccessible(true);
            hit = (double) equal.invoke(null, snap, q, 3.75, 0.0, 47, 16.0);
        }
        return "hit=" + hit;
    }

    public static String time() {
        SensorSnapshot sea = SensorSnapshot.empty(0);
        SensorSnapshot hill = ring(5000.0, 7000.0);
        RadarQuery seaQ = query(48, false);
        RadarQuery hillQ = query(48, true);
        RadarQuery stt = query(48, false);
        stt.mode = RadarQueryMode.STT;
        stt.halfAzDeg = 5.0;
        StringBuilder out = new StringBuilder();
        out.append("sea ").append(bench(sea, seaQ)).append('\n');
        out.append("ring ").append(bench(hill, hillQ)).append('\n');
        out.append("stt ").append(bench(sea, stt));
        return out.toString();
    }

    private static String bench(SensorSnapshot snap, RadarQuery q) {
        for (int i = 0; i < 200; i++) RadarKernelWork.query(snap, q);
        long[] ns = new long[1000];
        for (int i = 0; i < ns.length; i++) {
            long t0 = System.nanoTime();
            RadarKernelWork.query(snap, q);
            ns[i] = System.nanoTime() - t0;
        }
        Arrays.sort(ns);
        return "median=" + ns[499] + " p95=" + ns[949];
    }

    private static String check(String name, RadarFrame frame) {
        int[] bin = new int[48];
        int[] pwr = new int[48];
        Arrays.fill(bin, -1);
        int n = 0;
        for (ClutterSample s : frame.clutter) {
            n++;
            int a = s.az();
            if (bin[a] < 0 || s.pwr() > pwr[a]) {
                bin[a] = s.rng();
                pwr[a] = s.pwr();
            }
        }
        int want = -1;
        int missing = 0;
        for (int a = 0; a < 48; a++) {
            if (bin[a] < 0) missing++;
            else if (want < 0) want = bin[a];
            else if (bin[a] != want) return name + " split bin " + want + " vs " + bin[a] + " samples " + n;
        }
        if (missing > 0) return name + " missing " + missing + " bins, have " + want + " samples " + n;
        if (want < 15) return name + " bin " + want + " < 15 samples " + n;
        return null;
    }

    /** 2b: every azimuth shares {@code expect}, the bin of the first sample inside the mountain. */
    private static String checkBin(String name, RadarFrame frame, int expect) {
        int[] bin = new int[48];
        int[] pwr = new int[48];
        Arrays.fill(bin, -1);
        int n = 0;
        for (ClutterSample s : frame.clutter) {
            n++;
            int a = s.az();
            if (bin[a] < 0 || s.pwr() > pwr[a]) {
                bin[a] = s.rng();
                pwr[a] = s.pwr();
            }
        }
        int want = -1;
        int missing = 0;
        for (int a = 0; a < 48; a++) {
            if (bin[a] < 0) missing++;
            else if (want < 0) want = bin[a];
            else if (bin[a] != want) return name + " split bin " + want + " vs " + bin[a] + " samples " + n;
        }
        if (missing > 0) return name + " missing " + missing + " bins, have " + want + " samples " + n;
        if (want != expect) return name + " bin " + want + " != " + expect + " samples " + n;
        return null;
    }

    static RadarQuery query(int budget, boolean fan) {
        return query(budget, fan, 8000);
    }

    static RadarQuery query(int budget, boolean fan, double maxRange) {
        RadarQuery q = new RadarQuery();
        q.oy = 80;
        q.seaLevel = 63;
        q.halfAzDeg = 180;
        q.rayBudget = budget;
        q.maxRange = maxRange;
        q.dwellPaint = false;
        q.pitchDeg = 0;
        q.lookDown = false;
        q.elPattern = fan ? RadarQuery.EL_FAN : RadarQuery.EL_PENCIL;
        return q;
    }

    static SensorSnapshot ring(double r0, double outer) {
        return ring(r0, outer, 900);
    }

    static SensorSnapshot ring(double r0, double outer, int half) {
        int sea = 63;
        int side = half * 2 + 1;
        short[] h = new short[side * side];
        short high = (short) (sea + 60 + 1);
        for (int cz = 0; cz < side; cz++) {
            for (int cx = 0; cx < side; cx++) {
                double x = (cx - half) * 8.0 + 4.0;
                double z = (cz - half) * 8.0 + 4.0;
                double r = Math.hypot(x, z);
                if (r >= r0 && r <= outer) h[cz * side + cx] = high;
            }
        }
        return new SensorSnapshot(0, 1, 0, 0, 0, 1, sea, new SensorBody[0],
                new SensorHeightGrid(0, 0, half, sea, h), new SensorJamSource[0]);
    }

    private static SensorSnapshot nearMountain() {
        int sea = 63;
        int half = 20;
        int side = half * 2 + 1;
        short[] h = new short[side * side];
        short high = (short) (200 + 1);
        for (int cz = 0; cz < side; cz++) {
            for (int cx = 0; cx < side; cx++) {
                double x = (cx - half) * 8.0 + 4.0;
                double z = (cz - half) * 8.0 + 4.0;
                if (x >= 40 && x <= 100 && Math.abs(z) <= 40) h[cz * side + cx] = high;
            }
        }
        return new SensorSnapshot(0, 1, 0, 0, 0, 1, sea, new SensorBody[0],
                new SensorHeightGrid(0, 0, half, sea, h), new SensorJamSource[0]);
    }

    private static Method find(String name, int arity) {
        for (Method m : RadarKernelWork.class.getDeclaredMethods()) {
            if (m.getName().equals(name) && m.getParameterCount() == arity) return m;
        }
        return null;
    }
}
