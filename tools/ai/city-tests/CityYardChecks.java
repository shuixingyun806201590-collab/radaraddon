import com.yourname.radaraddon.campaign.city.*;

import java.util.*;

/**
 * CITY-41 gates (user 11-16 "可以 那就照你的来": the blocks' yards built on - workshops, stables, storehouses, CityYards):
 * <ol>
 * <li>the capital 30 yard buildings and more, of all three kinds (MUT_NO_YARDS 59 leaves none);</li>
 * <li>every one's door reached from a carriageway: from the cell before it over paved ground, a block's step at most from one cell to
 * the next (MUT_YARD_NO_PATH 60 leaves them unpaved);</li>
 * <li>every one lit on every floor (a lamp within its walls at each storey), clear of every house (no cell of it beside a house's)
 * and of the water.</li>
 * </ol>
 * Their doors and roofs are CityInteriorChecks' and the roof-stair rule's, over the whole plan as any house's.
 */
final class CityYardChecks {
    private CityYardChecks() {}

    static final int CAPITAL_YARDS = 30;

    static void gates(CityChecks.Scene s, CityParams p, CityPlan plan) {
        if (p.version < 47 || plan.size() == 0 || !(p.capital || p.radius >= CityPlanner.YARD_TOWN_RADIUS)) return;
        int[] kinds = new int[CityYards.KINDS.length];
        int unreached = 0, dark = 0, touching = 0, wet = 0;
        List<String> where = new ArrayList<>();
        // the carriageways: every street's samples' cells within its half width
        Set<Long> carriage = new HashSet<>();
        for (CityPlan.Street st : plan.streets)
            for (int i = 0; i < st.n(); i++)
                for (int l = -p.streetHalf + 1; l <= p.streetHalf - 1; l++)
                    carriage.add(CityPlan.cell((int) Math.round(st.x[i] - st.dz[i] * l), (int) Math.round(st.z[i] + st.dx[i] * l)));
        Set<Long> houses = new HashSet<>();
        for (CityPlan.House h : plan.houses) {
            if (h.cells != null) { houses.addAll(h.cells); continue; }
            for (int x = h.rect[0]; x <= h.rect[2]; x++) for (int z = h.rect[1]; z <= h.rect[3]; z++) houses.add(CityPlan.cell(x, z));
        }
        for (CityYards.Yard y : plan.yards) {
            kinds[y.kind]++;
            // the cell before the door, then paved ground to a carriageway
            int ox = y.doorX, oz = y.doorZ;
            switch (y.facing) { case 0: oz--; break; case 2: oz++; break; case 1: ox++; break; default: ox--; }
            boolean reached = false;
            Integer l0 = plan.street.get(CityPlan.cell(ox, oz));
            if (l0 != null && Math.abs(l0 - (y.floor - 1)) <= 1) {
                ArrayDeque<long[]> q = new ArrayDeque<>();
                Set<Long> seen = new HashSet<>();
                q.add(new long[]{ox, oz, l0});
                seen.add(CityPlan.cell(ox, oz));
                while (!q.isEmpty() && !reached) {
                    long[] e = q.poll();
                    if (carriage.contains(CityPlan.cell((int) e[0], (int) e[1]))) { reached = true; break; }
                    if (seen.size() > 4000) break;
                    for (int[] d : new int[][]{{1, 0}, {-1, 0}, {0, 1}, {0, -1}}) {
                        int nx = (int) e[0] + d[0], nz = (int) e[1] + d[1];
                        long c = CityPlan.cell(nx, nz);
                        Integer lv = plan.street.get(c);
                        if (lv == null || Math.abs(lv - e[2]) > 1 || !seen.add(c)) continue;
                        q.add(new long[]{nx, nz, lv});
                    }
                }
            }
            if (!reached) { unreached++; if (where.size() < 6) where.add(CityYards.KINDS[y.kind] + " door " + y.doorX + "," + y.doorY + "," + y.doorZ + " unreached"); }
            // a lamp on every floor (the storehouse's upper floor 4 over its lower)
            for (int k = 0; k < CityYards.STOREYS[y.kind]; k++) {
                boolean lit = false;
                for (int x = y.rect[0]; x <= y.rect[2] && !lit; x++)
                    for (int z = y.rect[1]; z <= y.rect[3] && !lit; z++)
                        for (int yy = y.floor + 4 * k; yy <= y.floor + 4 * k + 3 && !lit; yy++) {
                            String b = plan.get(x, yy, z);
                            if (b != null && (b.contains("lantern") || b.contains("torch") || b.contains("glowstone") || b.contains("sea_lantern"))) lit = true;
                        }
                if (!lit) { dark++; if (where.size() < 6) where.add(CityYards.KINDS[y.kind] + " floor " + k + " dark at " + y.rect[0] + "," + y.rect[1]); }
            }
            boolean touch = false, inWater = false;
            for (int x = y.rect[0]; x <= y.rect[2]; x++)
                for (int z = y.rect[1]; z <= y.rect[3]; z++) {
                    // a puddle the grade filled is ground (CITY-8's houses too; CITY-46: mc-river-hills' yard over one)
                    if (s.water(x, z) > s.ground(x, z) && !plan.ponds.contains(CityPlan.cell(x, z))) inWater = true;
                    for (int[] d : new int[][]{{0, 0}, {1, 0}, {-1, 0}, {0, 1}, {0, -1}}) if (houses.contains(CityPlan.cell(x + d[0], z + d[1]))) touch = true;
                }
            if (touch) { touching++; if (where.size() < 6) where.add(CityYards.KINDS[y.kind] + " against a house at " + y.rect[0] + "," + y.rect[1]); }
            if (inWater) wet++;
        }
        int all = plan.yards.size();
        System.out.printf("  %s CITY-41 yards %d %s; unreached %d, dark floors %d, against a house %d, in the water %d%s%n", s.name, all, Arrays.toString(kinds), unreached, dark, touching, wet, where.isEmpty() ? "" : " " + where);
        if (p.capital) CityChecks.check(all >= CAPITAL_YARDS && kinds[0] > 0 && kinds[1] > 0 && kinds[2] > 0,
                s.name + ": CITY-41 the capital's yards built on, " + CAPITAL_YARDS + " buildings and more of all three kinds (" + all + " " + Arrays.toString(kinds) + ")");
        CityChecks.check(unreached == 0, s.name + ": CITY-41 every yard building's door reached from a street over paved ground (" + unreached + " of " + all + " not" + (where.isEmpty() ? "" : " " + where) + ")");
        CityChecks.check(dark == 0 && touching == 0 && wet == 0, s.name + ": CITY-41 every yard building lit on every floor, clear of the houses and the water (" + dark + " dark floors, " + touching + " against a house, " + wet + " in the water)");
    }
}
