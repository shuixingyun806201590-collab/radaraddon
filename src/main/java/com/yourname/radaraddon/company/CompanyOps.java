package com.yourname.radaraddon.company;

import com.yourname.radaraddon.company.strike.StrikeConfig;
import com.yourname.radaraddon.company.strike.StrikeOps;
import com.yourname.radaraddon.compat.taov.TaovFactionBridge;
import com.yourname.radaraddon.economy.CommodityIds;
import com.yourname.radaraddon.economy.MarketConfig;
import com.yourname.radaraddon.shipyard.ChequeCurrency;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import java.util.UUID;

public final class CompanyOps {

    public static final double HALL_RANGE = 16.0;
    public static final double DELIVERY_RANGE = 128.0;
    public static final double HOLD_RANGE = TaovFactionBridge.ISLAND_RANGE;
    public static final double SWEEP_RANGE = TaovFactionBridge.AFFECT_RANGE;
    public static final int MAX_MEMBERS = 16;
    public static final int OFFER_COOLDOWN_MS = 60_000;
    public static final int HOLD_SEC = 180;
    public static final int CONTRACT_TTL_MS = 45 * 60 * 1000;

    private CompanyOps() {}

    public static CompanySnapshot snapshot(ServerPlayer player) {
        CompanySnapshot s = new CompanySnapshot();
        s.gameTime = player.server.overworld().getGameTime();
        s.taovOk = TaovFactionBridge.available();
        s.chequePoints = ChequeCurrency.balanceInInventory(player.getInventory());
        CompanySavedData data = CompanySavedData.get(player.serverLevel());
        CompanyProfile p = data.byPlayer(player.getUUID());
        UUID invite = data.invites.get(player.getUUID());
        if (invite != null) {
            CompanyProfile invCo = data.byId(invite);
            if (invCo != null) {
                s.invitePending = true;
                s.inviteName = invCo.name;
            }
        }
        if (p != null) {
            p.ensureDay(System.currentTimeMillis());
            ensureOffers(player, p);
            s.hasCompany = true;
            s.companyId = p.id;
            s.companyName = p.name;
            s.teamKey = p.teamKey;
            s.founderName = nameOf(player.server, p.founderId);
            s.members = 1 + countExtra(p);
            s.tradeRep = p.tradeRep;
            s.treasury = p.treasury;
            s.dayNetProfit = p.dayNetProfit;
            s.dailyCap = dailyCap(p.tradeRep);
            s.maxActive = p.maxActiveContracts();
            s.activeCount = p.activeCount();
            if (p.founderId != null) s.memberNames.add(nameOf(player.server, p.founderId) + " §e★");
            for (UUID u : p.members) {
                if (p.founderId != null && p.founderId.equals(u)) continue;
                s.memberNames.add(nameOf(player.server, u));
            }
            s.offers.addAll(p.offers);
            for (CompanyContract c : p.contracts) {
                if (!c.claimed) s.contracts.add(c);
            }
        } else {
            s.dailyCap = dailyCap(0);
            s.maxActive = 1;
        }
        if (s.taovOk) {
            s.contacts.addAll(TaovFactionBridge.listContacts(player, TaovFactionBridge.CONTACT_RANGE));
        }
        return s;
    }

    public static String create(ServerPlayer player, String name) {
        if (player == null) return "§c无效玩家";
        CompanySavedData data = CompanySavedData.get(player.serverLevel());
        if (data.byPlayer(player.getUUID()) != null) return "§e你已经在一家公司里";
        String team = TaovFactionBridge.teamKey(player);
        if (team != null && !team.isBlank() && data.byTeam(team) != null) {
            return "§e本队已有公司（一队一家）";
        }
        String n = sanitize(name, player.getGameProfile().getName() + "商会");
        CompanyProfile p = new CompanyProfile(UUID.randomUUID());
        p.name = n;
        p.teamKey = team == null ? player.getUUID().toString() : team;
        p.founderId = player.getUUID();
        p.members.add(player.getUUID());
        p.ensureDay(System.currentTimeMillis());
        data.index(p);
        data.invites.remove(player.getUUID());
        data.setDirty();
        ensureOffers(player, p);
        return "§a已成立公司「" + p.name + "」";
    }

    public static String rename(ServerPlayer player, String name) {
        CompanyProfile p = requireFounder(player);
        if (p == null) return "§c只有创始人能改名";
        p.name = sanitize(name, p.name);
        CompanySavedData.get(player.serverLevel()).setDirty();
        return "§a已改名：" + p.name;
    }

