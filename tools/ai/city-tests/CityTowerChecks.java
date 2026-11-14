import com.yourname.radaraddon.campaign.city.*;

import java.util.*;

/**
 * CITY-38 gates (user 11-13 "研究一下怎么做 ... 高层建筑"): the town's high buildings (CityTowers) -
 * <ol>
 * <li>each tower template: 9 storeys and more; on every storey a flight up (4 stairs) and 2 lamps and more; the stair comes out on
 * the roof in a stair house with a door onto the terrace (its doors and
 * staircases are CityInteriorChecks.templates'); a quarter of its upper faces glass and more (brick has narrow windows);</li>
 * <li>a town's: the capital 2 towers and more, a town of radius 150 and more one; each in the middle of the town (0.5 of the capital's radius, 0.65 of a town's), the towers 40 and more apart; across the scenes 3 manners and more.</li>
 * </ol>
 */
final class CityTowerChecks {
    private CityTowerChecks() {}

    static final Set<String> MANNERS = new TreeSet<>();

    static void templates() {
        int bad = 0, n = 0;
        List<String> why = new ArrayList<>();
        for (CityTemplates.Template t : CityTemplates.kind("tower")) {
            n++;
            Map<Long, String> at = new HashMap<>();
            for (int i = 0; i < t.cells.length; i += 4) at.put(key(t.cells[i], t.cells[i + 1], t.cells[i + 2]), CityTemplates.state(t.cells[i + 3]));
            int storeys = Integer.parseInt(t.name.replaceAll(".*\\.(\\d+)f$", "$1"));
            boolean ok = storeys >= 9;
            for (int k = 0; k < storeys && ok; k++) {
                int stairs = 0, lamps = 0;
                for (int u = 0; u < t.w; u++) for (int v = 0; v < t.d; v++) for (int y = 4 * k; y < 4 * k + 4; y++) {
                    String b = at.get(key(u, y, v));
                    if (b == null) continue;
                    if (b.contains("_stairs[")) stairs++;
                    if (b.contains("lantern")) lamps++;
                }
                if (stairs < 4 || lamps < 2) { ok = false; why.add(t.name + " storey " + k + ": " + stairs + " stairs, " + lamps + " lamps"); }
            }
            int top = 4 * storeys, roofDoor = 0;
            for (int u = 0; u < t.w; u++) for (int v = 0; v < t.d; v++) { String b = at.get(key(u, top, v)); if (b != null && b.contains("_door[") && b.contains("half=lower")) roofDoor++; }
            if (roofDoor != 1) { ok = false; why.add(t.name + ": " + roofDoor + " doors onto the roof"); }
            int face = 0, glass = 0;
            for (int y = 4; y < top - 1; y++)
                for (int a = 1; a < t.w - 1; a++)
                    for (int[] uv : new int[][]{{a, 0}, {t.w - 1, a}, {a, t.d - 1}, {0, a}}) {
                        String b = at.get(key(uv[0], y, uv[1]));
                        if (b == null) continue;
                        face++;
                        if (b.contains("glass")) glass++;
                    }
            if (glass * 4 < face) { ok = false; why.add(t.name + ": glass " + glass + " of " + face); }
            if (!ok) bad++;
            MANNERS.add(t.name.split("\\.")[1]);
        }
        System.out.println("  tower templates " + n + " in manners " + MANNERS + (why.isEmpty() ? "" : " " + why));
        CityChecks.check(n >= 6 && bad == 0, "CITY-38 tower templates: 9 storeys and more, a flight and lamps on each, a stair house onto the roof, a quarter of the faces glass and more (" + bad + " of " + n + " not)");
        CityChecks.check(MANNERS.size() >= 4, "CITY-38 tower templates in 4 manners (" + MANNERS + ")");
    }

    static void gates(CityChecks.Scene s0, CityParams p, CityPlan plan) {
        if (p.version < 44 || plan.size() == 0) return;
        String n = s0.name;
        List<CityPlan.House> towers = new ArrayList<>();
        for (CityPlan.House h : plan.houses) if (h.type.contains(":tower.")) towers.add(h);
        int far = 0, close = 0;
        for (CityPlan.House h : towers) {
            double mx = (h.rect[0] + h.rect[2]) / 2.0, mz = (h.rect[1] + h.rect[3]) / 2.0;
            if (Math.hypot(mx - s0.cx, mz - s0.cz) > p.radius * (p.capital ? 0.5 : 0.65)) far++;
            for (CityPlan.House o : towers) if (o != h && Math.hypot((o.rect[0] + o.rect[2]) / 2.0 - mx, (o.rect[1] + o.rect[3]) / 2.0 - mz) < 40) close++;
        }
        StringBuilder names = new StringBuilder();
        for (CityPlan.House h : towers) names.append(' ').append(h.type.substring(h.type.indexOf(":tower.") + 7)).append('@').append(h.rect[0]).append(',').append(h.rect[1]);
        System.out.println("  " + n + " towers " + towers.size() + names);
        int want = p.capital ? 2 : p.radius >= 150 ? 1 : 0;
        if (want > 0) CityChecks.check(towers.size() >= want, n + ": CITY-38 high buildings (" + towers.size() + ", " + want + " at least)");
        CityChecks.check(far == 0 && close == 0, n + ": CITY-38 the high buildings in the middle half of the town, 40 and more apart (" + far + " out, " + close / 2 + " pairs too close)");
    }

    static long key(int x, int y, int z) {
        return ((long) x << 40) ^ ((long) (y & 0xfffff) << 20) ^ (z & 0xfffff);
    }
}
