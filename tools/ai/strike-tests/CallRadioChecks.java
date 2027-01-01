import com.yourname.radaraddon.campaign.CampaignStrikeSite;
import com.yourname.radaraddon.campaign.CampaignStrikeSites;
import com.yourname.radaraddon.company.*;
import com.yourname.radaraddon.company.strike.*;
import com.yourname.radaraddon.compat.taov.TaovFactionBridge;
import com.yourname.radaraddon.shipyard.ChequeCurrency;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.*;
import java.util.stream.Stream;

/** CALL-1 checks against the real CompanyOps / CompanySavedData / StrikeOps (see tools/ai/test_call_radio_solo.py). */
public final class CallRadioChecks {
    static int pass, fail;

    static void check(boolean ok, String name) {
        if (ok) pass++;
        else { fail++; System.out.println("FAIL " + name); }
    }

    static MinecraftServer server;

    public static void main(String[] a) throws Exception {
        Path root = Path.of(a[0]);
        server = new MinecraftServer();
        CampaignStrikeSites.SITES.add(new CampaignStrikeSite(2, "Rivertown", 1000, 1000, 120, 70,
                new int[]{1000, 940}, new int[]{1000, 960}, new String[]{"广场", "A区"}, new String[]{"", "A"}));
        soloBomb();
        phantomTown();
        abandonPays();
        taovKindsSolo();
        retired();
        migration();
        texts(root);
        System.out.println("CALL-1 checks: " + pass + " passed, " + fail + " failed");
        System.exit(fail == 0 ? 0 : 1);
    }

    static CompanyOffer offer(CompanySnapshot s, CompanyContract.Kind k) {
        for (CompanyOffer o : s.offers) if (o.kind == k) return o;
        return null;
    }

    static CompanyContract contract(ServerPlayer p, CompanyContract.Kind k) {
        CompanyProfile pr = CompanySavedData.get(server).byPlayer(p.getUUID());
        if (pr == null) return null;
        for (CompanyContract c : pr.contracts) if (c.kind == k && !c.claimed) return c;
        return null;
    }

    static void tickSeconds(int sec) {
        for (int i = 0; i < sec; i++) {
            server.overworld.time += 20;
            StrikeOps.tick(server);
        }
    }

    static void developPhotos() throws InterruptedException {
        for (int i = 0; i < 400 && !StrikePhotoService.idle(); i++) {
            StrikePhotoService.tick(server);
            Thread.sleep(5);
        }
    }

    static void bomb(ServerPlayer who, double x, double z) {
        StrikeHooks.blast(server.overworld, new Vec3(x, 70, z), 32, who.getUUID(), true);
    }

