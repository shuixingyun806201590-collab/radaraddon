import com.yourname.radaraddon.campaign.city.CityParams;
import com.yourname.radaraddon.campaign.city.CityPlan;
import com.yourname.radaraddon.campaign.city.CityPlanner;
import com.yourname.radaraddon.campaign.city.CitySiting;
import com.yourname.radaraddon.campaign.siege.SiegeCapture;
import com.yourname.radaraddon.campaign.siege.SiegeDirector;
import com.yourname.radaraddon.campaign.siege.SiegeSectors;
import com.yourname.radaraddon.campaign.siege.SiegeSpotCheck;
import com.yourname.radaraddon.campaign.siege.SiegeSpotPatch;
import com.yourname.radaraddon.campaign.siege.SiegeRoadPad;
import com.yourname.radaraddon.campaign.siege.SiegeSpotSearch;
import com.yourname.radaraddon.campaign.siege.SiegeSightings;
import com.yourname.radaraddon.campaign.siege.SiegeTankGoal;
import com.yourname.radaraddon.campaign.siege.SiegeTankBoard;
import com.yourname.radaraddon.campaign.siege.SiegeTankOrder;
import com.yourname.radaraddon.campaign.siege.SiegeTankPlan;
import com.yourname.radaraddon.campaign.siege.SiegeTankSpawner;
import com.yourname.radaraddon.campaign.siege.SiegeTankStay;
import com.yourname.radaraddon.campaign.siege.SiegeTankTown;
import com.yourname.radaraddon.campaign.siege.SiegeZone;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;

/**
 * PL-016 S5 offline checks (the defending tanks, without Minecraft): the S3 ↔ S5 board (queue, 30 s drop, end, stale towns, live
 * counts), the global cap over every town under random orders and losses, the sectors the tanks hold and where they come in on every
 * offline town of the CITY checks (the capital included), and how the campaign tells a defender from a node tank (grouping keys).
 * Usage: java SiegeTankChecks (via tools/ai/test_siege_tanks.py). Pass --city-limits for the scene-free budget and gate tests.
 */
public final class SiegeTankChecks {
    static int checks, failed;
    static final List<String> failures = new ArrayList<>();

    static void check(boolean ok, String what) {
        checks++;
        if (!ok) {
            failed++;
            failures.add(what);
            System.out.println("  FAIL " + what);
        }
    }

    /** Offline spawner: counts the tanks and remembers each one's {zone, hold, in}. */
    static final class Count implements SiegeTankSpawner {
        final List<int[]> made = new ArrayList<>();
        boolean refuse;

        @Override
        public boolean spawn(SiegeTankTown town, int hold, int in) {
            if (refuse) return false;
            made.add(new int[] {town.zone, hold, in});
            return true;
        }
    }

    public static void main(String[] args) {
        streetPads();
        groups();
        board();
        cityLimits();
        if (args.length == 1 && "--city-limits".equals(args[0])) {
            cap(List.of(square3()));
        } else {
            spots();
            List<SiegeSectors> towns = towns();
            cap(towns);
            sectors(towns);
            builtTowns(towns);
            hunting();
        }
        System.out.println((failed == 0 ? "ALL PASS" : "FAIL") + " checks=" + checks + " failed=" + failed);
        System.exit(failed == 0 ? 0 : 1);
    }

    static void cityLimits() {
        check(SiegeTankPlan.CAP == 3, "the infantry increase keeps the three-tank global budget");
        var board = new SiegeTankBoard();
        var sec = square3();
        var town = board.town(0, sec, new int[]{SiegeCapture.OURS, SiegeCapture.FOE, SiegeCapture.OURS}, 0, 0, 60, 10);
        var order = new SiegeTankOrder(0, 1, 0, 10);
        board.order(order);
        int[][] live = new int[SiegeTankBoard.ZONES][];
        var count = new Count();
        double[] px = {town.seedX[1] + SiegeTankPlan.SPAWN_GAP - .01};
        double[] pz = {town.seedZ[1]};
        check(SiegeTankPlan.consume(board, live, px, pz, 1, count) == 0 && board.liveTotal() == 0
                && board.pending().size() == 1 && board.pending().get(0) == order,
                "a blocked gate retains the original counterattack order without spending a slot");
        px[0] = town.seedX[1] + SiegeTankPlan.SPAWN_GAP;
        check(SiegeTankPlan.consume(board, live, px, pz, 1, count) == 1 && board.pending().isEmpty()
                && board.liveTotal() == 1 && count.made.size() == 1 && count.made.get(0)[1] == 0 && count.made.get(0)[2] == 1,
                "at the safe distance the defender enters through the enemy gate and keeps the original objective");
    }

