import com.yourname.radaraddon.campaign.city.*;

import java.util.*;

/**
 * CITY-42 gates (user 11-16 "可能还需要你做几个百货商场之类的 类似于斯大林格勒战役": the big buildings of a city fought over street by
 * street, CityGrand):
 * <ol>
 * <li>the templates: all four kinds; on every storey but the top a flight up (a storey's height of wooden stairs) and two lamps and
 * more; the department store and the blocks of flats a basement (dug out under them) with a flight down to it; the department
 * store's corner rounded (the lot's corner cell left open up to its roof, the front beside the round built) in both hands, the
 * rotunda's eight columns over it;</li>
 * <li>a town's: the capital the department store (one), a store, two blocks of flats and a mill at least; a town of
 * CityPlanner.GRAND_TOWN_RADIUS and more a store and a block; the department store's rounded corner on a street (beyond its side at
 * the round, a street's cell on all of its rows but one: MUT_GRAND_NO_CORNER 62 puts it anywhere); the big buildings
 * CityPlanner.GRAND_APART and more apart (MUT_NO_GRAND 61 places none).</li>
 * </ol>
 * CITY-44 (user 11-17 "还需要你做更多的美术建筑": the showpieces, CityArt) as well: the templates' storeys the same (the cathedral's
 * belfry, the theatre's circle each a lamp and more); their marks (the Gothic store's spire 20 and more over its roof, the theatre's
 * door behind its six columns with its way out to the street clear, the cathedral's onions gilt and blue and its bell, the elevator's
 * silos holding grain under open air and a lamp each - not full to the cap: the repair took such a solid mass for ground); the capital the Gothic store, a theatre, a House of Specialists and a cathedral, a big town a theatre and a cathedral
 * (MUT_NO_ART 63 places none), all CityPlanner.GRAND_APART apart with the big buildings.
 * CITY-45 (user 11-17 "234做了吧", item 4): the ruins (CityRuins: Gerhardt's mill, a block of flats fallen in at one end) - opened to
 * the sky, rubble and soot on them, their flights and doors as CityInteriorChecks has them; a capital of v50 and on its mill and one
 * block of flats ruins (MUT_NO_RUINS 65 builds them whole), its theatre and cathedral the ones behind a square of their own.
 * Their doors and stairs are CityInteriorChecks' (the templates' and every scene's), as any house's.
 */
final class CityGrandChecks {
    private CityGrandChecks() {}

    /** {kind, storey height, lowest storey (-1: a basement), top storey, lamps a storey at least, its card}. */
    static final Object[][] STOREYS = {{"univermag", 5, -1, 3, 2, 42}, {"dept", 4, 0, 4, 2, 42}, {"block", 4, -1, 3, 2, 42}, {"mill", 5, 0, 4, 2, 42},
            {"gothic", 5, 0, 4, 2, 44}, {"theatre", 5, 0, 1, 2, 44}, {"spec", 4, 0, 4, 2, 44}, {"elevator", 5, 0, 8, 2, 44}, {"sobor", 4, 0, 3, 1, 44}};

