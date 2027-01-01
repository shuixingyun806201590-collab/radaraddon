import com.yourname.radaraddon.campaign.CampaignStrikeRaster;
import com.yourname.radaraddon.campaign.city.CityParams;
import com.yourname.radaraddon.campaign.city.CityPlan;
import com.yourname.radaraddon.campaign.city.CityPlanner;
import com.yourname.radaraddon.campaign.city.CityTerrain;
import com.yourname.radaraddon.campaign.siege.SiegeSeeds;
import com.yourname.radaraddon.campaign.siege.SiegeZone;
import com.yourname.radaraddon.company.CompanyContract;
import com.yourname.radaraddon.company.CompanyOffer;
import com.yourname.radaraddon.company.CompanyOps;
import com.yourname.radaraddon.company.CompanySnapshot;
import com.yourname.radaraddon.company.strike.*;
import com.yourname.radaraddon.network.CompanyHallActionPacket;
import com.yourname.radaraddon.network.CompanyHallSyncPacket;
import com.yourname.radaraddon.network.RadarAddonNetwork;
import com.yourname.radaraddon.world.LoadedBlocks;
import com.yourname.radaraddon.gps.GpsObservedSampler;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.Level;
import net.minecraftforge.network.NetworkEvent;

import javax.imageio.ImageIO;
import java.awt.Color;
import java.awt.Font;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.io.DataInputStream;
import java.io.File;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.*;

/** STRIKE-1 offline checks against the real production classes (see tools/ai/test_strike1_bomb_contract.py). */
public final class StrikeChecks {

    static int pass, fail;
    static final List<String> FAILS = new ArrayList<>();

    static void check(boolean ok, String name) {
        if (ok) pass++;
        else {
            fail++;
            FAILS.add(name);
            System.out.println("FAIL " + name);
        }
    }

    public static void main(String[] args) throws Exception {
        Path repo = Path.of(args[0]);
        Path root = Path.of(args[1]);
        Path previews = args.length > 2 ? Path.of(args[2]) : null;
        picker();
        facilities();
        flakMood();
        scoring();
        ledger();
        claims();
        photo();
        collector();
        codecs();
        packet();
        protocol(root);
        realTown(repo, previews);
        System.out.println("STRIKE-1 checks: " + pass + " passed, " + fail + " failed");
        if (fail > 0) {
            for (String f : FAILS) System.out.println("  - " + f);
            System.exit(1);
        }
    }

    // ------------------------------------------------------------------ helpers

    static StrikeTarget square(double half) {
        int h = (int) half;
        return new StrikeTarget(3, "Testburg", "广场", "B-7", 0, 0, 160, new int[]{-h, h, h, -h}, new int[]{-h, -h, h, h},
                -80, -80, 160, StrikeConfig.RECORD_RADIUS, 4242L);
    }

    static List<StrikeHit> hits(double[][] xz, double power) {
        List<StrikeHit> out = new ArrayList<>();
        for (double[] p : xz) out.add(new StrikeHit(p[0], p[1], power, 0));
        return out;
    }

    static StrikeResult eval(StrikeTarget t, List<StrikeHit> hs, boolean timedOut) {
        double del = 0, cred = 0;
        for (StrikeHit h : hs) {
            del += h.power;
            cred += h.power * StrikeScoring.credit(t, h.x, h.z);
        }
        return StrikeScoring.evaluate(t, del, cred, hs, timedOut);
    }

    static boolean near(double a, double b, double eps) {
        return Math.abs(a - b) <= eps;
    }

    // ------------------------------------------------------------------ 1 picker

    static void picker() {
        int[][] cities = {{0, 0, 120}, {5000, -3000, 200}, {-800, 900, 90}, {10, 10, 60}};
        boolean allIn = true, sidesOk = true, centerIn = true;
        int checked = 0;
        for (int[] c : cities) {
            for (long seed = 1; seed <= 150; seed++) {
                int r = c[2];
                // test zones: square + four quarters at 0.55 r, plus one awkward zone right at the rim
                int q = (int) (r * 0.55);
                int[] zx = {c[0], c[0] - q, c[0] + q, c[0] - q, c[0] + q, c[0] + (int) (r * 0.97)};
                int[] zz = {c[1], c[1] - q, c[1] - q, c[1] + q, c[1] + q, c[1]};
                String[] names = {"广场", "A区", "B区", "C区", "D区", "外缘"};
                String[] tags = {"", "A", "B", "C", "D", ""};
                StrikeTarget t = StrikeTargetPicker.pick(7, "X", c[0], c[1], r, zx, zz, names, tags, seed);
                double lim = r * StrikeConfig.BOX_IN_CITY + 0.5;
                for (int i = 0; i < t.verts(); i++) {
                    if (Math.hypot(t.px[i] - c[0], t.pz[i] - c[1]) > lim) allIn = false;
                    if (r >= 120) {
                        int j = (i + 1) % t.verts();
                        double e = Math.hypot(t.px[j] - t.px[i], t.pz[j] - t.pz[i]);
                        if (e < 2 * StrikeConfig.BOX_HALF_MIN - 9 || e > 2 * StrikeConfig.BOX_HALF_MAX + 9) sidesOk = false;
                    }
                }
                if (!t.contains(t.cx, t.cz)) centerIn = false;
                if (t.frameSize != StrikeConfig.PHOTO_PX || Math.abs(t.frameX0 + t.frameSize / 2.0 - t.cx) > 1.5) centerIn = false;
                checked++;
            }
        }
        check(checked == 600, "picker_ran_600");
        check(allIn, "picker_box_inside_city_disc_0.85r");
        check(sidesOk, "picker_sides_40_to_64");
        check(centerIn, "picker_center_inside_and_frame_centred");
        StrikeTarget a = StrikeTargetPicker.pick(2, "X", 0, 0, 150, new int[]{0, 40}, new int[]{0, 40}, null, null, 99L);
        StrikeTarget b = StrikeTargetPicker.pick(2, "X", 0, 0, 150, new int[]{0, 40}, new int[]{0, 40}, null, null, 99L);
        check(Arrays.equals(a.px, b.px) && Arrays.equals(a.pz, b.pz) && a.code.equals(b.code), "picker_deterministic");
        StrikeTarget none = StrikeTargetPicker.pick(4, "X", 100, 100, 120, null, null, null, null, 5L);
        check(Math.hypot(none.cx - 100, none.cz - 100) < 8, "picker_no_zones_uses_city_centre");
        check(near(a.area(), a.equivRadius() * a.equivRadius() * Math.PI, 1e-6), "target_equiv_radius_matches_area");
    }

    static void facilities() {
        String[][] cases = {
                {"广场", "通信枢纽"}, {"市中心", "通信枢纽"}, {"机场", "航空燃料库"},
                {"火车站", "弹药中转站"}, {"港口", "港口油库"},
                {"居民区 A", "前线雷达阵地"}, {"居民区 B", "防空指挥所"},
                {"居民区 C", "军需仓库"}, {"居民区 D", "车辆维修站"},
                {"居民区B", "防空指挥所"}, {"装甲整备厂", "装甲整备厂"}};
        for (String[] pair : cases) {
            var t = StrikeTargetPicker.pick(5, "X", 0, 0, 200, new int[]{0}, new int[]{0},
                    new String[]{pair[0]}, null, 42);
            var saved = StrikeTarget.load(t.save());
            var synced = StrikeTarget.read(new FriendlyByteBuf(nbtRoundTripBuf(t::write)));
            check(t.facility().equals(pair[1]) && t.label().equals("X · " + pair[1])
                    && saved != null && saved.sector.equals(pair[0]) && synced.sector.equals(pair[0])
                    && saved.label().equals(t.label()) && synced.label().equals(t.label()), "ops_facility_" + pair[0]);
        }
    }

