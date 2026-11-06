import com.yourname.radaraddon.campaign.city.*;
import com.yourname.radaraddon.campaign.siege.*;

import java.awt.Color;
import java.awt.image.BufferedImage;
import java.io.File;
import java.util.*;

/**
 * PL-016 S0/S1 offline checks. S0: on every offline city scene of the CITY checks (CityChecks.scenes, the capital included) the
 * capture sectors tile the town - every town cell in exactly one sector, each sector one piece holding its seed, the traced
 * outlines enclosing exactly the sector's cells, neighbours symmetric, the cut deterministic - and the sectors are those the town
 * has (user 11-06). S1: capture rule timings and states, the income ledger, and the director over simulated sieges (200 runs
 * per group). Writes sector maps to docs/ai/previews/pl016/sectors-*.png. Run: python tools/ai/test_siege_rules.py
 */
public final class SiegeChecks {
    static final List<String> FAILS = new ArrayList<>();

    static void check(boolean ok, String what) {
        System.out.println((ok ? "PASS " : "FAIL ") + what);
        if (!ok) FAILS.add(what);
    }

    public static void main(String[] args) throws Exception {
        File out = args.length > 0 ? new File(args[0]) : null;
        if (out != null) out.mkdirs();
        sectors(out);
        capture();
        income();
        director();
        s3();
        System.out.println(FAILS.isEmpty() ? "ALL PASS" : FAILS.size() + " FAILED");
        System.exit(FAILS.isEmpty() ? 0 : 1);
    }

