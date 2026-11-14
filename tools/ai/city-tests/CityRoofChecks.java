import com.yourname.radaraddon.campaign.city.*;

import java.io.PrintWriter;
import java.util.HashMap;
import java.util.Map;

/**
 * User 11-08 ("有个房子的屋顶有问题 台阶建反了"): CityRoofStairs, the rule the game mends back-to-front roof stairs by
 * (tools/ai/test_city_roof_stairs.py).
 * <ol>
 * <li>small roofs laid right and back to front: a saddle roof's courses, its last course under the ridge, a hipped roof's corner,
 * a pyramid cap; and what must stay as it is - a chair under a ceiling, a turret's ring under its cap, a doorstep, a street's step;</li>
 * <li>every scene's whole plan (streets, stations, earthworks, bridges, houses): nothing the rule would turn ("plans");</li>
 * <li>"dump FILE": every stair of every scene's plan and what the rule turns, to compare the templates before and after.</li>
 * </ol>
 */
public class CityRoofChecks {
    static int checks, failed;
    static final java.util.regex.Pattern FACING = java.util.regex.Pattern.compile("facing=(\\w+)");

    static void check(boolean ok, String what) {
        checks++;
        if (!ok) { failed++; System.out.println("FAIL " + what); }
    }

    static final class Box implements CityRoofBlocks {
        final Map<Long, String> m = new HashMap<>();

        static long key(int x, int y, int z) {
            return ((long) (x & 0xfffff) << 40) | ((long) (y & 0xfffff) << 20) | (z & 0xfffff);
        }

        Box put(int x, int y, int z, String id) { m.put(key(x, y, z), id); return this; }

        public String id(int x, int y, int z) { return m.get(key(x, y, z)); }

        String turned(int x, int y, int z) {
            String s = id(x, y, z);
            String f = s == null ? null : s.contains("@") ? s.substring(s.indexOf('@') + 1) : null;
            return f == null ? null : CityRoofStairs.turned(s.substring(0, s.indexOf('@')), f, x, y, z, (a, b, c) -> {
                String t = id(a, b, c);
                return t == null ? null : t.contains("@") ? t.substring(0, t.indexOf('@')) : t;
            });
        }
    }

    /** A saddle roof 7 wide (ridge along z at x = 3), 2 long; reversed: every stair faces away from the ridge. */
    static Box saddle(boolean reversed) {
        Box b = new Box();
        for (int z = 0; z < 2; z++)
            for (int x = 0; x < 7; x++) {
                int d = Math.min(x, 6 - x), y = 10 + d;
                if (x == 3) { b.put(x, y, z, "bricks"); continue; }
                String f = x < 3 ? "east" : "west";
                b.put(x, y, z, "brick_stairs@" + (reversed ? CityRoofStairs.opposite(f) : f));
                b.put(x, y - 1, z, "bricks");
            }
        return b;
    }

    /** A hipped roof 7 x 7 (1:1, a full block on top), its courses facing the top (or away). */
    static Box hipped(boolean reversed) {
        Box b = new Box();
        for (int x = 0; x < 7; x++)
            for (int z = 0; z < 7; z++) {
                int d = Math.min(Math.min(x, 6 - x), Math.min(z, 6 - z)), y = 20 + d;
                if (d == 3) { b.put(x, y, z, "deepslate_tiles"); continue; }
                String f = z == d ? "south" : 6 - z == d ? "north" : x == d ? "east" : "west";
                b.put(x, y, z, "deepslate_tile_stairs@" + (reversed ? CityRoofStairs.opposite(f) : f));
            }
        return b;
    }