    // ------------------------------------------------------------------ 2 scoring

    static void flakMood() {
        double[] sol = {30, 120, -40, 55, 9};
        double[] same = com.yourname.radaraddon.campaign.CampaignStrikeFlak.scatter(sol, 0.0, 0.5, 0.5, 0.5);
        check(Arrays.equals(same, sol) && same != sol, "flak_mood_accurate_share_keeps_aim");
        boolean inBand = true, untouched = true, fuze = true;
        Random rr = new Random(11);
        for (int i = 0; i < 2000; i++) {
            double[] s = com.yourname.radaraddon.campaign.CampaignStrikeFlak.scatter(sol, 0.05 + rr.nextDouble() * 0.95, rr.nextDouble(), rr.nextDouble(), rr.nextDouble());
            double off = Math.sqrt(Math.pow(s[0] - sol[0], 2) + Math.pow(s[1] - sol[1], 2) + Math.pow(s[2] - sol[2], 2));
            if (off < com.yourname.radaraddon.campaign.CampaignStrikeFlak.SPREAD_MIN - 1e-6 || off > com.yourname.radaraddon.campaign.CampaignStrikeFlak.SPREAD_MAX + 1e-6) inBand = false;
            if (s[1] - sol[1] < -0.36 * off) untouched = false;   // never thrown steeply down
            if (s[3] != sol[3] || s[4] != sol[4]) fuze = false;
        }
        check(inBand, "flak_mood_offset_18_to_45");
        check(untouched, "flak_mood_not_thrown_down");
        check(fuze && sol[0] == 30 && sol[1] == 120, "flak_mood_keeps_fuze_and_input");
        int accurate = 0;
        for (int i = 0; i < 10000; i++) {
            double[] s = com.yourname.radaraddon.campaign.CampaignStrikeFlak.scatter(sol, rr.nextDouble(), rr.nextDouble(), rr.nextDouble(), rr.nextDouble());
            if (s[0] == sol[0] && s[1] == sol[1] && s[2] == sol[2]) accurate++;
        }
        check(accurate > 250 && accurate < 600, "flak_mood_about_4pct_true (" + accurate + "/10000)");
        // which towns fire and how (the rule CampaignCityFlak.refresh applies)
        var F = new Object() { int m(boolean sieges, String why, boolean strike, boolean taken, boolean besieged, boolean guns, boolean near) {
            return com.yourname.radaraddon.campaign.CampaignStrikeFlak.mode(sieges, why, strike, taken, besieged, guns, near); } };
        int OFF = com.yourname.radaraddon.campaign.CampaignStrikeFlak.OFF, TRUE = com.yourname.radaraddon.campaign.CampaignStrikeFlak.TRUE_AIM,
                MOOD = com.yourname.radaraddon.campaign.CampaignStrikeFlak.MOOD;
        check(F.m(false, "布景城镇", true, false, false, true, true) == MOOD, "flak_mood_scenery_town_fires_when_bombed_even_siege_off");
        check(F.m(true, null, true, false, false, true, true) == MOOD, "flak_mood_provoked_or_capital_stays_inaccurate_during_contract");
        check(F.m(true, null, true, false, true, true, true) == TRUE, "flak_mood_siege_keeps_true_aim");
        check(F.m(true, null, false, false, false, true, true) == TRUE && F.m(false, null, false, false, false, true, true) == OFF, "flak_mood_old_rules_unchanged");
        check(F.m(true, "布景城镇", true, true, false, true, true) == OFF && F.m(true, "x", true, false, false, false, true) == OFF
                && F.m(true, "x", true, false, false, true, false) == OFF, "flak_mood_needs_untaken_guns_and_player");
        // user 11-10: true aim below 400 above the town by day, below 300 by night
        check(!com.yourname.radaraddon.campaign.CampaignStrikeFlak.scatterAt(399, false) && com.yourname.radaraddon.campaign.CampaignStrikeFlak.scatterAt(400, false)
                && com.yourname.radaraddon.campaign.CampaignStrikeFlak.scatterAt(350, true) && !com.yourname.radaraddon.campaign.CampaignStrikeFlak.scatterAt(299, true)
                && !com.yourname.radaraddon.campaign.CampaignStrikeFlak.scatterAt(350, false), "flak_mood_true_aim_below_400_day_300_night");
        com.yourname.radaraddon.campaign.CampaignStrikeFlak.setTowns(Set.of(4, 7));
        check(com.yourname.radaraddon.campaign.CampaignStrikeFlak.target(7) && !com.yourname.radaraddon.campaign.CampaignStrikeFlak.target(5)
                && com.yourname.radaraddon.campaign.CampaignStrikeFlak.any(), "flak_mood_town_set");
        com.yourname.radaraddon.campaign.CampaignStrikeFlak.clear();
        check(!com.yourname.radaraddon.campaign.CampaignStrikeFlak.any(), "flak_mood_cleared");
    }

    static void scoring() {
        check(StrikeConfig.BONUS == 3000 && StrikeConfig.PENALTY_FAIL == 0 && StrikeConfig.PENALTY_TIMEOUT == 0, "values_no_fines");
        check(StrikeScoring.reward(StrikeGrade.S, 1) == 4500 && StrikeScoring.reward(StrikeGrade.A, 1) == 3000 && StrikeScoring.reward(StrikeGrade.B, 1) == 1500
                && StrikeScoring.reward(StrikeGrade.A, 0.5) == 1500 && StrikeScoring.reward(StrikeGrade.FAIL, 1) == 0, "values_reward_table");
        check(StrikeScoring.rewardLine().contains("S4500") && StrikeScoring.rewardLine().contains("A3000") && StrikeScoring.rewardLine().contains("B1500")
                && StrikeScoring.penaltyLine().contains("奖励为零") && StrikeScoring.penaltyLine().contains("声望减一"), "values_radio_lines_match_reward");
        StrikeTarget t = square(24);
        double[][] inside = {{-10, -10}, {10, -10}, {-10, 10}, {10, 10}, {0, 0}, {5, -5}, {-5, 5}, {0, 8}};
        StrikeResult s = eval(t, hits(inside, 32), false);
        check(s.grade == StrikeGrade.S && s.payout == (int) Math.round(StrikeConfig.BONUS * StrikeConfig.MULT_S) && s.rep == StrikeConfig.REP_S,
                "score_all_inside_is_S_paid " + s.grade + " " + s.payout);
        check(near(s.hitRatio, 1, 1e-9) && near(s.delivered, 256, 1e-9), "score_all_inside_ratio_1_yield_256");

        double[][] far = new double[8][];
        for (int i = 0; i < 8; i++) far[i] = new double[]{100 + i, 60};
        StrikeResult f = eval(t, hits(far, 32), false);
        check(f.grade == StrikeGrade.FAIL && f.payout == -StrikeConfig.PENALTY_FAIL && f.rep == StrikeConfig.REP_FAIL, "score_all_far_is_FAIL_penalty");

        double[][] half = {{0, 0}, {3, 3}, {-3, 3}, {3, -3}, {120, 0}, {121, 0}, {122, 0}, {123, 0}};
        StrikeResult h = eval(t, hits(half, 32), false);
        check(near(h.hitRatio, 0.5, 1e-9) && h.grade != StrikeGrade.FAIL, "score_half_inside_boundary_not_fail " + h.grade);
        check(h.payout > 0 && h.payout < s.payout, "score_half_inside_pays_less");

        double[][] three = {{0, 0}, {3, 3}, {-3, 3}, {120, 0}, {121, 0}, {122, 0}, {123, 0}, {124, 0}};
        check(eval(t, hits(three, 32), false).grade == StrikeGrade.FAIL, "score_3_of_8_inside_is_FAIL");

        check(near(StrikeScoring.credit(t, 26.5, 0), 0.5, 1e-9), "score_near_band_half_credit");
        check(near(StrikeScoring.credit(t, 24 + StrikeConfig.NEAR_BAND + 2, 0), 0, 1e-9), "score_beyond_band_zero");
        check(near(StrikeScoring.credit(t, 23.5, 23.5), 1, 1e-9), "score_corner_inside_full");

        StrikeResult to = StrikeScoring.evaluate(t, 0, 0, List.of(), true);
        check(to.grade == StrikeGrade.TIMEOUT && to.payout == -StrikeConfig.PENALTY_TIMEOUT && to.rep == StrikeConfig.REP_TIMEOUT,
                "score_timeout_nothing_dropped_penalty");
        double[][] four = {{0, 0}, {2, 2}, {-2, -2}, {1, -1}};
        StrikeResult part = eval(t, hits(four, 32), true);
        check(part.grade == StrikeGrade.TIMEOUT && near(part.yieldFactor, 0.5, 1e-9)
                        && part.payout == 0 && part.rep == -1,
                "score_timeout_half_yield_no_payment " + part.payout);
        // CEP: power-weighted median distance
        List<StrikeHit> cepHits = List.of(new StrikeHit(10, 0, 10, 0), new StrikeHit(20, 0, 10, 0), new StrikeHit(30, 0, 40, 0));
        check(near(StrikeScoring.cep(t, cepHits), 30, 1e-9), "score_cep_power_weighted_median");
        double r = t.equivRadius();
        check(near(StrikeScoring.cepScore(t, 0.5 * r), 1, 1e-9) && near(StrikeScoring.cepScore(t, 2 * r), 0, 1e-9), "score_cep_score_bounds");
    }

