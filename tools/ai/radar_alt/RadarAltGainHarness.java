package com.yourname.radaraddon.sensor;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * ALT-1 harness: drives the REAL RadarKernel / RadarKernelWork / RadarAltitudeGain (copied sensor sources).
 * Prints one JSON object on stdout. No radar equation is re-implemented here: ranges come from kernel sweeps.
 * <p>
 * Free-space scenes sit at shipyard-sized x (&gt; 1e6) so the kernel's sea multipath and knife-edge terms are 1:
 * the only range-dependent factor left is R^4, so a detection-range ratio equals the altitude multiplier.
 * The clutter scene uses ordinary coordinates with a flat land grid and a look-down beam.
 */
public final class RadarAltGainHarness {
    private static final long SEED = 20261106L;
    private static final int TICK = 1000;
    private static final int SEA = 63;
    private static final double FAR_X = 2_000_000.0;
    private static final double BASE_RANGE = 1200.0;
    private static final Map<String, Object> OUT = new LinkedHashMap<>();

    private RadarAltGainHarness() {}

    public static void main(String[] args) {
        curve();
        free();
        pair();
        ground();
        caps();
        clutter();
        StringBuilder sb = new StringBuilder("{");
        boolean first = true;
        for (Map.Entry<String, Object> e : OUT.entrySet()) {
            if (!first) sb.append(',');
            first = false;
            sb.append('"').append(e.getKey()).append("\":");
            Object v = e.getValue();
            if (v instanceof Double d) sb.append(Double.isFinite(d) ? Double.toString(d) : "null");
            else if (v instanceof Boolean b) sb.append(b);
            else sb.append('"').append(v).append('"');
        }
        System.out.print(sb.append('}'));
    }

    private static void put(String k, double v) {
        OUT.put(k, v);
    }

    // ---- curve + pair rule as pure functions ----
    private static void curve() {
        double[] alts = {0, 200, 299, 300, 400, 500, 650, 800, 1000, 5000};
        for (double a : alts) put("mul_" + (int) a, RadarAltitudeGain.mul(a));
        put("mul_nan", RadarAltitudeGain.mul(Double.NaN));
        put("pair_100_500", RadarAltitudeGain.pairMul(100, 500));
        put("pair_500_100", RadarAltitudeGain.pairMul(500, 100));
        put("pair_800_300", RadarAltitudeGain.pairMul(800, 300));
        put("pair_nan_800", RadarAltitudeGain.pairMul(Double.NaN, 800));
        put("alt_y", RadarAltitudeGain.altitudeM(563.0, SEA));
        put("boost_1200_3", RadarAltitudeGain.boostRange(1200, 3.0, 8000));
        put("ksm_nan_air", RadarAltitudeGain.kernelSnrMul(Double.NaN, SEA + 800, 4, SEA, Integer.MIN_VALUE));
        put("ksm_500_air", RadarAltitudeGain.kernelSnrMul(500, SEA + 100, 4, SEA, Integer.MIN_VALUE));
        put("boost_3000_5", RadarAltitudeGain.boostRange(3000, 5.0, 8000));
    }

    // ---- free space: base 1200 m, bonus via observer altitude ----
    private static RadarQuery freeQuery() {
        RadarQuery q = new RadarQuery();
        q.ox = FAR_X;
        q.oy = SEA + 150;
        q.oz = 0;
        q.headingDeg = 0;
        q.pitchDeg = 0;
        q.halfAzDeg = 30;
        q.halfElDeg = 20;
        q.elBelowDeg = 20;
        q.seaLevel = SEA;
        q.worldTick = TICK;
        q.worldSeed = SEED;
        q.ownId = 1;
        q.mode = RadarQueryMode.TWS;
        q.lambda = 0.03;
        q.gain = 30;
        q.prfHz = 0;
        q.multiPrf = true;
        q.maxRange = 8000;
        q.peakPower = 1.0;
        return q;
    }

    private static SensorBody air(double x, double y, double z) {
        return new SensorBody(7, x, y, z, 0, 0, 0, 14, 4, 12, TICK, null, false, false, false, "air");
    }

