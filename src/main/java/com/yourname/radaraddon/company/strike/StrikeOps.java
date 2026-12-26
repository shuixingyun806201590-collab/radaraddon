package com.yourname.radaraddon.company.strike;

import com.yourname.radaraddon.RadarAddonMod;
import com.yourname.radaraddon.campaign.CampaignStrikeSite;
import com.yourname.radaraddon.campaign.CampaignStrikeSites;
import com.yourname.radaraddon.company.CompanyContract;
import com.yourname.radaraddon.company.CompanyOffer;
import com.yourname.radaraddon.company.CompanyOps;
import com.yourname.radaraddon.company.CompanyProfile;
import com.yourname.radaraddon.company.CompanySavedData;
import com.yourname.radaraddon.shipyard.ChequeCurrency;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import java.util.UUID;

/**
 * 轰炸合同的服务端流程：offer 生成、接单、爆炸记录、到期/达量结算、电台结算、照片发放。
 * 全部在服务端线程调用。
 */
public final class StrikeOps {

    public static final String ITEM_TAG = "StrikePhoto";

    private StrikeOps() {}

    // ------------------------------------------------------------------ offers / 接单

    /** 每日轰炸单：不依赖 TAOV。返回是否加了 offer。 */
    public static boolean addOffers(MinecraftServer server, CompanyProfile p) {
        if (server == null || p == null) return false;
        ServerLevel ow = server.overworld();
        List<CampaignStrikeSite> sites = CampaignStrikeSites.builtSites(ow);
        if (sites.isEmpty()) return false;
        Random rng = new Random(p.dayId * 0x2545F4914F6CDD1DL ^ p.id.getMostSignificantBits() ^ 0x5717L);
        List<CampaignStrikeSite> pool = new ArrayList<>(sites);
        int n = Math.min(StrikeConfig.STRIKE_OFFERS, pool.size());
        for (int i = 0; i < n; i++) {
            CampaignStrikeSite site = pool.remove(rng.nextInt(pool.size()));
            StrikeTarget t = StrikeTargetPicker.pick(site.slot, site.name, site.x, site.z, site.radius,
                    site.zoneX, site.zoneZ, site.zoneNames, site.zoneTags, rng.nextLong());
            CompanyOffer o = new CompanyOffer(UUID.randomUUID(), CompanyContract.Kind.BOMB,
                    0L, 0L, site.slot, 0L, "", 0, StrikeScoring.reward(StrikeGrade.A, 1.0), (int) StrikeConfig.REQUIRED_YIELD,
                    (int) (StrikeConfig.DURATION_TICKS / 20L), "", "", t.label(), true);
            o.strike = t;
            p.offers.add(o);
        }
        return n > 0;
    }

    public static int debt(CompanyProfile p) {
        return StrikeRules.debt(p.contracts);
    }

    public static int activeStrikes(CompanyProfile p) {
        return StrikeRules.activeStrikes(p.contracts);
    }

    /** 接任何合同前：有轰炸欠款就拒绝；接轰炸单时再看同时进行数。null = 可以接。 */
    public static String acceptCheck(CompanyProfile p, CompanyOffer offer) {
        return StrikeRules.acceptCheck(p.contracts, offer);
    }

    /** acceptOffer 建好合同后调用：挂上轰炸数据并开始拍照。 */
    public static void start(ServerPlayer player, CompanyProfile p, CompanyContract c, CompanyOffer offer) {
        ServerLevel ow = player.server.overworld();
        long now = ow.getGameTime();
        c.strike = StrikeContractData.start(offer.strike, now, player.getUUID());
        StrikePhotoService.request(ow, p.id, c.id, offer.strike, now);
        recount(player.server);
        player.displayClientMessage(Component.literal("§6侦察机已起飞拍摄「" + offer.strike.label() + "」，照片冲洗好会送到背包"), false);
    }

    // ------------------------------------------------------------------ 爆炸