    // ------------------------------------------------------------------ 3 ledger (yield trigger, deadline, filters)

    static void ledger() {
        StrikeTarget t = square(24);
        UUID boss = UUID.randomUUID();
        StrikeContractData d = StrikeContractData.start(t, 1000, boss);
        check(d.deadlineTick == 1000 + StrikeConfig.DURATION_TICKS && StrikeConfig.DURATION_TICKS == 144000, "ledger_deadline_2h_ticks");
        for (int i = 0; i < 6; i++) d.record(i, 0, 32, 1100 + i);
        d.record(0, 1, 31, 1110);   // 223
        check(near(d.delivered, 223, 1e-9) && d.reachedTick < 0 && !d.due(5000), "ledger_223_not_reached");
        d.record(0, 2, 1, 1111);    // 224
        check(d.reachedTick == 1111, "ledger_224_reaches");
        check(!d.due(1111 + StrikeConfig.SETTLE_GRACE_TICKS - 1), "ledger_grace_not_due_yet");
        check(d.record(1, 1, 32, 1200), "ledger_bomb_during_grace_counts");
        check(d.due(1111 + StrikeConfig.SETTLE_GRACE_TICKS), "ledger_due_after_grace");
        StrikeResult res = d.settle(1111 + StrikeConfig.SETTLE_GRACE_TICKS, false);
        check(d.settled && res.grade == StrikeGrade.S && d.debt == 0, "ledger_settle_S");
        check(!d.record(0, 0, 32, 1400), "ledger_after_settle_ignored");

        StrikeContractData e = StrikeContractData.start(t, 0, boss);
        check(!e.record(300, 0, 32, 10), "ledger_beyond_record_radius_ignored");
        check(!e.record(0, 0, 0, 10) && !e.record(0, 0, Double.NaN, 10) && !e.record(Double.POSITIVE_INFINITY, 0, 32, 10), "ledger_bad_values_ignored");
        check(e.record(0, 0, 32, StrikeConfig.DURATION_TICKS) && !e.record(0, 0, 32, StrikeConfig.DURATION_TICKS + 1), "ledger_deadline_closes");
        check(e.due(StrikeConfig.DURATION_TICKS), "ledger_due_at_deadline");
        StrikeResult er = e.settle(StrikeConfig.DURATION_TICKS, false);
        check(er.grade == StrikeGrade.TIMEOUT && er.payout == 0 && er.yieldFactor < 0.2, "ledger_deadline_partial_settles");
        StrikeContractData empty = StrikeContractData.start(t, 0, boss);
        StrikeResult ab = empty.settle(50, true);
        check(ab.grade == StrikeGrade.TIMEOUT && empty.debt == StrikeConfig.PENALTY_TIMEOUT, "ledger_abandon_counts_as_timeout_without_debt");
        // world-side filters and attribution
        check(StrikeRules.admit(true, true), "ledger_overworld_bomb_admitted");
        check(!StrikeRules.admit(false, true), "ledger_other_dimension_rejected");
        check(!StrikeRules.admit(true, false) == StrikeConfig.BOMBS_ONLY, "ledger_non_bomb_rejected");
        UUID other = UUID.randomUUID();
        check(other.equals(StrikeRules.attribute(other, boss, 10)), "ledger_known_owner_kept");
        check(StrikeConfig.FALLBACK_REACH == 512 && boss.equals(StrikeRules.attribute(null, boss, 500)), "ledger_fallback_reach_512 (user 11-09)");
        check(boss.equals(StrikeRules.attribute(null, boss, StrikeConfig.FALLBACK_REACH)), "ledger_unknown_owner_acceptor_near");
        check(StrikeRules.attribute(null, boss, StrikeConfig.FALLBACK_REACH + 1) == null
                && StrikeRules.attribute(null, boss, Double.POSITIVE_INFINITY) == null && StrikeRules.attribute(null, null, 0) == null,
                "ledger_unknown_owner_acceptor_far_or_offline");
        check(!StrikeRules.creditable(d, UUID.randomUUID(), false), "ledger_non_member_rejected");
        check(StrikeRules.creditable(d, UUID.randomUUID(), true) == StrikeConfig.COUNT_COMPANY_MEMBERS, "ledger_member_counts_per_config");
        check(StrikeRules.creditable(d, boss, true), "ledger_acceptor_counts");
        check(d.hits.size() <= StrikeConfig.MAX_HITS, "ledger_hit_table_bounded");
        StrikeContractData many = StrikeContractData.start(t, 0, boss);
        for (int i = 0; i < StrikeConfig.MAX_HITS + 40; i++) many.record(0, 0, 0.5, 1);
        check(many.hits.size() == StrikeConfig.MAX_HITS && many.hitCount == StrikeConfig.MAX_HITS + 40, "ledger_overflow_keeps_totals");
    }

    // ------------------------------------------------------------------ 4 claims

    static CompanyContract bombContract(StrikeContractData d) {
        CompanyContract c = new CompanyContract(UUID.randomUUID(), CompanyContract.Kind.BOMB, 0, 0, 3, 0, "", 0, 48, 256,
                1L, 2L, "", "", "Testburg", true, false, false, false, 0, 0);
        c.strike = d;
        return c;
    }

