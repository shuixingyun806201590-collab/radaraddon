import com.yourname.radaraddon.campaign.city.*;

import java.util.*;

/**
 * CITY-39 gates (user 11-14 "这个效果不太行" over the map of an island capital: whole sectors of it green, no street there):
 * <ol>
 * <li>every town planned as v45: no patch of its dry ground - inside its edge by CityPlanner.GAP_EDGE, nothing built on it - lies
 * farther than CityPlanner.GAP_REACH + 8 from every street over the land (a patch beyond the water no street reaches is not counted)
 * (over the land as it lay, not over ground made on the water nor the ground kept for the airport, the station, the fort and the
 * railway) in GAP_GATE columns or more (the gap streets: MUT_NO_GAP_STREETS 55 leaves the bay capital's); ground GAP_FAR and more from them
 * over the land (a bay's far shore) is beyond the water, not counted;</li>
 * <li>a dry ravine across a town (10 wide, 40 deep) is filled before the grade: the ground 15-60 off it graded within 2 of how it
 * lay (graded as ground it drew a cone of cut: MUT_RAVINE_CONE 56), the ravine under the town filled to within PIT_DEPTH of its rim;</li>
 * <li>the bay capital on real ground (terrain/mc-capital-bay: vanilla 1.20.1, seed 12345, -9704,-10040; a dry ravine west of its
 * square): 420 houses and more (v44: 391).</li>
 * </ol>
 */
final class CityGapChecks {
    private CityGapChecks() {}

    /** The largest patch of empty ground far from every street a town may keep (columns). */
    static final int GAP_GATE = 400;
    /**
     * Ground farther than this from every street over the land is beyond the water (a bay's far shore, reached only round the bay's
     * head), not ground the town left: not counted.
     */
    static final int GAP_FAR = 90;

    static void gates(CityChecks.Scene s, CityParams p, CityPlan plan) {
        if (p.version < 45 || plan.size() == 0) return;
        int[] r = deepest(s, p, plan);
        System.out.printf("  %s gap streets %d, the largest empty patch far from the streets %d columns at %d,%d%n", s.name, plan.gapStreets, r[0], r[1], r[2]);
        CityChecks.check(r[0] < GAP_GATE, s.name + ": CITY-39 no empty patch of the town's ground " + (CityPlanner.GAP_REACH + 8) + " and more from every street in "
                + GAP_GATE + " columns or more (" + r[0] + " at " + r[1] + "," + r[2] + "; gap streets " + plan.gapStreets + ")");
    }

    /**
     * {columns, x, z} of the largest patch of dry ground inside the edge by GAP_EDGE, nothing of the plan on it, farther than
     * GAP_REACH + 8 from every street over the land (8 ways round; land no street reaches over the land is left out).
     */
    static int[] deepest(CityChecks.Scene s, CityParams p, CityPlan plan) {
        long seed = CityChecks.seedOf(s.name);
        int span = (int) Math.ceil(p.radius * 1.1) + 4, size = 2 * span + 1, x0 = s.cx - span, z0 = s.cz - span;
        // the ground the town keeps for its works (the airport's, its banks, the station's, the fort's, the railway's): neither the way
        // to a patch nor part of one (the planner leaves it to them)
        Set<Long> works = new HashSet<>(plan.runway);
        if (plan.airport != null) works.addAll(plan.airport.zone());
        works.addAll(plan.airportBanks.keySet());
        if (plan.station != null) works.addAll(plan.station.zone());
        works.addAll(plan.fortZone);
        works.addAll(plan.rail);
        works.addAll(plan.railWorks);
        works.addAll(plan.monument);
        boolean[] land = new boolean[size * size];
        int[] dist = new int[size * size], queue = new int[size * size];
        Arrays.fill(dist, Integer.MAX_VALUE);
        int head = 0, tail = 0;
        for (int k = 0; k < size * size; k++) {
            int x = x0 + k % size, z = z0 + k / size;
            long c = CityPlan.cell(x, z);
            // CITY-41: a yard path is a way on foot into the block, not a street: not reached from, but ground of a patch
            if (plan.street.containsKey(c) && !plan.yardPaths.contains(c)) { dist[k] = 0; queue[tail++] = k; land[k] = true; continue; }
            land[k] = (s.water(x, z) <= s.ground(x, z) || plan.ponds.contains(c)) && !works.contains(c);   // the land as it lay (not ground made over the water)
        }
        while (head < tail) {
            int k = queue[head++], kx = k % size, kz = k / size;
            for (int dz = -1; dz <= 1; dz++)
                for (int dx = -1; dx <= 1; dx++) {
                    int nx = kx + dx, nz = kz + dz;
                    if ((dx | dz) == 0 || nx < 0 || nz < 0 || nx >= size || nz >= size) continue;
                    int m = nz * size + nx;
                    if (!land[m] || dist[m] != Integer.MAX_VALUE) continue;
                    dist[m] = dist[k] + 1;
                    queue[tail++] = m;
                }
        }
        boolean[] deep = new boolean[size * size];
        for (int k = 0; k < size * size; k++) {
            if (!land[k] || dist[k] > GAP_FAR || dist[k] <= CityPlanner.GAP_REACH + 8) continue;
            int x = x0 + k % size, z = z0 + k / size;
            long c = CityPlan.cell(x, z);
            if (plan.footprint.contains(c) || plan.runway.contains(c)) continue;
            if (Math.hypot(x - s.cx, z - s.cz) > CityPlanner.edge(p, seed, s.cx, s.cz, s.entry, x, z) - CityPlanner.GAP_EDGE) continue;
            deep[k] = true;
        }
        int[] best = {0, 0, 0};
        boolean[] seen = new boolean[size * size];
        for (int k0 = 0; k0 < size * size; k0++) {
            if (!deep[k0] || seen[k0]) continue;
            int n = 0;
            long sx = 0, sz = 0;
            head = 0; tail = 0; queue[tail++] = k0; seen[k0] = true;
            while (head < tail) {
                int k = queue[head++], kx = k % size, kz = k / size;
                n++; sx += kx; sz += kz;
                for (int dz = -1; dz <= 1; dz++)
                    for (int dx = -1; dx <= 1; dx++) {
                        int nx = kx + dx, nz = kz + dz;
                        if ((dx | dz) == 0 || nx < 0 || nz < 0 || nx >= size || nz >= size) continue;
                        int m = nz * size + nx;
                        if (deep[m] && !seen[m]) { seen[m] = true; queue[tail++] = m; }
                    }
            }
            if (n > best[0]) best = new int[]{n, (int) (sx / n) + x0 - s.cx, (int) (sz / n) + z0 - s.cz};
        }
        return best;
    }

