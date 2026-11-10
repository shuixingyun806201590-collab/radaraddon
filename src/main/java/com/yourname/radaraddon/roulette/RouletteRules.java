package com.yourname.radaraddon.roulette;

/** 纯规则（离线可测）：下注档位、开局门槛。 */
public final class RouletteRules {

    private RouletteRules() {}

    /** 下注档位 → 金额；越界返回 -1。 */
    public static int bet(int index) {
        return index >= 0 && index < RouletteConfig.BETS.length ? RouletteConfig.BETS[index] : -1;
    }

    /** 能不能开局：null = 可以。 */
    public static String startCheck(boolean hasGame, boolean nearHall, int bet, long balance) {
        if (hasGame) return "§e你已经在一局里";
        if (!nearHall) return "§c请靠近呼叫电台（" + (int) RouletteConfig.HALL_RANGE + " 格内）";
        if (bet <= 0) return "§c无效下注";
        if (balance < bet) return "§c券不够：需要 " + bet + "，你有 " + balance + "（货款余额 + 背包支票）";
        return null;
    }
}