    static void claims() {
        StrikeTarget t = square(24);
        StrikeContractData good = StrikeContractData.start(t, 0, null);
        for (int i = 0; i < 8; i++) good.record(i, 0, 32, 10);
        good.settle(500, false);
        StrikeClaim c1 = good.claim(0, 24);
        check(c1.finished && c1.take == 0 && c1.give == (StrikeConfig.OBEY_DAILY_CAP ? 24 : good.result.payout), "claim_positive_daily_cap_per_config");
        check(!StrikeConfig.OBEY_DAILY_CAP && c1.give == 4500, "claim_s_grade_4500_not_capped (user 11-09 ~3000)");
        StrikeClaim c2 = good.claim(0, 999);
        check(c2.give == good.result.payout, "claim_positive_full_with_room");

        StrikeContractData bad = StrikeContractData.start(t, 0, null);
        for (int i = 0; i < 8; i++) bad.record(150, 0, 32, 10);
        bad.settle(500, false);
        check(bad.debt == 0 && bad.result.payout == 0 && bad.result.rep == -1, "claim_fail_no_debt");
        StrikeClaim p1 = bad.claim(10, 0);
        check(p1.finished && p1.take == 0 && p1.debtLeft == 0, "claim_no_debit");
        bad.debt = 1500;
        StrikeClaim p2 = bad.claim(3000, 0);
        check(p2.finished && p2.take == 0 && p2.debtLeft == 0, "claim_old_debt_cleared");
        StrikeContractData open = StrikeContractData.start(t, 0, null);
        check(!open.claim(100, 100).finished, "claim_unsettled_not_finished");

        List<CompanyContract> list = new ArrayList<>();
        StrikeContractData owe = StrikeContractData.start(t, 0, null);
        owe.settle(10, true);
        CompanyContract oc = bombContract(owe);
        oc.completed = true;
        list.add(oc);
        CompanyOffer cargo = new CompanyOffer(UUID.randomUUID(), CompanyContract.Kind.CARGO, 1, 2, 2, 0, "x", 1, 10, 1, 0, "a", "b", "b", false);
        owe.debt = 2000;
        check(StrikeRules.debt(list) == 0, "claim_old_debt_forgiven");
        check(StrikeRules.acceptCheck(list, cargo) == null, "claim_old_debt_does_not_block_new_contracts");
        oc.claimed = true;
        check(StrikeRules.acceptCheck(list, cargo) == null, "claim_paid_unblocks");
        CompanyOffer bomb = new CompanyOffer(UUID.randomUUID(), CompanyContract.Kind.BOMB, 0, 0, 3, 0, "", 0, 48, 256, 7200, "", "", "T", true);
        bomb.strike = t;
        List<CompanyContract> act = new ArrayList<>();
        act.add(bombContract(StrikeContractData.start(t, 0, null)));
        check(StrikeRules.acceptCheck(act, bomb) != null, "claim_max_active_strikes");
        check(StrikeRules.acceptCheck(new ArrayList<>(), bomb) == null, "claim_bomb_accept_ok");
        List<CompanyContract> done = new ArrayList<>();
        for (int i = 0; i < 10; i++) {   // user 11-09 "不用防刷": any number of finished bombing contracts, no daily limit
            CompanyContract k = bombContract(StrikeContractData.start(t, 0, null));
            k.strike.settle(1, false);
            k.completed = true;
            k.claimed = true;
            done.add(k);
        }
        check(StrikeRules.acceptCheck(done, bomb) == null, "claim_no_daily_limit");
        CompanyOffer broken = new CompanyOffer(UUID.randomUUID(), CompanyContract.Kind.BOMB, 0, 0, 3, 0, "", 0, 48, 256, 7200, "", "", "T", true);
        check(StrikeRules.acceptCheck(new ArrayList<>(), broken) != null, "claim_bomb_without_target_refused");
    }

    // ------------------------------------------------------------------ 5 photo

    static StrikePhotoInput synthetic(StrikeTarget t) {
        StrikePhotoInput in = new StrikePhotoInput(t.frameSize, t.frameX0, t.frameZ0);
        StrikePhotoRaster.terrain(in, (x, z) -> 68 + (int) Math.round(4 * Math.sin(x / 23.0) + 3 * Math.cos(z / 17.0)),
                (x, z) -> z > 50 && z < 62 ? 66 : Integer.MIN_VALUE);
        int id = 1;
        for (int bx = -70; bx < 70; bx += 14) {
            for (int bz = -70; bz < 45; bz += 12) {
                StrikePhotoRaster.house(in, new int[]{bx, bz, bx + 8, bz + 7}, null, 76 + (id % 5) * 3, id++);
            }
        }
        for (int x = -80; x < 80; x++) for (int z = -80; z < 50; z += 12) StrikePhotoRaster.paved(in, StrikePhotoRaster.cell(x, z - 3), StrikePhotoInput.ST_ROAD);
        in.target = t;
        in.seed = t.seed;
        in.filmCode = t.filmCode();
        in.dateText = "DAY 42";
        return in;
    }

