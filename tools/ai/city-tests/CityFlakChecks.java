import com.yourname.radaraddon.campaign.city.*;

/**
 * CITY-25 gates (user 11-05 "城内街道还需要一部分的防空建筑 比如说防空炮阵地 使用cbc的大炮装饰 还要加上沙袋掩体之类的"): the capital
 * has anti-aircraft positions beside its streets - heavy and light guns of Create Big Cannons parts pointing up from their mounts,
 * sandbags round each, its opening reached from a street on its level, nothing else of the town on the pit - spread over the town;
 * other towns have none.
 */
final class CityFlakChecks {
    static void gates(CityChecks.Scene s, CityParams p, CityPlan plan) {
        String n = s.name;
        if (!p.capital) {
            CityChecks.check(plan.flak.isEmpty(), n + ": CITY-25 anti-aircraft positions only in the capital");
            return;
        }
        int heavy = 0, light = 0, whole = 0, reached = 0, clear = 0;
        double apart = Double.MAX_VALUE;
        String bad = "";
        java.util.Set<Long> houses = new java.util.HashSet<>();
        for (CityPlan.House h : plan.houses) {
            if (h.cells != null) houses.addAll(h.cells);
            else for (int x = h.rect[0]; x <= h.rect[2]; x++) for (int z = h.rect[1]; z <= h.rect[3]; z++) houses.add(CityPlan.cell(x, z));
        }
        for (int[] f : plan.flak) {
            int kind = f[0], x0 = f[1], z0 = f[2], lev = f[3], top = f[4];
            if (kind == 0) heavy++; else light++;
            // the gun standing: its mount, its parts up to the muzzle, all Create Big Cannons
            boolean gun = String.valueOf(plan.get(x0, lev + 1, z0)).startsWith("createbigcannons:cannon_mount");
            for (int y = lev + 2; y <= top; y++) gun &= String.valueOf(plan.get(x0, y, z0)).startsWith("createbigcannons:") && plan.get(x0, y, z0).contains("facing=up");
            int bags = 0;
            double r = kind == 0 ? 6.5 : 5.0;
            // CITY-25 detail: the revetment's posts, the shells in their niches or standing ready, the bank and its cover
            int posts = 0, shells = 0, bank = 0;
            int m = (int) Math.ceil(r);
            boolean onPit = false, in = false;
            for (int x = x0 - m; x <= x0 + m; x++)
                for (int z = z0 - m; z <= z0 + m; z++) {
                    double d = Math.hypot(x - x0, z - z0);
                    if (d > r) continue;
                    long c = CityPlan.cell(x, z);
                    if (houses.contains(c) || plan.street.containsKey(c)) onPit = true;
                    for (int y = lev + 1; y <= lev + 3; y++) {
                        String b = String.valueOf(plan.get(x, y, z));
                        if (b.startsWith("minecraft:mud_brick")) bags++;
                        if (b.startsWith("minecraft:stripped_spruce_log")) posts++;
                        if (b.startsWith("minecraft:lightning_rod")) shells++;
                        if (b.startsWith("minecraft:grass_block") || b.equals("minecraft:azalea")) bank++;
                    }
                    // the way in: a pit cell open over it with a street cell beside it on the pit's level (a step at most)
                    if (d > r - 1.5 && CityChecks.airOrNull(plan.get(x, lev + 1, z)) && CityChecks.airOrNull(plan.get(x, lev + 2, z)))
                        for (int[] dd : new int[][]{{1, 0}, {-1, 0}, {0, 1}, {0, -1}}) {
                            Integer sl = plan.street.get(CityPlan.cell(x + dd[0], z + dd[1]));
                            if (sl != null && Math.abs(sl - lev) <= 1) in = true;
                        }
                }
            boolean ok = gun && bags >= (kind == 0 ? 60 : 30) && posts >= (kind == 0 ? 8 : 4) && shells >= (kind == 0 ? 6 : 1) && bank >= (kind == 0 ? 20 : 12);
            if (ok) whole++;
            else if (bad.isEmpty()) bad = (kind == 0 ? "heavy" : "light") + " at " + x0 + "," + z0 + (gun ? "" : " (gun not standing)") + " sandbags " + bags + ", posts " + posts + ", shells " + shells + ", bank " + bank;
            if (in) reached++;
            if (!onPit) clear++;
            for (int[] g : plan.flak) if (g != f) apart = Math.min(apart, Math.hypot(g[1] - x0, g[2] - z0));
        }
        System.out.printf("  %s flak: %d heavy, %d light; %d whole, %d reached from a street, %d clear of houses and streets; nearest two %.0f apart%n", n, heavy, light, whole, reached, clear, apart);
        boolean synthetic = n.equals("capital");
        CityChecks.check(heavy >= (synthetic ? 6 : 1) && light >= (synthetic ? 10 : 1), n + ": CITY-25 the capital's anti-aircraft positions (" + heavy + " heavy, " + light + " light; the checks' capital 6 and 10, others 1 and more)");
        CityChecks.check(whole == plan.flak.size(), n + ": CITY-25 each gun standing on its mount pointing up; round it the revetment's posts, sandbags, the bank, shells in their niches or ready (" + whole + "/" + plan.flak.size() + (bad.isEmpty() ? "" : "; " + bad) + ")");
        CityChecks.check(reached == plan.flak.size() && clear == plan.flak.size(), n + ": CITY-25 each position opens onto a street on its level (" + reached + "/" + plan.flak.size() + "), nothing else of the town on its pit (" + clear + "/" + plan.flak.size() + ")");
        CityChecks.check(plan.flak.size() < 2 || apart >= 28, n + ": CITY-25 the positions spread over the town (the nearest two " + Math.round(apart) + " apart, >= 28)");
    }
}