    /**
     * 一次炸弹爆炸（世界坐标）。owner 可为 null（认不出投弹人）：此时看各进行中合同的接单人是否在附近（StrikeRules.attribute）。
     * 计入的弹给接单人动作栏提示；目标附近没计入的爆炸写一行原因日志（限频），用户 11-09“投掷了炸弹 进度怎么没有涨”。
     */
    static void onBlast(ServerLevel level, double x, double z, double power, UUID owner) {
        MinecraftServer server = level.getServer();
        CompanySavedData data = CompanySavedData.get(level);
        long now = server.overworld().getGameTime();
        boolean dirty = false;
        String why = null;
        for (CompanyProfile p : data.companies.values()) {
            for (CompanyContract c : p.contracts) {
                if (c.kind != CompanyContract.Kind.BOMB || c.strike == null || !c.active()) continue;
                StrikeContractData d = c.strike;
                double fromBox = d.target.horizontalDistanceToCenter(x, z);
                if (fromBox > d.target.recordRadius + 200) continue;   // 不是这张合同附近的爆炸
                if (!StrikeScoring.inRecordRange(d.target, x, z)) {
                    why = "离目标框心 " + Math.round(fromBox) + " 格，超出 " + Math.round(d.target.recordRadius) + " 格";
                    continue;
                }
                ServerPlayer acc = d.acceptedBy == null ? null : server.getPlayerList().getPlayer(d.acceptedBy);
                double accDist = Double.POSITIVE_INFINITY;
                if (acc != null) {
                    net.minecraft.world.phys.Vec3 ap = com.yourname.radaraddon.campaign.CampaignIntel.playerPos(acc);
                    accDist = Math.hypot(ap.x - x, ap.z - z);
                }
                UUID who = StrikeRules.attribute(owner, d.acceptedBy, accDist);
                if (who == null) {
                    why = "认不出投弹人，接单人也不在爆点 " + (int) StrikeConfig.FALLBACK_REACH + " 格内";
                    continue;
                }
                CompanyProfile wp = data.byPlayer(who);
                if (!StrikeRules.creditable(d, who, wp == p && p.isMember(who))) {
                    why = "不是接单人本人投的弹";
                    continue;
                }
                boolean reachedBefore = d.reachedTick >= 0;
                if (!d.record(x, z, power, now)) {
                    why = "合同已过期或已结算";
                    continue;
                }
                c.progress = (int) Math.round(d.delivered);
                dirty = true;
                if (acc != null) {
                    double cr = StrikeScoring.credit(d.target, x, z);
                    acc.displayClientMessage(Component.literal(String.format("§6轰炸计入 +%.0f · %s · 已投 %.0f/%.0f",
                            power, cr >= 1 ? "§a框内§6" : cr > 0 ? "§e框边§6" : "§c框外§6", d.delivered, StrikeConfig.REQUIRED_YIELD)), true);
                }
                if (!reachedBefore && d.reachedTick >= 0) {
                    notifyMembers(server, p, "§6轰炸当量已达标（" + c.progress + "），"
                            + (StrikeConfig.SETTLE_GRACE_TICKS / 20) + " 秒后结算");
                }
            }
        }
        if (dirty) data.setDirty();
        else if (why != null) diagnose(level, x, z, why);
    }

    private static long lastDiag;
    /** settle 时记下接单人，tick 末尾推一次快照（地图上的目标随之消失）。 */
    private static final java.util.Set<UUID> PUSH_LATER = new java.util.LinkedHashSet<>();

    /** 用户 11-10：把电台快照（轻量，不带照片字节）推给接单人，让客户端的地图目标（Xaero）跟上；不在线就算了。 */
    public static void pushSync(MinecraftServer server, UUID player) {
        if (server == null || player == null) return;
        ServerPlayer sp = server.getPlayerList().getPlayer(player);
        if (sp != null) com.yourname.radaraddon.network.CompanyHallActionPacket.sync(sp, false);
    }

    /** 目标附近一次爆炸没计入：写一行原因（每秒最多一行）。 */
    static void diagnose(ServerLevel level, double x, double z, String why) {
        long now = level.getGameTime();
        if (now - lastDiag < 20) return;
        boolean nearTarget = false;   // only blasts near a running bombing contract's box are worth a line
        for (CompanyProfile p : CompanySavedData.get(level).companies.values())
            for (CompanyContract c : p.contracts)
                if (c.kind == CompanyContract.Kind.BOMB && c.strike != null && c.active()
                        && c.strike.target.horizontalDistanceToCenter(x, z) <= c.strike.target.recordRadius + 200) nearTarget = true;
        if (!nearTarget) return;
        lastDiag = now;
        RadarAddonMod.LOGGER.info("[Strike] blast at {},{} not counted: {}", Math.round(x), Math.round(z), why);
    }