    static void photo() {
        StrikeTarget t = new StrikeTarget(3, "Testburg", "广场", "B-7", 0, 0, 160,
                new int[]{-25, 22, 28, -20}, new int[]{-18, -26, 20, 27}, -80, -80, 160, StrikeConfig.RECORD_RADIUS, 77L);
        StrikePhotoInput in = synthetic(t);
        in.annotate = false;
        byte[] idx = StrikePhotoRenderer.render(in);
        check(idx.length == 160 * 160, "photo_size_160x160");
        boolean range = true;
        for (byte b : idx) if ((b & 0xFF) > 15) range = false;
        check(range, "photo_indices_4bit");
        byte[] packed = StrikePhotoCodec.encode(idx, 160);
        check(packed.length <= StrikeConfig.PHOTO_MAX_BYTES, "photo_packed_within_16KiB (" + packed.length + ")");
        check(Arrays.equals(StrikePhotoCodec.decode(packed), idx) && StrikePhotoCodec.size(packed) == 160, "photo_codec_roundtrip");
        // chalk: everything within 4 px of an edge; each edge covered ≥ 80 %
        double cxSum = 0, czSum = 0;
        int chalk = 0, stray = 0;
        for (int y = 0; y < 160; y++) {
            for (int x = 0; x < 160; x++) {
                int v = idx[y * 160 + x] & 0xFF;
                if (v < StrikePhotoRenderer.CHALK_LIGHT) continue;
                chalk++;
                double wx = t.frameX0 + x + 0.5, wz = t.frameZ0 + y + 0.5;
                if (t.edgeDistance(wx, wz) > 4.0) stray++;
                cxSum += wx;
                czSum += wz;
            }
        }
        check(chalk > 200, "photo_chalk_drawn (" + chalk + ")");
        // user 11-09 "拍下来也只是有地形": the build journal (blocks the town really wrote) draws roofs and graded ground with no plan
        StrikePhotoInput jn = new StrikePhotoInput(t.frameSize, t.frameX0, t.frameZ0);
        StrikePhotoRaster.terrain(jn, (x, z) -> 70 + (x + z) / 20, (x, z) -> z > 60 ? 69 : Integer.MIN_VALUE);
        for (int x = -30; x < -20; x++) for (int z = -30; z < -22; z++) jn.townTop[jn.index(x, z)] = 70 + (x + z) / 20 + 9;   // a house
        for (int x = -40; x < 40; x++) jn.townTop[jn.index(x, 0)] = 70 + x / 20;                                              // a graded street
        for (int x = 0; x < 10; x++) jn.townTop[jn.index(x, 65)] = 70;                                                       // a quay over the water
        StrikePhotoRaster.journal(jn);
        check(jn.build[jn.index(-25, -26)] >= 8 && jn.buildId[jn.index(-25, -26)] != 0, "photo_journal_roofs");
        check(jn.build[jn.index(10, 0)] == 0 && jn.ground[jn.index(10, 0)] == 70, "photo_journal_graded_ground");
        check(jn.water[jn.index(5, 65)] == StrikePhotoInput.NO_WATER && jn.water[jn.index(5, 70)] != StrikePhotoInput.NO_WATER, "photo_journal_fills_water_only_where_written");
        check(jn.stats().contains("journal " + (80 + 80 + 10)) && !jn.stats().contains("house 0 "), "photo_journal_stats: " + jn.stats());
        String st = synthetic(t).stats();
        check(st.startsWith("frame -80,-80 160 | journal 0 house ") && !st.contains("house 0 ") && st.contains("observed 0 colours 0"), "photo_stats_line: " + st);
        check(stray == 0, "photo_chalk_within_4px_of_box (" + stray + " stray)");
        boolean covered = true;
        for (int i = 0; i < 4; i++) {
            int j = (i + 1) % 4;
            double len = Math.hypot(t.px[j] - t.px[i], t.pz[j] - t.pz[i]);
            int samples = (int) len, hit = 0;
            for (int k = 0; k < samples; k++) {
                double u = (k + 0.5) / samples;
                double wx = t.px[i] + (t.px[j] - t.px[i]) * u, wz = t.pz[i] + (t.pz[j] - t.pz[i]) * u;
                boolean any = false;
                for (int dy = -3; dy <= 3 && !any; dy++) {
                    for (int dx = -3; dx <= 3 && !any; dx++) {
                        int px = (int) Math.floor(wx - t.frameX0) + dx, py = (int) Math.floor(wz - t.frameZ0) + dy;
                        if (px < 0 || py < 0 || px >= 160 || py >= 160) continue;
                        if ((idx[py * 160 + px] & 0xFF) >= StrikePhotoRenderer.CHALK_LIGHT) any = true;
                    }
                }
                if (any) hit++;
            }
            if (hit < samples * 0.8) covered = false;
        }
        check(covered, "photo_every_edge_covered_80pct");
        check(chalk > 0 && Math.hypot(cxSum / chalk - t.cx, czSum / chalk - t.cz) < 3.0, "photo_chalk_centroid_on_target");
        // annotated: arrow + writing add chalk outside the box, print marks present
        StrikePhotoInput ann = synthetic(t);
        byte[] a = StrikePhotoRenderer.render(ann);
        int chalkA = 0, ink = 0;
        for (byte b : a) {
            if ((b & 0xFF) >= StrikePhotoRenderer.CHALK_LIGHT) chalkA++;
            if ((b & 0xFF) == StrikePhotoRenderer.INK) ink++;
        }
        check(chalkA > chalk + 60, "photo_annotations_add_chalk");
        check(ink > 80, "photo_print_marks_present (" + ink + ")");
        check(Arrays.equals(a, StrikePhotoRenderer.render(synthetic(t))), "photo_deterministic");
        byte[] ap = StrikePhotoCodec.encode(a, 160);
        check(ap.length <= StrikeConfig.PHOTO_MAX_BYTES, "photo_annotated_within_16KiB (" + ap.length + ")");
        // codec rejects bad input
        check(StrikePhotoCodec.decode(new byte[]{1, 2, 3, 4, 5, 6, 7, 8, 9}) == null, "photo_codec_rejects_garbage");
        check(StrikePhotoCodec.decode(Arrays.copyOf(ap, ap.length / 2)) == null, "photo_codec_rejects_truncated");
        check(StrikePhotoCodec.decode(new byte[StrikeConfig.PHOTO_MAX_BYTES + 1]) == null, "photo_codec_rejects_oversize");
        boolean threw = false;
        try { StrikePhotoCodec.encode(new byte[10], 160); } catch (IllegalArgumentException e) { threw = true; }
        check(threw, "photo_codec_rejects_wrong_length");
        // palette
        check(StrikePhotoPalette.argb(15, 80, 80, 160, 1) != StrikePhotoPalette.argb(0, 80, 80, 160, 1)
                && (StrikePhotoPalette.argb(15, 80, 80, 160, 1) >>> 24) == 0xFF, "photo_palette_opaque_distinct");
        int centre = StrikePhotoPalette.argb(8, 80, 80, 160, 1) & 0xFF, corner = StrikePhotoPalette.argb(8, 1, 1, 160, 1) & 0xFF;
        check(corner < centre, "photo_palette_vignette");
    }

    static void collector() {
        StrikeTarget t = square(24);   // frame -80..79 → chunks -5..4 (10×10)
        StrikePhotoInput in = new StrikePhotoInput(t.frameSize, t.frameX0, t.frameZ0);
        LoadedBlocks.LOADED.clear();
        LoadedBlocks.CALLS.clear();
        LoadedBlocks.LOADED.add(LoadedBlocks.key(0, 0));
        LoadedBlocks.LOADED.add(LoadedBlocks.key(-5, 4));
        LoadedBlocks.LOADED.add(LoadedBlocks.key(30, 30));   // outside the frame: never asked
        StrikePhotoCollector col = new StrikePhotoCollector(in);
        Level level = new Level();   // any synchronous chunk access throws
        int steps = 0;
        boolean ok = true;
        try {
            while (!col.step(level, StrikeConfig.PHOTO_CHUNKS_PER_TICK)) steps++;
        } catch (IllegalStateException e) {
            ok = false;
        }
        check(ok, "photo_collector_never_loads_chunks");
        check(LoadedBlocks.CALLS.size() == 100, "photo_collector_asks_each_frame_chunk_once (" + LoadedBlocks.CALLS.size() + ")");
        check(steps + 1 == (100 + StrikeConfig.PHOTO_CHUNKS_PER_TICK - 1) / StrikeConfig.PHOTO_CHUNKS_PER_TICK, "photo_collector_budgeted_per_tick (" + (steps + 1) + ")");
        check(col.loadedChunks == 2 && GpsObservedSampler.samples == 512, "photo_collector_samples_loaded_only");
        int obs = 0;
        for (int i = 0; i < in.observed.length; i++) if (in.observed[i] != 0) obs++;
        check(obs == 512 && in.observed[in.index(5, 5)] != 0 && in.observed[in.index(20, 5)] == 0, "photo_collector_fills_loaded_area");
    }

    // ------------------------------------------------------------------ 6 codecs

    static byte[] nbtRoundTripBuf(java.util.function.Consumer<FriendlyByteBuf> w) {
        FriendlyByteBuf b = new FriendlyByteBuf();
        w.accept(b);
        return b.bytes();
    }