    // ---------------- identity: defenders vs node tanks ----------------
    static final SiegeRoadPad[] pads={new SiegeRoadPad(15,7,5,9,3),new SiegeRoadPad(15,5,4,5,2),new SiegeRoadPad(12,7,3,7,3)};
    static void streetPads(){
        for(SiegeRoadPad pad:pads){
            SiegeSpotPatch p=SiegeSpotPatch.around(0,0,0,pad.reach());
            for(int x=-pad.rx;x<=pad.rx;x++)for(int z=-pad.rz;z<=pad.rz;z++)p.set(x,z,70,true,80);
            check(pad.floor(p,0,0,70)==70,"street: flat road");
            check(pad.floor(p,0,0,null)==Integer.MIN_VALUE,"street: no planned road");
            check(pad.floor(p,0,0,62)==Integer.MIN_VALUE,"street: solid roof");
            p.set(pad.rx,pad.rz,70,true,72);
            check(pad.floor(p,0,0,70)==Integer.MIN_VALUE,"street: wall at outer corner");
            p.set(pad.rx,pad.rz,70,false,80);
            check(pad.floor(p,0,0,70)==Integer.MIN_VALUE,"street: hollow floor or water");
            p.set(pad.rx,pad.rz,71,true,80);
            check(pad.floor(p,0,0,70)==Integer.MIN_VALUE,"street: single raised block");
            p.set(pad.rx,pad.rz,68,true,80);
            check(pad.floor(p,0,0,70)==Integer.MIN_VALUE,"street: two-block drop");
            p.set(pad.rx,pad.rz,69,true,80);
            check(pad.floor(p,0,0,70)==70,"street: one low curb");

            int[] rejected=new int[SiegeSpotCheck.WHY.length];
            p.set(pad.rx,pad.rz,68,true,80);
            check(pad.floor(p,0,0,70,1,rejected)==Integer.MIN_VALUE && rejected[SiegeSpotCheck.UNEVEN]==1,
                    "strict pad records a two-block drop");
            check(pad.floor(p,0,0,70,2,rejected)==70,"fallback pad accepts a two-block drop");
            p.set(pad.rx,pad.rz,67,true,80);
            check(pad.floor(p,0,0,70,2,rejected)==Integer.MIN_VALUE && rejected[SiegeSpotCheck.UNEVEN]==2,
                    "fallback pad still rejects a three-block drop");
            p.set(pad.rx,pad.rz,Integer.MIN_VALUE,false,0);
            check(pad.floor(p,0,0,70,2,rejected)==Integer.MIN_VALUE && rejected[SiegeSpotCheck.UNLOADED]==1,
                    "fallback pad defers an unloaded corner");
            p.set(pad.rx,pad.rz,70,false,80);
            check(pad.floor(p,0,0,70,2,rejected)==Integer.MIN_VALUE && rejected[SiegeSpotCheck.ROOF]==1,
                    "fallback pad still requires support under the whole hull");
            p.set(pad.rx,pad.rz,71,true,80);
            p.set(-pad.rx,-pad.rz,70,true,70+pad.height);
            check(pad.floor(p,0,0,70,2,rejected)==Integer.MIN_VALUE && rejected[SiegeSpotCheck.COVERED]==1,
                    "fallback pad checks the lowest ceiling against the final floor");
            for(int x=-pad.rx;x<=pad.rx;x++)for(int z=-pad.rz;z<=pad.rz;z++)p.set(x,z,72,true,80);
            p.set(0,0,71,true,80);
            check(pad.floor(p,0,0,70,1,rejected)==Integer.MIN_VALUE,
                    "strict pad checks the final floor against the planned street as well as the centre");
        }
    }

    static void groups() {
        for (int z = 0; z < 4; z++) {
            int g = SiegeTankPlan.group(z);
            check(g == -(2000 + z), "defenders' group of zone " + z + " is the S3 aircraft block -(2000 + zone)");
            check(SiegeTankPlan.siegeGroup(g) && SiegeTankPlan.zoneOf(g) == z, "group " + g + " reads back as zone " + z);
        }
        int[] notSiege = {0, 3, -1, -999, -1000, -1005, -1999, -2000 - SiegeTankBoard.ZONES, -3000, -900003};
        for (int g : notSiege) {
            check(!SiegeTankPlan.siegeGroup(g) && SiegeTankPlan.zoneOf(g) == -1, "group " + g + " (node / stronghold) is not a town's defenders");
            for (int node = 0; node < 16; node++) check(SiegeTankPlan.groupKey(node, g, 2) == node, "node tank (group " + g + ") groups by its node " + node);
        }
        java.util.Set<Integer> keys = new java.util.HashSet<>();
        for (int z = 0; z < SiegeTankBoard.ZONES; z++)
            for (int s = 0; s < 64; s++) {
                int k = SiegeTankPlan.groupKey(5, SiegeTankPlan.group(z), s);
                check(k < 0, "defenders' key is never a node id (zone " + z + " sector " + s + ")");
                keys.add(k);
            }
        check(keys.size() == SiegeTankBoard.ZONES * 64, "defenders' keys are unique per town and sector (" + keys.size() + ")");
        check(SiegeTankPlan.groupKey(5, SiegeTankPlan.group(1), -1) == SiegeTankPlan.groupKey(5, SiegeTankPlan.group(1), 0), "an unsaved sector (-1) groups as sector 0");
    }

