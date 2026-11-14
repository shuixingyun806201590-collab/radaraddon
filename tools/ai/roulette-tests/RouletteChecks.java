package com.yourname.radaraddon.roulette;

import net.minecraft.network.FriendlyByteBuf;

import java.util.*;

/** ROULETTE-1 checks against the real RouletteGame (same package: may peek at the shells, which the client never sees). */
public final class RouletteChecks {
    static int pass, fail;

    static void check(boolean ok, String name) {
        if (ok) pass++;
        else { fail++; System.out.println("FAIL " + name); }
    }

    public static void main(String[] a) {
        loads();
        rules();
        items();
        ending();
        ai();
        selfPlay();
        codec();
        startRules();
        System.out.println("ROULETTE-1 checks: " + pass + " passed, " + fail + " failed");
        System.exit(fail == 0 ? 0 : 1);
    }

    static void loads() {
        boolean ok = true;
        for (long s = 0; s < 500; s++) {
            RouletteGame g = new RouletteGame(100, s);
            boolean[] sh = g.shellsForTest();
            int live = 0;
            for (boolean b : sh) if (b) live++;
            if (sh.length < RouletteConfig.MIN_SHELLS || sh.length > RouletteConfig.MAX_SHELLS || live < 1 || live > sh.length - 1
                    || g.loadLive != live || g.loadBlank != sh.length - live || g.liveLeft() != live) ok = false;
            if (g.items[0].size() != RouletteConfig.ITEMS_PER_LOAD || g.items[1].size() != RouletteConfig.ITEMS_PER_LOAD) ok = false;
        }
        check(ok, "load_2_to_6_at_least_one_each_counts_announced");
    }

    /** A game whose next shell is the wanted kind (searches seeds). */
    static RouletteGame withFirst(boolean live) {
        for (long s = 0; ; s++) {
            RouletteGame g = new RouletteGame(100, s);
            if (g.shellsForTest()[0] == live && g.shellsForTest().length >= 3) return g;
        }
    }

    static void rules() {
        RouletteGame g = withFirst(false);
        g.shoot(0, true);
        check(g.turn == 0 && g.hp[0] == 3, "rule_self_blank_keeps_turn");
        g = withFirst(true);
        g.shoot(0, true);
        check(g.turn == 1 && g.hp[0] == 2, "rule_self_live_hurts_and_passes");
        g = withFirst(true);
        g.shoot(0, false);
        check(g.turn == 1 && g.hp[1] == 2, "rule_other_live_hurts_other_and_passes");
        g = withFirst(false);
        g.shoot(0, false);
        check(g.turn == 1 && g.hp[1] == 3, "rule_other_blank_passes");
        g = withFirst(false);
        check(g.shoot(1, false) != null, "rule_not_your_turn_refused");
        // magazine runs dry -> reload with fresh counts and items
        g = new RouletteGame(100, 7);
        int loads = g.loads;
        for (int i = 0; i < 60 && g.loads == loads && !g.over; i++) {
            if (g.turn == 0) g.shoot(0, true); else g.dealerStep();
        }
        check(g.loads > loads || g.over, "rule_empty_magazine_reloads");
    }

    static void items() {
        RouletteGame g = withFirst(true);
        g.items[0].clear();
        g.items[0].addAll(List.of(RouletteItem.OVERLOAD, RouletteItem.SCAN, RouletteItem.REPAIR, RouletteItem.EJECT, RouletteItem.ECHO));
        g.useItem(0, 1);   // SCAN
        check(g.knownCurrent(0) == Boolean.TRUE && g.knownCurrent(1) == null, "item_scan_reveals_to_user_only");
        g.useItem(0, 0);   // OVERLOAD
        check(g.overload[0] && g.turn == 0, "item_overload_set_turn_kept");
        g.shoot(0, false);
        check(g.hp[1] == 1 && !g.overload[0], "item_overload_double_once");
        RouletteGame r = withFirst(false);
        r.items[0].clear();
        r.items[0].add(RouletteItem.REPAIR);
        check(r.useItem(0, 0) != null && r.items[0].size() == 1, "item_repair_refused_at_full");
        r.hp[0] = 2;
        r.useItem(0, 0);
        check(r.hp[0] == 3 && r.items[0].isEmpty(), "item_repair_plus_one");
        RouletteGame e = withFirst(true);
        e.items[0].clear();
        e.items[0].add(RouletteItem.EJECT);
        int left = e.shellsLeft(), live = e.liveLeft();
        e.useItem(0, 0);
        check(e.shellsLeft() == left - 1 && e.liveLeft() == live - 1 && e.hp[0] == 3 && e.hp[1] == 3 && e.turn == 0, "item_eject_removes_current");
        RouletteGame c = withFirst(true);
        c.items[0].clear();
        c.items[0].add(RouletteItem.ECHO);
        c.useItem(0, 0);
        boolean truthful = true;
        boolean[] sh = c.shellsForTest();
        for (int[] k : c.knownAhead(0)) if ((sh[c.indexForTest() + k[0]] ? 1 : 0) != k[1] || k[0] < 1) truthful = false;
        check(c.knownAhead(0).size() == 1 && truthful && c.knownCurrent(0) == null, "item_echo_reveals_one_later_shell_truthfully");
    }

    static void ending() {
        RouletteGame g = withFirst(true);
        g.hp[1] = 1;
        g.shoot(0, false);
        check(g.over && g.winner == 0 && g.payout() == (int) Math.round(100 * RouletteConfig.WIN_MULT), "end_player_wins_paid_double");
        check(g.shoot(0, false) != null, "end_no_moves_after_over");
        RouletteGame q = new RouletteGame(500, 3);
        q.quit(0);
        check(q.over && q.winner == 1 && q.payout() == 0, "end_quit_loses_stake");
        RouletteGame l = withFirst(true);
        l.hp[0] = 1;
        l.shoot(0, true);
        check(l.over && l.winner == 1 && l.payout() == 0, "end_player_loses_nothing_back");
    }

