package com.yourname.radaraddon.economy;

import com.yourname.radaraddon.shipyard.ChequeCurrency;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.Item;

import java.util.List;
import java.util.UUID;

/**
 * 虚拟股市引擎：采样 TAOV 港湾均价 → K 线；玩家用券开平仓。
 */
public final class MarketEngine {

    private MarketEngine() {}

    public static void tickSample(ServerLevel level) {
        if (level == null || level.getServer() == null) return;
        // 只在主世界采样，全服一份行情
        if (level != level.getServer().overworld()) return;
        if (level.getGameTime() % MarketConfig.SAMPLE_INTERVAL_TICKS != 0) return;

        EconomySavedData data = EconomySavedData.get(level);
        for (CommodityIds.StockDef def : CommodityIds.allRoutable()) {
            int base = sampleHarborAverage(level, data, def);
            if (base < 1) base = def.basePrice();
            MarketSeries series = data.series(def.id());
            double sentiment = sentimentBias(series);
            int priced = Math.max(10, (int) Math.round(base * (1.0 + sentiment)));
            series.push(priced);
        }
        data.setDirty();
    }

    private static double sentimentBias(MarketSeries s) {
        int net = s.openInterestLong - s.openInterestShort;
        // 每 10 手净多约 +0.5%，封顶
        double raw = net * 0.0005;
        return Math.max(-MarketConfig.SENTIMENT_CAP, Math.min(MarketConfig.SENTIMENT_CAP, raw));
    }

    private static int sampleHarborAverage(ServerLevel level, EconomySavedData data, CommodityIds.StockDef def) {
        Item item = CommodityIds.itemOf(def);
        if (item == null || !TaovTradeBridge.available()) return def.basePrice();
        List<HarborSample> harbors = data.harbors.stream()
                .filter(h -> h.dim.equals(level.dimension()))
                .toList();
        if (harbors.isEmpty()) {
            // 均值回归 + 多频噪声，避免确定性锯齿
            MarketSeries series = data.series(def.id());
            double base = def.basePrice();
            if (series.latent <= 0) series.latent = base;
            long step = level.getGameTime() / MarketConfig.SAMPLE_INTERVAL_TICKS;
            double seed = (def.path().hashCode() & 0xFFFF) * 0.017;
            double shock = ((step * 1103515245L + def.path().hashCode()) & 0x7fff) / 32768.0 - 0.5;
            double wave = Math.sin(step * 0.37 + seed) * 1.4
                    + Math.sin(step * 0.91 + seed * 1.7) * 0.7
                    + Math.sin(step * 2.1 + seed * 0.4) * 0.35;
            series.latent += (base - series.latent) * 0.12 + shock * 2.2 + wave * 0.55;
            series.latent = Math.max(base * 0.72, Math.min(base * 1.35, series.latent));
            return Math.max(10, (int) Math.round(series.latent));
        }
        // 有港湾：均价再叠轻噪声，线更活
        int sum = 0, n = 0;
        for (HarborSample h : harbors) {
            int p = TaovTradeBridge.getStockPrice(level, h.pos, item, def.basePrice(), def.amp());
            if (p > 0) {
                sum += p;
                n++;
            }
        }
        int avg = n == 0 ? def.basePrice() : Math.max(10, sum / n);
        MarketSeries series = data.series(def.id());
        if (series.latent <= 0) series.latent = avg;
        series.latent += (avg - series.latent) * 0.35;
        long step = level.getGameTime() / MarketConfig.SAMPLE_INTERVAL_TICKS;
        double micro = (((step * 1664525L + def.path().hashCode()) & 0xff) / 255.0 - 0.5) * 1.2;
        return Math.max(10, (int) Math.round(series.latent + micro));
    }

