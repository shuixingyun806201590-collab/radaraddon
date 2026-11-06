import com.yourname.radaraddon.campaign.city.*;

import java.util.*;

/**
 * CITY-31 gates (user 11-05 "开始做自动刷出了"): towns where the players go. One player walks through the campaign's zones (four
 * twelve-gons round +-10000 as the game makes them, the spawn's 3000 kept clear, three nodes a zone), on rolling ground with a sea;
 * every 100 blocks the game's order is played: the capital first (CitySiting.capitalSite, as the test command), then a town whenever
 * he is farther than TOWN_REACH from every town (CitySiting.townFor, three a zone here so the quota is reached); a town he comes within
 * its radius + 160 of is begun. Each town TOWN_NEAR..TOWN_FAR from him, inside its zone, clear of the no-go discs and of the other towns
 * by both radii and TOWN_GAP, no zone over its quota, a town given up only sited and far from him, and its own way in towards him
 * dry and within ENTRY_SLACK of the gentlest.
 */
final class CityTownSpawnChecks {
    static final int PER_ZONE = 3, STEP = 100, BEGIN = 160;

    static void walk(CityParams p0) {
        Random r = new Random(0x5EEDL);
        double[][] zx = new double[4][12], zz = new double[4][12];
        for (int f = 0; f < 4; f++) {
            double cx = (f % 2 == 0 ? -1 : 1) * 10000, cz = (f < 2 ? -1 : 1) * 10000;
            for (int i = 0; i < 12; i++) { double a = i * Math.PI / 6, rad = 6200 + r.nextDouble() * 1600; zx[f][i] = cx + Math.cos(a) * rad; zz[f][i] = cz + Math.sin(a) * rad; }
        }
        List<List<double[]>> avoid = new ArrayList<>();
        for (int f = 0; f < 4; f++) {
            List<double[]> a = new ArrayList<>();
            a.add(new double[]{0, 0, 3000});                                   // the spawn
            for (int k = 0; k < 3; k++) {
                double cx = (f % 2 == 0 ? -1 : 1) * 10000, cz = (f < 2 ? -1 : 1) * 10000;
                a.add(new double[]{cx + (r.nextDouble() - 0.5) * 8000, cz + (r.nextDouble() - 0.5) * 8000, 600});
            }
            avoid.add(a);
        }
        CityTerrain t = new CityTerrain() {
            public int ground(int x, int z) {
                if (CityChecks.noise(x, z, 2600, 31) < -0.45) return 48;   // a sea now and then
                return 70 + (int) Math.round(14 * CityChecks.noise(x, z, 900, 32) + 6 * CityChecks.noise(x, z, 210, 33) + 2 * CityChecks.noise(x, z, 45, 34));
            }
            public int water(int x, int z) { return ground(x, z) < 63 ? 63 : Integer.MIN_VALUE; }
            public int seaLevel() { return 63; }
        };
        CityParams p = p0.copy(), cp = p0.copy();
        cp.radius = CityParams.CAPITAL_RADIUS;
        cp.capital = true;
        int[][] path = {{-3300, -3300}, {-14000, -14000}, {-14000, -9000}, {14000, -9000}};
        // towns: {x, z, r, state, road, zone}; the capital first, its own entry
        List<int[]> towns = new ArrayList<>();
        List<String> bad = new ArrayList<>();
        int sited = 0, gaveUp = 0, wayChecked = 0, steps = 0;
        String first = "";
        for (int leg = 0; leg + 1 < path.length; leg++) {
            int ax = path[leg][0], az = path[leg][1], bx = path[leg + 1][0], bz = path[leg + 1][1];
            int n = (int) Math.ceil(Math.hypot(bx - ax, bz - az) / STEP);
            for (int i = 0; i < n; i++, steps++) {
                int px = ax + (bx - ax) * i / n, pz = az + (bz - az) * i / n;
                for (int[] w : towns) if (w[3] == 1 && Math.hypot(w[0] - px, w[1] - pz) <= w[2] + BEGIN) w[3] = 2;
                if (towns.isEmpty()) {                                         // the capital, as the command's search
                    int[] c = CitySiting.capitalSite(t, cp, px, pz, 0, zx, zz, new boolean[]{true, true, true, true}, avoid, -1, new int[0], new CitySiting.CapitalSearch());
                    if (c == null) { bad.add("no capital round " + px + "," + pz); break; }
                    towns.add(new int[]{c[0], c[1], CityParams.CAPITAL_RADIUS, 1, 0, c[3]});
                    first = "capital at " + c[0] + "," + c[1] + " zone " + c[3];
                    continue;
                }
                if (!CitySiting.wantsTown(px, pz, towns)) continue;
                List<int[]> players = List.of(new int[]{px, pz});
                int[] s = CitySiting.townFor(t, p, px, pz, zx, zz, avoid, towns, players, PER_ZONE, p.radius);
                if (s == null) continue;
                if (s[4] >= 0) {
                    int[] g = towns.get(s[4]);
                    double far = Math.hypot(g[0] - px, g[1] - pz);
                    if (g[3] != 1 || g[4] != 0 || far <= CitySiting.TOWN_DROP || g[2] == CityParams.CAPITAL_RADIUS) bad.add("gave up " + g[0] + "," + g[1] + " (state " + g[3] + ", radius " + g[2] + ", " + (int) far + " from him)");
                    towns.remove(s[4]);
                    gaveUp++;
                }
                int[] w = {s[0], s[1], s[3], 1, 0, s[2]};
                sited++;
                double d = Math.hypot(w[0] - px, w[1] - pz);
                if (d < CitySiting.TOWN_NEAR - 1 || d > CitySiting.TOWN_FAR + 1) bad.add("town at " + w[0] + "," + w[1] + " " + (int) d + " from him at " + px + "," + pz);
                if (!inside(zx[w[5]], zz[w[5]], w[0], w[1])) bad.add("town at " + w[0] + "," + w[1] + " outside zone " + w[5]);
                for (double[] a : avoid.get(w[5])) if (Math.hypot(a[0] - w[0], a[1] - w[1]) < a[2]) bad.add("town at " + w[0] + "," + w[1] + " in a no-go disc " + (int) a[0] + "," + (int) a[1]);
                for (int[] o : towns) if (Math.hypot(o[0] - w[0], o[1] - w[1]) < o[2] + w[2] + CitySiting.TOWN_GAP) bad.add("town at " + w[0] + "," + w[1] + " " + (int) Math.hypot(o[0] - w[0], o[1] - w[1]) + " from " + o[0] + "," + o[1]);
                double entry = CitySiting.townEntry(t, w[0], w[1], w[2], Math.atan2(pz - w[1], px - w[0]));
                double climb = CitySiting.wayClimb(t, w[0], w[1], entry, w[2]), gentle = CitySiting.gentlestWay(t, w[0], w[1], w[2]);
                if (!(climb < Double.POSITIVE_INFINITY) || climb > gentle + CitySiting.ENTRY_SLACK) bad.add("town at " + w[0] + "," + w[1] + " way in climbs " + climb + " (gentlest " + gentle + ")");
                wayChecked++;
                towns.add(w);
                int[] count = new int[4];
                for (int[] o : towns) count[o[5]]++;
                for (int k = 0; k < 4; k++) if (count[k] > PER_ZONE) bad.add("zone " + k + " holds " + count[k] + " towns (" + PER_ZONE + " at most)");
            }
        }
        boolean capitalFirst = !towns.isEmpty() && towns.get(0)[2] == CityParams.CAPITAL_RADIUS;
        StringBuilder all = new StringBuilder();
        for (int[] w : towns) all.append(" ").append(w[0]).append(",").append(w[1]).append(" z").append(w[5]).append(w[3] == 2 ? " begun" : " sited").append(";");
        System.out.println("  CITY-31 walk " + steps + " steps: " + first + "; towns sited " + sited + ", given up " + gaveUp + ";" + all);
        CityChecks.check(capitalFirst && first.startsWith("capital"), "CITY-31 the capital first (" + first + ")");
        CityChecks.check(sited >= 6 && gaveUp >= 1 && wayChecked == sited, "CITY-31 towns sited along the walk (" + sited + ", >= 6), a zone's quota reached and a far town given up (" + gaveUp + ")");
        CityChecks.check(bad.isEmpty(), "CITY-31 each town near the player, in its zone, clear of the no-go discs and the other towns, no zone over its quota, a town given up only sited and far, its way in dry and gentle (" + bad.size() + " wrong" + (bad.isEmpty() ? "" : ": " + String.join("; ", bad.subList(0, Math.min(4, bad.size())))) + ")");
    }

    static boolean inside(double[] x, double[] z, double px, double pz) {
        boolean in = false;
        for (int i = 0, j = x.length - 1; i < x.length; j = i++) if ((z[i] > pz) != (z[j] > pz) && px < (x[j] - x[i]) * (pz - z[i]) / (z[j] - z[i]) + x[i]) in = !in;
        return in;
    }
}
