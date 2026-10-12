package com.yourname.radaraddon.economy;

/**
 * 虚拟盘数值：开局赚不快，声望解锁品种与仓位。
 * 操盘只用绿宝石券，不碰真 *_trade_stock。
 */
public final class MarketConfig {

    public static final int HISTORY_LEN = 48;
    /** 约每 10 秒采一次样（200 tick） */
    public static final int SAMPLE_INTERVAL_TICKS = 200;
    /** 情绪溢价封顶（相对基价） */
    public static final double SENTIMENT_CAP = 0.04;

    private MarketConfig() {}

    public static int maxLots(int tradeRep) {
        if (tradeRep >= 80) return 12;
        if (tradeRep >= 40) return 8;
        if (tradeRep >= 15) return 4;
        return 2;
    }

    /** 开仓手续费比例 */
    public static double feeRate(int tradeRep) {
        if (tradeRep >= 80) return 0.02;
        if (tradeRep >= 40) return 0.03;
        if (tradeRep >= 15) return 0.05;
        return 0.08;
    }

    /** 单日净盈利上限（券）；亏损不设下限，但不挖苦额外罚款 */
    public static int dailyProfitCap(int tradeRep) {
        if (tradeRep >= 80) return 180;
        if (tradeRep >= 40) return 100;
        if (tradeRep >= 15) return 50;
        return 24;
    }

    /** 同时最大持仓笔数 */
    public static int maxOpenPositions(int tradeRep) {
        if (tradeRep >= 40) return 3;
        if (tradeRep >= 15) return 2;
        return 1;
    }

    public static boolean tickerUnlocked(String itemId, int tradeRep) {
        if (itemId == null) return false;
        // 开局：酒、茶
        if (itemId.endsWith("wine_trade_stock") || itemId.endsWith("tea_trade_stock")) return true;
        if (tradeRep < 10) return false;
        if (itemId.endsWith("coffee_trade_stock") || itemId.endsWith("medicine_trade_stock")) return true;
        if (tradeRep < 25) return false;
        if (itemId.endsWith("jade_trade_stock") || itemId.endsWith("jewelry_trade_stock")
                || itemId.endsWith("pickled_sniffer_egg_trade_stock")) return true;
        return tradeRep >= 40;
    }

    /** 开仓保证金 ≈ lots * max(6, price/12) */
    public static int marginPerLot(int price) {
        return Math.max(6, price / 12);
    }
}
