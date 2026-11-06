import com.yourname.radaraddon.campaign.city.*;

/**
 * CITY-25 gates (user 11-05 "城内街道还需要一部分的防空建筑 比如说防空炮阵地 使用cbc的大炮装饰 还要加上沙袋掩体之类的"): the capital
 * has anti-aircraft positions beside its streets - heavy and light guns of Create Big Cannons parts pointing up from their mounts,
 * sandbags round each, its opening reached from a street on its level, nothing else of the town on the pit - spread over the town.
 * PL-016 S4a (user 11-06 "城镇防空圈"): every town has them - the capital 20 guns (6 heavy, 7 light pairs), a town 8 (2 heavy, 3 light
 * pairs) - and the plan lists each gun's muzzle: the air block over its barrel's top, nothing over it up to the sky (the shells are
 * made there), its position and kind matching.
 */
final class CityFlakChecks {
    static void gates(CityChecks.Scene s, CityParams p, CityPlan plan) {
        String n = s.name;
        guns(s, p, plan);
        older(s, p, plan);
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
        int wantHeavy = p.capital ? 6 : 2, wantLight = p.capital ? 7 : 3;
        CityChecks.check(heavy == wantHeavy && light == wantLight, n + ": PL-016 S4a the town's anti-aircraft positions (" + heavy + " heavy, " + light + " light; " + (p.capital ? "the capital 6 and 7" : "a town 2 and 3") + ")");
        CityChecks.check(whole == plan.flak.size(), n + ": CITY-25 each gun standing on its mount pointing up; round it the revetment's posts, sandbags, the bank, shells in their niches or ready (" + whole + "/" + plan.flak.size() + (bad.isEmpty() ? "" : "; " + bad) + ")");
        CityChecks.check(reached == plan.flak.size() && clear == plan.flak.size(), n + ": CITY-25 each position opens onto a street on its level (" + reached + "/" + plan.flak.size() + "), nothing else of the town on its pit (" + clear + "/" + plan.flak.size() + ")");
        CityChecks.check(plan.flak.size() < 2 || apart >= (p.capital ? 28 : 15), n + ": CITY-25 the positions spread over the town (the nearest two " + Math.round(apart) + " apart, >= " + (p.capital ? 28 : 15) + ")");
    }

    /** The barrels {x, y, z, kind} a plan writes: each heavy barrel block, each light gun's flanged section (CityGuns). */
    static java.util.List<int[]> barrels(CityPlan plan) {
        java.util.List<int[]> out = new java.util.ArrayList<>();
        plan.forEach((x, y, z, id) -> {
            if (CityGuns.heavyBarrel(id)) out.add(new int[]{x, y, z, CityGuns.HEAVY});
            else if (CityGuns.lightMuzzle(id)) out.add(new int[]{x, y, z, CityGuns.LIGHT});
        });
        return out;
    }

    static String key(int[] g) { return g[0] + "," + g[1] + "," + g[2] + "/" + g[3]; }

