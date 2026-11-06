import com.yourname.radaraddon.campaign.city.*;
import com.yourname.radaraddon.campaign.rail.RailGeom;

import java.util.*;

/**
 * CITY-28 gates (user 11-05 "港口接铁路"), from the plan and the terrain only. A great port's town with a station (bay, estuary,
 * mc-coast, mc-hills) has its freight line; where one is laid: a train leaving the station's track at the junction follows the line block by
 * block (straight track along its shape, a curve from end to end) to the goods siding's buffer stop; every curve is one Create
 * takes (a bend 45 degrees and level, an S-curve level and along at least twice across, a slope straight on and no steeper than
 * Create lets a player lay it); a train's way kept open over the track (3 across, 4 up) and the track borne; the buffer stop and the
 * goods station bound to track blocks of the siding, facing the trains that come in; every level crossing on its street's paving;
 * no house on the line's ground; nothing of the line in the open water.
 */
final class CityFreightChecks {
    /** The scenes whose great port gets its freight line (mc-hills: over its streets in cuttings on bridges). */
    static final Set<String> EXPECT = Set.of("bay", "estuary", "mc-coast", "mc-hills");

    static void gates(CityChecks.Scene s, CityParams p, CityPlan plan) {
        String n = s.name;
        boolean port = !plan.portKind.isEmpty() && plan.station != null && !plan.portQuay.isEmpty();
        if (EXPECT.contains(n)) CityChecks.check(port && plan.siding != null, n + ": CITY-28 the great port has its freight line off the station (" + String.join("; ", plan.log.stream().filter(l -> l.startsWith("freight line")).toList()) + ")");
        if (plan.siding == null) {
            CityChecks.check(plan.railTrack.isEmpty() && plan.railCurves.isEmpty(), n + ": CITY-28 no freight track without its line (" + plan.railTrack.size() + " blocks)");
            return;
        }
        int ty = plan.station.trackY();
        CityStation st = plan.station;
        // the track as planned: block -> state; curves by their ends
        Map<Long, String> track = new HashMap<>();
        plan.forEach((x, y, z, id) -> { if (id.startsWith(CityStation.TRACK_BLOCK + "[")) track.put(key(x, y, z), id); });
        Map<Long, List<double[]>> curvesAt = new HashMap<>();
        for (double[] c : plan.railCurves) {
            curvesAt.computeIfAbsent(key((int) c[0], (int) c[1], (int) c[2]), k -> new ArrayList<>()).add(c);
            curvesAt.computeIfAbsent(key((int) c[3], (int) c[4], (int) c[5]), k -> new ArrayList<>()).add(c);
        }
        // the walk: from the junction (heading for the buffer stop along the station's track) the curve off it, then on
        int[] sd = plan.siding;
        int ex = sd[0] + RailGeom.DX[sd[2]] * sd[3], ez = sd[1] + RailGeom.DZ[sd[2]] * sd[3], ey = sd[4];
        int x = st.x(CityStation.LENGTH - 4, 0), z = st.z(CityStation.LENGTH - 4, 0), y = ty;
        double hx = -st.ux, hz = -st.uz;
        int steps = 0, curvesTaken = 0;
        String stuck = "";
        double[] came = null;
        boolean firstCurve = true;
        while (steps++ < 5000) {
            if (x == ex && z == ez && y == ey) break;
            double[] take = null;
            for (double[] c : curvesAt.getOrDefault(key(x, y, z), List.of())) {
                if (c == came) continue;
                boolean atA = (int) c[0] == x && (int) c[1] == y && (int) c[2] == z;
                double ax = atA ? c[12] : c[14], az = atA ? c[13] : c[15];
                if (Math.abs(ax - unit(hx, hz)[0]) < 1e-3 && Math.abs(az - unit(hx, hz)[1]) < 1e-3) take = c;
            }
            if (firstCurve && take == null) { stuck = "no curve off the station's track at the junction " + x + "," + y + "," + z; break; }
            firstCurve = false;
            if (take != null) {
                boolean atA = (int) take[0] == x && (int) take[1] == y && (int) take[2] == z;
                x = (int) (atA ? take[3] : take[0]); y = (int) (atA ? take[4] : take[1]); z = (int) (atA ? take[5] : take[2]);
                hx = -(atA ? take[14] : take[12]); hz = -(atA ? take[15] : take[13]);
                came = take;
                curvesTaken++;
                if (!track.containsKey(key(x, y, z)) || !track.get(key(x, y, z)).contains("turn=true")) { stuck = "a curve's end is no track block with turn=true at " + x + "," + y + "," + z; break; }
                continue;
            }
            int h = heading(hx, hz);
            int nx = x + RailGeom.DX[h], nz = z + RailGeom.DZ[h];
            String b = track.get(key(nx, y, nz));
            if (b == null || !b.contains("shape=" + RailGeom.shape(h) + ",")) { stuck = "no track going on " + RailGeom.shape(h) + " at " + nx + "," + y + "," + nz + " (" + b + ")"; break; }
            x = nx; z = nz;
            came = null;
        }
        boolean whole = stuck.isEmpty() && x == ex && z == ez && y == ey;
        String buf = plan.get(ex, ey + 1, ez);
        CityChecks.check(whole && buf != null && buf.startsWith(CityStation.BUFFER_BLOCK + "["), n + ": CITY-28 a train follows the freight line from the junction to the siding's buffer stop (" + (whole ? steps + " steps, " + curvesTaken + " curves" : stuck) + ")");
        // every curve one Create takes
        int bad = 0;
        String badWhy = "";
        for (double[] c : plan.railCurves) {
            String why = curveWhy(c);
            if (!why.isEmpty() && bad++ == 0) badWhy = why;
        }
        CityChecks.check(bad == 0, n + ": CITY-28 every curve of the line one Create lays (" + plan.railCurves.size() + " curves" + (bad > 0 ? ", " + bad + " not: " + badWhy : "") + ")");
        // the way kept open (3 across, 4 up over the track; the buffer stop over the siding's end) and the track borne
        List<double[]> pts = new ArrayList<>();
        for (int[] tb : plan.railTrack) if (!track.getOrDefault(key(tb[0], tb[1], tb[2]), "").contains("turn=true")) pts.add(new double[]{tb[0] + 0.5, tb[1], tb[2] + 0.5, RailGeom.DX[tb[3]], RailGeom.DZ[tb[3]]});
        for (double[] c : plan.railCurves) {
            double[][] smp = RailGeom.sample(c[6], c[7], c[8], c[9], c[10], c[11], c[12], c[13], c[14], c[15], 0.5);
            for (int i = 1; i < smp.length; i++) pts.add(new double[]{smp[i][0], smp[i][1], smp[i][2], smp[i][0] - smp[i - 1][0], smp[i][2] - smp[i - 1][2]});
        }
        int blocked = 0, unborne = 0;
        String where = "";
        Set<Long> seen = new HashSet<>();
        for (double[] q : pts) {
            double l = Math.hypot(q[3], q[4]);
            double px = -q[4] / l, pz = q[3] / l;
            int yy0 = (int) Math.floor(q[1] + 1e-6);
            for (int lat = -1; lat <= 1; lat++) {
                int cxl = (int) Math.floor(q[0] + px * lat), czl = (int) Math.floor(q[2] + pz * lat);
                for (int yy = yy0 + 1; yy <= yy0 + 4; yy++) {
                    if (!seen.add(key(cxl, yy, czl))) continue;
                    String b = plan.get(cxl, yy, czl);
                    boolean open = b == null ? yy > s.ground(cxl, czl) : b.equals(CityPlan.AIR) || b.startsWith(CityStation.TRACK_BLOCK + "[") || (cxl == ex && czl == ez && yy == ey + 1 && b.startsWith(CityStation.BUFFER_BLOCK));
                    if (!open && blocked++ == 0) where = b + " at " + cxl + "," + yy + "," + czl;
                }
            }
        }
        for (int[] tb : plan.railTrack) if (!CityChecks.solid(s, plan, tb[0], tb[1] - 1, tb[2])) unborne++;
        CityChecks.check(blocked == 0, n + ": CITY-28 nothing in a train's way over the freight line, 3 across and 4 up (" + blocked + (blocked > 0 ? ", first " + where : "") + ")");
        CityChecks.check(unborne == 0, n + ": CITY-28 every block of the freight track borne (" + unborne + " over air)");
        // the buffer stop and the goods station bound to the siding's track, facing the trains coming in
        boolean dir = RailGeom.DX[sd[2]] + RailGeom.DZ[sd[2]] < 0;
        int binds = 0, stations = 0;
        for (int[] bd : plan.railBinds) {
            String at = plan.get(bd[0], bd[1], bd[2]), target = plan.get(bd[0] + bd[3], bd[1] + bd[4], bd[2] + bd[5]);
            boolean kindOk = bd[7] == 1 ? at != null && at.startsWith(CityStation.BUFFER_BLOCK + "[") : at != null && at.startsWith(CityStation.STATION_BLOCK + "[");
            if (kindOk && target != null && target.startsWith(CityStation.TRACK_BLOCK + "[") && (bd[6] == 1) == dir && bd[1] + bd[4] == ey) binds++;
            if (bd[7] == 0) stations++;
        }
        CityChecks.check(binds == plan.railBinds.size() && stations == 1 && plan.railBinds.size() == 2 && !plan.freightName.isEmpty(), n + ": CITY-28 the siding's buffer stop and goods station \"" + plan.freightName + "\" bound to its track (" + binds + " of " + plan.railBinds.size() + ")");
        // level crossings on the paving; no house on the line's ground; nothing in the open water
        int offRoad = 0, housed = 0, wet = 0;
        for (int[] tb : plan.railTrack) {
            Integer sl = plan.street.get(CityPlan.cell(tb[0], tb[2]));
            if (sl != null && tb[1] != sl + 1 && tb[1] - 1 - sl < com.yourname.radaraddon.campaign.rail.RailPlanner.OVER) offRoad++;   // on its paving, or a bridge over it
            if (s.wet(tb[0], tb[2]) && !plan.ponds.contains(CityPlan.cell(tb[0], tb[2])) && !plan.portPiers.contains(CityPlan.cell(tb[0], tb[2]))) wet++;
        }
        Set<Long> built = new HashSet<>();
        for (CityPlan.House h : plan.houses) {
            if (h.cells != null) built.addAll(h.cells);
            else for (int a = h.rect[0]; a <= h.rect[2]; a++) for (int b = h.rect[1]; b <= h.rect[3]; b++) built.add(CityPlan.cell(a, b));
        }
        for (long c : plan.rail) if (built.contains(c)) housed++;
        CityChecks.check(offRoad == 0, n + ": CITY-28 every level crossing on its street's paving, or a bridge 5 clear over it (" + offRoad + " track blocks neither)");
        CityChecks.check(housed == 0 && wet == 0, n + ": CITY-28 no house on the line's ground (" + housed + "), no track in open water (" + wet + ")");
        System.out.printf(Locale.ROOT, "  %s freight line: %.0f blocks, %d curves, %d level crossing points, siding at %d,%d along %s, %s%n", n, plan.railLength, plan.railCurves.size(), plan.railCrossings, sd[0] - s.cx, sd[1] - s.cz, RailGeom.shape(sd[2]), plan.freightName);
    }