    public static String invite(ServerPlayer player, String targetName) {
        CompanyProfile p = requireFounder(player);
        if (p == null) return "§c只有创始人能邀请";
        if (p.members.size() >= MAX_MEMBERS) return "§c成员已满（" + MAX_MEMBERS + "）";
        if (targetName == null || targetName.isBlank()) return "§c输入玩家名";
        ServerPlayer target = player.server.getPlayerList().getPlayerByName(targetName.trim());
        if (target == null) return "§c玩家不在线：" + targetName;
        if (target.getUUID().equals(player.getUUID())) return "§e不能邀请自己";
        CompanySavedData data = CompanySavedData.get(player.serverLevel());
        if (data.byPlayer(target.getUUID()) != null) return "§e对方已有公司";
        data.invites.put(target.getUUID(), p.id);
        data.setDirty();
        target.displayClientMessage(net.minecraft.network.chat.Component.literal(
                "§b「" + p.name + "」邀请你加入经纪公司，到公司电台接受"), false);
        return "§a已邀请 " + target.getGameProfile().getName();
    }

    public static String acceptInvite(ServerPlayer player) {
        CompanySavedData data = CompanySavedData.get(player.serverLevel());
        UUID cid = data.invites.get(player.getUUID());
        if (cid == null) return "§e没有待处理邀请";
        if (data.byPlayer(player.getUUID()) != null) return "§e你已经在一家公司里";
        CompanyProfile p = data.byId(cid);
        if (p == null) {
            data.invites.remove(player.getUUID());
            data.setDirty();
            return "§c公司已不存在";
        }
        if (p.members.size() >= MAX_MEMBERS) return "§c该公司已满员";
        p.members.add(player.getUUID());
        data.membership.put(player.getUUID(), p.id);
        data.invites.remove(player.getUUID());
        data.setDirty();
        return "§a已加入「" + p.name + "」";
    }

    public static String leave(ServerPlayer player) {
        CompanySavedData data = CompanySavedData.get(player.serverLevel());
        CompanyProfile p = data.byPlayer(player.getUUID());
        if (p == null) return "§e你不在任何公司";
        if (p.isFounder(player.getUUID())) return "§c创始人不能退出（一期不解散）";
        p.members.remove(player.getUUID());
        data.membership.remove(player.getUUID());
        data.setDirty();
        return "§a已退出「" + p.name + "」";
    }

    public static String refreshOffers(ServerPlayer player) {
        CompanyProfile p = requireMember(player);
        if (p == null) return "§e先成立或加入公司";
        long now = System.currentTimeMillis();
        if (now - p.lastOfferMs < OFFER_COOLDOWN_MS && !p.offers.isEmpty()) {
            return "§e合同板冷却中";
        }
        p.offers.clear();
        p.lastOfferMs = 0;
        ensureOffers(player, p);
        CompanySavedData.get(player.serverLevel()).setDirty();
        return "§a已刷新今日合同";
    }

    public static String acceptOffer(ServerPlayer player, UUID offerId) {
        CompanyProfile p = requireMember(player);
        if (p == null) return "§e先成立或加入公司";
        if (p.activeCount() >= p.maxActiveContracts()) {
            return "§e合同槽已满（当前 " + p.maxActiveContracts() + "）";
        }
        CompanyOffer offer = null;
        for (CompanyOffer o : p.offers) {
            if (o.id.equals(offerId)) { offer = o; break; }
        }
        if (offer == null) return "§c合同已过期，请刷新";
        String strikeErr = StrikeOps.acceptCheck(p, offer);
        if (strikeErr != null) return strikeErr;
        long now = System.currentTimeMillis();
        boolean bomb = offer.kind == CompanyContract.Kind.BOMB;
        CompanyContract c = new CompanyContract(
                UUID.randomUUID(), offer.kind, offer.fromIsland, offer.toIsland, offer.islandKey, offer.factionId,
                offer.itemId, offer.count, offer.bonusCheque, offer.kind == CompanyContract.Kind.HOLD
                        ? offer.holdSec * 20 : offer.required,
                // 轰炸单按游戏 tick 计时（StrikeContractData），这里的毫秒只作显示参考
                now, now + (bomb ? StrikeConfig.DURATION_TICKS * 50L : CONTRACT_TTL_MS),
                offer.fromName, offer.toName, offer.islandName, offer.risk,
                false, false, false, 0, 0);
        p.contracts.add(c);
        if (bomb) StrikeOps.start(player, p, c, offer);
        p.offers.remove(offer);
        p.pruneContracts();
        CompanySavedData.get(player.serverLevel()).setDirty();
        return "§a已接「" + kindZh(offer.kind) + "」：" + label(offer);
    }

