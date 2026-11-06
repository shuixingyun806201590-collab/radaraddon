package com.yourname.radaraddon.campaign.siege;

import com.yourname.radaraddon.campaign.city.CityAirport;
import com.yourname.radaraddon.campaign.city.CityPlan;
import com.yourname.radaraddon.campaign.city.CityStation;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * PL-016 S0: the capture sectors' seeds from a planned town (user 11-06: "广场、机场、火车站、居民区 A/B/C/D、港口", only what the
 * town has), and the cells that make up the town. Deterministic: the same {@link CityPlan} gives the same seeds. Pure Java.
 */
public final class SiegeSeeds {
    /** A quarter with fewer houses than this gets no residential sector (PL-016 4.2). */
    public static final int MIN_HOUSES = 8;

    private SiegeSeeds() {}

    public static List<SiegeZone> of(CityPlan plan) {
        List<SiegeZone> out = new ArrayList<>();
        // the square: the capital's round square, else the plaza cells nearest the centre
        int sx = plan.cx, sz = plan.cz, sl = 0;
        if (plan.squareRadius > 0) {
            sx = plan.squareX; sz = plan.squareZ; sl = plan.squareLevel;
        } else {
            long best = Long.MAX_VALUE;
            double bd = Double.MAX_VALUE;
            for (java.util.Map.Entry<Long, Integer> e : plan.streetKind.entrySet()) {
                if (e.getValue() != 2) continue;
                double d = Math.hypot(CityPlan.cellX(e.getKey()) - plan.cx, CityPlan.cellZ(e.getKey()) - plan.cz);
                if (d < bd || d == bd && e.getKey() < best) { bd = d; best = e.getKey(); }
            }
            if (best != Long.MAX_VALUE) {
                // the plaza's middle: mean of the plaza cells within 12 of the nearest one
                long n = 0, ax = 0, az = 0;
                int bx = CityPlan.cellX(best), bz = CityPlan.cellZ(best);
                for (java.util.Map.Entry<Long, Integer> e : plan.streetKind.entrySet()) {
                    if (e.getValue() != 2) continue;
                    int x = CityPlan.cellX(e.getKey()), z = CityPlan.cellZ(e.getKey());
                    if (Math.abs(x - bx) <= 12 && Math.abs(z - bz) <= 12) { ax += x; az += z; n++; }
                }
                sx = (int) Math.round((double) ax / n); sz = (int) Math.round((double) az / n);
            }
            Integer lv = plan.street.get(CityPlan.cell(sx, sz));
            sl = lv == null ? 0 : lv;
        }
        out.add(new SiegeZone(SiegeZone.SQUARE, "", sx, sz, sl));
        // the airport: the middle of its facilities
        if (plan.airport != null && !plan.airportMarks.isEmpty()) {
            long ax = 0, az = 0;
            for (CityAirport.Mark m : plan.airportMarks) { ax += m.x; az += m.z; }
            int n = plan.airportMarks.size();
            out.add(new SiegeZone(SiegeZone.AIRPORT, "", (int) Math.round((double) ax / n), (int) Math.round((double) az / n), plan.airport.floor));
        }
        // the station: its building's middle
        if (plan.station != null) {
            CityStation st = plan.station;
            out.add(new SiegeZone(SiegeZone.STATION, "", st.x(CityStation.MID, 10), st.z(CityStation.MID, 10), st.floor));
        }
        // the harbour: the middle of its quays (else of its harbour works), moved onto the nearest street or lot cell
        Set<Long> works = !plan.quay.isEmpty() ? plan.quay : plan.harbour;
        if (!works.isEmpty()) {
            long ax = 0, az = 0;
            for (long c : works) { ax += CityPlan.cellX(c); az += CityPlan.cellZ(c); }
            int hx = (int) Math.round((double) ax / works.size()), hz = (int) Math.round((double) az / works.size());
            long snap = nearest(plan, hx, hz, works);
            out.add(new SiegeZone(SiegeZone.HARBOUR, "", CityPlan.cellX(snap), CityPlan.cellZ(snap), levelAt(plan, snap)));
        }
        // the quarters: houses by quarter round the square (north, east, south, west), each at its house nearest the quarter's mean
        String[] letters = {"A", "B", "C", "D"};
        int next = 0;
        for (int q = 0; q < 4; q++) {
            List<int[]> hs = new ArrayList<>();
            for (CityPlan.House h : plan.houses) {
                int hx = (h.rect[0] + h.rect[2]) / 2, hz = (h.rect[1] + h.rect[3]) / 2;
                if (quarter(hx - sx, hz - sz) == q) hs.add(new int[]{hx, hz});
            }
            if (hs.size() < MIN_HOUSES) continue;
            double mx = 0, mz = 0;
            for (int[] h : hs) { mx += h[0]; mz += h[1]; }
            mx /= hs.size(); mz /= hs.size();
            // the house nearest the quarter's mean that keeps apart from the seeds already placed (the works win); in a compact
            // harbour town (city7 bay / estuary) the very nearest often sits by the harbour or station seed, so walk outward
            final double fx = mx, fz = mz;
            hs.sort((h1, h2) -> {
                int c = Double.compare(Math.hypot(h1[0] - fx, h1[1] - fz), Math.hypot(h2[0] - fx, h2[1] - fz));
                return c != 0 ? c : h1[0] != h2[0] ? Integer.compare(h1[0], h2[0]) : Integer.compare(h1[1], h2[1]);
            });
            int[] pick = null;
            for (int[] h : hs) {
                boolean clear = true;
                for (SiegeZone z : out) if (Math.hypot(z.x - h[0], z.z - h[1]) < SiegeZone.RADIUS[SiegeZone.HOME] + SiegeZone.RADIUS[z.kind]) { clear = false; break; }
                if (clear) { pick = h; break; }
            }
            if (pick == null) continue;
            long snap = nearest(plan, pick[0], pick[1], null);
            out.add(new SiegeZone(SiegeZone.HOME, letters[next++], CityPlan.cellX(snap), CityPlan.cellZ(snap), levelAt(plan, snap)));
        }
        return out;
    }