    public static String open(ServerPlayer player, String itemId, boolean isLong, int lots) {
        if (lots < 1) return "§c手数至少 1";
        EconomySavedData data = EconomySavedData.get(player.serverLevel());
        EconomyProfile profile = data.profile(player.getUUID());
        profile.ensureDay(System.currentTimeMillis());

        if (!MarketConfig.tickerUnlocked(itemId, profile.tradeRep)) {
            return "§e该品种未解锁（提升航线声望）";
        }
        if (lots > MarketConfig.maxLots(profile.tradeRep)) {
            return "§e超过当前最大手数（声望越高越大，现 " + MarketConfig.maxLots(profile.tradeRep) + "）";
        }
        if (profile.openPositions() >= MarketConfig.maxOpenPositions(profile.tradeRep)) {
            return "§e持仓笔数已满";
        }
        for (VirtualPosition p : profile.positions) {
            if (p.itemId.equals(itemId)) return "§e同品种已有仓，请先平仓";
        }

        MarketSeries series = data.series(itemId);
        int price = series.lastPrice > 0 ? series.lastPrice : CommodityIds.find(itemId) != null
                ? CommodityIds.find(itemId).basePrice() : 50;
        if (series.count == 0) {
            series.push(price);
        }

        int margin = MarketConfig.marginPerLot(price) * lots;
        int fee = Math.max(1, (int) Math.round(margin * MarketConfig.feeRate(profile.tradeRep)));
        int cost = margin + fee;
        if (!ChequeCurrency.tryTake(player, cost)) {
            return "§c绿宝石券不足（需要保证金 " + margin + " + 手续费 " + fee + "）";
        }

        VirtualPosition pos = new VirtualPosition(
                UUID.randomUUID(), itemId, isLong, lots, price, margin, System.currentTimeMillis());
        profile.positions.add(pos);
        if (isLong) series.openInterestLong += lots;
        else series.openInterestShort += lots;
        data.setDirty();
        String side = isLong ? "§a做多" : "§c做空";
        return side + " §f" + CommodityIds.displayName(itemId) + " ×" + lots
                + " @ " + price + "（保证金 " + margin + " 费 " + fee + "）";
    }

    public static String close(ServerPlayer player, UUID positionId) {
        EconomySavedData data = EconomySavedData.get(player.serverLevel());
        EconomyProfile profile = data.profile(player.getUUID());
        profile.ensureDay(System.currentTimeMillis());

        VirtualPosition pos = null;
        for (VirtualPosition p : profile.positions) {
            if (p.id.equals(positionId)) {
                pos = p;
                break;
            }
        }
        if (pos == null) return "§c仓位不存在";

        MarketSeries series = data.series(pos.itemId);
        int mark = series.lastPrice > 0 ? series.lastPrice : pos.entryPrice;
        int rawPnl = pos.unrealized(mark);
        int fee = Math.max(1, (int) Math.round(pos.marginPaid * MarketConfig.feeRate(profile.tradeRep) * 0.5));

        // 日盈利帽：只截利润，不放大亏损
        int pnl = rawPnl;
        if (pnl > 0) {
            int room = MarketConfig.dailyProfitCap(profile.tradeRep) - profile.dayNetProfit;
            if (room <= 0) {
                pnl = 0;
            } else if (pnl > room) {
                pnl = room;
            }
        }

        int payout = pos.marginPaid + pnl - fee;
        if (payout < 0) {
            // 爆仓：保证金扣光，不再倒欠（不挖苦）
            payout = 0;
        }
        ChequeCurrency.giveChequePoints(player, payout);

        profile.dayNetProfit += Math.max(0, pnl);
        if (pnl > 0) profile.tradeRep = Math.min(100, profile.tradeRep + 1);
        profile.positions.remove(pos);

        if (pos.isLong) series.openInterestLong = Math.max(0, series.openInterestLong - pos.lots);
        else series.openInterestShort = Math.max(0, series.openInterestShort - pos.lots);
        data.setDirty();

        String capped = (rawPnl > pnl) ? " §e（已触日盈利帽）" : "";
        String sign = pnl >= 0 ? "§a+" : "§c";
        return "§a已平仓 " + CommodityIds.displayName(pos.itemId)
                + " 现价 " + mark + " 盈亏 " + sign + pnl + "§r 到账 " + payout + capped;
    }
}