    static void soloBomb() throws Exception {
        ServerPlayer alice = new ServerPlayer(server, "Alice"), bob = new ServerPlayer(server, "Bob");
        ChequeCurrency.track(alice);
        ChequeCurrency.track(bob);
        CompanySnapshot sa = CompanyOps.snapshot(alice);
        check(sa.hasCompany && sa.companyName.equals("Alice"), "solo_board_opens_without_company");
        CompanyOffer ob = offer(sa, CompanyContract.Kind.BOMB);
        check(ob != null && ob.strike != null, "solo_bomb_offer");
        String acc = CompanyOps.acceptOffer(alice, ob.id);
        CompanyContract ca = contract(alice, CompanyContract.Kind.BOMB);
        check(acc.startsWith("§a") && ca != null && alice.getUUID().equals(ca.strike.acceptedBy), "solo_accepts_bomb " + acc);
        CompanyProfile pa = CompanySavedData.get(server).byPlayer(alice.getUUID());
        check(pa.solo && pa.members.equals(List.of(alice.getUUID())), "solo_profile_is_personal");

        // Bob gets his own board and his own profile; his bombs on Alice's box do not count for her
        CompanySnapshot sb = CompanyOps.snapshot(bob);
        CompanyProfile pb = CompanySavedData.get(server).byPlayer(bob.getUUID());
        check(pb != null && pb != pa && offer(sb, CompanyContract.Kind.BOMB) != null, "solo_second_player_own_profile");
        StrikeTarget ta = ca.strike.target;
        for (int i = 0; i < 3; i++) bomb(bob, ta.cx, ta.cz);
        check(ca.strike.delivered == 0, "solo_other_players_bombs_not_credited");

        developPhotos();
        tickSeconds(1);
        check(com.yourname.radaraddon.campaign.CampaignStrikeFlak.target(ta.slot), "flak_mood_town_on_while_bombing");
        boolean aliceHasPhoto = false, bobHasPhoto = false;
        for (ItemStack st : alice.inv.items) if (st.getTag() != null && st.getTag().contains(StrikeOps.ITEM_TAG)) aliceHasPhoto = true;
        for (ItemStack st : bob.inv.items) if (st.getTag() != null && st.getTag().contains(StrikeOps.ITEM_TAG)) bobHasPhoto = true;
        check(ca.strike.photoState == StrikeContractData.PHOTO_READY && aliceHasPhoto && !bobHasPhoto, "solo_photo_to_acceptor_only");
        // user 11-09 "照片什么也没有": 补领照片 retakes from the chunks loaded now and hands the new print over when developed
        boolean logged = false;
        for (String line : com.yourname.radaraddon.RadarAddonMod.LOGGER.lines) if (line.startsWith("I [Strike] recon photo for")) logged = true;
        check(logged, "photo_ready_logs_diagnostics");
        int before = alice.inv.items.size();
        String retake = CompanyOps.strikePhoto(alice, ca.id);
        check(retake.contains("重新拍摄") && ca.strike.photoState == StrikeContractData.PHOTO_PENDING && !ca.strike.photoGiven, "photo_retake_requested: " + retake);
        developPhotos();
        server.overworld.time += 20;
        StrikeOps.tick(server);
        check(ca.strike.photoState == StrikeContractData.PHOTO_READY && alice.inv.items.size() == before + 1, "photo_retake_delivered");

        // user 11-09 "投掷了炸弹 进度怎么没有涨": a rack bomb whose dropper is not known counts for the acceptor when she is near
        alice.x = ta.cx + StrikeConfig.FALLBACK_REACH + 50;
        alice.z = ta.cz;
        StrikeHooks.blast(server.overworld, new Vec3(ta.cx, 70, ta.cz), 32, null, true);
        check(ca.strike.delivered == 0, "solo_unknown_dropper_acceptor_far_not_counted");
        boolean diag = false;
        for (String line : com.yourname.radaraddon.RadarAddonMod.LOGGER.lines) if (line.contains("not counted")) diag = true;
        check(diag, "solo_uncounted_blast_logged");
        alice.x = ta.cx + 60;
        alice.said.clear();
        StrikeHooks.blast(server.overworld, new Vec3(ta.cx, 70, ta.cz), 32, null, true);
        check(ca.strike.delivered == 32 && !alice.said.isEmpty() && alice.said.get(alice.said.size() - 1).contains("轰炸计入 +32"),
                "solo_unknown_dropper_acceptor_near_counted " + alice.said);
        for (int i = 0; i < 7; i++) bomb(alice, ta.cx + (i % 3) - 1, ta.cz + (i / 3) - 1);
        check(ca.strike.delivered == 256 && ca.strike.reachedTick >= 0, "solo_own_bombs_counted");
        com.yourname.radaraddon.network.CompanyHallActionPacket.SYNCS.clear();
        tickSeconds((int) (StrikeConfig.SETTLE_GRACE_TICKS / 20) + 1);
        check(ca.strike.settled && ca.strike.result.grade == StrikeGrade.S, "solo_settles_S");
        // user 11-10: the settled contract's target leaves the Xaero map - the acceptor gets a light snapshot
        check(com.yourname.radaraddon.network.CompanyHallActionPacket.SYNCS.contains("Alice:lite"), "map_target_sync_pushed_on_settle " + com.yourname.radaraddon.network.CompanyHallActionPacket.SYNCS);
        check(!com.yourname.radaraddon.campaign.CampaignStrikeFlak.target(ta.slot), "flak_mood_town_off_after_settle");
        int repBefore = pb.tradeRep;
        ChequeCurrency.LOG.clear();
        String claim = CompanyOps.complete(alice, ca.id);
        int shown = ob.bonusCheque;   // the A-grade figure the radio shows on the offer
        check(shown == 3000 && ca.strike.result.payout == StrikeScoring.reward(StrikeGrade.S, 1) && ca.strike.result.payout == shown * 3 / 2,
                "solo_offer_figure_matches_settlement (" + shown + " / " + ca.strike.result.payout + ")");
        check(claim.startsWith("§a") && ChequeCurrency.BAL.getOrDefault(alice.getUUID(), 0) == 4500
                && ChequeCurrency.LOG.equals(List.of("give Alice 4500")), "solo_reward_to_self_only_uncapped (" + ChequeCurrency.LOG + ")");
        check(pa.tradeRep == StrikeConfig.REP_S && pb.tradeRep == repBefore && pa.dayNetProfit == 0 && pb.dayNetProfit == 0,
                "solo_rep_personal_bomb_outside_cap");

        // Bob misses badly: the fine comes off Bob only, the rest is his debt and blocks only him
        CompanyOffer bobOffer = offer(CompanyOps.snapshot(bob), CompanyContract.Kind.BOMB);
        CompanyOps.acceptOffer(bob, bobOffer.id);
        CompanyContract cb = contract(bob, CompanyContract.Kind.BOMB);
        StrikeTarget tb = cb.strike.target;
        for (int i = 0; i < 8; i++) bomb(bob, tb.cx + 120, tb.cz + i);
        tickSeconds((int) (StrikeConfig.SETTLE_GRACE_TICKS / 20) + 1);
        check(cb.strike.settled && cb.strike.result.grade == StrikeGrade.FAIL, "solo_bob_fails");
        ChequeCurrency.BAL.put(bob.getUUID(), 1000);
        ChequeCurrency.LOG.clear();
        CompanyOps.complete(bob, cb.id);
        check(ChequeCurrency.LOG.equals(List.of("take Bob 1000")) && ChequeCurrency.BAL.get(alice.getUUID()) == 4500
                && cb.strike.debt == StrikeConfig.PENALTY_FAIL - 1000 && !cb.claimed, "solo_penalty_from_self_only (" + ChequeCurrency.LOG + ")");
        // user 11-09 "我身上有钱为什么不能结清": the shipyard balance pays too, and 「放弃」 on a fined contract pays instead of refusing
        com.yourname.radaraddon.shipyard.PlayerYardProfile acct = com.yourname.radaraddon.shipyard.ShipYardSavedData.get(server).profile(bob.getUUID());
        acct.pendingBalance = 100;
        ChequeCurrency.LOG.clear();
        String ab = CompanyOps.abandon(bob, cb.id);
        check(!ab.contains("不能放弃") && acct.pendingBalance == 0 && ChequeCurrency.LOG.equals(List.of("balance Bob 100"))
                && cb.strike.debt == StrikeConfig.PENALTY_FAIL - 1100, "fine_paid_from_shipyard_balance_via_abandon: " + ab + " " + ChequeCurrency.LOG);
        CompanyOps.refreshOffers(bob);
        CompanyOffer any = CompanyOps.snapshot(bob).offers.isEmpty() ? null : CompanyOps.snapshot(bob).offers.get(0);
        String blocked = any == null ? "" : CompanyOps.acceptOffer(bob, any.id);
        check(blocked.contains("你还欠"), "solo_debt_blocks_self: " + blocked);
        check(StrikeRules.acceptCheck(pa.contracts, null) == null, "solo_debt_does_not_block_others");
        ChequeCurrency.BAL.put(bob.getUUID(), 2000);
        acct.pendingBalance = 150;
        String paid = CompanyOps.complete(bob, cb.id);
        check(cb.claimed && cb.strike.debt == 0 && acct.pendingBalance == 0
                && ChequeCurrency.BAL.get(bob.getUUID()) == 2000 - (StrikeConfig.PENALTY_FAIL - 1100 - 150) && paid.contains("已结清"), "solo_debt_paid_balance_then_backpack: " + paid);
        // user 11-09 "不用防刷": Bob takes bombing contract after bombing contract the same day
        CompanyProfile pbb = CompanySavedData.get(server).byPlayer(bob.getUUID());
        boolean allTaken = true;
        for (int round = 0; round < 4; round++) {
            pbb.lastOfferMs = 0;
            CompanyOps.refreshOffers(bob);
            CompanyOffer again = offer(CompanyOps.snapshot(bob), CompanyContract.Kind.BOMB);
            String m = again == null ? "no offer" : CompanyOps.acceptOffer(bob, again.id);
            CompanyContract k = contract(bob, CompanyContract.Kind.BOMB);
            if (!m.startsWith("§a") || k == null) { allTaken = false; System.out.println("  round " + round + ": " + m); break; }
            for (int i = 0; i < 8; i++) bomb(bob, k.strike.target.cx, k.strike.target.cz);
            tickSeconds((int) (StrikeConfig.SETTLE_GRACE_TICKS / 20) + 1);
            CompanyOps.complete(bob, k.id);
            if (!k.claimed) { allTaken = false; break; }
        }
        check(allTaken, "solo_no_daily_limit");
        check(!StrikeConfig.COUNT_COMPANY_MEMBERS, "solo_only_acceptor_counts_default");
    }

