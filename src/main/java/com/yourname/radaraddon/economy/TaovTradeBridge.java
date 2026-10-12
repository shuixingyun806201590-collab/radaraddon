package com.yourname.radaraddon.economy;

import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;

/**
 * TAOV 贸易 API 软桥（反射）。缺模时全部返回失败/哨兵值。
 */
public final class TaovTradeBridge {

    public static final double STOCK_PERIOD = 16384.0;
    public static final ResourceLocation HARBOR_SHOP = new ResourceLocation("taov_core", "harbor_shop");

    private static boolean tried;
    private static boolean ok;
    private static Class<?> mathUtils;
    private static Class<?> tradeInfoStorage;
    private static Class<?> worldStatsStorage;
    private static java.lang.reflect.Method mGetStockPrice;
    private static java.lang.reflect.Method mTradeInfoGet;
    private static java.lang.reflect.Method mWorldStatsGet;
    private static java.lang.reflect.Method mWorldGetOrCreate;
    private static java.lang.reflect.Field fStockAmp;
    private static java.lang.reflect.Method mTradeIdentifier;

    private TaovTradeBridge() {}

    public static boolean available() {
        ensure();
        return ok;
    }

    private static void ensure() {
        if (tried) return;
        tried = true;
        try {
            ClassLoader cl = TaovTradeBridge.class.getClassLoader();
            mathUtils = Class.forName("com.verr1.taov.util.TaovMathUtils", true, cl);
            tradeInfoStorage = Class.forName("com.verr1.taov.foundation.data.TaovTradeInfoStorage", true, cl);
            worldStatsStorage = Class.forName("com.verr1.taov.foundation.data.TaovWorldStatsStorage", true, cl);
            Class<?> tradeInfoData = Class.forName("com.verr1.taov.foundation.data.TaovTradeInfoData", true, cl);
            Class<?> worldStatsData = Class.forName("com.verr1.taov.foundation.data.TaovWorldStatsData", true, cl);

            mGetStockPrice = mathUtils.getMethod("getCurrentStockPrice",
                    BlockPos.class, ServerLevel.class,
                    double.class, double.class, double.class, double.class,
                    Item.class, tradeInfoStorage, int.class);
            mTradeInfoGet = tradeInfoStorage.getMethod("get", ServerLevel.class);
            mWorldStatsGet = worldStatsStorage.getMethod("get", ServerLevel.class);
            mWorldGetOrCreate = worldStatsStorage.getMethod("getOrCreate", long.class);
            fStockAmp = worldStatsData.getField("stockAmplitudeModifier");
            mTradeIdentifier = tradeInfoStorage.getMethod("getIdentifier");
            ok = mGetStockPrice != null && mTradeInfoGet != null;
        } catch (Throwable t) {
            ok = false;
            System.err.println("[radaraddon/economy] TAOV trade bridge unavailable: " + t.getMessage());
        }
    }

    public static boolean isHarborShop(BlockState state) {
        if (state == null) return false;
        ResourceLocation key = BuiltInRegistries.BLOCK.getKey(state.getBlock());
        return HARBOR_SHOP.equals(key);
    }

    public static boolean isHarborShop(BlockEntity be) {
        if (be == null) return false;
        String n = be.getClass().getName();
        return n.contains("HarborShop");
    }

    /**
     * @return 价格，失败返回 -1
     */
    public static int getStockPrice(ServerLevel level, BlockPos pos, Item item, int basePrice, double amp) {
        ensure();
        if (!ok || level == null || pos == null || item == null) return -1;
        try {
            Object tradeInfo = mTradeInfoGet.invoke(null, level);
            double ampUse = amp;
            try {
                Object worldStorage = mWorldStatsGet.invoke(null, level);
                if (worldStorage != null && mWorldGetOrCreate != null) {
                    Object worldData = mWorldGetOrCreate.invoke(worldStorage, 0L);
                    if (worldData != null && fStockAmp != null) {
                        ampUse = amp * fStockAmp.getDouble(worldData);
                    }
                }
            } catch (Throwable ignored) {}
            Object price = mGetStockPrice.invoke(null, pos, level, ampUse, ampUse, ampUse, STOCK_PERIOD, item, tradeInfo, basePrice);
            return price instanceof Integer i ? i : -1;
        } catch (Throwable t) {
            return -1;
        }
    }

    /** TAOV 行情刷新代际，用于情报过期提示 */
    public static int tradeIdentifier(ServerLevel level) {
        ensure();
        if (!ok || level == null) return 0;
        try {
            Object tradeInfo = mTradeInfoGet.invoke(null, level);
            if (tradeInfo == null || mTradeIdentifier == null) return 0;
            Object id = mTradeIdentifier.invoke(tradeInfo);
            return id instanceof Integer i ? i : 0;
        } catch (Throwable t) {
            return 0;
        }
    }
}