    static void templates() {
        int bad = 0, n = 0, badArt = 0, nArt = 0;
        Set<String> kinds = new TreeSet<>(), artKinds = new TreeSet<>();
        List<String> why = new ArrayList<>();
        for (Object[] k : STOREYS) {
            String kind = (String) k[0];
            int h = (Integer) k[1], lo = (Integer) k[2], hi = (Integer) k[3], minLamps = (Integer) k[4];
            boolean art = (Integer) k[5] == 44;
            for (CityTemplates.Template t : CityTemplates.kind(kind)) {
                if (art) { nArt++; artKinds.add(kind); } else { n++; kinds.add(kind); }
                Map<Long, String> at = new HashMap<>();
                for (int i = 0; i < t.cells.length; i += 4) at.put(CityInteriorChecks.key(t.cells[i], t.cells[i + 1], t.cells[i + 2]), CityTemplates.state(t.cells[i + 3]));
                boolean ok = true;
                for (int s = lo; s <= hi; s++) {
                    int stairs = 0, lamps = 0;
                    for (int u = 0; u < t.w; u++)
                        for (int v = 0; v < t.d; v++)
                            for (int y = s * h; y < s * h + h; y++) {
                                String b = at.get(CityInteriorChecks.key(u, y, v));
                                if (b == null) continue;
                                if (b.matches("minecraft:\\w+_stairs\\[.*") && b.contains("half=bottom") && b.contains("spruce")) stairs++;
                                if (b.contains("lantern")) lamps++;
                            }
                    if (s < hi && stairs < h || lamps < minLamps) { ok = false; why.add(t.name + " storey " + s + ": " + stairs + " stairs, " + lamps + " lamps"); }
                }
                if (lo < 0) {                                       // the basement dug out
                    int air = 0;
                    for (Map.Entry<Long, String> e : at.entrySet()) if (e.getValue().endsWith(":air")) { long kk = e.getKey(); int y = (int) ((kk >> 20) & 0xfffff); if (y >= 0x80000) y -= 0x100000; if (y <= -2) air++; }
                    if (air < 200) { ok = false; why.add(t.name + ": basement " + air + " open cells"); }
                }
                if (kind.equals("univermag")) {
                    boolean left = t.name.endsWith(".left");
                    int cu = left ? 0 : t.w - 1, fu = left ? CityGrand.U_R + 1 : t.w - 2 - CityGrand.U_R;
                    boolean open = true;
                    for (int y = 0; y < 4 * 5; y++) if (at.get(CityInteriorChecks.key(cu, y, 0)) != null) open = false;
                    boolean front = at.get(CityInteriorChecks.key(fu, 6, 0)) != null;
                    int columns = 0;
                    for (String b : at.values()) if (b.startsWith("minecraft:quartz_pillar")) columns++;
                    if (!open || !front || columns < 8 * 4) { ok = false; why.add(t.name + ": corner open " + open + ", front built " + front + ", rotunda column blocks " + columns); }
                }
                if (art && !marks(t, at, why)) ok = false;
                if (!ok) { if (art) badArt++; else bad++; }
            }
        }
        System.out.println("  grand templates " + n + " of kinds " + kinds + (why.isEmpty() ? "" : " " + why));
        CityChecks.check(kinds.size() == 4 && bad == 0, "CITY-42 big building templates: four kinds; a flight and two lamps on every storey, the basements dug out, the department store's corner rounded under its rotunda (" + bad + " of " + n + " not)");
        // CITY-45: the ruins, and the showpieces' squares (the way to the door clear across the square)
        int ruins = 0, badRuin = 0;
        for (CityTemplates.Template t : CityTemplates.kind(CityRuins.RUIN)) {
            ruins++;
            int air = 0, rubble = 0, soot = 0;
            for (int i = 0; i < t.cells.length; i += 4) {
                String b = CityTemplates.state(t.cells[i + 3]);
                if (b.endsWith(":air") && t.cells[i + 1] >= 0) air++;
                if (b.contains("cobblestone") || b.contains("andesite_slab") || b.contains("brick_slab")) rubble++;
                if (b.contains("blackstone")) soot++;
            }
            if (air < 1500 || rubble < 40 || soot < 30) { badRuin++; why.add(t.name + ": open " + air + ", rubble " + rubble + ", soot " + soot); }
        }
        int squares = 0;
        for (String k : new String[]{CityArt.THEATRE, CityArt.SOBOR})
            for (CityTemplates.Template t : CityTemplates.kind(k)) if (t.name.endsWith(".square") && t.doorZ >= CityArt.SQUARE) squares++;
        System.out.println("  CITY-45 ruins " + ruins + ", squares " + squares);
        CityChecks.check(ruins == 2 && badRuin == 0 && squares == 2, "CITY-45 the ruins open to the sky with rubble and soot on them, the theatre's and the cathedral's squares (" + ruins + " ruins, " + badRuin + " not; " + squares + " squares)");
        CityChecks.check(artKinds.size() == CityArt.KINDS.length && badArt == 0, "CITY-44 showpiece templates: five kinds; a flight and lamps on every storey; the spire, the portico's door, the onions and the bell, the silos' grain under air and lamps (" + badArt + " of " + nArt + " not)");
    }