    private static SensorSnapshot snap(SensorBody body, SensorHeightGrid grid) {
        return new SensorSnapshot(0, 1, 1, 1, TICK, SEED, SEA, new SensorBody[]{body}, grid, null,
                SeenTerrainSlice.EMPTY, EmClimateSlice.EMPTY);
    }

    /** snr / threshold from the kernel's own pd (pd = 1 - exp(-ratio)); NaN when the span was dropped. */
    private static double ratio(RadarSpan s) {
        if (s == null) return Double.NaN;
        return -Math.log(1.0 - Math.min(0.99999994, s.pd));
    }

    /** Raw kernel SNR (span peakPower = clamp(snr, 0, 64)); keep scenes well below 64. */
    private static double snr(RadarSpan s) {
        return s == null ? Double.NaN : s.peakPower;
    }

    private static RadarSpan span(RadarQuery q, SensorBody b, SensorHeightGrid grid) {
        return RadarKernel.query(snap(b, grid), q).spanOf(7L);
    }

    /** Detection range along +x at the target's own height (last R where snr >= threshold). */
    private static double sweep(RadarQuery q, double targetY) {
        double last = Double.NaN;
        for (double r = 100; r <= q.maxRange + 400; r += 5) {
            RadarSpan s = span(q, air(q.ox + r, targetY, 0), null);
            double k = ratio(s);
            if (!Double.isNaN(k) && k >= 1.0) last = r;
        }
        return last;
    }

    /** Scale peak power so a co-altitude target is exactly at threshold at BASE_RANGE with no bonus. */
    private static RadarQuery calibrated() {
        RadarQuery q = freeQuery();
        for (int i = 0; i < 6; i++) {
            double k = ratio(span(q, air(q.ox + BASE_RANGE, q.oy, 0), null));
            if (Double.isNaN(k)) {
                q.peakPower *= 4.0;
                continue;
            }
            q.peakPower /= k;
        }
        return q;
    }

    private static void free() {
        RadarQuery q = calibrated();
        put("free_base", sweep(q, q.oy));
        RadarQuery g = q.copy();
        g.altObsM = 100;
        put("free_obs100", sweep(g, q.oy));
        g.altObsM = 500;
        put("free_obs500", sweep(g, q.oy));
        g.altObsM = 300;
        put("free_obs300", sweep(g, q.oy));
        g.altObsM = 1000;
        put("free_obs1000", sweep(g, q.oy));
        // SNR multiplier at a fixed point is exactly mul^4.
        RadarQuery near = q.copy();
        double k0 = ratio(span(near, air(q.ox + 1000, q.oy, 0), null));
        RadarQuery near3 = q.copy();
        near3.altObsM = 320;
        double k3 = ratio(span(near3, air(q.ox + 1000, q.oy, 0), null));
        put("free_snrmul_320", k3 / k0);
        put("free_snrmul_320_expect", RadarAltitudeGain.snrMul(RadarAltitudeGain.mul(320)));
    }

    // ---- pair rule through the kernel: observer field low, target high (target altitude = y - sea) ----
    private static void pair() {
        // Calibrate with observer and target both at 500 m altitude geometry, no bonus.
        RadarQuery q = freeQuery();
        q.oy = SEA + 500;
        for (int i = 0; i < 6; i++) {
            double k = ratio(span(q, air(q.ox + BASE_RANGE, q.oy, 0), null));
            if (Double.isNaN(k)) {
                q.peakPower *= 4.0;
                continue;
            }
            q.peakPower /= k;
        }
        put("pair_base", sweep(q, q.oy));                // ground radar semantics (NaN): x1
        RadarQuery low = q.copy();
        low.altObsM = 100;                              // low observer, high target -> f(500) = 3
        put("pair_lowobs_hightgt", sweep(low, q.oy));
        RadarQuery hi = q.copy();
        hi.altObsM = 800;                               // observer higher than target -> f(800) = 5
        put("pair_hiobs_hightgt", sweep(hi, q.oy));
    }