    /** "" when Create takes the curve (TrackPlacement's own rules), else why not. */
    static String curveWhy(double[] c) {
        double a1x = c[12], a1z = c[13], a2x = c[14], a2z = c[15];
        double rise = c[10] - c[7];
        int kind = (int) c[16];
        if (kind == 0) {
            double dot = -(a1x * a2x + a1z * a2z);
            if (Math.abs(dot - Math.sqrt(0.5)) > 1e-6 || Math.abs(rise) > 1e-9) return "a bend not 45 degrees and level at " + (int) c[0] + "," + (int) c[2];
            return "";
        }
        if (Math.abs(a1x + a2x) > 1e-9 || Math.abs(a1z + a2z) > 1e-9 || (a1x != 0 && a1z != 0 && kind == 2)) return "a straight curve's ends not along one heading at " + (int) c[0] + "," + (int) c[2];
        // between the end blocks' middles: along the heading and across it (TrackPlacement measures between the curve's faces, one less)
        double bx = c[3] - c[0], bz = c[5] - c[2], l = Math.hypot(a1x, a1z), along = (bx * a1x + bz * a1z) / l, across = Math.abs(-bx * a1z + bz * a1x) / l;
        if (kind == 2) {
            double need = across <= 1 ? 3 : 2 * across;   // TrackPlacement: an S-curve's faces at least twice across apart (3 for one)
            if (Math.abs(rise) > 1e-9 || across > 6.5 || along - 1 < need - 1e-9) return "an S-curve not level, too far across or too short at " + (int) c[0] + "," + (int) c[2] + " (along " + along + ", across " + across + ")";
            return "";
        }
        double abs = Math.abs(rise), run = Math.hypot(bx, bz);
        if (across > 1e-6 || abs > 4 + 1e-9 || run + 1 < Math.max(abs < 4 ? 4 * abs : 3 * abs, 6) - 1e-9) return "a slope too steep or off its line at " + (int) c[0] + "," + (int) c[2] + " (rise " + abs + " over " + run + ")";   // as RailChecks: TrackPlacement's too_steep
        return "";
    }

    static long key(int x, int y, int z) {
        return ((long) (x & 0x3ffffff) << 38) | ((long) (z & 0x3ffffff) << 12) | (y & 0xfff);
    }

    static double[] unit(double x, double z) {
        double l = Math.hypot(x, z);
        return new double[]{x / l, z / l};
    }

    static int heading(double x, double z) {
        int best = 0;
        double bd = -2;
        double[] u = unit(x, z);
        for (int h = 0; h < 8; h++) {
            double[] v = unit(RailGeom.DX[h], RailGeom.DZ[h]);
            double d = u[0] * v[0] + u[1] * v[1];
            if (d > bd) { bd = d; best = h; }
        }
        return best;
    }
}
