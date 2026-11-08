package com.yourname.radaraddon.shipyard;

import com.yourname.radaraddon.economy.TaovTradeBridge;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.chunk.LevelChunk;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * 港口商店买价：附近已加载 HarborShop 现价优先，否则目录底价走 TAOV 行情波。
 */
public final class TaovHarborPriceLookup {

    private static boolean tried;
    private static boolean ok;
    private static Method mOfferView;
    private static Field fItemSold;
    private static Field fItemPurchase;
    private static Field fEmerald;
    private static Field fCharging;

    private TaovHarborPriceLookup() {}

    public static final class QuoteLine {
        public final ResourceLocation id;
        public final int count;
        public final int unit;
        public final long total;
        public final String source;

        QuoteLine(ResourceLocation id, int count, int unit, String source) {
            this.id = id;
            this.count = count;
            this.unit = unit;
            this.total = (long) unit * (long) count;
            this.source = source;
        }
    }

    public static final class Quote {
        public final int total;
        public final List<String> rejects;
        public final List<QuoteLine> lines;

        Quote(int total, List<String> rejects, List<QuoteLine> lines) {
            this.total = total;
            this.rejects = List.copyOf(rejects);
            this.lines = List.copyOf(lines);
        }
    }

    public static Quote price(ServerPlayer player, Map<ResourceLocation, Integer> billable) {
        List<String> rejects = new ArrayList<>();
        List<QuoteLine> lines = new ArrayList<>();
        if (player == null || billable == null || billable.isEmpty()) {
            return new Quote(0, List.of("无可计价方块"), List.of());
        }
        ServerLevel level = player.serverLevel();
        Map<ResourceLocation, IntAvg> live = scanLiveShops(level, player.blockPosition());
        Map<ResourceLocation, Integer> catalog = catalogBuyPrices();

        long sum = 0;
        for (Map.Entry<ResourceLocation, Integer> e : billable.entrySet()) {
            ResourceLocation id = e.getKey();
            int count = e.getValue();
            if (id == null || count <= 0 || BlueprintImportScan.skipBill(id)) continue;
            int unit = -1;
            String src = "";
            IntAvg liveAvg = live.get(id);
            Item item = BlueprintImportScan.billItem(id);
            ResourceLocation itemId = item != null && item != Items.AIR
                    ? BuiltInRegistries.ITEM.getKey(item) : id;
            if (liveAvg == null && itemId != null) liveAvg = live.get(itemId);
            if (liveAvg != null && liveAvg.n > 0) {
                unit = (int) Math.max(1L, Math.min(Integer.MAX_VALUE, liveAvg.sum / liveAvg.n));
                src = "港口现价";
            }
            if (unit < 0) {
                Integer base = catalog.get(id);
                if (base == null && itemId != null) base = catalog.get(itemId);
                if (base != null && base > 0) {
                    int waved = TaovTradeBridge.getStockPrice(level, player.blockPosition(), item, base, 0.15);
                    unit = waved > 0 ? waved : base;
                    src = "目录行情";
                }
            }
            if (unit < 0 && BlueprintImportScan.hullFloorAllowed(id)) {
                int floor = BlueprintImportScan.hullFloorPrice(id);
                if (floor < 0) {
                    rejects.add("无港口标价且禁止底价 " + id);
                    continue;
                }
                unit = floor;
                src = "结构底价";
            }
            if (unit < 0) {
                rejects.add("无港口标价（拒偷渡）" + id);
                continue;
            }
            unit = Math.max(1, unit);
            QuoteLine line = new QuoteLine(id, count, unit, src);
            if (line.total > Integer.MAX_VALUE / 4) {
                rejects.add("总价溢出 " + id);
                break;
            }
            lines.add(line);
            sum += line.total;
            if (sum > Integer.MAX_VALUE / 4) {
                rejects.add("总价溢出");
                break;
            }
        }
        int total = (int) Math.min(Integer.MAX_VALUE, sum);
        if (total <= 0 && rejects.isEmpty()) {
            rejects.add("计价为 0");
        }
        return new Quote(total, rejects, lines);
    }

    private static Map<ResourceLocation, Integer> catalogBuyPrices() {
        Map<ResourceLocation, Integer> out = new HashMap<>();
        ensure();
        if (!ok || mOfferView == null) return out;
        try {
            Object view = mOfferView.invoke(null);
            if (!(view instanceof Map<?, ?> map)) return out;
            for (Object lists : map.values()) {
                if (!(lists instanceof Iterable<?> it)) continue;
                for (Object offer : it) {
                    ingestOffer(offer, out);
                }
            }
        } catch (Throwable ignored) {}
        return out;
    }

