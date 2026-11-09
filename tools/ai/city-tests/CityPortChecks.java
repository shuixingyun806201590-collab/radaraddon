import com.yourname.radaraddon.campaign.city.*;

import java.util.*;

/**
 * CITY-27 gates (user 11-05, a capital on a bay with one small pier: "识别这个海湾或者说入海口水体来建造大型港口就更神了"), from the plan
 * and the terrain only. The harbour water is read from the ground (the bay scene a bay, the estuary scene an estuary; the straight
 * coast, the river town and the plain none). Where a great port stands: of its water's shore inside the town (radius - 8, not a
 * cliff) 60 % and more built on (its quay, a pier, a street, a building); 2 piers and more with 400 deck columns and more over the
 * water; 6 portal cranes and more; a freighter and more, every column of each over the port's water; 6 buildings and more on its
 * port streets; a bay's breakwater or harbour light, an estuary's two moles with their lights; every quay and pier column reached
 * from the streets in steps of one.
 */
final class CityPortChecks {
    static final Map<String, String> KIND = Map.of("bay", "bay", "estuary", "estuary", "coast", "", "riverside", "", "plain", "");

    static void gates(CityChecks.Scene s, CityParams p, CityPlan plan) {
        String n = s.name;
        if (KIND.containsKey(n)) CityChecks.check(plan.portKind.equals(KIND.get(n)), n + ": CITY-27 its harbour water read from the ground (" + (plan.portKind.isEmpty() ? "none" : plan.portKind) + ", should be " + (KIND.get(n).isEmpty() ? "none" : KIND.get(n)) + ")");
        if (plan.portKind.isEmpty()) return;
        int sea = s.seaLevel();
        // the shore inside the town
        Set<Long> built = CityTerrainChecks.built(plan);
        int shore = 0, onIt = 0;
        Set<Long> seen = new HashSet<>();
        for (long w : plan.portWater) {
            int x = CityPlan.cellX(w), z = CityPlan.cellZ(w);
            for (int[] d : new int[][]{{1, 0}, {-1, 0}, {0, 1}, {0, -1}}) {
                int qx = x + d[0], qz = z + d[1];
                long q = CityPlan.cell(qx, qz);
                if (s.wet(qx, qz) || !seen.add(q) || Math.hypot(qx - s.cx, qz - s.cz) > p.radius - 8) continue;
                int g = plan.graded != null && plan.graded.at(qx, qz) != Integer.MIN_VALUE ? plan.graded.at(qx, qz) : s.ground(qx, qz);
                if (g > sea + 9) continue;                              // a cliff
                shore++;
                if (built.contains(q) || plan.street.containsKey(q)) onIt++;
            }
        }
        int deck = 0;
        for (long c : plan.portPiers) if (s.wet(CityPlan.cellX(c), CityPlan.cellZ(c))) deck++;
        int[] magnets = {0};
        plan.forEach((x, y, z, id) -> { if (id.startsWith(CityBlocks.MAGNET)) magnets[0]++; });
        int badHull = 0;
        for (Set<Long> hull : plan.ships) for (long c : hull) if (!s.wet(CityPlan.cellX(c), CityPlan.cellZ(c)) || !plan.portWater.contains(c)) badHull++;
        // the port streets' buildings: a house whose door is within the street's width (and 2) of one of its samples
        // CITY-32: the main street's own width (wider) when it is one of them
        int fronts = 0;
        for (CityPlan.House h : plan.houses) {
            boolean on = false;
            for (CityPlan.Street st : plan.portStreets) for (int i = 0; i < st.n() && !on; i++) if (Math.hypot(st.x[i] - h.doorX, st.z[i] - h.doorZ) <= reach(p, st)) on = true;
            for (CityPlan.Street st : plan.portFronts) for (int i = 0; i < st.n() && !on; i++) if (Math.hypot(st.x[i] - h.doorX, st.z[i] - h.doorZ) <= reach(p, st)) on = true;
            if (on) fronts++;
        }
        // reached from the streets: from the main street's start, steps of one between street cells
        CityPlan.Street main = plan.streets.get(0);
        long start = CityPlan.cell((int) Math.round(main.x[0]), (int) Math.round(main.z[0]));
        Set<Long> reached = new HashSet<>();
        ArrayDeque<Long> q = new ArrayDeque<>();
        if (plan.street.containsKey(start)) { q.add(start); reached.add(start); }
        while (!q.isEmpty()) {
            long c = q.poll();
            int lev = plan.street.get(c), x = CityPlan.cellX(c), z = CityPlan.cellZ(c);
            for (int[] d : new int[][]{{1, 0}, {-1, 0}, {0, 1}, {0, -1}}) {
                long m = CityPlan.cell(x + d[0], z + d[1]);
                Integer ml = plan.street.get(m);
                if (ml != null && Math.abs(ml - lev) <= 1 && reached.add(m)) q.add(m);
            }
        }
        int unreached = 0;
        for (long c : plan.portQuay) if (!reached.contains(c)) unreached++;
        for (long c : plan.portPiers) if (!reached.contains(c)) unreached++;
        for (long c : plan.marina) if (!reached.contains(c)) unreached++;   // CITY-29: the marina's pontoons too
        boolean mouth = plan.portKind.equals("bay") ? plan.moleHeads >= 1 || plan.portLights >= 1 : plan.moleHeads >= 2 && plan.portLights >= 2;
        System.out.printf("  %s great port: %s; shore %d columns, %d built on; piers %d (%d deck columns over the water); cranes %d (magnets %d); ships %d (%d hull columns off the port's water); port street buildings %d; moles %d, harbour lights %d; quay %d, unreached %d%n",
                n, plan.portKind, shore, onIt, plan.piers, deck, plan.cranes, magnets[0], plan.ships.size(), badHull, fronts, plan.moleHeads, plan.portLights, plan.portQuay.size(), unreached);
        CityChecks.check(onIt * 10 >= shore * 6, n + ": CITY-27 the port's shore in the town built on (" + onIt + " of " + shore + " columns, 60 % at least)");
        CityChecks.check(plan.piers >= 2 && deck >= 400, n + ": CITY-27 piers out into the water (" + plan.piers + ", " + deck + " deck columns over it; 2 and 400 at least)");
        CityChecks.check(plan.cranes >= 6 && magnets[0] >= 6, n + ": CITY-27 portal cranes on the quay and the piers (" + plan.cranes + ", 6 at least)");
        CityChecks.check(!plan.ships.isEmpty() && badHull == 0, n + ": CITY-27 freighters moored, on the port's water all over (" + plan.ships.size() + " ships, " + badHull + " hull columns off it)");
        CityChecks.check(fronts >= 6, n + ": CITY-27 buildings along the port street (" + fronts + ", 6 at least)");
        CityChecks.check(mouth, n + ": CITY-27 the mouth's works (" + plan.portKind + ": moles " + plan.moleHeads + ", harbour lights " + plan.portLights + ")");
        CityChecks.check(unreached == 0, n + ": CITY-27 every quay and pier column reached from the streets in steps of one (" + unreached + " not)");
        quayAndMarina(s, plan);
    }