    public static String abandon(ServerPlayer player, UUID contractId) {
        CompanyProfile p = requireMember(player);
        if (p == null) return "§e没有公司";
        CompanyContract c = find(p, contractId);
        if (c == null) return "§c合同不存在";
        if (c.claimed) return "§e已结束";
        if (c.kind == CompanyContract.Kind.BOMB) return StrikeOps.abandon(player, p, c);
        c.failed = true;
        c.claimed = true;
        p.tradeRep = Math.max(0, p.tradeRep - 1);
        CompanySavedData.get(player.serverLevel()).setDirty();
        return "§e已放弃合同，声望-1";
    }

    public static String complete(ServerPlayer player, UUID contractId) {
        CompanyProfile p = requireMember(player);
        if (p == null) return "§e没有公司";
        CompanyContract c = find(p, contractId);
        if (c == null) return "§c合同不存在";
        if (c.claimed) return "§e已领过";
        if (c.kind == CompanyContract.Kind.BOMB) return StrikeOps.claim(player, p, c);
        if (c.failed) {
            c.claimed = true;
            CompanySavedData.get(player.serverLevel()).setDirty();
            return "§c合同已失败";
        }
        long now = System.currentTimeMillis();
        if (now > c.expiresAtMs && !c.completed) {
            c.failed = true;
            c.claimed = true;
            p.tradeRep = Math.max(0, p.tradeRep - 1);
            CompanySavedData.get(player.serverLevel()).setDirty();
            return "§c合同已超时";
        }
        if (!c.completed) {
            String err = tryFinish(player, p, c);
            if (err != null) return err;
        }
        return pay(player, p, c);
    }

    public static String strikePhoto(ServerPlayer player, UUID contractId) {
        CompanyProfile p = requireMember(player);
        if (p == null) return "§e没有公司";
        return StrikeOps.givePhotoAgain(player, p, find(p, contractId));
    }

    public static void onAiDestroyed(ServerLevel sl, Object blackboard, Object destroyType, BlockPos pos) {
        if (sl == null || pos == null || blackboard == null) return;
        if (!TaovFactionBridge.available()) return;
        try {
            boolean friendly = (Boolean) blackboard.getClass().getField("isFriendly").get(blackboard);
            if (friendly) return;
            String type = String.valueOf(blackboard.getClass().getField("type").get(blackboard));
            if (type == null || !type.contains("ship")) return;
            String dtype = destroyType == null ? "" : String.valueOf(destroyType);
            if (!dtype.contains("NO_MASS")) return;
            @SuppressWarnings("unchecked")
            java.util.Map<String, Double> contrib =
                    (java.util.Map<String, Double>) blackboard.getClass().getField("contribution").get(blackboard);
            CompanySavedData data = CompanySavedData.get(sl);
            boolean dirty = false;
            for (CompanyProfile p : data.companies.values()) {
                if (!creditTeam(p, contrib) && !memberNear(sl, p, pos, SWEEP_RANGE)) continue;
                for (CompanyContract c : p.contracts) {
                    if (!c.active() || c.kind != CompanyContract.Kind.SWEEP) continue;
                    BlockPos core = BlockPos.of(c.islandKey);
                    if (core.distManhattan(pos) > (int) SWEEP_RANGE) continue;
                    c.progress++;
                    if (c.progress >= Math.max(1, c.required)) c.completed = true;
                    dirty = true;
                    notifyMembers(sl, p, "§b清剿进度 " + c.progress + "/" + c.required + " · " + c.islandName);
                }
            }
            if (dirty) data.setDirty();
        } catch (Throwable ignored) {}
    }

