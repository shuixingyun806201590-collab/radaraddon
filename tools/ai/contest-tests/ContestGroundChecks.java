import com.yourname.radaraddon.campaign.contest.ContestGroundPlan;
import com.yourname.radaraddon.campaign.contest.ContestGroundState;

/**
 * CZ-G offline checks of the stronghold ground counterattack rules (ContestGroundPlan / ContestGroundState, the production classes).
 * Prints one line per check ("OK name" / "FAIL name: detail"); exit code 1 when any fails. Run by tools/ai/test_contest_ground.py.
 */
public final class ContestGroundChecks {
    private static int fails, oks;

    private static void check(String name, boolean ok, String detail) {
        if (ok) {
            oks++;
            System.out.println("OK   " + name);
        } else {
            fails++;
            System.out.println("FAIL " + name + ": " + detail);
        }
    }

    /** A straight road of n 1-m samples from (x0, 0) along +x, or the same samples in reverse order. */
    private static int[][] road(int x0, int n, boolean reversed) {
        int[] x = new int[n], z = new int[n];
        for (int i = 0; i < n; i++) {
            x[reversed ? n - 1 - i : i] = x0 + i;
            z[i] = 0;
        }
        return new int[][] {x, z};
    }

    public static void main(String[] args) {
        // ---- caps per wave
        int[] tanks = new int[7], squads = new int[7];
        for (int w = 0; w <= 6; w++) {
            tanks[w] = ContestGroundPlan.tankCap(w, 0);
            squads[w] = ContestGroundPlan.squadCap(w);
        }
        check("caps_tanks", tanks[1] == 1 && tanks[2] == 2 && tanks[3] == 2 && tanks[4] == 3 && tanks[5] == 3, java.util.Arrays.toString(tanks));
        check("caps_squads", squads[1] == 1 && squads[2] == 1 && squads[3] == 2 && squads[4] == 2 && squads[5] == 3, java.util.Arrays.toString(squads));
        check("caps_clamped", tanks[0] == 1 && tanks[6] == 3 && squads[0] == 1 && squads[6] == 3, "wave 0 / 6 not clamped");
        check("caps_failed_side", ContestGroundPlan.tankCap(2, 1) == 3 && ContestGroundPlan.tankCap(2, 3) == 3, "a failed side mission adds one tank: " + ContestGroundPlan.tankCap(2, 1));

        // ---- cooldowns (ticks)
        long c1 = ContestGroundPlan.tankCooldown(1, false), c5 = ContestGroundPlan.tankCooldown(5, false), c9 = ContestGroundPlan.tankCooldown(9, false);
        check("cooldown_tank_wave1", c1 == 180 * 20, "wave 1: " + c1);
        check("cooldown_tank_steps", c5 == 120 * 20 && c9 == c5, "wave 5 / 9: " + c5 + " / " + c9);
        check("cooldown_tank_floor", ContestGroundPlan.TANK_CD - ContestGroundPlan.CD_STEP * (ContestGroundPlan.TANKS.length - 1) >= ContestGroundPlan.TANK_CD_MIN
                || c5 == ContestGroundPlan.TANK_CD_MIN * 20, "floor");
        check("cooldown_fast", ContestGroundPlan.tankCooldown(1, true) == 45 * 20 && ContestGroundPlan.squadCooldown(true) == 22 * 20,
                ContestGroundPlan.tankCooldown(1, true) + " / " + ContestGroundPlan.squadCooldown(true));
        check("cooldown_squad", ContestGroundPlan.squadCooldown(false) == 90 * 20, "" + ContestGroundPlan.squadCooldown(false));

        // ---- keys: no clash with node ids 0..15, the site's aircraft -(1000+s), the town defenders -(2000+t) / their keys, town slots 0..15
        boolean groups = true, keys = true, soldiers = true;
        String why = "";
        for (int s = 0; s < 2000; s++) {
            int g = ContestGroundPlan.group(s), k = ContestGroundPlan.key(s), q = ContestGroundPlan.soldierKey(s);
            if (!ContestGroundPlan.contestGroup(g) || ContestGroundPlan.siteOf(g) != s || g > -1000 || g == -(1000 + s) || (g <= -2000 && g > -2016)) {
                groups = false;
                why = "group " + s + " -> " + g;
            }
            if (!ContestGroundPlan.contestKey(k) || k >= -(100 + 15 * 64 + 63) || k >= 0) {
                keys = false;
                why = "key " + s + " -> " + k;
            }
            if (!ContestGroundPlan.isSoldierKey(q) || ContestGroundPlan.siteOfSoldier(q) != s || q < 16) {
                soldiers = false;
                why = "soldier key " + s + " -> " + q;
            }
        }
        for (int t = 0; t < 16; t++) if (ContestGroundPlan.isSoldierKey(t) || ContestGroundPlan.contestGroup(-(2000 + t)) || ContestGroundPlan.contestGroup(-(1000 + t))) {
            groups = false;
            why = "town / site group " + t + " read as a counterattack";
        }
        check("keys_groups", groups, why);
        check("keys_platoons", keys, why);
        check("keys_soldiers", soldiers, why);

        // ---- roads: orientation, distance along, tank spot, squad spots
        int[][] fwd = road(0, 1001, false), rev = road(0, 1001, true);
        check("road_orientation", ContestGroundPlan.fromStart(fwd[0], fwd[1], 1001, 0, 0) && !ContestGroundPlan.fromStart(rev[0], rev[1], 1001, 0, 0), "from-start");
        double[] a = ContestGroundPlan.along(rev[0], rev[1], 1001, false);
        int i700 = ContestGroundPlan.at(a, 700);
        check("road_along_reversed", rev[0][i700] == 700, "x " + rev[0][i700]);
        double[] none = new double[0];
        int t1 = ContestGroundPlan.tankSpot(fwd[0], fwd[1], 1001, 0, 0, none, none, 0), t2 = ContestGroundPlan.tankSpot(rev[0], rev[1], 1001, 0, 0, none, none, 0);
        check("tank_spot_700", t1 >= 0 && fwd[0][t1] == 700 && t2 >= 0 && rev[0][t2] == 700, "x " + (t1 < 0 ? -1 : fwd[0][t1]) + " / " + (t2 < 0 ? -1 : rev[0][t2]));
        int t3 = ContestGroundPlan.tankSpot(fwd[0], fwd[1], 1001, 0, 0, new double[] {700}, new double[] {0}, 1);
        check("tank_spot_player_gap", t3 >= 0 && Math.abs(fwd[0][t3] - 700) >= ContestGroundPlan.TANK_PLAYER_GAP && fwd[0][t3] > 700, "x " + (t3 < 0 ? -1 : fwd[0][t3]));
        int[][] mid = road(0, 501, false);
        int t4 = ContestGroundPlan.tankSpot(mid[0], mid[1], 501, 0, 0, none, none, 0);
        check("tank_spot_short_road", t4 >= 0 && mid[0][t4] == 500, "x " + (t4 < 0 ? -1 : mid[0][t4]));
        int[][] tiny = road(0, 151, false);
        check("tank_spot_too_short", ContestGroundPlan.tankSpot(tiny[0], tiny[1], 151, 0, 0, none, none, 0) < 0, "a 150 m road gave a spot");
        int t5 = ContestGroundPlan.tankSpot(fwd[0], fwd[1], 1001, 0, 0, new double[] {200, 450, 700, 950}, new double[] {0, 0, 0, 0}, 4);
        check("tank_spot_players_everywhere", t5 < 0, "x " + (t5 < 0 ? -1 : fwd[0][t5]));
        int t6 = ContestGroundPlan.tankSpot(mid[0], mid[1], 501, 0, 0, new double[] {500}, new double[] {0}, 1);
        check("tank_spot_backs_in", t6 >= 0 && mid[0][t6] <= 250 && mid[0][t6] >= ContestGroundPlan.TANK_ROAD_MIN, "x " + (t6 < 0 ? -1 : mid[0][t6]));
        int[] q = ContestGroundPlan.squadSpots(rev[0], rev[1], 1001, 0, 0);
        boolean order = q.length > 2;
        for (int k = 1; k < q.length; k++) if (rev[0][q[k]] >= rev[0][q[k - 1]]) order = false;
        check("squad_spots_far_to_near", order && rev[0][q[0]] == 260 && rev[0][q[q.length - 1]] == 60, q.length == 0 ? "none" : rev[0][q[0]] + " .. " + rev[0][q[q.length - 1]]);
        int[][] short100 = road(0, 101, false), short50 = road(0, 51, false);
        int[] q2 = ContestGroundPlan.squadSpots(short100[0], short100[1], 101, 0, 0);
        check("squad_spots_short_road", q2.length > 0 && short100[0][q2[0]] == 100 && ContestGroundPlan.squadSpots(short50[0], short50[1], 51, 0, 0).length == 0,
                q2.length == 0 ? "none" : "starts at " + short100[0][q2[0]]);

        // ---- platoon goal
        double[] g0 = ContestGroundPlan.goal(0, 0, none, none, 0, 50, 60, Double.NaN, Double.NaN);
        check("goal_centre", g0[0] == 50 && g0[1] == 60 && g0[2] < 0, java.util.Arrays.toString(g0));
        double[] g1 = ContestGroundPlan.goal(0, 0, new double[] {100, 30}, new double[] {0, 0}, 2, 50, 60, Double.NaN, Double.NaN);
        check("goal_nearest_player", g1[0] == 30 && g1[2] == 1, java.util.Arrays.toString(g1));
        double[] g2 = ContestGroundPlan.goal(0, 0, new double[] {35}, new double[] {0}, 1, 50, 60, 30, 0);
        check("goal_keeps_near_old", g2[0] == 30 && g2[1] == 0, java.util.Arrays.toString(g2));
        double[] g3 = ContestGroundPlan.goal(0, 0, new double[] {50}, new double[] {0}, 1, 50, 60, 30, 0);
        check("goal_retargets", g3[0] == 50 && g3[1] == 0, java.util.Arrays.toString(g3));

        // ---- road turn
        check("pick_road", ContestGroundPlan.pickRoad(0, 1, 0) == -1 && ContestGroundPlan.pickRoad(3, 1, 0) != ContestGroundPlan.pickRoad(3, 1, 1)
                && ContestGroundPlan.pickRoad(1, 4, 9) == 0, "no turn through the roads");

        // ---- state
        ContestGroundState st = new ContestGroundState();
        st.tankCooldowns.add(100L);
        st.tankCooldowns.add(300L);
        boolean run = ContestGroundState.running(st.tankCooldowns, 200) == 1 && st.tankCooldowns.size() == 1;
        st.squads.add(7);
        st.lastTanks = 2;
        st.squadCooldowns.add(999L);
        st.newWave(3);
        check("state_running", run, "expired cooldown kept");
        check("state_new_wave", st.wave == 3 && st.squads.isEmpty() && st.lastTanks == -1 && st.tankCooldowns.isEmpty() && st.squadCooldowns.isEmpty(),
                "squads " + st.squads + " lastTanks " + st.lastTanks);

        System.out.println("ContestGroundChecks: " + oks + " ok, " + fails + " failed");
        System.exit(fails == 0 ? 0 : 1);
    }
}