    static void phantomTown() {
        ServerPlayer eve = new ServerPlayer(server, "Eve");
        ChequeCurrency.track(eve);
        CompanyOffer o = offer(CompanyOps.snapshot(eve), CompanyContract.Kind.BOMB);
        CompanyOps.acceptOffer(eve, o.id);
        CompanyContract c = contract(eve, CompanyContract.Kind.BOMB);
        CompanyProfile pe = CampaignStrikeSites.PHANTOM.add(c.strike.target.slot) ? CompanySavedData.get(server).byPlayer(eve.getUUID()) : null;
        int rep = pe.tradeRep;
        ChequeCurrency.LOG.clear();
        tickSeconds(1);
        check(c.claimed && c.failed && !c.strike.settled && c.strike.debt == 0 && pe.tradeRep == rep && ChequeCurrency.LOG.isEmpty()
                && StrikeRules.acceptCheck(pe.contracts, null) == null, "phantom_town_contract_void_no_fine");
        CampaignStrikeSites.PHANTOM.clear();
    }

    static void abandonPays() {
        ServerPlayer fay = new ServerPlayer(server, "Fay");
        ChequeCurrency.track(fay);
        CompanyOffer o = offer(CompanyOps.snapshot(fay), CompanyContract.Kind.BOMB);
        CompanyOps.acceptOffer(fay, o.id);
        CompanyContract c = contract(fay, CompanyContract.Kind.BOMB);
        ChequeCurrency.BAL.put(fay.getUUID(), 5000);   // cheques in the backpack
        ChequeCurrency.LOG.clear();
        String m = CompanyOps.abandon(fay, c.id);
        check(c.strike.settled && c.claimed && c.strike.debt == 0 && ChequeCurrency.BAL.get(fay.getUUID()) == 5000 - StrikeConfig.PENALTY_TIMEOUT
                && ChequeCurrency.LOG.equals(List.of("take Fay " + StrikeConfig.PENALTY_TIMEOUT)) && m.contains("已结清"), "abandon_settles_and_pays_in_one_click: " + m);
        ServerPlayer gus = new ServerPlayer(server, "Gus");
        ChequeCurrency.track(gus);
        CompanyOffer o2 = offer(CompanyOps.snapshot(gus), CompanyContract.Kind.BOMB);
        CompanyOps.acceptOffer(gus, o2.id);
        CompanyContract c2 = contract(gus, CompanyContract.Kind.BOMB);
        ChequeCurrency.BAL.put(gus.getUUID(), 300);
        String m2 = CompanyOps.abandon(gus, c2.id);
        check(!c2.claimed && c2.strike.debt == StrikeConfig.PENALTY_TIMEOUT - 300 && ChequeCurrency.BAL.get(gus.getUUID()) == 0 && m2.contains("仍欠"),
                "abandon_short_of_money_takes_what_there_is: " + m2);
    }