    // ------------------------------------------------------------------ 每秒

    /** CompanyEvents 每 20 tick。 */
    public static void tick(MinecraftServer server) {
        ServerLevel ow = server.overworld();
        CompanySavedData data = CompanySavedData.get(ow);
        long now = ow.getGameTime();
        int active = 0;
        java.util.Set<Integer> towns = new java.util.HashSet<>();   // STRIKE-2: towns being bombed for a contract (their flak fires)
        boolean dirty = false;
        for (CompanyProfile p : data.companies.values()) {
            for (CompanyContract c : p.contracts) {
                if (c.kind != CompanyContract.Kind.BOMB || c.strike == null) continue;
                StrikeContractData d = c.strike;
                // user 11-09: a contract on a town that is not really built (marked built, nothing on the ground) is void, no fine
                if (c.active() && !d.settled && d.delivered <= 0 && !CampaignStrikeSites.validTarget(ow, d.target.slot)) {
                    c.failed = true;
                    c.claimed = true;
                    dirty = true;
                    notifyMembers(server, p, "§e轰炸合同「" + d.target.label() + "」作废：目标城镇并未实际建成（不罚款、不扣声望）");
                    pushSync(server, d.acceptedBy);
                    continue;
                }
                if (c.active()) {
                    if (d.due(now)) {
                        settle(server, p, c, now, false);
                        dirty = true;
                    } else {
                        active++;
                        towns.add(d.target.slot);
                    }
                }
                if (!c.claimed && d.photoState == StrikeContractData.PHOTO_PENDING && !StrikePhotoService.busy(c.id)) {
                    StrikePhotoService.request(ow, p.id, c.id, d.target, d.startTick);
                }
                if (!c.claimed && d.photoState == StrikeContractData.PHOTO_READY && !d.photoGiven && d.acceptedBy != null) {
                    ServerPlayer sp = server.getPlayerList().getPlayer(d.acceptedBy);
                    if (sp != null) {
                        giveItem(sp, c);
                        d.photoGiven = true;
                        dirty = true;
                    }
                }
            }
        }
        if (!PUSH_LATER.isEmpty()) {
            List<UUID> us = new ArrayList<>(PUSH_LATER);
            PUSH_LATER.clear();
            for (UUID u : us) pushSync(server, u);
        }
        StrikeHooks.setActive(active);
        com.yourname.radaraddon.campaign.CampaignStrikeFlak.setTowns(towns);
        if (dirty) data.setDirty();
    }

    static void recount(MinecraftServer server) {
        CompanySavedData data = CompanySavedData.get(server.overworld());
        int n = 0;
        for (CompanyProfile p : data.companies.values()) n += activeStrikes(p);
        StrikeHooks.setActive(n);
    }

    private static void settle(MinecraftServer server, CompanyProfile p, CompanyContract c, long now, boolean abandon) {
        StrikeResult r = c.strike.settle(now, abandon);
        if (c.strike.acceptedBy != null) PUSH_LATER.add(c.strike.acceptedBy);
        c.completed = true;
        c.failed = r.grade.penalty();
        c.progress = (int) Math.round(c.strike.delivered);
        p.tradeRep = clampRep(p.tradeRep + r.rep);   // 声望在结算时就定（罚款拖着不交也照扣）
        String head = "§6轰炸结算「" + c.strike.target.label() + "」：" + r.grade.zh()
                + String.format("  框内 %.0f%%  CEP %.0f 格  当量 %.0f/%.0f", r.hitRatio * 100, r.cep, r.delivered,
                StrikeConfig.REQUIRED_YIELD);
        String tail = r.payout >= 0 ? "，回电台合同页领 " + r.payout + " 券" : "，罚款 " + (-r.payout) + " 券（回电台结清）";
        notifyMembers(server, p, head + tail);
        if(!abandon && r.payout>0)
            com.yourname.radaraddon.campaign.FieldDispatchData.urgent(server.overworld(),"special",
                    "轰炸行动完成，战果评级为 "+r.grade.zh());
        else if(!abandon && c.failed && now>=c.strike.deadlineTick)
            com.yourname.radaraddon.campaign.FieldDispatchData.hit(server.overworld(),"missed");
        recount(server);
    }