    // ---------------- where a defender's hull may be built (user 11-06: roofs, courtyards, on its end, sunk) ----------------
    static void spots() {
        int[] flat = new int[121];
        boolean[] ground = new boolean[121];
        java.util.Arrays.fill(flat, 70);
        java.util.Arrays.fill(ground, true);
        check(SiegeSpotCheck.verdict(true, 70, 70, flat, ground, true, false) == SiegeSpotCheck.OK, "spot: a level street with solid ground and a clear box is built on");
        int[] kerb = flat.clone();
        kerb[3] = 69;
        check(SiegeSpotCheck.verdict(true, 70, 72, kerb, ground, true, false) == SiegeSpotCheck.OK, "spot: a kerb one lower under the hull's edge and a street 2 up the slope are fine");
        boolean[] room = ground.clone();
        room[60] = false;
        check(SiegeSpotCheck.verdict(true, 70, 70, flat, room, true, false) == SiegeSpotCheck.ROOF, "spot: a column with air under its top (a roof over a room) is no ground");
        int[] step = flat.clone();
        step[10] = 71;
        check(SiegeSpotCheck.verdict(true, 70, 70, step, ground, true, false) == SiegeSpotCheck.UNEVEN, "spot: a column higher than the centre under the hull (stairs, a wall) is refused");
        int[] drop = flat.clone();
        drop[120] = 67;
        check(SiegeSpotCheck.verdict(true, 70, 70, drop, ground, true, false) == SiegeSpotCheck.UNEVEN, "spot: a drop under the hull's edge (it would tip) is refused");
        check(SiegeSpotCheck.verdict(true, 70, 70, flat, ground, false, false) == SiegeSpotCheck.BLOCKED, "spot: walls in the hull's box (a courtyard between houses) are refused");
        check(SiegeSpotCheck.verdict(true, 76, 70, flat, ground, true, false) == SiegeSpotCheck.OFF_LEVEL, "spot: 6 over the street (a roof) is refused");
        check(SiegeSpotCheck.verdict(false, 70, 70, flat, ground, true, false) == SiegeSpotCheck.UNLOADED, "spot: an unloaded chunk waits");
        int[] gap = flat.clone();
        gap[5] = Integer.MIN_VALUE;
        check(SiegeSpotCheck.verdict(true, 70, 70, gap, ground, true, false) == SiegeSpotCheck.UNLOADED, "spot: a hull square reaching an unloaded chunk waits");
        check(SiegeSpotCheck.verdict(true, 70, 70, flat, ground, true, true) == SiegeSpotCheck.WATER, "spot: water is refused");
        // 11-06 after a reload: five defenders built on the beach by the player's spawn, far from the besieged town
        check(SiegeSpotCheck.place(2, 300, 900, 100) == SiegeSpotCheck.OK, "place: a cell in a sector, away from nodes, spawn and players");
        check(SiegeSpotCheck.place(-1, 300, 900, 100) == SiegeSpotCheck.OUTSIDE, "place: a cell outside the town's sectors (the beach) is refused");
        check(SiegeSpotCheck.place(0, 20, 900, 100) == SiegeSpotCheck.NODE, "place: a cell on a campaign node is refused");
        check(SiegeSpotCheck.place(0, 300, 10, 100) == SiegeSpotCheck.SPAWN, "place: a cell at the world spawn is refused");
        check(SiegeSpotCheck.place(0, 300, 900, 5) == SiegeSpotCheck.PLAYER, "place: a cell on a player is refused");
        check(SiegeSpotCheck.inTown(3, 9999, 120, false), "in town: a defender in a sector");
        check(SiegeSpotCheck.inTown(-1, 130, 120, false), "in town: a virtual defender just past the edge");
        check(!SiegeSpotCheck.inTown(-1, 930, 120, false), "in town: a virtual defender 930 m out (the beach by the spawn) is out of town");
        check(!SiegeSpotCheck.inTown(-1, 930, 120, true), "in town: a real hull 930 m out is out of town");
        check(SiegeSpotCheck.inTown(-1, 200, 120, true), "in town: a real hull chasing 80 m past the edge stays");
        check(SiegeSpotCheck.WHY.length == SiegeSpotCheck.SEEN + 1, "spot: every verdict has a reason");
        // 11-12 audit: a tank is not built within 40 m of a player (12 m let it appear in front of him)
        check(SiegeSpotCheck.place(0, 300, 900, 30) == SiegeSpotCheck.PLAYER, "place: a cell 30 m from a player is refused");
        check(SiegeSpotCheck.place(0, 300, 900, 45) == SiegeSpotCheck.OK, "place: a cell 45 m from a player is fine");
        // the square read column by column, given up at the first failing one
        check(SiegeSpotCheck.ground(true, 70, 70, false) == SiegeSpotCheck.OK && SiegeSpotCheck.ground(false, 70, 70, false) == SiegeSpotCheck.UNLOADED
                && SiegeSpotCheck.ground(true, 70, 70, true) == SiegeSpotCheck.WATER && SiegeSpotCheck.ground(true, 76, 70, false) == SiegeSpotCheck.OFF_LEVEL, "spot: the centre cell alone");
        check(SiegeSpotCheck.column(70, true, 70) == SiegeSpotCheck.OK && SiegeSpotCheck.column(69, true, 70) == SiegeSpotCheck.OK, "column: level or one lower with ground under it");
        check(SiegeSpotCheck.column(68, true, 70) == SiegeSpotCheck.OK, "column: two under the floor is fine (a hills town's street; the hull settles)");
        check(SiegeSpotCheck.column(71, true, 70) == SiegeSpotCheck.UNEVEN && SiegeSpotCheck.column(67, true, 70) == SiegeSpotCheck.UNEVEN, "column: over the floor, or three under it, is uneven");
        // a 1:5 slope across the square: the floor is its high side, the low side 2 under; a step of 3 is refused
        SiegeSpotPatch slope = SiegeSpotPatch.around(0, 0, 0, HALF);
        SiegeSpotPatch stair = SiegeSpotPatch.around(0, 0, 0, HALF);
        // a pit inside the square (a cellar hatch, a dug hole: no corner or edge middle sees it) and a flat roof over a hall
        SiegeSpotPatch pit = SiegeSpotPatch.around(0, 0, 0, HALF);
        SiegeSpotPatch roof = SiegeSpotPatch.around(0, 0, 0, HALF);
        for (int z = -HALF; z <= HALF; z++)
            for (int x = -HALF; x <= HALF; x++) {
                // ceilings as the game reads them under open sky: DROP + the hull's height over each column's top
                int t = 70 - (int) Math.floor((x + HALF) / 5.0);
                slope.set(x, z, t, true, t + SiegeSpotCheck.DROP + HEIGHT);
                stair.set(x, z, x < 0 ? 73 : 70, true, 80);
                int deep = x == -3 && z == -2 ? 66 : 70;
                pit.set(x, z, deep, true, 80);
                roof.set(x, z, 70, false, 80);
            }
        check(SiegeSpotSearch.fits(slope, HALF, HEIGHT, 0, 0) && SiegeSpotSearch.floor(slope, HALF, 0, 0) == 70,
                "search: a gentle slope takes the hull on its high side (its low side 2 under, the ceiling read DROP + height over it)");
        check(!SiegeSpotSearch.fits(stair, HALF, HEIGHT, 0, 0), "search: a 3-block step under the square is refused (a hull on its end, 11-06)");
        check(!SiegeSpotSearch.fits(pit, HALF, HEIGHT, 0, 0), "search: a 4-deep pit inside the square is refused (the corners alone do not see it)");
        check(!SiegeSpotSearch.fits(roof, HALF, HEIGHT, 0, 0), "search: a flat roof over a hall is refused (11-06: hulls on roofs)");
        // GV-21 shared vision: a town's board of sightings (soldiers cue tanks, tanks cue soldiers)
        SiegeSightings.clear();
        SiegeSightings.report(3, SiegeSightings.PERSON, 77, 10, 64, 20, 1000, SiegeSightings.SOLDIER);
        int got = SiegeSightings.fresh(3, SiegeSightings.PERSON, 77, 1020, SiegeSightings.FRESH, SiegeSightings.TANK);
        check(got >= 0 && SiegeSightings.x(got) == 10 && SiegeSightings.z(got) == 20 && SiegeSightings.source(got) == SiegeSightings.SOLDIER,
                "sightings: a soldier's sighting cues the town's tanks");
        check(SiegeSightings.fresh(3, SiegeSightings.PERSON, 77, 1000 + SiegeSightings.FRESH + 1, SiegeSightings.FRESH, SiegeSightings.TANK) < 0,
                "sightings: an old sighting is no report");
        check(SiegeSightings.fresh(4, SiegeSightings.PERSON, 77, 1020, SiegeSightings.FRESH, SiegeSightings.TANK) < 0, "sightings: another town's soldiers do not cue");
        check(SiegeSightings.fresh(3, SiegeSightings.HULL, 77, 1020, SiegeSightings.FRESH, SiegeSightings.TANK) < 0, "sightings: a person's id is not a ship id");
        check(SiegeSightings.fresh(3, SiegeSightings.PERSON, 77, 1020, SiegeSightings.FRESH, SiegeSightings.SOLDIER) < 0, "sightings: an arm's own sightings do not cue it");
        SiegeSightings.report(3, SiegeSightings.PERSON, 77, 12, 64, 22, 1030, SiegeSightings.SOLDIER);
        got = SiegeSightings.fresh(3, SiegeSightings.PERSON, 77, 1031, SiegeSightings.FRESH, SiegeSightings.TANK);
        check(got >= 0 && SiegeSightings.x(got) == 12 && SiegeSightings.at(got) == 1030, "sightings: the latest place wins");
        for (int k = 0; k < SiegeSightings.SLOTS + 4; k++) SiegeSightings.report(3, SiegeSightings.PERSON, 500 + k, k, 64, k, 1100 + k, SiegeSightings.TANK);
        check(SiegeSightings.fresh(3, SiegeSightings.PERSON, 500 + SiegeSightings.SLOTS + 3, 1100 + SiegeSightings.SLOTS + 3, SiegeSightings.FRESH, SiegeSightings.SOLDIER) >= 0
                && SiegeSightings.fresh(3, SiegeSightings.PERSON, 500, 1100 + SiegeSightings.SLOTS + 3, SiegeSightings.FRESH, SiegeSightings.SOLDIER) < 0,
                "sightings: a full board replaces its oldest entry");
        check(SiegeSightings.cls(0) == SiegeSightings.PERSON && SiegeSightings.cls(1) == SiegeSightings.HULL && SiegeSightings.cls(3) == SiegeSightings.HULL,
                "sightings: on foot = person, vehicle / helicopter = hull");
        SiegeSightings.clear();
        check(SiegeSightings.fresh(3, SiegeSightings.PERSON, 77, 1031, SiegeSightings.FRESH, SiegeSightings.TANK) < 0, "sightings: cleared on unload");
        check(SiegeSpotCheck.column(70, false, 70) == SiegeSpotCheck.ROOF, "column: air under its top is a roof");
        check(SiegeSpotCheck.column(Integer.MIN_VALUE, false, 70) == SiegeSpotCheck.UNLOADED, "column: unloaded");
        // where the search goes: where it stands (in town), its own seed, then enemy-held seeds nearest first, then the rest
        int[] hold = {SiegeCapture.OURS, SiegeCapture.FOE, SiegeCapture.FOE, SiegeCapture.NEUTRAL};
        double[] sx = {0, 100, 300, 50}, sz = {0, 0, 0, 0};
        int[] ord = SiegeSpotCheck.seedOrder(0, hold, sx, sz, 290, 0);
        check(java.util.Arrays.equals(ord, new int[] {0, 2, 1, 3}), "seed order: own, enemy-held nearest first, then the rest (" + java.util.Arrays.toString(ord) + ")");
        int[] ord2 = SiegeSpotCheck.seedOrder(0, hold, sx, sz, 40, 0);   // the neutral seed 3 is nearest, the enemy's come first all the same
        check(java.util.Arrays.equals(ord2, new int[] {0, 1, 2, 3}), "seed order: enemy-held before a nearer neutral one (" + java.util.Arrays.toString(ord2) + ")");
        double[] org = SiegeSpotCheck.origins(true, 290, 5, 0, hold, sx, sz);
        check(org.length == 10 && org[0] == 290 && org[1] == 5 && org[2] == 0, "origins: where it stands first, then its own seed");
        double[] out = SiegeSpotCheck.origins(false, 9000, 9000, 0, hold, sx, sz);
        check(out.length == 8 && out[0] == 0, "origins: out of town, its own seed first");
        // stay / back / wait out of town; leave after the siege
        check(SiegeTankStay.outOfTown(2, 50, 120, true, 5) == SiegeTankStay.STAY, "stay: in a sector");
        check(SiegeTankStay.outOfTown(-1, 900, 120, false, 5) == SiegeTankStay.BACK, "stay: a virtual defender out of town goes back at once");
        check(SiegeTankStay.outOfTown(-1, 930, 120, true, 10) == SiegeTankStay.BACK, "stay: a real hull 930 m out was not driven there: back even in sight (the 11-06 beach)");
        check(SiegeTankStay.outOfTown(-1, 300, 120, true, 50) == SiegeTankStay.WAIT, "stay: a real hull that chased 180 m past the edge waits while a player sees it");
        check(SiegeTankStay.outOfTown(-1, 300, 120, true, 300) == SiegeTankStay.BACK, "stay: ... and goes back once nobody is near");
        check(SiegeTankStay.leave(false, 5, 0), "leave: a virtual defender leaves at once when the siege is over");
        check(!SiegeTankStay.leave(true, 50, 100), "leave: a real hull in a player's sight stands down instead of vanishing");
        check(SiegeTankStay.leave(true, 200, 100), "leave: ... and leaves once no player is within 160 m");
        check(SiegeTankStay.leave(true, 50, SiegeTankStay.STAND_DOWN_MAX), "leave: ... or after 10 min whoever is near");
    }