    public static void tickHolds(MinecraftServer server) {
        if (server == null) return;
        ServerLevel sl = server.overworld();
        CompanySavedData data = CompanySavedData.get(sl);
        long now = System.currentTimeMillis();
        boolean dirty = false;
        for (CompanyProfile p : data.companies.values()) {
            p.ensureDay(now);
            for (CompanyContract c : p.contracts) {
                if (!c.active()) continue;
                if (c.kind == CompanyContract.Kind.BOMB) continue;   // StrikeOps.tick 按游戏 tick 管
                if (now > c.expiresAtMs) {
                    c.failed = true;
                    dirty = true;
                    continue;
                }
                if (c.kind != CompanyContract.Kind.HOLD) continue;
                if (!TaovFactionBridge.islandFactionStill(sl, c.islandKey, c.factionId)) {
                    c.failed = true;
                    dirty = true;
                    notifyMembers(sl, p, "§c驻守失败：「" + c.islandName + "」易主");
                    continue;
                }
                if (memberNearIsland(server, p, c.islandKey, HOLD_RANGE)) {
                    c.presenceTicks += 20;
                    if (c.presenceTicks >= Math.max(20, c.required)) {
                        c.completed = true;
                        notifyMembers(sl, p, "§a驻守完成：" + c.islandName + "，回大厅领奖");
                    }
                    dirty = true;
                }
            }
        }
        if (dirty) data.setDirty();
    }

    static void ensureOffers(ServerPlayer player, CompanyProfile p) {
        p.ensureDay(System.currentTimeMillis());
        if (!p.offers.isEmpty()) return;
        // STRIKE-1：轰炸单不依赖 TAOV（目标是战役城市）
        boolean strikes = StrikeOps.addOffers(player.server, p);
        if (strikes) {
            p.lastOfferMs = System.currentTimeMillis();
            CompanySavedData.get(player.serverLevel()).setDirty();
        }
        if (!TaovFactionBridge.available()) return;
        List<TaovFactionBridge.Contact> contacts =
                TaovFactionBridge.listContacts(player, TaovFactionBridge.CONTACT_RANGE);
        if (contacts.size() < 2) return;
        Random rng = new Random(p.dayId ^ p.id.getLeastSignificantBits());
        int cargoN = p.tradeRep >= 40 ? 4 : (p.tradeRep >= 15 ? 3 : 2);
        int count = p.tradeRep >= 40 ? 3 : (p.tradeRep >= 15 ? 2 : 1);
        List<TaovFactionBridge.Contact> pool = new ArrayList<>(contacts);
        for (int i = 0; i < cargoN && pool.size() >= 2; i++) {
            TaovFactionBridge.Contact a = pool.get(rng.nextInt(pool.size()));
            TaovFactionBridge.Contact b = pool.get(rng.nextInt(pool.size()));
            if (a.islandKey() == b.islandKey()) {
                i--;
                continue;
            }
            String item = TaovFactionBridge.pickCargoId(a);
            int dist = TaovFactionBridge.chebyshevIslands(a.islandKey(), b.islandKey());
            boolean risk = a.war() || b.war();
            int bonus = cargoBonus(dist, count, risk, a.level());
            p.offers.add(new CompanyOffer(UUID.randomUUID(), CompanyContract.Kind.CARGO,
                    a.islandKey(), b.islandKey(), b.islandKey(), b.factionId(),
                    item, count, bonus, count, 0,
                    a.name(), b.name(), b.name(), risk));
        }
        TaovFactionBridge.Contact def = contacts.get(0);
        for (TaovFactionBridge.Contact c : contacts) {
            if (c.war()) { def = c; break; }
        }
        int sweepReq = def.war() ? 3 : 2;
        int sweepBonus = sweepBonus(def.level(), def.war());
        p.offers.add(new CompanyOffer(UUID.randomUUID(), CompanyContract.Kind.SWEEP,
                0L, 0L, def.islandKey(), def.factionId(),
                "", 0, sweepBonus, sweepReq, 0,
                "", "", def.name(), def.war()));
        int holdBonus = holdBonus(def.level(), def.war());
        p.offers.add(new CompanyOffer(UUID.randomUUID(), CompanyContract.Kind.HOLD,
                0L, 0L, def.islandKey(), def.factionId(),
                "", 0, holdBonus, HOLD_SEC * 20, HOLD_SEC,
                "", "", def.name(), def.war()));
        p.lastOfferMs = System.currentTimeMillis();
        CompanySavedData.get(player.serverLevel()).setDirty();
    }

