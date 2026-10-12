package com.yourname.radaraddon.economy;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.Item;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/**
 * 根据已登记港湾 + TAOV 空间定价生成航线建议。
 */
public final class PriceOracle {

    private PriceOracle() {}

    public static List<RouteSuggestion> suggest(ServerLevel level, EconomySavedData data, int tradeRep) {
        List<RouteSuggestion> out = new ArrayList<>();
        if (level == null || data == null) return out;
        if (!TaovTradeBridge.available()) return out;

        List<HarborSample> harbors = data.harbors.stream()
                .filter(h -> h.dim.equals(level.dimension()))
                .toList();
        if (harbors.size() < 2) return out;

        int currentId = TaovTradeBridge.tradeIdentifier(level);
        boolean staleWorld = data.lastTradeIdentifier != 0 && data.lastTradeIdentifier != currentId;

        int limit = 3 + Math.min(2, tradeRep / 20); // 声望更高多看几条
        List<RouteSuggestion> pool = new ArrayList<>();

        for (CommodityIds.StockDef def : CommodityIds.allRoutable()) {
            Item item = CommodityIds.itemOf(def);
            if (item == null) continue;

            HarborSample cheapest = null;
            HarborSample dearest = null;
            int low = Integer.MAX_VALUE;
            int high = Integer.MIN_VALUE;

            for (HarborSample h : harbors) {
                int p = TaovTradeBridge.getStockPrice(level, h.pos, item, def.basePrice(), def.amp());
                if (p < 0) continue;
                if (p < low) {
                    low = p;
                    cheapest = h;
                }
                if (p > high) {
                    high = p;
                    dearest = h;
                }
            }
            if (cheapest == null || dearest == null || cheapest.id.equals(dearest.id)) continue;
            int spread = high - low;
            if (spread < 3) continue;

            double dist = Math.sqrt(cheapest.pos.distSqr(dearest.pos));
            // 距离越远置信度略降（采样点稀疏）；声望略抬置信度
            float conf = (float) Math.max(0.35, Math.min(0.95,
                    0.85 - Math.min(0.4, dist / 8000.0) + tradeRep * 0.002));
            boolean volatileRoute = spread >= def.basePrice() * 0.25;
            int tier = tierOf(spread, def.basePrice());

            pool.add(new RouteSuggestion(
                    def.id(), def.displayZh(),
                    cheapest.id, cheapest.name, cheapest.pos.getX(), cheapest.pos.getZ(), low,
                    dearest.id, dearest.name, dearest.pos.getX(), dearest.pos.getZ(), high,
                    spread, conf, volatileRoute, staleWorld, tier
            ));
        }

        pool.sort(Comparator.comparingInt((RouteSuggestion r) -> r.spread).reversed());
        for (int i = 0; i < pool.size() && out.size() < limit; i++) {
            out.add(pool.get(i));
        }
        return out;
    }

    private static int tierOf(int spread, int base) {
        double r = (double) spread / Math.max(1, base);
        if (r >= 0.45) return 5;
        if (r >= 0.30) return 4;
        if (r >= 0.18) return 3;
        if (r >= 0.08) return 2;
        return 1;
    }

    /** 在港湾确认当前价（侦察） */
    public static int quoteAt(ServerLevel level, BlockPos pos, String itemId) {
        CommodityIds.StockDef def = CommodityIds.find(itemId);
        if (def == null) return -1;
        Item item = CommodityIds.itemOf(def);
        if (item == null) return -1;
        return TaovTradeBridge.getStockPrice(level, pos, item, def.basePrice(), def.amp());
    }
}