    // ------------------------------------------------------------------ 电台操作

    public static String claim(ServerPlayer player, CompanyProfile p, CompanyContract c) {
        StrikeContractData d = c.strike;
        if (d == null) {
            c.failed = true;
            c.claimed = true;
            return "§c轰炸合同数据缺失，已作废";
        }
        if (c.claimed) return "§e已结清";
        long now = player.server.overworld().getGameTime();
        if (!d.settled) {
            if (!d.due(now)) {
                StrikeResult live = d.live();
                return String.format("§e轰炸进行中：当量 %.0f/%.0f  框内 %.0f%%  剩余 %s", live.delivered,
                        StrikeConfig.REQUIRED_YIELD, live.hitRatio * 100, clock(d.remaining(now)));
            }
            settle(player.server, p, c, now, false);
        }
        long dayNow=System.currentTimeMillis();
        com.yourname.radaraddon.campaign.DispatchFront.expireOffers(player.server.overworld(),p,dayNow);
        p.ensureDay(dayNow);
        int room = Math.max(0, CompanyOps.dailyCap(p.tradeRep) - p.dayNetProfit);
        // user 11-09 "我身上有钱为什么不能结清": fines are paid like ship purchases - the shipyard balance (货款余额) first, then
        // the cheques in the backpack (ChequeCurrency.payable/pay); the old code looked at backpack cheques only
        com.yourname.radaraddon.shipyard.ShipYardSavedData yard = com.yourname.radaraddon.shipyard.ShipYardSavedData.get(player.server);
        com.yourname.radaraddon.shipyard.PlayerYardProfile account = yard.profile(player.getUUID());
        int balance = (int) Math.min(Integer.MAX_VALUE, ChequeCurrency.payable(account, player));
        StrikeClaim cl = d.claim(balance, room);
        String msg;
        if (d.result.payout > 0) {
            if (cl.give > 0) {
                ChequeCurrency.giveChequePoints(player, cl.give);
                if (StrikeConfig.OBEY_DAILY_CAP) p.dayNetProfit += cl.give;   // 不受封顶时也不占其他合同的封顶额度
            }
            msg = "§a轰炸「" + d.result.grade.zh() + "」+" + cl.give + " 券"
                    + (cl.give < d.result.payout ? "（已触日封顶）" : "") + " 声望 " + p.tradeRep;
        } else {
            if (cl.take > 0) {
                if (!ChequeCurrency.pay(account, player, cl.take)) return "§c扣券失败，请整理背包后再试";
                yard.setDirty();
            }
            d.debt = cl.debtLeft;
            msg = cl.finished
                    ? "§a轰炸「" + d.result.grade.zh() + "」罚款已结清（扣 " + cl.take + " 券，先扣货款余额再扣背包支票）"
                    : "§c已扣 " + cl.take + " 券，仍欠 " + cl.debtLeft + " 券（货款余额和背包支票都用完了）；结清前不能接新合同";
        }
        if (cl.finished) c.claimed = true;
        CompanySavedData.get(player.serverLevel()).setDirty();
        return msg;
    }

    public static String abandon(ServerPlayer player, CompanyProfile p, CompanyContract c) {
        StrikeContractData d = c.strike;
        if (d == null || c.claimed) return "§e已结束";
        // user 11-09: 「放弃」 on a fined contract used to answer only "罚款未结清，不能放弃": it now pays the fine (same as 「结算」)
        if (d.settled) return claim(player, p, c);
        settle(player.server, p, c, player.server.overworld().getGameTime(), true);
        CompanySavedData.get(player.serverLevel()).setDirty();
        // user 11-09 "那你放弃的时候就结算了啊": abandoning settles AND pays in the same click (fine taken, or pay handed over)
        return "§e已放弃轰炸合同，按到期结算：" + d.result.grade.zh() + " · " + claim(player, p, c);
    }