    // ---- ground / surface targets: no bonus even for a high airborne observer ----
    private static void ground() {
        RadarQuery q = calibrated();
        // Surface ship on the sea: bottom below AIR_CLEARANCE.
        RadarQuery g = q.copy();
        double shipY = SEA + 2;
        RadarSpan base = span(q, air(q.ox + 1000, shipY, 0), null);
        g.altObsM = 800;
        RadarSpan boosted = span(g, air(q.ox + 1000, shipY, 0), null);
        put("ground_sea_ratio", snr(boosted) / snr(base));
        // Ground vehicle on a 400 m plateau: its altitude MSL is ~403 m, but it is on the ground -> x1.
        int half = 200;
        int side = half * 2 + 1;
        short[] h = new short[side * side];
        for (int i = 0; i < h.length; i++) h[i] = (short) (SEA + 400 + 1);
        int ocx = (int) Math.floor(FAR_X / SensorHeightGrid.CELL);
        SensorHeightGrid plateau = new SensorHeightGrid(ocx, 0, half, SEA, h);
        double vehY = SEA + 400 + 1 + 2.5;
        RadarQuery gq = q.copy();
        gq.oy = SEA + 600;
        gq.peakPower /= 400.0;   // keep raw SNR under the span's 64 clamp even with a x5^4 bonus
        RadarSpan vb = span(gq, air(q.ox + 600, vehY, 0), plateau);
        RadarQuery gq2 = gq.copy();
        gq2.altObsM = 100;   // target term would be f(403) ~ 2 if the gate were missing
        RadarSpan vg = span(gq2, air(q.ox + 600, vehY, 0), plateau);
        put("ground_plateau_ratio", snr(vg) / snr(vb));
        // Same plateau, aircraft 50 m above it: air -> bonus (target term f(453 m)).
        RadarSpan ab = span(gq, air(q.ox + 600, vehY + 50, 0), plateau);
        RadarSpan ag = span(gq2, air(q.ox + 600, vehY + 50, 0), plateau);
        put("air_plateau_ratio", snr(ag) / snr(ab));
        put("air_plateau_expect", RadarAltitudeGain.snrMul(RadarAltitudeGain.mul(vehY + 50 - SEA)));
    }

    // ---- caps: maxRange is a hard cap whatever the bonus ----
    private static void caps() {
        RadarQuery q = calibrated();
        q.altObsM = 1000;
        q.peakPower *= 1.0e6;
        q.maxRange = 3000;
        put("cap_last", sweep(q, q.oy));
        put("cap_max", q.maxRange);
        RadarQuery q8 = calibrated();
        q8.altObsM = 1000;
        q8.peakPower *= 1.0e6;
        put("cap8000_last", sweep(q8, q8.oy));
    }

