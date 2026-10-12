package com.yourname.radaraddon.economy;

import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;

import java.util.ArrayList;
import java.util.List;

/**
 * TAOV 商品货物 registry id 与基础价（与港湾股票盘一致量级）。
 */
public final class CommodityIds {

    public static final String NS = "taov_core";

    public record StockDef(String path, String displayZh, int basePrice, double amp) {
        public String id() { return NS + ":" + path; }
        public ResourceLocation loc() { return new ResourceLocation(NS, path); }
    }

    /** 奢货（空间定价） */
    public static final List<StockDef> LUXURY = List.of(
            new StockDef("wine_trade_stock", "葡萄酒", 75, 40),
            new StockDef("tea_trade_stock", "茶叶", 65, 31),
            new StockDef("coffee_trade_stock", "咖啡", 95, 49),
            new StockDef("pickled_sniffer_egg_trade_stock", "腌制嗅探兽蛋", 102, 53),
            new StockDef("jade_trade_stock", "玉石", 120, 67),
            new StockDef("jewelry_trade_stock", "珠宝", 130, 73),
            new StockDef("medicine_trade_stock", "药品", 102, 85)
    );

    /** 岛货（贸易中心） */
    public static final List<StockDef> ISLAND = List.of(
            new StockDef("food_trade_stock", "食物", 20, 10),
            new StockDef("luxury_trade_stock", "奢侈品", 40, 20),
            new StockDef("building_material_trade_stock", "建材", 40, 20),
            new StockDef("ship_steel_trade_stock", "船用金属", 40, 20),
            new StockDef("mechanical_parts_trade_stock", "机械零件", 40, 20)
    );

    private CommodityIds() {}

    public static List<StockDef> allRoutable() {
        List<StockDef> out = new ArrayList<>(LUXURY);
        // 一期航线建议以奢货为主（空间定价最有意思）
        return out;
    }

    public static StockDef find(String id) {
        if (id == null) return null;
        for (StockDef d : LUXURY) if (d.id().equals(id)) return d;
        for (StockDef d : ISLAND) if (d.id().equals(id)) return d;
        return null;
    }

    public static Item itemOf(StockDef def) {
        if (def == null) return null;
        Item it = BuiltInRegistries.ITEM.get(def.loc());
        if (it == null) return null;
        ResourceLocation key = BuiltInRegistries.ITEM.getKey(it);
        if (key == null || !key.equals(def.loc())) return null;
        return it;
    }

    public static boolean isTradeStock(ItemStack stack) {
        if (stack == null || stack.isEmpty()) return false;
        ResourceLocation key = BuiltInRegistries.ITEM.getKey(stack.getItem());
        if (key == null || !NS.equals(key.getNamespace())) return false;
        String p = key.getPath();
        return p.endsWith("_trade_stock") || p.equals("delivery_stock");
    }

    public static String displayName(String id) {
        StockDef d = find(id);
        return d != null ? d.displayZh() : id;
    }
}