    // ---------------- S0 ----------------
    static void sectors(File out) throws Exception {
        CityParams p = new CityParams();
        for (CityChecks.Scene s : CityChecks.scenes()) {
            CityParams sp = p.copy();
            if (s.name.startsWith("mc-")) sp.radius = CitySiting.radius(s, s.cx, s.cz, p.radius);
            sp.province = CityChecks.PROVINCE.getOrDefault(s.name, -1);
            boolean capital = s.name.equals("capital");
            if (capital) { sp.radius = CityParams.CAPITAL_RADIUS; sp.capital = true; }
            CityPlan plan = CityPlanner.plan(s, sp, s.cx, s.cz, s.entry, CityChecks.seedOf(s.name));
            long t0 = System.nanoTime();
            SiegeSectors sec = SiegeSectors.of(plan);
            long ms = (System.nanoTime() - t0) / 1_000_000;
            Set<Long> cells = SiegeSeeds.cityCells(plan);
            String n = s.name;
            List<SiegeZone> z = sec.zones;
            StringBuilder names = new StringBuilder();
            for (int i = 0; i < z.size(); i++) names.append(i == 0 ? "" : ", ").append(z.get(i).name()).append(" ").append(sec.size[i]);
            System.out.printf("%-15s r %3d  %d sectors in %d ms: %s%n", n, plan.radius, z.size(), ms, names);
            int kinds[] = new int[5];
            for (SiegeZone q : z) kinds[q.kind]++;
            check(kinds[SiegeZone.SQUARE] == 1, n + ": one square sector");
            check(kinds[SiegeZone.AIRPORT] == (plan.airport != null ? 1 : 0), n + ": an airport sector exactly when the town has an airport" + (capital ? " (capital)" : ""));
            check(kinds[SiegeZone.STATION] == (plan.station != null ? 1 : 0), n + ": a station sector exactly when the town has a station");
            check(kinds[SiegeZone.HARBOUR] == (plan.quay.isEmpty() && plan.harbour.isEmpty() ? 0 : 1), n + ": a harbour sector exactly when the town has harbour works");
            check(kinds[SiegeZone.HOME] >= 1 && kinds[SiegeZone.HOME] <= 4, n + ": 1-4 residential sectors (" + kinds[SiegeZone.HOME] + ")");
            String letters = "";
            for (SiegeZone q : z) letters += q.letter;
            check("ABCD".startsWith(letters), n + ": residential letters in order (" + letters + ")");
            if (capital) check(z.size() >= 6, n + ": the capital has at least 6 sectors (" + z.size() + ")");
            // tiling
            check(sec.owner.size() == cells.size(), n + ": every town cell in a sector (" + sec.owner.size() + "/" + cells.size() + ")");
            boolean pieces = true, seeds = true;
            String bad = "";
            for (int i = 0; i < z.size(); i++) {
                int id = i;
                long seed = CityPlan.cell(z.get(i).x, z.get(i).z);
                Integer at = sec.owner.get(seed);
                if (at == null || at != i) { seeds = false; if (bad.isEmpty()) bad = z.get(i) + " seed cell in #" + at; }
                long start = at != null && at == i ? seed : sec.owner.entrySet().stream().filter(e -> e.getValue() == id).mapToLong(Map.Entry::getKey).min().orElse(seed);
                int reach = flood(sec.owner, start, i);
                if (reach != sec.size[i]) { pieces = false; if (bad.isEmpty()) bad = z.get(i) + " in " + (sec.size[i] - reach) + " stray cells"; }
            }
            check(seeds, n + ": each seed's cell is in its own sector " + bad);
            check(pieces, n + ": each sector is one piece " + bad);
            boolean areas = true;
            for (int i = 0; i < z.size(); i++) {
                long a2 = 0;
                for (List<int[]> loop : sec.outlines.get(i)) a2 += area2(loop);
                if (Math.abs(a2) != 2L * sec.size[i]) { areas = false; if (bad.isEmpty()) bad = z.get(i) + " outline area " + Math.abs(a2) / 2.0 + " vs " + sec.size[i]; }
            }
            check(areas, n + ": the outlines enclose exactly each sector's cells " + bad);
            boolean spans = true;
            for (int i = 0; i < z.size(); i++) {
                List<int[]> flat = new ArrayList<>();
                for (List<int[]> loop : sec.outlines.get(i)) { int[] f = new int[loop.size() * 2]; for (int k = 0; k < loop.size(); k++) { f[2 * k] = loop.get(k)[0]; f[2 * k + 1] = loop.get(k)[1]; } flat.add(f); }
                SiegeSpans fill = SiegeSpans.of(flat);
                if (fill.cells() != sec.size[i]) { spans = false; if (bad.isEmpty()) bad = z.get(i) + " spans " + fill.cells() + " vs " + sec.size[i]; }
                // spot check: every sector cell lies in a span of its row
                int seen = 0;
                for (Map.Entry<Long, Integer> e : sec.owner.entrySet()) {
                    if (e.getValue() != i || seen++ > 400) continue;
                    int cx = CityPlan.cellX(e.getKey()), cz = CityPlan.cellZ(e.getKey());
                    int[] r = fill.row(cz);
                    boolean in = false;
                    for (int k = 0; k + 1 < r.length; k += 2) in |= cx >= r[k] && cx < r[k + 1];
                    if (!in) { spans = false; if (bad.isEmpty()) bad = z.get(i) + " cell " + cx + "," + cz + " not in its spans"; }
                }
            }
            check(spans, n + ": the snapshot outlines fill back to exactly each sector (S2 Xaero fill) " + bad);
            boolean sym = true, joined = true;
            for (int i = 0; i < z.size(); i++) {
                boolean any = false;
                for (int j = 0; j < z.size(); j++) { if (sec.touch[i][j] != sec.touch[j][i]) sym = false; any |= sec.touch[i][j]; }
                if (!any && z.size() > 1) joined = false;
            }
            check(sym && joined, n + ": neighbours symmetric, every sector touches another");
            SiegeSectors again = SiegeSectors.of(plan);
            check(again.owner.equals(sec.owner) && again.zones.toString().equals(sec.zones.toString()), n + ": the cut is deterministic");
            check(ms < 3000, n + ": cut under 3 s on the planner's worker (" + ms + " ms)");
            if (out != null) draw(plan, sec, new File(out, "sectors-" + n + ".png"));
        }
    }

    static int flood(Map<Long, Integer> owner, long start, int id) {
        Set<Long> seen = new HashSet<>();
        ArrayDeque<Long> q = new ArrayDeque<>();
        q.add(start);
        seen.add(start);
        while (!q.isEmpty()) {
            long c = q.poll();
            int x = CityPlan.cellX(c), z = CityPlan.cellZ(c);
            for (int[] d : new int[][]{{1, 0}, {0, 1}, {-1, 0}, {0, -1}}) {
                long nb = CityPlan.cell(x + d[0], z + d[1]);
                Integer o = owner.get(nb);
                if (o != null && o == id && seen.add(nb)) q.add(nb);
            }
        }
        return seen.size();
    }