    static void taovKindsSolo() {
        TaovFactionBridge.AVAILABLE = true;
        TaovFactionBridge.CONTACTS.add(new TaovFactionBridge.Contact(new net.minecraft.core.BlockPos(100, 64, 100).asLong(), 1, "Isla", "F", "x", "s",
                100, 100, 50, 2, 0.5, false, false, true, 1, 1, 1, 1, 1));
        TaovFactionBridge.CONTACTS.add(new TaovFactionBridge.Contact(new net.minecraft.core.BlockPos(900, 64, 100).asLong(), 2, "Mar", "G", "x", "s",
                900, 100, 800, 1, 0.5, false, false, false, 1, 1, 1, 1, 1));
        ServerPlayer cara = new ServerPlayer(server, "Cara");
        ChequeCurrency.track(cara);
        CompanySnapshot s = CompanyOps.snapshot(cara);
        check(offer(s, CompanyContract.Kind.CARGO) != null && offer(s, CompanyContract.Kind.SWEEP) != null
                && offer(s, CompanyContract.Kind.HOLD) != null && offer(s, CompanyContract.Kind.BOMB) != null, "solo_all_four_kinds_offered");
        CompanyOffer hold = offer(s, CompanyContract.Kind.HOLD);
        check(CompanyOps.acceptOffer(cara, hold.id).startsWith("§a"), "solo_accepts_hold");
        TaovFactionBridge.NEAR.add(cara.getUUID());
        CompanyContract c = contract(cara, CompanyContract.Kind.HOLD);
        for (int i = 0; i < CompanyOps.HOLD_SEC; i++) CompanyOps.tickHolds(server);
        check(c.completed, "solo_hold_progress_from_self");
        ChequeCurrency.LOG.clear();
        String msg = CompanyOps.complete(cara, c.id);
        check(msg.startsWith("§a") && ChequeCurrency.LOG.equals(List.of("give Cara 24")), "solo_hold_paid_to_self (" + ChequeCurrency.LOG + ")");
        TaovFactionBridge.AVAILABLE = false;
    }