    static void codecs() {
        StrikeTarget t = new StrikeTarget(5, "Ostdorf", "港区", "C-4", 300, -200, 140,
                new int[]{280, 330, 335, 285}, new int[]{-230, -228, -180, -176}, 230, -280, 160, 192, -91L);
        StrikeTarget tn = StrikeTarget.load(t.save());
        check(tn != null && Arrays.equals(tn.px, t.px) && Arrays.equals(tn.pz, t.pz) && tn.code.equals("C-4") && tn.slot == 5
                && tn.frameX0 == 230 && tn.seed == -91L && tn.label().equals(t.label()), "codec_target_nbt");
        StrikeTarget tb = StrikeTarget.read(new FriendlyByteBuf(nbtRoundTripBuf(t::write)));
        check(Arrays.equals(tb.pz, t.pz) && tb.cityRadius == 140 && near(tb.recordRadius, 192, 0), "codec_target_buf");
        CompoundTag broken = t.save();
        broken.putIntArray("px", new int[]{1, 2});
        check(StrikeTarget.load(broken) == null, "codec_target_bad_polygon_null");

        StrikeContractData d = StrikeContractData.start(t, 12345, UUID.randomUUID());
        for (int i = 0; i < 5; i++) d.record(300 + i * 1.25, -200 - i * 0.5, 32, 12400 + i);
        d.settle(13000, true);
        d.photo = StrikePhotoCodec.encode(StrikePhotoRenderer.render(synthetic(t)), 160);
        d.photoState = StrikeContractData.PHOTO_READY;
        d.photoGiven = true;
        StrikeContractData dn = StrikeContractData.load(d.save());
        check(dn != null && dn.hits.size() == 5 && near(dn.hits.get(1).x, 301.25, 1e-9) && near(dn.delivered, 160, 1e-9)
                && dn.settled && dn.result.grade == d.result.grade && dn.result.payout == d.result.payout && dn.debt == d.debt
                && Arrays.equals(dn.photo, d.photo) && dn.photoGiven && dn.acceptedBy.equals(d.acceptedBy)
                && dn.deadlineTick == d.deadlineTick, "codec_contract_data_nbt");
        StrikeContractData db = StrikeContractData.read(new FriendlyByteBuf(nbtRoundTripBuf(b -> d.write(b, true))));
        check(Arrays.equals(db.photo, d.photo) && db.hits.size() == 5 && db.result.grade == d.result.grade, "codec_contract_data_buf_with_photo");
        StrikeContractData dl = StrikeContractData.read(new FriendlyByteBuf(nbtRoundTripBuf(b -> d.write(b, false))));
        check(dl.photo.length == 0 && dl.photoState == StrikeContractData.PHOTO_READY, "codec_contract_data_buf_lite");

        CompanyContract c = bombContract(d);
        CompanyContract cn = CompanyContract.load(c.save());
        check(cn != null && cn.kind == CompanyContract.Kind.BOMB && cn.strike != null && Arrays.equals(cn.strike.photo, d.photo), "codec_company_contract_nbt_bomb");
        CompanyContract cb = CompanyContract.read(new FriendlyByteBuf(nbtRoundTripBuf(c::write)));
        check(cb.strike != null && cb.strike.target.code.equals("C-4"), "codec_company_contract_buf_bomb");
        CompanyContract cargo = new CompanyContract(UUID.randomUUID(), CompanyContract.Kind.CARGO, 1, 2, 2, 9, "minecraft:iron_ingot", 3, 20, 3,
                5L, 6L, "A", "B", "B", false, false, false, false, 1, 0);
        CompoundTag old = cargo.save();
        check(!old.contains("strike"), "codec_old_kinds_write_no_strike_key");
        CompanyContract co = CompanyContract.load(old);
        check(co != null && co.strike == null && co.kind == CompanyContract.Kind.CARGO && co.itemId.equals("minecraft:iron_ingot"), "codec_old_save_loads");
        check(CompanyContract.read(new FriendlyByteBuf(nbtRoundTripBuf(cargo::write))).strike == null, "codec_old_kind_buf");
        check(CompanyContract.Kind.CARGO.ordinal() == 0 && CompanyContract.Kind.SWEEP.ordinal() == 1 && CompanyContract.Kind.HOLD.ordinal() == 2
                && CompanyContract.Kind.BOMB.ordinal() == 3 && CompanyContract.Kind.values().length == 4, "codec_kind_appended");

        CompanyOffer o = new CompanyOffer(UUID.randomUUID(), CompanyContract.Kind.BOMB, 0, 0, 5, 0, "", 0, 48, 256, 7200, "", "", t.label(), true);
        o.strike = t;
        CompanyOffer on = CompanyOffer.load(o.save());
        check(on != null && on.strike != null && on.strike.code.equals("C-4") && on.required == 256, "codec_offer_nbt");
        CompanyOffer ob = CompanyOffer.read(new FriendlyByteBuf(nbtRoundTripBuf(o::write)));
        check(ob.strike != null && ob.holdSec == 7200, "codec_offer_buf");
        CompoundTag noTarget = o.save();
        noTarget.remove("strike");
        check(CompanyOffer.load(noTarget) == null, "codec_bomb_offer_without_target_dropped");

        CompanySnapshot s = new CompanySnapshot();
        s.hasCompany = true;
        s.companyName = "Ace";
        s.offers.add(o);
        s.contracts.add(c);
        s.gameTime = 987654321L;
        s.withPhotos = false;
        CompanySnapshot sn = CompanySnapshot.read(new FriendlyByteBuf(nbtRoundTripBuf(s::write)));
        check(sn.gameTime == 987654321L && !sn.withPhotos && sn.contracts.get(0).strike.photo.length == 0
                && sn.offers.get(0).strike != null && sn.companyName.equals("Ace"), "codec_snapshot_lite_tail");
        s.withPhotos = true;
        CompanySnapshot sf = CompanySnapshot.read(new FriendlyByteBuf(nbtRoundTripBuf(s::write)));
        check(Arrays.equals(sf.contracts.get(0).strike.photo, d.photo), "codec_snapshot_full_photo");
        // user 11-10: the client keeps only open bombing contracts' targets for the Xaero map
        CompanySnapshot map = new CompanySnapshot();
        CompanyContract open = bombContract(StrikeContractData.start(t, 0, null));
        CompanyContract settledC = bombContract(StrikeContractData.start(square(10), 0, null));
        settledC.strike.settle(5, true);
        CompanyContract claimedC = bombContract(StrikeContractData.start(square(12), 0, null));
        claimedC.claimed = true;
        map.contracts.addAll(List.of(open, settledC, claimedC, cargo));
        com.yourname.radaraddon.client.StrikeTargetClient.accept(CompanySnapshot.read(new FriendlyByteBuf(nbtRoundTripBuf(map::write))));
        check(com.yourname.radaraddon.client.StrikeTargetClient.targets().size() == 1
                && com.yourname.radaraddon.client.StrikeTargetClient.targets().get(0).code.equals("C-4")
                && com.yourname.radaraddon.client.StrikeTargetClient.labels().get(0).startsWith("C-4 "), "map_client_keeps_open_targets_only");
        com.yourname.radaraddon.client.StrikeTargetClient.accept(new CompanySnapshot());
        check(!com.yourname.radaraddon.client.StrikeTargetClient.any(), "map_client_target_gone_after_settle");
        CompanySnapshot many = new CompanySnapshot();
        for (int i = 0; i < CompanySnapshot.MAX_PHOTOS + 3; i++) many.contracts.add(bombContract(d));
        CompanySnapshot mb = CompanySnapshot.read(new FriendlyByteBuf(nbtRoundTripBuf(many::write)));
        int withPhoto = 0;
        for (CompanyContract k : mb.contracts) if (k.strike.photo.length > 0) withPhoto++;
        check(withPhoto == CompanySnapshot.MAX_PHOTOS && mb.contracts.size() == CompanySnapshot.MAX_PHOTOS + 3, "codec_snapshot_photo_budget");
    }