    public static void main(String[] a) throws Exception {
        if (a.length > 0 && a[0].equals("dump")) { dump(a[1]); return; }
        // 1. small roofs
        Box ok = saddle(false), bad = saddle(true);
        int okTurned = 0, badTurned = 0, badAll = 0;
        for (Map.Entry<Long, String> e : bad.m.entrySet()) if (e.getValue().contains("@")) badAll++;
        for (int x = 0; x < 7; x++) for (int z = 0; z < 2; z++) for (int y = 9; y < 14; y++) { if (ok.turned(x, y, z) != null) okTurned++; if (bad.turned(x, y, z) != null) badTurned++; }
        check(okTurned == 0, "a saddle roof laid right is left as it is (" + okTurned + ")");
        check(badTurned == badAll, "a saddle roof laid back to front: every stair turned, the course under the ridge too (" + badTurned + "/" + badAll + ")");
        check("east".equals(bad.turned(0, 10, 0)) && "west".equals(bad.turned(6, 10, 1)) && "east".equals(bad.turned(2, 12, 0)), "each turned to face the ridge");
        Box hOk = hipped(false), hBad = hipped(true);
        int hOkT = 0, hBadT = 0, hAll = 0;
        for (int x = 0; x < 7; x++) for (int z = 0; z < 7; z++) for (int y = 19; y < 24; y++) {
            if (hOk.turned(x, y, z) != null) hOkT++;
            if (hBad.id(x, y, z) != null && hBad.id(x, y, z).contains("@")) { hAll++; if (hBad.turned(x, y, z) != null) hBadT++; }
        }
        check(hOkT == 0, "a hipped roof laid right is left as it is (" + hOkT + ")");
        check(hBadT == hAll, "a hipped roof laid back to front: every stair turned, its corners too (" + hBadT + "/" + hAll + ")");
        check("south".equals(hBad.turned(0, 20, 0)) && "south".equals(hBad.turned(1, 21, 1)), "a hip's corner turned to the top");
        // what stays: a chair under a ceiling, a turret ring under its cap, a doorstep against its wall, a street's step up
        Box chair = new Box().put(5, 1, 5, "dark_oak_stairs@west").put(6, 2, 5, "oak_stairs").put(5, 4, 5, "spruce_planks");
        check(chair.turned(5, 1, 5) == null, "a chair under a ceiling is not a roof");
        Box turret = new Box().put(0, 30, 0, "cut_copper_stairs@north").put(0, 31, 0, "cut_copper").put(0, 31, 1, "cut_copper").put(0, 30, 1, "cut_copper_stairs@south");
        check(turret.turned(0, 30, 0) == null, "a turret ring with its cap straight over it is left");
        Box door = new Box().put(3, 0, -1, "stone_brick_stairs@south").put(3, 1, 0, "stone_bricks").put(3, 0, 0, "oak_door");
        check(door.turned(3, 0, -1) == null, "a doorstep with its back to the house is left");
        Box street = new Box().put(0, 64, 0, "stone_brick_stairs@east").put(1, 65, 0, "stone_bricks").put(-1, 63, 0, "stone_bricks");
        check(street.turned(0, 64, 0) == null, "a street's step up the slope is left");
        Box valley = new Box().put(0, 11, 0, "brick_stairs@west").put(1, 10, 0, "brick_stairs@east").put(2, 11, 0, "end_stone_bricks").put(2, 10, 0, "bricks");
        check(valley.turned(1, 10, 0) == null, "where two houses' roofs meet, the eave against the neighbour's wall is left");
        // a clock tower's cap: a 5 x 5 ring at 40, a 3 x 3 ring at 41, the core full to 41 and a gold block on it; laid back to front
        Box cap = new Box();
        for (int x = -2; x <= 2; x++) for (int z = -2; z <= 2; z++) {
            int r = Math.max(Math.abs(x), Math.abs(z));
            String f = z == -r ? "south" : z == r ? "north" : x < 0 ? "east" : "west";
            if (r == 2) cap.put(x, 40, z, "cut_copper_stairs@" + CityRoofStairs.opposite(f));
            else if (r == 1) { cap.put(x, 41, z, "cut_copper_stairs@" + CityRoofStairs.opposite(f)); cap.put(x, 40, z, "cut_copper"); }
            else { cap.put(x, 40, z, "cut_copper"); cap.put(x, 41, z, "cut_copper"); cap.put(x, 42, z, "gold_block"); }
        }
        check("south".equals(cap.turned(0, 40, -2)) && "east".equals(cap.turned(-2, 40, 0)), "a cap's lower ring turned to the top");
        check("south".equals(cap.turned(0, 41, -1)) && "west".equals(cap.turned(1, 41, 0)), "a cap's top ring, level with its core, turned to it");
        Box under = saddle(true).put(0, 20, 0, "chain").put(0, 25, 0, "lantern");
        check(under.turned(0, 10, 0) != null, "a chain or a lantern over a roof does not hide it");
        // 2. every scene's whole plan
        if (a.length > 0 && a[0].equals("plans")) {
            CityTemplates.all();
            int total = 0, stairs = 0;
            for (CityChecks.Scene s : CityChecks.scenes()) {
                CityPlan plan = plan(s);
                int[] n = scan(plan, null, s.name);
                total += n[0];
                stairs += n[1];
                check(n[0] == 0, s.name + ": nothing in the plan the rule would turn (" + n[0] + " of " + n[1] + " stairs)");
            }
            System.out.println("plans: " + stairs + " stairs, " + total + " the rule would turn");
        }
        System.out.println("CityRoofChecks checks=" + checks + " failed=" + failed);
        if (failed > 0) System.exit(1);
    }