    static void retired() {
        ServerPlayer dan = new ServerPlayer(server, "Dan");
        int before = CompanySavedData.get(server).companies.size();
        check(CompanyOps.create(dan, "ACME").equals(CompanyOps.COMPANY_RETIRED) && CompanyOps.invite(dan, "Alice").equals(CompanyOps.COMPANY_RETIRED)
                && CompanyOps.acceptInvite(dan).equals(CompanyOps.COMPANY_RETIRED) && CompanyOps.leave(dan).equals(CompanyOps.COMPANY_RETIRED),
                "retired_company_actions_answer_only");
        check(CompanySavedData.get(server).companies.size() == before, "retired_actions_change_nothing");
    }

    static void migration() {
        UUID f = UUID.randomUUID(), m1 = UUID.randomUUID(), m2 = UUID.randomUUID();
        CompanyProfile old = new CompanyProfile(UUID.randomUUID());
        old.name = "Old Co";
        old.teamKey = "red";
        old.founderId = f;
        old.members.addAll(List.of(f, m1, m2));
        old.tradeRep = 30;
        old.dayId = 20400;
        old.dayNetProfit = 10;
        CompanyContract cargo = new CompanyContract(UUID.randomUUID(), CompanyContract.Kind.CARGO, 1, 2, 2, 0, "minecraft:iron_ingot", 1, 20, 1,
                1L, Long.MAX_VALUE, "A", "B", "B", false, false, false, false, 0, 0);
        StrikeTarget t = StrikeTargetPicker.pick(2, "X", 0, 0, 120, null, null, null, null, 3L);
        StrikeContractData sd = StrikeContractData.start(t, 0, m1);
        sd.settle(10, true);
        CompanyContract bombC = new CompanyContract(UUID.randomUUID(), CompanyContract.Kind.BOMB, 0, 0, 2, 0, "", 0, 48, 256, 1L, 2L, "", "", "X",
                true, true, false, true, 0, 0);
        bombC.strike = sd;
        old.contracts.add(cargo);
        old.contracts.add(bombC);
        CompoundTag tag = new CompoundTag();
        ListTag cos = new ListTag();
        cos.add(old.save());   // written exactly as the pre-CALL-1 code wrote it (no solo / exmem / personal keys)
        tag.put("cos", cos);
        ListTag inv = new ListTag();
        CompoundTag i1 = new CompoundTag();
        i1.putUUID("p", UUID.randomUUID());
        i1.putUUID("c", old.id);
        inv.add(i1);
        tag.put("inv", inv);
        check(!tag.contains("personal") && !old.save().contains("solo"), "migration_fixture_is_old_format");

        CompanySavedData d = CompanySavedData.load(tag);
        CompanyProfile pf = d.byPlayer(f), p1 = d.byPlayer(m1), p2 = d.byPlayer(m2);
        check(d.companies.size() == 3 && pf != null && p1 != null && p2 != null && pf != p1 && p1 != p2 && pf != p2, "migration_one_profile_each");
        check(pf.id.equals(old.id) && pf.solo && pf.members.equals(List.of(f)) && pf.exMembers.containsAll(List.of(m1, m2)), "migration_founder_keeps_old_profile");
        check(pf.contracts.size() == 1 && pf.contracts.get(0).id.equals(cargo.id), "migration_other_contracts_stay_with_founder");
        check(p1.contracts.size() == 1 && p1.contracts.get(0).id.equals(bombC.id) && StrikeRules.debt(p1.contracts) == StrikeConfig.PENALTY_TIMEOUT,
                "migration_bomb_and_debt_follow_acceptor");
        check(StrikeRules.debt(pf.contracts) == 0 && StrikeRules.debt(p2.contracts) == 0, "migration_debt_not_duplicated");
        check(p1.tradeRep == 30 && p2.tradeRep == 30 && pf.tradeRep == 30 && p2.dayNetProfit == 10 && p2.dayId == 20400, "migration_rep_and_cap_inherited");
        check(d.invites.isEmpty() && d.isDirty(), "migration_invites_cleared_and_saved");
        CompoundTag saved = d.save(new CompoundTag());
        check(saved.getBoolean("personal"), "migration_marks_personal");
        boolean oneMember = true;
        ListTag list = saved.getList("cos", 10);
        for (int i = 0; i < list.size(); i++) if (list.getCompound(i).getList("mem", 10).size() != 1) oneMember = false;
        check(oneMember, "migration_saved_profiles_one_member_each (old jar reads them as one-man companies)");
        CompanySavedData again = CompanySavedData.load(saved);
        check(again.companies.size() == 3 && again.migrateToPersonal() == 0 && again.byPlayer(m1).contracts.size() == 1, "migration_idempotent");
        // an old save that is already one-man companies stays exactly as it is (only marked solo)
        CompanyProfile lone = new CompanyProfile(UUID.randomUUID());
        lone.founderId = m2;
        lone.members.add(m2);
        lone.tradeRep = 7;
        CompoundTag t2 = new CompoundTag();
        ListTag c2 = new ListTag();
        c2.add(lone.save());
        t2.put("cos", c2);
        CompanySavedData d2 = CompanySavedData.load(t2);
        check(d2.companies.size() == 1 && d2.byPlayer(m2).id.equals(lone.id) && d2.byPlayer(m2).tradeRep == 7, "migration_one_man_company_kept");
    }