    private static String tryFinish(ServerPlayer player, CompanyProfile p, CompanyContract c) {
        if (c.kind == CompanyContract.Kind.CARGO) {
            if (!TaovFactionBridge.isNearIsland(player, c.toIsland, DELIVERY_RANGE)) {
                return "§e请把货开到「" + c.toName + "」附近（约 " + (int) DELIVERY_RANGE + " 格）再验收";
            }
            if (!takeStock(player, c.itemId, Math.max(1, c.count), c.fromIsland)) {
                return "§e背包缺少「" + CommodityIds.displayName(c.itemId) + "」×" + Math.max(1, c.count)
                        + "（优先核销从出发岛买来的货）";
            }
            c.completed = true;
            c.progress = c.count;
            TaovFactionBridge.bumpFriendliness(player.serverLevel(), player, c.toIsland, 0.004);
            return null;
        }
        if (c.kind == CompanyContract.Kind.SWEEP) {
            if (c.progress < Math.max(1, c.required)) {
                return "§e清剿未完成 " + c.progress + "/" + c.required + "（在岛影响范围内击沉敌对 AI 舰）";
            }
            c.completed = true;
            TaovFactionBridge.bumpFriendliness(player.serverLevel(), player, c.islandKey, 0.008);
            return null;
        }
        if (c.kind == CompanyContract.Kind.BOMB) {
            return "§e轰炸合同在合同页结算";
        }
        if (c.kind == CompanyContract.Kind.HOLD) {
            if (c.presenceTicks < Math.max(20, c.required)) {
                int need = Math.max(20, c.required);
                return "§e驻守进度 " + (c.presenceTicks / 20) + "/" + (need / 20) + " 秒（队员需在岛 " + (int) HOLD_RANGE + " 格内）";
            }
            if (!TaovFactionBridge.islandFactionStill(player.serverLevel(), c.islandKey, c.factionId)) {
                c.failed = true;
                return "§c岛屿已易主";
            }
            c.completed = true;
            TaovFactionBridge.bumpFriendliness(player.serverLevel(), player, c.islandKey, 0.006);
            return null;
        }
        return "§c未知合同";
    }

    private static String pay(ServerPlayer player, CompanyProfile p, CompanyContract c) {
        p.ensureDay(System.currentTimeMillis());
        int cap = dailyCap(p.tradeRep);
        int room = Math.max(0, cap - p.dayNetProfit);
        int pay = Math.min(c.bonusCheque, room);
        c.claimed = true;
        if (pay <= 0) {
            CompanySavedData.get(player.serverLevel()).setDirty();
            return "§e今日合同奖金已达上限（" + cap + " 券），合同仍算完成，声望照加";
        }
        ChequeCurrency.giveChequePoints(player, pay);
        p.dayNetProfit += pay;
        p.tradeRep = Math.min(100, p.tradeRep + (c.kind == CompanyContract.Kind.SWEEP ? 3 : 2));
        CompanySavedData.get(player.serverLevel()).setDirty();
        return "§a「" + kindZh(c.kind) + "」完成！+" + pay + " 券"
                + (pay < c.bonusCheque ? "（已触日封顶）" : "") + " 声望 " + p.tradeRep;
    }

    public static boolean takeStock(ServerPlayer player, String itemId, int amount, long fromIsland) {
        if (amount <= 0) return true;
        CommodityIds.StockDef def = CommodityIds.find(itemId);
        if (def == null) return false;
        Item item = CommodityIds.itemOf(def);
        if (item == null) return false;
        Inventory inv = player.getInventory();
        if (inv.countItem(item) < amount) return false;
        int left = amount;
        left -= drain(inv, item, left, true, fromIsland);
        if (left > 0) left -= drain(inv, item, left, false, fromIsland);
        return left == 0;
    }

    private static int drain(Inventory inv, Item item, int need, boolean preferOrigin, long fromIsland) {
        int took = 0;
        for (int i = 0; i < inv.getContainerSize() && took < need; i++) {
            ItemStack st = inv.getItem(i);
            if (st.isEmpty() || st.getItem() != item) continue;
            if (preferOrigin && !fromThisIsland(st, fromIsland)) continue;
            if (!preferOrigin && fromThisIsland(st, fromIsland)) continue;
            int n = Math.min(need - took, st.getCount());
            st.shrink(n);
            took += n;
        }
        return took;
    }

    private static boolean fromThisIsland(ItemStack st, long islandKey) {
        CompoundTag tag = st.getTag();
        if (tag == null || islandKey == 0L) return false;
        if (!tag.contains("TradePos")) return false;
        long pos = tag.getLong("TradePos");
        BlockPos trade = BlockPos.of(pos);
        BlockPos core = BlockPos.of(islandKey);
        return trade.distManhattan(core) <= TaovFactionBridge.ISLAND_RANGE * 2;
    }