    static CityPlan plan(CityChecks.Scene s) {
        CityParams p = params(s);
        return CityPlanner.plan(s, p, s.cx, s.cz, s.entry, CityChecks.seedOf(s.name));
    }

    /** A scene's town as the game sites it: its radius, province, the capital's; CITY-36: its climate by the scene's name. */
    static CityParams params(CityChecks.Scene s) {
        CityParams p = new CityParams();
        if (s.name.startsWith("mc-")) p.radius = CitySiting.radius(s, s.cx, s.cz, p.radius);
        p.province = CityChecks.PROVINCE.getOrDefault(s.name, -1);
        if (s.name.equals("capital")) { p.radius = CityParams.CAPITAL_RADIUS; p.capital = true; }
        p.climate = CityNature.climate(s.name);
        return p;
    }

    /** {turned, bottom stairs} of a plan; with out, every bottom stair "scene x y z state turned-or-dash". */
    static int[] scan(CityPlan plan, PrintWriter out, String scene) {
        Map<Long, String> ids = new HashMap<>(), states = new HashMap<>();
        plan.forEach((x, y, z, st) -> {
            if (st.equals(CityPlan.AIR)) return;
            int b = st.indexOf('['), c = st.indexOf(':');
            ids.put(Box.key(x, y, z), st.substring(c + 1, b < 0 ? st.length() : b));
            states.put(Box.key(x, y, z), x + " " + y + " " + z + " " + st);
        });
        int[] n = new int[2];
        plan.forEach((x, y, z, st) -> {
            if (!st.contains("_stairs[") || !st.contains("half=bottom")) return;
            java.util.regex.Matcher m = FACING.matcher(st);
            if (!m.find()) return;
            String id = ids.get(Box.key(x, y, z)), t = CityRoofStairs.turned(id, m.group(1), x, y, z, (p, q, r) -> ids.get(Box.key(p, q, r)));
            n[1]++;
            if (t != null) n[0]++;
            if (out != null) out.println(scene + " " + states.get(Box.key(x, y, z)) + " " + (t == null ? "-" : t));
        });
        return n;
    }

    static void dump(String file) throws Exception {
        CityTemplates.all();
        try (PrintWriter out = new PrintWriter(file, "UTF-8")) {
            for (CityChecks.Scene s : CityChecks.scenes()) {
                int[] n = scan(plan(s), out, s.name);
                System.out.println(s.name + ": " + n[1] + " stairs, " + n[0] + " turned");
            }
        }
    }
}