    // ---------------- the board ----------------
    static SiegeSectors square3() {
        // three sectors in a row: square (centre), home A (west), station (east); 40 x 20 cells each
        List<SiegeZone> zones = new ArrayList<>();
        zones.add(new SiegeZone(SiegeZone.SQUARE, "", 0, 0, 64));
        zones.add(new SiegeZone(SiegeZone.HOME, "A", -40, 0, 64));
        zones.add(new SiegeZone(SiegeZone.STATION, "", 40, 0, 64));
        java.util.Set<Long> cells = new java.util.HashSet<>();
        for (int x = -60; x < 60; x++) for (int z = -10; z < 10; z++) cells.add(CityPlan.cell(x, z));
        return SiegeSectors.cut(zones, cells);
    }

    static void board() {
        SiegeTankBoard b = new SiegeTankBoard();
        SiegeSectors sec = square3();
        b.order(new SiegeTankOrder(1, 2, -1, 100));
        b.order(new SiegeTankOrder(1, 0, -1, 100));
        b.order(new SiegeTankOrder(99, 1, -1, 100));
        check(b.pending().size() == 1, "board keeps an order, ignores a count of 0 and a zone out of range (" + b.pending().size() + ")");
        check(b.expire(100 + SiegeTankBoard.ORDER_TTL - 1).isEmpty() && b.pending().size() == 1, "an order 29.95 s old stays");
        List<SiegeTankOrder> gone = b.expire(100 + SiegeTankBoard.ORDER_TTL);
        check(gone.size() == 1 && b.pending().isEmpty(), "an order 30 s old is dropped and handed back to log");
        // nothing posted: an order waits, nothing comes in
        Count c = new Count();
        b.order(new SiegeTankOrder(1, 2, -1, 200));
        int made = SiegeTankPlan.consume(b, new int[SiegeTankBoard.ZONES][], new double[0], new double[0], 0, c);
        check(made == 0 && b.pending().size() == 1, "an order for a town not posted waits for S3 to drop it");
        b.town(1, sec, new int[] {SiegeCapture.FOE, SiegeCapture.FOE, SiegeCapture.FOE}, 0, 0, 60, 210);
        made = SiegeTankPlan.consume(b, new int[SiegeTankBoard.ZONES][], new double[0], new double[0], 0, c);
        check(made == 2 && b.pending().isEmpty() && b.liveTanks(1) == 2 && b.liveTotal() == 2, "posted: the order is filled and taken, live 2 (" + made + ", " + b.liveTanks(1) + ")");
        // a refused spawn: the order is still taken (no retry storm), nothing counted
        Count no = new Count();
        no.refuse = true;
        b.order(new SiegeTankOrder(1, 1, -1, 220));
        made = SiegeTankPlan.consume(b, new int[SiegeTankBoard.ZONES][], new double[0], new double[0], 0, no);
        check(made == 0 && b.pending().isEmpty() && b.liveTanks(1) == 2, "a spawn that fails takes the order without counting a tank");
        // stale towns
        SiegeTankBoard s = new SiegeTankBoard();
        check(!s.stale(2, 1000) && !s.stale(2, 1000 + SiegeTankBoard.TOWN_STALE - 1) && s.stale(2, 1000 + SiegeTankBoard.TOWN_STALE),
                "a town never posted is over 60 s after the board starts (a restart's grace), not before");
        s.town(2, sec, null, 0, 0, 60, 3000);
        check(!s.stale(2, 3000 + SiegeTankBoard.TOWN_STALE - 1) && s.stale(2, 3000 + SiegeTankBoard.TOWN_STALE), "a posted town is over 60 s after its last post");
        s.order(new SiegeTankOrder(2, 1, 0, 3000));
        s.end(2);
        check(s.town(2) == null && s.pending().isEmpty() && s.stale(2, 3001), "end: the town and its orders go, its tanks are sent home at once");
        b.clear();
        check(b.pending().isEmpty() && b.town(1) == null && b.liveTotal() == 0, "clear (level unload) empties the board");
    }