    static void packet() {
        CompanyHallActionPacket.Action[] v = CompanyHallActionPacket.Action.values();
        String[] old = {"REFRESH", "CREATE", "RENAME", "INVITE", "ACCEPT_INVITE", "LEAVE", "ACCEPT_OFFER", "COMPLETE", "ABANDON"};
        boolean same = v.length == old.length + 6;
        for (int i = 0; i < old.length && same; i++) same = v[i].name().equals(old[i]);
        check(same && v[old.length] == CompanyHallActionPacket.Action.STRIKE_PHOTO && v[old.length + 1] == CompanyHallActionPacket.Action.CLAIM_CAMPAIGN, "codec_action_strike_photo_appended");
        check(v[11] == CompanyHallActionPacket.Action.CLAIM_ALL_REWARDS && v[12] == CompanyHallActionPacket.Action.FLIP_SEEN
                && v[13] == CompanyHallActionPacket.Action.FIRST_CUE_SEEN && v[14] == CompanyHallActionPacket.Action.VEHICLE_CUE_SEEN,
                "codec_action_daily_appended");
        UUID target = UUID.randomUUID();
        CompanyHallActionPacket pk = new CompanyHallActionPacket(CompanyHallActionPacket.Action.STRIKE_PHOTO, target, 0, "", new BlockPos(1, 2, 3));
        FriendlyByteBuf b = new FriendlyByteBuf();
        CompanyHallActionPacket.encode(pk, b);
        CompanyHallActionPacket back = CompanyHallActionPacket.decode(new FriendlyByteBuf(b.bytes()));
        check(back.action == CompanyHallActionPacket.Action.STRIKE_PHOTO && back.targetId.equals(target), "codec_action_packet_roundtrip");
        NetworkEvent.Context ctx = new NetworkEvent.Context();
        ctx.sender = new ServerPlayer();
        RadarAddonNetwork.INSTANCE.sent.clear();
        CompanyHallActionPacket.handle(back, () -> ctx);
        Object sent = RadarAddonNetwork.INSTANCE.sent.isEmpty() ? null : RadarAddonNetwork.INSTANCE.sent.get(0);
        check(CompanyOps.last.equals("photo:" + target) && sent instanceof CompanyHallSyncPacket sp && sp.snapshot.withPhotos,
                "codec_strike_photo_routes_and_full_sync");
        RadarAddonNetwork.INSTANCE.sent.clear();
        CompanyHallActionPacket.handle(new CompanyHallActionPacket(CompanyHallActionPacket.Action.REFRESH, null, 2, "", new BlockPos(1, 2, 3)), () -> ctx);
        Object lite = RadarAddonNetwork.INSTANCE.sent.isEmpty() ? null : RadarAddonNetwork.INSTANCE.sent.get(0);
        check(lite instanceof CompanyHallSyncPacket lp && !lp.snapshot.withPhotos, "codec_refresh_2_is_lite_sync");
        var rows = com.yourname.radaraddon.campaign.CampaignRewards.rows;
        var p = ctx.sender;
        UUID key = UUID.randomUUID();
        var row = new net.minecraft.nbt.CompoundTag();
        row.putUUID("player", p.id); row.putInt("money", 580); row.putInt("rp", 7);
        rows.put(key, row);
        var other = new ServerPlayer();
        check(CompanySnapshot.build(other).pendingMoney == 0, "campaign_personal_balance");
        var claim = new CompanyHallActionPacket(CompanyHallActionPacket.Action.CLAIM_CAMPAIGN, other.id, 999, "", new BlockPos(1,2,3));
        var book = new net.minecraft.nbt.CompoundTag();
        book.putBoolean(key + "r", true);
        var persisted = new net.minecraft.nbt.CompoundTag();
        persisted.put("CampaignRewards", book); p.tag.put("persistent", persisted);
        int notices = p.said.size();
        CompanyHallActionPacket.handle(claim, () -> ctx);
        check(p.money == 0 && p.rp == 0 && CompanySnapshot.build(p).pendingMoney == 580, "campaign_full_legacy_rp");
        p.items.add(new ServerPlayer.Item(0,0));
        CompanyHallActionPacket.handle(claim, () -> ctx);
        var partial = CompanySnapshot.build(p);
        partial.claimFeedback = "已领";
        var decoded = CompanySnapshot.read(new FriendlyByteBuf(nbtRoundTripBuf(partial::write)));
        check(p.money == 576 && decoded.pendingMoney == 4 && decoded.pendingRp == 0 && decoded.claimFeedback.equals("已领"), "campaign_partial_and_wire");
        CompanyHallActionPacket.handle(claim, () -> ctx);
        CompanyHallActionPacket.handle(claim, () -> ctx);
        check(p.money == 580 && p.rp == 0 && rows.isEmpty() && p.said.size() == notices, "campaign_no_repeat_no_chat");
        rows.put(UUID.randomUUID(), row);
        p.bridge = false;
        CompanyHallActionPacket.handle(claim, () -> ctx);
        check(CompanySnapshot.build(p).pendingRp == 7, "campaign_missing_bridge_retains_rp");
        p.bridge = true;
        CompanyHallActionPacket.handle(claim, () -> ctx);
        check(p.money == 1160 && p.rp == 7 && rows.isEmpty(), "campaign_restored_bridge");

    }

    static void protocol(Path root) throws Exception {
        // Source check (the network class needs Forge to compile): the main channel version carries this change.
        String src = Files.readString(root.resolve("src/main/java/com/yourname/radaraddon/network/RadarAddonNetwork.java"));
        check(src.contains("PROTOCOL_VERSION = \"394\""), "protocol_main_channel_394");
    }

    // ------------------------------------------------------------------ real town + previews

    static final class Ground implements CityTerrain {
        final int x0, z0, n, sea;
        final short[] g, w;

        Ground(int x0, int z0, int n, int sea, short[] g, short[] w) {
            this.x0 = x0; this.z0 = z0; this.n = n; this.sea = sea; this.g = g; this.w = w;
        }

        int i(int x, int z) {
            return Math.max(0, Math.min(n - 1, x - x0)) * n + Math.max(0, Math.min(n - 1, z - z0));
        }

        public int ground(int x, int z) { return g[i(x, z)]; }
        public int water(int x, int z) { short v = w[i(x, z)]; return v == Short.MIN_VALUE ? Integer.MIN_VALUE : v; }
        public int seaLevel() { return sea; }
    }

    static Ground load(Path file) throws Exception {
        try (DataInputStream in = new DataInputStream(new java.io.BufferedInputStream(new java.util.zip.GZIPInputStream(Files.newInputStream(file))))) {
            byte[] magic = new byte[4];
            in.readFully(magic);
            int x0 = in.readInt(), z0 = in.readInt(), n = in.readInt(), sea = in.readInt();
            short[] g = new short[n * n], w = new short[n * n];
            for (int i = 0; i < g.length; i++) g[i] = in.readShort();
            for (int i = 0; i < w.length; i++) w[i] = in.readShort();
            return new Ground(x0, z0, n, sea, g, w);
        }
    }

