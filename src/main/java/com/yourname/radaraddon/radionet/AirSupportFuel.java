package com.yourname.radaraddon.radionet;

import java.util.List;
import java.util.Locale;

/**
 * 队友机留空提示（PL-014 R6 追加，用户 11-05）：剩余油量（时间）到 50%、2 分钟、1 分钟、30 秒各提示一次，油尽返航时再一次。
 * 纯规则（无 Minecraft 类型）。节点按"剩余 tick ≤ 阈值"判，已提示的记在架次的位掩码 {@link AirSupportSortie#fuelNoted}；
 * 一秒内跨过几个节点只出一行。架次本就不存盘（重启时 TAOV 收回全部 AI、召唤者下线即消失），掩码随架次生灭，
 * 所以重载 / 重进不会重复。顶层类。
 */
public final class AirSupportFuel {
    public static final int HALF = 0, TWO_MIN = 1, ONE_MIN = 2, HALF_MIN = 3, OUT = 4;
    /** 2 分钟、1 分钟、30 秒（tick）；HALF 按总油量算。 */
    static final long[] FIXED_TICKS = {-1L, 2400L, 1200L, 600L};
    /** 剩余低于这么多秒用醒目颜色（§c），否则 §e。 */
    public static final long URGENT_SECONDS = 60L;
    public static final String TAG = "[队友机] ";

    private AirSupportFuel() {}

    public static long threshold(int node, long total) {
        return node == HALF ? total / 2 : FIXED_TICKS[node];
    }

    /** 开场就已越过的节点（阈值 ≥ 总油量，如油量不足 2 分钟）：直接记为已提示，召唤时不刷。 */
    public static int initial(long total) {
        int mask = 0;
        for (int n = HALF; n <= HALF_MIN; n++) if (threshold(n, total) >= total) mask |= 1 << n;
        return mask;
    }

    /** 剩 {@code left} tick 时的已提示掩码（返回值与 {@code noted} 不同 = 这一刻要提示一行）。只增不减。 */
    public static int next(int noted, long left, long total) {
        int mask = noted;
        for (int n = HALF; n <= HALF_MIN; n++) if (left <= threshold(n, total)) mask |= 1 << n;
        return mask;
    }

    /** 剩余秒数，向上取整（维护每秒一次，刚跨节点时显示整的 02:00 / 01:00）。 */
    public static long seconds(long left) {
        return Math.max(0L, (left + 19L) / 20L);
    }

    public static String clock(long left) {
        long s = seconds(left);
        return String.format(Locale.ROOT, "%02d:%02d", s / 60L, s % 60L);
    }

    /** 按显示的秒数算（与 mm:ss 一致，不随维护落在节点后第几 tick 跳动）。 */
    public static int percent(long left, long total) {
        if (total <= 0) return 0;
        return (int) Math.round(100.0 * Math.min(total, seconds(left) * 20L) / total);
    }

    /** 例："§e[队友机] JH17-1 剩余油量 04:00（50%），到时返航"。 */
    public static String line(String label, long left, long total) {
        return (seconds(left) < URGENT_SECONDS ? "§c" : "§e") + TAG + label + " 剩余油量 " + clock(left) + "（" + percent(left, total) + "%），到时返航";
    }

    public static String outLine(String label) {
        return "§c" + TAG + label + " 燃油耗尽，返航离场";
    }

    /** 同一收件人同一秒的几行并成一行（多架同时在空不刷屏）。 */
    public static String merge(List<String> lines) {
        return String.join(" §7| ", lines);
    }

    public static boolean urgent(String line) {
        return line != null && line.startsWith("§c");
    }
}