    static void ai() {
        RouletteGame g = withFirst(true);
        g.turn = 1;
        g.items[1].clear();
        g.items[1].add(RouletteItem.SCAN);
        int[] d = g.dealerDecide();
        check(d[0] == RouletteOp.ITEM.ordinal(), "ai_scans_when_unknown");
        g.useItem(1, d[1]);
        d = g.dealerDecide();
        check(d[0] == RouletteOp.SHOOT_OTHER.ordinal(), "ai_known_live_shoots_player");
        RouletteGame b = withFirst(false);
        b.turn = 1;
        b.items[1].clear();
        b.items[1].add(RouletteItem.SCAN);
        b.useItem(1, 0);
        check(b.dealerDecide()[0] == RouletteOp.SHOOT_SELF.ordinal(), "ai_known_blank_shoots_self");
        // no peeking: with nothing known and the same counts the choice does not depend on the order
        boolean fair = true;
        for (long s = 0; s < 300; s++) {
            RouletteGame x = new RouletteGame(100, s);
            x.turn = 1;
            x.items[1].clear();
            int choice = x.dealerDecide()[0];
            boolean expect = x.liveLeft() * 2 >= x.shellsLeft();
            if (choice != (expect ? RouletteOp.SHOOT_OTHER : RouletteOp.SHOOT_SELF).ordinal()) fair = false;
        }
        check(fair, "ai_does_not_peek");
    }

    static void selfPlay() {
        int dealerWins = 0, maxSteps = 0, games = 1000;
        boolean allEnd = true;
        for (long s = 0; s < games; s++) {
            RouletteGame g = new RouletteGame(100, s * 31 + 5);
            Random pr = new Random(s);
            while (!g.over && g.steps < RouletteConfig.MAX_STEPS + 5) {
                if (g.turn == 1) { g.dealerStep(); continue; }
                // the player plays the same sensible rule with what it knows
                Boolean k = g.knownCurrent(0);
                int scan = g.items[0].indexOf(RouletteItem.SCAN);
                if (k == null && scan >= 0) { g.useItem(0, scan); continue; }
                int rep = g.items[0].indexOf(RouletteItem.REPAIR);
                if (rep >= 0 && g.hp[0] < RouletteConfig.HP) { g.useItem(0, rep); continue; }
                boolean other = k != null ? k : g.liveLeft() * 2 >= g.shellsLeft() || pr.nextInt(4) == 0;
                g.shoot(0, !other);
            }
            if (!g.over) allEnd = false;
            if (g.winner == 1) dealerWins++;
            maxSteps = Math.max(maxSteps, g.steps);
        }
        System.out.printf("self-play %d games: dealer won %.1f%%, longest %d steps%n", games, 100.0 * dealerWins / games, maxSteps);
        check(allEnd && maxSteps <= RouletteConfig.MAX_STEPS, "selfplay_all_games_end");
        check(dealerWins > games * 0.25 && dealerWins < games * 0.75, "selfplay_balanced (" + dealerWins + "/" + games + ")");
    }

    static void codec() {
        RouletteGame g = withFirst(true);
        g.items[0].clear();
        g.items[0].addAll(List.of(RouletteItem.SCAN, RouletteItem.ECHO));
        g.useItem(0, 0);
        g.useItem(0, 0);
        RouletteView v = RouletteView.of(g, 12345L, "hi");
        FriendlyByteBuf b = new FriendlyByteBuf();
        v.write(b);
        RouletteView r = RouletteView.read(new FriendlyByteBuf(b.bytes()));
        check(r.active && r.stake == 100 && r.balance == 12345L && r.hp[0] == 3 && r.knownCurrent == 1 && r.ahead.size() == v.ahead.size()
                && r.playerItems.equals(v.playerItems) && r.dealerItems.equals(v.dealerItems) && r.log.equals(v.log)
                && r.face.equals(g.face) && r.seq == g.seq && r.notice.equals("hi") && r.liveLeft == g.liveLeft(), "codec_view_roundtrip");
        // nothing about unrevealed shells: a fresh game's view only has counts
        RouletteGame f = new RouletteGame(100, 99);
        RouletteView fv = RouletteView.of(f, 0, "");
        check(fv.knownCurrent == -1 && fv.ahead.isEmpty(), "codec_view_hides_order");
        RouletteView idle = RouletteView.read(new FriendlyByteBuf(bytes(RouletteView.idle(500, "§c券不够"))));
        check(!idle.active && idle.balance == 500 && idle.notice.equals("§c券不够"), "codec_idle_view");
    }

    static byte[] bytes(RouletteView v) {
        FriendlyByteBuf b = new FriendlyByteBuf();
        v.write(b);
        return b.bytes();
    }

    static void startRules() {
        check(RouletteRules.bet(0) == 100 && RouletteRules.bet(2) == 2000 && RouletteRules.bet(3) == -1 && RouletteRules.bet(-1) == -1, "start_bet_table");
        check(RouletteRules.startCheck(false, true, 500, 500) == null, "start_ok");
        check(RouletteRules.startCheck(true, true, 500, 9999) != null && RouletteRules.startCheck(false, false, 500, 9999) != null
                && RouletteRules.startCheck(false, true, 500, 499) != null && RouletteRules.startCheck(false, true, -1, 9999) != null, "start_refusals");
    }
}