    // ---------------- the cap over every town ----------------
    static void cap(List<SiegeSectors> towns) {
        SiegeTankBoard b = new SiegeTankBoard();
        Random r = new Random(16);
        int[][] already = new int[SiegeTankBoard.ZONES][];
        int[] alive = new int[SiegeTankBoard.ZONES];
        int worst = 0, orders = 0, filled = 0, waited = 0;
        Count c = new Count();
        for (long t = 0; t < 20 * 3600; t += 20) {
            for (int z = 0; z < 4; z++) {
                SiegeSectors sec = towns.get(z % towns.size());
                int[] holder = new int[sec.zones.size()];
                for (int i = 0; i < holder.length; i++) holder[i] = r.nextDouble() < 0.5 ? SiegeCapture.FOE : SiegeCapture.OURS;
                b.town(z, sec, holder, sec.zones.get(0).x, sec.zones.get(0).z, 120, t);
            }
            // losses: each alive tank dies with 2 % a second
            for (int z = 0; z < 4; z++) {
                for (int k = alive[z]; k > 0; k--) if (r.nextDouble() < 0.02) alive[z]--;
                if (already[z] != null) java.util.Arrays.fill(already[z], 0);
            }
            b.live(alive);
            if (r.nextDouble() < 0.2) {
                b.order(new SiegeTankOrder(r.nextInt(4), 1 + r.nextInt(3), r.nextDouble() < 0.3 ? -1 : r.nextInt(3), t));
                orders++;
            }
            int before = c.made.size();
            SiegeTankPlan.consume(b, already, new double[0], new double[0], 0, c);
            for (int i = before; i < c.made.size(); i++) alive[c.made.get(i)[0]]++;
            filled += c.made.size() - before;
            waited += b.expire(t).size();
            int total = 0;
            for (int a : alive) total += a;
            worst = Math.max(worst, total);
            if (total > SiegeTankPlan.CAP) break;
        }
        System.out.printf("  cap: %d orders, %d tanks in, %d orders dropped after 30 s (cap full), most alive at once %d%n", orders, filled, waited, worst);
        check(worst <= SiegeTankPlan.CAP && worst == SiegeTankPlan.CAP, "never more than " + SiegeTankPlan.CAP + " defenders alive over every town, and the cap is reached (" + worst + ")");
        check(waited > 0, "orders that met a full cap waited and were dropped after 30 s (" + waited + ")");
        check(SiegeTankPlan.admit(3, 4, 5) == 1 && SiegeTankPlan.admit(2, 5, 5) == 0 && SiegeTankPlan.admit(2, 0, 5) == 2 && SiegeTankPlan.admit(9, -1, 5) == 5,
                "admit: what the cap leaves");
        check(SiegeTankPlan.CAP == SiegeDirector.TANK_CAP, "the cap is the director's TANK_CAP");
    }