    static long area2(List<int[]> loop) {
        long a = 0;
        for (int i = 0; i < loop.size(); i++) {
            int[] p = loop.get(i), q = loop.get((i + 1) % loop.size());
            a += (long) p[0] * q[1] - (long) q[0] * p[1];
        }
        return a;
    }

    static void draw(CityPlan plan, SiegeSectors sec, File f) throws Exception {
        int minX = Integer.MAX_VALUE, minZ = Integer.MAX_VALUE, maxX = Integer.MIN_VALUE, maxZ = Integer.MIN_VALUE;
        for (long c : sec.owner.keySet()) { int x = CityPlan.cellX(c), z = CityPlan.cellZ(c); minX = Math.min(minX, x); maxX = Math.max(maxX, x); minZ = Math.min(minZ, z); maxZ = Math.max(maxZ, z); }
        int k = 2, w = (maxX - minX + 9) * k, h = (maxZ - minZ + 9) * k;
        BufferedImage img = new BufferedImage(w, h, BufferedImage.TYPE_INT_RGB);
        java.awt.Graphics2D g = img.createGraphics();
        g.setColor(new Color(0x2c3a24));
        g.fillRect(0, 0, w, h);
        Color[] pal = {new Color(0xd9a441), new Color(0x6fa8dc), new Color(0x93c47d), new Color(0x76a5af), new Color(0xc27ba0), new Color(0xe69138), new Color(0x8e7cc3), new Color(0xa4c2f4)};
        for (Map.Entry<Long, Integer> e : sec.owner.entrySet()) {
            int x = CityPlan.cellX(e.getKey()), z = CityPlan.cellZ(e.getKey());
            Color c = pal[e.getValue() % pal.length];
            boolean built = plan.street.containsKey(e.getKey()) || plan.lots.contains(e.getKey());
            g.setColor(built ? c : c.darker().darker());
            g.fillRect((x - minX + 4) * k, (z - minZ + 4) * k, k, k);
        }
        g.setColor(Color.WHITE);
        for (int i = 0; i < sec.zones.size(); i++)
            for (List<int[]> loop : sec.outlines.get(i))
                for (int j = 0; j < loop.size(); j++) {
                    int[] a = loop.get(j), b = loop.get((j + 1) % loop.size());
                    g.drawLine((a[0] - minX + 4) * k, (a[1] - minZ + 4) * k, (b[0] - minX + 4) * k, (b[1] - minZ + 4) * k);
                }
        g.setFont(new java.awt.Font(java.awt.Font.SANS_SERIF, java.awt.Font.BOLD, 14));
        String[] tag = {"SQ", "AIR", "STN", "HBR", "R"};
        for (SiegeZone z : sec.zones) {
            int x = (z.x - minX + 4) * k, y = (z.z - minZ + 4) * k;
            g.setColor(Color.BLACK);
            g.fillOval(x - 5, y - 5, 10, 10);
            g.drawString(tag[z.kind] + z.letter, x + 7, y + 5);
            g.setColor(Color.WHITE);
            g.drawString(tag[z.kind] + z.letter, x + 6, y + 4);
        }
        g.dispose();
        javax.imageio.ImageIO.write(img, "png", f);
    }

    // ---------------- S1 capture ----------------
    static double timeTo(SiegeCapture c, int p, int e, double base, java.util.function.Predicate<SiegeCapture> done) {
        for (int t = 1; t <= 1000; t++) { c.step(p, e, base, 1); if (done.test(c)) return t; }
        return -1;
    }