    /** 0 north (-z), 1 east (+x), 2 south (+z), 3 west (-x). */
    static int quarter(int dx, int dz) {
        if (Math.abs(dz) >= Math.abs(dx)) return dz < 0 ? 0 : 2;
        return dx > 0 ? 1 : 3;
    }

    /** The town's cells: within its radius, plus its streets, lots, harbour works and runway (the airport lies on the rim). */
    public static Set<Long> cityCells(CityPlan plan) {
        Set<Long> out = new HashSet<>();
        int r = plan.radius;
        for (int x = plan.cx - r; x <= plan.cx + r; x++)
            for (int z = plan.cz - r; z <= plan.cz + r; z++)
                if (Math.hypot(x - plan.cx, z - plan.cz) <= r) out.add(CityPlan.cell(x, z));
        out.addAll(plan.street.keySet());
        out.addAll(plan.lots);
        out.addAll(plan.harbour);
        out.addAll(plan.quay);
        out.addAll(plan.pier);
        out.addAll(plan.runway);
        return out;
    }

    /**
     * PL-016 S3 fallback when the town's plan cannot be had (a town built before the current planner version: after a restart
     * CampaignCityBuild neither keeps nor re-plans it): the square at the centre and four quarters A-D (north, east, south,
     * west) half way out. No station, harbour or airport sector, since without the plan their places are unknown.
     */
    public static List<SiegeZone> fallback(int cx, int cz, int r, int level) {
        List<SiegeZone> out = new ArrayList<>();
        out.add(new SiegeZone(SiegeZone.SQUARE, "", cx, cz, level));
        int h = Math.max(SiegeZone.RADIUS[SiegeZone.HOME] + SiegeZone.RADIUS[SiegeZone.SQUARE], r / 2);
        int[][] at = {{0, -h}, {h, 0}, {0, h}, {-h, 0}};
        String[] letters = {"A", "B", "C", "D"};
        for (int q = 0; q < 4; q++) out.add(new SiegeZone(SiegeZone.HOME, letters[q], cx + at[q][0], cz + at[q][1], level));
        return out;
    }

    /** PL-016 S3: the town as the running siege cuts it - the disc of its radius (independent of later planner versions). */
    public static Set<Long> disc(int cx, int cz, int r) {
        Set<Long> out = new HashSet<>();
        for (int x = cx - r; x <= cx + r; x++)
            for (int z = cz - r; z <= cz + r; z++)
                if (Math.hypot(x - cx, z - cz) <= r) out.add(CityPlan.cell(x, z));
        return out;
    }

    /** Seeds as saved ({@code siegeSeeds}): kind, letter index (-1 none), x, z, level per seed. */
    public static int[] pack(List<SiegeZone> seeds) {
        int[] o = new int[seeds.size() * 5];
        for (int i = 0; i < seeds.size(); i++) {
            SiegeZone s = seeds.get(i);
            o[5 * i] = s.kind;
            o[5 * i + 1] = s.letter.isEmpty() ? -1 : s.letter.charAt(0) - 'A';
            o[5 * i + 2] = s.x;
            o[5 * i + 3] = s.z;
            o[5 * i + 4] = s.level;
        }
        return o;
    }

    /** The saved seeds back; empty when the array does not fit (wrong length, unknown kind). */
    public static List<SiegeZone> unpack(int[] o) {
        List<SiegeZone> out = new ArrayList<>();
        if (o == null || o.length == 0 || o.length % 5 != 0) return out;
        for (int i = 0; i < o.length; i += 5) {
            if (o[i] < 0 || o[i] >= SiegeZone.RADIUS.length || o[i + 1] > 3) return new ArrayList<>();
            out.add(new SiegeZone(o[i], o[i + 1] < 0 ? "" : String.valueOf((char) ('A' + o[i + 1])), o[i + 2], o[i + 3], o[i + 4]));
        }
        return out;
    }

    private static long nearest(CityPlan plan, int x, int z, Set<Long> also) {
        long best = CityPlan.cell(x, z);
        double bd = Double.MAX_VALUE;
        for (int r = 0; r <= 24 && bd == Double.MAX_VALUE; r++)
            for (int dx = -r; dx <= r; dx++)
                for (int dz = -r; dz <= r; dz++) {
                    if (Math.max(Math.abs(dx), Math.abs(dz)) != r) continue;
                    long c = CityPlan.cell(x + dx, z + dz);
                    if (!plan.street.containsKey(c) && !plan.lots.contains(c) && (also == null || !also.contains(c))) continue;
                    double d = Math.hypot(dx, dz);
                    if (d < bd) { bd = d; best = c; }
                }
        return best;
    }

    private static int levelAt(CityPlan plan, long c) {
        Integer l = plan.street.get(c);
        return l == null ? 0 : l;
    }
}