    /** CITY-44: a showpiece's marks - what makes it the building it is. */
    static boolean marks(CityTemplates.Template t, Map<Long, String> at, List<String> why) {
        Map<String, Integer> n = new TreeMap<>();
        int top = 0;
        for (Map.Entry<Long, String> e : at.entrySet()) {
            String b = e.getValue();
            for (String m : new String[]{"gold_block", "blue_concrete", "minecraft:bell", "hay_block", "quartz_pillar", "lightning_rod", "deepslate_tiles", "lantern", ":air"}) if (b.contains(m)) n.merge(m, 1, Integer::sum);
            long kk = e.getKey();
            int y = (int) ((kk >> 20) & 0xfffff);
            if (y >= 0x80000) y -= 0x100000;
            if (!b.endsWith(":air")) top = Math.max(top, y);
        }
        boolean ok;
        String kind = t.kind;
        if (kind.equals(CityArt.GOTHIC)) ok = top >= 5 * 5 + 20 && n.getOrDefault("deepslate_tiles", 0) >= 20;
        else if (kind.equals(CityArt.THEATRE)) {
            boolean way = t.doorZ > 0;
            for (int v = 0; v < t.doorZ; v++) for (int y = 0; y <= 1; y++) for (int u = t.doorX; u <= t.doorX + 1; u++) { String b = at.get(CityInteriorChecks.key(u, y, v)); if (b != null && !b.endsWith(":air")) way = false; }
            ok = way && n.getOrDefault("quartz_pillar", 0) >= 6 * 10;
        } else if (kind.equals(CityArt.SOBOR)) ok = n.getOrDefault("gold_block", 0) >= 100 && n.getOrDefault("blue_concrete", 0) >= 40 && n.getOrDefault("minecraft:bell", 0) == 1;
        else if (kind.equals(CityArt.ELEVATOR)) ok = n.getOrDefault("hay_block", 0) >= (t.name.endsWith(".low") ? 400 : 1000) && n.getOrDefault(":air", 0) >= 2000 && n.getOrDefault("lantern", 0) >= 36 && top >= 40;
        else ok = true;
        if (!ok) why.add(t.name + ": marks " + n + ", top " + top);
        return ok;
    }

