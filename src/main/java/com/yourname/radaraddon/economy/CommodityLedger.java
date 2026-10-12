package com.yourname.radaraddon.economy;

import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemStack;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * 只读盘点：背包内绿宝石券点数 + TAOV 货物数量。
 */
public final class CommodityLedger {

    private CommodityLedger() {}

    public record Snapshot(int chequePoints, Map<String, Integer> stocks) {}

    public static Snapshot scan(Inventory inv) {
        int cheque = com.yourname.radaraddon.shipyard.ChequeCurrency.balanceInInventory(inv);
        Map<String, Integer> stocks = new LinkedHashMap<>();
        for (int i = 0; i < inv.getContainerSize(); i++) {
            ItemStack st = inv.getItem(i);
            if (!CommodityIds.isTradeStock(st)) continue;
            ResourceLocation key = BuiltInRegistries.ITEM.getKey(st.getItem());
            if (key == null) continue;
            String id = key.toString();
            stocks.merge(id, st.getCount(), Integer::sum);
        }
        return new Snapshot(cheque, stocks);
    }
}
