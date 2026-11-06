import com.yourname.radaraddon.campaign.city.CityParams;
import com.yourname.radaraddon.campaign.city.CityPlan;
import com.yourname.radaraddon.campaign.city.CityPlanner;
import com.yourname.radaraddon.campaign.city.CitySiting;
import com.yourname.radaraddon.campaign.siege.SiegeCapture;
import com.yourname.radaraddon.campaign.siege.SiegeDirector;
import com.yourname.radaraddon.campaign.siege.SiegeSectors;
import com.yourname.radaraddon.campaign.siege.SiegeSpotCheck;
import com.yourname.radaraddon.campaign.siege.SiegeTankBoard;
import com.yourname.radaraddon.campaign.siege.SiegeTankOrder;
import com.yourname.radaraddon.campaign.siege.SiegeTankPlan;
import com.yourname.radaraddon.campaign.siege.SiegeTankSpawner;
import com.yourname.radaraddon.campaign.siege.SiegeTankTown;
import com.yourname.radaraddon.campaign.siege.SiegeZone;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;

/**
 * PL-016 S5 offline checks (the defending tanks, without Minecraft): the S3 ↔ S5 board (queue, 30 s drop, end, stale towns, live
 * counts), the cap of 5 over every town under random orders and losses, the sectors the tanks hold and where they come in on every
 * offline town of the CITY checks (the capital included), and how the campaign tells a defender from a node tank (grouping keys).
 * Usage: java SiegeTankChecks (via tools/ai/test_siege_tanks.py).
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
        groups();
        board();
        spots();
        List<SiegeSectors> towns = towns();
        cap(towns);
        sectors(towns);
        System.out.println((failed == 0 ? "ALL PASS" : "FAIL") + " checks=" + checks + " failed=" + failed);
        System.exit(failed == 0 ? 0 : 1);
    }

    // ---------------- identity: defenders vs node tanks ----------------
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
        check(SiegeSpotCheck.WHY.length == SiegeSpotCheck.PLAYER + 1, "spot: every verdict has a reason");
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
            names.add(s.name);
            centres.add(new int[] {s.cx, s.cz, sp.radius});
        }
        return out;
    }

    static final List<String> names = new ArrayList<>();
    static final List<int[]> centres = new ArrayList<>();

    static void sectors(List<SiegeSectors> towns) {
        Random r = new Random(5);
        int goalsIn = 0, goals = 0, spawnsFoe = 0, spawns = 0, near = 0, touching = 0, touchable = 0;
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
                } else spawnsFoe++;   // no clear enemy seed: the farthest from the players (checked below)
                if (!clearFoe) {
                    double far = nearestPlayer(t.seedX[in], t.seedZ[in], px, pz);
                    for (int i = 0; i < n; i++) check(nearestPlayer(t.seedX[i], t.seedZ[i], px, pz) <= far + 1e-9, names.get(ti) + ": with no clear enemy seed the way in is the farthest from the players");
                }
            }
        }
        System.out.printf("  sectors: %d towns, goal seeds in their own sector %d/%d, ways in from enemy ground %d/%d, next to the target %d/%d, near a player %d%n",
                towns.size(), goalsIn, goals, spawnsFoe, spawns, touching, touchable, near);
        check(goalsIn == goals, "every sector's goal point (its seed) lies inside the sector");
        check(spawns > 0 && spawnsFoe == spawns, "every way in is enemy ground when there is any clear of players");
        check(near == 0, "no tank comes in within 60 m of a player when another way exists");
        check(touchable > 0 && touching == touchable, "the way in touches the target sector when such a sector is clear");
    }

    static double nearestPlayer(double x, double z, double[] px, double[] pz) {
        double m = Double.POSITIVE_INFINITY;
        for (int i = 0; i < px.length; i++) m = Math.min(m, Math.hypot(px[i] - x, pz[i] - z));
        return m;
    }
}
