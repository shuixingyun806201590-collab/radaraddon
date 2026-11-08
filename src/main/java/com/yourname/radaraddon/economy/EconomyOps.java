package com.yourname.radaraddon.economy;

import com.yourname.radaraddon.shipyard.ChequeCurrency;
import com.yourname.radaraddon.shipyard.ShipYardSavedData;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.phys.AABB;

import java.util.List;
import java.util.UUID;

public final class EconomyOps {

    public static final double REGISTER_RANGE = 16.0;
    public static final double SCOUT_RANGE = 48.0;
    public static final double DELIVERY_RANGE = 48.0;
    public static final int SCOUT_BONUS = 4;
    public static final int DELIVERY_BONUS_BASE = 12;
    /** 交货完成时核销的货物件数 */
    public static final int DELIVERY_CARGO_UNITS = 1;
    public static final int WEEK_GOAL_DELIVERIES = 3;
    public static final int WEEK_GOAL_SCOUT = 2;
    public static final int WEEK_GOAL_KINDS = 2;
    public static final int WEEK_REWARD = 24;
    /** 每日仍可跑多趟侦察，但不能在目标港反复接取刷券。 */
    public static final int SCOUT_DAILY_LIMIT = 3;

    private EconomyOps() {}

    public static boolean canManageHarbor(ServerPlayer player, HarborSample h) {
        if (player == null || h == null) return false;
        if (player.hasPermissions(2)) return true;
        return h.ownerId != null && h.ownerId.equals(player.getUUID());
    }

    public static String registerNearbyHarbor(ServerPlayer player) {
        if (player == null || !(player.level() instanceof ServerLevel sl)) return "§c无效世界";
        if (!TaovTradeBridge.available()) return "§c需要安装 taov_core 才能登记港湾";

        EconomySavedData data = EconomySavedData.get(sl);
        BlockPos found = findHarborShopNear(sl, player.blockPosition(), REGISTER_RANGE);
        if (found == null) {
            return "§e附近 " + (int) REGISTER_RANGE + " 格内没有港湾商店（taov_core:harbor_shop）";
        }
        HarborSample existing = data.findHarborNear(sl.dimension(), found, 8);
        if (existing != null) {
            return "§e此处已登记：" + existing.name + " @" + existing.pos.getX() + "," + existing.pos.getZ();
        }
        if (data.harbors.size() >= EconomySavedData.MAX_HARBORS) {
            return "§c港湾登记已满（" + EconomySavedData.MAX_HARBORS + "），请先在看板移除旧点";
        }
        String name = "港湾#" + (data.harbors.size() + 1);
        HarborSample sample = new HarborSample(
                UUID.randomUUID(), name, sl.dimension(), found, System.currentTimeMillis(), player.getUUID());
        data.harbors.add(sample);
        data.setDirty();
        return "§a已登记 " + name + " @" + found.getX() + "," + found.getZ()
                + "（共 " + data.harbors.size() + " 站 · 仅你与管理可改）";
    }

    public static String unregisterHarbor(ServerPlayer player, UUID harborId) {
        EconomySavedData data = EconomySavedData.get(player.serverLevel());
        HarborSample h = data.findHarbor(harborId);
        if (h == null) return "§c港湾不存在";
        if (!canManageHarbor(player, h)) {
            return h.ownerId == null
                    ? "§c无主港湾仅管理员可移除"
                    : "§c仅登记者或管理员可移除";
        }
        data.harbors.remove(h);
        data.setDirty();
        return "§a已移除 " + h.name;
    }

    public static String renameHarbor(ServerPlayer player, UUID harborId, String name) {
        EconomySavedData data = EconomySavedData.get(player.serverLevel());
        HarborSample h = data.findHarbor(harborId);
        if (h == null) return "§c港湾不存在";
        if (!canManageHarbor(player, h)) {
            return h.ownerId == null
                    ? "§c无主港湾仅管理员可改名"
                    : "§c仅登记者或管理员可改名";
        }
        if (name == null || name.isBlank()) return "§c名称无效";
        h.name = name.length() > 24 ? name.substring(0, 24) : name.trim();
        data.setDirty();
        return "§a已命名：" + h.name;
    }

