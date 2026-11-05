import com.yourname.radaraddon.campaign.city.*;

import java.util.*;

/**
 * CITY-21 gates (user 11-04 "还需要你做个机场 类似于二战的柏林首都机场", then "太小了 可能跑道就要300格 40宽"): the capital has its
 * airport, whole: a concrete runway 300 long and 40 wide on one level with nothing standing on it or over it (up to 12 over: a
 * landing aircraft's way), the curved band of hangars under its canopy and the entrance building, doors that are reached (a paved
 * path from the forecourt to a street), and nothing else of the town on the airport's ground. Other towns have none.
 */
final class CityAirportChecks {
    /** Walked through: air, nothing, a door, a carpet. */
    static boolean pass(String id) {
        return id == null || id.endsWith(":air") || id.contains("_door") || id.contains("carpet");
    }

    static void gates(CityChecks.Scene s, CityParams p, CityPlan plan) {
        String n = s.name;
        CityAirport ap = plan.airport;
        if (!p.capital) {
            CityChecks.check(ap == null, n + ": CITY-21 an airport only in the capital");
            return;
        }
        CityChecks.check(ap != null, n + ": CITY-21 the capital has its airport" + (ap == null ? " (" + String.join("; ", plan.log.stream().filter(l -> l.contains("airport")).toList()) + ")" : ""));
        if (ap == null) return;
        int f = ap.floor, run = 0, flat = 0, over = 0;
        String where = "";
        for (int a = CityAirport.RUN_A0; a <= CityAirport.RUN_A1; a++)
            for (int b = CityAirport.RUN_B0; b <= CityAirport.RUN_B1; b++) {
                int x = ap.x(a, b), z = ap.z(a, b);
                String top = plan.get(x, f - 1, z);
                if (top != null && (top.contains("smooth_stone") || top.contains("white_concrete"))) run++;
                if (top != null && CityJoinChecks.solid(top)) flat++;
                for (int y = f; y <= f + 12; y++) {
                    String o = plan.get(x, y, z);
                    if (o != null && !o.endsWith(":air")) { over++; if (where.isEmpty()) where = o + " at " + x + "," + y + "," + z; }
                }
            }
        int cells = (CityAirport.RUN_A1 - CityAirport.RUN_A0 + 1) * (CityAirport.RUN_B1 - CityAirport.RUN_B0 + 1);
        CityChecks.check(cells >= 300 * 40 && run == cells && flat == cells, n + ": CITY-21 a concrete runway " + (CityAirport.RUN_A1 - CityAirport.RUN_A0 + 1) + " x " + (CityAirport.RUN_B1 - CityAirport.RUN_B0 + 1) + " on one level (" + run + "/" + cells + ")");
        CityChecks.check(over == 0, n + ": CITY-21 nothing on or over the runway up to 12 (" + over + (where.isEmpty() ? "" : ", first " + where) + ")");
        // the band: its hangar front glazed and its canopy over the apron, the length of the arc
        int glass = 0, canopy = 0;
        for (int a = 0; a <= CityAirport.LEN; a++)
            for (int b = 0; b <= CityAirport.COURT_B1; b++) {
                for (int y = f; y < f + CityAirport.BAND_TOP; y++) { String o = plan.get(ap.x(a, b), y, ap.z(a, b)); if (o != null && o.contains("glass_pane")) glass++; }
                String c = plan.get(ap.x(a, b), f + CityAirport.CANOPY_Y, ap.z(a, b));
                if (c != null && (c.contains("smooth_stone_slab") || c.contains("smooth_sandstone"))) canopy++;
            }
        CityChecks.check(glass >= 600 && canopy >= 600, n + ": CITY-21 the curved band: glazed hangar fronts and the canopy over the apron (" + glass + " panes, " + canopy + " canopy cells)");
        // CITY-22 (user 11-04 "然后再丰富一下机场的设施"): every facility there, each still standing as the airport wrote it
        Map<String, Integer> kinds = new TreeMap<>();
        List<String> lost = new ArrayList<>();
        for (CityAirport.Mark m : plan.airportMarks) {
            kinds.merge(m.what, 1, Integer::sum);
            if (!m.id.equals(plan.get(m.x, m.y, m.z))) lost.add(m.what + " at " + m.x + "," + m.y + "," + m.z + " is " + plan.get(m.x, m.y, m.z));
        }
        Map<String, Integer> want = new TreeMap<>(Map.ofEntries(Map.entry("maintenance hangar", 2), Map.entry("workshop", 2), Map.entry("fuel tank", 3),
                Map.entry("pump house", 1), Map.entry("fire station", 1), Map.entry("fire engine", 1), Map.entry("revetment", 2), Map.entry("fighter", 4),
                Map.entry("heavy flak", 1), Map.entry("light flak", 4), Map.entry("searchlight", 1), Map.entry("radio mast", 1), Map.entry("radio hut", 1),
                Map.entry("weather station", 1), Map.entry("fuel bowser", 3), Map.entry("baggage train", 1), Map.entry("car", 6), Map.entry("wind sock", 2)));
        List<String> short_ = new ArrayList<>();
        for (Map.Entry<String, Integer> e : want.entrySet()) if (kinds.getOrDefault(e.getKey(), 0) < e.getValue()) short_.add(e.getKey() + " " + kinds.getOrDefault(e.getKey(), 0) + "/" + e.getValue());
        int approach = 0;
        for (int a = 0; a < CityAirport.RUN_A0 - 3; a++) for (int b = CityAirport.RUN_B0; b <= CityAirport.RUN_B1; b++) if ("minecraft:sea_lantern".equals(plan.get(ap.x(a, b), f - 1, ap.z(a, b)))) approach++;
        CityChecks.check(short_.isEmpty() && lost.isEmpty() && approach >= 8, n + ": CITY-22 the airport's facilities, all standing (missing " + short_ + ", overwritten " + lost.stream().limit(3).toList() + ", approach lights " + approach + " >= 8)");
        System.out.println("  " + n + " airport facilities: " + kinds + ", approach lights " + approach);
        // CITY-23 (user 11-04 "正好把航站楼里面的内购做一下"): the terminal within - furnished, its stairs and ladders climbing, and a way on
        // foot from the forecourt through a door, the hall and the concourse out to the field
        Map<String, Integer> inside = new TreeMap<>(Map.ofEntries(Map.entry("hall pillar", 4), Map.entry("pillar capital", 4), Map.entry("gallery stair", 14),
                Map.entry("gallery", 2), Map.entry("gallery armchair", 4), Map.entry("reading nook", 2), Map.entry("check-in counter", 2), Map.entry("counter chair", 6),
                Map.entry("departure board", 2), Map.entry("clock", 1), Map.entry("bench", 4), Map.entry("pendant", 3), Map.entry("coffer light", 10),
                Map.entry("hall sconce", 8), Map.entry("floor band", 1), Map.entry("floor light", 2), Map.entry("planter", 4), Map.entry("customs desk", 2),
                Map.entry("concourse bench", 2), Map.entry("gate board", 1), Map.entry("office desk", 40), Map.entry("office chair", 40), Map.entry("desk lamp", 20),
                Map.entry("chiseled shelf", 20), Map.entry("office ladder", 6), Map.entry("hangar workbench", 10), Map.entry("oil drums", 10),
                Map.entry("restaurant table", 6), Map.entry("bar", 1), Map.entry("bar stool", 3), Map.entry("kitchen", 1), Map.entry("wing door", 2),
                Map.entry("wing desk", 3), Map.entry("wing chair", 3)));
        List<String> thin = new ArrayList<>(), stuck = new ArrayList<>();
        for (Map.Entry<String, Integer> e : inside.entrySet()) if (kinds.getOrDefault(e.getKey(), 0) < e.getValue()) thin.add(e.getKey() + " " + kinds.getOrDefault(e.getKey(), 0) + "/" + e.getValue());
        for (CityAirport.Mark m : plan.airportMarks) {
            if (m.what.equals("gallery stair") && !(pass(plan.get(m.x, m.y + 1, m.z)) && pass(plan.get(m.x, m.y + 2, m.z)))) stuck.add("stair " + m.x + "," + m.y + "," + m.z);
            if (m.what.equals("office ladder")) {
                boolean up = true;
                for (int k = 0; k <= 10; k++) { String o = plan.get(m.x, m.y + k, m.z); up &= o != null && o.startsWith("minecraft:ladder"); }
                if (!up || !pass(plan.get(m.x, m.y + 11, m.z)) || !pass(plan.get(m.x, m.y + 12, m.z))) stuck.add("ladder " + m.x + "," + m.y + "," + m.z);
            }
        }
        Set<Long> seen = new HashSet<>();
        ArrayDeque<int[]> q = new ArrayDeque<>();
        q.add(new int[]{(int) CityAirport.AC, CityAirport.ENT_B1 + 1});
        seen.add(CityPlan.cell((int) CityAirport.AC, CityAirport.ENT_B1 + 1));
        boolean field = false;
        while (!q.isEmpty() && !field) {
            int[] c = q.poll();
            if (c[1] <= CityAirport.TAXI_B1) { field = true; break; }
            for (int[] d : new int[][]{{1, 0}, {-1, 0}, {0, 1}, {0, -1}}) {
                int a = c[0] + d[0], b = c[1] + d[1];
                if (a < 0 || a > CityAirport.LEN || b < 0 || b > CityAirport.COURT_B1 + 2 || !seen.add(CityPlan.cell(a, b))) continue;
                int x = ap.x(a, b), z = ap.z(a, b);
                String under = plan.get(x, f - 1, z);
                if (under != null && CityJoinChecks.solid(under) && pass(plan.get(x, f, z)) && pass(plan.get(x, f + 1, z))) q.add(new int[]{a, b});
            }
        }
        CityChecks.check(thin.isEmpty() && stuck.isEmpty() && field, n + ": CITY-23 the terminal within: furnished (short " + thin + "), stairs and ladders climb (" + stuck.stream().limit(3).toList() + "), the forecourt's doors lead on foot through the hall to the field (" + field + ")");
        boolean path = plan.log.stream().anyMatch(l -> l.startsWith("airport at") && !l.contains("path none") && !l.contains("avenue none"));
        CityChecks.check(path, n + ": CITY-21 a path from the airport's forecourt to a street");
        Set<Long> zone = ap.zone();
        int houses = 0;
        for (CityPlan.House h : plan.houses) {
            if (h.cells != null) { for (long c : h.cells) if (zone.contains(c)) houses++; }
            else for (int x = h.rect[0]; x <= h.rect[2]; x++) for (int z = h.rect[1]; z <= h.rect[3]; z++) if (zone.contains(CityPlan.cell(x, z))) houses++;
        }
        int streets = 0;
        for (long c : plan.street.keySet()) if (zone.contains(c)) streets++;
        CityChecks.check(houses == 0 && streets == 0, n + ": CITY-21 the airport's ground is its own (house cells " + houses + ", street cells " + streets + ")");
        CityTerraformBench.banks(s, plan);                       // CITY-21 §11: its banks walkable, no water let in, kept
        System.out.println("  " + n + " airport: runway along " + ap.ux + "," + ap.uz + ", field level " + f + ", " + glass + " panes, canopy " + canopy);
    }
}