    // ---------------- sectors held and ways in, on real towns ----------------
    static List<SiegeSectors> towns() {
        List<SiegeSectors> out = new ArrayList<>();
        CityParams p = new CityParams();
        for (CityChecks.Scene s : CityChecks.scenes()) {
            CityParams sp = p.copy();
            if (s.name.startsWith("mc-")) sp.radius = CitySiting.radius(s, s.cx, s.cz, p.radius);
            sp.province = CityChecks.PROVINCE.getOrDefault(s.name, -1);
            if (s.name.equals("capital")) {
                sp.radius = CityParams.CAPITAL_RADIUS;
                sp.capital = true;
            }
            CityPlan plan = CityPlanner.plan(s, sp, s.cx, s.cz, s.entry, CityChecks.seedOf(s.name));
            out.add(SiegeSectors.of(plan));
            plans.add(plan);
            scenes.add(s);
            names.add(s.name);
            centres.add(new int[] {s.cx, s.cz, sp.radius});
        }
        return out;
    }

    static final List<String> names = new ArrayList<>();
    static final List<CityPlan> plans = new ArrayList<>();
    static final List<CityChecks.Scene> scenes = new ArrayList<>();
    static final List<int[]> centres = new ArrayList<>();

    static void sectors(List<SiegeSectors> towns) {
        Random r = new Random(5);
        int goalsIn = 0, goals = 0, spawnsFoe = 0, spawns = 0, near = 0, touching = 0, touchable = 0, builds = 0, buildsAway = 0;
        for (int ti = 0; ti < towns.size(); ti++) {
            SiegeSectors sec = towns.get(ti);
            int n = sec.zones.size();
            if (n < 2) continue;
            int[] cen = centres.get(ti);
            SiegeTankBoard b = new SiegeTankBoard();
            int[] holder = new int[n];
            java.util.Arrays.fill(holder, SiegeCapture.FOE);
            SiegeTankTown t = b.town(0, sec, holder, cen[0], cen[1], cen[2], 0);
            // seeds: every goal point lies in its own sector
            for (int i = 0; i < n; i++) {
                goals++;
                if (sec.at((int) Math.floor(t.seedX[i]), (int) Math.floor(t.seedZ[i])) == i) goalsIn++;
            }
            // the opening garrison (all enemy-held): the square first, then spread one per sector
            int[] g = SiegeTankPlan.assign(Math.min(5, n), -1, holder, t.kinds, new int[n], t.reach);
            int sq = -1;
            for (int i = 0; i < n; i++) if (t.kinds[i] == SiegeZone.SQUARE) sq = i;
            check(sq < 0 || g[0] == sq, names.get(ti) + ": the garrison's first tank holds the square");
            java.util.Set<Integer> distinct = new java.util.HashSet<>();
            for (int s : g) distinct.add(s);
            check(distinct.size() == g.length, names.get(ti) + ": the garrison spreads one per sector while there are sectors (" + distinct.size() + "/" + g.length + ")");
            // the players take half the town: the garrison only goes to enemy-held sectors
            for (int i = 0; i < n; i++) holder[i] = i % 2 == 0 ? SiegeCapture.OURS : SiegeCapture.FOE;
            b.town(0, sec, holder, cen[0], cen[1], cen[2], 1);
            for (int s : SiegeTankPlan.assign(4, -1, t.holder, t.kinds, new int[n], t.reach))
                check(t.holder[s] == SiegeCapture.FOE, names.get(ti) + ": a garrison tank holds an enemy sector, not " + s);
            // counterattacks: every player-held sector as target, players standing on random seeds
            for (int target = 0; target < n; target++) {
                if (t.holder[target] != SiegeCapture.OURS) continue;
                int[] a = SiegeTankPlan.assign(2, target, t.holder, t.kinds, new int[n], t.reach);
                check(a.length == 2 && a[0] == target && a[1] == target, names.get(ti) + ": a counterattack sends both tanks to sector " + target);
                int np = 1 + r.nextInt(3);
                double[] px = new double[np], pz = new double[np];
                for (int k = 0; k < np; k++) {
                    int at = r.nextInt(n);
                    px[k] = t.seedX[at] + r.nextGaussian() * 5;
                    pz[k] = t.seedZ[at] + r.nextGaussian() * 5;
                }
                int in = SiegeTankPlan.spawnSector(target, t.holder, sec.touch, t.seedX, t.seedZ, px, pz, np, SiegeTankPlan.SPAWN_GAP);
                spawns++;
                // 11-12 audit: the players stand on the target (a counterattack retakes their sector): the hull's search starts where
                // the tank came in, never at the target under the players' feet
                double[] tx = {t.seedX[target]}, tz = {t.seedZ[target]};
                int in2 = SiegeTankPlan.spawnSector(target, t.holder, sec.touch, t.seedX, t.seedZ, tx, tz, 1, SiegeTankPlan.SPAWN_GAP);
                if (in2 >= 0) {
                    double[] org = SiegeSpotCheck.origins(true, t.seedX[in2], t.seedZ[in2], target, t.holder, t.seedX, t.seedZ);
                    builds++;
                    if (nearestPlayer(org[0], org[1], tx, tz) >= SiegeSpotCheck.PLAYER_KEEP) buildsAway++;
                }
                boolean clearFoe = false, clearTouch = false;
                for (int i = 0; i < n; i++) {
                    if (t.holder[i] != SiegeCapture.FOE || nearestPlayer(t.seedX[i], t.seedZ[i], px, pz) < SiegeTankPlan.SPAWN_GAP) continue;
                    clearFoe = true;
                    if (sec.touch[target][i]) clearTouch = true;
                }
                if (clearFoe) {
                    if (t.holder[in] == SiegeCapture.FOE) spawnsFoe++;
                    else check(false, names.get(ti) + ": a way in from enemy ground exists but the tank came in at " + in);
                    if (nearestPlayer(t.seedX[in], t.seedZ[in], px, pz) < SiegeTankPlan.SPAWN_GAP) near++;
                    if (clearTouch) {
                        touchable++;
                        if (sec.touch[target][in]) touching++;
                    }
                } else {
                    check(in == -1, names.get(ti) + ": no safe enemy gate must defer the order");
                    spawnsFoe++;
                }
            }
        }
        System.out.printf("  sectors: %d towns, goal seeds in their own sector %d/%d, ways in from enemy ground %d/%d, next to the target %d/%d, near a player %d%n",
                towns.size(), goalsIn, goals, spawnsFoe, spawns, touching, touchable, near);
        check(goalsIn == goals, "every sector's goal point (its seed) lies inside the sector");
        check(spawns > 0 && spawnsFoe == spawns, "every way in is enemy ground when there is any clear of players");
        check(near == 0, "no tank comes in within 60 m of a player when another way exists");
        check(touchable > 0 && touching == touchable, "the way in touches the target sector when such a sector is clear");
        System.out.printf("  counterattack builds start %d/%d at least %.0f m from the players on the target%n", buildsAway, builds, SiegeSpotCheck.PLAYER_KEEP);
        check(builds > 0 && buildsAway == builds, "a counterattack's hull is searched for where it came in, away from the players on the target");
    }