    /** The ravine town and the bay capital (once, not per scene; CITY_ONLY: when named). */
    static void run(CityParams p) {
        String only = System.getenv("CITY_ONLY");
        if (only == null || Arrays.asList(only.split(",")).contains("ravine")) ravine(p);
        if (only == null || Arrays.asList(only.split(",")).contains("mc-capital-bay")) bay(p);
    }

    /** CITY-39: a town on a plain a dry ravine runs across (10 wide, 40 deep), 55 east of its centre. */
    static void ravine(CityParams p0) {
        CityChecks.Scene s = new CityChecks.Scene("ravine", 512, 512, Math.PI, (x, z) -> {
            int g = 70 + (int) Math.round(2 * CityChecks.noise(x, z, 24, 9));
            return x >= 562 && x < 572 ? 30 : g;
        }, null);
        s.waterF = (x, z) -> Integer.MIN_VALUE;                  // dry: the ravine's floor below the sea's level and no water in it
        CityParams p = p0.copy();
        p.climate = CityNature.TEMPERATE;
        CityPlan plan = CityPlanner.plan(s, p, s.cx, s.cz, s.entry, CityChecks.seedOf(s.name));
        CityGrading.Surface g = plan.graded;
        int worst = 0, near = 0, rimLow = 0, under = 0;
        for (int x = s.cx - p.radius; x <= s.cx + p.radius; x++)
            for (int z = s.cz - p.radius; z <= s.cz + p.radius; z++) {
                if (Math.hypot(x - s.cx, z - s.cz) > p.radius - 12) continue;
                int l = g.at(x, z), gr = s.ground(x, z);
                if (l == Integer.MIN_VALUE) continue;
                int off = x < 562 ? 562 - x : x >= 572 ? x - 571 : -1;   // -1: in the ravine
                if (off >= 15 && off <= 60) { near++; worst = Math.max(worst, Math.abs(l - gr)); }
                if (off < 0 && plan.footprint.contains(CityPlan.cell(x, z))) { under++; if (l < 68 - CityGrading.PIT_DEPTH) rimLow++; }
            }
        System.out.printf("  ravine: houses %d, the grade 15-60 off the ravine within %d of the ground (%d columns), %d columns of the ravine under the town (%d left low)%n",
                plan.houses.size(), worst, near, under, rimLow);
        CityChecks.check(near > 1000 && worst <= 2, "ravine: CITY-39 a dry ravine filled before the grade, the ground 15-60 off it graded within 2 of how it lay (" + worst + ")");
        CityChecks.check(under > 0 && rimLow == 0, "ravine: CITY-39 the ravine under the town filled to its rim (" + rimLow + " of " + under + " columns low)");
    }

    /** CITY-39: the bay capital on real ground (terrain/mc-capital-bay), where it was half empty. */
    static void bay(CityParams p0) {
        java.io.File f = new java.io.File("tools/ai/city-tests/terrain/mc-capital-bay.bin.gz");
        if (!f.exists()) { CityChecks.check(false, "CITY-39 terrain/mc-capital-bay.bin.gz present"); return; }
        CityChecks.Scene s = CityBlastChecks.wayIn(CityChecks.real("mc-capital-bay.bin.gz"));
        CityParams p = p0.copy();
        p.radius = CityParams.CAPITAL_RADIUS;
        p.capital = true;
        p.province = 0;
        p.climate = CityNature.TEMPERATE;
        CityPlan plan = CityPlanner.plan(s, p, s.cx, s.cz, s.entry, CityChecks.seedOf(s.name));
        int[] r = deepest(s, p, plan);
        System.out.printf("  bay capital: houses %d, gap streets %d, the largest empty patch far from the streets %d at %d,%d%n", plan.houses.size(), plan.gapStreets, r[0], r[1], r[2]);
        CityChecks.check(plan.houses.size() >= 420, "mc-capital-bay: CITY-39 the bay capital 420 houses and more (" + plan.houses.size() + "; v44 391)");
        CityChecks.check(r[0] < GAP_GATE, "mc-capital-bay: CITY-39 no empty patch far from the streets in " + GAP_GATE + " columns or more (" + r[0] + " at " + r[1] + "," + r[2] + ")");
    }
}