    /**
     * PL-016 S4a, towns built before S4a: (1) the guns known again from the barrels the builder wrote (CityGuns.fromBarrels) are the
     * plan's own - the same muzzles, kinds and pairs; (2) the capital as it was built before (6 heavy, 10 light pairs: three pairs
     * more) fires 20 - its heavy guns and the 7 pairs spread farthest; (3) a town gets its 8 afterwards on the ring round it
     * (CityFlakRetrofit): outside its disc, on dry ground within 5 of each pit's level, apart, each muzzle open to the sky, and the
     * same sites and blocks every time.
     */
    static void older(CityChecks.Scene s, CityParams p, CityPlan plan) {
        String n = s.name;
        java.util.List<int[]> known = CityGuns.fromBarrels(barrels(plan));
        java.util.Set<String> mine = new java.util.HashSet<>(), again = new java.util.HashSet<>();
        for (int[] g : plan.guns) mine.add(key(g));
        for (int[] g : known) again.add(key(g));
        java.util.Map<Integer, java.util.Set<String>> pairsPlan = new java.util.HashMap<>(), pairsKnown = new java.util.HashMap<>();
        for (int[] g : plan.guns) pairsPlan.computeIfAbsent(g[4], k -> new java.util.TreeSet<>()).add(key(g));
        for (int[] g : known) pairsKnown.computeIfAbsent(g[4], k -> new java.util.TreeSet<>()).add(key(g));
        CityChecks.check(mine.equals(again) && new java.util.HashSet<>(pairsPlan.values()).equals(new java.util.HashSet<>(pairsKnown.values())),
                n + ": PL-016 S4a the guns known again from the barrels built are the plan's (" + again.size() + " of " + mine.size() + "; positions " + pairsKnown.size() + " of " + pairsPlan.size() + ")");
        if (p.capital) {
            // the capital as built before S4a: three light pairs more (put round it, where the ring has room)
            java.util.List<int[]> extra = new java.util.ArrayList<>();
            for (int[] st : CityFlakRetrofit.sites(s, s.cx, s.cz, p.radius, (x, z) -> false)) if (st[0] == 1 && extra.size() < 3) extra.add(st);
            java.util.List<int[]> old = barrels(plan);
            old.addAll(barrels(CityFlakRetrofit.build(s, s.cx, s.cz, p.radius, extra)));
            java.util.List<int[]> guns = CityGuns.fromBarrels(old);
            boolean[] on = CityGuns.enabled(guns, CityGuns.CAPITAL_LIGHT_SITES), on2 = CityGuns.enabled(CityGuns.fromBarrels(old), CityGuns.CAPITAL_LIGHT_SITES);
            int fire = 0, heavyOn = 0, heavy = 0;
            java.util.Set<Integer> lightOn = new java.util.HashSet<>();
            for (int i = 0; i < guns.size(); i++) {
                if (guns.get(i)[3] == 0) { heavy++; if (on[i]) heavyOn++; }
                else if (on[i]) lightOn.add(guns.get(i)[4]);
                if (on[i]) fire++;
            }
            System.out.printf("  %s as built before S4a: %d guns known, %d fire (%d heavy, %d light pairs)%n", n, guns.size(), fire, heavyOn, lightOn.size());
            CityChecks.check(guns.size() == 26 && fire == 20 && heavyOn == heavy && heavy == 6 && lightOn.size() == 7 && java.util.Arrays.equals(on, on2),
                    n + ": PL-016 S4a the capital built before S4a: 26 guns known, 20 fire - its 6 heavy and 7 light pairs - the same every time (" + guns.size() + ", " + fire + ", " + heavyOn + ", " + lightOn.size() + ")");
            return;
        }
        java.util.List<int[]> sites = CityFlakRetrofit.sites(s, s.cx, s.cz, p.radius, (x, z) -> false), sites2 = CityFlakRetrofit.sites(s, s.cx, s.cz, p.radius, (x, z) -> false);
        CityPlan retro = CityFlakRetrofit.build(s, s.cx, s.cz, p.radius, sites), retro2 = CityFlakRetrofit.build(s, s.cx, s.cz, p.radius, sites2);
        int outside = 0, flat = 0, open = 0;
        double apart = Double.MAX_VALUE;
        for (int[] st : sites) {
            double r = st[0] == 0 ? 6.5 : 5.0;
            if (Math.hypot(st[1] - s.cx, st[2] - s.cz) - r >= p.radius) outside++;
            boolean ok = true;
            for (int x = st[1] - 7; x <= st[1] + 7; x++) for (int z = st[2] - 7; z <= st[2] + 7; z++) if (Math.hypot(x - st[1], z - st[2]) <= r && (s.wet(x, z) || Math.abs(s.ground(x, z) - st[3]) > CityFlakRetrofit.SLOPE_HILL)) ok = false;
            if (ok) flat++;
            for (int[] o : sites) if (o != st) apart = Math.min(apart, Math.hypot(o[1] - st[1], o[2] - st[2]) - r - (o[0] == 0 ? 6.5 : 5.0));
        }
        for (int[] g : retro.guns) {
            boolean sky = s.ground(g[0], g[2]) < g[1] && CityGuns.heavyBarrel(String.valueOf(retro.get(g[0], g[1] - 1, g[2]))) == (g[3] == 0);
            for (int y = g[1]; y <= g[1] + 64 && sky; y++) sky = CityChecks.airOrNull(retro.get(g[0], y, g[2]));
            if (sky) open++;
        }
        boolean same = sites.size() == sites2.size() && retro.size() == retro2.size();
        for (int i = 0; same && i < sites.size(); i++) same = java.util.Arrays.equals(sites.get(i), sites2.get(i));
        System.out.printf("  %s retrofit: %d positions, %d guns, %d outside, %d on even dry ground, %d open to the sky, nearest two %.0f apart (edge to edge)%n", n, sites.size(), retro.guns.size(), outside, flat, open, apart);
        CityChecks.check(sites.size() == 5 && retro.guns.size() == CityPlanner.TOWN_GUNS, n + ": PL-016 S4a a town built before S4a gets its 8 guns round it (" + sites.size() + " positions, " + retro.guns.size() + " guns)");
        CityChecks.check(outside == sites.size() && flat == sites.size() && apart >= 2 && open == retro.guns.size(), n + ": PL-016 S4a the positions put round it are outside its disc, on even dry ground, apart, their muzzles open to the sky (" + outside + ", " + flat + ", " + Math.round(apart) + ", " + open + ")");
        CityChecks.check(same, n + ": PL-016 S4a the positions put round it are the same every time (" + sites.size() + "/" + sites2.size() + " sites, " + retro.size() + "/" + retro2.size() + " blocks)");
    }