    // ---------------- 11-12 audit: where a defender's hull fits in a real planned town ----------------
    /** The T-72 blueprint as CampaignGroundTanks.siegeSpot reads it: turret cell (2,0,4), blocks x 0..4, y 0..2, z 0..9. */
    static final int HALF = 6, HEIGHT = 4;

    /** The block at (x, y, z) of the built town: the plan's block, else the scene's terrain (stone to its ground, water to its level). */
    static String world(CityPlan plan, CityChecks.Scene s, int x, int y, int z) {
        String b = plan.get(x, y, z);
        if (b != null) return b;
        if (y <= s.ground(x, z)) return "minecraft:stone";
        int w = s.water(x, z);
        return w != Integer.MIN_VALUE && y <= w ? "minecraft:water" : CityPlan.AIR;
    }

    /** Clear for a hull and for the heightmap's top: air, plants, and the thin things a street has over it (tram wire chains, lanterns). */
    static boolean clear(String b) {
        if (b == null || b.equals(CityPlan.AIR) || b.contains("_air")) return true;
        String n = b.contains("[") ? b.substring(0, b.indexOf('[')) : b;
        // no collision to speak of (the game's hullClear): rails, torches, signs, plates, carpets, buttons, banners
        if (n.endsWith("rail") || n.contains("torch") || n.endsWith("_sign") || n.contains("pressure_plate") || n.endsWith("carpet") || n.endsWith("_button")
                || n.endsWith("banner") || n.endsWith("tripwire") || n.endsWith("redstone_wire") || n.endsWith(":lever")) return true;
        return n.endsWith("grass") && !n.endsWith("grass_block") || n.contains("fern") || n.contains("flower") || n.contains("tulip") || n.contains("poppy")
                || n.contains("dandelion") || n.contains("orchid") || n.contains("allium") || n.contains("bluet") || n.contains("daisy") || n.contains("sapling")
                || n.endsWith(":snow") || n.contains("vine");
    }

    static boolean thin(String b) {
        String n = b.contains("[") ? b.substring(0, b.indexOf('[')) : b;
        return n.endsWith(":chain") || n.contains("lantern") || n.endsWith("iron_bars") || n.contains("leaves") || n.endsWith("tripwire");
    }

    /** Fills a patch the way readPatch does in the game: top block (thin things skipped, as GroundColumnRead does for wires), solid under it, ceiling. */
    static void fill(SiegeSpotPatch p, CityPlan plan, CityChecks.Scene s) {
        for (int z = p.z0; z < p.z0 + p.side; z++) {
            for (int x = p.x0; x < p.x0 + p.side; x++) {
                int g = s.ground(x, z), top = Integer.MIN_VALUE;
                for (int y = g + 40; y >= g - 30; y--) {
                    String b = world(plan, s, x, y, z);
                    if (clear(b) || thin(b)) continue;
                    top = y;
                    break;
                }
                if (top == Integer.MIN_VALUE) continue;
                boolean solid = !world(plan, s, x, top, z).contains("water");
                for (int y = top - 1; solid && y >= top - SiegeSpotCheck.SOLID_BELOW; y--) {
                    String b = world(plan, s, x, y, z);
                    if (clear(b) || b.contains("water")) solid = false;
                }
                int ceil = top;
                for (int y = top + 1; y <= top + SiegeSpotCheck.DROP + Math.max(HEIGHT,7); y++) {
                    if (!clear(world(plan, s, x, y, z))) break;
                    ceil = y;
                }
                p.set(x, z, top, solid, ceil);
            }
        }
    }

    /** The old 11-06 search: the origin and 12 rings of 8 points 4 m apart (the 11-12 audit's reason for the patch search). */
    static boolean oldRing(int dx, int dz) {
        if (dx == 0 && dz == 0) return true;
        for (int i = 1; i <= 12 * 8; i++) {
            int ring = (i - 1) / 8 + 1, k = (i - 1) % 8;
            double a = k * Math.PI / 4.0 + (ring % 2 == 0 ? Math.PI / 8.0 : 0.0), r = ring * 4.0;
            if ((int) Math.floor(Math.sin(a) * r) == dx && (int) Math.floor(Math.cos(a) * r) == dz) return true;
        }
        return false;
    }