    private static int cargoBonus(int dist, int count, boolean risk, int level) {
        int b = 12 + Math.min(28, dist / 250) + Math.max(0, count - 1) * 6 + Math.max(0, level - 1);
        if (risk) b = (int) (b * 1.3);
        return Math.max(10, Math.min(48, b));
    }

    private static int sweepBonus(int level, boolean war) {
        int b = 32 + level * 6;
        if (war) b = (int) (b * 1.2);
        return Math.max(28, Math.min(64, b));
    }

    private static int holdBonus(int level, boolean war) {
        int b = 24 + level * 5;
        if (war) b = (int) (b * 1.15);
        return Math.max(20, Math.min(50, b));
    }

    public static int dailyCap(int rep) {
        return MarketConfig.dailyProfitCap(rep);
    }

    private static CompanyProfile requireMember(ServerPlayer player) {
        return CompanySavedData.get(player.serverLevel()).byPlayer(player.getUUID());
    }

    private static CompanyProfile requireFounder(ServerPlayer player) {
        CompanyProfile p = requireMember(player);
        if (p == null || !p.isFounder(player.getUUID())) return null;
        return p;
    }

    private static CompanyContract find(CompanyProfile p, UUID id) {
        if (id == null) return null;
        for (CompanyContract c : p.contracts) if (c.id.equals(id)) return c;
        return null;
    }

    private static String sanitize(String name, String fallback) {
        String n = name == null ? "" : name.trim();
        if (n.isBlank()) n = fallback;
        if (n.length() > 24) n = n.substring(0, 24);
        return n;
    }

    public static String kindZh(CompanyContract.Kind k) {
        if (k == null) return "合同";
        return switch (k) {
            case CARGO -> "货运";
            case SWEEP -> "清剿";
            case HOLD -> "驻守";
            case BOMB -> "轰炸";
        };
    }

    private static String label(CompanyOffer o) {
        if (o.kind == CompanyContract.Kind.BOMB && o.strike != null) {
            return o.strike.label() + "  当量 " + o.required + "  奖" + o.bonusCheque;
        }
        if (o.kind == CompanyContract.Kind.CARGO) {
            return CommodityIds.displayName(o.itemId) + " ×" + o.count + "  " + o.fromName + " → " + o.toName
                    + "  奖" + o.bonusCheque;
        }
        return o.islandName + "  奖" + o.bonusCheque;
    }

    private static int countExtra(CompanyProfile p) {
        int n = 0;
        for (UUID u : p.members) {
            if (p.founderId == null || !p.founderId.equals(u)) n++;
        }
        return n;
    }

    private static String nameOf(MinecraftServer server, UUID id) {
        if (id == null || server == null) return "?";
        ServerPlayer sp = server.getPlayerList().getPlayer(id);
        if (sp != null) return sp.getGameProfile().getName();
        return id.toString().substring(0, 8);
    }

    private static boolean creditTeam(CompanyProfile p, java.util.Map<String, Double> contrib) {
        if (contrib == null || contrib.isEmpty()) return false;
        if (p.teamKey != null && contrib.containsKey(p.teamKey)) return true;
        for (UUID u : p.members) {
            if (contrib.containsKey(u.toString())) return true;
        }
        return p.founderId != null && contrib.containsKey(p.founderId.toString());
    }

    private static boolean memberNear(ServerLevel sl, CompanyProfile p, BlockPos pos, double range) {
        MinecraftServer server = sl.getServer();
        double r2 = range * range;
        for (UUID u : p.members) {
            ServerPlayer sp = server.getPlayerList().getPlayer(u);
            if (sp == null || sp.level() != sl) continue;
            if (sp.distanceToSqr(pos.getX() + 0.5, sp.getY(), pos.getZ() + 0.5) <= r2) return true;
        }
        return false;
    }

    private static boolean memberNearIsland(MinecraftServer server, CompanyProfile p, long islandKey, double range) {
        for (UUID u : p.members) {
            ServerPlayer sp = server.getPlayerList().getPlayer(u);
            if (sp == null) continue;
            if (TaovFactionBridge.isNearIsland(sp, islandKey, range)) return true;
        }
        return false;
    }

    private static void notifyMembers(ServerLevel sl, CompanyProfile p, String msg) {
        MinecraftServer server = sl.getServer();
        for (UUID u : p.members) {
            ServerPlayer sp = server.getPlayerList().getPlayer(u);
            if (sp != null) sp.displayClientMessage(net.minecraft.network.chat.Component.literal(msg), true);
        }
    }
}
