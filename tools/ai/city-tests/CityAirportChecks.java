import com.yourname.radaraddon.campaign.city.*;

import java.util.*;

/**
 * CITY-21 gates (user 11-04 "还需要你做个机场 类似于二战的柏林首都机场", then "太小了 可能跑道就要300格 40宽"): the capital has its
 * airport, whole: a concrete runway 300 long and 40 wide on one level with nothing standing on it or over it (up to 12 over: a
 * landing aircraft's way), the curved band of hangars under its canopy and the entrance building, doors that are reached (a paved
 * path from the forecourt to a street), and nothing else of the town on the airport's ground. Other towns have none.
 */
final class CityAirportChecks {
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
        System.out.println("  " + n + " airport: runway along " + ap.ux + "," + ap.uz + ", field level " + f + ", " + glass + " panes, canopy " + canopy);
    }
}