    /** CITY-29: the scenes whose port street stands 3 and more over the water: the quay on two levels; the scenes with a marina. */
    static final Set<String> TWO_LEVELS = Set.of("bay", "estuary"), MARINA = Set.of("bay", "estuary", "mc-coast");

    /**
     * CITY-29 gates (user 11-05 "两层码头 + 游艇码头"): the quay on two levels where the port street stands high over the water: a
     * lower quay along the water at sea + 2, the upper quay at the street's level, the wall between them masonry with a railing
     * (but at a stair's head), stairs down it (one for every 60 of wall at least); a marina: a pontoon with 4 fingers and more,
     * 4 boats and more, all of them on the port's water (its reach from the streets: the CITY-27 gate above).
     */
    static void quayAndMarina(CityChecks.Scene s, CityPlan plan) {
        String n = s.name;
        int sea = s.seaLevel();
        int railed = 0, masonry = 0, heads = 0, lowEdge = 0, edge = 0;
        for (long c : plan.quayWall) {
            int x = CityPlan.cellX(c), z = CityPlan.cellZ(c), lev = plan.street.get(c);
            boolean head = false;
            for (int[] d : new int[][]{{1, 0}, {-1, 0}, {0, 1}, {0, -1}}) if (plan.quayStairs.contains(CityPlan.cell(x + d[0], z + d[1]))) head = true;
            String rail = plan.get(x, lev + 1, z), below = plan.get(x, lev - 1, z);
            if (head) heads++;
            else if (rail != null && (rail.contains("_wall") || rail.contains("iron_bars"))) railed++;
            if (below != null && below.contains("stone_bricks")) masonry++;
        }
        for (long c : plan.lowerQuay) {
            int x = CityPlan.cellX(c), z = CityPlan.cellZ(c);
            boolean wet = false;
            for (int[] d : new int[][]{{1, 0}, {-1, 0}, {0, 1}, {0, -1}}) if (s.wet(x + d[0], z + d[1]) && plan.portWater.contains(CityPlan.cell(x + d[0], z + d[1]))) wet = true;
            if (!wet) continue;
            edge++;
            if (plan.street.get(c) == sea + 2) lowEdge++;
        }
        int stairHeads = 0;                                    // the upper columns the stairs go down from
        for (long c : plan.upperQuay) {
            int x = CityPlan.cellX(c), z = CityPlan.cellZ(c);
            for (int[] d : new int[][]{{1, 0}, {-1, 0}, {0, 1}, {0, -1}}) if (plan.quayStairs.contains(CityPlan.cell(x + d[0], z + d[1]))) { stairHeads++; break; }
        }
        int wall = plan.quayWall.size();
        System.out.printf("  %s quay: lower %d (edge %d, %d at sea + 2), upper %d, wall %d (railed %d, stair heads %d, masonry %d), stairs %d; marina %d pontoon columns, %d fingers, %d boats%n",
                n, plan.lowerQuay.size(), edge, lowEdge, plan.upperQuay.size(), wall, railed, heads, masonry, plan.stairs, plan.marina.size(), plan.fingers, plan.boats.size());
        if (TWO_LEVELS.contains(n)) {
            CityChecks.check(plan.upperQuay.size() >= 100 && wall >= 40 && edge > 0 && lowEdge * 10 >= edge * 9, n + ": CITY-29 the quay on two levels: the lower along the water at sea + 2 (" + lowEdge + " of " + edge + " edge columns), the upper at the port street's (" + plan.upperQuay.size() + " columns, wall " + wall + ")");
            CityChecks.check(railed + heads == wall && masonry == wall, n + ": CITY-29 the wall between the levels masonry (" + masonry + " of " + wall + ") with a railing but at a stair's head (" + railed + " railed, " + heads + " heads)");
            CityChecks.check(plan.stairs >= Math.max(1, wall / 60) && stairHeads >= plan.stairs, n + ": CITY-29 stairs down the wall, one for every 60 of it at least (" + plan.stairs + " for " + wall + ", " + stairHeads + " heads on the upper quay)");
        }
        if (MARINA.contains(n)) {
            int off = 0;
            for (long c : plan.marina) if (!s.wet(CityPlan.cellX(c), CityPlan.cellZ(c))) off++;
            for (Set<Long> b : plan.boats) for (long c : b) if (!s.wet(CityPlan.cellX(c), CityPlan.cellZ(c)) || !plan.portWater.contains(c)) off++;
            CityChecks.check(plan.marina.size() >= 40 && plan.fingers >= 4 && plan.boats.size() >= 4 && off == 0, n + ": CITY-29 a marina: a pontoon with its fingers (" + plan.marina.size() + " columns, " + plan.fingers + " fingers), boats moored (" + plan.boats.size() + "), all on the port's water (" + off + " columns off it)");
        }
    }

    /** A door's reach from a street's centre line: its carriageway, pavement and 2 (CITY-32: the main street's wider). */
    static double reach(CityParams p, CityPlan.Street st) {
        int half = st.kind == 0 && !p.mut(CityParams.MUT_NARROW_MAIN) && !p.mut(CityParams.MUT_NARROW) ? Math.max(p.streetHalf, p.mainHalf) : p.streetHalf;
        return half + p.pavement + 2.5;
    }
}