    /** 客户端提交的航线指纹，避免列表刷新后 index 错位。 */
    public static String routeKey(RouteSuggestion r) {
        if (r == null) return "";
        return r.itemId + "|" + r.buyHarborId + "|" + r.sellHarborId;
    }

    public static String acceptRouteAsContract(ServerPlayer player, int routeIndex, boolean delivery) {
        return acceptRouteAsContract(player, routeIndex, delivery, "");
    }

    public static String acceptRouteAsContract(ServerPlayer player, int routeIndex, boolean delivery, String routeKey) {
        ServerLevel sl = player.serverLevel();
        EconomySavedData data = EconomySavedData.get(sl);
        EconomyProfile profile = data.profile(player.getUUID());
        long now = System.currentTimeMillis();
        profile.ensureWeek(now);
        profile.ensureDay(now);

        if (profile.activeCount() >= profile.maxActiveContracts()) {
            return "§e合同槽已满（声望越高槽越多，当前 " + profile.maxActiveContracts() + "）";
        }

        List<RouteSuggestion> routes = PriceOracle.suggest(sl, data, profile.tradeRep);
        RouteSuggestion r = resolveRoute(routes, routeIndex, routeKey);
        if (r == null) return "§c航线无效，请刷新看板";
        if (!delivery) {
            int pendingScout = 0;
            for (TradeContract open : profile.contracts) {
                if (open.kind == TradeContract.Kind.SCOUT && !open.completed && !open.claimed) {
                    pendingScout++;
                }
            }
            int usedScout = profile.dayScoutCompleted + pendingScout;
            if (usedScout >= SCOUT_DAILY_LIMIT) {
                return "§e今日侦察额度已满（" + usedScout + "/"
                        + SCOUT_DAILY_LIMIT + "，含待完成合同）";
            }
            HarborSample origin = data.findHarbor(r.buyHarborId);
            if (origin == null) return "§c起运港湾已移除，请刷新看板";
            if (!origin.dim.equals(sl.dimension())
                    || player.distanceToSqr(origin.pos.getX() + 0.5, origin.pos.getY() + 0.5,
                    origin.pos.getZ() + 0.5) > SCOUT_RANGE * SCOUT_RANGE) {
                return "§e请先到起运港「" + origin.name + "」（" + (int) SCOUT_RANGE
                        + " 格内）接取侦察";
            }
        }

        int bonus = delivery
                ? DELIVERY_BONUS_BASE + Math.min(20, r.spread / 4) + (r.volatileRoute ? 4 : 0)
                : SCOUT_BONUS + (r.volatileRoute ? 2 : 0);

        TradeContract c;
        if (delivery) {
            c = new TradeContract(UUID.randomUUID(), TradeContract.Kind.DELIVERY, r.itemId,
                    r.buyHarborId, r.sellHarborId, System.currentTimeMillis(), bonus, false, false);
        } else {
            // 侦察：buyHarborId 存目标港（卖价侧），去确认高价
            c = new TradeContract(UUID.randomUUID(), TradeContract.Kind.SCOUT, r.itemId,
                    r.sellHarborId, r.buyHarborId, now, bonus, false, false);
        }
        profile.contracts.add(c);
        profile.contracts.removeIf(x -> x.claimed);
        while (profile.contracts.size() > 32) {
            profile.contracts.remove(0);
        }
        data.setDirty();
        String kind = delivery ? "交货" : "侦察";
        return "§a已接「" + kind + "」合同：" + r.itemName + " 奖金约 " + bonus + " 券";
    }

    private static RouteSuggestion resolveRoute(List<RouteSuggestion> routes, int routeIndex, String routeKey) {
        if (routeKey != null && !routeKey.isBlank()) {
            String[] p = routeKey.split("\\|", 3);
            if (p.length == 3) {
                for (RouteSuggestion r : routes) {
                    if (p[0].equals(r.itemId)
                            && p[1].equals(String.valueOf(r.buyHarborId))
                            && p[2].equals(String.valueOf(r.sellHarborId))) {
                        return r;
                    }
                }
            }
        }
        if (routeIndex >= 0 && routeIndex < routes.size()) return routes.get(routeIndex);
        return null;
    }