    static void capture() {
        SiegeCapture c = new SiegeCapture();
        double neutral = timeTo(c, 1, 0, SiegeCapture.BASE, q -> q.holder == SiegeCapture.NEUTRAL);
        double held = neutral + timeTo(c, 1, 0, SiegeCapture.BASE, q -> q.holder == SiegeCapture.OURS);
        check(Math.abs(neutral - 30) <= 1 && Math.abs(held - 60) <= 1, "capture: one player, enemy-held to neutral " + neutral + " s, to held " + held + " s (30/60)");
        c = new SiegeCapture();
        double three = timeTo(c, 3, 1, SiegeCapture.BASE, q -> q.holder == SiegeCapture.OURS);
        check(Math.abs(three - 40) <= 1, "capture: 3 players vs 1 enemy (advantage 2, x1.5) take it in " + three + " s (40)");
        c = new SiegeCapture();
        double cap = timeTo(c, 9, 0, SiegeCapture.BASE, q -> q.holder == SiegeCapture.OURS);
        check(Math.abs(cap - 24) <= 1, "capture: advantage capped at x2.5 (9 players take it in " + cap + " s, 24)");
        c = new SiegeCapture();
        c.step(6, 5, SiegeCapture.BASE, 10);
        check(c.v == -1 && c.status == SiegeCapture.BLOCKED, "capture: 5 enemies block even 6 players (no progress, BLOCKED)");
        c.step(4, 5, SiegeCapture.BASE, 1);
        check(c.status == SiegeCapture.BLOCKED && c.v == -1, "capture: blocked and outnumbered stays enemy-held");
        c = new SiegeCapture();
        c.v = 0.3; c.holder = SiegeCapture.NEUTRAL;
        c.step(2, 2, SiegeCapture.BASE, 10);
        check(c.v == 0.3 && c.status == SiegeCapture.CONTESTED, "capture: equal numbers hold (CONTESTED, no change)");
        c = new SiegeCapture();
        c.v = 1; c.holder = SiegeCapture.OURS;
        c.step(0, 2, SiegeCapture.BASE, 10);
        check(c.holder == SiegeCapture.OURS && c.status == SiegeCapture.LOSING && c.v < 1, "capture: a held sector being pulled stays held until neutral (LOSING)");
        int took = 0;
        for (int t = 0; t < 100 && took == 0; t++) took = c.step(0, 2, SiegeCapture.BASE, 1);
        check(took == -1 && c.holder == SiegeCapture.FOE, "capture: the enemy takes it back at -1");
        c = new SiegeCapture();
        c.v = 0.5; c.holder = SiegeCapture.OURS;
        int back = 0;
        for (int t = 0; t < 30; t++) back |= c.step(1, 0, SiegeCapture.BASE, 1);
        check(back == 0 && c.holder == SiegeCapture.OURS, "capture: pushing a held sector back to full pays no second take");
        c = new SiegeCapture();
        double sq = timeTo(c, 1, 0, SiegeCapture.BASE * SiegeCapture.CAPITAL_SQUARE, q -> q.holder == SiegeCapture.OURS);
        check(Math.abs(sq - 60 / 0.67) <= 1.5, "capture: the capital's square takes " + sq + " s for one player (~90)");
    }

    // ---------------- S1 income ----------------
    static void income() {
        SiegeIncome in = new SiegeIncome(false, 6);
        int paid = 0;
        for (int t = 0; t < 3 * 3600; t++) paid += in.hold(5, true, 1);
        check(paid == SiegeIncome.HOLD_CAP_TOWN && in.holdPaid == paid, "income: holding stops at the town's cap (" + paid + ")");
        SiegeIncome in2 = new SiegeIncome(true, 8);
        int minute = 0;
        for (int t = 0; t < 60; t++) minute += in2.hold(3, true, 1);
        check(minute == 60, "income: 3 held sectors pay 60 a minute (" + minute + ")");
        check(in2.hold(3, false, 600) == 0, "income: nothing while no player is in town");
        int first = in2.take(0, SiegeZone.SQUARE), again = in2.take(0, SiegeZone.SQUARE), home = in2.take(3, SiegeZone.HOME);
        check(first == 2000 && again == 500 && home == 800, "income: take square 2000, retake 500, residential 800");
        int win = in2.win(), win2 = in2.win();
        check(win == 30000 && win2 == 0 && in2.take(4, SiegeZone.HOME) == 0 && in2.hold(8, true, 600) == 0, "income: the capital pays 30000 once and nothing after");
    }

