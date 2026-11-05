import com.yourname.radaraddon.campaign.city.*;

/**
 * CITY-24 gates (user 11-05 "房子数可以更大一点 然后首都带一个中央广场 一个地标 类似于巴黎一样 或者柏林"): the capital's round square
 * (ETOILE_MIN across and more), its landmark standing in the middle (the arc after Paris, the gate after Berlin: its piers on the
 * square, its top 28 and more over it) with the main street running through its middle opening, the avenues out of the square,
 * houses round the square facing it, and the synthetic capital's town larger than before (530 houses at radius 230). Other towns
 * keep the plain square.
 */
final class CitySquareChecks {
    static void gates(CityChecks.Scene s, CityParams p, CityPlan plan) {
        String n = s.name;
        if (!p.capital) {
            CityChecks.check(plan.squareRadius == 0 && plan.landmark.isEmpty(), n + ": CITY-24 the round square and its landmark only in the capital");
            return;
        }
        int r = plan.squareRadius, lev = plan.squareLevel;
        CityChecks.check(r >= 28, n + ": CITY-24 the capital's round square (radius " + r + ", >= 28)" + (r == 0 ? " (" + String.join("; ", plan.log.stream().filter(l -> l.startsWith("square")).toList()) + ")" : ""));
        if (r == 0) return;
        // the landmark: its piers on the square (solid over every cell it stands on, none of them the square's), tall
        int standing = 0, top = Integer.MIN_VALUE;
        for (long c : plan.monument) {
            int x = CityPlan.cellX(c), z = CityPlan.cellZ(c);
            boolean solid = !plan.street.containsKey(c);
            for (int y = lev + 1; y <= lev + 5 && solid; y++) { String b = plan.get(x, y, z); if (b == null || b.endsWith(":air")) solid = false; }
            if (solid) standing++;
        }
        int covered = 0, open = 0;
        for (int x = plan.squareX - r; x <= plan.squareX + r; x++)
            for (int z = plan.squareZ - r; z <= plan.squareZ + r; z++) {
                for (int y = lev + 1; y <= lev + 45; y++) { String b = plan.get(x, y, z); if (b != null && !b.endsWith(":air") && Math.hypot(x - plan.squareX, z - plan.squareZ) < 24) top = Math.max(top, y); }
                // the street running under it: a street cell with the landmark over it (12 and more up) and nothing in the way below
                Integer sl = plan.street.get(CityPlan.cell(x, z));
                if (sl == null || Math.hypot(x - plan.squareX, z - plan.squareZ) > 24) continue;
                boolean over = false, clear = true;
                for (int y = sl + 1; y <= sl + 40; y++) {
                    String b = plan.get(x, y, z);
                    boolean air = b == null || b.endsWith(":air");
                    if (y <= sl + 11 && !air) clear = false;
                    if (y > sl + 11 && !air) over = true;
                }
                if (over) { covered++; if (clear) open++; }
            }
        boolean known = plan.landmark.equals("arc") || plan.landmark.equals("gate");
        System.out.printf("  %s square: radius %d at %d,%d level %d; landmark %s standing on %d of %d cells, its top %d over the square; street under it %d cells (%d clear 11 up); avenues %d%n",
                n, r, plan.squareX, plan.squareZ, lev, plan.landmark, standing, plan.monument.size(), top - lev, covered, open, plan.avenues);
        CityChecks.check(known && plan.monument.size() >= 100 && standing == plan.monument.size() && top - lev >= 28,
                n + ": CITY-24 the landmark stands in the square (" + plan.landmark + ": " + standing + "/" + plan.monument.size() + " cells of piers, top " + (top - lev) + " over the square, >= 28)");
        CityChecks.check(open >= 60, n + ": CITY-24 the main street runs through the landmark's middle opening (" + open + " street cells under it clear 11 up, >= 60; " + covered + " under it in all)");
        if (n.equals("capital")) CityChecks.check(plan.avenues >= 3, n + ": CITY-24 avenues out of the square (" + plan.avenues + ", >= 3; on real and extreme ground, where water cuts them, only reported)");
        int facing = 0;
        for (CityPlan.House h : plan.houses) if (Math.hypot(h.outX - plan.squareX, h.outZ - plan.squareZ) <= r + 1.5) facing++;
        System.out.printf("  %s square: %d houses face it%n", n, facing);
        if (n.equals("capital")) CityChecks.check(facing >= 10, n + ": CITY-24 houses round the square face it (" + facing + ", >= 10; on the extreme grounds of the bench only reported)");
        if (n.equals("capital")) CityChecks.check(plan.houses.size() >= 650, n + ": CITY-24 a larger capital (" + plan.houses.size() + " houses, >= 650; 530 at radius 230)");
        // CITY-24b (user 11-05 "首都街道不用非得是直线交叉 你可以用斜线或者曲线去盖 只不过有些房子也是斜的盖"): streets off the compass and
        // curved (rings round the square), turned houses along them
        int curved = 0, slanted = 0, turned = 0;
        for (CityPlan.Street st : plan.streets) {
            double turn = 0;
            for (int i = 1; i < st.n(); i++) turn += Math.abs(Math.atan2(st.dx[i - 1] * st.dz[i] - st.dz[i - 1] * st.dx[i], st.dx[i - 1] * st.dx[i] + st.dz[i - 1] * st.dz[i]));
            if (turn > Math.toRadians(25) && st.n() >= 30) curved++;
            int mid = st.n() / 2;
            if (Math.min(Math.abs(st.dx[mid]), Math.abs(st.dz[mid])) > 0.3) slanted++;
        }
        for (CityPlan.House h : plan.houses) if (h.type.startsWith("angled:")) turned++;
        System.out.printf("  %s streets: %d curved, %d off the compass; %d turned houses%n", n, curved, slanted, turned);
        if (n.equals("capital")) CityChecks.check(curved >= 10 && slanted >= 4 && turned >= 200, n + ": CITY-24b streets round and across the square: " + curved + " curved (>= 10), " + slanted + " off the compass (>= 4), " + turned + " turned houses along them (>= 200)");
    }
}
