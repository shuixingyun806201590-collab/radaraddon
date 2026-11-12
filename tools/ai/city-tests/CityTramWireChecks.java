import com.yourname.radaraddon.campaign.city.*;

import java.util.List;

/**
 * CITY-34 (user 11-12, the capital's square on the map: "电车的铁轨上放的电线莫名其妙在地标上悬空"): CityTramWires, the rule the game
 * takes down a built town's loose tram span wires by. The capital planned as v39 (as the towns standing were built) has span wires
 * hanging on nothing - over its round square - and the rule finds them, every one of them a chain 8 over the street with no two
 * masts beside it, none of them a contact wire; planned as now (v40) it has none. The plain town too, both ways.
 */
public class CityTramWireChecks {
    static int checks, failed;

    static void check(boolean ok, String what) {
        checks++;
        if (ok) return;
        failed++;
        System.out.println("FAIL " + what);
    }

    public static void main(String[] a) throws Exception {
        CityTemplates.all();
        for (String name : new String[]{"capital", "plain"}) {
            CityChecks.Scene s = null;
            for (CityChecks.Scene x : CityChecks.scenes()) if (x.name.equals(name)) s = x;
            for (int version : new int[]{39, CityPlanner.VERSION}) {
                CityParams p = new CityParams();
                // a v39 capital stands at the radius it was saved with (260; CAPITAL_RADIUS is 300 since CITY-34)
                if (name.equals("capital")) { p.radius = version < 40 ? 260 : CityParams.CAPITAL_RADIUS; p.capital = true; }
                p.province = CityChecks.PROVINCE.getOrDefault(name, -1);
                CityPlanner.forVersion(p, version);
                CityPlan plan = CityPlanner.plan(s, p, s.cx, s.cz, s.entry, CityChecks.seedOf(name));
                List<int[]> loose = CityTramWires.loose(plan);
                int over = 0, contact = 0;
                for (int[] w : loose) {
                    Integer lev = plan.street.get(CityPlan.cell(w[0], w[2]));
                    if (lev == null || w[1] != lev + 8) contact++;
                    Integer kind = plan.streetKind.get(CityPlan.cell(w[0], w[2]));
                    if (kind != null && kind == 2) over++;
                }
                // the spans not held by two masts as CityEdgeChecks counts them (its own walk): every one of them found, whole
                int[] spans = CityEdgeChecks.spans(plan);
                java.util.Set<Long> found = new java.util.HashSet<>();
                for (int[] w : loose) found.add(CityEdgeChecks.key3(w[0], w[1], w[2]));
                int groups = 0;
                java.util.Set<Long> seen = new java.util.HashSet<>();
                for (int[] w : loose) {
                    if (!seen.add(CityEdgeChecks.key3(w[0], w[1], w[2]))) continue;
                    groups++;
                    java.util.ArrayDeque<int[]> q = new java.util.ArrayDeque<>();
                    q.add(w);
                    while (!q.isEmpty()) {
                        int[] c = q.poll();
                        for (int dx = -1; dx <= 1; dx++) for (int dz = -1; dz <= 1; dz++) {
                            long k = CityEdgeChecks.key3(c[0] + dx, c[1], c[2] + dz);
                            if (found.contains(k) && seen.add(k)) q.add(new int[]{c[0] + dx, c[1], c[2] + dz});
                        }
                    }
                }
                System.out.println("tram wires: " + name + " v" + version + ": " + loose.size() + " loose links in " + groups + " spans (" + spans[1] + " of " + spans[0] + " spans unheld by the gate's count), " + over + " over a square or plaza");
                check(groups == spans[1], name + " v" + version + ": every span the gate finds unheld is found loose, whole (" + groups + " of " + spans[1] + ")");
                check(contact == 0, name + " v" + version + ": only span wires (8 over the street) are found loose, never a contact wire (" + contact + ")");
                if (version >= 40) check(loose.isEmpty(), name + " v" + version + ": no span wire hangs on nothing (" + loose.size() + " links)");
                else if (name.equals("capital")) check(over > 0, name + " v" + version + ": the span wires over the round square, as built, are found (" + over + " links)");
            }
        }
        System.out.println("CityTramWireChecks checks=" + checks + " failed=" + failed);
        if (failed > 0) System.exit(1);
    }
}