    // ---------------- S1 director ----------------
    static void director() {
        String[] skillName = {"weak", "avg", "strong"};
        double[] skills = {0.6, 1.0, 1.4};
        boolean gaps = true, tanks = true, bounds = true;
        String gapBad = "";
        for (boolean capital : new boolean[]{false, true}) {
            for (int s = 0; s < 3; s++)
                for (int n = 1; n <= 4; n++) {
                    int runs = 200, done = 0;
                    double sum = 0, worst = 0, gapMax = 0, mLo = 9, mHi = 0;
                    int deaths = 0, orders = 0;
                    List<Double> times = new ArrayList<>();
                    for (int k = 0; k < runs; k++) {
                        SiegeSim sim = new SiegeSim(n, skills[s], capital, 1000L * n + 37L * s + k + (capital ? 99991 : 0));
                        if (sim.time >= 0) { done++; sum += sim.time; worst = Math.max(worst, sim.time); times.add(sim.time); }
                        gapMax = Math.max(gapMax, sim.maxGap);
                        mLo = Math.min(mLo, sim.mMin); mHi = Math.max(mHi, sim.mMax);
                        deaths += sim.deaths; orders += sim.orders;
                        if (sim.maxTanks > SiegeDirector.TANK_CAP) tanks = false;
                        if (sim.maxGap > SiegeDirector.MAX_GAP + 0.5) { gaps = false; if (gapBad.isEmpty()) gapBad = sim.maxGap + " s"; }
                        if (sim.mMin < SiegeDirector.M_MIN - 1e-9 || sim.mMax > SiegeDirector.M_MAX + 1e-9) bounds = false;
                    }
                    Collections.sort(times);
                    double mean = done > 0 ? sum / done / 60 : -1, p90 = times.isEmpty() ? -1 : times.get((int) (times.size() * 0.9) - (times.size() * 9 / 10 == times.size() ? 1 : 0)) / 60;
                    System.out.printf("director %-7s %-6s %d players: taken %3d/%d  mean %5.1f min  p90 %5.1f  worst %5.1f  max gap %3.0f s  m %.2f-%.2f  deaths/run %.1f  orders/run %.1f%n",
                            capital ? "capital" : "town", skillName[s], n, done, runs, mean, p90, worst / 60, gapMax, mLo, mHi, deaths / (double) runs, orders / (double) runs);
                    if (s == 1 && n == 2) {
                        double lo = capital ? 30 : 15, hi = capital ? 60 : 35;
                        check(done == runs && mean >= lo && mean <= hi, "director: average pair takes the " + (capital ? "capital" : "town") + " in " + lo + "-" + hi + " min (mean " + String.format("%.1f", mean) + ")");
                    }
                    if (s == 0 && n == 1 && !capital) {
                        int within = 0;
                        for (double t : times) if (t <= 3600) within++;
                        check(within >= runs * 0.9, "director: a weak lone player takes a town within 60 min in >= 90% of runs (" + within + "/" + runs + ")");
                    }
                    if (s == 2 && n == 4) check(orders / (double) runs >= 3, "director: a strong team of 4 still meets the enemy (" + String.format("%.1f", orders / (double) runs) + " orders a run)");
                }
        }
        check(gaps, "director: never idle (no order, no enemy in contact) longer than " + SiegeDirector.MAX_GAP + " s with players in town " + gapBad);
        check(tanks, "director: never more than " + SiegeDirector.TANK_CAP + " tanks alive or on the way");
        check(bounds, "director: difficulty factor stays in " + SiegeDirector.M_MIN + "-" + SiegeDirector.M_MAX);
        // budget formula and the infantry switch
        check(SiegeDirector.garrison(1, false) == 2 && SiegeDirector.garrison(4, false) == 5 && SiegeDirector.garrison(1, true) == 3 && SiegeDirector.garrison(4, true) == 5, "director: garrison town 1+n, capital 2+n, at most 5");
        check(Math.abs(SiegeDirector.budgetFor(1, 1) - 6) < 1e-9 && Math.abs(SiegeDirector.budgetFor(4, 1.5) - 27) < 1e-9, "director: budget (6 + 4(n-1)) x m");
        SiegeDirector d = new SiegeDirector(7);
        SiegeDirectorInput in = new SiegeDirectorInput();
        in.players = 3; in.sectors = 6; in.held = 2; in.frontTarget = 1;
        boolean foot = false, aa = false;
        for (int t = 0; t < 2000; t++) { SiegeOrder o = d.step(in, 5); if (o != null && o.kind == SiegeDirector.INFANTRY) foot = true; if (o != null && o.kind == SiegeDirector.AA_HELI) aa = true; }
        check(!foot && !aa, "director: no infantry before infantry exists, no anti-aircraft helicopter with nobody flying");
        // PL-016 D7 / S8: squads of 4-6, never past 24 soldiers alive for a town
        SiegeDirector df = new SiegeDirector(11);
        SiegeDirectorInput fi = new SiegeDirectorInput();
        fi.players = 4; fi.sectors = 6; fi.held = 2; fi.frontTarget = 1; fi.infantry = true; fi.liveInfantry = 0; fi.liveTanks = SiegeDirector.TANK_CAP;
        int squads = 0; boolean sizes = true;
        for (int t = 0; t < 2000; t++) { SiegeOrder o = df.step(fi, 5); if (o != null && o.kind == SiegeDirector.INFANTRY) { squads++; sizes &= o.count >= SiegeDirector.SQUAD_MIN && o.count <= SiegeDirector.SQUAD_MAX; } }
        check(squads > 0 && sizes, "director: with soldiers available it orders squads of 4-6 (" + squads + " squads)");
        SiegeDirector dc = new SiegeDirector(12);
        fi.liveInfantry = SiegeDirector.INFANTRY_CAP - SiegeDirector.SQUAD_MIN + 1;
        boolean capped = true;
        for (int t = 0; t < 2000; t++) { SiegeOrder o = dc.step(fi, 5); if (o != null && o.kind == SiegeDirector.INFANTRY) capped = false; }
        check(capped, "director: no squad that would take a town past 24 soldiers");
        // jets and bombers only attack vehicles: none while every player is on foot (user 11-06 test)
        SiegeDirector dj = new SiegeDirector(13);
        SiegeDirectorInput ji = new SiegeDirectorInput();
        ji.players = 2; ji.sectors = 6; ji.held = 1; ji.frontTarget = 0; ji.capital = true; ji.liveTanks = SiegeDirector.TANK_CAP;
        boolean fixedOnFoot = false, fixedInCars = false;
        for (int t = 0; t < 3000; t++) { SiegeOrder o = dj.step(ji, 5); if (o != null && (o.kind == SiegeDirector.JET || o.kind == SiegeDirector.BOMBERS)) fixedOnFoot = true; }
        ji.playersInVehicles = true;
        SiegeDirector dv = new SiegeDirector(14);
        for (int t = 0; t < 3000; t++) { SiegeOrder o = dv.step(ji, 5); if (o != null && (o.kind == SiegeDirector.JET || o.kind == SiegeDirector.BOMBERS)) fixedInCars = true; }
        check(!fixedOnFoot && fixedInCars, "director: jets and bombers only when a player in town is in a vehicle");
        // nothing held yet: tanks may go for the players' sector, infantry never (SOLDIER-1 balance run 11-06)
        SiegeDirector dp = new SiegeDirector(15);
        SiegeDirectorInput pi = new SiegeDirectorInput();
        pi.players = 1; pi.sectors = 6; pi.held = 0; pi.frontTarget = -1; pi.playerTarget = 2; pi.infantry = true;
        boolean tankAtPlayers = false, footAtPlayers = false;
        for (int t = 0; t < 3000; t++) { SiegeOrder o = dp.step(pi, 5); if (o == null) continue; if (o.kind == SiegeDirector.TANKS && o.target == 2) tankAtPlayers = true; if (o.kind == SiegeDirector.INFANTRY) footAtPlayers = true; }
        check(tankAtPlayers && !footAtPlayers, "director: with nothing held, tanks go for the players' sector, infantry does not");
        SiegeDirectorInput none = new SiegeDirectorInput();
        none.players = 0; none.sectors = 6;
        SiegeDirector d2 = new SiegeDirector(8);
        boolean quiet = true;
        for (int t = 0; t < 500; t++) quiet &= d2.step(none, 5) == null;
        check(quiet, "director: nothing ordered while no player is in town");
    }