    public static String completeContract(ServerPlayer player, UUID contractId) {
        ServerLevel sl = player.serverLevel();
        EconomySavedData data = EconomySavedData.get(sl);
        EconomyProfile profile = data.profile(player.getUUID());
        long now = System.currentTimeMillis();
        profile.ensureWeek(now);
        profile.ensureDay(now);

        TradeContract c = null;
        for (TradeContract t : profile.contracts) {
            if (t.id.equals(contractId)) {
                c = t;
                break;
            }
        }
        if (c == null) return "§c合同不存在";
        if (c.claimed) return "§e奖金已领取";
        if (c.completed) {
            return claimBonus(player, data, profile, c, false);
        }

        if (c.kind == TradeContract.Kind.SCOUT) {
            if (profile.dayScoutCompleted >= SCOUT_DAILY_LIMIT) {
                return "§e今日侦察额度已满（" + SCOUT_DAILY_LIMIT + "），明日可继续";
            }
            HarborSample target = data.findHarbor(c.buyHarborId); // scout target stored in buyHarborId
            if (target == null) return "§c目标港湾已移除";
            if (!target.dim.equals(sl.dimension())) return "§c请到登记港湾所在维度";
            if (player.distanceToSqr(target.pos.getX() + 0.5, target.pos.getY() + 0.5, target.pos.getZ() + 0.5)
                    > SCOUT_RANGE * SCOUT_RANGE) {
                return "§e请靠近目标港湾（" + (int) SCOUT_RANGE + " 格内）再确认行情";
            }
            int price = PriceOracle.quoteAt(sl, target.pos, c.itemId);
            if (price < 0) return "§c无法读取行情（需要 taov_core）";
            c.completed = true;
            profile.tradeRep = Math.min(100, profile.tradeRep + 1);
            profile.weekScout++;
            profile.dayScoutCompleted++;
            data.setDirty();
            player.displayClientMessage(Component.literal(
                    "§b侦察确认：" + CommodityIds.displayName(c.itemId) + " 现价 §e" + price + "§b 券等价"), false);
            return claimBonus(player, data, profile, c, false);
        }

        // DELIVERY：靠近卖港 + 核销货物
        HarborSample sell = data.findHarbor(c.sellHarborId);
        if (sell == null) return "§c卖港已移除";
        if (!sell.dim.equals(sl.dimension())) return "§c请到卖港所在维度";
        if (player.distanceToSqr(sell.pos.getX() + 0.5, sell.pos.getY() + 0.5, sell.pos.getZ() + 0.5)
                > DELIVERY_RANGE * DELIVERY_RANGE) {
            return "§e请靠近卖港（" + (int) DELIVERY_RANGE + " 格）并带上货物，再到看板领取奖金";
        }
        if (!takeStock(player, c.itemId, DELIVERY_CARGO_UNITS)) {
            return "§e背包中没有足够「" + CommodityIds.displayName(c.itemId)
                    + "」（需核销 " + DELIVERY_CARGO_UNITS + " 件）";
        }
        c.completed = true;
        profile.tradeRep = Math.min(100, profile.tradeRep + 2);
        profile.weekDeliveries++;
        if (c.itemId != null && profile.weekItemKinds.add(c.itemId)) {
            profile.weekKindsTried = profile.weekItemKinds.size();
        }
        data.setDirty();
        return claimBonus(player, data, profile, c, true);
    }

    private static String claimBonus(ServerPlayer player, EconomySavedData data, EconomyProfile profile,
                                    TradeContract c, boolean cargoTaken) {
        if (c.claimed) return "§e已领过";
        c.claimed = true;
        ChequeCurrency.giveChequePoints(player, c.bonusCheque);
        data.setDirty();
        if (cargoTaken) {
            return "§a交货完成！核销 §e" + DELIVERY_CARGO_UNITS + "§a 件「"
                    + CommodityIds.displayName(c.itemId) + "」· 获得 §e" + c.bonusCheque + "§a 绿宝石券";
        }
        return "§a合同完成！获得 §e" + c.bonusCheque + "§a 绿宝石券";
    }

