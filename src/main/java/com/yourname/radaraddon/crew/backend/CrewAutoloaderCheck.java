package com.yourname.radaraddon.crew.backend;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * CREW-L1 v3 (user 11-18 "穿模很多"): the sample points of every autoloader part, in the turret's frame as built, for the
 * clipping self-check ({@link CrewAutoloaderBlockEntity#selfCheck}): what each part occupies through the whole cycle -
 * the cassette all along its lift and at both rams, the hoist's rails, the chain at full reach, the rammer housing, the
 * carousel (it turns: a full circle), and the stub's catcher / (roof) hatch and the catcher's stay (no chute: user 11-19). Pure (doubles only; tested in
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
        for (int i = 0; i <= 10; i++) {                                         // the lift, pick -> the shot's (upper) tray on the line: full
            double[] c = CrewAutoloaderGeom.carriage(CrewAutoloaderRules.LIFT_CASSETTE, CrewAutoloaderRules.LIFT_TICKS * i / 10.0, pick, axis, anchor, fx, fz, deg, false);
            cas.addAll(cassette(c, fx, fz, CrewAutoloaderGeom.FULL_H));
        }
        for (int i = 0; i <= 4; i++) {                                          // the step UP to the charge tray: the upper tray emptied
            double[] c = CrewAutoloaderGeom.carriage(CrewAutoloaderRules.STEP_TIER, CrewAutoloaderRules.STEP_TICKS * i / 4.0, pick, axis, anchor, fx, fz, deg, false);
            cas.addAll(cassette(c, fx, fz, CrewAutoloaderGeom.FRAME_H));
        }
        for (int i = 0; i <= 10; i++) {                                         // and down again, empty
            double[] c = CrewAutoloaderGeom.carriage(CrewAutoloaderRules.LOWER_CASSETTE, CrewAutoloaderRules.LOWER_TICKS * i / 10.0, pick, axis, anchor, fx, fz, deg, false);
            cas.addAll(cassette(c, fx, fz, CrewAutoloaderGeom.FRAME_H));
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
            for (double rr : new double[]{in + 0.05, (in + edge) / 2, edge - 0.03}) for (double h : new double[]{0.05, 0.7, CrewAutoloaderGeom.FULL_H - 0.03}) {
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

    /** The stub's catcher and (in a roof) hatch on {@code side} - no chute (user 11-19). */
    public static Map<String, List<double[]>> stubParts(double[] anchor, double fx, double fz, int side) {
        Map<String, List<double[]>> out = new LinkedHashMap<>();
        double[] f = {fx, 0, fz}, up = {0, 1, 0};
        double[] c = CrewAutoloaderGeom.catcher(anchor, fx, fz, side);
        out.put("stub catcher", CrewAutoloaderGeom.boxPoints(new double[]{c[0], c[1] + CrewAutoloaderGeom.CATCH_H / 2, c[2]}, f, up,
                CrewAutoloaderGeom.CATCH_W / 2, CrewAutoloaderGeom.CATCH_H / 2, CrewAutoloaderGeom.CATCH_D / 2, STEP));
        double[] h = CrewAutoloaderGeom.hatch(anchor, fx, fz, side);
        out.put("roof hatch", CrewAutoloaderGeom.boxPoints(new double[]{h[0], h[1] + 0.06, h[2]}, f, up,
                CrewAutoloaderGeom.HATCH_W / 2, 0.06, CrewAutoloaderGeom.HATCH_W / 2, STEP));
        return out;
    }

    /** A cassette box {@code h} high at carriage {x, y, z, tilt} (bottom centre). */
    static List<double[]> cassette(double[] c, double fx, double fz, double h) {
        double[] d = CrewAutoloaderGeom.bore(fx, fz, c[3]), u = CrewAutoloaderGeom.up(fx, fz, c[3]);
        double[] mid = CrewAutoloaderGeom.add(new double[]{c[0], c[1], c[2]}, u, h / 2);
        return CrewAutoloaderGeom.boxPoints(mid, d, u, CrewAutoloaderGeom.BIG_W / 2 - 0.01, h / 2 - 0.01, CrewAutoloaderGeom.LEN / 2 - 0.01, STEP);
    }

    /** User 11-19: how far over the breech's top a part may reach (blocks). */
    public static final double OVER_BREECH = 0.1;

    /**
     * User 11-19 ("装弹机这些多余的突起杆子"): the parts reaching over the breech's top (+{@link #OVER_BREECH}) - the gun's anchor
     * cell's top, at the loading angle as built; the carousel and the roof hatch (part of a roof) excepted. Names, empty when
     * clear.
     */
    public static List<String> overBreech(Map<String, List<double[]>> parts, double[] anchor) {
        List<String> out = new ArrayList<>();
        double top = anchor[1] + 0.5 + OVER_BREECH;
        for (Map.Entry<String, List<double[]>> e : parts.entrySet()) {
            if (e.getKey().startsWith("carousel") || e.getKey().equals("roof hatch")) continue;
            for (double[] q : e.getValue()) if (q[1] > top + 1e-6) { out.add(e.getKey()); break; }
        }
        return out;
    }

    /** Sight-line check: eyes, elevations (deg), reach and clearance (blocks). */
    public static final double[] SIGHT_ELEV = {0, 5, 10, 15, 20};
    public static final double SIGHT_REACH = 8, SIGHT_CLEAR = 0.15;

    /**
     * The crew's eye points about the gun, as built: over the breech (the turret sight's lift, {@code TurretEyeRules}) and a
     * block out to either side at the bore's height and a little over it (a modern scope beside the gun, CamSide +-1).
     */
    public static List<double[]> eyes(double[] anchor, double fx, double fz) {
        double[] s = CrewAutoloaderGeom.side(fx, fz);
        List<double[]> out = new ArrayList<>();
        out.add(new double[]{anchor[0], anchor[1] + 0.75, anchor[2]});
        for (int k : new int[]{-1, 1}) for (double up : new double[]{0, 0.3}) {
            out.add(new double[]{anchor[0] + s[0] * k, anchor[1] + up, anchor[2] + s[2] * k});
        }
        return out;
    }

    /**
     * User 11-19: the parts in the gunner's line of sight - from each of {@link #eyes} forward along F at {@link #SIGHT_ELEV}
     * for {@link #SIGHT_REACH} blocks, a part point within {@link #SIGHT_CLEAR} of that line (ahead of the eye) blocks it.
     * Names, empty when clear.
     */
    public static List<String> sightBlockers(Map<String, List<double[]>> parts, double[] anchor, double fx, double fz) {
        List<String> out = new ArrayList<>();
        List<double[]> eyes = eyes(anchor, fx, fz);
        for (Map.Entry<String, List<double[]>> e : parts.entrySet()) {
            boolean hit = false;
            for (double[] eye : eyes) {
                for (double el : SIGHT_ELEV) {
                    double[] d = CrewAutoloaderGeom.bore(fx, fz, el);
                    for (double[] q : e.getValue()) {
                        double vx = q[0] - eye[0], vy = q[1] - eye[1], vz = q[2] - eye[2];
                        double along = vx * d[0] + vy * d[1] + vz * d[2];
                        if (along <= 0 || along > SIGHT_REACH) continue;
                        double px = vx - d[0] * along, py = vy - d[1] * along, pz = vz - d[2] * along;
                        if (px * px + py * py + pz * pz < SIGHT_CLEAR * SIGHT_CLEAR) { hit = true; break; }
                    }
                    if (hit) break;
                }
                if (hit) break;
            }
            if (hit) out.add(e.getKey());
        }
        return out;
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