    static void realTown(Path repo, Path previews) throws Exception {
        Path dump = repo.resolve("tools/ai/city-tests/terrain/mc-river.bin.gz");
        if (!Files.exists(dump)) {
            check(false, "real_town_terrain_dump_present");
            return;
        }
        Ground gr = load(dump);
        int cx = gr.x0 + gr.n / 2, cz = gr.z0 + gr.n / 2;
        CityParams p = new CityParams();
        long t0 = System.nanoTime();
        CityPlan plan = CityPlanner.plan(gr, p, cx, cz, Math.PI, 20261109L);
        System.out.printf("real town planned in %d ms: %d houses, %d street cells%n", (System.nanoTime() - t0) / 1_000_000, plan.houses.size(), plan.street.size());
        check(plan.houses.size() > 20, "real_town_planned");
        List<SiegeZone> zones = SiegeSeeds.of(plan);
        if (zones.isEmpty()) {
            var layout=SiegeSeeds.layout((x,z)->gr.wet(x,z)?Integer.MIN_VALUE:gr.ground(x,z),cx,cz,p.radius,0);
            if(layout!=null)zones=layout.zones;
        }
        int n = zones.size();
        int[] zx = new int[n], zz = new int[n];
        String[] names = new String[n], tags = new String[n];
        for (int i = 0; i < n; i++) {
            zx[i] = zones.get(i).x;
            zz[i] = zones.get(i).z;
            names[i] = zones.get(i).name();
            tags[i] = zones.get(i).letter;
        }
        boolean inside = true;
        for (long seed = 1; seed <= 50; seed++) {
            StrikeTarget t = StrikeTargetPicker.pick(0, "Rivertown", cx, cz, p.radius, zx, zz, names, tags, seed);
            for (int i = 0; i < t.verts(); i++) if (Math.hypot(t.px[i] - cx, t.pz[i] - cz) > p.radius * StrikeConfig.BOX_IN_CITY + 0.5) inside = false;
        }
        check(inside, "picker_real_town_siege_zones_inside");
        // pick the target with the most houses inside among a few seeds (a good-looking preview)
        StrikeTarget best = null;
        int bestHouses = -1;
        for (long seed = 1; seed <= 12; seed++) {
            StrikeTarget t = StrikeTargetPicker.pick(0, "Rivertown", cx, cz, p.radius, zx, zz, names, tags, seed * 7919L);
            int k = 0;
            for (CityPlan.House h : plan.houses) if (t.contains((h.rect[0] + h.rect[2]) / 2.0, (h.rect[1] + h.rect[3]) / 2.0)) k++;
            if (k > bestHouses) { bestHouses = k; best = t; }
        }
        StrikeTarget t = best;
        StrikePhotoInput in = new StrikePhotoInput(t.frameSize, t.frameX0, t.frameZ0);
        StrikePhotoRaster.terrain(in, gr::ground, gr::water);
        CampaignStrikeRaster.rasterizePlan(plan, in);
        int houses = 0;
        for (short h : in.build) if (h > 0) houses++;
        check(houses > 500, "real_town_houses_rasterised (" + houses + " px)");
        in.target = t;
        in.seed = t.seed;
        in.filmCode = t.filmCode();
        in.dateText = "DAY 214";
        long r0 = System.nanoTime();
        byte[] idx = StrikePhotoRenderer.render(in);
        long rms = (System.nanoTime() - r0) / 1_000_000;
        byte[] packed = StrikePhotoCodec.encode(idx, in.size);
        System.out.printf("real town photo: render %d ms, %d bytes packed%n", rms, packed.length);
        check(packed.length <= StrikeConfig.PHOTO_MAX_BYTES, "real_town_photo_within_16KiB (" + packed.length + ")");
        check(rms < 2000, "real_town_render_under_2s");
        // loaded-chunk variant: the east half "loaded", with bomb craters in it
        StrikePhotoInput obs = new StrikePhotoInput(t.frameSize, t.frameX0, t.frameZ0);
        StrikePhotoRaster.terrain(obs, gr::ground, gr::water);
        CampaignStrikeRaster.rasterizePlan(plan, obs);
        obs.target = t;
        obs.seed = t.seed;
        obs.filmCode = t.filmCode();
        obs.dateText = "DAY 215";
        Random rr = new Random(5);
        double[][] craters = new double[8][];
        for (int i = 0; i < 8; i++) craters[i] = new double[]{t.cx + rr.nextGaussian() * 9 + 6, t.cz + rr.nextGaussian() * 9};
        for (int z = 0; z < obs.size; z++) {
            for (int x = obs.size / 2; x < obs.size; x++) {
                int i = z * obs.size + x;
                int wx = obs.x0 + x, wz = obs.z0 + z;
                int col;
                int y;
                boolean wet = obs.water[i] != StrikePhotoInput.NO_WATER && obs.water[i] > obs.ground[i];
                if (obs.build[i] > 0) { col = (obs.buildId[i] % 3 == 0) ? 0x993333 : (obs.buildId[i] % 3 == 1 ? 0x707070 : 0x8a6a4a); y = obs.ground[i] + obs.build[i]; }
                else if (obs.street[i] != 0) { col = 0x8f8f8f; y = obs.ground[i]; }
                else if (wet) { col = 0x3a5a9a; y = obs.water[i]; }
                else { col = ((wx * 7 + wz * 13) & 15) < 3 ? 0x4a7a32 : 0x6f9a48; y = obs.ground[i]; }
                for (double[] c : craters) {
                    double d = Math.hypot(wx - c[0], wz - c[1]);
                    if (d < 4.5) { col = d < 2.5 ? 0x2a2420 : 0x5a4a3a; y = obs.ground[i] - (int) Math.round(4.5 - d); }
                }
                obs.observed[i] = 0xFF000000 | col;
                obs.observedY[i] = y;
            }
        }
        byte[] idx2 = StrikePhotoRenderer.render(obs);
        check(StrikePhotoCodec.encode(idx2, obs.size).length <= StrikeConfig.PHOTO_MAX_BYTES, "real_town_loaded_photo_within_16KiB");
        if (previews != null) {
            Files.createDirectories(previews);
            writePng(previews.resolve("strike1_photo_plan.png"), idx, in.size, t.seed, 3);
            writePng(previews.resolve("strike1_photo_loaded_craters.png"), idx2, obs.size, t.seed, 3);
            writePrint(previews.resolve("strike1_photo_print.png"), idx, in.size, t);
            System.out.println("previews written to " + previews);
        }
    }

    static BufferedImage image(byte[] idx, int size, long seed, int scale) {
        BufferedImage img = new BufferedImage(size * scale, size * scale, BufferedImage.TYPE_INT_RGB);
        for (int y = 0; y < size; y++) {
            for (int x = 0; x < size; x++) {
                int c = StrikePhotoPalette.argb(idx[y * size + x], x, y, size, seed) & 0xFFFFFF;
                for (int dy = 0; dy < scale; dy++) for (int dx = 0; dx < scale; dx++) img.setRGB(x * scale + dx, y * scale + dy, c);
            }
        }
        return img;
    }

    static void writePng(Path out, byte[] idx, int size, long seed, int scale) throws Exception {
        ImageIO.write(image(idx, size, seed, scale), "png", out.toFile());
    }

    /** The print as the client draws it: cream paper, the photo at ×3, two caption lines (ASCII: headless fonts). */
    static void writePrint(Path out, byte[] idx, int size, StrikeTarget t) throws Exception {
        int scale = 3, side = size * scale, pad = 20, foot = 56;
        BufferedImage img = new BufferedImage(side + pad * 2 + 24, side + pad + foot + 24, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = img.createGraphics();
        g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
        g.setColor(new Color(0x14100c));
        g.fillRect(0, 0, img.getWidth(), img.getHeight());
        g.setColor(new Color(0x050403));
        g.fillRect(16, 16, side + pad * 2, side + pad + foot);
        g.setColor(new Color(0xEDE5D0));
        g.fillRect(12, 12, side + pad * 2, side + pad + foot);
        g.drawImage(image(idx, size, t.seed, scale), 12 + pad, 12 + pad, null);
        g.setColor(new Color(0x3A2E22));
        g.setFont(new Font(Font.MONOSPACED, Font.BOLD, 15));
        g.drawString("RECON PHOTO  " + t.code + "   " + t.filmCode() + "  DAY 214", 12 + pad, 12 + pad + side + 22);
        g.setFont(new Font(Font.MONOSPACED, Font.PLAIN, 13));
        g.drawString(String.format("box centre %.0f, %.0f   need %d yield (8 x 32)   2 h", t.cx, t.cz, (int) StrikeConfig.REQUIRED_YIELD),
                12 + pad, 12 + pad + side + 42);
        g.dispose();
        ImageIO.write(img, "png", out.toFile());
    }
}