    /**
     * PL-016 S4a: the muzzles - as many as the town's guns (the capital 20, a town 8); each the air block over a barrel's top of its
     * position's kind (a heavy gun's quick-firing barrel, an autocannon's flanged barrel), nothing of the plan or the ground over it
     * up to the sky; a heavy position one gun, a light pair two.
     */
    static void guns(CityChecks.Scene s, CityParams p, CityPlan plan) {
        String n = s.name;
        int want = p.capital ? CityPlanner.CAPITAL_GUNS : CityPlanner.TOWN_GUNS, onBarrel = 0, open = 0, matched = 0;
        String bad = "";
        int[] perSite = new int[plan.flak.size()];
        for (int[] g : plan.guns) {
            int x = g[0], y = g[1], z = g[2], kind = g[3], site = g[4];
            String below = String.valueOf(plan.get(x, y - 1, z));
            boolean barrel = kind == 0 ? below.startsWith("createbigcannons:steel_cannon_barrel") : below.startsWith("createbigcannons:steel_autocannon_barrel") && below.contains("end=flanged");
            if (barrel) onBarrel++;
            boolean sky = s.ground(x, z) < y;
            for (int yy = y; yy <= y + 96 && sky; yy++) sky = CityChecks.airOrNull(plan.get(x, yy, z));
            if (sky) open++;
            if (site >= 0 && site < plan.flak.size() && plan.flak.get(site)[0] == kind && Math.hypot(plan.flak.get(site)[1] - x, plan.flak.get(site)[2] - z) <= 1.5) { matched++; perSite[site]++; }
            if ((!barrel || !sky) && bad.isEmpty()) bad = "gun at " + x + "," + y + "," + z + " over " + below + (sky ? "" : " (sky not open)");
        }
        boolean pairs = true;
        for (int i = 0; i < plan.flak.size(); i++) pairs &= perSite[i] == (plan.flak.get(i)[0] == 0 ? 1 : 2);
        System.out.printf("  %s guns: %d (want %d), %d over a barrel, %d open to the sky, %d matched to their position%n", n, plan.guns.size(), want, onBarrel, open, matched);
        CityChecks.check(plan.guns.size() == want, n + ": PL-016 S4a the town's guns (" + plan.guns.size() + ", " + (p.capital ? "the capital " : "a town ") + want + ")");
        CityChecks.check(onBarrel == plan.guns.size() && open == plan.guns.size(), n + ": PL-016 S4a each muzzle over its barrel's top, open to the sky (" + onBarrel + ", " + open + " of " + plan.guns.size() + (bad.isEmpty() ? "" : "; " + bad) + ")");
        CityChecks.check(matched == plan.guns.size() && pairs, n + ": PL-016 S4a each gun on its position, of its kind; a heavy one a gun, a light pair two (" + matched + "/" + plan.guns.size() + ")");
    }
}