    public static String claimWeekReward(ServerPlayer player) {
        EconomySavedData data = EconomySavedData.get(player.serverLevel());
        EconomyProfile p = data.profile(player.getUUID());
        p.ensureWeek(System.currentTimeMillis());
        if (p.weekRewardClaimed) return "§e本周奖励已领";
        boolean ok = p.weekDeliveries >= WEEK_GOAL_DELIVERIES
                || (p.weekScout >= WEEK_GOAL_SCOUT && p.weekKindsTried >= WEEK_GOAL_KINDS);
        if (!ok) {
            return "§e周常未完成：交货 " + p.weekDeliveries + "/" + WEEK_GOAL_DELIVERIES
                    + " 或 侦察 " + p.weekScout + "/" + WEEK_GOAL_SCOUT
                    + " + 货种 " + p.weekKindsTried + "/" + WEEK_GOAL_KINDS;
        }
        p.weekRewardClaimed = true;
        p.tradeRep = Math.min(100, p.tradeRep + 3);
        ChequeCurrency.giveChequePoints(player, WEEK_REWARD);
        data.setDirty();
        return "§a周常完成！+" + WEEK_REWARD + " 券，声望+3";
    }

    public static void touchTradeIdentifier(ServerLevel level) {
        EconomySavedData data = EconomySavedData.get(level);
        int id = TaovTradeBridge.tradeIdentifier(level);
        if (id != 0 && data.lastTradeIdentifier != id) {
            data.lastTradeIdentifier = id;
            data.setDirty();
        }
    }

    /** 从背包移除指定件数的贸易货；不足则不改背包并返回 false。 */
    static boolean takeStock(ServerPlayer player, String itemId, int amount) {
        if (amount <= 0) return true;
        CommodityIds.StockDef def = CommodityIds.find(itemId);
        if (def == null) return false;
        Item item = CommodityIds.itemOf(def);
        if (item == null) return false;
        if (player.getInventory().countItem(item) < amount) return false;
        int left = amount;
        for (int i = 0; i < player.getInventory().getContainerSize() && left > 0; i++) {
            ItemStack st = player.getInventory().getItem(i);
            if (st.isEmpty() || st.getItem() != item) continue;
            int take = Math.min(left, st.getCount());
            st.shrink(take);
            left -= take;
        }
        return left == 0;
    }

    private static BlockPos findHarborShopNear(ServerLevel level, BlockPos center, double range) {
        int r = (int) Math.ceil(range);
        BlockPos.MutableBlockPos m = new BlockPos.MutableBlockPos();
        BlockPos best = null;
        double bestD = Double.MAX_VALUE;
        for (int dx = -r; dx <= r; dx++) {
            for (int dy = -4; dy <= 4; dy++) {
                for (int dz = -r; dz <= r; dz++) {
                    m.set(center.getX() + dx, center.getY() + dy, center.getZ() + dz);
                    if (!TaovTradeBridge.isHarborShop(level.getBlockState(m))) continue;
                    double d = center.distSqr(m);
                    if (d < bestD && d <= range * range) {
                        bestD = d;
                        best = m.immutable();
                    }
                }
            }
        }
        if (best != null) return best;
        // BE 兜底：扫描范围内区块
        AABB box = new AABB(center).inflate(range);
        int minCx = ((int) Math.floor(box.minX)) >> 4;
        int maxCx = ((int) Math.floor(box.maxX)) >> 4;
        int minCz = ((int) Math.floor(box.minZ)) >> 4;
        int maxCz = ((int) Math.floor(box.maxZ)) >> 4;
        for (int cx = minCx; cx <= maxCx; cx++) {
            for (int cz = minCz; cz <= maxCz; cz++) {
                net.minecraft.world.level.chunk.LevelChunk loadedChunk = com.yourname.radaraddon.world.LoadedBlocks.chunk(level, cx, cz);
                if (loadedChunk == null) continue;
                for (BlockEntity be : loadedChunk.getBlockEntities().values()) {
                    if (!TaovTradeBridge.isHarborShop(be)) continue;
                    BlockPos p = be.getBlockPos();
                    if (!box.contains(p.getX() + 0.5, p.getY() + 0.5, p.getZ() + 0.5)) continue;
                    double d = center.distSqr(p);
                    if (d < bestD) {
                        bestD = d;
                        best = p.immutable();
                    }
                }
            }
        }
        return best;
    }

    /** 船坞 pendingBalance 只读摘要 */
    public static int shipYardPending(ServerPlayer player) {
        try {
            long bal = ShipYardSavedData.get(player.serverLevel()).profile(player.getUUID()).pendingBalance;
            return (int) Math.min(Integer.MAX_VALUE, Math.max(0, bal));
        } catch (Throwable t) {
            return 0;
        }
    }
}
