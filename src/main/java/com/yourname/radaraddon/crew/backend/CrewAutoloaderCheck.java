package com.yourname.radaraddon.crew.backend;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * CREW-L1 v3 (user 11-18 "穿模很多"): the sample points of every autoloader part, in the turret's frame as built, for the
 * clipping self-check ({@link CrewAutoloaderBlockEntity#selfCheck}): what each part occupies through the whole cycle -
 * the cassette all along its lift and at both rams, the hoist's rails, the chain at full reach, the rammer housing, the
 * carousel (it turns: a full circle), and the stub's catcher / chute / hatch and the catcher's stay. Pure (doubles only; tested in
 * tools/ai/test_crew_rules.py). Top-level.
 */
public final class CrewAutoloaderCheck {
    private CrewAutoloaderCheck() {}

    /** Sampling step (blocks). */
    public static final double STEP = 0.125;

    /** Every part but the stub's, by name. */
    public static Map<String, List<double[]>> parts(double[] axis, double floorY, double[] anchor, double fx, double fz, double deg, int size, int side) {
        Map<String, List<double[]>> out = new LinkedHashMap<>();
        double[] pick = CrewAutoloaderGeom.pick(axis[0], axis[1], floorY, fx, fz, size);
        List<double[]> cas = new ArrayList<>();
        for (int i = 0; i <= 10; i++) {                                         // the lift, pick -> tray 0 on the line
            double[] c = CrewAutoloaderGeom.carriage(CrewAutoloaderRules.LIFT_CASSETTE, CrewAutoloaderRules.LIFT_TICKS * i / 10.0, pick, axis, anchor, fx, fz, deg, false);
            cas.addAll(cassette(c, fx, fz));
        }
        for (int i = 0; i <= 4; i++) {                                          // the step down to the charge tray
            double[] c = CrewAutoloaderGeom.carriage(CrewAutoloaderRules.STEP_TIER, CrewAutoloaderRules.STEP_TICKS * i / 4.0, pick, axis, anchor, fx, fz, deg, false);
            cas.addAll(cassette(c, fx, fz));
        }
        for (int i = 0; i <= 10; i++) {                                         // and down again
            double[] c = CrewAutoloaderGeom.carriage(CrewAutoloaderRules.LOWER_CASSETTE, CrewAutoloaderRules.LOWER_TICKS * i / 10.0, pick, axis, anchor, fx, fz, deg, false);
            cas.addAll(cassette(c, fx, fz));
        }
        out.put("cassette (lift / ram / lower)", cas);
        double[][] rl = CrewAutoloaderGeom.rails(pick, axis, anchor, fx, fz, deg);
        double[] s = CrewAutoloaderGeom.side(fx, fz);
        List<double[]> rails = new ArrayList<>();
        for (int k : new int[]{-1, 1}) {
            double[] a = CrewAutoloaderGeom.add(rl[0], s, k * CrewAutoloaderGeom.RAIL_HALF), b = CrewAutoloaderGeom.add(rl[1], s, k * CrewAutoloaderGeom.RAIL_HALF);
            rails.addAll(segment(a, b, s, CrewAutoloaderGeom.RAIL_W / 2));
        }
        out.put("hoist rails", rails);
        double[] d = CrewAutoloaderGeom.bore(fx, fz, deg), u = CrewAutoloaderGeom.up(fx, fz, deg);
        out.put("rammer housing", CrewAutoloaderGeom.boxPoints(CrewAutoloaderGeom.housing(anchor, fx, fz, deg), d, u,
                CrewAutoloaderGeom.HOUSING_W / 2, CrewAutoloaderGeom.HOUSING_H / 2, CrewAutoloaderGeom.HOUSING_LEN / 2, STEP));
        double[] m = CrewAutoloaderGeom.mouth(anchor, fx, fz, deg);
        double[] face = CrewAutoloaderGeom.breechFace(anchor, d);
        out.put("chain at full reach", segment(m, CrewAutoloaderGeom.add(face, d, -0.05), u, 0.07));
        List<double[]> car = new ArrayList<>();
        double edge = CrewAutoloaderGeom.edge(size), in = edge - CrewAutoloaderGeom.LEN;
        for (int a = 0; a < 360; a += 5) {
            double r = Math.toRadians(a);
            for (double rr : new double[]{in + 0.05, (in + edge) / 2, edge - 0.03}) for (double h : new double[]{0.05, 0.7, CrewAutoloaderGeom.HEIGHT - 0.03}) {
                car.add(new double[]{axis[0] + Math.sin(r) * rr, floorY + h, axis[1] + Math.cos(r) * rr});
            }
        }
        out.put("carousel (all round)", car);
        out.putAll(stubParts(anchor, fx, fz, side));
        List<double[]> stay = new ArrayList<>();
        for (double[][] g : CrewAutoloaderGeom.stay(pick, axis, anchor, fx, fz, deg, side)) stay.addAll(segment(g[0], g[1], new double[]{0, 1, 0}, CrewAutoloaderGeom.RAIL_W / 2));
        out.put("catcher stay", stay);
        return out;
    }

    /** The stub's catcher, chute and hatch on {@code side}. */
    public static Map<String, List<double[]>> stubParts(double[] anchor, double fx, double fz, int side) {
        Map<String, List<double[]>> out = new LinkedHashMap<>();
        double[] f = {fx, 0, fz}, up = {0, 1, 0};
        double[] c = CrewAutoloaderGeom.catcher(anchor, fx, fz, side);
        out.put("stub catcher", CrewAutoloaderGeom.boxPoints(new double[]{c[0], c[1] + CrewAutoloaderGeom.CATCH_H / 2, c[2]}, f, up,
                CrewAutoloaderGeom.CATCH_W / 2, CrewAutoloaderGeom.CATCH_H / 2, CrewAutoloaderGeom.CATCH_D / 2, STEP));
        double[] h = CrewAutoloaderGeom.hatch(anchor, fx, fz, side);
        double y0 = c[1] + CrewAutoloaderGeom.CATCH_H, y1 = h[1];
        out.put("ejection chute", CrewAutoloaderGeom.boxPoints(new double[]{c[0], (y0 + y1) / 2, c[2]}, f, up,
                CrewAutoloaderGeom.CHUTE_W / 2, Math.max(0.01, (y1 - y0) / 2), CrewAutoloaderGeom.CHUTE_W / 2, STEP));
        out.put("roof hatch", CrewAutoloaderGeom.boxPoints(new double[]{h[0], h[1] + 0.06, h[2]}, f, up,
                CrewAutoloaderGeom.HATCH_W / 2, 0.06, CrewAutoloaderGeom.HATCH_W / 2, STEP));
        return out;
    }

    /** A cassette box at carriage {x, y, z, tilt} (bottom centre). */
    static List<double[]> cassette(double[] c, double fx, double fz) {
        double[] d = CrewAutoloaderGeom.bore(fx, fz, c[3]), u = CrewAutoloaderGeom.up(fx, fz, c[3]);
        double[] mid = CrewAutoloaderGeom.add(new double[]{c[0], c[1], c[2]}, u, CrewAutoloaderGeom.HEIGHT / 2);
        return CrewAutoloaderGeom.boxPoints(mid, d, u, CrewAutoloaderGeom.BIG_W / 2 - 0.01, CrewAutoloaderGeom.HEIGHT / 2 - 0.01, CrewAutoloaderGeom.LEN / 2 - 0.01, STEP);
    }

    /** A thin bar from {@code a} to {@code b} ({@code across} perpendicular to it), half thickness {@code half}. */
    static List<double[]> segment(double[] a, double[] b, double[] across, double half) {
        double[] d = {b[0] - a[0], b[1] - a[1], b[2] - a[2]};
        double len = Math.sqrt(d[0] * d[0] + d[1] * d[1] + d[2] * d[2]);
        if (len < 1e-6) return new ArrayList<>();
        double[] f = {d[0] / len, d[1] / len, d[2] / len};
        double[] mid = CrewAutoloaderGeom.lerp(a, b, 0.5);
        double[] up = {f[1] * across[2] - f[2] * across[1], f[2] * across[0] - f[0] * across[2], f[0] * across[1] - f[1] * across[0]};
        double ul = Math.sqrt(up[0] * up[0] + up[1] * up[1] + up[2] * up[2]);
        if (ul < 1e-6) up = new double[]{0, 1, 0};
        else up = new double[]{up[0] / ul, up[1] / ul, up[2] / ul};
        return CrewAutoloaderGeom.boxPoints(mid, f, up, half, half, len / 2, STEP);
    }
}