    private static Map<ResourceLocation, IntAvg> scanLiveShops(ServerLevel level, BlockPos around) {
        Map<ResourceLocation, IntAvg> out = new HashMap<>();
        if (level == null || around == null) return out;
        int cx = around.getX() >> 4;
        int cz = around.getZ() >> 4;
        int r = 6;
        for (int dx = -r; dx <= r; dx++) {
            for (int dz = -r; dz <= r; dz++) {
                LevelChunk chunk = com.yourname.radaraddon.world.LoadedBlocks.chunk(level, cx + dx, cz + dz);
                if (chunk == null) continue;
                for (BlockEntity be : chunk.getBlockEntities().values()) {
                    if (be == null || !TaovTradeBridge.isHarborShop(be)) continue;
                    List<?> offers = liveOffers(be);
                    if (offers == null) continue;
                    for (Object offer : offers) {
                        ingestLive(offer, out);
                    }
                }
            }
        }
        return out;
    }

    private static List<?> liveOffers(BlockEntity be) {
        try {
            Method m = be.getClass().getMethod("getOffers");
            Object r = m.invoke(be);
            return r instanceof List<?> list ? list : null;
        } catch (Throwable ignored) {
            return null;
        }
    }

    private static void ingestOffer(Object offer, Map<ResourceLocation, Integer> catalog) {
        if (offer == null) return;
        try {
            ensureOfferFields(offer.getClass());
            boolean charging = fCharging != null && fCharging.getBoolean(offer);
            ItemStack sold = fItemSold == null ? ItemStack.EMPTY : stack(fItemSold.get(offer));
            ItemStack buy = fItemPurchase == null ? ItemStack.EMPTY : stack(fItemPurchase.get(offer));
            int price = fEmerald == null ? 0 : fEmerald.getInt(offer);
            if (price <= 0) return;
            // 玩家向商店买：isCharging + itemSold
            if (charging && !sold.isEmpty()) {
                putMin(catalog, keyOf(sold), unitPrice(price, sold.getCount()));
            }
            if (!charging && !buy.isEmpty()) {
                putMin(catalog, keyOf(buy), unitPrice(price, buy.getCount()));
            }
        } catch (Throwable ignored) {}
    }

    private static void ingestLive(Object offer, Map<ResourceLocation, IntAvg> live) {
        if (offer == null) return;
        try {
            ensureOfferFields(offer.getClass());
            boolean charging = fCharging != null && fCharging.getBoolean(offer);
            ItemStack sold = fItemSold == null ? ItemStack.EMPTY : stack(fItemSold.get(offer));
            int price = fEmerald == null ? 0 : fEmerald.getInt(offer);
            if (!charging || sold.isEmpty() || price <= 0) return;
            ResourceLocation id = keyOf(sold);
            if (id == null) return;
            int unit = unitPrice(price, sold.getCount());
            live.computeIfAbsent(id, k -> new IntAvg()).add(unit);
        } catch (Throwable ignored) {}
    }

    private static void putMin(Map<ResourceLocation, Integer> map, ResourceLocation id, int unit) {
        if (id == null || unit <= 0) return;
        map.merge(id, unit, Math::min);
    }

    private static int unitPrice(int price, int count) {
        int c = Math.max(1, count);
        return Math.max(1, (price + c - 1) / c);
    }

    private static ResourceLocation keyOf(ItemStack st) {
        if (st == null || st.isEmpty()) return null;
        Item item = st.getItem();
        return BuiltInRegistries.ITEM.getKey(item);
    }

    private static ItemStack stack(Object o) {
        return o instanceof ItemStack s ? s : ItemStack.EMPTY;
    }

    private static void ensure() {
        if (tried) return;
        tried = true;
        try {
            ClassLoader cl = TaovHarborPriceLookup.class.getClassLoader();
            Class<?> list = Class.forName("com.verr1.taov.blocks.harbor_shop.HarborShopOfferList", true, cl);
            mOfferView = list.getMethod("view");
            ok = mOfferView != null;
        } catch (Throwable t) {
            ok = false;
        }
    }

    private static void ensureOfferFields(Class<?> c) {
        if (fItemSold != null && fItemSold.getDeclaringClass().isAssignableFrom(c)) return;
        try {
            fItemSold = findField(c, "itemSold");
            fItemPurchase = findField(c, "itemPurchase");
            fEmerald = findField(c, "emeraldPrice");
            fCharging = findField(c, "isCharging");
        } catch (Throwable ignored) {}
    }

    private static Field findField(Class<?> c, String name) throws NoSuchFieldException {
        Class<?> x = c;
        while (x != null && x != Object.class) {
            try {
                Field f = x.getDeclaredField(name);
                f.setAccessible(true);
                return f;
            } catch (NoSuchFieldException ignored) {
                x = x.getSuperclass();
            }
        }
        throw new NoSuchFieldException(name);
    }

    private static final class IntAvg {
        long sum;
        int n;
        void add(int v) {
            sum += v;
            n++;
        }
    }
}