    static void texts(Path root) throws Exception {
        // Source/resource checks (the client screen and the lang files are not Java the stand-ins can run).
        Path res = root.resolve("src/main/resources");
        String zh = Files.readString(res.resolve("assets/radaraddon/lang/zh_cn.json"));
        String en = Files.readString(res.resolve("assets/radaraddon/lang/en_us.json"));
        check(zh.contains("\"block.radaraddon.company_hall\": \"呼叫电台\"") && zh.contains("\"item.radaraddon.company_hall\": \"呼叫电台\""), "text_zh_call_radio");
        check(en.contains("\"block.radaraddon.company_hall\": \"Call Radio\"") && en.contains("\"item.radaraddon.company_hall\": \"Call Radio\""), "text_en_call_radio");
        String mod = Files.readString(root.resolve("src/main/java/com/yourname/radaraddon/RadarAddonMod.java"));
        check(mod.contains("BLOCKS.register(\"company_hall\"") && mod.contains("\"company_hall\", () -> new BlockItem"), "text_registry_id_unchanged");
        String screen = Files.readString(root.resolve("src/main/java/com/yourname/radaraddon/client/screen/CompanyHallScreen.java"));
        check(screen.contains("本日暂无任务，请等待下一次自动刷新") && !screen.contains("先在电台成立") && !screen.contains("成立公司") && screen.contains("\"呼叫电台\""),
                "text_screen_empty_hint_and_title");
        List<String> hits = new ArrayList<>();
        try (Stream<Path> files = Stream.concat(Files.walk(root.resolve("src/main/java")), Files.walk(res))) {
            for (Path p : (Iterable<Path>) files::iterator) {
                String n = p.toString();
                if (!Files.isRegularFile(p) || !(n.endsWith(".java") || n.endsWith(".json"))) continue;
                for (String line : Files.readAllLines(p)) {
                    String l = line.trim();
                    if (l.startsWith("*") || l.startsWith("/**") || l.startsWith("//")) continue;
                    if (l.contains("公司电台") && !l.contains("原公司电台")) hits.add(p.getFileName() + ": " + l);
                }
            }
        }
        check(hits.isEmpty(), "text_no_company_radio_left " + hits);
    }
}