    // ---------------- S3 rules: gate, tally, the town's siege state ----------------
    static void s3() {
        boolean[] none = new boolean[4], three = {false, true, true, true}, two = {false, true, false, true};
        check(SiegeGate.check(true, false, none, 2, false, false) == SiegeGate.NEED_NODE, "gate: a town before its nearest node is taken -> NEED_NODE");
        check(SiegeGate.check(true, false, none, 2, true, false) == SiegeGate.OK, "gate: a town after its nearest node -> OK");
        check(SiegeGate.check(true, false, none, 2, true, true) == SiegeGate.BUSY, "gate: another fight running -> BUSY");
        check(SiegeGate.check(true, true, two, 0, true, false) == SiegeGate.NEED_TOWNS, "gate: the capital with a town still enemy-held -> NEED_TOWNS");
        check(SiegeGate.check(true, true, three, 0, false, false) == SiegeGate.OK, "gate: the capital once every other town is held -> OK (node not needed)");
        check(SiegeGate.check(true, false, three, 1, true, false) == SiegeGate.TAKEN, "gate: a held town is never attacked again -> TAKEN");
        check(SiegeGate.check(false, false, none, 2, true, false) == SiegeGate.OFF, "gate: city_siege off -> OFF");
        check(SiegeGate.nearest(0, 0, new double[]{500, -100, 300}, new double[]{0, 50, 400}) == 1, "gate: nearest node by distance");
        boolean[] built = {true, true, false, true, true, true, false, false}, capf = new boolean[8];
        int[] rad = {120, 150, 170, 150, 130, 140, 120, 120};
        check(SiegeGate.pickMain(new int[]{1, 5}, built, capf, rad) == 1, "main town: the zone's largest built town");
        check(SiegeGate.pickMain(new int[]{2, 6}, built, capf, rad) == -1, "main town: none while no town of the zone is built");
        check(SiegeGate.pickMain(new int[]{1, 3}, built, capf, rad) == 1, "main town: equal size -> the lower slot");
        capf[4] = true;
        check(SiegeGate.pickMain(new int[]{0, 4}, built, capf, rad) == 4, "main town: the capital is its zone's main town");

        // a 3x1 strip town: sectors 0 | 1 | 2 along x, square in the middle
        List<SiegeZone> zs = List.of(new SiegeZone(SiegeZone.HOME, "A", 10, 10, 64), new SiegeZone(SiegeZone.SQUARE, "", 50, 10, 64), new SiegeZone(SiegeZone.HOME, "B", 90, 10, 64));
        Set<Long> cells = new HashSet<>();
        for (int x = 0; x < 100; x++) for (int z = 0; z < 20; z++) cells.add(CityPlan.cell(x, z));
        SiegeSectors sec = SiegeSectors.cut(zs, cells);
        check(SiegeTally.sectorOf(sec, 12.5, 70, 5, 64, false) == 0 && SiegeTally.sectorOf(sec, 12.5, 90, 5, 64, false) == -1, "tally: within 20 of the ground counts, higher does not");
        check(SiegeTally.sectorOf(sec, 12.5, 75, 5, 64, true) == -1 && SiegeTally.sectorOf(sec, 12.5, 70, 5, 64, true) == 0, "tally: a player in an aircraft counts only within 8 of the ground");
        check(SiegeTally.sectorOf(sec, 150, 64, 5, 64, false) == -1, "tally: outside the town counts nowhere");

        SiegeCity c = SiegeCity.of(1, false, sec, 50, 10, 42);
        int[] p0 = {1, 0, 0}, e0 = {0, 0, 0};
        int takes = 0, pay = 0;
        for (int t = 0; t < 70; t++) { c.step(p0, e0, true, true, 1); for (int[] ev : c.events) if (ev[0] == SiegeCity.EV_TAKE) { takes++; pay += ev[2]; } }
        check(takes == 1 && pay == 800 && c.cap[0].holder == SiegeCapture.OURS, "city: one player takes residential A in ~60 s and is paid 800");
        check(c.frontTarget() == 0, "city: the counterattack goes for the sector just taken (it borders enemy ground)");
        int[] seedsSaved = SiegeSeeds.pack(zs);
        check(SiegeSeeds.unpack(seedsSaved).toString().equals(zs.toString()) && SiegeSeeds.unpack(new int[]{9, 0, 0, 0, 0}).isEmpty() && SiegeSeeds.unpack(new int[]{1, 2}).isEmpty(), "seeds: saved seeds read back; a bad save reads empty");
        check(SiegeSeeds.disc(0, 0, 10).size() == 317, "seeds: the town disc of radius 10 has 317 cells");
        SiegeSectors fb = SiegeSectors.cut(SiegeSeeds.fallback(1000, 2000, 120, 64), SiegeSeeds.disc(1000, 2000, 120));
        boolean fbOk = fb.zones.size() == 5 && fb.owner.size() == SiegeSeeds.disc(1000, 2000, 120).size();
        for (int i = 0; i < 5; i++) fbOk &= fb.size[i] > 2000 && flood(fb.owner, CityPlan.cell(fb.zones.get(i).x, fb.zones.get(i).z), i) == fb.size[i];
        check(fbOk, "seeds: without a plan the town still gets square + quarters A-D tiling its disc (" + Arrays.toString(fb.size) + ")");
        int[] packed = c.pack();
        SiegeCity d = SiegeCity.of(1, false, sec, 50, 10, 42);
        check(d.unpack(packed) && Arrays.equals(d.pack(), packed), "city: save round trip is exact");
        check(!d.unpack(new int[]{1, 2, 3}) && !SiegeCity.of(1, false, sec, 50, 10, 42).unpack(Arrays.copyOf(packed, packed.length - 3)), "city: a save that does not fit is refused");
        // everyone leaves: 10 min pause, then one held sector back every 10 min
        int lost = 0;
        for (int t = 0; t < 1199; t++) { c.step(new int[3], e0, false, false, 1); for (int[] ev : c.events) if (ev[0] == SiegeCity.EV_LOST) lost++; }
        check(c.paused() && lost == 0, "city: paused after 10 min away, nothing lost before 20 min");
        c.step(new int[3], e0, false, false, 1);
        check(c.cap[0].holder == SiegeCapture.FOE, "city: after 20 min away the enemy has taken back the held sector");
        // win: hold all three
        SiegeCity w = SiegeCity.of(1, false, sec, 50, 10, 43);
        int win = 0, wins = 0;
        for (int t = 0; t < 400; t++) {
            int[] at = new int[3];
            at[Math.min(2, t / 100)] = 1;
            w.step(at, e0, true, true, 1);
            for (int[] ev : w.events) if (ev[0] == SiegeCity.EV_WIN) { wins++; win += ev[2]; }
        }
        check(wins == 1 && win == 10000 && w.won(), "city: holding every sector wins the town once (10000)");
        w.step(new int[]{0, 0, 0}, new int[]{9, 9, 9}, true, true, 60);
        check(w.events.isEmpty() && w.held() == 3, "city: a won town is the players' for good (no step changes it)");
        // OP test command /campaign siege take: force() raises the same events a real take does
        SiegeCity fz = SiegeCity.of(1, false, sec, 50, 10, 45);
        fz.force(1);
        boolean oneTake = fz.events.size() == 1 && fz.events.get(0)[0] == SiegeCity.EV_TAKE && fz.events.get(0)[2] == 2000 && fz.cap[1].holder == SiegeCapture.OURS;
        fz.force(1);
        boolean again = fz.events.isEmpty();
        fz.force(0);
        fz.force(2);
        boolean last = fz.events.size() == 2 && fz.events.get(1)[0] == SiegeCity.EV_WIN && fz.events.get(1)[2] == 10000 && fz.won();
        check(oneTake && again && last, "city: force() takes a sector with its reward, ignores a held one, and the last one wins the town");
        // the garrison when a siege begins (user 11-06 test: no enemies were seen)
        SiegeCity gc = SiegeCity.of(1, false, sec, 50, 10, 46);
        int[][] g1 = gc.garrisonSquads(1), g3 = gc.garrisonSquads(3), g9 = gc.garrisonSquads(9);
        check(g1.length == 1 && g1[0][0] == 1 && g1[0][1] == SiegeDirector.SQUAD_MIN && g3.length == 3 && g9.length == 3, "city: the garrison is one squad of 4 per player in town, the square first, at most one per sector");
        check(SiegeCity.busiest(new int[]{0, 2, 1}) == 1 && SiegeCity.busiest(new int[]{0, 0, 0}) == -1, "city: with nothing held, counterattacks go to the sector with the most players");
        // drift order: square last
        SiegeCity q = SiegeCity.of(1, false, sec, 50, 10, 44);
        for (SiegeCapture k : q.cap) { k.v = 1; k.holder = SiegeCapture.OURS; }
        q.cap[2].v = -1; q.cap[2].holder = SiegeCapture.FOE;
        check(q.farthestHeld() == 0, "city: drift takes back a residential sector before the square");
        q.cap[0].v = -1; q.cap[0].holder = SiegeCapture.FOE;
        check(q.farthestHeld() == 1, "city: the square is taken back last");
    }
}