    static void builtTowns(List<SiegeSectors> towns) {
        // a quarter's seed has no street level (it sits on a house lot): unknown, not 0 - and a defender there stands over the town
        SiegeSectors q4 = towns.get(0);
        SiegeTankTown tq = new SiegeTankBoard().town(0, q4, new int[q4.zones.size()], 0, 0, 100, 0);
        tq.level = 70;
        for (int i = 0; i < q4.zones.size(); i++) {
            if (q4.zones.get(i).level > 0) check(tq.streetLevel(i) == q4.zones.get(i).level && tq.seedY(i) == q4.zones.get(i).level + 1.0, "town: a sector's street level as cut");
            else check(tq.streetLevel(i) == Integer.MIN_VALUE && tq.seedY(i) == 71.0, "town: a quarter's unknown street level - the defender stands over the town's level, not at y 1");
        }
        int seeds = 0, seedsFit = 0, seedsOld = 0, townsCap = 0, squaresOk = 0, onStreet = 0, onLot = 0, accepted = 0, wet = 0;
        for (int ti = 0; ti < towns.size(); ti++) {
            SiegeSectors sec = towns.get(ti);
            CityPlan plan = plans.get(ti);
            CityChecks.Scene s = scenes.get(ti);
            List<int[]> placed = new ArrayList<>();
            int[] validPads=new int[pads.length];
            int fit = 0, old = 0;
            boolean square = false;
            for (int i = 0; i < sec.zones.size(); i++) {
                SiegeZone z = sec.zones.get(i);
                seeds++;
                SiegeSpotPatch p = SiegeSpotPatch.around(z.x, z.z, SiegeSpotSearch.REACH, Math.max(HALF,10));
                fill(p, plan, s);
                for(int k=0;k<SiegeSpotSearch.count();k++){
                    int x=z.x+SiegeSpotSearch.dx(k),zz=z.z+SiegeSpotSearch.dz(k);
                    Integer street=plan.streetLevel(x,zz);
                    if(street==null)continue;
                    for(int m=0;m<pads.length;m++)
                        if(pads[m].floor(p,x,zz,street)!=Integer.MIN_VALUE)validPads[m]++;
                }
                boolean any = false, anyOld = false;
                for (int k = SiegeSpotSearch.next(p, HALF, HEIGHT, z.x, z.z, 0); k >= 0; k = SiegeSpotSearch.next(p, HALF, HEIGHT, z.x, z.z, k + 1)) {
                    int cx = z.x + SiegeSpotSearch.dx(k), cz = z.z + SiegeSpotSearch.dz(k);
                    int at = sec.at(cx, cz), floor = SiegeSpotSearch.floor(p, HALF, cx, cz);
                    int street = at < 0 || sec.zones.get(at).level <= 0 ? floor : sec.zones.get(at).level;   // as SiegeTankTown.streetLevel: a quarter's is unknown
                    if (at < 0 || SiegeSpotCheck.ground(true, floor, street, world(plan, s, cx, floor, cz).contains("water")) != SiegeSpotCheck.OK) continue;
                    any = true;
                    anyOld |= oldRing(SiegeSpotSearch.dx(k), SiegeSpotSearch.dz(k));
                    accepted++;
                    if (plan.street.containsKey(CityPlan.cell(cx, cz))) onStreet++;
                    if (plan.lots.contains(CityPlan.cell(cx, cz))) onLot++;
                    if (world(plan, s, cx, floor, cz).contains("water")) wet++;
                    boolean crowded = false;
                    for (int[] o : placed) crowded |= Math.hypot(o[0] - cx, o[1] - cz) < 12.0;
                    if (!crowded) placed.add(new int[] {cx, cz});
                }
                if (any) fit++;
                if (anyOld) old++;
                if (any && z.kind == SiegeZone.SQUARE) square = true;
            }
            for(int m=0;m<pads.length;m++)check(validPads[m]>0,"street: "+names.get(ti)+" has a candidate for hull "+m);
            System.out.println("Road candidates "+names.get(ti)+" N90M/IFV8/Z90M "+java.util.Arrays.toString(validPads));
            seedsFit += fit;
            seedsOld += old;
            if (placed.size() >= SiegeTankPlan.CAP) townsCap++;
            if (square) squaresOk++;
            System.out.printf("  built town %-18s sectors %d, a hull fits within %d m of %d seeds (old 4 m rings: %d), room for %d tanks 12 m apart, square %s%n",
                    names.get(ti), sec.zones.size(), SiegeSpotSearch.REACH, fit, old, placed.size(), square ? "yes" : "NO");
        }
        System.out.printf("  built towns: seeds with room %d/%d (old rings %d), towns with room for %d tanks %d/%d, squares %d/%d, accepted cells on paving %d/%d%n",
                seedsFit, seeds, seedsOld, SiegeTankPlan.CAP, townsCap, towns.size(), squaresOk, towns.size(), onStreet, accepted);
        check(townsCap == towns.size(), "every planned town has room for the cap's " + SiegeTankPlan.CAP + " defenders 12 m apart (" + townsCap + "/" + towns.size() + ")");
        check(squaresOk == towns.size(), "every planned town's square takes a hull (" + squaresOk + "/" + towns.size() + ")");
        check(seedsFit > seedsOld, "the patch search finds room round more seeds than the old 4 m rings (" + seedsFit + " > " + seedsOld + ")");
        check(wet == 0, "no hull cell on water");
        check(accepted > 0 && onLot == 0, "no accepted hull cell on a house lot (" + onLot + " of " + accepted + "; on paving " + onStreet + ")");
        // a narrow side street (11 wide: 9 carriageway + pavements) between two walls refuses the 13-wide square; a 15-wide one takes it
        for (int w : new int[] {11, 15}) {
            SiegeSpotPatch p = SiegeSpotPatch.around(0, 0, SiegeSpotSearch.REACH, HALF);
            for (int z = p.z0; z < p.z0 + p.side; z++)
                for (int x = p.x0; x < p.x0 + p.side; x++) {
                    boolean street = Math.abs(x) <= w / 2;
                    p.set(x, z, street ? 70 : 76, true, street ? 76 : 76);
                }
            boolean any = SiegeSpotSearch.next(p, HALF, HEIGHT, 0, 0, 0) >= 0;
            check(any == (w == 15), "spot search: a " + w + "-wide street between walls " + (w == 15 ? "takes" : "refuses") + " the hull");
        }
    }

    // ---------------- 11-12 user: the defenders never moved in town ----------------
    static void hunting() {
        double[] px = {100, 30, 400}, pz = {0, 0, 0};
        check(SiegeTankGoal.hunt(0, 0, px, pz, null, 3) == 1, "hunt: the nearest player within reach");
        check(SiegeTankGoal.hunt(0, 0, px, pz, new boolean[] {true, false, true}, 3) == 0, "hunt: a player it may not go for (in the air, out of town) is skipped");
        check(SiegeTankGoal.hunt(0, 0, new double[] {170}, new double[] {0}, null, 1) == -1, "hunt: none beyond 160 m - the platoon holds its sector");
        check(SiegeTankGoal.retarget(Double.NaN, Double.NaN, 5, 5), "retarget: no goal yet");
        check(!SiegeTankGoal.retarget(0, 0, 8, 0), "retarget: a player 8 m from the goal keeps it (no new route every second)");
        check(SiegeTankGoal.retarget(0, 0, 13, 0), "retarget: 13 m moves it");
    }

    static double nearestPlayer(double x, double z, double[] px, double[] pz) {
        double m = Double.POSITIVE_INFINITY;
        for (int i = 0; i < px.length; i++) m = Math.min(m, Math.hypot(px[i] - x, pz[i] - z));
        return m;
    }
}