    // ---- clutter: low target over land, look-down beam from a high aircraft ----
    private static void clutter() {
        int half = 400;
        int side = half * 2 + 1;
        int groundY = SEA + 20;
        short[] h = new short[side * side];
        for (int i = 0; i < h.length; i++) h[i] = (short) (groundY + 1);
        SensorHeightGrid land = new SensorHeightGrid(0, 0, half, SEA, h);
        RadarQuery q = new RadarQuery();
        q.ox = 0;
        q.oy = SEA + 500;
        q.oz = 0;
        q.headingDeg = 0;
        q.pitchDeg = -16;
        q.halfAzDeg = 20;
        q.halfElDeg = 12;
        q.elBelowDeg = 8;
        q.seaLevel = SEA;
        q.worldTick = TICK;
        q.worldSeed = SEED;
        q.ownId = 1;
        q.mode = RadarQueryMode.TWS;
        q.lambda = 0.03;
        q.gain = 30;
        q.prfHz = 0;
        q.multiPrf = true;
        q.maxRange = 8000;
        q.lookDown = true;
        q.peakPower = 1.0;
        // Ground return along the boresight: put the low target (40 m above the land) in that range cell.
        SensorSnapshot empty = new SensorSnapshot(0, 1, 1, 1, TICK, SEED, SEA, new SensorBody[0], land, null,
                SeenTerrainSlice.EMPTY, EmClimateSlice.EMPTY);
        double hit = RadarKernel.firstReturn(empty, q, 0.0, q.pitchDeg);
        put("clutter_hit", hit);
        // Strongest clutter cell on azimuth bin 0 (what the kernel itself painted): the target sits in it.
        int best = -1;
        int bestPwr = 0;
        for (ClutterSample c : RadarKernel.query(empty, q).clutter) {
            if (c.az() == 0 && c.pwr() > bestPwr) {
                bestPwr = c.pwr();
                best = c.rng();
            }
        }
        double cellR = best < 0 ? hit : (best + 0.5) * q.maxRange / ClutterSample.RNG_BINS;
        put("clutter_cell_pwr", bestPwr);
        double ty = groundY + 40;
        double horiz = Math.sqrt(Math.max(1.0, cellR * cellR - (q.oy - ty) * (q.oy - ty)));
        // Moving target (MTI notch is not the point here): 60 m/s closing.
        SensorBody low = new SensorBody(7, horiz, ty, 0, -60, 0, 0, 14, 4, 12, TICK, null, false, false, false, "air");
        for (int i = 0; i < 6; i++) {
            RadarSpan s = RadarKernel.query(snap(low, land), q).spanOf(7L);
            double k = ratio(s);
            if (Double.isNaN(k)) {
                q.peakPower *= 4.0;
                continue;
            }
            q.peakPower /= (k / 0.5);   // sit at half threshold without bonus
        }
        RadarSpan s0 = RadarKernel.query(snap(low, land), q).spanOf(7L);
        RadarQuery b = q.copy();
        b.altObsM = 320;                 // mul 1.29 -> SNR x2.77, keeps pd off its clamp
        RadarSpan s1 = RadarKernel.query(snap(low, land), b).spanOf(7L);
        double snr0 = s0 != null ? s0.peakPower : Double.NaN;
        double snr1 = s1 != null ? s1.peakPower : Double.NaN;
        double thr0 = snr0 / ratio(s0);
        double thr1 = snr1 / ratio(s1);
        put("clutter_snr_ratio", snr1 / snr0);
        put("clutter_snr_expect", RadarAltitudeGain.snrMul(RadarAltitudeGain.mul(320)));
        put("clutter_thresh_base", thr0);
        put("clutter_thresh_bonus", thr1);
        put("clutter_detect_snr", q.detectSnr);
        RadarQuery nl = q.copy();
        nl.lookDown = false;
        RadarSpan s2 = RadarKernel.query(snap(low, land), nl).spanOf(7L);
        put("clutter_thresh_nolook", snr(s2) / ratio(s2));
        StringBuilder cb = new StringBuilder();
        for (ClutterSample c : RadarKernel.query(snap(low, land), q).clutter) {
            if (c.az() <= 1 || c.az() >= 46) cb.append(c.az()).append('/').append(c.rng()).append('=').append(c.pwr()).append(' ');
        }
        OUT.put("clutter_cells", cb.toString().trim());
        put("clutter_R", Math.sqrt(horiz * horiz + (q.oy - ty) * (q.oy - ty)));
        // Range-equivalent loss to clutter with the bonus on: (clean threshold / clutter threshold)^(1/4).
        put("clutter_range_loss", Math.pow(q.detectSnr / thr1, 0.25));
        // Same aircraft, same look-down geometry, ridge ahead of it: still hidden whatever the bonus.
        short[] r = h.clone();
        int cell = SensorHeightGrid.CELL;
        for (int iz = 0; iz < side; iz++) {
            for (int ix = 0; ix < side; ix++) {
                int wx = (ix - half) * cell;
                if (wx >= horiz - 120 && wx < horiz - 60) r[iz * side + ix] = (short) (ty + 60 + 1);
            }
        }
        SensorHeightGrid ridge = new SensorHeightGrid(0, 0, half, SEA, r);
        RadarQuery m = q.copy();
        m.altObsM = 1000;
        m.peakPower *= 1.0e4;
        // Look along a shallow line so the ridge sits between radar and target.
        m.oy = ty + 30;
        m.pitchDeg = 0;
        m.lookDown = false;
        RadarSpan masked = RadarKernel.query(snap(low, ridge), m).spanOf(7L);
        put("ridge_masked", masked == null ? 1.0 : 0.0);
    }
}