    /** 电台「补领照片」：照片已冲洗好就再发一张（照片不值钱，不限次数但一次一张）。 */
    public static String givePhotoAgain(ServerPlayer player, CompanyProfile p, CompanyContract c) {
        if (c == null || c.kind != CompanyContract.Kind.BOMB || c.strike == null) return "§c不是轰炸合同";
        StrikeContractData d = c.strike;
        if (d.photoState == StrikeContractData.PHOTO_FAILED) {
            d.photoState = StrikeContractData.PHOTO_PENDING;
            CompanySavedData.get(player.serverLevel()).setDirty();
            return "§e照片重拍中，稍后再领";
        }
        if (d.photoState != StrikeContractData.PHOTO_READY || StrikePhotoService.busy(c.id)) return "§e照片冲洗中，请稍候";
        // user 11-09 "照片什么也没有": a retake reads the chunks loaded now (fly over the town, then retake to see its real blocks)
        d.photoState = StrikeContractData.PHOTO_PENDING;
        d.photoGiven = false;
        StrikePhotoService.request(player.server.overworld(), p.id, c.id, d.target, d.startTick);
        CompanySavedData.get(player.serverLevel()).setDirty();
        return "§e侦察机重新拍摄（会用你附近已加载的真实地块），冲洗好送到背包";
    }

    static void photoReady(MinecraftServer server, StrikePhotoJob job) {
        CompanySavedData data = CompanySavedData.get(server.overworld());
        CompanyProfile p = data.byId(job.companyId);
        if (p == null) return;
        for (CompanyContract c : p.contracts) {
            if (!c.id.equals(job.contractId) || c.strike == null) continue;
            if (job.packed != null) {
                c.strike.photo = job.packed;
                c.strike.photoState = StrikeContractData.PHOTO_READY;
                RadarAddonMod.LOGGER.info("[Strike] recon photo for {} (town slot {}, box centre {},{}) ready: {} bytes, {} loaded chunks; {}; {}",
                        c.strike.target.label(), c.strike.target.slot, Math.round(c.strike.target.cx), Math.round(c.strike.target.cz),
                        job.packed.length, job.collector.loadedChunks, job.planNote, job.stats);
            } else {
                c.strike.photoState = StrikeContractData.PHOTO_FAILED;
                RadarAddonMod.LOGGER.warn("[Strike] recon photo for {} failed: {}", c.strike.target.label(), job.error);
            }
            data.setDirty();
        }
    }

    // ------------------------------------------------------------------ 物品

    public static ItemStack photoItem(CompanyContract c) {
        ItemStack st = new ItemStack(RadarAddonMod.RECON_PHOTO.get());
        CompoundTag tag = new CompoundTag();
        StrikeContractData d = c.strike;
        tag.putUUID("cid", c.id);
        tag.put("t", d.target.save());
        tag.putByteArray("photo", d.photo);
        tag.putString("film", d.target.filmCode());
        tag.putString("date", d.dateText());
        st.getOrCreateTag().put(ITEM_TAG, tag);
        return st;
    }

    private static void giveItem(ServerPlayer sp, CompanyContract c) {
        ItemStack st = photoItem(c);
        if (!sp.getInventory().add(st)) sp.drop(st, false);
        sp.displayClientMessage(Component.literal("§6侦察照片「" + c.strike.target.label() + "」已送到，右键查看"), false);
    }

    // ------------------------------------------------------------------ 工具

    public static String clock(long ticks) {
        long s = Math.max(0, ticks / 20L);
        return String.format("%d:%02d:%02d", s / 3600, (s / 60) % 60, s % 60);
    }

    private static int clampRep(int v) {
        return Math.max(0, Math.min(100, v));
    }

    private static void notifyMembers(MinecraftServer server, CompanyProfile p, String msg) {
        for (UUID u : p.members) {
            ServerPlayer sp = server.getPlayerList().getPlayer(u);
            if (sp != null) sp.displayClientMessage(Component.literal(msg), false);
        }
    }
}