    static void gates(CityChecks.Scene s, CityParams p, CityPlan plan) {
        if (p.version < 48 || plan.size() == 0) return;
        Map<String, Integer> count = new TreeMap<>();
        List<CityPlan.House> all = new ArrayList<>();
        int offCorner = 0;
        List<String> where = new ArrayList<>();
        for (CityPlan.House h : plan.houses) {
            String kind = null;
            for (Object[] k : STOREYS) if (h.type.contains(":" + k[0] + ".")) kind = (String) k[0];   // CITY-42's and CITY-44's
            String name = h.type.substring(h.type.indexOf(':', 3) + 1);
            String was = CityRuins.was(name);
            if (was != null) { kind = was; count.merge("ruin", 1, Integer::sum); }   // CITY-45: a ruin counts as the building it was
            if (name.endsWith(".square")) count.merge("square", 1, Integer::sum);
            if (kind == null) continue;
            count.merge(kind, 1, Integer::sum);
            all.add(h);
            if (kind.equals("univermag") && !corner(plan, h)) { offCorner++; where.add("univermag at " + (h.rect[0] - s.cx) + "," + (h.rect[1] - s.cz)); }
        }
        int close = 0;
        for (CityPlan.House a : all)
            for (CityPlan.House b : all)
                if (a != b && Math.hypot((a.rect[0] + a.rect[2] - b.rect[0] - b.rect[2]) / 2.0, (a.rect[1] + a.rect[3] - b.rect[1] - b.rect[3]) / 2.0) < CityPlanner.GRAND_APART) close++;
        System.out.printf("  %s CITY-42 big buildings %s; off a corner %d, pairs too close %d%s%n", s.name, count, offCorner, close / 2, where.isEmpty() ? "" : " " + where);
        int univ = count.getOrDefault("univermag", 0), dept = count.getOrDefault("dept", 0), block = count.getOrDefault("block", 0), mill = count.getOrDefault("mill", 0);
        if (p.capital) CityChecks.check(univ == 1 && dept >= 1 && block >= 2 && mill >= 1, s.name + ": CITY-42 the capital's big buildings: the department store, a store, two blocks of flats and a mill at least (" + count + ")");
        else if (p.radius >= CityPlanner.GRAND_TOWN_RADIUS) CityChecks.check(dept >= 1 && block >= 1, s.name + ": CITY-42 a big town's store and block of flats (" + count + ")");
        if (p.version >= 50 && p.capital) CityChecks.check(count.getOrDefault("ruin", 0) == 2 && count.getOrDefault("square", 0) == 2,
                s.name + ": CITY-45 the capital's ruins (its mill and a block of flats) and its theatre and cathedral behind their squares (" + count + ")");
        if (p.version >= 49) {                                       // CITY-44
            int gothic = count.getOrDefault("gothic", 0), theatre = count.getOrDefault("theatre", 0), spec = count.getOrDefault("spec", 0), sobor = count.getOrDefault("sobor", 0);
            if (p.capital) CityChecks.check(gothic == 1 && theatre == 1 && spec >= 1 && sobor == 1, s.name + ": CITY-44 the capital's showpieces: the Gothic store, a theatre, a House of Specialists and a cathedral (" + count + ")");
            else if (p.radius >= CityPlanner.GRAND_TOWN_RADIUS) CityChecks.check(theatre == 1 && sobor == 1, s.name + ": CITY-44 a big town's theatre and cathedral (" + count + ")");
            else CityChecks.check(gothic + theatre + spec + sobor + count.getOrDefault("elevator", 0) == 0, s.name + ": CITY-44 no showpiece in a small town (" + count + ")");
        }
        if (univ > 0) CityChecks.check(offCorner == 0, s.name + ": CITY-42 the department store on a corner, its rounded corner on the street crossed (" + offCorner + " not" + (where.isEmpty() ? "" : " " + where) + ")");
        CityChecks.check(close == 0, s.name + ": CITY-42 the big buildings " + CityPlanner.GRAND_APART + " and more apart (" + close / 2 + " pairs closer)");
    }

    /** The department store's rounded corner on a street: beyond its side at the round, a street's cell on all of its rows but one. */
    static boolean corner(CityPlan plan, CityPlan.House h) {
        boolean left = h.type.endsWith(".left");
        int[] r = h.rect;
        boolean alongX = h.facing == 0 || h.facing == 2;
        int w = alongX ? r[2] - r[0] + 1 : r[3] - r[1] + 1;
        int rows = 0;
        for (int v = 0; v < CityGrand.U_R; v++) {
            boolean on = false;
            for (int k = 1; k <= 3 && !on; k++) {
                int u = left ? -k : w - 1 + k;
                int[] xz = local(r, h.facing, u, v);
                if (plan.street.containsKey(CityPlan.cell(xz[0], xz[1]))) on = true;
            }
            if (on) rows++;
        }
        return rows >= CityGrand.U_R - 1;
    }

    /** CityHouses.Local's x, z of (u, v) on a lot. */
    static int[] local(int[] r, int facing, int u, int v) {
        switch (facing) {
            case 0: return new int[]{r[0] + u, r[1] + v};
            case 2: return new int[]{r[2] - u, r[3] - v};
            case 3: return new int[]{r[0] + v, r[3] - u};
            default: return new int[]{r[2] - v, r[1] + u};
        }
    }
}
